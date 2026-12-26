//! Keyless-first, multi-provider Explore catalog backend.
//!
//! Movies & TV fallback chain:
//! 1. Backend gateway (`{ARCH_API_URL}tmdb/...` and `{ARCH_API_URL}imdb/...`) when configured
//! 2. Direct TMDB (`https://api.themoviedb.org/3/...`) when `TMDB_API_KEY` is configured
//! 3. Keyless direct IMDb (`https://api.imdbapi.dev/...`) so Explore works with zero secrets.
//!
//! Additional keyless & optional enrichers:
//! - AniList GraphQL (`https://graphql.anilist.co`) for anime feeds, 7-day airing schedule,
//!   search, and full details (with Jikan v4 fallback on search failure)
//! - AniZip (`https://api.ani.zip/mappings`) for anime ID cross-mapping and episode metadata
//! - TVmaze (`https://api.tvmaze.com/schedule/web` & `/schedule`) for daily TV premieres (CC BY-SA)
//! - Fanart.tv v3 (`https://webservice.fanart.tv/v3/...`) for HD clearlogos when `FANART_API_KEY` is set
//! - Public MDBList JSON shelves (strictly allowlisted to `https://mdblist.com/lists/.../json`)

use std::collections::{BTreeMap, HashMap, HashSet, VecDeque};
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{LazyLock, Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use base64::engine::general_purpose::STANDARD as BASE64_STANDARD;
use base64::Engine as _;
use reqwest::header::{HeaderMap, HeaderValue, ACCEPT, USER_AGENT};
use reqwest::redirect::Policy;
use serde::de::DeserializeOwned;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::build_secrets::{
    arch_api_url, arch_client_key, fanart_api_key, mdblist_device_client_id, opensubtitles_api_key,
    simkl_client_id, tmdb_api_key, trakt_client_id, wetrakr_client_id,
};
use crate::logging::{civil_from_days, log_warn};
use crate::telegram::{detect_image_mime, device_id, percent_encode, user_agent};

const IMDB_API_BASE: &str = "https://api.imdbapi.dev";
const TMDB_DIRECT_BASE: &str = "https://api.themoviedb.org/3";
const TMDB_DIRECT_IMG_BASE: &str = "https://image.tmdb.org/t/p";
const IMDB_IMG_PREFIX: &str = "https://m.media-amazon.com/images/";
const ANILIST_GRAPHQL_URL: &str = "https://graphql.anilist.co";
const JIKAN_API_BASE: &str = "https://api.jikan.moe/v4";
const ANIZIP_API_BASE: &str = "https://api.ani.zip";
const TVMAZE_API_BASE: &str = "https://api.tvmaze.com";
const FANART_API_BASE: &str = "https://webservice.fanart.tv/v3";
const TVMAZE_ATTRIBUTION: &str = "Data provided by TVmaze (CC BY-SA)";

const REQUEST_TIMEOUT_SECS: u64 = 15;
const CONNECT_TIMEOUT_SECS: u64 = 10;
const MAX_IMAGE_BYTES: usize = 4 * 1024 * 1024;
const MAX_JSON_BYTES: usize = 4 * 1024 * 1024;
const MAX_IMAGE_CACHE_ENTRIES: usize = 240;
const FEED_CACHE_TTL_SECS: u64 = 6 * 60 * 60;
const DETAIL_CACHE_TTL_SECS: u64 = 7 * 24 * 60 * 60;
const MAX_ANIZIP_EPISODES: usize = 200;
const MAX_TV_SCHEDULE_ITEMS: usize = 60;
const LOG_CTX: &str = "explore";

const ALLOWED_IMAGE_HOSTS: &[&str] = &[
    "image.tmdb.org",
    "m.media-amazon.com",
    "imdbapi.dev",
    "api.imdbapi.dev",
    "s4.anilist.co",
    "img.anili.st",
    "media.kitsu.app",
    "media.kitsu.io",
    "static.tvmaze.com",
    "artworks.thetvdb.com",
    "assets.fanart.tv",
    "cdn.myanimelist.net",
    "shikimori.one",
];

// ---------------------------------------------------------------------------
// Public IPC DTOs
// ---------------------------------------------------------------------------

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct ExploreCapabilities {
    pub has_gateway: bool,
    pub has_tmdb: bool,
    pub has_fanart: bool,
    pub has_trakt: bool,
    pub has_simkl: bool,
    pub has_wetrakr: bool,
    pub has_mdblist: bool,
    pub has_opensubtitles: bool,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct ExploreItem {
    pub id: String,
    pub title: String,
    pub media_type: String,
    pub source: String,
    pub year: Option<String>,
    pub rating: Option<f64>,
    pub poster_url: Option<String>,
    pub backdrop_url: Option<String>,
    pub overview: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct ExploreCredit {
    pub name: String,
    pub role: String,
    pub category: String,
    pub image_url: Option<String>,
    pub person_id: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct ExploreVideoAsset {
    pub key: String,
    pub name: String,
    pub site: String,
    pub video_type: String,
    pub official: bool,
    pub thumb_url: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct ExploreSeasonBrief {
    pub season_number: i32,
    pub name: String,
    pub episode_count: u32,
    pub air_date: Option<String>,
    pub poster_url: Option<String>,
    pub overview: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct ExploreExternalIds {
    pub imdb_id: Option<String>,
    pub tvdb_id: Option<String>,
    pub tmdb_id: Option<String>,
    pub anilist_id: Option<u64>,
    pub mal_id: Option<u64>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct ExploreDetail {
    // Existing backward-compatible fields
    pub id: String,
    pub title: String,
    pub media_type: String,
    pub source: String,
    pub year: Option<String>,
    pub runtime: Option<String>,
    pub rating: Option<f64>,
    pub genres: Vec<String>,
    pub poster_url: Option<String>,
    pub backdrop_url: Option<String>,
    pub overview: Option<String>,
    pub cast: Vec<String>,
    pub tagline: Option<String>,
    // Additive enriched fields
    #[serde(default)]
    pub vote_average: Option<f64>,
    #[serde(default)]
    pub vote_count: Option<u64>,
    #[serde(default)]
    pub status: Option<String>,
    #[serde(default)]
    pub certification: Option<String>,
    #[serde(default)]
    pub original_title: Option<String>,
    #[serde(default)]
    pub original_language: Option<String>,
    #[serde(default)]
    pub logo_url: Option<String>,
    #[serde(default)]
    pub trailer_key: Option<String>,
    #[serde(default)]
    pub credits: Vec<ExploreCredit>,
    #[serde(default)]
    pub crew: Vec<ExploreCredit>,
    #[serde(default)]
    pub videos: Vec<ExploreVideoAsset>,
    #[serde(default)]
    pub seasons: Vec<ExploreSeasonBrief>,
    #[serde(default)]
    pub seasons_count: Option<u32>,
    #[serde(default)]
    pub external_ids: Option<ExploreExternalIds>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeNextAiring {
    pub episode: u32,
    pub airing_at: i64,
    pub time_until_airing: i64,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeMediaItem {
    pub id: u64,
    pub mal_id: Option<u64>,
    pub title: String,
    pub romaji_title: Option<String>,
    pub native_title: Option<String>,
    pub source: String,
    pub banner_image: Option<String>,
    pub cover_image: Option<String>,
    pub cover_color: Option<String>,
    pub description: Option<String>,
    pub average_score: Option<u32>,
    pub rating: Option<f64>,
    pub popularity: Option<u64>,
    pub episodes: Option<u32>,
    pub duration_mins: Option<u32>,
    pub status: Option<String>,
    pub format: Option<String>,
    pub season: Option<String>,
    pub season_year: Option<i32>,
    pub genres: Vec<String>,
    pub next_airing_episode: Option<AnimeNextAiring>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeFeedResponse {
    pub source: String,
    pub season: String,
    pub season_year: i32,
    pub page: u32,
    pub hero: Option<AnimeMediaItem>,
    pub trending: Vec<AnimeMediaItem>,
    pub popular_this_season: Vec<AnimeMediaItem>,
    pub top_rated: Vec<AnimeMediaItem>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeScheduleEntry {
    pub schedule_id: u64,
    pub anilist_id: u64,
    pub mal_id: Option<u64>,
    pub title: String,
    pub episode: u32,
    pub total_episodes: Option<u32>,
    pub airing_at: i64,
    pub time_until_airing: i64,
    pub cover_image: Option<String>,
    pub banner_image: Option<String>,
    pub cover_color: Option<String>,
    pub average_score: Option<u32>,
    pub format: Option<String>,
    pub genres: Vec<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeScheduleDay {
    pub date: String,
    pub day_start_epoch: i64,
    pub entries: Vec<AnimeScheduleEntry>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeScheduleResponse {
    pub source: String,
    pub generated_at: i64,
    pub days: Vec<AnimeScheduleDay>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeTrailer {
    pub id: String,
    pub site: String,
    pub thumbnail: Option<String>,
    pub url: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeCharacter {
    pub id: u64,
    pub name: String,
    pub native_name: Option<String>,
    pub role: Option<String>,
    pub image_url: Option<String>,
    pub voice_actor_name: Option<String>,
    pub voice_actor_image: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeRelation {
    pub relation_type: String,
    pub anilist_id: u64,
    pub mal_id: Option<u64>,
    pub media_type: Option<String>,
    pub format: Option<String>,
    pub status: Option<String>,
    pub episodes: Option<u32>,
    pub average_score: Option<u32>,
    pub title: String,
    pub cover_image: Option<String>,
    pub banner_image: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeExternalLink {
    pub site: String,
    pub url: String,
    pub link_type: Option<String>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AniZipEpisode {
    pub episode_number: u32,
    pub season_number: Option<u32>,
    pub absolute_episode_number: Option<u32>,
    pub title: Option<String>,
    pub overview: Option<String>,
    pub air_date: Option<String>,
    pub runtime_mins: Option<u32>,
    pub image_url: Option<String>,
    pub rating: Option<f64>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AniZipMapping {
    pub anilist_id: Option<u64>,
    pub mal_id: Option<u64>,
    pub kitsu_id: Option<u64>,
    pub anidb_id: Option<u64>,
    pub tvdb_id: Option<String>,
    pub tmdb_id: Option<String>,
    pub imdb_id: Option<String>,
    pub episode_count: Option<u32>,
    pub special_count: Option<u32>,
    pub episodes: Vec<AniZipEpisode>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AnimeDetail {
    pub id: u64,
    pub mal_id: Option<u64>,
    pub title: String,
    pub romaji_title: Option<String>,
    pub native_title: Option<String>,
    pub synonyms: Vec<String>,
    pub source: String,
    pub banner_image: Option<String>,
    pub cover_image: Option<String>,
    pub cover_color: Option<String>,
    pub clearlogo_url: Option<String>,
    pub description: Option<String>,
    pub average_score: Option<u32>,
    pub mean_score: Option<u32>,
    pub rating: Option<f64>,
    pub popularity: Option<u64>,
    pub favourites: Option<u64>,
    pub episodes: Option<u32>,
    pub duration_mins: Option<u32>,
    pub status: Option<String>,
    pub format: Option<String>,
    pub season: Option<String>,
    pub season_year: Option<i32>,
    pub start_date: Option<String>,
    pub end_date: Option<String>,
    pub genres: Vec<String>,
    pub studios: Vec<String>,
    pub origin_source: Option<String>,
    pub country_of_origin: Option<String>,
    pub trailer: Option<AnimeTrailer>,
    pub next_airing_episode: Option<AnimeNextAiring>,
    pub characters: Vec<AnimeCharacter>,
    pub relations: Vec<AnimeRelation>,
    pub external_links: Vec<AnimeExternalLink>,
    pub external_ids: ExploreExternalIds,
    pub anizip: Option<AniZipMapping>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct TvScheduleItem {
    pub episode_id: u64,
    pub show_id: u64,
    pub show_name: String,
    pub episode_name: String,
    pub season: Option<u32>,
    pub episode_number: Option<u32>,
    pub airdate: Option<String>,
    pub airtime: Option<String>,
    pub airstamp: Option<String>,
    pub runtime_mins: Option<u32>,
    pub network: Option<String>,
    pub show_type: Option<String>,
    pub rating: Option<f64>,
    pub genres: Vec<String>,
    pub summary: Option<String>,
    pub still_url: Option<String>,
    pub poster_url: Option<String>,
    pub imdb_id: Option<String>,
    pub tvdb_id: Option<String>,
    pub source: String,
    pub attribution: String,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct TvScheduleResponse {
    pub source: String,
    pub attribution: String,
    pub items: Vec<TvScheduleItem>,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct MdblistShelfItem {
    pub rank: Option<u32>,
    pub title: String,
    pub media_type: String,
    pub year: Option<String>,
    pub tmdb_id: Option<String>,
    pub imdb_id: Option<String>,
    pub tvdb_id: Option<String>,
    pub source: String,
}

// ---------------------------------------------------------------------------
// Internal cache & HTTP clients
// ---------------------------------------------------------------------------

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum ProviderMode {
    GatewayTmdb,
    GatewayImdb,
    DirectTmdb,
    DirectImdb,
}

impl ProviderMode {
    fn label(self) -> &'static str {
        match self {
            ProviderMode::GatewayTmdb => "gateway_tmdb",
            ProviderMode::GatewayImdb => "gateway_imdb",
            ProviderMode::DirectTmdb => "tmdb",
            ProviderMode::DirectImdb => "imdb",
        }
    }
}

#[derive(Default)]
struct ImageCache {
    entries: HashMap<String, String>,
    order: VecDeque<String>,
}

impl ImageCache {
    fn get(&mut self, key: &str) -> Option<String> {
        let value = self.entries.get(key)?.clone();
        if let Some(pos) = self.order.iter().position(|k| k == key) {
            self.order.remove(pos);
            self.order.push_back(key.to_string());
        }
        Some(value)
    }

    fn insert(&mut self, key: String, value: String) {
        if let Some(pos) = self.order.iter().position(|k| k == &key) {
            self.order.remove(pos);
        }
        self.entries.insert(key.clone(), value);
        self.order.push_back(key);
        while self.order.len() > MAX_IMAGE_CACHE_ENTRIES {
            if let Some(oldest) = self.order.pop_front() {
                self.entries.remove(&oldest);
            }
        }
    }
}

#[derive(Serialize)]
struct DiskCacheWrite<'a, T> {
    fetched_at_secs: u64,
    data: &'a T,
}

#[derive(Deserialize)]
struct DiskCacheRead<T> {
    fetched_at_secs: u64,
    data: T,
}

static API_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
static IMAGE_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
static MDBLIST_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
static IMAGE_CACHE: LazyLock<Mutex<ImageCache>> = LazyLock::new(|| Mutex::new(ImageCache::default()));
static CACHE_TMP_SEQ: AtomicU64 = AtomicU64::new(0);

fn api_client() -> Result<&'static reqwest::Client, String> {
    if let Some(c) = API_CLIENT.get() {
        return Ok(c);
    }
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(CONNECT_TIMEOUT_SECS))
        .timeout(Duration::from_secs(REQUEST_TIMEOUT_SECS))
        .build()
        .map_err(|e| format!("Failed to initialize Explore HTTP client: {e}"))?;
    let _ = API_CLIENT.set(client);
    Ok(API_CLIENT.get().expect("Explore API client initialized"))
}

fn image_client() -> Result<&'static reqwest::Client, String> {
    if let Some(c) = IMAGE_CLIENT.get() {
        return Ok(c);
    }
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(CONNECT_TIMEOUT_SECS))
        .timeout(Duration::from_secs(REQUEST_TIMEOUT_SECS))
        .redirect(Policy::custom(|attempt| {
            if attempt.previous().len() >= 3 || !is_allowed_image_url(attempt.url()) {
                attempt.stop()
            } else {
                attempt.follow()
            }
        }))
        .build()
        .map_err(|e| format!("Failed to initialize Explore image client: {e}"))?;
    let _ = IMAGE_CLIENT.set(client);
    Ok(IMAGE_CLIENT.get().expect("Explore image client initialized"))
}

fn mdblist_client() -> Result<&'static reqwest::Client, String> {
    if let Some(c) = MDBLIST_CLIENT.get() {
        return Ok(c);
    }
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(CONNECT_TIMEOUT_SECS))
        .timeout(Duration::from_secs(REQUEST_TIMEOUT_SECS))
        .redirect(Policy::custom(|attempt| {
            if attempt.previous().len() >= 2
                || validate_mdblist_url(attempt.url().as_str()).is_err()
            {
                attempt.stop()
            } else {
                attempt.follow()
            }
        }))
        .build()
        .map_err(|e| format!("Failed to initialize MDBList HTTP client: {e}"))?;
    let _ = MDBLIST_CLIENT.set(client);
    Ok(MDBLIST_CLIENT.get().expect("MDBList client initialized"))
}

fn unix_now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

fn explore_cache_dir() -> PathBuf {
    #[cfg(windows)]
    {
        if let Ok(local_appdata) = std::env::var("LOCALAPPDATA") {
            if !local_appdata.trim().is_empty() {
                return PathBuf::from(local_appdata)
                    .join("KryptonPlayer")
                    .join("explore_cache");
            }
        }
        if let Ok(appdata) = std::env::var("APPDATA") {
            if !appdata.trim().is_empty() {
                return PathBuf::from(appdata)
                    .join("KryptonPlayer")
                    .join("explore_cache");
            }
        }
    }
    #[cfg(not(windows))]
    {
        if let Ok(xdg) = std::env::var("XDG_CACHE_HOME") {
            if !xdg.trim().is_empty() {
                return PathBuf::from(xdg)
                    .join("krypton-player")
                    .join("explore_cache");
            }
        }
        if let Ok(home) = std::env::var("HOME") {
            if !home.trim().is_empty() {
                return PathBuf::from(home)
                    .join(".cache")
                    .join("krypton-player")
                    .join("explore_cache");
            }
        }
    }
    std::env::temp_dir()
        .join("KryptonPlayer")
        .join("explore_cache")
}

fn cache_filename(key: &str) -> String {
    let hash = blake3::hash(key.as_bytes()).to_hex();
    format!("{hash}.json")
}

async fn disk_cache_get<T: DeserializeOwned>(key: &str, ttl_secs: u64) -> Option<T> {
    let now = unix_now_secs();
    if now == 0 {
        return None;
    }
    let path = explore_cache_dir().join(cache_filename(key));
    let raw = tokio::fs::read(&path).await.ok()?;
    let entry: DiskCacheRead<T> = serde_json::from_slice(&raw).ok()?;
    if now < entry.fetched_at_secs && entry.fetched_at_secs - now > 300 {
        return None;
    }
    if now.saturating_sub(entry.fetched_at_secs) > ttl_secs {
        return None;
    }
    Some(entry.data)
}

async fn disk_cache_set<T: Serialize>(key: &str, data: &T) {
    let now = unix_now_secs();
    if now == 0 {
        return;
    }
    let payload = match serde_json::to_vec(&DiskCacheWrite {
        fetched_at_secs: now,
        data,
    }) {
        Ok(bytes) if bytes.len() <= MAX_JSON_BYTES => bytes,
        _ => return,
    };
    let dir = explore_cache_dir();
    if tokio::fs::create_dir_all(&dir).await.is_err() {
        return;
    }
    let filename = cache_filename(key);
    let dest = dir.join(&filename);
    let seq = CACHE_TMP_SEQ.fetch_add(1, Ordering::Relaxed);
    let tmp = dir.join(format!("{filename}.{}.{seq}.tmp", std::process::id()));
    if tokio::fs::write(&tmp, &payload).await.is_err() {
        let _ = tokio::fs::remove_file(&tmp).await;
        return;
    }
    if tokio::fs::rename(&tmp, &dest).await.is_err() {
        let _ = tokio::fs::remove_file(&tmp).await;
    }
}

// ---------------------------------------------------------------------------
// HTTP & URL validation helpers
// ---------------------------------------------------------------------------

fn sanitize_http_error(err: &reqwest::Error) -> String {
    if err.is_timeout() {
        return "Request timed out".to_string();
    }
    if err.is_connect() {
        return "Could not connect to metadata service".to_string();
    }
    if let Some(status) = err.status() {
        return format!("HTTP {}", status.as_u16());
    }
    "Network request failed".to_string()
}

fn default_json_headers() -> HeaderMap {
    let mut headers = HeaderMap::new();
    if let Ok(ua) = HeaderValue::from_str(user_agent()) {
        headers.insert(USER_AGENT, ua);
    }
    headers.insert(ACCEPT, HeaderValue::from_static("application/json"));
    headers
}

fn gateway_headers() -> HeaderMap {
    let mut headers = default_json_headers();
    if let Ok(did) = HeaderValue::from_str(&device_id()) {
        headers.insert("X-Device-Id", did);
    }
    if let Some(key) = arch_client_key() {
        if let Ok(val) = HeaderValue::from_str(key.trim()) {
            headers.insert("X-Arch-Client-Key", val);
        }
    }
    headers
}

fn provider_tier() -> &'static str {
    if arch_api_url().is_some() {
        "gw"
    } else if tmdb_api_key().is_some() {
        "tmdb"
    } else {
        "imdb"
    }
}

fn provider_chain() -> Vec<ProviderMode> {
    let mut modes = Vec::new();
    if arch_api_url().is_some() {
        modes.push(ProviderMode::GatewayTmdb);
        modes.push(ProviderMode::GatewayImdb);
    }
    if tmdb_api_key().is_some() {
        modes.push(ProviderMode::DirectTmdb);
    }
    modes.push(ProviderMode::DirectImdb);
    modes
}

fn is_arch_gateway_url(parsed: &reqwest::Url) -> bool {
    let Some(base) = arch_api_url().and_then(|u| reqwest::Url::parse(&u).ok()) else {
        return false;
    };
    parsed.scheme() == "https"
        && base.scheme() == "https"
        && parsed
            .host_str()
            .zip(base.host_str())
            .is_some_and(|(a, b)| a.eq_ignore_ascii_case(b))
        && parsed.port_or_known_default() == base.port_or_known_default()
}

fn is_allowed_image_url(parsed: &reqwest::Url) -> bool {
    if parsed.scheme() != "https" || !parsed.username().is_empty() || parsed.password().is_some() {
        return false;
    }
    let Some(host) = parsed.host_str() else {
        return false;
    };
    let host_lower = host.to_ascii_lowercase();
    if ALLOWED_IMAGE_HOSTS.iter().any(|allowed| *allowed == host_lower) {
        return true;
    }
    is_arch_gateway_url(parsed)
}

fn normalize_https_image_url(raw: Option<&Value>) -> Option<String> {
    let s = raw?.as_str()?.trim();
    if s.is_empty() {
        return None;
    }
    let upgraded = if let Some(rest) = s.strip_prefix("http://") {
        format!("https://{rest}")
    } else {
        s.to_string()
    };
    let parsed = reqwest::Url::parse(&upgraded).ok()?;
    if is_allowed_image_url(&parsed) {
        Some(parsed.to_string())
    } else {
        None
    }
}

fn normalize_https_external_url(raw: Option<&Value>) -> Option<String> {
    let s = raw?.as_str()?.trim();
    if s.is_empty() {
        return None;
    }
    let parsed = reqwest::Url::parse(s).ok()?;
    if parsed.scheme() == "https" && parsed.username().is_empty() && parsed.password().is_none() {
        Some(parsed.to_string())
    } else {
        None
    }
}

fn validate_mdblist_url(input: &str) -> Result<String, String> {
    let trimmed = input.trim();
    if trimmed.is_empty() {
        return Err("MDBList path or URL cannot be empty.".to_string());
    }
    let candidate = if trimmed.contains("://") {
        trimmed.to_string()
    } else {
        let rel = trimmed.trim_start_matches('/').trim_end_matches('/');
        if rel.starts_with("lists/") {
            if rel.ends_with("/json") {
                format!("https://mdblist.com/{rel}")
            } else {
                format!("https://mdblist.com/{rel}/json")
            }
        } else if rel.ends_with("/json") {
            format!("https://mdblist.com/lists/{rel}")
        } else {
            format!("https://mdblist.com/lists/{rel}/json")
        }
    };

    let mut parsed =
        reqwest::Url::parse(&candidate).map_err(|_| "Invalid MDBList URL.".to_string())?;
    if parsed.scheme() != "https" || !parsed.username().is_empty() || parsed.password().is_some() {
        return Err("MDBList URL must use HTTPS without credentials.".to_string());
    }
    if parsed.port_or_known_default() != Some(443) {
        return Err("MDBList URL must use the default HTTPS port.".to_string());
    }
    let host = parsed.host_str().unwrap_or("");
    if !host.eq_ignore_ascii_case("mdblist.com") {
        return Err("Only https://mdblist.com/lists/.../json URLs are allowed.".to_string());
    }
    parsed.set_fragment(None);
    parsed.set_query(None);
    let segments: Vec<&str> = parsed
        .path_segments()
        .map(|iter| iter.filter(|seg| !seg.is_empty()).collect())
        .unwrap_or_default();
    if segments.len() != 4 || segments[0] != "lists" || segments[3] != "json" {
        return Err(
            "MDBList URL must match https://mdblist.com/lists/<user>/<list>/json.".to_string(),
        );
    }
    for seg in &segments[1..3] {
        let valid_seg = !seg.is_empty()
            && *seg != "."
            && *seg != ".."
            && seg
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_' || b == b'.');
        if !valid_seg {
            return Err("MDBList list path contains invalid characters.".to_string());
        }
    }
    Ok(format!(
        "https://mdblist.com/lists/{}/{}/json",
        segments[1], segments[2]
    ))
}

async fn read_json_response(mut resp: reqwest::Response, safe_label: &str) -> Result<Value, String> {
    let status = resp.status();
    if !status.is_success() {
        return Err(format!("{safe_label}: HTTP {}", status.as_u16()));
    }
    if let Some(len) = resp.content_length() {
        if len > MAX_JSON_BYTES as u64 {
            return Err(format!("{safe_label}: response too large"));
        }
    }
    let mut bytes = Vec::new();
    while let Some(chunk) = resp
        .chunk()
        .await
        .map_err(|e| format!("{safe_label}: {}", sanitize_http_error(&e)))?
    {
        if bytes.len().saturating_add(chunk.len()) > MAX_JSON_BYTES {
            return Err(format!("{safe_label}: response too large"));
        }
        bytes.extend_from_slice(&chunk);
    }
    if bytes.iter().all(u8::is_ascii_whitespace) {
        return Ok(Value::Object(Default::default()));
    }
    serde_json::from_slice::<Value>(&bytes).map_err(|_| format!("{safe_label}: invalid JSON"))
}

async fn fetch_json(url: &str, headers: HeaderMap, safe_label: &str) -> Result<Value, String> {
    let client = api_client()?;
    let resp = client
        .get(url)
        .headers(headers)
        .send()
        .await
        .map_err(|e| format!("{safe_label}: {}", sanitize_http_error(&e)))?;
    read_json_response(resp, safe_label).await
}

async fn post_anilist_graphql(
    query: &str,
    variables: Value,
    safe_label: &str,
) -> Result<Value, String> {
    let client = api_client()?;
    let body = json!({
        "query": query,
        "variables": variables,
    });
    let resp = client
        .post(ANILIST_GRAPHQL_URL)
        .headers(default_json_headers())
        .json(&body)
        .send()
        .await
        .map_err(|e| format!("{safe_label}: {}", sanitize_http_error(&e)))?;
    let parsed = read_json_response(resp, safe_label).await?;
    if parsed.get("data").is_none() || parsed.get("data").is_some_and(Value::is_null) {
        if let Some(msg) = parsed
            .get("errors")
            .and_then(Value::as_array)
            .and_then(|arr| arr.first())
            .and_then(|e| e.get("message"))
            .and_then(Value::as_str)
        {
            let truncated: String = msg.chars().take(160).collect();
            return Err(format!("{safe_label}: {truncated}"));
        }
        return Err(format!("{safe_label}: empty GraphQL response"));
    }
    Ok(parsed)
}

async fn tmdb_get(path_and_query: &str, use_gateway: bool) -> Result<Value, String> {
    let clean = path_and_query.trim_start_matches('/');
    let label = clean.split('?').next().unwrap_or("tmdb");
    if use_gateway {
        let base = arch_api_url().ok_or_else(|| "Gateway URL not configured.".to_string())?;
        let url = format!("{base}tmdb/{clean}");
        return fetch_json(&url, gateway_headers(), &format!("gateway/tmdb/{label}")).await;
    }
    let key = tmdb_api_key().ok_or_else(|| "TMDB API key not configured.".to_string())?;
    let sep = if clean.contains('?') { '&' } else { '?' };
    let url = format!("{TMDB_DIRECT_BASE}/{clean}{sep}api_key={}", percent_encode(&key));
    fetch_json(&url, default_json_headers(), &format!("tmdb/{label}")).await
}

async fn imdb_get(path_and_query: &str, use_gateway: bool) -> Result<Value, String> {
    let clean = path_and_query.trim_start_matches('/');
    let label = clean.split('?').next().unwrap_or("imdb");
    if use_gateway {
        let base = arch_api_url().ok_or_else(|| "Gateway URL not configured.".to_string())?;
        let url = format!("{base}imdb/{clean}");
        return fetch_json(&url, gateway_headers(), &format!("gateway/imdb/{label}")).await;
    }
    let url = format!("{IMDB_API_BASE}/{clean}");
    fetch_json(&url, default_json_headers(), &format!("imdb/{label}")).await
}

// ---------------------------------------------------------------------------
// Field mapping & formatting helpers
// ---------------------------------------------------------------------------

fn tmdb_image_url(path: Option<&Value>, use_gateway: bool, size: &str) -> Option<String> {
    let raw = path?.as_str()?.trim();
    if raw.is_empty() {
        return None;
    }
    if raw.starts_with("https://") {
        return Some(raw.to_string());
    }
    let clean = if raw.starts_with('/') {
        raw.to_string()
    } else {
        format!("/{raw}")
    };
    if use_gateway {
        if let Some(base) = arch_api_url() {
            return Some(format!("{base}tmdb/image/{size}{clean}"));
        }
    }
    Some(format!("{TMDB_DIRECT_IMG_BASE}/{size}{clean}"))
}

fn imdb_image_url(raw: Option<&str>, use_gateway: bool) -> Option<String> {
    let trimmed = raw?.trim();
    if trimmed.is_empty() {
        return None;
    }
    if use_gateway {
        if let (Some(base), Some(rest)) = (arch_api_url(), trimmed.strip_prefix(IMDB_IMG_PREFIX)) {
            return Some(format!("{base}imdb/image/{rest}"));
        }
    }
    Some(trimmed.to_string())
}

fn format_runtime_minutes(minutes: u64) -> Option<String> {
    if minutes == 0 {
        return None;
    }
    let h = minutes / 60;
    let m = minutes % 60;
    match (h, m) {
        (0, m) => Some(format!("{m}m")),
        (h, 0) => Some(format!("{h}h")),
        (h, m) => Some(format!("{h}h {m}m")),
    }
}

fn non_empty_string(v: Option<&Value>) -> Option<String> {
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

fn parse_u64_flexible(v: Option<&Value>) -> Option<u64> {
    match v? {
        Value::Number(n) => n.as_u64(),
        Value::String(s) => s.trim().parse::<u64>().ok(),
        _ => None,
    }
}

fn parse_u32_flexible(v: Option<&Value>) -> Option<u32> {
    parse_u64_flexible(v).and_then(|n| u32::try_from(n).ok())
}

fn parse_i64_flexible(v: Option<&Value>) -> Option<i64> {
    match v? {
        Value::Number(n) => n.as_i64(),
        Value::String(s) => s.trim().parse::<i64>().ok(),
        _ => None,
    }
}

fn parse_i32_flexible(v: Option<&Value>) -> Option<i32> {
    parse_i64_flexible(v).and_then(|n| i32::try_from(n).ok())
}

fn parse_f64_flexible(v: Option<&Value>) -> Option<f64> {
    match v? {
        Value::Number(n) => n.as_f64().filter(|f| f.is_finite()),
        Value::String(s) => s.trim().parse::<f64>().ok().filter(|f| f.is_finite()),
        _ => None,
    }
}

fn positive_rating(v: Option<&Value>) -> Option<f64> {
    let r = parse_f64_flexible(v)?;
    if r > 0.0 {
        Some((r * 10.0).round() / 10.0)
    } else {
        None
    }
}

fn strip_simple_html(raw: &str) -> Option<String> {
    let mut out = String::with_capacity(raw.len());
    let mut in_tag = false;
    let mut tag_buf = String::new();
    for ch in raw.chars() {
        match ch {
            '<' => {
                in_tag = true;
                tag_buf.clear();
            }
            '>' if in_tag => {
                in_tag = false;
                let tag_lower = tag_buf.trim().to_ascii_lowercase();
                if (tag_lower.starts_with("br")
                    || tag_lower == "p"
                    || tag_lower.starts_with("p ")
                    || tag_lower.starts_with("/p")
                    || tag_lower.starts_with("/div"))
                    && !out.is_empty()
                    && !out.ends_with(' ')
                {
                    out.push(' ');
                }
                tag_buf.clear();
            }
            _ if in_tag => {
                if tag_buf.len() < 32 {
                    tag_buf.push(ch);
                }
            }
            _ => out.push(ch),
        }
    }
    let decoded = out
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
        .replace("&hellip;", "…");
    let collapsed = decoded.split_whitespace().collect::<Vec<_>>().join(" ");
    if collapsed.is_empty() {
        None
    } else {
        Some(collapsed)
    }
}

fn current_anime_season(now_secs: u64) -> (&'static str, i32) {
    let days = (now_secs / 86_400) as i64;
    let (year, month, _day) = civil_from_days(days);
    let season = match month {
        1..=3 => "WINTER",
        4..=6 => "SPRING",
        7..=9 => "SUMMER",
        _ => "FALL",
    };
    (season, year as i32)
}

fn normalize_anime_season<'a>(input: Option<&str>, fallback: &'a str) -> &'a str {
    match input
        .map(|s| s.trim().to_ascii_uppercase())
        .as_deref()
    {
        Some("WINTER") => "WINTER",
        Some("SPRING") => "SPRING",
        Some("SUMMER") => "SUMMER",
        Some("FALL") | Some("AUTUMN") => "FALL",
        _ => fallback,
    }
}

fn format_utc_date(epoch_secs: i64) -> String {
    let days = epoch_secs.div_euclid(86_400);
    let (y, m, d) = civil_from_days(days);
    format!("{y:04}-{m:02}-{d:02}")
}

fn format_anilist_date(v: Option<&Value>) -> Option<String> {
    let obj = v?.as_object()?;
    let y = parse_i32_flexible(obj.get("year"))?;
    if y <= 0 {
        return None;
    }
    let m = parse_u32_flexible(obj.get("month"));
    let d = parse_u32_flexible(obj.get("day"));
    match (m, d) {
        (Some(m), Some(d)) if m > 0 && d > 0 => Some(format!("{y:04}-{m:02}-{d:02}")),
        (Some(m), _) if m > 0 => Some(format!("{y:04}-{m:02}")),
        _ => Some(format!("{y:04}")),
    }
}

fn extract_string_list(v: Option<&Value>) -> Vec<String> {
    v.and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|item| non_empty_string(Some(item)))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default()
}

fn parse_jikan_duration_mins(raw: Option<&str>) -> Option<u32> {
    let s = raw?.trim().to_ascii_lowercase();
    if s.is_empty() || s == "unknown" {
        return None;
    }
    let tokens: Vec<&str> = s.split_whitespace().collect();
    let mut total_mins: u32 = 0;
    let mut i = 0;
    while i < tokens.len() {
        if let Ok(n) = tokens[i].parse::<u32>() {
            let unit = tokens.get(i + 1).copied().unwrap_or("");
            if unit.starts_with("hr") || unit.starts_with("hour") {
                total_mins = total_mins.saturating_add(n.saturating_mul(60));
                i += 2;
                continue;
            } else if unit.starts_with("min") {
                total_mins = total_mins.saturating_add(n);
                i += 2;
                continue;
            }
        }
        i += 1;
    }
    if total_mins > 0 {
        Some(total_mins)
    } else {
        None
    }
}

// ---------------------------------------------------------------------------
// TMDB & IMDb mappers
// ---------------------------------------------------------------------------

fn pick_tmdb_logo(logos: Option<&Value>, use_gateway: bool) -> Option<String> {
    let arr = logos?.as_array()?;
    let mut chosen: Option<&Value> = None;
    for pref in [Some("en"), Some(""), None] {
        for entry in arr {
            let Some(path) = entry.get("file_path") else {
                continue;
            };
            if non_empty_string(Some(path)).is_none() {
                continue;
            }
            let lang = entry.get("iso_639_1").and_then(Value::as_str);
            if lang == pref {
                chosen = Some(path);
                break;
            }
        }
        if chosen.is_some() {
            break;
        }
    }
    if chosen.is_none() {
        chosen = arr.iter().find_map(|e| {
            let p = e.get("file_path")?;
            if non_empty_string(Some(p)).is_some() {
                Some(p)
            } else {
                None
            }
        });
    }
    tmdb_image_url(chosen, use_gateway, "w780")
}

fn pick_tmdb_certification(d: &Value, kind: &str) -> Option<String> {
    if kind == "tv" {
        let rows = d
            .get("content_ratings")
            .and_then(|c| c.get("results"))
            .and_then(Value::as_array)?;
        for cc in ["US", "IN", "GB"] {
            if let Some(hit) = rows.iter().find_map(|r| {
                let code = r.get("iso_3166_1").and_then(Value::as_str)?;
                if code.eq_ignore_ascii_case(cc) {
                    non_empty_string(r.get("rating"))
                } else {
                    None
                }
            }) {
                return Some(hit);
            }
        }
        return rows.iter().find_map(|r| non_empty_string(r.get("rating")));
    }

    let rows = d
        .get("release_dates")
        .and_then(|c| c.get("results"))
        .and_then(Value::as_array)?;
    for cc in ["US", "IN", "GB"] {
        if let Some(block) = rows.iter().find(|r| {
            r.get("iso_3166_1")
                .and_then(Value::as_str)
                .is_some_and(|code| code.eq_ignore_ascii_case(cc))
        }) {
            if let Some(cert) = block
                .get("release_dates")
                .and_then(Value::as_array)
                .and_then(|arr| {
                    arr.iter()
                        .find_map(|rd| non_empty_string(rd.get("certification")))
                })
            {
                return Some(cert);
            }
        }
    }
    rows.iter().find_map(|block| {
        block
            .get("release_dates")
            .and_then(Value::as_array)
            .and_then(|arr| {
                arr.iter()
                    .find_map(|rd| non_empty_string(rd.get("certification")))
            })
    })
}

fn map_tmdb_item(raw: &Value, default_kind: &str, use_gateway: bool) -> Option<ExploreItem> {
    let id = non_empty_string(raw.get("id"))?;
    let media_type = raw
        .get("media_type")
        .and_then(Value::as_str)
        .unwrap_or(default_kind);
    if media_type == "person" {
        return None;
    }
    let kind = if media_type == "tv" { "tv" } else { "movie" };
    let title =
        non_empty_string(raw.get("title")).or_else(|| non_empty_string(raw.get("name")))?;
    let date = non_empty_string(raw.get("release_date"))
        .or_else(|| non_empty_string(raw.get("first_air_date")));
    let year = date
        .map(|d| d.chars().take(4).collect::<String>())
        .filter(|y| !y.is_empty());

    Some(ExploreItem {
        id,
        title,
        media_type: kind.to_string(),
        source: "tmdb".to_string(),
        year,
        rating: positive_rating(raw.get("vote_average")),
        poster_url: tmdb_image_url(raw.get("poster_path"), use_gateway, "w780"),
        backdrop_url: tmdb_image_url(raw.get("backdrop_path"), use_gateway, "w1280"),
        overview: non_empty_string(raw.get("overview")),
    })
}

fn map_imdb_item(t: &Value, use_gateway: bool) -> Option<ExploreItem> {
    if t.get("isAdult").and_then(Value::as_bool) == Some(true) {
        return None;
    }
    let id = non_empty_string(t.get("id"))?;
    let title = non_empty_string(t.get("primaryTitle"))
        .or_else(|| non_empty_string(t.get("originalTitle")))?;
    let raw_type = t.get("type").and_then(Value::as_str).unwrap_or("");
    let media_type = if raw_type.starts_with("TV") {
        "tv"
    } else {
        "movie"
    };
    let year = non_empty_string(t.get("startYear"));
    let rating = positive_rating(t.get("rating").and_then(|r| r.get("aggregateRating")));
    let img_url = imdb_image_url(
        t.get("primaryImage")
            .and_then(|i| i.get("url"))
            .and_then(Value::as_str),
        use_gateway,
    );

    Some(ExploreItem {
        id,
        title,
        media_type: media_type.to_string(),
        source: "imdb".to_string(),
        year,
        rating,
        poster_url: img_url,
        backdrop_url: None,
        overview: non_empty_string(t.get("plot")),
    })
}

fn normalize_category(category: &str) -> &'static str {
    match category.trim().to_ascii_lowercase().as_str() {
        "movies" | "popular_movies" => "movies",
        "series" | "tv" | "popular_tv" => "series",
        "kdrama" | "k-drama" | "k_drama" => "kdrama",
        "top_rated" | "top-rated" => "top_rated",
        "top_rated_tv" => "top_rated_tv",
        "upcoming" => "upcoming",
        "action" => "action",
        "comedy" => "comedy",
        "scifi" | "sci-fi" | "sci_fi" => "scifi",
        _ => "trending",
    }
}

async fn fetch_tmdb_feed(category: &str, use_gateway: bool) -> Result<Vec<ExploreItem>, String> {
    let (endpoint, default_kind) = match category {
        "movies" => ("trending/movie/week?language=en-US", "movie"),
        "series" => ("trending/tv/week?language=en-US", "tv"),
        "kdrama" => (
            "discover/tv?with_origin_country=KR&sort_by=popularity.desc&language=en-US&page=1",
            "tv",
        ),
        "top_rated" => ("movie/top_rated?language=en-US&page=1", "movie"),
        "top_rated_tv" => ("tv/top_rated?language=en-US&page=1", "tv"),
        "upcoming" => ("movie/upcoming?language=en-US&page=1", "movie"),
        "action" => (
            "discover/movie?with_genres=28&sort_by=popularity.desc&language=en-US&page=1",
            "movie",
        ),
        "comedy" => (
            "discover/movie?with_genres=35&sort_by=popularity.desc&language=en-US&page=1",
            "movie",
        ),
        "scifi" => (
            "discover/movie?with_genres=878&sort_by=popularity.desc&language=en-US&page=1",
            "movie",
        ),
        _ => ("trending/all/week?language=en-US", "movie"),
    };
    let data = tmdb_get(endpoint, use_gateway).await?;
    let items = data
        .get("results")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|r| map_tmdb_item(r, default_kind, use_gateway))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();
    if items.is_empty() {
        return Err("Empty TMDB feed response".to_string());
    }
    Ok(items)
}

async fn fetch_imdb_feed(category: &str, use_gateway: bool) -> Result<Vec<ExploreItem>, String> {
    let query = match category {
        "movies" => "types=MOVIE&sortBy=SORT_BY_POPULARITY&sortOrder=DESC&pageSize=24",
        "series" => "types=TV_SERIES&sortBy=SORT_BY_POPULARITY&sortOrder=DESC&pageSize=24",
        "kdrama" => "types=TV_SERIES&countryCodes=KR&sortBy=SORT_BY_POPULARITY&sortOrder=DESC&pageSize=24",
        "top_rated" => {
            "types=MOVIE&minAggregateRating=7.8&minVoteCount=50000&sortBy=SORT_BY_USER_RATING&sortOrder=DESC&pageSize=24"
        }
        "top_rated_tv" => {
            "types=TV_SERIES&minAggregateRating=7.5&minVoteCount=10000&sortBy=SORT_BY_USER_RATING&sortOrder=DESC&pageSize=24"
        }
        "upcoming" => "types=MOVIE&sortBy=SORT_BY_RELEASE_DATE&sortOrder=DESC&pageSize=24",
        "action" => "types=MOVIE&genres=Action&sortBy=SORT_BY_POPULARITY&sortOrder=DESC&pageSize=24",
        "comedy" => "types=MOVIE&genres=Comedy&sortBy=SORT_BY_POPULARITY&sortOrder=DESC&pageSize=24",
        "scifi" => "types=MOVIE&genres=Sci-Fi&sortBy=SORT_BY_POPULARITY&sortOrder=DESC&pageSize=24",
        _ => "sortBy=SORT_BY_POPULARITY&sortOrder=DESC&pageSize=24",
    };
    let data = imdb_get(&format!("titles?{query}"), use_gateway).await?;
    let items = data
        .get("titles")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|t| map_imdb_item(t, use_gateway))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();
    if items.is_empty() {
        return Err("Empty IMDb feed response".to_string());
    }
    Ok(items)
}

async fn fetch_tmdb_detail(
    id: &str,
    media_type: &str,
    use_gateway: bool,
) -> Result<ExploreDetail, String> {
    let kind = if media_type.eq_ignore_ascii_case("tv") {
        "tv"
    } else {
        "movie"
    };
    let extra_ratings = if kind == "tv" {
        "content_ratings"
    } else {
        "release_dates"
    };
    let path = format!(
        "{kind}/{}?append_to_response=credits,videos,images,{extra_ratings},external_ids&include_image_language=en,ja,ko,null&language=en-US",
        percent_encode(id)
    );
    let d = tmdb_get(&path, use_gateway).await?;
    let resolved_id = non_empty_string(d.get("id")).unwrap_or_else(|| id.to_string());
    let title = non_empty_string(d.get("title"))
        .or_else(|| non_empty_string(d.get("name")))
        .ok_or_else(|| "Title not found.".to_string())?;
    let date = non_empty_string(d.get("release_date"))
        .or_else(|| non_empty_string(d.get("first_air_date")));
    let year = date
        .map(|s| s.chars().take(4).collect::<String>())
        .filter(|y| !y.is_empty());

    let runtime_mins = d
        .get("runtime")
        .and_then(Value::as_u64)
        .or_else(|| {
            d.get("episode_run_time")
                .and_then(Value::as_array)
                .and_then(|arr| arr.first())
                .and_then(Value::as_u64)
        })
        .unwrap_or(0);
    let genres = d
        .get("genres")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|g| non_empty_string(g.get("name")))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();

    let credits = d
        .get("credits")
        .and_then(|c| c.get("cast"))
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|p| {
                    let name = non_empty_string(p.get("name"))?;
                    Some(ExploreCredit {
                        name,
                        role: non_empty_string(p.get("character"))
                            .unwrap_or_else(|| "Cast".to_string()),
                        category: "actor".to_string(),
                        image_url: tmdb_image_url(p.get("profile_path"), use_gateway, "w500"),
                        person_id: non_empty_string(p.get("id")),
                    })
                })
                .take(20)
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();
    let cast = credits
        .iter()
        .take(15)
        .map(|c| c.name.clone())
        .collect::<Vec<_>>();

    let mut raw_crew: Vec<&Value> = d
        .get("credits")
        .and_then(|c| c.get("crew"))
        .and_then(Value::as_array)
        .map(|arr| arr.iter().collect())
        .unwrap_or_default();
    raw_crew.sort_by_key(|c| {
        match c
            .get("job")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_ascii_lowercase()
            .as_str()
        {
            "director" => 0u8,
            "creator" => 1,
            "executive producer" => 2,
            "screenplay" => 3,
            "writer" => 4,
            "director of photography" => 5,
            "original music composer" => 6,
            _ => 99,
        }
    });
    let mut crew = Vec::new();
    let mut seen_crew = HashSet::new();
    for cr in raw_crew {
        let Some(name) = non_empty_string(cr.get("name")) else {
            continue;
        };
        let pid = non_empty_string(cr.get("id"));
        if let Some(ref pid_val) = pid {
            if !seen_crew.insert(pid_val.clone()) {
                continue;
            }
        }
        crew.push(ExploreCredit {
            name,
            role: non_empty_string(cr.get("job"))
                .or_else(|| non_empty_string(cr.get("department")))
                .unwrap_or_else(|| "Crew".to_string()),
            category: "crew".to_string(),
            image_url: tmdb_image_url(cr.get("profile_path"), use_gateway, "w500"),
            person_id: pid,
        });
        if crew.len() >= 12 {
            break;
        }
    }

    let mut raw_videos: Vec<&Value> = d
        .get("videos")
        .and_then(|v| v.get("results"))
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter(|v| {
                    v.get("site")
                        .and_then(Value::as_str)
                        .is_some_and(|s| s.eq_ignore_ascii_case("youtube"))
                        && non_empty_string(v.get("key")).is_some()
                })
                .collect()
        })
        .unwrap_or_default();
    raw_videos.sort_by_key(|v| {
        let rank = match v
            .get("type")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_ascii_lowercase()
            .as_str()
        {
            "trailer" => 0u8,
            "teaser" => 1,
            "featurette" => 2,
            "clip" => 3,
            "behind the scenes" => 4,
            _ => 9,
        };
        let official_rank = if v.get("official").and_then(Value::as_bool) == Some(true) {
            0u8
        } else {
            1
        };
        (rank, official_rank)
    });
    let videos = raw_videos
        .into_iter()
        .take(12)
        .filter_map(|v| {
            let key = non_empty_string(v.get("key"))?;
            let video_type =
                non_empty_string(v.get("type")).unwrap_or_else(|| "Video".to_string());
            let name = non_empty_string(v.get("name")).unwrap_or_else(|| video_type.clone());
            let official = v.get("official").and_then(Value::as_bool).unwrap_or(false);
            let thumb_url = Some(format!(
                "https://i.ytimg.com/vi/{}/hqdefault.jpg",
                percent_encode(&key)
            ));
            Some(ExploreVideoAsset {
                key,
                name,
                site: "YouTube".to_string(),
                video_type,
                official,
                thumb_url,
            })
        })
        .collect::<Vec<_>>();
    let trailer_key = videos
        .iter()
        .find(|v| {
            v.video_type.eq_ignore_ascii_case("trailer")
                || v.video_type.eq_ignore_ascii_case("teaser")
        })
        .or_else(|| videos.first())
        .map(|v| v.key.clone());

    let seasons = d
        .get("seasons")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|s| {
                    let s_num = parse_i32_flexible(s.get("season_number"))?;
                    if s_num < 0 {
                        return None;
                    }
                    Some(ExploreSeasonBrief {
                        season_number: s_num,
                        name: non_empty_string(s.get("name"))
                            .unwrap_or_else(|| format!("Season {s_num}")),
                        episode_count: parse_u32_flexible(s.get("episode_count")).unwrap_or(0),
                        air_date: non_empty_string(s.get("air_date")),
                        poster_url: tmdb_image_url(s.get("poster_path"), use_gateway, "w500"),
                        overview: non_empty_string(s.get("overview")),
                    })
                })
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();

    let ext = d.get("external_ids");
    let imdb_id = ext.and_then(|e| non_empty_string(e.get("imdb_id")));
    let tvdb_id = ext.and_then(|e| non_empty_string(e.get("tvdb_id")));
    let external_ids = ExploreExternalIds {
        imdb_id: imdb_id.clone(),
        tvdb_id: tvdb_id.clone(),
        tmdb_id: Some(resolved_id.clone()),
        anilist_id: None,
        mal_id: None,
    };

    let mut logo_url = pick_tmdb_logo(d.get("images").and_then(|i| i.get("logos")), use_gateway);
    if logo_url.is_none() && fanart_api_key().is_some() {
        let fanart_lookup = if kind == "tv" {
            tvdb_id.as_deref().map(|fid| ("tv", fid))
        } else {
            imdb_id
                .as_deref()
                .or(Some(resolved_id.as_str()))
                .map(|fid| ("movies", fid))
        };
        if let Some((f_kind, f_id)) = fanart_lookup {
            logo_url = fetch_fanart_logo_internal(f_kind, f_id).await;
        }
    }

    let rating = positive_rating(d.get("vote_average"));
    let vote_count = parse_u64_flexible(d.get("vote_count"));
    let seasons_count = parse_u32_flexible(d.get("number_of_seasons")).or_else(|| {
        if seasons.is_empty() {
            None
        } else {
            u32::try_from(seasons.len()).ok()
        }
    });

    Ok(ExploreDetail {
        id: resolved_id,
        title,
        media_type: kind.to_string(),
        source: "tmdb".to_string(),
        year,
        runtime: format_runtime_minutes(runtime_mins),
        rating,
        genres,
        poster_url: tmdb_image_url(d.get("poster_path"), use_gateway, "w780"),
        backdrop_url: tmdb_image_url(d.get("backdrop_path"), use_gateway, "w1280"),
        overview: non_empty_string(d.get("overview")),
        cast,
        tagline: non_empty_string(d.get("tagline")),
        vote_average: rating,
        vote_count,
        status: non_empty_string(d.get("status")),
        certification: pick_tmdb_certification(&d, kind),
        original_title: non_empty_string(d.get("original_title"))
            .or_else(|| non_empty_string(d.get("original_name"))),
        original_language: non_empty_string(d.get("original_language")),
        logo_url,
        trailer_key,
        credits,
        crew,
        videos,
        seasons,
        seasons_count,
        external_ids: Some(external_ids),
    })
}

async fn fetch_imdb_detail(id: &str, use_gateway: bool) -> Result<ExploreDetail, String> {
    let encoded_id = percent_encode(id);
    let t = imdb_get(&format!("titles/{encoded_id}"), use_gateway).await?;
    let resolved_id = non_empty_string(t.get("id")).unwrap_or_else(|| id.to_string());
    let title = non_empty_string(t.get("primaryTitle"))
        .or_else(|| non_empty_string(t.get("originalTitle")))
        .ok_or_else(|| "Title not found.".to_string())?;
    let raw_type = t.get("type").and_then(Value::as_str).unwrap_or("");
    let media_type = if raw_type.starts_with("TV") {
        "tv"
    } else {
        "movie"
    };
    let runtime_mins = t
        .get("runtimeSeconds")
        .and_then(Value::as_u64)
        .map(|s| s / 60)
        .unwrap_or(0);
    let genres = extract_string_list(t.get("genres"));

    let mut cast = Vec::new();
    let mut credits = Vec::new();
    if let Ok(cred_data) = imdb_get(
        &format!("titles/{encoded_id}/credits?pageSize=12"),
        use_gateway,
    )
    .await
    {
        if let Some(arr) = cred_data.get("credits").and_then(Value::as_array) {
            for c in arr {
                let person = c.get("name");
                let Some(name) =
                    non_empty_string(person.and_then(|n| n.get("displayName")))
                else {
                    continue;
                };
                if !cast.contains(&name) && cast.len() < 15 {
                    cast.push(name.clone());
                }
                let role = c
                    .get("characters")
                    .and_then(Value::as_array)
                    .map(|chars| {
                        chars
                            .iter()
                            .filter_map(|v| non_empty_string(Some(v)))
                            .collect::<Vec<_>>()
                            .join(", ")
                    })
                    .filter(|s| !s.is_empty())
                    .or_else(|| non_empty_string(c.get("category")))
                    .unwrap_or_else(|| "Cast".to_string());
                let image_url = imdb_image_url(
                    person
                        .and_then(|n| n.get("primaryImage"))
                        .and_then(|i| i.get("url"))
                        .and_then(Value::as_str),
                    use_gateway,
                );
                credits.push(ExploreCredit {
                    name,
                    role,
                    category: non_empty_string(c.get("category"))
                        .unwrap_or_else(|| "actor".to_string()),
                    image_url,
                    person_id: non_empty_string(person.and_then(|n| n.get("id"))),
                });
                if credits.len() >= 15 {
                    break;
                }
            }
        }
    }
    if cast.is_empty() {
        if let Some(stars) = t.get("stars").and_then(Value::as_array) {
            for s in stars {
                if let Some(name) = non_empty_string(s.get("displayName")) {
                    if !cast.contains(&name) {
                        cast.push(name.clone());
                        credits.push(ExploreCredit {
                            name,
                            role: "Cast".to_string(),
                            category: "actor".to_string(),
                            image_url: None,
                            person_id: non_empty_string(s.get("id")),
                        });
                    }
                }
            }
        }
    }

    let poster_url = imdb_image_url(
        t.get("primaryImage")
            .and_then(|i| i.get("url"))
            .and_then(Value::as_str),
        use_gateway,
    );
    let rating = positive_rating(t.get("rating").and_then(|r| r.get("aggregateRating")));
    let vote_count = parse_u64_flexible(t.get("rating").and_then(|r| r.get("voteCount")));
    let logo_url = if media_type == "movie" && fanart_api_key().is_some() {
        fetch_fanart_logo_internal("movies", &resolved_id).await
    } else {
        None
    };

    Ok(ExploreDetail {
        id: resolved_id.clone(),
        title,
        media_type: media_type.to_string(),
        source: "imdb".to_string(),
        year: non_empty_string(t.get("startYear")),
        runtime: format_runtime_minutes(runtime_mins),
        rating,
        genres,
        poster_url,
        backdrop_url: None,
        overview: non_empty_string(t.get("plot")),
        cast,
        tagline: None,
        vote_average: rating,
        vote_count,
        status: None,
        certification: None,
        original_title: non_empty_string(t.get("originalTitle")),
        original_language: None,
        logo_url,
        trailer_key: None,
        credits,
        crew: Vec::new(),
        videos: Vec::new(),
        seasons: Vec::new(),
        seasons_count: None,
        external_ids: Some(ExploreExternalIds {
            imdb_id: Some(resolved_id),
            tvdb_id: None,
            tmdb_id: None,
            anilist_id: None,
            mal_id: None,
        }),
    })
}

// ---------------------------------------------------------------------------
// Fanart.tv v3 clearlogo helper
// ---------------------------------------------------------------------------

fn normalize_fanart_kind(media_type: &str) -> Option<&'static str> {
    match media_type.trim().to_ascii_lowercase().as_str() {
        "movie" | "movies" | "film" => Some("movies"),
        "tv" | "series" | "show" | "anime" => Some("tv"),
        _ => None,
    }
}

fn is_safe_provider_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 32
        && id
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
}

fn pick_fanart_logo_url(data: &Value, kind: &str) -> Option<String> {
    let keys: &[&str] = if kind == "tv" {
        &["hdtvlogo", "clearlogo"]
    } else {
        &["hdmovielogo", "movielogo"]
    };
    for key in keys {
        let Some(arr) = data.get(*key).and_then(Value::as_array) else {
            continue;
        };
        let mut candidates: Vec<(u8, i64, String)> = Vec::new();
        for item in arr {
            let Some(url) = normalize_https_image_url(item.get("url")) else {
                continue;
            };
            let is_fanart_host = reqwest::Url::parse(&url)
                .ok()
                .and_then(|u| u.host_str().map(|h| h.eq_ignore_ascii_case("assets.fanart.tv")))
                .unwrap_or(false);
            if !is_fanart_host {
                continue;
            }
            let lang = item
                .get("lang")
                .and_then(Value::as_str)
                .unwrap_or("")
                .trim()
                .to_ascii_lowercase();
            let lang_rank = match lang.as_str() {
                "en" => 0u8,
                "ja" | "" | "00" => 1,
                _ => 2,
            };
            let likes = parse_i64_flexible(item.get("likes")).unwrap_or(0);
            candidates.push((lang_rank, likes, url));
        }
        candidates.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| b.1.cmp(&a.1)));
        if let Some((_, _, best_url)) = candidates.into_iter().next() {
            return Some(best_url);
        }
    }
    None
}

async fn fetch_fanart_logo_internal(kind: &str, id: &str) -> Option<String> {
    let clean_id = id.trim();
    if !is_safe_provider_id(clean_id) {
        return None;
    }
    let api_key = fanart_api_key()?;
    let cache_key = format!("fanart_logo:v1:{kind}:{clean_id}");
    if let Some(cached) = disk_cache_get::<String>(&cache_key, DETAIL_CACHE_TTL_SECS).await {
        return Some(cached);
    }
    let url = format!(
        "{FANART_API_BASE}/{kind}/{}?api_key={}",
        percent_encode(clean_id),
        percent_encode(&api_key)
    );
    let data = fetch_json(&url, default_json_headers(), &format!("fanart/{kind}"))
        .await
        .ok()?;
    let logo = pick_fanart_logo_url(&data, kind)?;
    disk_cache_set(&cache_key, &logo).await;
    Some(logo)
}

// ---------------------------------------------------------------------------
// AniList GraphQL, AniZip & Jikan v4 mappers
// ---------------------------------------------------------------------------

fn map_anilist_next_airing(v: Option<&Value>, now_secs: i64) -> Option<AnimeNextAiring> {
    let obj = v?.as_object()?;
    let episode = parse_u32_flexible(obj.get("episode"))?;
    let airing_at = parse_i64_flexible(obj.get("airingAt"))?;
    let time_until_airing = parse_i64_flexible(obj.get("timeUntilAiring"))
        .unwrap_or_else(|| (airing_at - now_secs).max(0));
    Some(AnimeNextAiring {
        episode,
        airing_at,
        time_until_airing,
    })
}

fn map_anilist_media(raw: &Value, now_secs: i64) -> Option<AnimeMediaItem> {
    let id = parse_u64_flexible(raw.get("id"))?;
    let title_obj = raw.get("title");
    let eng = title_obj.and_then(|t| non_empty_string(t.get("english")));
    let romaji = title_obj.and_then(|t| non_empty_string(t.get("romaji")));
    let native = title_obj.and_then(|t| non_empty_string(t.get("native")));
    let title = eng.or_else(|| romaji.clone()).or_else(|| native.clone())?;

    let cover_obj = raw.get("coverImage");
    let cover_image = normalize_https_image_url(cover_obj.and_then(|c| c.get("extraLarge")))
        .or_else(|| normalize_https_image_url(cover_obj.and_then(|c| c.get("large"))));
    let average_score = parse_u32_flexible(raw.get("averageScore"));
    let rating = average_score
        .filter(|s| *s > 0)
        .map(|s| ((s as f64) / 10.0 * 10.0).round() / 10.0);
    let description = raw
        .get("description")
        .and_then(Value::as_str)
        .and_then(strip_simple_html);

    Some(AnimeMediaItem {
        id,
        mal_id: parse_u64_flexible(raw.get("idMal")),
        title,
        romaji_title: romaji,
        native_title: native,
        source: "anilist".to_string(),
        banner_image: normalize_https_image_url(raw.get("bannerImage")),
        cover_image,
        cover_color: non_empty_string(cover_obj.and_then(|c| c.get("color"))),
        description,
        average_score,
        rating,
        popularity: parse_u64_flexible(raw.get("popularity")),
        episodes: parse_u32_flexible(raw.get("episodes")),
        duration_mins: parse_u32_flexible(raw.get("duration")),
        status: non_empty_string(raw.get("status")),
        format: non_empty_string(raw.get("format")),
        season: non_empty_string(raw.get("season")),
        season_year: parse_i32_flexible(raw.get("seasonYear")),
        genres: extract_string_list(raw.get("genres")),
        next_airing_episode: map_anilist_next_airing(raw.get("nextAiringEpisode"), now_secs),
    })
}

fn map_anilist_media_list(section: Option<&Value>, now_secs: i64) -> Vec<AnimeMediaItem> {
    section
        .and_then(|s| s.get("media"))
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|m| map_anilist_media(m, now_secs))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default()
}

fn map_jikan_item(raw: &Value) -> Option<AnimeMediaItem> {
    let mal_id = parse_u64_flexible(raw.get("mal_id"))?;
    let title = non_empty_string(raw.get("title_english"))
        .or_else(|| non_empty_string(raw.get("title")))
        .or_else(|| non_empty_string(raw.get("title_japanese")))?;
    let images = raw.get("images");
    let cover_image = normalize_https_image_url(
        images
            .and_then(|i| i.get("webp"))
            .and_then(|w| w.get("large_image_url")),
    )
    .or_else(|| {
        normalize_https_image_url(
            images
                .and_then(|i| i.get("jpg"))
                .and_then(|j| j.get("large_image_url")),
        )
    })
    .or_else(|| {
        normalize_https_image_url(
            images
                .and_then(|i| i.get("jpg"))
                .and_then(|j| j.get("image_url")),
        )
    });
    let rating = positive_rating(raw.get("score"));
    let average_score = rating.map(|r| (r * 10.0).round() as u32);
    let genres = raw
        .get("genres")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|g| non_empty_string(g.get("name")))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();
    let season = non_empty_string(raw.get("season")).map(|s| s.to_ascii_uppercase());

    Some(AnimeMediaItem {
        id: mal_id,
        mal_id: Some(mal_id),
        title,
        romaji_title: non_empty_string(raw.get("title")),
        native_title: non_empty_string(raw.get("title_japanese")),
        source: "jikan".to_string(),
        banner_image: None,
        cover_image,
        cover_color: None,
        description: raw
            .get("synopsis")
            .and_then(Value::as_str)
            .and_then(strip_simple_html),
        average_score,
        rating,
        popularity: parse_u64_flexible(raw.get("members")),
        episodes: parse_u32_flexible(raw.get("episodes")),
        duration_mins: parse_jikan_duration_mins(raw.get("duration").and_then(Value::as_str)),
        status: non_empty_string(raw.get("status")),
        format: non_empty_string(raw.get("type")),
        season,
        season_year: parse_i32_flexible(raw.get("year")),
        genres,
        next_airing_episode: None,
    })
}

async fn fetch_jikan_search(query: &str) -> Result<Vec<AnimeMediaItem>, String> {
    let url = format!(
        "{JIKAN_API_BASE}/anime?q={}&limit=12&sfw=true",
        percent_encode(query)
    );
    let data = fetch_json(&url, default_json_headers(), "jikan/anime").await?;
    let items = data
        .get("data")
        .and_then(Value::as_array)
        .map(|arr| arr.iter().filter_map(map_jikan_item).collect::<Vec<_>>())
        .unwrap_or_default();
    Ok(items)
}

async fn fetch_anizip_mapping(anilist_id: u64) -> Option<AniZipMapping> {
    let cache_key = format!("anizip:v1:{anilist_id}");
    if let Some(cached) = disk_cache_get::<AniZipMapping>(&cache_key, DETAIL_CACHE_TTL_SECS).await {
        return Some(cached);
    }
    let url = format!("{ANIZIP_API_BASE}/mappings?anilist_id={anilist_id}");
    let data = match fetch_json(&url, default_json_headers(), "anizip/mappings").await {
        Ok(d) => d,
        Err(err) => {
            log_warn(
                LOG_CTX,
                &format!("AniZip lookup failed for {anilist_id} ({err})"),
            );
            return None;
        }
    };
    let mappings = data.get("mappings");
    let mut episodes = Vec::new();
    if let Some(ep_map) = data.get("episodes").and_then(Value::as_object) {
        for (ep_key, ep_val) in ep_map {
            let Some(ep_num) = parse_u32_flexible(ep_val.get("episodeNumber"))
                .or_else(|| ep_key.trim().parse::<u32>().ok())
            else {
                continue;
            };
            let title_obj = ep_val.get("title");
            let title = title_obj
                .and_then(|t| {
                    non_empty_string(t.get("en"))
                        .or_else(|| non_empty_string(t.get("x-jat")))
                        .or_else(|| non_empty_string(t.get("ja")))
                })
                .or_else(|| non_empty_string(title_obj));
            episodes.push(AniZipEpisode {
                episode_number: ep_num,
                season_number: parse_u32_flexible(ep_val.get("seasonNumber")),
                absolute_episode_number: parse_u32_flexible(ep_val.get("absoluteEpisodeNumber")),
                title,
                overview: non_empty_string(ep_val.get("overview")),
                air_date: non_empty_string(ep_val.get("airDate")),
                runtime_mins: parse_u32_flexible(ep_val.get("runtime")),
                image_url: normalize_https_image_url(ep_val.get("image")),
                rating: positive_rating(ep_val.get("rating")),
            });
        }
        episodes.sort_by_key(|e| (e.season_number.unwrap_or(1), e.episode_number));
        episodes.truncate(MAX_ANIZIP_EPISODES);
    }

    let parsed = AniZipMapping {
        anilist_id: mappings.and_then(|m| parse_u64_flexible(m.get("anilist_id"))),
        mal_id: mappings.and_then(|m| parse_u64_flexible(m.get("mal_id"))),
        kitsu_id: mappings.and_then(|m| parse_u64_flexible(m.get("kitsu_id"))),
        anidb_id: mappings.and_then(|m| parse_u64_flexible(m.get("anidb_id"))),
        tvdb_id: mappings.and_then(|m| non_empty_string(m.get("thetvdb_id"))),
        tmdb_id: mappings.and_then(|m| non_empty_string(m.get("themoviedb_id"))),
        imdb_id: mappings.and_then(|m| non_empty_string(m.get("imdb_id"))),
        episode_count: parse_u32_flexible(data.get("episodeCount")),
        special_count: parse_u32_flexible(data.get("specialCount")),
        episodes,
    };
    disk_cache_set(&cache_key, &parsed).await;
    Some(parsed)
}

fn map_tvmaze_entry(raw: &Value) -> Option<TvScheduleItem> {
    let episode_id = parse_u64_flexible(raw.get("id"))?;
    let show = raw
        .get("_embedded")
        .and_then(|e| e.get("show"))
        .or_else(|| raw.get("show"))?;
    let show_id = parse_u64_flexible(show.get("id"))?;
    let show_name = non_empty_string(show.get("name"))?;
    let episode_name =
        non_empty_string(raw.get("name")).unwrap_or_else(|| "TBA".to_string());
    let network = non_empty_string(show.get("network").and_then(|n| n.get("name")))
        .or_else(|| non_empty_string(show.get("webChannel").and_then(|n| n.get("name"))));
    let summary = raw
        .get("summary")
        .and_then(Value::as_str)
        .and_then(strip_simple_html)
        .or_else(|| {
            show.get("summary")
                .and_then(Value::as_str)
                .and_then(strip_simple_html)
        });
    let still_url = normalize_https_image_url(raw.get("image").and_then(|i| i.get("original")))
        .or_else(|| normalize_https_image_url(raw.get("image").and_then(|i| i.get("medium"))));
    let poster_url = normalize_https_image_url(show.get("image").and_then(|i| i.get("medium")))
        .or_else(|| normalize_https_image_url(show.get("image").and_then(|i| i.get("original"))));
    let externals = show.get("externals");

    Some(TvScheduleItem {
        episode_id,
        show_id,
        show_name,
        episode_name,
        season: parse_u32_flexible(raw.get("season")),
        episode_number: parse_u32_flexible(raw.get("number")),
        airdate: non_empty_string(raw.get("airdate")),
        airtime: non_empty_string(raw.get("airtime")),
        airstamp: non_empty_string(raw.get("airstamp")),
        runtime_mins: parse_u32_flexible(raw.get("runtime"))
            .or_else(|| parse_u32_flexible(show.get("runtime"))),
        network,
        show_type: non_empty_string(show.get("type")),
        rating: positive_rating(show.get("rating").and_then(|r| r.get("average"))),
        genres: extract_string_list(show.get("genres")),
        summary,
        still_url,
        poster_url,
        imdb_id: externals.and_then(|e| non_empty_string(e.get("imdb"))),
        tvdb_id: externals.and_then(|e| non_empty_string(e.get("thetvdb"))),
        source: "tvmaze".to_string(),
        attribution: TVMAZE_ATTRIBUTION.to_string(),
    })
}

fn refresh_anime_countdown(next: &mut Option<AnimeNextAiring>, now_secs: i64) {
    let Some(info) = next.as_mut() else {
        return;
    };
    if info.airing_at + 3600 < now_secs {
        *next = None;
    } else {
        info.time_until_airing = (info.airing_at - now_secs).max(0);
    }
}

// ---------------------------------------------------------------------------
// Tauri IPC commands
// ---------------------------------------------------------------------------

/// Non-secret boolean capability flags so the UI knows which optional integrations exist.
#[tauri::command]
pub fn explore_get_capabilities() -> ExploreCapabilities {
    ExploreCapabilities {
        has_gateway: arch_api_url().is_some(),
        has_tmdb: tmdb_api_key().is_some(),
        has_fanart: fanart_api_key().is_some(),
        has_trakt: trakt_client_id().is_some(),
        has_simkl: simkl_client_id().is_some(),
        has_wetrakr: wetrakr_client_id().is_some(),
        has_mdblist: mdblist_device_client_id().is_some(),
        has_opensubtitles: opensubtitles_api_key().is_some(),
    }
}

#[tauri::command]
pub async fn explore_get_feed(category: String) -> Result<Vec<ExploreItem>, String> {
    let cat = normalize_category(&category);
    let tier = provider_tier();
    let cache_key = format!("feed:v1:{tier}:{cat}");
    if let Some(cached) = disk_cache_get::<Vec<ExploreItem>>(&cache_key, FEED_CACHE_TTL_SECS).await
    {
        if !cached.is_empty() {
            return Ok(cached);
        }
    }

    let mut last_err = String::from("No Explore provider available.");
    for mode in provider_chain() {
        let res = match mode {
            ProviderMode::GatewayTmdb => fetch_tmdb_feed(cat, true).await,
            ProviderMode::GatewayImdb => fetch_imdb_feed(cat, true).await,
            ProviderMode::DirectTmdb => fetch_tmdb_feed(cat, false).await,
            ProviderMode::DirectImdb => fetch_imdb_feed(cat, false).await,
        };
        match res {
            Ok(items) => {
                let matches_tier = matches!(
                    (tier, mode),
                    ("gw", ProviderMode::GatewayTmdb)
                        | ("tmdb", ProviderMode::DirectTmdb)
                        | ("imdb", ProviderMode::DirectImdb)
                );
                if matches_tier && !items.is_empty() {
                    disk_cache_set(&cache_key, &items).await;
                }
                return Ok(items);
            }
            Err(err) => {
                log_warn(
                    LOG_CTX,
                    &format!("Feed '{cat}' via {} failed ({err}); falling back", mode.label()),
                );
                last_err = err;
            }
        }
    }
    Err(last_err)
}

#[tauri::command]
pub async fn explore_search(query: String) -> Result<Vec<ExploreItem>, String> {
    let clean = query.trim();
    if clean.is_empty() {
        return Ok(Vec::new());
    }
    let encoded = percent_encode(clean);
    let mut last_err = String::from("No Explore provider available.");

    for mode in provider_chain() {
        let res = match mode {
            ProviderMode::GatewayTmdb | ProviderMode::DirectTmdb => {
                let use_gw = mode == ProviderMode::GatewayTmdb;
                tmdb_get(
                    &format!("search/multi?query={encoded}&language=en-US&page=1"),
                    use_gw,
                )
                .await
                .map(|data| {
                    data.get("results")
                        .and_then(Value::as_array)
                        .map(|arr| {
                            arr.iter()
                                .filter_map(|r| map_tmdb_item(r, "movie", use_gw))
                                .collect::<Vec<_>>()
                        })
                        .unwrap_or_default()
                })
            }
            ProviderMode::GatewayImdb | ProviderMode::DirectImdb => {
                let use_gw = mode == ProviderMode::GatewayImdb;
                imdb_get(&format!("search/titles?query={encoded}&limit=24"), use_gw)
                    .await
                    .map(|data| {
                        data.get("titles")
                            .and_then(Value::as_array)
                            .map(|arr| {
                                arr.iter()
                                    .filter_map(|t| map_imdb_item(t, use_gw))
                                    .collect::<Vec<_>>()
                            })
                            .unwrap_or_default()
                    })
            }
        };
        match res {
            Ok(items) => return Ok(items),
            Err(err) => {
                log_warn(
                    LOG_CTX,
                    &format!("Search via {} failed ({err}); falling back", mode.label()),
                );
                last_err = err;
            }
        }
    }
    Err(last_err)
}

#[tauri::command]
pub async fn explore_get_detail(
    id: String,
    media_type: String,
    source: String,
) -> Result<ExploreDetail, String> {
    let clean_id = id.trim();
    if clean_id.is_empty() {
        return Err("Title ID cannot be empty.".to_string());
    }
    let want_imdb = clean_id.starts_with("tt") || source.eq_ignore_ascii_case("imdb");
    let modes: Vec<ProviderMode> = if want_imdb {
        if arch_api_url().is_some() {
            vec![ProviderMode::GatewayImdb, ProviderMode::DirectImdb]
        } else {
            vec![ProviderMode::DirectImdb]
        }
    } else {
        provider_chain()
            .into_iter()
            .filter(|m| matches!(m, ProviderMode::GatewayTmdb | ProviderMode::DirectTmdb))
            .collect()
    };

    if modes.is_empty() {
        return Err("No compatible metadata provider is configured for this title ID.".to_string());
    }

    let kind_key = if media_type.eq_ignore_ascii_case("tv") {
        "tv"
    } else {
        "movie"
    };
    let tier = provider_tier();
    let fanart_flag = if fanart_api_key().is_some() {
        "f1"
    } else {
        "f0"
    };
    let cache_key = format!(
        "detail:v2:{tier}:{}:{fanart_flag}:{kind_key}:{clean_id}",
        if want_imdb { "imdb" } else { "tmdb" }
    );
    if let Some(cached) = disk_cache_get::<ExploreDetail>(&cache_key, DETAIL_CACHE_TTL_SECS).await {
        return Ok(cached);
    }

    let mut last_err = String::from("Failed to load title details.");
    for mode in modes {
        let res = match mode {
            ProviderMode::GatewayTmdb => fetch_tmdb_detail(clean_id, &media_type, true).await,
            ProviderMode::DirectTmdb => fetch_tmdb_detail(clean_id, &media_type, false).await,
            ProviderMode::GatewayImdb => fetch_imdb_detail(clean_id, true).await,
            ProviderMode::DirectImdb => fetch_imdb_detail(clean_id, false).await,
        };
        match res {
            Ok(detail) => {
                disk_cache_set(&cache_key, &detail).await;
                return Ok(detail);
            }
            Err(err) => {
                log_warn(
                    LOG_CTX,
                    &format!("Detail lookup via {} failed ({err})", mode.label()),
                );
                last_err = err;
            }
        }
    }
    Err(last_err)
}

#[tauri::command]
pub async fn explore_fetch_image(url: String) -> Result<Option<String>, String> {
    let raw = url.trim();
    if raw.is_empty() {
        return Ok(None);
    }
    let parsed = match reqwest::Url::parse(raw) {
        Ok(u) => u,
        Err(_) => return Ok(None),
    };
    if !is_allowed_image_url(&parsed) {
        return Ok(None);
    }

    let cache_key = parsed.as_str().to_string();
    {
        let mut cache = IMAGE_CACHE.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(hit) = cache.get(&cache_key) {
            return Ok(Some(hit));
        }
    }

    let client = image_client()?;
    let mut req = client.get(parsed.clone());
    if is_arch_gateway_url(&parsed) {
        let mut headers = gateway_headers();
        headers.remove(ACCEPT);
        req = req.headers(headers);
    } else {
        req = req.header(USER_AGENT, user_agent());
    }

    let mut resp = match req.send().await {
        Ok(r) => r,
        Err(err) => {
            log_warn(
                LOG_CTX,
                &format!("Image fetch failed: {}", sanitize_http_error(&err)),
            );
            return Ok(None);
        }
    };
    if !resp.status().is_success() {
        return Ok(None);
    }
    if let Some(len) = resp.content_length() {
        if len > MAX_IMAGE_BYTES as u64 {
            return Ok(None);
        }
    }

    let mut bytes = Vec::new();
    loop {
        match resp.chunk().await {
            Ok(Some(chunk)) => {
                if bytes.len().saturating_add(chunk.len()) > MAX_IMAGE_BYTES {
                    return Ok(None);
                }
                bytes.extend_from_slice(&chunk);
            }
            Ok(None) => break,
            Err(_) => return Ok(None),
        }
    }

    let Some(mime) = detect_image_mime(&bytes) else {
        return Ok(None);
    };
    let data_uri = format!("data:{mime};base64,{}", BASE64_STANDARD.encode(&bytes));

    {
        let mut cache = IMAGE_CACHE.lock().unwrap_or_else(|e| e.into_inner());
        cache.insert(cache_key, data_uri.clone());
    }
    Ok(Some(data_uri))
}

#[tauri::command]
pub async fn explore_get_anime_feed(
    genre: Option<String>,
    season: Option<String>,
    page: Option<u32>,
) -> Result<AnimeFeedResponse, String> {
    let now_u64 = unix_now_secs();
    let now_i64 = now_u64 as i64;
    let (current_season, current_year) = current_anime_season(now_u64);
    let resolved_season = normalize_anime_season(season.as_deref(), current_season);
    let safe_page = page.unwrap_or(1).clamp(1, 50);

    let genre_clean = genre.and_then(|g| {
        let trimmed = g.trim();
        if trimmed.is_empty()
            || trimmed.eq_ignore_ascii_case("all")
            || trimmed.chars().count() > 64
            || trimmed.chars().any(char::is_control)
        {
            None
        } else {
            Some(trimmed.to_string())
        }
    });
    let genre_cache_key = genre_clean
        .as_deref()
        .map(|g| g.to_ascii_lowercase())
        .unwrap_or_else(|| "all".to_string());
    let cache_key =
        format!("anime_feed:v1:{resolved_season}:{current_year}:{safe_page}:{genre_cache_key}");

    if let Some(mut cached) =
        disk_cache_get::<AnimeFeedResponse>(&cache_key, FEED_CACHE_TTL_SECS).await
    {
        if let Some(ref mut hero) = cached.hero {
            refresh_anime_countdown(&mut hero.next_airing_episode, now_i64);
        }
        for item in cached
            .trending
            .iter_mut()
            .chain(cached.popular_this_season.iter_mut())
            .chain(cached.top_rated.iter_mut())
        {
            refresh_anime_countdown(&mut item.next_airing_episode, now_i64);
        }
        return Ok(cached);
    }

    let genre_var = if genre_clean.is_some() {
        ", $genre: String"
    } else {
        ""
    };
    let genre_arg = if genre_clean.is_some() {
        ", genre: $genre"
    } else {
        ""
    };

    let query = format!(
        r#"fragment AnimeCard on Media {{
  id
  idMal
  title {{ english romaji native }}
  bannerImage
  coverImage {{ extraLarge large color }}
  description(asHtml: false)
  averageScore
  popularity
  episodes
  duration
  status
  format
  season
  seasonYear
  genres
  nextAiringEpisode {{ episode airingAt timeUntilAiring }}
}}
query ($page: Int, $season: MediaSeason, $seasonYear: Int{genre_var}) {{
  trending: Page(page: $page, perPage: 20) {{
    media(type: ANIME, sort: [TRENDING_DESC, POPULARITY_DESC], isAdult: false{genre_arg}) {{ ...AnimeCard }}
  }}
  seasonal: Page(page: $page, perPage: 20) {{
    media(type: ANIME, season: $season, seasonYear: $seasonYear, sort: [POPULARITY_DESC], isAdult: false{genre_arg}) {{ ...AnimeCard }}
  }}
  topRated: Page(page: $page, perPage: 20) {{
    media(type: ANIME, sort: [SCORE_DESC, POPULARITY_DESC], isAdult: false{genre_arg}) {{ ...AnimeCard }}
  }}
}}"#
    );

    let mut variables = json!({
        "page": safe_page,
        "season": resolved_season,
        "seasonYear": current_year,
    });
    if let Some(ref g) = genre_clean {
        if let Some(map) = variables.as_object_mut() {
            map.insert("genre".to_string(), Value::String(g.clone()));
        }
    }

    let resp = post_anilist_graphql(&query, variables, "anilist/feed").await?;
    let data = resp
        .get("data")
        .ok_or_else(|| "anilist/feed: missing data".to_string())?;
    let trending = map_anilist_media_list(data.get("trending"), now_i64);
    let popular_this_season = map_anilist_media_list(data.get("seasonal"), now_i64);
    let top_rated = map_anilist_media_list(data.get("topRated"), now_i64);

    let hero = trending
        .iter()
        .chain(popular_this_season.iter())
        .chain(top_rated.iter())
        .find(|m| m.banner_image.is_some())
        .or_else(|| trending.first())
        .or_else(|| popular_this_season.first())
        .cloned();

    let feed = AnimeFeedResponse {
        source: "anilist".to_string(),
        season: resolved_season.to_string(),
        season_year: current_year,
        page: safe_page,
        hero,
        trending,
        popular_this_season,
        top_rated,
    };
    if !feed.trending.is_empty()
        || !feed.popular_this_season.is_empty()
        || !feed.top_rated.is_empty()
    {
        disk_cache_set(&cache_key, &feed).await;
    }
    Ok(feed)
}

#[tauri::command]
pub async fn explore_get_anime_schedule() -> Result<AnimeScheduleResponse, String> {
    let now_i64 = unix_now_secs() as i64;
    let cache_key = "anime_schedule:v1";

    if let Some(mut cached) =
        disk_cache_get::<AnimeScheduleResponse>(cache_key, FEED_CACHE_TTL_SECS).await
    {
        for day in &mut cached.days {
            day.entries.retain(|e| e.airing_at >= now_i64 - 3600);
            for entry in &mut day.entries {
                entry.time_until_airing = (entry.airing_at - now_i64).max(0);
            }
        }
        cached.days.retain(|d| !d.entries.is_empty());
        if !cached.days.is_empty() {
            return Ok(cached);
        }
    }

    let start = now_i64.saturating_sub(3600);
    let end = now_i64.saturating_add(7 * 86_400);
    let query = r#"query ($start: Int, $end: Int, $page: Int) {
  Page(page: $page, perPage: 50) {
    pageInfo { hasNextPage }
    airingSchedules(airingAt_greater: $start, airingAt_lesser: $end, sort: [TIME]) {
      id
      airingAt
      timeUntilAiring
      episode
      media {
        id
        idMal
        isAdult
        title { english romaji }
        coverImage { extraLarge large color }
        bannerImage
        averageScore
        episodes
        format
        genres
      }
    }
  }
}"#;

    let mut grouped: BTreeMap<String, (i64, Vec<AnimeScheduleEntry>)> = BTreeMap::new();
    let mut got_page = false;
    for page_num in 1u32..=3 {
        let variables = json!({
            "start": start,
            "end": end,
            "page": page_num,
        });
        let resp = match post_anilist_graphql(query, variables, "anilist/schedule").await {
            Ok(v) => v,
            Err(err) => {
                if got_page {
                    log_warn(
                        LOG_CTX,
                        &format!("AniList schedule page {page_num} failed ({err}); using partial"),
                    );
                    break;
                }
                return Err(err);
            }
        };
        got_page = true;
        let page_obj = resp.get("data").and_then(|d| d.get("Page"));
        if let Some(arr) = page_obj
            .and_then(|p| p.get("airingSchedules"))
            .and_then(Value::as_array)
        {
            for item in arr {
                let Some(media) = item.get("media") else {
                    continue;
                };
                if media.get("isAdult").and_then(Value::as_bool) == Some(true) {
                    continue;
                }
                let Some(schedule_id) = parse_u64_flexible(item.get("id")) else {
                    continue;
                };
                let Some(anilist_id) = parse_u64_flexible(media.get("id")) else {
                    continue;
                };
                let Some(airing_at) = parse_i64_flexible(item.get("airingAt")) else {
                    continue;
                };
                let Some(episode) = parse_u32_flexible(item.get("episode")) else {
                    continue;
                };
                let title = non_empty_string(media.get("title").and_then(|t| t.get("english")))
                    .or_else(|| non_empty_string(media.get("title").and_then(|t| t.get("romaji"))))
                    .unwrap_or_else(|| format!("Anime #{anilist_id}"));
                let cover_obj = media.get("coverImage");
                let cover_image =
                    normalize_https_image_url(cover_obj.and_then(|c| c.get("extraLarge")))
                        .or_else(|| {
                            normalize_https_image_url(cover_obj.and_then(|c| c.get("large")))
                        });
                let time_until_airing = parse_i64_flexible(item.get("timeUntilAiring"))
                    .unwrap_or_else(|| (airing_at - now_i64).max(0));
                let date = format_utc_date(airing_at);
                let day_start = airing_at.div_euclid(86_400) * 86_400;
                grouped
                    .entry(date)
                    .or_insert_with(|| (day_start, Vec::new()))
                    .1
                    .push(AnimeScheduleEntry {
                        schedule_id,
                        anilist_id,
                        mal_id: parse_u64_flexible(media.get("idMal")),
                        title,
                        episode,
                        total_episodes: parse_u32_flexible(media.get("episodes")),
                        airing_at,
                        time_until_airing,
                        cover_image,
                        banner_image: normalize_https_image_url(media.get("bannerImage")),
                        cover_color: non_empty_string(cover_obj.and_then(|c| c.get("color"))),
                        average_score: parse_u32_flexible(media.get("averageScore")),
                        format: non_empty_string(media.get("format")),
                        genres: extract_string_list(media.get("genres")),
                    });
            }
        }
        let has_next = page_obj
            .and_then(|p| p.get("pageInfo"))
            .and_then(|pi| pi.get("hasNextPage"))
            .and_then(Value::as_bool)
            .unwrap_or(false);
        if !has_next {
            break;
        }
    }

    let days = grouped
        .into_iter()
        .map(|(date, (day_start_epoch, entries))| AnimeScheduleDay {
            date,
            day_start_epoch,
            entries,
        })
        .collect::<Vec<_>>();
    let response = AnimeScheduleResponse {
        source: "anilist".to_string(),
        generated_at: now_i64,
        days,
    };
    if !response.days.is_empty() {
        disk_cache_set(cache_key, &response).await;
    }
    Ok(response)
}

#[tauri::command]
pub async fn explore_get_anime_detail(anilist_id: u64) -> Result<AnimeDetail, String> {
    if anilist_id == 0 || anilist_id > i32::MAX as u64 {
        return Err("Invalid AniList ID.".to_string());
    }
    let now_i64 = unix_now_secs() as i64;
    let has_fanart = fanart_api_key().is_some();
    let cache_key = format!(
        "anime_detail:v1:{}:{anilist_id}",
        if has_fanart { "f1" } else { "f0" }
    );
    if let Some(mut cached) =
        disk_cache_get::<AnimeDetail>(&cache_key, DETAIL_CACHE_TTL_SECS).await
    {
        refresh_anime_countdown(&mut cached.next_airing_episode, now_i64);
        return Ok(cached);
    }

    let query = r#"query ($id: Int) {
  Media(id: $id, type: ANIME) {
    id
    idMal
    title { english romaji native }
    synonyms
    bannerImage
    coverImage { extraLarge large color }
    description(asHtml: false)
    averageScore
    meanScore
    popularity
    favourites
    episodes
    duration
    status
    format
    season
    seasonYear
    startDate { year month day }
    endDate { year month day }
    genres
    source
    countryOfOrigin
    studios(isMain: true) {
      nodes { id name }
    }
    trailer { id site thumbnail }
    nextAiringEpisode { episode airingAt timeUntilAiring }
    characters(sort: [ROLE, RELEVANCE, ID], page: 1, perPage: 16) {
      edges {
        role
        node {
          id
          name { full native }
          image { large medium }
        }
        voiceActors(language: JAPANESE, sort: [RELEVANCE, ID]) {
          id
          name { full }
          image { large medium }
        }
      }
    }
    relations {
      edges {
        relationType(version: 2)
        node {
          id
          idMal
          type
          format
          status
          episodes
          averageScore
          title { english romaji }
          coverImage { extraLarge large }
          bannerImage
        }
      }
    }
    externalLinks { site url type }
  }
}"#;

    let resp = post_anilist_graphql(query, json!({ "id": anilist_id }), "anilist/detail").await?;
    let m = resp
        .get("data")
        .and_then(|d| d.get("Media"))
        .filter(|v| !v.is_null())
        .ok_or_else(|| "Anime not found.".to_string())?;

    let id = parse_u64_flexible(m.get("id")).unwrap_or(anilist_id);
    let title_obj = m.get("title");
    let eng = title_obj.and_then(|t| non_empty_string(t.get("english")));
    let romaji = title_obj.and_then(|t| non_empty_string(t.get("romaji")));
    let native = title_obj.and_then(|t| non_empty_string(t.get("native")));
    let title = eng
        .or_else(|| romaji.clone())
        .or_else(|| native.clone())
        .ok_or_else(|| "Anime title missing.".to_string())?;

    let cover_obj = m.get("coverImage");
    let cover_image = normalize_https_image_url(cover_obj.and_then(|c| c.get("extraLarge")))
        .or_else(|| normalize_https_image_url(cover_obj.and_then(|c| c.get("large"))));
    let average_score = parse_u32_flexible(m.get("averageScore"));
    let rating = average_score
        .filter(|s| *s > 0)
        .map(|s| ((s as f64) / 10.0 * 10.0).round() / 10.0);

    let studios = m
        .get("studios")
        .and_then(|s| s.get("nodes"))
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|n| non_empty_string(n.get("name")))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();

    let trailer = m.get("trailer").and_then(|t| {
        let tid = non_empty_string(t.get("id"))?;
        let site = non_empty_string(t.get("site")).unwrap_or_else(|| "youtube".to_string());
        let url = if site.eq_ignore_ascii_case("youtube") {
            Some(format!(
                "https://www.youtube.com/watch?v={}",
                percent_encode(&tid)
            ))
        } else if site.eq_ignore_ascii_case("dailymotion") {
            Some(format!(
                "https://www.dailymotion.com/video/{}",
                percent_encode(&tid)
            ))
        } else {
            None
        };
        Some(AnimeTrailer {
            id: tid,
            site,
            thumbnail: normalize_https_external_url(t.get("thumbnail")),
            url,
        })
    });

    let characters = m
        .get("characters")
        .and_then(|c| c.get("edges"))
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|edge| {
                    let node = edge.get("node")?;
                    let cid = parse_u64_flexible(node.get("id"))?;
                    let name = node
                        .get("name")
                        .and_then(|n| non_empty_string(n.get("full")))?;
                    let native_name = node
                        .get("name")
                        .and_then(|n| non_empty_string(n.get("native")));
                    let img = node.get("image");
                    let image_url = normalize_https_image_url(img.and_then(|i| i.get("large")))
                        .or_else(|| normalize_https_image_url(img.and_then(|i| i.get("medium"))));
                    let va = edge
                        .get("voiceActors")
                        .and_then(Value::as_array)
                        .and_then(|v| v.first());
                    let voice_actor_name = va
                        .and_then(|v| v.get("name"))
                        .and_then(|n| non_empty_string(n.get("full")));
                    let voice_actor_image = va.and_then(|v| {
                        let vi = v.get("image");
                        normalize_https_image_url(vi.and_then(|i| i.get("large"))).or_else(|| {
                            normalize_https_image_url(vi.and_then(|i| i.get("medium")))
                        })
                    });
                    Some(AnimeCharacter {
                        id: cid,
                        name,
                        native_name,
                        role: non_empty_string(edge.get("role")),
                        image_url,
                        voice_actor_name,
                        voice_actor_image,
                    })
                })
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();

    let relations = m
        .get("relations")
        .and_then(|r| r.get("edges"))
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|edge| {
                    let node = edge.get("node")?;
                    let rel_id = parse_u64_flexible(node.get("id"))?;
                    let rel_title =
                        non_empty_string(node.get("title").and_then(|t| t.get("english")))
                            .or_else(|| {
                                non_empty_string(node.get("title").and_then(|t| t.get("romaji")))
                            })?;
                    let c_obj = node.get("coverImage");
                    let cover = normalize_https_image_url(c_obj.and_then(|c| c.get("extraLarge")))
                        .or_else(|| normalize_https_image_url(c_obj.and_then(|c| c.get("large"))));
                    Some(AnimeRelation {
                        relation_type: non_empty_string(edge.get("relationType"))
                            .unwrap_or_else(|| "RELATED".to_string()),
                        anilist_id: rel_id,
                        mal_id: parse_u64_flexible(node.get("idMal")),
                        media_type: non_empty_string(node.get("type")),
                        format: non_empty_string(node.get("format")),
                        status: non_empty_string(node.get("status")),
                        episodes: parse_u32_flexible(node.get("episodes")),
                        average_score: parse_u32_flexible(node.get("averageScore")),
                        title: rel_title,
                        cover_image: cover,
                        banner_image: normalize_https_image_url(node.get("bannerImage")),
                    })
                })
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();

    let external_links = m
        .get("externalLinks")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|l| {
                    let site = non_empty_string(l.get("site"))?;
                    let url = normalize_https_external_url(l.get("url"))?;
                    Some(AnimeExternalLink {
                        site,
                        url,
                        link_type: non_empty_string(l.get("type")),
                    })
                })
                .take(16)
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();

    let anizip = fetch_anizip_mapping(id).await;
    let format_str = non_empty_string(m.get("format"));
    let mal_id = parse_u64_flexible(m.get("idMal"))
        .or_else(|| anizip.as_ref().and_then(|a| a.mal_id));
    let tmdb_id = anizip.as_ref().and_then(|a| a.tmdb_id.clone());
    let tvdb_id = anizip.as_ref().and_then(|a| a.tvdb_id.clone());
    let imdb_id = anizip.as_ref().and_then(|a| a.imdb_id.clone());

    let clearlogo_url = if has_fanart {
        let is_movie = format_str
            .as_deref()
            .is_some_and(|f| f.eq_ignore_ascii_case("MOVIE"));
        if is_movie {
            if let Some(ref tid) = tmdb_id {
                fetch_fanart_logo_internal("movies", tid).await
            } else if let Some(ref iid) = imdb_id {
                fetch_fanart_logo_internal("movies", iid).await
            } else {
                None
            }
        } else if let Some(ref tvdb) = tvdb_id {
            fetch_fanart_logo_internal("tv", tvdb).await
        } else {
            None
        }
    } else {
        None
    };

    let detail = AnimeDetail {
        id,
        mal_id,
        title,
        romaji_title: romaji,
        native_title: native,
        synonyms: extract_string_list(m.get("synonyms")),
        source: "anilist".to_string(),
        banner_image: normalize_https_image_url(m.get("bannerImage")),
        cover_image,
        cover_color: non_empty_string(cover_obj.and_then(|c| c.get("color"))),
        clearlogo_url,
        description: m
            .get("description")
            .and_then(Value::as_str)
            .and_then(strip_simple_html),
        average_score,
        mean_score: parse_u32_flexible(m.get("meanScore")),
        rating,
        popularity: parse_u64_flexible(m.get("popularity")),
        favourites: parse_u64_flexible(m.get("favourites")),
        episodes: parse_u32_flexible(m.get("episodes")),
        duration_mins: parse_u32_flexible(m.get("duration")),
        status: non_empty_string(m.get("status")),
        format: format_str,
        season: non_empty_string(m.get("season")),
        season_year: parse_i32_flexible(m.get("seasonYear")),
        start_date: format_anilist_date(m.get("startDate")),
        end_date: format_anilist_date(m.get("endDate")),
        genres: extract_string_list(m.get("genres")),
        studios,
        origin_source: non_empty_string(m.get("source")),
        country_of_origin: non_empty_string(m.get("countryOfOrigin")),
        trailer,
        next_airing_episode: map_anilist_next_airing(m.get("nextAiringEpisode"), now_i64),
        characters,
        relations,
        external_links,
        external_ids: ExploreExternalIds {
            imdb_id,
            tvdb_id,
            tmdb_id,
            anilist_id: Some(id),
            mal_id,
        },
        anizip,
    };
    disk_cache_set(&cache_key, &detail).await;
    Ok(detail)
}

#[tauri::command]
pub async fn explore_search_anime(query: String) -> Result<Vec<AnimeMediaItem>, String> {
    let clean = query.trim();
    if clean.is_empty() {
        return Ok(Vec::new());
    }
    let now_i64 = unix_now_secs() as i64;
    let gql = r#"query ($search: String) {
  Page(page: 1, perPage: 20) {
    media(type: ANIME, search: $search, sort: [SEARCH_MATCH, POPULARITY_DESC], isAdult: false) {
      id
      idMal
      title { english romaji native }
      bannerImage
      coverImage { extraLarge large color }
      description(asHtml: false)
      averageScore
      popularity
      episodes
      duration
      status
      format
      season
      seasonYear
      genres
      nextAiringEpisode { episode airingAt timeUntilAiring }
    }
  }
}"#;
    match post_anilist_graphql(gql, json!({ "search": clean }), "anilist/search").await {
        Ok(resp) => {
            let items =
                map_anilist_media_list(resp.get("data").and_then(|d| d.get("Page")), now_i64);
            Ok(items)
        }
        Err(err) => {
            log_warn(
                LOG_CTX,
                &format!("AniList search failed ({err}); falling back to Jikan v4"),
            );
            fetch_jikan_search(clean).await
        }
    }
}

#[tauri::command]
pub async fn explore_get_tv_schedule() -> Result<TvScheduleResponse, String> {
    let cache_key = "tv_schedule:v1";
    if let Some(cached) =
        disk_cache_get::<TvScheduleResponse>(cache_key, FEED_CACHE_TTL_SECS).await
    {
        if !cached.items.is_empty() {
            return Ok(cached);
        }
    }

    let mut items = Vec::new();
    let mut seen = HashSet::new();
    let mut last_err: Option<String> = None;

    for path in ["schedule/web", "schedule"] {
        let url = format!("{TVMAZE_API_BASE}/{path}");
        match fetch_json(&url, default_json_headers(), &format!("tvmaze/{path}")).await {
            Ok(Value::Array(arr)) => {
                for raw in arr {
                    if let Some(mapped) = map_tvmaze_entry(&raw) {
                        let key = format!("{}:{}", mapped.show_id, mapped.episode_id);
                        if seen.insert(key) {
                            items.push(mapped);
                        }
                    }
                }
            }
            Ok(_) => {}
            Err(err) => {
                log_warn(
                    LOG_CTX,
                    &format!("TVmaze {path} failed ({err})"),
                );
                last_err = Some(err);
            }
        }
    }

    if items.is_empty() {
        if let Some(err) = last_err {
            return Err(err);
        }
    }

    items.sort_by(|a, b| {
        b.still_url
            .is_some()
            .cmp(&a.still_url.is_some())
            .then_with(|| {
                b.rating
                    .unwrap_or(0.0)
                    .total_cmp(&a.rating.unwrap_or(0.0))
            })
            .then_with(|| a.airstamp.cmp(&b.airstamp))
    });
    items.truncate(MAX_TV_SCHEDULE_ITEMS);

    let response = TvScheduleResponse {
        source: "tvmaze".to_string(),
        attribution: TVMAZE_ATTRIBUTION.to_string(),
        items,
    };
    if !response.items.is_empty() {
        disk_cache_set(cache_key, &response).await;
    }
    Ok(response)
}

#[tauri::command]
pub async fn explore_get_fanart_logo(
    media_type: String,
    id: String,
) -> Result<Option<String>, String> {
    let Some(kind) = normalize_fanart_kind(&media_type) else {
        return Ok(None);
    };
    Ok(fetch_fanart_logo_internal(kind, &id).await)
}

#[tauri::command]
pub async fn explore_get_mdblist_shelf(
    list_url_or_path: String,
) -> Result<Vec<MdblistShelfItem>, String> {
    let canonical_url = validate_mdblist_url(&list_url_or_path)?;
    let cache_key = format!("mdblist:v1:{canonical_url}");
    if let Some(cached) =
        disk_cache_get::<Vec<MdblistShelfItem>>(&cache_key, FEED_CACHE_TTL_SECS).await
    {
        if !cached.is_empty() {
            return Ok(cached);
        }
    }

    let client = mdblist_client()?;
    let resp = client
        .get(&canonical_url)
        .headers(default_json_headers())
        .send()
        .await
        .map_err(|e| format!("mdblist/shelf: {}", sanitize_http_error(&e)))?;
    let data = read_json_response(resp, "mdblist/shelf").await?;
    let arr = data
        .as_array()
        .ok_or_else(|| "mdblist/shelf: expected JSON array".to_string())?;

    let items = arr
        .iter()
        .filter_map(|raw| {
            let is_adult = raw
                .get("adult")
                .is_some_and(|v| v.as_bool() == Some(true) || v.as_u64() == Some(1));
            if is_adult {
                return None;
            }
            let title = non_empty_string(raw.get("title"))?;
            let raw_type = raw
                .get("mediatype")
                .and_then(Value::as_str)
                .unwrap_or("movie")
                .to_ascii_lowercase();
            let media_type = if raw_type == "show" || raw_type == "tv" || raw_type == "series" {
                "tv"
            } else {
                "movie"
            };
            Some(MdblistShelfItem {
                rank: parse_u32_flexible(raw.get("rank")),
                title,
                media_type: media_type.to_string(),
                year: non_empty_string(raw.get("release_year")),
                tmdb_id: non_empty_string(raw.get("id")),
                imdb_id: non_empty_string(raw.get("imdb_id")),
                tvdb_id: non_empty_string(raw.get("tvdbid")),
                source: "mdblist".to_string(),
            })
        })
        .collect::<Vec<_>>();

    if !items.is_empty() {
        disk_cache_set(&cache_key, &items).await;
    }
    Ok(items)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn image_allowlist_covers_expected_hosts_and_blocks_bad_urls() {
        for allowed in [
            "https://image.tmdb.org/t/p/w500/abc.jpg",
            "https://m.media-amazon.com/images/M/abc.jpg",
            "https://imdbapi.dev/img/test.png",
            "https://api.imdbapi.dev/img/test.png",
            "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/x.png",
            "https://img.anili.st/media/1",
            "https://media.kitsu.app/anime/poster_images/1/large.jpg",
            "https://media.kitsu.io/anime/poster_images/1/large.jpg",
            "https://static.tvmaze.com/uploads/images/original_untouched/1/1.jpg",
            "https://artworks.thetvdb.com/banners/posters/1.jpg",
            "https://assets.fanart.tv/fanart/tv/1/hdtvlogo/logo.png",
            "https://cdn.myanimelist.net/images/anime/1/1l.jpg",
            "https://shikimori.one/system/animes/original/1.jpg",
        ] {
            assert!(
                is_allowed_image_url(&reqwest::Url::parse(allowed).unwrap()),
                "expected allowed: {allowed}"
            );
        }
        for blocked in [
            "http://image.tmdb.org/t/p/w500/abc.jpg",
            "https://image.tmdb.org@evil.example/x.jpg",
            "https://127.0.0.1/secret.png",
            "https://evil.example/logo.png",
        ] {
            assert!(
                !is_allowed_image_url(&reqwest::Url::parse(blocked).unwrap()),
                "expected blocked: {blocked}"
            );
        }
    }

    #[test]
    fn mdblist_allowlist_is_strict() {
        assert_eq!(
            validate_mdblist_url("https://mdblist.com/lists/garycrawfordgc/latest-movies/json"),
            Ok("https://mdblist.com/lists/garycrawfordgc/latest-movies/json".to_string())
        );
        assert_eq!(
            validate_mdblist_url("/lists/user_1/top-anime/json/"),
            Ok("https://mdblist.com/lists/user_1/top-anime/json".to_string())
        );
        assert_eq!(
            validate_mdblist_url("user_1/top-anime"),
            Ok("https://mdblist.com/lists/user_1/top-anime/json".to_string())
        );
        for bad in [
            "",
            "http://mdblist.com/lists/a/b/json",
            "https://evil.com/lists/a/b/json",
            "https://mdblist.com/api/lists/a/b/json",
            "https://mdblist.com/lists/a/../b/json",
            "https://mdblist.com/lists/a/b/xml",
            "https://user:pass@mdblist.com/lists/a/b/json",
            "https://mdblist.com/lists/a/b%2fc/json",
        ] {
            assert!(validate_mdblist_url(bad).is_err(), "expected error for {bad}");
        }
    }

    #[test]
    fn formatting_and_helpers() {
        assert_eq!(format_runtime_minutes(0), None);
        assert_eq!(format_runtime_minutes(45), Some("45m".to_string()));
        assert_eq!(format_runtime_minutes(120), Some("2h".to_string()));
        assert_eq!(format_runtime_minutes(142), Some("2h 22m".to_string()));
        assert_eq!(normalize_category("movies"), "movies");
        assert_eq!(normalize_category("Sci-Fi"), "scifi");
        assert_eq!(normalize_category("unknown"), "trending");
        assert_eq!(normalize_anime_season(Some("autumn"), "WINTER"), "FALL");
        assert_eq!(normalize_anime_season(None, "SPRING"), "SPRING");
        assert_eq!(parse_jikan_duration_mins(Some("24 min per ep")), Some(24));
        assert_eq!(parse_jikan_duration_mins(Some("1 hr 45 min")), Some(105));
        assert_eq!(
            strip_simple_html("<p>Hello <b>World</b> &amp; friends!<br>Next</p>"),
            Some("Hello World & friends! Next".to_string())
        );
    }

    #[test]
    fn fanart_logo_prefers_hd_english_and_upgrades_https() {
        let sample = json!({
            "clearlogo": [
                { "url": "http://assets.fanart.tv/fanart/tv/1/clearlogo/low.png", "lang": "en", "likes": "99" }
            ],
            "hdtvlogo": [
                { "url": "http://assets.fanart.tv/fanart/tv/1/hdtvlogo/jp.png", "lang": "ja", "likes": "50" },
                { "url": "http://assets.fanart.tv/fanart/tv/1/hdtvlogo/en1.png", "lang": "en", "likes": "5" },
                { "url": "https://assets.fanart.tv/fanart/tv/1/hdtvlogo/en2.png", "lang": "en", "likes": "12" }
            ]
        });
        assert_eq!(
            pick_fanart_logo_url(&sample, "tv"),
            Some("https://assets.fanart.tv/fanart/tv/1/hdtvlogo/en2.png".to_string())
        );
    }
}
