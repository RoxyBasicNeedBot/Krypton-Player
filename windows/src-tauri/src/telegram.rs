//! Token-based Telegram Cloud client and loopback HTTP byte-range streaming proxy.
//!
//! Matches the Linux (`linux/src/api_client.py`) and iOS (`KryptonTelegramService.swift`)
//! backend protocol against `ARCH_API_URL` using `X-Arch-Client-Key` and `X-Device-Id`.
//! Session credentials are persisted outside `config/settings.json` backups and protected
//! with Windows DPAPI (`CryptProtectData` / `CryptUnprotectData`, `CRYPTPROTECT_UI_FORBIDDEN`).

use std::collections::{HashMap, VecDeque};
use std::path::PathBuf;
use std::sync::{Arc, LazyLock, Mutex, OnceLock, RwLock};
use std::time::Duration;

use base64::engine::general_purpose::STANDARD as BASE64_STANDARD;
use base64::Engine as _;
use reqwest::header::{HeaderMap, HeaderValue, ACCEPT, CONTENT_TYPE, LOCATION, RANGE, USER_AGENT};
use reqwest::redirect::Policy;
use reqwest::Url;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};
use uuid::Uuid;

use crate::build_secrets::{arch_api_url, arch_client_key};
use crate::logging::{log_info, log_warn};
use crate::telegram_mtproto::{self, MtprotoStreamTarget};

const REQUEST_TIMEOUT_SECS: u64 = 20;
const CONNECT_TIMEOUT_SECS: u64 = 15;
const PROXY_HEADER_READ_TIMEOUT_SECS: u64 = 10;
const PROXY_MAX_HEADER_BYTES: usize = 16 * 1024;
const PROXY_MAX_ROUTES: usize = 256;
const MAX_THUMBNAIL_BYTES: usize = 5 * 1024 * 1024;
const APP_USER_AGENT: &str = concat!("KryptonPlayer-Windows/", env!("CARGO_PKG_VERSION"));
const SESSION_FILE_NAME: &str = "telegram_session.dat";
const DEVICE_ID_FILE_NAME: &str = "device_id";
const LOG_CTX: &str = "telegram";

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct TelegramProfile {
    pub user_id: String,
    pub username: Option<String>,
    pub first_name: Option<String>,
    pub profile_photo: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct TelegramStatus {
    pub backend_configured: bool,
    pub linked: bool,
    pub profile: Option<TelegramProfile>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct TelegramVideoItem {
    pub db_id: Option<String>,
    pub file_id: String,
    pub name: String,
    pub size_bytes: u64,
    pub duration: f64,
    pub date_added: Option<String>,
    pub mime_type: Option<String>,
    pub thumbnail_id: Option<String>,
    pub channel_id: Option<String>,
    #[serde(default)]
    pub chat_id: Option<i64>,
    #[serde(default)]
    pub message_id: Option<i32>,
    #[serde(default)]
    pub channel_username: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct TelegramChannelItem {
    pub id: String,
    pub title: String,
    pub username: Option<String>,
    pub video_count: u64,
    pub photo_id: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct StreamConfig {
    pub bot_token: String,
    pub api_id: i32,
    pub api_hash: String,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
struct StoredSession {
    token: String,
    profile: TelegramProfile,
    #[serde(default)]
    stream_config: Option<StreamConfig>,
}

#[derive(Clone, Debug)]
struct ProxyRouteEntry {
    file_id: String,
    file_name: String,
    size_bytes: u64,
    mime_type: Option<String>,
    message_id: Option<i32>,
    channel_username: Option<String>,
}

#[derive(Default)]
struct ProxyRouteTable {
    map: HashMap<String, ProxyRouteEntry>,
    order: VecDeque<String>,
}

impl ProxyRouteTable {
    fn insert(&mut self, key: String, entry: ProxyRouteEntry) {
        if !self.map.contains_key(&key) {
            self.order.push_back(key.clone());
        }
        self.map.insert(key, entry);
        while self.order.len() > PROXY_MAX_ROUTES {
            if let Some(oldest) = self.order.pop_front() {
                self.map.remove(&oldest);
            }
        }
    }

    fn get(&self, key: &str) -> Option<ProxyRouteEntry> {
        self.map.get(key).cloned()
    }

    fn clear(&mut self) {
        self.map.clear();
        self.order.clear();
    }
}

static SESSION_CACHE: LazyLock<Mutex<Option<Option<StoredSession>>>> =
    LazyLock::new(|| Mutex::new(None));
static DEVICE_ID_CACHE: OnceLock<String> = OnceLock::new();
static API_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
static STREAM_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
static THUMB_CLIENT_SAME_ORIGIN: OnceLock<reqwest::Client> = OnceLock::new();
static THUMB_CLIENT_EXTERNAL: OnceLock<reqwest::Client> = OnceLock::new();
static PROXY_PORT: LazyLock<tokio::sync::Mutex<Option<u16>>> =
    LazyLock::new(|| tokio::sync::Mutex::new(None));
static PROXY_ROUTES: LazyLock<Arc<RwLock<ProxyRouteTable>>> =
    LazyLock::new(|| Arc::new(RwLock::new(ProxyRouteTable::default())));

// ---------------------------------------------------------------------------
// Token, URL, and image helpers
// ---------------------------------------------------------------------------

/// Normalizes a raw Telegram linking token pasted by the user.
/// Matches Linux and iOS: strips `/start `, `/token `, `start=`, `token=`,
/// query/whitespace tails, surrounding quotes, CR/LF, and whitespace.
pub fn clean_telegram_token(raw: &str) -> String {
    let mut t = raw.trim().to_string();

    if let Some(pos) = find_ascii_case_insensitive(&t, "/start ") {
        t = t[pos + "/start ".len()..].trim().to_string();
    }
    if let Some(pos) = find_ascii_case_insensitive(&t, "/token ") {
        t = t[pos + "/token ".len()..].trim().to_string();
    }
    if let Some(pos) = find_ascii_case_insensitive(&t, "start=") {
        t = t[pos + "start=".len()..]
            .split('&')
            .next()
            .unwrap_or("")
            .split_whitespace()
            .next()
            .unwrap_or("")
            .trim()
            .to_string();
    }
    if let Some(pos) = find_ascii_case_insensitive(&t, "token=") {
        t = t[pos + "token=".len()..]
            .split('&')
            .next()
            .unwrap_or("")
            .split_whitespace()
            .next()
            .unwrap_or("")
            .trim()
            .to_string();
    }

    t.chars()
        .filter(|c| !matches!(c, '"' | '\'' | '\r' | '\n'))
        .collect::<String>()
        .trim()
        .to_string()
}

fn find_ascii_case_insensitive(haystack: &str, needle_lower: &str) -> Option<usize> {
    // ASCII case-folding preserves UTF-8 byte lengths, so offsets remain valid in `haystack`.
    haystack.to_ascii_lowercase().find(needle_lower)
}

fn clean_channel_username(raw: &str) -> String {
    let mut s = raw.trim().to_string();
    let lower = s.to_ascii_lowercase();
    for prefix in ["https://t.me/", "http://t.me/", "t.me/"] {
        if lower.starts_with(prefix) {
            s = s[prefix.len()..].to_string();
            break;
        }
    }
    s.trim_matches(|c: char| c == '@' || c == '/' || c.is_whitespace())
        .to_string()
}

/// RFC 3986 percent-encoding for URL path segments and query parameter values.
pub(crate) fn percent_encode(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for byte in input.bytes() {
        let is_unreserved = byte.is_ascii_alphanumeric() || matches!(byte, b'-' | b'_' | b'.' | b'~');
        if is_unreserved {
            out.push(byte as char);
        } else {
            out.push('%');
            out.push(hex_upper(byte >> 4));
            out.push(hex_upper(byte & 0x0f));
        }
    }
    out
}

fn hex_upper(nibble: u8) -> char {
    match nibble {
        0..=9 => (b'0' + nibble) as char,
        10..=15 => (b'A' + (nibble - 10)) as char,
        _ => '0',
    }
}

pub(crate) fn user_agent() -> &'static str {
    APP_USER_AGENT
}

/// Detects supported raster image MIME type by magic bytes.
pub(crate) fn detect_image_mime(data: &[u8]) -> Option<&'static str> {
    if data.len() < 12 {
        return None;
    }
    if data.starts_with(&[0xFF, 0xD8, 0xFF]) {
        return Some("image/jpeg");
    }
    if data.starts_with(b"\x89PNG\r\n\x1a\n") || data.starts_with(b"\x89PNG") {
        return Some("image/png");
    }
    if data.starts_with(b"GIF87a") || data.starts_with(b"GIF89a") || data.starts_with(b"GIF8") {
        return Some("image/gif");
    }
    if &data[0..4] == b"RIFF" && &data[8..12] == b"WEBP" {
        return Some("image/webp");
    }
    if data.starts_with(b"BM") {
        return Some("image/bmp");
    }
    None
}

fn try_decode_raw_image_base64(raw: &str) -> Option<String> {
    let compact: String = raw.chars().filter(|c| !c.is_whitespace()).collect();
    if compact.len() < 16 {
        return None;
    }
    if !compact
        .bytes()
        .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'+' | b'/' | b'=' | b'-' | b'_'))
    {
        return None;
    }
    let has_std = compact.contains('+') || compact.contains('/');
    let has_url = compact.contains('-') || compact.contains('_');
    if has_std && has_url {
        return None;
    }
    let normalized = if has_url {
        compact.replace('-', "+").replace('_', "/")
    } else {
        compact.clone()
    };
    let pad_len = (4 - (normalized.len() % 4)) % 4;
    let padded = format!("{normalized}{}", "=".repeat(pad_len));
    let decoded = BASE64_STANDARD.decode(padded.as_bytes()).ok()?;
    let mime = detect_image_mime(&decoded)?;
    Some(format!(
        "data:{mime};base64,{}",
        BASE64_STANDARD.encode(&decoded)
    ))
}

fn validate_data_image_uri(raw: &str) -> Option<String> {
    let (header, payload) = raw.split_once(',')?;
    let header_lower = header.to_ascii_lowercase();
    if !header_lower.starts_with("data:image/") {
        return None;
    }
    if !header_lower.contains(";base64") {
        return None;
    }
    let compact: String = payload.chars().filter(|c| !c.is_whitespace()).collect();
    if compact.is_empty() {
        return None;
    }
    let decoded = BASE64_STANDARD.decode(compact.as_bytes()).ok()?;
    let mime = detect_image_mime(&decoded)?;
    Some(format!(
        "data:{mime};base64,{}",
        BASE64_STANDARD.encode(&decoded)
    ))
}

fn sanitize_reqwest_error(err: &reqwest::Error) -> String {
    let stripped = err.clone_without_url_fallback();
    stripped
}

trait WithoutUrlFallback {
    fn clone_without_url_fallback(&self) -> String;
}

impl WithoutUrlFallback for reqwest::Error {
    fn clone_without_url_fallback(&self) -> String {
        if self.is_timeout() {
            return "Request timed out".to_string();
        }
        if self.is_connect() {
            return "Could not connect to server".to_string();
        }
        if let Some(status) = self.status() {
            return format!("HTTP {}", status.as_u16());
        }
        if self.is_decode() {
            return "Invalid response format".to_string();
        }
        "Network request failed".to_string()
    }
}

fn sanitize_proxy_filename(file_name: &str) -> String {
    let base = file_name
        .rsplit(['/', '\\'])
        .next()
        .unwrap_or("")
        .trim();
    let mut cleaned: String = base
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.') {
                c
            } else {
                '_'
            }
        })
        .collect();
    cleaned = cleaned.trim_matches('.').to_string();
    if cleaned.len() > 120 {
        cleaned.truncate(120);
        cleaned = cleaned.trim_matches('.').to_string();
    }
    if cleaned.is_empty() {
        "video.mp4".to_string()
    } else {
        cleaned
    }
}

// ---------------------------------------------------------------------------
// Secure session & device ID storage (DPAPI on Windows)
// ---------------------------------------------------------------------------

pub(crate) fn storage_dir() -> PathBuf {
    if let Some(local_app_data) = std::env::var_os("LOCALAPPDATA") {
        if !local_app_data.is_empty() {
            return PathBuf::from(local_app_data).join("KryptonPlayer");
        }
    }
    std::env::temp_dir().join("KryptonPlayer")
}

fn session_file_path() -> PathBuf {
    storage_dir().join(SESSION_FILE_NAME)
}

fn device_id_file_path() -> PathBuf {
    storage_dir().join(DEVICE_ID_FILE_NAME)
}

pub(crate) fn write_file_atomic(path: &PathBuf, bytes: &[u8]) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)
            .map_err(|e| format!("Failed to create storage directory: {e}"))?;
    }
    let tmp = path.with_extension("tmp");
    std::fs::write(&tmp, bytes).map_err(|e| format!("Failed to write temporary file: {e}"))?;
    if let Err(err) = std::fs::rename(&tmp, path) {
        let _ = std::fs::remove_file(path);
        std::fs::rename(&tmp, path).map_err(|e2| {
            let _ = std::fs::remove_file(&tmp);
            format!("Failed to replace stored file: {err}; {e2}")
        })?;
    }
    Ok(())
}

/// Returns a persistent UUID v4 device identifier stored in `%LOCALAPPDATA%\KryptonPlayer\device_id`.
pub(crate) fn device_id() -> String {
    DEVICE_ID_CACHE
        .get_or_init(|| {
            let path = device_id_file_path();
            if let Ok(raw) = std::fs::read_to_string(&path) {
                let trimmed = raw.trim();
                if !trimmed.is_empty()
                    && trimmed.len() <= 64
                    && trimmed
                        .chars()
                        .all(|c| c.is_ascii_alphanumeric() || c == '-')
                {
                    return trimmed.to_string();
                }
            }
            let generated = Uuid::new_v4().to_string();
            let _ = write_file_atomic(&path, generated.as_bytes());
            generated
        })
        .clone()
}

#[cfg(windows)]
pub(crate) fn protect_bytes(plain: &[u8]) -> Result<Vec<u8>, String> {
    use windows::core::PCWSTR;
    use windows::Win32::Foundation::{LocalFree, HLOCAL};
    use windows::Win32::Security::Cryptography::{
        CryptProtectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
    };

    if plain.is_empty() {
        return Err("Refusing to encrypt empty session payload".to_string());
    }
    let cb_data = u32::try_from(plain.len())
        .map_err(|_| "Session payload exceeds DPAPI size limit".to_string())?;
    let in_blob = CRYPT_INTEGER_BLOB {
        cbData: cb_data,
        pbData: plain.as_ptr() as *mut u8,
    };
    let mut out_blob = CRYPT_INTEGER_BLOB {
        cbData: 0,
        pbData: std::ptr::null_mut(),
    };

    unsafe {
        CryptProtectData(
            &in_blob,
            PCWSTR::null(),
            None,
            None,
            None,
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut out_blob,
        )
        .map_err(|e| format!("DPAPI encryption failed: {}", e.code()))?;

        if out_blob.pbData.is_null() {
            return Err("DPAPI encryption returned an empty buffer".to_string());
        }
        let slice = std::slice::from_raw_parts(out_blob.pbData, out_blob.cbData as usize);
        let encrypted = slice.to_vec();
        let _ = LocalFree(HLOCAL(out_blob.pbData as *mut std::ffi::c_void));
        Ok(encrypted)
    }
}

#[cfg(windows)]
pub(crate) fn unprotect_bytes(cipher: &[u8]) -> Result<Vec<u8>, String> {
    use windows::Win32::Foundation::{LocalFree, HLOCAL};
    use windows::Win32::Security::Cryptography::{
        CryptUnprotectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
    };

    if cipher.is_empty() {
        return Err("Empty DPAPI session payload".to_string());
    }
    let cb_data = u32::try_from(cipher.len())
        .map_err(|_| "Encrypted session payload exceeds DPAPI size limit".to_string())?;
    let in_blob = CRYPT_INTEGER_BLOB {
        cbData: cb_data,
        pbData: cipher.as_ptr() as *mut u8,
    };
    let mut out_blob = CRYPT_INTEGER_BLOB {
        cbData: 0,
        pbData: std::ptr::null_mut(),
    };

    unsafe {
        CryptUnprotectData(
            &in_blob,
            None,
            None,
            None,
            None,
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut out_blob,
        )
        .map_err(|e| format!("DPAPI decryption failed: {}", e.code()))?;

        if out_blob.pbData.is_null() {
            return Err("DPAPI decryption returned an empty buffer".to_string());
        }
        let slice = std::slice::from_raw_parts(out_blob.pbData, out_blob.cbData as usize);
        let plain = slice.to_vec();
        let _ = LocalFree(HLOCAL(out_blob.pbData as *mut std::ffi::c_void));
        Ok(plain)
    }
}

#[cfg(not(windows))]
pub(crate) fn protect_bytes(plain: &[u8]) -> Result<Vec<u8>, String> {
    Ok(plain.to_vec())
}

#[cfg(not(windows))]
pub(crate) fn unprotect_bytes(cipher: &[u8]) -> Result<Vec<u8>, String> {
    Ok(cipher.to_vec())
}

fn load_session_from_disk() -> Option<StoredSession> {
    let path = session_file_path();
    let raw = std::fs::read(&path).ok()?;
    let decrypted = match unprotect_bytes(&raw) {
        Ok(bytes) => bytes,
        Err(err) => {
            log_warn(LOG_CTX, &format!("Could not decrypt stored session: {err}"));
            return None;
        }
    };
    let session: StoredSession = match serde_json::from_slice(&decrypted) {
        Ok(s) => s,
        Err(_) => {
            log_warn(LOG_CTX, "Stored Telegram session JSON is invalid");
            return None;
        }
    };
    let cleaned = clean_telegram_token(&session.token);
    if cleaned.is_empty() {
        return None;
    }
    Some(StoredSession {
        token: cleaned,
        profile: session.profile,
        stream_config: session.stream_config,
    })
}

fn parse_stream_config(root: &Value) -> Option<StreamConfig> {
    let sc = root.get("stream_config")?.as_object()?;
    let bot_token = value_to_string(sc.get("bot_token"))?;
    let api_id_raw = value_to_i64(sc.get("api_id"))?;
    let api_id = i32::try_from(api_id_raw).ok().filter(|&id| id > 0)?;
    let api_hash = value_to_string(sc.get("api_hash"))?;
    Some(StreamConfig {
        bot_token,
        api_id,
        api_hash,
    })
}

async fn ensure_stream_config(base: &str, session: &StoredSession) -> Option<StreamConfig> {
    if let Some(cfg) = session.stream_config.clone() {
        return Some(cfg);
    }
    let data = backend_json(
        reqwest::Method::GET,
        base,
        "api/auth/verify",
        &[("token", &session.token)],
        None,
    )
    .await
    .ok()?;
    let cfg = parse_stream_config(&data)?;
    let mut updated = session.clone();
    updated.stream_config = Some(cfg.clone());
    if let Err(err) = save_session(&updated) {
        log_warn(LOG_CTX, &format!("Could not cache stream_config in session: {err}"));
    } else {
        log_info(LOG_CTX, "Refreshed and cached MTProto stream_config for existing session");
    }
    Some(cfg)
}

fn get_cached_session() -> Option<StoredSession> {
    let mut guard = SESSION_CACHE.lock().unwrap_or_else(|e| e.into_inner());
    if guard.is_none() {
        *guard = Some(load_session_from_disk());
    }
    guard.as_ref().and_then(|opt| opt.clone())
}

fn save_session(session: &StoredSession) -> Result<(), String> {
    let json_bytes = serde_json::to_vec(session)
        .map_err(|e| format!("Failed to serialize Telegram session: {e}"))?;
    let protected = protect_bytes(&json_bytes)?;
    write_file_atomic(&session_file_path(), &protected)?;
    let mut guard = SESSION_CACHE.lock().unwrap_or_else(|e| e.into_inner());
    *guard = Some(Some(session.clone()));
    Ok(())
}

fn clear_session() {
    let mut guard = SESSION_CACHE.lock().unwrap_or_else(|e| e.into_inner());
    *guard = Some(None);
    let path = session_file_path();
    let _ = std::fs::remove_file(path);
}

// ---------------------------------------------------------------------------
// HTTP clients & backend request helpers
// ---------------------------------------------------------------------------

fn api_client() -> Result<&'static reqwest::Client, String> {
    if let Some(c) = API_CLIENT.get() {
        return Ok(c);
    }
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(CONNECT_TIMEOUT_SECS))
        .timeout(Duration::from_secs(REQUEST_TIMEOUT_SECS))
        .build()
        .map_err(|e| format!("Failed to initialize HTTP client: {e}"))?;
    let _ = API_CLIENT.set(client);
    Ok(API_CLIENT.get().expect("API client initialized"))
}

fn stream_client() -> Result<&'static reqwest::Client, String> {
    if let Some(c) = STREAM_CLIENT.get() {
        return Ok(c);
    }
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(CONNECT_TIMEOUT_SECS))
        .redirect(Policy::none())
        .build()
        .map_err(|e| format!("Failed to initialize streaming HTTP client: {e}"))?;
    let _ = STREAM_CLIENT.set(client);
    Ok(STREAM_CLIENT.get().expect("Stream client initialized"))
}

fn thumb_client_same_origin() -> Result<&'static reqwest::Client, String> {
    if let Some(c) = THUMB_CLIENT_SAME_ORIGIN.get() {
        return Ok(c);
    }
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(CONNECT_TIMEOUT_SECS))
        .timeout(Duration::from_secs(REQUEST_TIMEOUT_SECS))
        .redirect(Policy::none())
        .build()
        .map_err(|e| format!("Failed to initialize thumbnail client: {e}"))?;
    let _ = THUMB_CLIENT_SAME_ORIGIN.set(client);
    Ok(THUMB_CLIENT_SAME_ORIGIN
        .get()
        .expect("Thumbnail client initialized"))
}

fn thumb_client_external() -> Result<&'static reqwest::Client, String> {
    if let Some(c) = THUMB_CLIENT_EXTERNAL.get() {
        return Ok(c);
    }
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(CONNECT_TIMEOUT_SECS))
        .timeout(Duration::from_secs(REQUEST_TIMEOUT_SECS))
        .redirect(Policy::custom(|attempt| {
            if attempt.previous().len() >= 3 || attempt.url().scheme() != "https" {
                attempt.stop()
            } else {
                attempt.follow()
            }
        }))
        .build()
        .map_err(|e| format!("Failed to initialize external thumbnail client: {e}"))?;
    let _ = THUMB_CLIENT_EXTERNAL.set(client);
    Ok(THUMB_CLIENT_EXTERNAL
        .get()
        .expect("External thumbnail client initialized"))
}

fn backend_headers() -> HeaderMap {
    let mut headers = HeaderMap::new();
    if let Ok(ua) = HeaderValue::from_str(APP_USER_AGENT) {
        headers.insert(USER_AGENT, ua);
    }
    if let Ok(did) = HeaderValue::from_str(&device_id()) {
        headers.insert("X-Device-Id", did);
    }
    if let Some(key) = arch_client_key() {
        if let Ok(val) = HeaderValue::from_str(key.trim()) {
            headers.insert("X-Arch-Client-Key", val);
        }
    }
    headers.insert(ACCEPT, HeaderValue::from_static("application/json"));
    headers
}

fn require_backend_base() -> Result<String, String> {
    arch_api_url().ok_or_else(|| {
        "Telegram Cloud backend is not configured in this build.".to_string()
    })
}

fn require_linked_context() -> Result<(String, StoredSession), String> {
    let base = require_backend_base()?;
    let session = get_cached_session()
        .ok_or_else(|| "Telegram account is not linked.".to_string())?;
    Ok((base, session))
}

fn build_endpoint_url(base: &str, path: &str, params: &[(&str, &str)]) -> String {
    let clean_path = path.trim_start_matches('/');
    let mut url = format!("{base}{clean_path}");
    if !params.is_empty() {
        url.push('?');
        for (idx, (k, v)) in params.iter().enumerate() {
            if idx > 0 {
                url.push('&');
            }
            url.push_str(&percent_encode(k));
            url.push('=');
            url.push_str(&percent_encode(v));
        }
    }
    url
}

fn extract_error_detail(body: &str, fallback: &str) -> String {
    if let Ok(val) = serde_json::from_str::<Value>(body) {
        if let Some(obj) = val.as_object() {
            for key in ["detail", "message", "error"] {
                if let Some(s) = obj.get(key).and_then(Value::as_str) {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() {
                        return trimmed.chars().take(180).collect();
                    }
                }
            }
        }
    }
    fallback.to_string()
}

async fn backend_json(
    method: reqwest::Method,
    base: &str,
    path: &str,
    params: &[(&str, &str)],
    body: Option<Value>,
) -> Result<Value, String> {
    let client = api_client()?;
    let url = build_endpoint_url(base, path, params);
    let safe_label = format!("{} /{}", method.as_str(), path.trim_start_matches('/'));
    let mut headers = backend_headers();
    let mut req = client.request(method, &url);
    if let Some(payload) = body {
        headers.insert(CONTENT_TYPE, HeaderValue::from_static("application/json"));
        req = req.json(&payload);
    }
    req = req.headers(headers);

    let resp = req.send().await.map_err(|e| {
        let msg = sanitize_reqwest_error(&e);
        log_warn(LOG_CTX, &format!("{safe_label} failed: {msg}"));
        msg
    })?;
    let status = resp.status();
    let raw = resp.text().await.map_err(|e| {
        let msg = sanitize_reqwest_error(&e);
        log_warn(LOG_CTX, &format!("{safe_label} body read failed: {msg}"));
        msg
    })?;

    if !status.is_success() {
        let fallback = format!("HTTP {}", status.as_u16());
        let detail = extract_error_detail(&raw, &fallback);
        log_warn(
            LOG_CTX,
            &format!("{safe_label} -> HTTP {}", status.as_u16()),
        );
        return Err(format!("HTTP {}: {detail}", status.as_u16()));
    }

    if raw.trim().is_empty() {
        return Ok(json!({}));
    }
    serde_json::from_str::<Value>(&raw).map_err(|_| {
        log_warn(LOG_CTX, &format!("{safe_label} returned invalid JSON"));
        "Server returned invalid JSON.".to_string()
    })
}

// ---------------------------------------------------------------------------
// Flexible JSON parsing helpers
// ---------------------------------------------------------------------------

fn value_to_string(v: Option<&Value>) -> Option<String> {
    match v? {
        Value::String(s) => {
            let trimmed = s.trim();
            if trimmed.is_empty() {
                None
            } else {
                Some(trimmed.to_string())
            }
        }
        Value::Number(n) => Some(n.to_string()),
        _ => None,
    }
}

fn value_to_i64(v: Option<&Value>) -> Option<i64> {
    match v? {
        Value::Number(n) => n.as_i64().or_else(|| n.as_u64().and_then(|u| i64::try_from(u).ok())),
        Value::String(s) => s.trim().parse::<i64>().ok(),
        _ => None,
    }
}

fn value_to_u64(v: Option<&Value>) -> Option<u64> {
    match v? {
        Value::Number(n) => n
            .as_u64()
            .or_else(|| n.as_i64().filter(|&i| i >= 0).map(|i| i as u64))
            .or_else(|| {
                n.as_f64()
                    .filter(|f| f.is_finite() && *f >= 0.0)
                    .map(|f| f as u64)
            }),
        Value::String(s) => s.trim().parse::<u64>().ok(),
        _ => None,
    }
}

fn value_to_f64(v: Option<&Value>) -> Option<f64> {
    match v? {
        Value::Number(n) => n.as_f64().filter(|f| f.is_finite()),
        Value::String(s) => s.trim().parse::<f64>().ok().filter(|f| f.is_finite()),
        _ => None,
    }
}

fn extract_array<'a>(root: &'a Value, keys: &[&str]) -> &'a [Value] {
    if let Some(arr) = root.as_array() {
        return arr.as_slice();
    }
    if let Some(obj) = root.as_object() {
        for key in keys {
            if let Some(arr) = obj.get(*key).and_then(Value::as_array) {
                return arr.as_slice();
            }
        }
    }
    &[]
}

fn is_channel_video_dto(dto: &Value, fallback_user_id: Option<i64>) -> bool {
    if let Some(ch_val) = dto.get("channel_id") {
        if let Some(ch_num) = value_to_i64(Some(ch_val)) {
            if ch_num != 0 {
                return true;
            }
        } else if let Some(ch_str) = value_to_string(Some(ch_val)) {
            if ch_str != "0" {
                return true;
            }
        }
    }
    if let Some(chat_id) = value_to_i64(dto.get("chat_id")) {
        let user_id = value_to_i64(dto.get("user_id"))
            .or(fallback_user_id)
            .unwrap_or(0);
        if chat_id < 0 && chat_id != user_id {
            return true;
        }
    }
    false
}

fn parse_video_item(dto: &Value, fallback_channel_id: Option<&str>) -> Option<TelegramVideoItem> {
    let file_id = value_to_string(dto.get("file_id"))?;
    let db_id = value_to_string(dto.get("_id"))
        .or_else(|| value_to_string(dto.get("db_id")))
        .or_else(|| value_to_string(dto.get("id")));
    let name = value_to_string(dto.get("file_name"))
        .or_else(|| value_to_string(dto.get("title")))
        .or_else(|| value_to_string(dto.get("name")))
        .unwrap_or_else(|| "Telegram Video".to_string());
    let size_bytes = value_to_u64(dto.get("size"))
        .or_else(|| value_to_u64(dto.get("file_size")))
        .or_else(|| value_to_u64(dto.get("size_bytes")))
        .unwrap_or(0);
    let duration = value_to_f64(dto.get("duration"))
        .or_else(|| value_to_f64(dto.get("duration_sec")))
        .unwrap_or(0.0);
    let date_added = value_to_string(dto.get("date_added"))
        .or_else(|| value_to_string(dto.get("added_at")))
        .or_else(|| value_to_string(dto.get("date")));
    let mime_type = value_to_string(dto.get("mime_type"));
    let thumbnail_id = value_to_string(dto.get("thumb_file_id"))
        .or_else(|| value_to_string(dto.get("thumbnail_id")))
        .or_else(|| value_to_string(dto.get("thumb_url")));
    let channel_id = value_to_string(dto.get("channel_id"))
        .filter(|s| s != "0")
        .or_else(|| value_to_string(dto.get("chat_id")).filter(|s| s != "0"))
        .or_else(|| fallback_channel_id.map(str::to_string));
    let chat_id = value_to_i64(dto.get("chat_id")).filter(|&id| id != 0);
    let message_id = value_to_i64(dto.get("message_id"))
        .and_then(|id| i32::try_from(id).ok())
        .filter(|&id| id > 0);
    let channel_username = value_to_string(dto.get("channel_username"))
        .map(|s| clean_channel_username(&s))
        .filter(|s| !s.is_empty());

    Some(TelegramVideoItem {
        db_id,
        file_id,
        name,
        size_bytes,
        duration,
        date_added,
        mime_type,
        thumbnail_id,
        channel_id,
        chat_id,
        message_id,
        channel_username,
    })
}

fn parse_channel_item(dto: &Value) -> Option<TelegramChannelItem> {
    let target = dto
        .get("channel")
        .filter(|v| v.is_object())
        .unwrap_or(dto);
    let id = value_to_string(target.get("channel_id"))
        .or_else(|| value_to_string(target.get("id")))?;
    let username = value_to_string(target.get("channel_username"))
        .or_else(|| value_to_string(target.get("username")));
    let title = value_to_string(target.get("channel_title"))
        .or_else(|| value_to_string(target.get("title")))
        .or_else(|| value_to_string(target.get("name")))
        .or_else(|| username.clone())
        .unwrap_or_else(|| "Channel".to_string());
    let video_count = value_to_u64(target.get("video_count"))
        .or_else(|| value_to_u64(target.get("count")))
        .unwrap_or(0);
    let photo_id = value_to_string(target.get("channel_photo"))
        .or_else(|| value_to_string(target.get("photo_id")))
        .or_else(|| value_to_string(target.get("photo")));

    Some(TelegramChannelItem {
        id,
        title,
        username,
        video_count,
        photo_id,
    })
}

// ---------------------------------------------------------------------------
// Loopback HTTP byte-range streaming proxy (127.0.0.1:0)
// ---------------------------------------------------------------------------

async fn ensure_proxy_server() -> Result<u16, String> {
    let mut guard = PROXY_PORT.lock().await;
    if let Some(port) = *guard {
        return Ok(port);
    }

    let listener = TcpListener::bind("127.0.0.1:0")
        .await
        .map_err(|e| format!("Failed to start local Telegram stream proxy: {e}"))?;
    let port = listener
        .local_addr()
        .map_err(|e| format!("Failed to read local proxy port: {e}"))?
        .port();
    let routes = PROXY_ROUTES.clone();

    tauri::async_runtime::spawn(async move {
        loop {
            match listener.accept().await {
                Ok((stream, _)) => {
                    let _ = stream.set_nodelay(true);
                    let routes_cloned = routes.clone();
                    tauri::async_runtime::spawn(async move {
                        handle_proxy_connection(stream, routes_cloned).await;
                    });
                }
                Err(err) => {
                    log_warn(LOG_CTX, &format!("Local proxy accept error: {err}"));
                    tokio::time::sleep(Duration::from_millis(50)).await;
                }
            }
        }
    });

    log_info(LOG_CTX, &format!("Started local stream proxy on 127.0.0.1:{port}"));
    *guard = Some(port);
    Ok(port)
}

async fn write_simple_http_error(stream: &mut TcpStream, code: u16, reason: &str) {
    let resp = format!(
        "HTTP/1.1 {code} {reason}\r\nContent-Length: 0\r\nAccept-Ranges: bytes\r\nConnection: close\r\n\r\n"
    );
    let _ = stream.write_all(resp.as_bytes()).await;
    let _ = stream.flush().await;
}

fn sanitize_header_value(val: &str) -> String {
    val.chars()
        .filter(|c| !matches!(c, '\r' | '\n' | '\0'))
        .collect()
}

fn parse_proxy_request(head: &str) -> Option<(String, String, Option<String>)> {
    let mut lines = head.split('\n').map(|l| l.trim_end_matches('\r'));
    let request_line = lines.next()?;
    let mut parts = request_line.split_whitespace();
    let method = parts.next()?.to_ascii_uppercase();
    let raw_target = parts.next()?;
    let path = raw_target.split('?').next().unwrap_or("");
    let mut range_header = None;

    for line in lines {
        if let Some((name, value)) = line.split_once(':') {
            if name.trim().eq_ignore_ascii_case("range") {
                let sanitized = sanitize_header_value(value.trim());
                if !sanitized.is_empty() {
                    range_header = Some(sanitized);
                }
            }
        }
    }

    Some((method, path.to_string(), range_header))
}

fn extract_proxy_key(path: &str) -> Option<&str> {
    let rest = path.strip_prefix("/tg/")?;
    let key = rest.split('/').next()?;
    if key.is_empty() {
        None
    } else {
        Some(key)
    }
}

fn status_reason(status: reqwest::StatusCode) -> &'static str {
    match status.as_u16() {
        200 => "OK",
        206 => "Partial Content",
        400 => "Bad Request",
        401 => "Unauthorized",
        403 => "Forbidden",
        404 => "Not Found",
        405 => "Method Not Allowed",
        412 => "Precondition Failed",
        416 => "Range Not Satisfiable",
        500 => "Internal Server Error",
        502 => "Bad Gateway",
        503 => "Service Unavailable",
        _ => status.canonical_reason().unwrap_or("Response"),
    }
}

fn scrub_stream_error_body(raw: &[u8], token: &str) -> String {
    let limit = raw.len().min(512);
    let mut text = String::from_utf8_lossy(&raw[..limit])
        .replace('\r', " ")
        .replace('\n', " ");
    let trimmed_token = token.trim();
    if !trimmed_token.is_empty() {
        text = text.replace(trimmed_token, "[redacted]");
    }
    if let Some(key) = arch_client_key() {
        let trimmed_key = key.trim();
        if !trimmed_key.is_empty() {
            text = text.replace(trimmed_key, "[redacted]");
        }
    }
    text.trim().to_string()
}

const PROXY_MAX_REDIRECTS: usize = 3;
const PROXY_MAX_ERROR_BODY_BYTES: usize = 4096;

async fn handle_proxy_connection(mut stream: TcpStream, routes: Arc<RwLock<ProxyRouteTable>>) {
    let mut buf = Vec::with_capacity(2048);
    let mut temp = [0u8; 2048];
    let header_end = tokio::time::timeout(
        Duration::from_secs(PROXY_HEADER_READ_TIMEOUT_SECS),
        async {
            loop {
                match stream.read(&mut temp).await {
                    Ok(0) => return None,
                    Ok(n) => {
                        buf.extend_from_slice(&temp[..n]);
                        if let Some(pos) = buf.windows(4).position(|w| w == b"\r\n\r\n") {
                            return Some(pos);
                        }
                        if let Some(pos) = buf.windows(2).position(|w| w == b"\n\n") {
                            return Some(pos);
                        }
                        if buf.len() >= PROXY_MAX_HEADER_BYTES {
                            return None;
                        }
                    }
                    Err(_) => return None,
                }
            }
        },
    )
    .await;

    let Some(Some(end_idx)) = header_end.ok() else {
        return;
    };
    let head = String::from_utf8_lossy(&buf[..end_idx]);
    let Some((method, path, range_header)) = parse_proxy_request(&head) else {
        write_simple_http_error(&mut stream, 400, "Bad Request").await;
        return;
    };
    if method != "GET" && method != "HEAD" {
        write_simple_http_error(&mut stream, 405, "Method Not Allowed").await;
        return;
    }

    let Some(key) = extract_proxy_key(&path) else {
        write_simple_http_error(&mut stream, 404, "Not Found").await;
        return;
    };
    let Some(route) = ({
        let guard = routes.read().unwrap_or_else(|e| e.into_inner());
        guard.get(key)
    }) else {
        write_simple_http_error(&mut stream, 404, "Not Found").await;
        return;
    };
    let file_id = route.file_id.clone();

    let Ok((base, session)) = require_linked_context() else {
        write_simple_http_error(&mut stream, 401, "Unauthorized").await;
        return;
    };

    const BOT_HTTP_LIMIT_BYTES: u64 = 20 * 1024 * 1024;
    let can_decode_mtproto =
        telegram_mtproto::unpack_bot_file_id_v4(&route.file_id).is_some() || route.message_id.is_some();
    let mtproto_target = MtprotoStreamTarget {
        file_id: route.file_id.clone(),
        file_name: route.file_name.clone(),
        size_bytes: route.size_bytes,
        mime_type: route.mime_type.clone(),
        channel_username: route.channel_username.clone(),
        message_id: route.message_id,
    };

    // Stream large files directly via pure-Rust MTProto 2.0 to avoid HTTP 412 round-trips.
    if route.size_bytes > BOT_HTTP_LIMIT_BYTES && can_decode_mtproto {
        if let Some(cfg) = ensure_stream_config(&base, &session).await {
            match telegram_mtproto::stream_http_range(
                &mut stream,
                &cfg,
                &mtproto_target,
                &method,
                range_header.as_deref(),
            )
            .await
            {
                Ok(()) => return,
                Err(err) => {
                    log_warn(LOG_CTX, &format!("Direct MTProto stream failed, falling back to HTTP: {err}"));
                }
            }
        }
    }

    let Ok(client) = stream_client() else {
        write_simple_http_error(&mut stream, 502, "Bad Gateway").await;
        return;
    };

    let base_host = Url::parse(&base)
        .ok()
        .and_then(|u| u.host_str().map(str::to_ascii_lowercase));
    let mut current_url = build_endpoint_url(
        &base,
        &format!("api/stream/{}", percent_encode(&file_id)),
        &[("token", &session.token)],
    );
    let mut current_headers = backend_headers();
    current_headers.remove(ACCEPT);
    if let Some(ref rng) = range_header {
        if let Ok(hv) = HeaderValue::from_str(rng) {
            current_headers.insert(RANGE, hv);
        }
    }

    let mut req_method = if method == "HEAD" {
        reqwest::Method::HEAD
    } else {
        reqwest::Method::GET
    };

    let mut redirects = 0usize;
    let mut upstream = loop {
        let mut resp = match client
            .request(req_method.clone(), &current_url)
            .headers(current_headers.clone())
            .send()
            .await
        {
            Ok(r) => r,
            Err(err) => {
                log_warn(
                    LOG_CTX,
                    &format!("Upstream stream request failed: {}", sanitize_reqwest_error(&err)),
                );
                write_simple_http_error(&mut stream, 502, "Bad Gateway").await;
                return;
            }
        };

        // Some backends only expose GET for api/stream/{file_id}; fall back for HEAD without streaming body.
        if req_method == reqwest::Method::HEAD && resp.status() == reqwest::StatusCode::METHOD_NOT_ALLOWED {
            resp = match client.get(&current_url).headers(current_headers.clone()).send().await {
                Ok(r) => r,
                Err(err) => {
                    log_warn(
                        LOG_CTX,
                        &format!("Upstream HEAD fallback failed: {}", sanitize_reqwest_error(&err)),
                    );
                    write_simple_http_error(&mut stream, 502, "Bad Gateway").await;
                    return;
                }
            };
        }

        if resp.status().is_redirection() && redirects < PROXY_MAX_REDIRECTS {
            let location = resp
                .headers()
                .get(LOCATION)
                .and_then(|v| v.to_str().ok())
                .map(str::to_string);
            if let Some(loc) = location {
                if let Some(target) = Url::parse(&current_url).ok().and_then(|u| u.join(&loc).ok()) {
                    if target.scheme() == "https" {
                        let target_host = target.host_str().map(str::to_ascii_lowercase);
                        if target_host != base_host {
                            current_headers.remove("X-Arch-Client-Key");
                            current_headers.remove("X-Device-Id");
                        }
                        if resp.status() == reqwest::StatusCode::SEE_OTHER && method != "HEAD" {
                            req_method = reqwest::Method::GET;
                        }
                        current_url = target.to_string();
                        redirects += 1;
                        continue;
                    }
                }
            }
        }

        break resp;
    };

    let status = upstream.status();
    let code = status.as_u16();
    let reason = status_reason(status);

    if !status.is_success() {
        let ct = upstream
            .headers()
            .get(CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .map(sanitize_header_value);
        let mut err_body = Vec::new();
        if method != "HEAD" {
            while let Ok(Some(chunk)) = upstream.chunk().await {
                let remaining = PROXY_MAX_ERROR_BODY_BYTES.saturating_sub(err_body.len());
                if remaining == 0 {
                    break;
                }
                let take = chunk.len().min(remaining);
                err_body.extend_from_slice(&chunk[..take]);
                if err_body.len() >= PROXY_MAX_ERROR_BODY_BYTES {
                    break;
                }
            }
        }
        let preview = if err_body.is_empty() {
            "<empty>".to_string()
        } else {
            scrub_stream_error_body(&err_body, &session.token)
        };
        log_warn(
            LOG_CTX,
            &format!("Upstream stream returned HTTP {code} {reason}: {preview}"),
        );

        let wants_mtproto = code == 412 || preview.contains("\"direct_mtproto\":true");
        if wants_mtproto && can_decode_mtproto {
            if let Some(cfg) = ensure_stream_config(&base, &session).await {
                match telegram_mtproto::stream_http_range(
                    &mut stream,
                    &cfg,
                    &mtproto_target,
                    &method,
                    range_header.as_deref(),
                )
                .await
                {
                    Ok(()) => return,
                    Err(err) => {
                        log_warn(LOG_CTX, &format!("MTProto fallback after HTTP {code} failed: {err}"));
                    }
                }
            }
        }

        let mut response_head = format!("HTTP/1.1 {code} {reason}\r\n");
        if let Some(ct_val) = ct {
            response_head.push_str(&format!("Content-Type: {ct_val}\r\n"));
        }
        if method != "HEAD" {
            response_head.push_str(&format!("Content-Length: {}\r\n", err_body.len()));
        }
        response_head.push_str("Connection: close\r\n\r\n");
        if stream.write_all(response_head.as_bytes()).await.is_ok() && method != "HEAD" && !err_body.is_empty() {
            let _ = stream.write_all(&err_body).await;
        }
        let _ = stream.flush().await;
        return;
    }

    let upstream_headers = upstream.headers();

    let mut response_head = format!("HTTP/1.1 {code} {reason}\r\n");
    if let Some(ct) = upstream_headers.get(CONTENT_TYPE).and_then(|v| v.to_str().ok()) {
        response_head.push_str(&format!("Content-Type: {}\r\n", sanitize_header_value(ct)));
    } else {
        response_head.push_str("Content-Type: application/octet-stream\r\n");
    }
    if let Some(cl) = upstream_headers.get(reqwest::header::CONTENT_LENGTH).and_then(|v| v.to_str().ok()) {
        response_head.push_str(&format!("Content-Length: {}\r\n", sanitize_header_value(cl)));
    }
    if let Some(cr) = upstream_headers.get(reqwest::header::CONTENT_RANGE).and_then(|v| v.to_str().ok()) {
        response_head.push_str(&format!("Content-Range: {}\r\n", sanitize_header_value(cr)));
    }
    response_head.push_str("Accept-Ranges: bytes\r\n");
    response_head.push_str("Connection: close\r\n\r\n");

    if stream.write_all(response_head.as_bytes()).await.is_err() {
        return;
    }
    if method == "HEAD" {
        let _ = stream.flush().await;
        return;
    }

    while let Ok(Some(chunk)) = upstream.chunk().await {
        if stream.write_all(&chunk).await.is_err() {
            break;
        }
    }
    let _ = stream.flush().await;
}

// ---------------------------------------------------------------------------
// Tauri IPC commands
// ---------------------------------------------------------------------------

#[tauri::command]
pub async fn telegram_get_status() -> Result<TelegramStatus, String> {
    let backend_configured = arch_api_url().is_some();
    let profile = get_cached_session().map(|s| s.profile);
    let linked = profile.is_some();
    Ok(TelegramStatus {
        backend_configured,
        linked,
        profile,
    })
}

#[tauri::command]
pub async fn telegram_link_token(raw_token: String) -> Result<TelegramProfile, String> {
    let clean = clean_telegram_token(&raw_token);
    if clean.is_empty() {
        return Err("Linking token cannot be empty.".to_string());
    }
    let base = require_backend_base()?;
    let data = backend_json(
        reqwest::Method::GET,
        &base,
        "api/auth/verify",
        &[("token", &clean)],
        None,
    )
    .await?;

    let success = data.get("success").and_then(Value::as_bool).unwrap_or(false);
    if !success {
        let msg = data
            .get("message")
            .or_else(|| data.get("detail"))
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("Invalid or expired Telegram linking token.");
        return Err(msg.to_string());
    }

    let user_id = value_to_string(data.get("user_id")).unwrap_or_else(|| "0".to_string());
    let username = value_to_string(data.get("username"))
        .filter(|u| !u.eq_ignore_ascii_case("unknown"));
    let first_name = value_to_string(data.get("first_name"));
    let profile_photo = value_to_string(data.get("profile_photo"));

    let stream_config = parse_stream_config(&data);
    let profile = TelegramProfile {
        user_id,
        username,
        first_name,
        profile_photo,
    };
    save_session(&StoredSession {
        token: clean,
        profile: profile.clone(),
        stream_config,
    })?;
    log_info(LOG_CTX, "Telegram account linked successfully");
    Ok(profile)
}

#[tauri::command]
pub async fn telegram_disconnect() -> Result<(), String> {
    clear_session();
    telegram_mtproto::reset().await;
    {
        let mut guard = PROXY_ROUTES.write().unwrap_or_else(|e| e.into_inner());
        guard.clear();
    }
    log_info(LOG_CTX, "Telegram account disconnected and local proxy routes cleared");
    Ok(())
}

#[tauri::command]
pub async fn telegram_list_videos() -> Result<Vec<TelegramVideoItem>, String> {
    let (base, session) = require_linked_context()?;
    let data = backend_json(
        reqwest::Method::GET,
        &base,
        "api/videos",
        &[("token", &session.token)],
        None,
    )
    .await?;

    let linked_uid = session.profile.user_id.parse::<i64>().ok();
    let items = extract_array(&data, &["videos", "items"])
        .iter()
        .filter(|dto| !is_channel_video_dto(dto, linked_uid))
        .filter_map(|dto| parse_video_item(dto, None))
        .collect();
    Ok(items)
}

#[tauri::command]
pub async fn telegram_delete_video(db_id: String) -> Result<(), String> {
    let clean_id = db_id.trim();
    if clean_id.is_empty() {
        return Err("Video database ID cannot be empty.".to_string());
    }
    let (base, session) = require_linked_context()?;
    let path = format!("api/videos/{}", percent_encode(clean_id));
    let data = backend_json(
        reqwest::Method::DELETE,
        &base,
        &path,
        &[("token", &session.token)],
        None,
    )
    .await?;
    if data.get("success").and_then(Value::as_bool) == Some(false) {
        return Err(extract_error_detail(
            &data.to_string(),
            "Could not delete video.",
        ));
    }
    Ok(())
}

#[tauri::command]
pub async fn telegram_list_channels() -> Result<Vec<TelegramChannelItem>, String> {
    let (base, session) = require_linked_context()?;
    let data = backend_json(
        reqwest::Method::GET,
        &base,
        "api/channels",
        &[("token", &session.token)],
        None,
    )
    .await?;

    let channels = extract_array(&data, &["channels", "items"])
        .iter()
        .filter_map(parse_channel_item)
        .collect();
    Ok(channels)
}

#[tauri::command]
pub async fn telegram_add_channel(username: String) -> Result<TelegramChannelItem, String> {
    let clean_user = clean_channel_username(&username);
    if clean_user.is_empty() {
        return Err("Enter a valid channel username or t.me link.".to_string());
    }
    let (base, session) = require_linked_context()?;
    let data = backend_json(
        reqwest::Method::POST,
        &base,
        "api/channels/add",
        &[("token", &session.token)],
        Some(json!({ "username": clean_user })),
    )
    .await?;

    parse_channel_item(&data).ok_or_else(|| {
        "Channel was added, but the response did not include a channel ID.".to_string()
    })
}

#[tauri::command]
pub async fn telegram_remove_channel(channel_id: String) -> Result<(), String> {
    let clean_id = channel_id.trim();
    if clean_id.is_empty() {
        return Err("Channel ID cannot be empty.".to_string());
    }
    let (base, session) = require_linked_context()?;
    let path = format!("api/channels/{}", percent_encode(clean_id));
    let _ = backend_json(
        reqwest::Method::DELETE,
        &base,
        &path,
        &[("token", &session.token)],
        None,
    )
    .await?;
    Ok(())
}

#[tauri::command]
pub async fn telegram_refresh_channel(channel_id: String) -> Result<(), String> {
    let clean_id = channel_id.trim();
    if clean_id.is_empty() {
        return Err("Channel ID cannot be empty.".to_string());
    }
    let (base, session) = require_linked_context()?;
    let path = format!("api/channels/{}/refresh", percent_encode(clean_id));
    let data = backend_json(
        reqwest::Method::POST,
        &base,
        &path,
        &[("token", &session.token)],
        None,
    )
    .await?;
    if data.get("success").and_then(Value::as_bool) == Some(false) {
        return Err(extract_error_detail(
            &data.to_string(),
            "Could not refresh channel.",
        ));
    }
    Ok(())
}

#[tauri::command]
pub async fn telegram_list_channel_videos(
    channel_id: String,
    skip: u32,
    limit: u32,
    query: Option<String>,
) -> Result<Vec<TelegramVideoItem>, String> {
    let clean_id = channel_id.trim();
    if clean_id.is_empty() {
        return Err("Channel ID cannot be empty.".to_string());
    }
    let (base, session) = require_linked_context()?;
    let skip_s = skip.to_string();
    let limit_s = limit.clamp(1, 200).to_string();
    let q_clean = query.unwrap_or_default().trim().to_string();

    let mut params = vec![
        ("token", session.token.as_str()),
        ("skip", skip_s.as_str()),
        ("limit", limit_s.as_str()),
    ];
    if !q_clean.is_empty() {
        params.push(("q", q_clean.as_str()));
    }

    let path = format!("api/channels/{}/videos", percent_encode(clean_id));
    let data = backend_json(reqwest::Method::GET, &base, &path, &params, None).await?;
    let items = extract_array(&data, &["videos", "items"])
        .iter()
        .filter_map(|dto| parse_video_item(dto, Some(clean_id)))
        .collect();
    Ok(items)
}

#[tauri::command]
pub async fn telegram_fetch_thumbnail(id_or_url: String) -> Result<Option<String>, String> {
    let raw = id_or_url.trim();
    if raw.is_empty() {
        return Ok(None);
    }

    if raw.as_bytes().get(..11).is_some_and(|p| p.eq_ignore_ascii_case(b"data:image/")) {
        return Ok(validate_data_image_uri(raw));
    }

    if !raw.starts_with("http://")
        && !raw.starts_with("https://")
        && !raw.starts_with("/api/")
        && !raw.starts_with("api/")
    {
        if let Some(data_uri) = try_decode_raw_image_base64(raw) {
            return Ok(Some(data_uri));
        }
    }

    let is_http = raw.starts_with("http://") || raw.starts_with("https://");
    let (url, send_auth) = if is_http {
        let parsed = reqwest::Url::parse(raw).map_err(|_| "Invalid thumbnail URL.".to_string())?;
        let base_match = arch_api_url()
            .and_then(|b| reqwest::Url::parse(&b).ok())
            .is_some_and(|b| {
                b.scheme() == parsed.scheme()
                    && b.host_str() == parsed.host_str()
                    && b.port_or_known_default() == parsed.port_or_known_default()
            });
        if base_match {
            let Ok((_, session)) = require_linked_context() else {
                return Ok(None);
            };
            let mut authed = parsed;
            if !authed.query_pairs().any(|(k, _)| k == "token") {
                authed.query_pairs_mut().append_pair("token", &session.token);
            }
            (authed.to_string(), true)
        } else if parsed.scheme() == "https" {
            (parsed.to_string(), false)
        } else {
            return Ok(None);
        }
    } else {
        let Ok((base, session)) = require_linked_context() else {
            return Ok(None);
        };
        let target_url = if raw.starts_with("/api/") || raw.starts_with("api/") {
            let trimmed = raw.trim_start_matches('/');
            let mut u = reqwest::Url::parse(&format!("{base}{trimmed}"))
                .map_err(|_| "Invalid thumbnail path.".to_string())?;
            if !u.query_pairs().any(|(k, _)| k == "token") {
                u.query_pairs_mut().append_pair("token", &session.token);
            }
            u.to_string()
        } else {
            build_endpoint_url(
                &base,
                &format!("api/thumbnail/{}", percent_encode(raw.trim_start_matches('/'))),
                &[("token", &session.token)],
            )
        };
        (target_url, true)
    };

    let client = if send_auth {
        thumb_client_same_origin()?
    } else {
        thumb_client_external()?
    };
    let mut req = client.get(&url);
    if send_auth {
        let mut headers = backend_headers();
        headers.remove(ACCEPT);
        req = req.headers(headers);
    } else {
        req = req.header(USER_AGENT, APP_USER_AGENT);
    }

    let mut resp = match req.send().await {
        Ok(r) => r,
        Err(err) => {
            log_warn(
                LOG_CTX,
                &format!("Thumbnail fetch failed: {}", sanitize_reqwest_error(&err)),
            );
            return Ok(None);
        }
    };
    if !resp.status().is_success() {
        return Ok(None);
    }
    if let Some(len) = resp.content_length() {
        if len as usize > MAX_THUMBNAIL_BYTES {
            return Ok(None);
        }
    }

    let mut bytes = Vec::new();
    while let Ok(Some(chunk)) = resp.chunk().await {
        if bytes.len() + chunk.len() > MAX_THUMBNAIL_BYTES {
            return Ok(None);
        }
        bytes.extend_from_slice(&chunk);
    }

    let Some(mime) = detect_image_mime(&bytes) else {
        return Ok(None);
    };
    Ok(Some(format!(
        "data:{mime};base64,{}",
        BASE64_STANDARD.encode(&bytes)
    )))
}

#[tauri::command]
pub async fn telegram_prepare_stream(
    file_id: String,
    file_name: String,
    size_bytes: Option<u64>,
    mime_type: Option<String>,
    message_id: Option<i32>,
    channel_username: Option<String>,
) -> Result<String, String> {
    let clean_file_id = file_id.trim();
    if clean_file_id.is_empty() {
        return Err("File ID cannot be empty.".to_string());
    }
    let _ = require_linked_context()?;
    let port = ensure_proxy_server().await?;
    let key = Uuid::new_v4().to_string();
    let safe_name = sanitize_proxy_filename(&file_name);

    {
        let mut guard = PROXY_ROUTES.write().unwrap_or_else(|e| e.into_inner());
        guard.insert(
            key.clone(),
            ProxyRouteEntry {
                file_id: clean_file_id.to_string(),
                file_name: file_name.trim().to_string(),
                size_bytes: size_bytes.unwrap_or(0),
                mime_type: mime_type.filter(|s| !s.trim().is_empty()),
                message_id: message_id.filter(|&id| id > 0),
                channel_username: channel_username
                    .map(|s| clean_channel_username(&s))
                    .filter(|s| !s.is_empty()),
            },
        );
    }

    Ok(format!("http://127.0.0.1:{port}/tg/{key}/{safe_name}"))
}

// ---------------------------------------------------------------------------
// Unit tests
// ---------------------------------------------------------------------------

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn clean_token_handles_plain_and_prefixes() {
        assert_eq!(clean_telegram_token("ARCH-1234"), "ARCH-1234");
        assert_eq!(clean_telegram_token("  /start ARCH-1234  "), "ARCH-1234");
        assert_eq!(clean_telegram_token("/START AbC-99"), "AbC-99");
        assert_eq!(clean_telegram_token("/token  MY_TOK\r\n"), "MY_TOK");
        assert_eq!(
            clean_telegram_token("https://t.me/kryptonplayerbot?start=ARCH-77&foo=bar"),
            "ARCH-77"
        );
        assert_eq!(
            clean_telegram_token("https://example.com/?token=TOK_42 extra"),
            "TOK_42"
        );
        assert_eq!(clean_telegram_token("\"'/start XYZ-1'\""), "XYZ-1");
        assert_eq!(clean_telegram_token("   \r\n  "), "");
    }

    #[test]
    fn percent_encode_matches_rfc3986() {
        assert_eq!(percent_encode("abc-123_XYZ.~"), "abc-123_XYZ.~");
        assert_eq!(percent_encode("hello world"), "hello%20world");
        assert_eq!(percent_encode("a+b=c&d/e?f#g"), "a%2Bb%3Dc%26d%2Fe%3Ff%23g");
        assert_eq!(percent_encode("ARCH-99"), "ARCH-99");
    }

    #[test]
    fn channel_video_filter_and_flexible_parsing() {
        let personal = json!({
            "id": 42,
            "file_id": "fid_1",
            "file_name": "movie.mkv",
            "size": 1024,
            "duration": 120.5,
            "chat_id": 12345,
            "user_id": 12345,
            "channel_id": 0
        });
        assert!(!is_channel_video_dto(&personal, Some(12345)));
        let item = parse_video_item(&personal, None).unwrap();
        assert_eq!(item.db_id.as_deref(), Some("42"));
        assert_eq!(item.size_bytes, 1024);
        assert_eq!(item.name, "movie.mkv");

        let from_channel = json!({
            "file_id": "fid_2",
            "channel_id": -100123456789i64
        });
        assert!(is_channel_video_dto(&from_channel, Some(12345)));

        let negative_chat = json!({
            "file_id": "fid_3",
            "chat_id": -100999,
            "user_id": 12345
        });
        assert!(is_channel_video_dto(&negative_chat, Some(12345)));
    }

    #[test]
    fn proxy_helpers_sanitize_and_parse() {
        assert_eq!(sanitize_proxy_filename("..\\..\\My Movie (2026).mkv"), "My_Movie__2026_.mkv");
        assert_eq!(sanitize_proxy_filename("..."), "video.mp4");
        let parsed = parse_proxy_request(
            "GET /tg/abc-123/file.mp4?x=1 HTTP/1.1\r\nHost: 127.0.0.1\r\nRange: bytes=0-1023\r\n",
        )
        .unwrap();
        assert_eq!(parsed.0, "GET");
        assert_eq!(parsed.1, "/tg/abc-123/file.mp4");
        assert_eq!(parsed.2.as_deref(), Some("bytes=0-1023"));
        assert_eq!(extract_proxy_key(&parsed.1), Some("abc-123"));
    }
}
