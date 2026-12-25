//! Explore catalog API proxy with automatic provider fallback chain:
//! 1. Backend gateway (`{ARCH_API_URL}tmdb/...` and `{ARCH_API_URL}imdb/...`) when configured
//! 2. Direct TMDB (`https://api.themoviedb.org/3/...`) when `TMDB_API_KEY` is configured
//! 3. Keyless direct IMDb (`https://api.imdbapi.dev/...`) so Explore works with zero secrets.

use std::collections::{HashMap, VecDeque};
use std::sync::{LazyLock, Mutex, OnceLock};
use std::time::Duration;

use base64::engine::general_purpose::STANDARD as BASE64_STANDARD;
use base64::Engine as _;
use reqwest::header::{HeaderMap, HeaderValue, ACCEPT, USER_AGENT};
use reqwest::redirect::Policy;
use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::build_secrets::{arch_api_url, arch_client_key, tmdb_api_key};
use crate::logging::log_warn;
use crate::telegram::{detect_image_mime, device_id, percent_encode, user_agent};

const IMDB_API_BASE: &str = "https://api.imdbapi.dev";
const TMDB_DIRECT_BASE: &str = "https://api.themoviedb.org/3";
const TMDB_DIRECT_IMG_BASE: &str = "https://image.tmdb.org/t/p";
const IMDB_IMG_PREFIX: &str = "https://m.media-amazon.com/images/";
const REQUEST_TIMEOUT_SECS: u64 = 15;
const CONNECT_TIMEOUT_SECS: u64 = 10;
const MAX_IMAGE_BYTES: usize = 5 * 1024 * 1024;
const MAX_IMAGE_CACHE_ENTRIES: usize = 120;
const LOG_CTX: &str = "explore";

const ALLOWED_IMAGE_HOSTS: &[&str] = &[
    "image.tmdb.org",
    "m.media-amazon.com",
    "imdbapi.dev",
    "api.imdbapi.dev",
];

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
pub struct ExploreDetail {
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
}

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

static API_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
static IMAGE_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
static IMAGE_CACHE: LazyLock<Mutex<ImageCache>> = LazyLock::new(|| Mutex::new(ImageCache::default()));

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

fn gateway_headers() -> HeaderMap {
    let mut headers = HeaderMap::new();
    if let Ok(ua) = HeaderValue::from_str(user_agent()) {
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

async fn fetch_json(url: &str, headers: HeaderMap, safe_label: &str) -> Result<Value, String> {
    let client = api_client()?;
    let resp = client
        .get(url)
        .headers(headers)
        .send()
        .await
        .map_err(|e| format!("{safe_label}: {}", sanitize_http_error(&e)))?;
    let status = resp.status();
    if !status.is_success() {
        return Err(format!("{safe_label}: HTTP {}", status.as_u16()));
    }
    let raw = resp
        .text()
        .await
        .map_err(|e| format!("{safe_label}: {}", sanitize_http_error(&e)))?;
    if raw.trim().is_empty() {
        return Ok(Value::Object(Default::default()));
    }
    serde_json::from_str::<Value>(&raw).map_err(|_| format!("{safe_label}: invalid JSON"))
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
    let mut headers = HeaderMap::new();
    if let Ok(ua) = HeaderValue::from_str(user_agent()) {
        headers.insert(USER_AGENT, ua);
    }
    headers.insert(ACCEPT, HeaderValue::from_static("application/json"));
    fetch_json(&url, headers, &format!("tmdb/{label}")).await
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
    let mut headers = HeaderMap::new();
    if let Ok(ua) = HeaderValue::from_str(user_agent()) {
        headers.insert(USER_AGENT, ua);
    }
    headers.insert(ACCEPT, HeaderValue::from_static("application/json"));
    fetch_json(&url, headers, &format!("imdb/{label}")).await
}

// ---------------------------------------------------------------------------
// Field mapping helpers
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

fn positive_rating(v: Option<&Value>) -> Option<f64> {
    let r = v?.as_f64()?;
    if r.is_finite() && r > 0.0 {
        Some((r * 10.0).round() / 10.0)
    } else {
        None
    }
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
    let title = non_empty_string(raw.get("title"))
        .or_else(|| non_empty_string(raw.get("name")))?;
    let date = non_empty_string(raw.get("release_date"))
        .or_else(|| non_empty_string(raw.get("first_air_date")));
    let year = date.map(|d| d.chars().take(4).collect::<String>()).filter(|y| !y.is_empty());

    Some(ExploreItem {
        id,
        title,
        media_type: kind.to_string(),
        source: "tmdb".to_string(),
        year,
        rating: positive_rating(raw.get("vote_average")),
        poster_url: tmdb_image_url(raw.get("poster_path"), use_gateway, "w500"),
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
    let path = format!(
        "{kind}/{}?append_to_response=credits&language=en-US",
        percent_encode(id)
    );
    let d = tmdb_get(&path, use_gateway).await?;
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
    let cast = d
        .get("credits")
        .and_then(|c| c.get("cast"))
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|p| non_empty_string(p.get("name")))
                .take(15)
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();

    Ok(ExploreDetail {
        id: non_empty_string(d.get("id")).unwrap_or_else(|| id.to_string()),
        title,
        media_type: kind.to_string(),
        source: "tmdb".to_string(),
        year,
        runtime: format_runtime_minutes(runtime_mins),
        rating: positive_rating(d.get("vote_average")),
        genres,
        poster_url: tmdb_image_url(d.get("poster_path"), use_gateway, "w500"),
        backdrop_url: tmdb_image_url(d.get("backdrop_path"), use_gateway, "w1280"),
        overview: non_empty_string(d.get("overview")),
        cast,
        tagline: non_empty_string(d.get("tagline")),
    })
}

async fn fetch_imdb_detail(id: &str, use_gateway: bool) -> Result<ExploreDetail, String> {
    let encoded_id = percent_encode(id);
    let t = imdb_get(&format!("titles/{encoded_id}"), use_gateway).await?;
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
    let genres = t
        .get("genres")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(|g| non_empty_string(Some(g)))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();

    let mut cast = Vec::new();
    if let Ok(cred_data) =
        imdb_get(&format!("titles/{encoded_id}/credits?pageSize=12"), use_gateway).await
    {
        if let Some(arr) = cred_data.get("credits").and_then(Value::as_array) {
            for c in arr {
                if let Some(name) = non_empty_string(c.get("name").and_then(|n| n.get("displayName")))
                {
                    if !cast.contains(&name) {
                        cast.push(name);
                    }
                    if cast.len() >= 15 {
                        break;
                    }
                }
            }
        }
    }
    if cast.is_empty() {
        if let Some(stars) = t.get("stars").and_then(Value::as_array) {
            for s in stars {
                if let Some(name) = non_empty_string(s.get("displayName")) {
                    if !cast.contains(&name) {
                        cast.push(name);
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

    Ok(ExploreDetail {
        id: non_empty_string(t.get("id")).unwrap_or_else(|| id.to_string()),
        title,
        media_type: media_type.to_string(),
        source: "imdb".to_string(),
        year: non_empty_string(t.get("startYear")),
        runtime: format_runtime_minutes(runtime_mins),
        rating: positive_rating(t.get("rating").and_then(|r| r.get("aggregateRating"))),
        genres,
        poster_url,
        backdrop_url: None,
        overview: non_empty_string(t.get("plot")),
        cast,
        tagline: None,
    })
}

// ---------------------------------------------------------------------------
// Tauri IPC commands
// ---------------------------------------------------------------------------

#[tauri::command]
pub async fn explore_get_feed(category: String) -> Result<Vec<ExploreItem>, String> {
    let cat = normalize_category(&category);
    let mut last_err = String::from("No Explore provider available.");

    for mode in provider_chain() {
        let res = match mode {
            ProviderMode::GatewayTmdb => fetch_tmdb_feed(cat, true).await,
            ProviderMode::GatewayImdb => fetch_imdb_feed(cat, true).await,
            ProviderMode::DirectTmdb => fetch_tmdb_feed(cat, false).await,
            ProviderMode::DirectImdb => fetch_imdb_feed(cat, false).await,
        };
        match res {
            Ok(items) => return Ok(items),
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
                tmdb_get(&format!("search/multi?query={encoded}&language=en-US&page=1"), use_gw)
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

    let mut last_err = String::from("Failed to load title details.");
    for mode in modes {
        let res = match mode {
            ProviderMode::GatewayTmdb => fetch_tmdb_detail(clean_id, &media_type, true).await,
            ProviderMode::DirectTmdb => fetch_tmdb_detail(clean_id, &media_type, false).await,
            ProviderMode::GatewayImdb => fetch_imdb_detail(clean_id, true).await,
            ProviderMode::DirectImdb => fetch_imdb_detail(clean_id, false).await,
        };
        match res {
            Ok(detail) => return Ok(detail),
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
        if len as usize > MAX_IMAGE_BYTES {
            return Ok(None);
        }
    }

    let mut bytes = Vec::new();
    while let Ok(Some(chunk)) = resp.chunk().await {
        if bytes.len() + chunk.len() > MAX_IMAGE_BYTES {
            return Ok(None);
        }
        bytes.extend_from_slice(&chunk);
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn image_allowlist_blocks_disallowed_schemes_and_hosts() {
        assert!(is_allowed_image_url(
            &reqwest::Url::parse("https://image.tmdb.org/t/p/w500/abc.jpg").unwrap()
        ));
        assert!(is_allowed_image_url(
            &reqwest::Url::parse("https://m.media-amazon.com/images/M/abc.jpg").unwrap()
        ));
        assert!(is_allowed_image_url(
            &reqwest::Url::parse("https://api.imdbapi.dev/img/test.png").unwrap()
        ));
        assert!(!is_allowed_image_url(
            &reqwest::Url::parse("http://image.tmdb.org/t/p/w500/abc.jpg").unwrap()
        ));
        assert!(!is_allowed_image_url(
            &reqwest::Url::parse("https://image.tmdb.org@evil.example/x.jpg").unwrap()
        ));
        assert!(!is_allowed_image_url(
            &reqwest::Url::parse("https://127.0.0.1/secret.png").unwrap()
        ));
    }

    #[test]
    fn runtime_and_category_normalization() {
        assert_eq!(format_runtime_minutes(0), None);
        assert_eq!(format_runtime_minutes(45), Some("45m".to_string()));
        assert_eq!(format_runtime_minutes(120), Some("2h".to_string()));
        assert_eq!(format_runtime_minutes(142), Some("2h 22m".to_string()));
        assert_eq!(normalize_category("movies"), "movies");
        assert_eq!(normalize_category("Sci-Fi"), "scifi");
        assert_eq!(normalize_category("unknown"), "trending");
    }
}
