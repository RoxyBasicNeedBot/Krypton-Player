//! Pure-Rust Telegram MTProto 2.0 byte-range streamer powered by `grammers-client`.
//!
//! Eliminates the Windows `HTTP 412 Precondition Failed` (`direct_mtproto: true`) block
//! on Telegram My Cloud & Channel files larger than the Bot HTTP API's 20 MB limit.
//! Credentials (`bot_token`, `api_id`, `api_hash`) come from the backend's
//! `api/auth/verify` `stream_config` and MTProto DC auth keys are persisted encrypted
//! with Windows DPAPI in `%LOCALAPPDATA%\KryptonPlayer\tg_mtproto_session.dat`.

use std::collections::HashSet;
use std::net::{SocketAddrV4, SocketAddrV6};
use std::path::PathBuf;
use std::sync::{Arc, LazyLock};
use std::time::Duration;

use base64::engine::general_purpose::{STANDARD as BASE64_STANDARD, URL_SAFE_NO_PAD};
use base64::Engine as _;
use grammers_client::media::{Downloadable, Media};
use grammers_client::session::storages::MemorySession;
use grammers_client::session::types::DcOption;
use grammers_client::session::{Session, SessionData};
use grammers_client::{tl, Client, InvocationError, SenderPool};
use serde::{Deserialize, Serialize};
use tauri::async_runtime::JoinHandle;
use tokio::io::AsyncWriteExt;
use tokio::net::TcpStream;
use tokio::sync::Mutex as AsyncMutex;

use crate::logging::{log_info, log_warn};
use crate::telegram::{
    protect_bytes, storage_dir, unprotect_bytes, write_file_atomic, StreamConfig,
};

const LOG_CTX: &str = "telegram-mtproto";
const MTPROTO_SESSION_FILE: &str = "tg_mtproto_session.dat";
const CHUNK_REQUEST_SIZE: i32 = 512 * 1024;
// Telegram upload.getFile requires `offset % limit == 0` when `precise = false` (and `1 MiB % limit == 0`).
// Aligning start offsets to CHUNK_REQUEST_SIZE (512 KiB) satisfies all DC alignment rules strictly.
const MTPROTO_ALIGN: u64 = CHUNK_REQUEST_SIZE as u64;
const MAX_REFRESH_RETRIES: usize = 1;
const MAX_FLOOD_RETRIES: usize = 3;
const MAX_FLOOD_WAIT_SECS: u64 = 10;
const REQUEST_TIMEOUT_SECS: u64 = 35;

/// Decoded Bot API v4 document/video file location (`InputDocumentFileLocation` + `dc_id`).
#[derive(Clone, Debug)]
pub struct DecodedBotFileId {
    pub dc_id: i32,
    pub doc_id: i64,
    pub access_hash: i64,
    pub file_reference: Vec<u8>,
}

/// Metadata passed into the loopback HTTP range streamer for MTProto resolution & fallback.
#[derive(Clone, Debug)]
pub struct MtprotoStreamTarget {
    pub file_id: String,
    pub file_name: String,
    pub size_bytes: u64,
    pub mime_type: Option<String>,
    pub channel_username: Option<String>,
    pub message_id: Option<i32>,
}

#[derive(Serialize, Deserialize)]
struct PersistedDc {
    id: i32,
    ipv4: String,
    ipv6: String,
    auth_key_b64: Option<String>,
}

#[derive(Serialize, Deserialize)]
struct PersistedMtprotoAuth {
    fingerprint: String,
    home_dc: i32,
    dcs: Vec<PersistedDc>,
}

struct ActiveMtproto {
    fingerprint: String,
    session: Arc<MemorySession>,
    client: Client,
    copied_dcs: AsyncMutex<HashSet<i32>>,
    runner_task: JoinHandle<()>,
}

static ACTIVE_CLIENT: LazyLock<AsyncMutex<Option<ActiveMtproto>>> =
    LazyLock::new(|| AsyncMutex::new(None));

fn creds_fingerprint(cfg: &StreamConfig) -> String {
    let input = format!("{}:{}", cfg.api_id, cfg.bot_token.trim());
    blake3::hash(input.as_bytes()).to_hex().to_string()
}

fn mtproto_session_path() -> PathBuf {
    storage_dir().join(MTPROTO_SESSION_FILE)
}

fn load_session_data(fingerprint: &str) -> SessionData {
    let mut data = SessionData::default();
    let path = mtproto_session_path();
    let Ok(cipher) = std::fs::read(&path) else {
        return data;
    };
    let Ok(plain) = unprotect_bytes(&cipher) else {
        return data;
    };
    let Ok(saved) = serde_json::from_slice::<PersistedMtprotoAuth>(&plain) else {
        return data;
    };
    if saved.fingerprint != fingerprint {
        return data;
    }
    if (1..=5).contains(&saved.home_dc) {
        data.home_dc = saved.home_dc;
    }
    for dc in saved.dcs {
        let Ok(ipv4) = dc.ipv4.parse::<SocketAddrV4>() else {
            continue;
        };
        let Ok(ipv6) = dc.ipv6.parse::<SocketAddrV6>() else {
            continue;
        };
        let auth_key = dc.auth_key_b64.and_then(|b64| {
            let bytes = BASE64_STANDARD.decode(b64.as_bytes()).ok()?;
            let arr: [u8; 256] = bytes.try_into().ok()?;
            Some(arr)
        });
        data.dc_options.insert(
            dc.id,
            DcOption {
                id: dc.id,
                ipv4,
                ipv6,
                auth_key,
            },
        );
    }
    data
}

fn save_session_data(fingerprint: &str, session: &MemorySession) {
    let Ok(home_dc) = session.home_dc_id() else {
        return;
    };
    let mut dcs = Vec::new();
    for dc_id in 1..=5 {
        if let Ok(Some(opt)) = session.dc_option(dc_id) {
            dcs.push(PersistedDc {
                id: opt.id,
                ipv4: opt.ipv4.to_string(),
                ipv6: opt.ipv6.to_string(),
                auth_key_b64: opt.auth_key.map(|k| BASE64_STANDARD.encode(k)),
            });
        }
    }
    let payload = PersistedMtprotoAuth {
        fingerprint: fingerprint.to_string(),
        home_dc,
        dcs,
    };
    let Ok(json_bytes) = serde_json::to_vec(&payload) else {
        return;
    };
    if let Ok(encrypted) = protect_bytes(&json_bytes) {
        if let Err(err) = write_file_atomic(&mtproto_session_path(), &encrypted) {
            log_warn(LOG_CTX, &format!("Could not persist MTProto auth cache: {err}"));
        }
    }
}

/// Clears any active MTProto connection and persisted DPAPI auth cache (on disconnect).
pub async fn reset() {
    let mut guard = ACTIVE_CLIENT.lock().await;
    if let Some(active) = guard.take() {
        active.runner_task.abort();
    }
    let _ = std::fs::remove_file(mtproto_session_path());
}

async fn get_or_connect(cfg: &StreamConfig) -> Result<(Client, Arc<MemorySession>), String> {
    let fp = creds_fingerprint(cfg);
    let mut guard = ACTIVE_CLIENT.lock().await;

    if let Some(existing) = guard.as_ref() {
        if existing.fingerprint == fp && !existing.runner_task.inner().is_finished() {
            return Ok((existing.client.clone(), Arc::clone(&existing.session)));
        }
    }

    if let Some(old) = guard.take() {
        old.runner_task.abort();
    }

    let initial_data = load_session_data(&fp);
    let session = Arc::new(MemorySession::from(initial_data));
    let pool = SenderPool::new(Arc::clone(&session), cfg.api_id);
    let client = Client::new(pool.handle);
    let runner_task = tauri::async_runtime::spawn(pool.runner.run());

    let authorized = tokio::time::timeout(
        Duration::from_secs(REQUEST_TIMEOUT_SECS),
        client.is_authorized(),
    )
    .await
    .map_err(|_| "MTProto authorization check timed out".to_string())?
    .map_err(|e| format!("MTProto authorization check failed: {e}"))?;

    if !authorized {
        log_info(LOG_CTX, "Signing into Telegram MTProto as configured stream bot...");
        tokio::time::timeout(
            Duration::from_secs(REQUEST_TIMEOUT_SECS),
            client.bot_sign_in(cfg.bot_token.trim(), cfg.api_hash.trim()),
        )
        .await
        .map_err(|_| "MTProto bot sign-in timed out".to_string())?
        .map_err(|e| format!("MTProto bot sign-in failed: {e}"))?;
        save_session_data(&fp, &session);
        log_info(LOG_CTX, "MTProto bot session authorized and cached with DPAPI");
    }

    let client_clone = client.clone();
    let session_clone = Arc::clone(&session);
    *guard = Some(ActiveMtproto {
        fingerprint: fp,
        session,
        client,
        copied_dcs: AsyncMutex::new(HashSet::new()),
        runner_task,
    });

    Ok((client_clone, session_clone))
}

async fn ensure_dc_auth(
    cfg: &StreamConfig,
    client: &Client,
    session: &Arc<MemorySession>,
    target_dc: i32,
) -> Result<(), String> {
    let home_dc = session
        .home_dc_id()
        .map_err(|e| format!("Session home DC error: {e}"))?;
    if target_dc == home_dc {
        return Ok(());
    }

    // Track copied DCs globally per active session to avoid repeated export/import RPCs.
    {
        let guard = ACTIVE_CLIENT.lock().await;
        if let Some(active) = guard.as_ref() {
            if active.copied_dcs.lock().await.contains(&target_dc) {
                return Ok(());
            }
        }
    }

    let exported = tokio::time::timeout(
        Duration::from_secs(REQUEST_TIMEOUT_SECS),
        client.invoke(&tl::functions::auth::ExportAuthorization { dc_id: target_dc }),
    )
    .await
    .map_err(|_| "ExportAuthorization timed out".to_string())?
    .map_err(|e| format!("ExportAuthorization failed: {e}"))?;

    let tl::enums::auth::ExportedAuthorization::Authorization(auth_data) = exported;

    tokio::time::timeout(
        Duration::from_secs(REQUEST_TIMEOUT_SECS),
        client.invoke_in_dc(
            target_dc,
            &tl::functions::auth::ImportAuthorization {
                id: auth_data.id,
                bytes: auth_data.bytes,
            },
        ),
    )
    .await
    .map_err(|_| "ImportAuthorization timed out".to_string())?
    .map_err(|e| format!("ImportAuthorization failed: {e}"))?;

    let fp = creds_fingerprint(cfg);
    {
        let guard = ACTIVE_CLIENT.lock().await;
        if let Some(active) = guard.as_ref() {
            active.copied_dcs.lock().await.insert(target_dc);
        }
    }
    save_session_data(&fp, session);
    Ok(())
}

// ---------------------------------------------------------------------------
// Bot API v4 file_id decoder (exact port of linux/src/telegram_mtproto.py)
// ---------------------------------------------------------------------------

fn rle_decode(data: &[u8]) -> Option<Vec<u8>> {
    let mut out = Vec::with_capacity(data.len() + 16);
    let mut i = 0usize;
    while i < data.len() {
        let byte = data[i];
        if byte == 0 {
            let count = *data.get(i + 1)? as usize;
            out.resize(out.len() + count, 0);
            i += 2;
        } else {
            out.push(byte);
            i += 1;
        }
    }
    Some(out)
}

/// Decodes a Telegram Bot API v4 document/video `file_id` into its MTProto coordinates.
pub fn unpack_bot_file_id_v4(file_id: &str) -> Option<DecodedBotFileId> {
    let clean = file_id.trim().trim_end_matches('=');
    if clean.is_empty() {
        return None;
    }
    let compressed = URL_SAFE_NO_PAD.decode(clean.as_bytes()).ok()?;
    let raw = rle_decode(&compressed)?;
    if raw.len() < 26 || raw[raw.len() - 1] != 4 {
        return None;
    }

    let type_id = i32::from_le_bytes(raw.get(0..4)?.try_into().ok()?);
    let dc_id = i32::from_le_bytes(raw.get(4..8)?.try_into().ok()?);
    if !(1..=100).contains(&dc_id) {
        return None;
    }

    let has_web = (type_id & (1 << 24)) != 0;
    let has_ref = (type_id & (1 << 25)) != 0;
    let clean_type = type_id & 0x00FF_FFFF;
    if has_web || !matches!(clean_type, 3 | 4 | 5 | 8 | 9 | 10 | 13 | 17) {
        return None;
    }

    let mut pos = 8usize;
    let mut file_reference = Vec::new();
    if has_ref {
        let first = *raw.get(pos)?;
        let (hdr, ref_len) = if first < 254 {
            (1usize, first as usize)
        } else if first == 254 {
            let b1 = *raw.get(pos + 1)? as usize;
            let b2 = *raw.get(pos + 2)? as usize;
            let b3 = *raw.get(pos + 3)? as usize;
            (4usize, b1 | (b2 << 8) | (b3 << 16))
        } else {
            return None;
        };
        let end = pos.checked_add(hdr)?.checked_add(ref_len)?;
        if end > raw.len().checked_sub(18)? {
            return None;
        }
        file_reference = raw[pos + hdr..end].to_vec();
        let pad = (4 - ((hdr + ref_len) % 4)) % 4;
        pos = end.checked_add(pad)?;
    }

    if pos.checked_add(16)? > raw.len().checked_sub(2)? {
        return None;
    }
    let doc_id = i64::from_le_bytes(raw.get(pos..pos + 8)?.try_into().ok()?);
    let access_hash = i64::from_le_bytes(raw.get(pos + 8..pos + 16)?.try_into().ok()?);

    Some(DecodedBotFileId {
        dc_id,
        doc_id,
        access_hash,
        file_reference,
    })
}

fn guess_mime_type(file_name: &str, explicit: Option<&str>) -> String {
    if let Some(m) = explicit {
        let trimmed = m.trim();
        if !trimmed.is_empty() {
            return trimmed.to_string();
        }
    }
    let lower = file_name.to_ascii_lowercase();
    if lower.ends_with(".mkv") {
        "video/x-matroska".to_string()
    } else if lower.ends_with(".webm") {
        "video/webm".to_string()
    } else if lower.ends_with(".mov") {
        "video/quicktime".to_string()
    } else if lower.ends_with(".avi") {
        "video/x-msvideo".to_string()
    } else {
        "video/mp4".to_string()
    }
}

/// Parses an RFC 7233 single byte range header into inclusive `(start, end)`.
pub fn parse_range_header(range_header: Option<&str>, total_size: u64) -> Option<(u64, u64)> {
    let raw = range_header?.trim();
    if total_size == 0 || raw.len() < 6 || !raw[..6].eq_ignore_ascii_case("bytes=") {
        return None;
    }
    let spec = raw[6..].split(',').next()?.trim();
    let (left_raw, right_raw) = spec.split_once('-')?;
    let left = left_raw.trim();
    let right = right_raw.trim();

    if left.is_empty() && !right.is_empty() {
        let suffix = right.parse::<u64>().ok()?;
        if suffix == 0 {
            return None;
        }
        let start = total_size.saturating_sub(suffix);
        return Some((start, total_size - 1));
    }
    if !left.is_empty() && right.is_empty() {
        let start = left.parse::<u64>().ok()?;
        if start >= total_size {
            return None;
        }
        return Some((start, total_size - 1));
    }
    if !left.is_empty() && !right.is_empty() {
        let start = left.parse::<u64>().ok()?;
        let end = right.parse::<u64>().ok()?;
        if start >= total_size || end < start {
            return None;
        }
        return Some((start, end.min(total_size - 1)));
    }
    None
}

async fn resolve_location_via_message(
    client: &Client,
    channel_username: Option<&str>,
    message_id: i32,
) -> Option<(tl::enums::InputFileLocation, i32, u64, Option<String>)> {
    if message_id <= 0 {
        return None;
    }

    if let Some(raw_user) = channel_username {
        let clean = raw_user.trim().trim_start_matches('@');
        if !clean.is_empty() {
            if let Ok(Some(peer)) = client.resolve_username(clean).await {
                if let Ok(Some(peer_ref)) = peer.to_ref().await {
                    if let Ok(msgs) = client.get_messages_by_id(peer_ref, &[message_id]).await {
                        if let Some(Some(msg)) = msgs.into_iter().next() {
                            if let Some(Media::Document(doc)) = msg.media() {
                                if let Some(loc) = doc.to_raw_input_location() {
                                    let dc = doc.dc_id().unwrap_or(1);
                                    let size = doc.size().unwrap_or(0) as u64;
                                    let mime = doc.mime_type().map(str::to_string);
                                    return Some((loc, dc, size, mime));
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Fallback for personal/bot chat messages (`messages.getMessages`).
    let res = client
        .invoke(&tl::functions::messages::GetMessages {
            id: vec![tl::enums::InputMessage::Id(tl::types::InputMessageId {
                id: message_id,
            })],
        })
        .await
        .ok()?;
    let raw_msgs = match res {
        tl::enums::messages::Messages::Messages(m) => m.messages,
        tl::enums::messages::Messages::Slice(m) => m.messages,
        tl::enums::messages::Messages::ChannelMessages(m) => m.messages,
        tl::enums::messages::Messages::NotModified(_) => Vec::new(),
    };
    for raw_msg in raw_msgs {
        if let tl::enums::Message::Message(msg) = raw_msg {
            if let Some(media) = msg.media {
                if let Some(Media::Document(doc)) = Media::from_raw(media) {
                    if let Some(loc) = doc.to_raw_input_location() {
                        let dc = doc.dc_id().unwrap_or(1);
                        let size = doc.size().unwrap_or(0) as u64;
                        let mime = doc.mime_type().map(str::to_string);
                        return Some((loc, dc, size, mime));
                    }
                }
            }
        }
    }
    None
}

async fn resolve_target(
    client: &Client,
    target: &MtprotoStreamTarget,
) -> Result<(tl::enums::InputFileLocation, i32, u64, String), String> {
    let default_mime = guess_mime_type(&target.file_name, target.mime_type.as_deref());
    if let Some(decoded) = unpack_bot_file_id_v4(&target.file_id) {
        let loc: tl::enums::InputFileLocation = tl::types::InputDocumentFileLocation {
            id: decoded.doc_id,
            access_hash: decoded.access_hash,
            file_reference: decoded.file_reference,
            thumb_size: String::new(),
        }
        .into();
        if target.size_bytes > 0 {
            return Ok((loc, decoded.dc_id, target.size_bytes, default_mime));
        }
        if let Some(msg_id) = target.message_id {
            if let Some((mloc, mdc, msize, mmime)) =
                resolve_location_via_message(client, target.channel_username.as_deref(), msg_id)
                    .await
            {
                let mime = guess_mime_type(&target.file_name, mmime.as_deref().or(target.mime_type.as_deref()));
                return Ok((mloc, mdc, msize, mime));
            }
        }
        return Ok((loc, decoded.dc_id, 0, default_mime));
    }

    if let Some(msg_id) = target.message_id {
        if let Some((mloc, mdc, msize, mmime)) =
            resolve_location_via_message(client, target.channel_username.as_deref(), msg_id).await
        {
            let mime = guess_mime_type(&target.file_name, mmime.as_deref().or(target.mime_type.as_deref()));
            return Ok((mloc, mdc, msize, mime));
        }
    }

    Err("Could not decode Telegram file_id or resolve message for MTProto streaming.".to_string())
}

fn is_file_reference_error(err: &InvocationError) -> bool {
    matches!(err, InvocationError::Rpc(rpc) if rpc.name.contains("FILE_REFERENCE"))
}

/// Streams a Telegram document directly via MTProto 2.0 to a loopback HTTP client.
/// Returns `Ok(())` once the response has been written (including HTTP 206 seeking).
pub async fn stream_http_range(
    stream: &mut TcpStream,
    cfg: &StreamConfig,
    target: &MtprotoStreamTarget,
    method: &str,
    range_header: Option<&str>,
) -> Result<(), String> {
    let (client, session) = get_or_connect(cfg).await?;
    let (mut location, mut dc_id, total_size, mime_type) = resolve_target(&client, target).await?;

    let (status_code, status_text, start, end, content_len) = if let Some(rng_raw) = range_header {
        if total_size > 0 {
            let Some((s, e)) = parse_range_header(Some(rng_raw), total_size) else {
                let resp = format!(
                    "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */{total_size}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                );
                let _ = stream.write_all(resp.as_bytes()).await;
                let _ = stream.flush().await;
                return Ok(());
            };
            (206u16, "Partial Content", s, e, Some(e - s + 1))
        } else {
            // Unknown total size: parse start offset safely if `bytes=<start>-` was requested.
            let parsed_start = rng_raw
                .trim()
                .strip_prefix("bytes=")
                .or_else(|| rng_raw.trim().strip_prefix("BYTES="))
                .and_then(|s| s.split(',').next())
                .and_then(|s| s.split('-').next())
                .and_then(|s| s.trim().parse::<u64>().ok())
                .unwrap_or(0);
            if parsed_start > 0 {
                (206u16, "Partial Content", parsed_start, 0, None)
            } else {
                (200u16, "OK", 0, 0, None)
            }
        }
    } else if total_size > 0 {
        (200u16, "OK", 0, total_size - 1, Some(total_size))
    } else {
        (200u16, "OK", 0, 0, None)
    };

    let mut head = format!(
        "HTTP/1.1 {status_code} {status_text}\r\nContent-Type: {mime_type}\r\nAccept-Ranges: bytes\r\n"
    );
    if let Some(len) = content_len {
        head.push_str(&format!("Content-Length: {len}\r\n"));
    }
    if status_code == 206 && total_size > 0 {
        head.push_str(&format!("Content-Range: bytes {start}-{end}/{total_size}\r\n"));
    }
    head.push_str("Connection: close\r\n\r\n");

    if stream.write_all(head.as_bytes()).await.is_err() {
        return Ok(());
    }
    if method == "HEAD" {
        let _ = stream.flush().await;
        return Ok(());
    }

    let aligned_start = start - (start % MTPROTO_ALIGN);
    let mut skip_left = (start - aligned_start) as usize;
    let mut offset = aligned_start;
    let mut remaining = content_len;
    let mut refreshed = 0usize;
    let mut flood_retries = 0usize;
    let mut auth_copied_once = false;

    log_info(
        LOG_CTX,
        &format!(
            "Streaming MTProto dc={dc_id} start={start} aligned={aligned_start} total={total_size} ({})",
            target.file_name
        ),
    );

    loop {
        if matches!(remaining, Some(0)) {
            break;
        }
        let req = tl::functions::upload::GetFile {
            precise: false,
            cdn_supported: false,
            location: location.clone(),
            offset: i64::try_from(offset).unwrap_or(i64::MAX),
            limit: CHUNK_REQUEST_SIZE,
        };

        let result = tokio::time::timeout(
            Duration::from_secs(REQUEST_TIMEOUT_SECS),
            client.invoke_in_dc(dc_id, &req),
        )
        .await
        .map_err(|_| "MTProto upload.getFile timed out".to_string())?;

        match result {
            Ok(tl::enums::upload::File::File(file)) => {
                flood_retries = 0;
                let raw_len = file.bytes.len();
                if raw_len == 0 {
                    break;
                }
                let mut slice: &[u8] = &file.bytes;
                if skip_left > 0 {
                    if slice.len() <= skip_left {
                        skip_left -= slice.len();
                        offset = offset.saturating_add(CHUNK_REQUEST_SIZE as u64);
                        if raw_len < CHUNK_REQUEST_SIZE as usize {
                            break;
                        }
                        continue;
                    }
                    slice = &slice[skip_left..];
                    skip_left = 0;
                }
                if let Some(rem) = remaining.as_mut() {
                    let take = slice.len().min(*rem as usize);
                    slice = &slice[..take];
                    *rem = rem.saturating_sub(take as u64);
                }
                if !slice.is_empty() && stream.write_all(slice).await.is_err() {
                    break;
                }
                if raw_len < CHUNK_REQUEST_SIZE as usize {
                    break;
                }
                offset = offset.saturating_add(CHUNK_REQUEST_SIZE as u64);
            }
            Ok(tl::enums::upload::File::CdnRedirect(_)) => {
                log_warn(LOG_CTX, "Telegram returned unexpected CDN redirect");
                break;
            }
            Err(InvocationError::Rpc(rpc)) if rpc.code == 420 && flood_retries < MAX_FLOOD_RETRIES => {
                flood_retries += 1;
                let wait_secs = (rpc.value.unwrap_or(2) as u64).clamp(1, MAX_FLOOD_WAIT_SECS);
                log_warn(LOG_CTX, &format!("MTProto flood wait {wait_secs}s (retry {flood_retries})"));
                tokio::time::sleep(Duration::from_secs(wait_secs)).await;
                continue;
            }
            Err(InvocationError::Rpc(rpc)) if rpc.code == 303 => {
                if let Some(new_dc) = rpc.value {
                    dc_id = new_dc as i32;
                    let _ = ensure_dc_auth(cfg, &client, &session, dc_id).await;
                    continue;
                }
                return Err(format!("MTProto DC migration error without target DC: {rpc}"));
            }
            Err(InvocationError::Rpc(rpc)) if rpc.name == "AUTH_KEY_UNREGISTERED" && !auth_copied_once => {
                auth_copied_once = true;
                ensure_dc_auth(cfg, &client, &session, dc_id).await?;
                continue;
            }
            Err(err) if is_file_reference_error(&err) && refreshed < MAX_REFRESH_RETRIES => {
                refreshed += 1;
                if let Some(msg_id) = target.message_id {
                    if let Some((mloc, mdc, _, _)) =
                        resolve_location_via_message(&client, target.channel_username.as_deref(), msg_id).await
                    {
                        location = mloc;
                        dc_id = mdc;
                        continue;
                    }
                }
                return Err(format!("MTProto file reference expired: {err}"));
            }
            Err(err) => {
                log_warn(LOG_CTX, &format!("MTProto upload.getFile failed (dc={dc_id}, off={offset}): {err}"));
                break;
            }
        }
    }

    let _ = stream.flush().await;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decodes_real_bot_api_v4_video_file_id() {
        let fid = "BAACAgQAAxkBAAID1WsvaR7awHPPw2CAQ5c47PMfJ3thAAIBKQACcA14UVckhziZhLZXHgQ";
        let decoded = unpack_bot_file_id_v4(fid).expect("Valid Bot API v4 file_id");
        assert_eq!(decoded.dc_id, 4);
        assert_eq!(decoded.doc_id, 5870456888964950273);
        assert_eq!(decoded.file_reference.len(), 25);
    }

    #[test]
    fn parses_rfc7233_byte_ranges() {
        assert_eq!(parse_range_header(Some("bytes=0-"), 1000), Some((0, 999)));
        assert_eq!(parse_range_header(Some("bytes=100-199"), 1000), Some((100, 199)));
        assert_eq!(parse_range_header(Some("bytes=-100"), 1000), Some((900, 999)));
        assert_eq!(parse_range_header(Some("bytes=1000-"), 1000), None);
    }

    #[test]
    fn aligns_offsets_to_chunk_request_size_for_telegram_dcs() {
        for raw_start in [0u64, 8192, 532_480, 449_318_912, 1_048_577] {
            let aligned = raw_start - (raw_start % MTPROTO_ALIGN);
            assert_eq!(aligned % (CHUNK_REQUEST_SIZE as u64), 0);
            assert!(aligned <= raw_start);
            assert!(raw_start - aligned < CHUNK_REQUEST_SIZE as u64);
        }
    }
}
