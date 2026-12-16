use krypton_core::build_config;
use reqwest::header::{HeaderMap, HeaderName, HeaderValue, USER_AGENT};

pub const OFFICIAL_TMDB_API_BASE: &str = "https://api.themoviedb.org/3/";
pub const OFFICIAL_TMDB_IMAGE_BASE: &str = "https://image.tmdb.org/t/p";
pub const OFFICIAL_IMDB_API_BASE: &str = "https://api.imdbapi.dev/";
pub const OFFICIAL_FANART_API_BASE: &str = "https://webservice.fanart.tv/v3/";
pub const OFFICIAL_OPENSUBTITLES_API_BASE: &str = "https://api.opensubtitles.com/api/v1/";
pub const STREMIO_OPENSUBTITLES_BASE: &str = "https://opensubtitles-v3.strem.io/";
pub const SUBDL_API_BASE: &str = "https://api.subdl.com/api/v1/";
pub const IMDB_SUGGEST_BASE: &str = "https://v3.sg.media-imdb.com/";
pub const LRCLIB_API_BASE: &str = "https://lrclib.net/api";
pub const LYRICS_OVH_BASE: &str = "https://api.lyrics.ovh/v1";
pub const GOOGLE_TRANSLATE_BASE: &str = "https://clients5.google.com/translate_a/t";

pub const GITHUB_REPO: &str = "RoxyBasicNeedBot/Krypton-Player";
pub const GITHUB_RELEASES_LATEST_URL: &str =
    "https://api.github.com/repos/RoxyBasicNeedBot/Krypton-Player/releases/latest";
pub const GITHUB_RELEASES_ALL_URL: &str =
    "https://api.github.com/repos/RoxyBasicNeedBot/Krypton-Player/releases?per_page=30";
pub const GITHUB_RELEASES_HTML_URL: &str =
    "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases";

pub const HEADER_ARCH_CLIENT_KEY: &str = "X-Arch-Client-Key";
pub const HEADER_DEVICE_ID: &str = "X-Device-Id";
pub const HEADER_APPROVAL_TOKEN: &str = "X-Approval-Token";

/// Normalizes a candidate Gateway URL, rejecting blanks, placeholders, and dead hosts.
/// Returns `Some("https://host/")` (with exactly one trailing `/`) when valid.
pub fn normalize_gateway_url(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }

    let lower = trimmed.to_ascii_lowercase();
    if lower.contains("streamlit.app")
        || lower.contains("onrender.com")
        || lower.contains("your-worker.domain.workers.dev")
        || lower.contains("example.com")
    {
        return None;
    }

    let rest = if let Some(after) = trimmed.strip_prefix("https://") {
        after
    } else if let Some(after) = trimmed.strip_prefix("http://") {
        after
    } else {
        return None;
    };

    let host = rest.split('/').next().unwrap_or("").trim();
    if host.is_empty() {
        return None;
    }

    let clean = trimmed.trim_end_matches('/');
    Some(format!("{clean}/"))
}

/// Derives the Watch Party WebSocket base URL (`wss://...` or `ws://...`)
/// dynamically from a configured gateway URL without any trailing slash.
pub fn derive_ws_base_url(gateway_url: &str) -> Option<String> {
    let normalized = normalize_gateway_url(gateway_url)?;
    let no_slash = normalized.trim_end_matches('/');
    if let Some(rest) = no_slash.strip_prefix("https://") {
        Some(format!("wss://{rest}"))
    } else if let Some(rest) = no_slash.strip_prefix("http://") {
        Some(format!("ws://{rest}"))
    } else {
        None
    }
}

/// Runtime network configuration injecting build-time keys, device ID, and optional approval token.
#[derive(Debug, Clone)]
pub struct NetworkConfig {
    pub gateway_base_url: Option<String>,
    pub client_key: String,
    pub device_id: String,
    pub approval_token: Option<String>,
    pub tmdb_api_key: String,
    pub fanart_api_key: String,
    pub opensubtitles_api_key: String,
    pub user_agent: String,
}

impl NetworkConfig {
    /// Builds a `NetworkConfig` from compiled `krypton_core::build_config` constants.
    pub fn from_build_config(
        device_id: impl Into<String>,
        approval_token: Option<String>,
    ) -> Self {
        let gateway_base_url = if build_config::is_gateway_configured() {
            normalize_gateway_url(build_config::ARCH_API_URL)
        } else {
            None
        };

        Self {
            gateway_base_url,
            client_key: build_config::ARCH_CLIENT_KEY.trim().to_string(),
            device_id: device_id.into().trim().to_string(),
            approval_token: approval_token
                .map(|t| t.trim().to_string())
                .filter(|t| !t.is_empty()),
            tmdb_api_key: build_config::TMDB_API_KEY.trim().to_string(),
            fanart_api_key: build_config::FANART_API_KEY.trim().to_string(),
            opensubtitles_api_key: build_config::OPENSUBTITLES_API_KEY.trim().to_string(),
            user_agent: format!("KryptonPlayer-Windows/{}", build_config::APP_VERSION_NAME),
        }
    }

    /// Creates a `NetworkConfig` with an explicit gateway URL (useful for testing/custom relays).
    pub fn with_gateway_url(
        gateway_url: &str,
        client_key: impl Into<String>,
        device_id: impl Into<String>,
        approval_token: Option<String>,
    ) -> Self {
        let mut cfg = Self::from_build_config(device_id, approval_token);
        cfg.gateway_base_url = normalize_gateway_url(gateway_url);
        cfg.client_key = client_key.into().trim().to_string();
        cfg
    }

    pub fn is_gateway_active(&self) -> bool {
        self.gateway_base_url.is_some()
    }

    pub fn set_approval_token(&mut self, approval_token: Option<String>) {
        self.approval_token = approval_token
            .map(|t| t.trim().to_string())
            .filter(|t| !t.is_empty());
    }

    pub fn set_gateway_url(&mut self, gateway_url: Option<&str>) {
        self.gateway_base_url = gateway_url.and_then(normalize_gateway_url);
    }

    /// Returns gateway auth headers (`User-Agent`, `X-Arch-Client-Key`, `X-Device-Id`, optional `X-Approval-Token`).
    /// Never send these headers to third-party direct fallback hosts.
    pub fn gateway_headers(&self) -> HeaderMap {
        let mut headers = HeaderMap::new();
        if let Ok(ua) = HeaderValue::from_str(&self.user_agent) {
            headers.insert(USER_AGENT, ua);
        }
        if !self.client_key.is_empty() {
            if let Ok(val) = HeaderValue::from_str(&self.client_key) {
                headers.insert(HeaderName::from_static("x-arch-client-key"), val);
            }
        }
        if !self.device_id.is_empty() {
            if let Ok(val) = HeaderValue::from_str(&self.device_id) {
                headers.insert(HeaderName::from_static("x-device-id"), val);
            }
        }
        if let Some(ref token) = self.approval_token {
            if !token.is_empty() {
                if let Ok(val) = HeaderValue::from_str(token) {
                    headers.insert(HeaderName::from_static("x-approval-token"), val);
                }
            }
        }
        headers
    }

    pub fn gateway_url(&self, relative_path: &str) -> Option<String> {
        let base = self.gateway_base_url.as_deref()?;
        let clean = relative_path.trim_start_matches('/');
        Some(format!("{base}{clean}"))
    }

    pub fn tmdb_gateway_url(&self, relative_path: &str) -> Option<String> {
        let clean = relative_path.trim_start_matches('/');
        self.gateway_url(&format!("tmdb/{clean}"))
    }

    pub fn tmdb_direct_url(&self, relative_path: &str) -> String {
        let clean = relative_path.trim_start_matches('/');
        format!("{OFFICIAL_TMDB_API_BASE}{clean}")
    }

    pub fn imdb_gateway_url(&self, relative_path: &str) -> Option<String> {
        let clean = relative_path.trim_start_matches('/');
        self.gateway_url(&format!("imdb/{clean}"))
    }

    pub fn imdb_direct_url(&self, relative_path: &str) -> String {
        let clean = relative_path.trim_start_matches('/');
        format!("{OFFICIAL_IMDB_API_BASE}{clean}")
    }

    pub fn fanart_gateway_url(&self, relative_path: &str) -> Option<String> {
        let clean = relative_path.trim_start_matches('/');
        self.gateway_url(&format!("fanart/{clean}"))
    }

    pub fn fanart_direct_url(&self, relative_path: &str) -> String {
        let clean = relative_path.trim_start_matches('/');
        format!("{OFFICIAL_FANART_API_BASE}{clean}")
    }

    pub fn opensubtitles_gateway_url(&self, relative_path: &str) -> Option<String> {
        let clean = relative_path.trim_start_matches('/');
        self.gateway_url(&format!("opensubtitles/{clean}"))
    }

    pub fn opensubtitles_direct_url(&self, relative_path: &str) -> String {
        let clean = relative_path.trim_start_matches('/');
        format!("{OFFICIAL_OPENSUBTITLES_API_BASE}{clean}")
    }

    pub fn tmdb_image_url(&self, size: &str, path: Option<&str>) -> String {
        let Some(raw) = path.map(str::trim).filter(|s| !s.is_empty()) else {
            return String::new();
        };
        if raw.starts_with("http://") || raw.starts_with("https://") {
            return raw.to_string();
        }
        let clean_path = if raw.starts_with('/') {
            raw.to_string()
        } else {
            format!("/{raw}")
        };
        if let Some(base) = self.gateway_base_url.as_deref() {
            format!("{base}tmdb/image/{size}{clean_path}")
        } else {
            format!("{OFFICIAL_TMDB_IMAGE_BASE}/{size}{clean_path}")
        }
    }

    pub fn imdb_image_url(&self, path: Option<&str>) -> String {
        let Some(raw) = path.map(str::trim).filter(|s| !s.is_empty()) else {
            return String::new();
        };
        if raw.starts_with("http://") || raw.starts_with("https://") {
            return raw.to_string();
        }
        let clean_path = raw.trim_start_matches('/');
        if let Some(base) = self.gateway_base_url.as_deref() {
            format!("{base}imdb/image/{clean_path}")
        } else {
            raw.to_string()
        }
    }

    pub fn stream_url(&self, file_id: &str, token_or_params: &str) -> Option<String> {
        let base = self.gateway_base_url.as_deref()?;
        let trimmed = token_or_params.trim();
        let query = if trimmed.is_empty() {
            String::new()
        } else if trimmed.starts_with('?') {
            trimmed.to_string()
        } else if let Some(stripped) = trimmed.strip_prefix('&') {
            format!("?{stripped}")
        } else if trimmed.contains('=') {
            format!("?{trimmed}")
        } else {
            format!("?token={}", urlencoding::encode(trimmed))
        };
        Some(format!(
            "{base}api/stream/{}{query}",
            urlencoding::encode(file_id)
        ))
    }

    pub fn download_url(&self, file_id: &str) -> Option<String> {
        self.gateway_url(&format!("api/app/download/{}", urlencoding::encode(file_id)))
    }

    pub fn thumbnail_url(&self, file_id: &str) -> Option<String> {
        self.gateway_url(&format!("api/thumbnail/{}", urlencoding::encode(file_id)))
    }

    pub fn sync_join_url(&self, room_id: &str) -> Option<String> {
        self.gateway_url(&format!("sync/join/{}", urlencoding::encode(room_id)))
    }

    pub fn watch_party_ws_base(&self) -> Option<String> {
        let base = self.gateway_base_url.as_deref()?;
        derive_ws_base_url(base)
    }

    pub fn watch_party_ws_url(&self, room_id: &str, token: &str) -> Option<String> {
        let ws_base = self.watch_party_ws_base()?;
        Some(format!(
            "{ws_base}/ws/sync/{}?token={}",
            urlencoding::encode(room_id),
            urlencoding::encode(token)
        ))
    }

    pub fn is_worker_url(&self, url: &str) -> bool {
        let Some(base) = self.gateway_base_url.as_deref() else {
            return false;
        };
        url.starts_with(base)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_placeholder_and_dead_gateway_urls() {
        assert_eq!(normalize_gateway_url(""), None);
        assert_eq!(normalize_gateway_url("   "), None);
        assert_eq!(
            normalize_gateway_url("https://your-worker.domain.workers.dev/"),
            None
        );
        assert_eq!(
            normalize_gateway_url("https://legacy-relay.onrender.com/"),
            None
        );
        assert_eq!(
            normalize_gateway_url("https://krypton-demo.streamlit.app"),
            None
        );
        assert_eq!(normalize_gateway_url("https://example.com/api"), None);
        assert_eq!(normalize_gateway_url("ftp://gateway.local"), None);
    }

    #[test]
    fn normalizes_gateway_and_derives_ws_urls() {
        assert_eq!(
            normalize_gateway_url(" https://edge.krypton-test.invalid "),
            Some("https://edge.krypton-test.invalid/".to_string())
        );
        assert_eq!(
            normalize_gateway_url("http://127.0.0.1:8787///"),
            Some("http://127.0.0.1:8787/".to_string())
        );
        assert_eq!(
            derive_ws_base_url("https://edge.krypton-test.invalid/"),
            Some("wss://edge.krypton-test.invalid".to_string())
        );
        assert_eq!(
            derive_ws_base_url("http://127.0.0.1:8787"),
            Some("ws://127.0.0.1:8787".to_string())
        );
    }

    #[test]
    fn network_config_headers_and_image_fallbacks_work() {
        let cfg = NetworkConfig::with_gateway_url(
            "https://your-worker.domain.workers.dev/",
            "key-abc",
            "dev-123",
            Some("appr-xyz".to_string()),
        );
        assert!(!cfg.is_gateway_active());
        assert_eq!(cfg.watch_party_ws_url("room1", "tok1"), None);
        assert_eq!(
            cfg.tmdb_image_url("w500", Some("/poster.jpg")),
            "https://image.tmdb.org/t/p/w500/poster.jpg"
        );
        assert!(cfg.user_agent.starts_with("KryptonPlayer-Windows/"));

        let active = NetworkConfig::with_gateway_url(
            "https://relay.krypton-test.invalid",
            "key-abc",
            "dev-123",
            Some("appr-xyz".to_string()),
        );
        assert!(active.is_gateway_active());
        assert_eq!(
            active.watch_party_ws_url("room1", "abc"),
            Some("wss://relay.krypton-test.invalid/ws/sync/room1?token=abc".to_string())
        );
        assert_eq!(
            active.tmdb_image_url("w500", Some("poster.jpg")),
            "https://relay.krypton-test.invalid/tmdb/image/w500/poster.jpg"
        );
        let hdrs = active.gateway_headers();
        assert_eq!(hdrs.get("x-arch-client-key").unwrap(), "key-abc");
        assert_eq!(hdrs.get("x-device-id").unwrap(), "dev-123");
        assert_eq!(hdrs.get("x-approval-token").unwrap(), "appr-xyz");
    }
}
