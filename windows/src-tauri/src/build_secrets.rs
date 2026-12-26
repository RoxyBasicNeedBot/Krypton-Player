//! Runtime and CI build-time secret resolution.
//!
//! Each accessor prefers a non-empty runtime environment variable (`std::env::var`)
//! and falls back to the value baked at compile time via `option_env!`.

const PLACEHOLDER_ARCH_HOSTS: &[&str] = &[
    "your-worker.domain.workers.dev",
    "your-backup.onrender.com",
    "example.com",
    "streamlit.app",
];

fn clean_non_empty(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        None
    } else {
        Some(trimmed.to_owned())
    }
}

fn resolve_secret(env_name: &str, baked: Option<&'static str>) -> Option<String> {
    if let Ok(value) = std::env::var(env_name) {
        if let Some(cleaned) = clean_non_empty(&value) {
            return Some(cleaned);
        }
    }
    baked.and_then(clean_non_empty)
}

fn is_placeholder_host(host: &str) -> bool {
    let lower = host.to_ascii_lowercase();
    PLACEHOLDER_ARCH_HOSTS
        .iter()
        .any(|blocked| lower == *blocked || lower.ends_with(&format!(".{blocked}")))
}

fn extract_host(authority: &str) -> Option<&str> {
    let without_userinfo = authority.rsplit('@').next().unwrap_or(authority);
    if without_userinfo.is_empty() {
        return None;
    }
    if let Some(rest) = without_userinfo.strip_prefix('[') {
        let end = rest.find(']')?;
        let ipv6 = &rest[..end];
        if ipv6.is_empty() {
            return None;
        }
        return Some(ipv6);
    }
    let host = without_userinfo.split(':').next().unwrap_or("");
    if host.is_empty() {
        None
    } else {
        Some(host)
    }
}

fn normalize_arch_api_url(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }

    let (scheme, rest) = if let Some((raw_scheme, after)) = trimmed.split_once("://") {
        let lower_scheme = raw_scheme.to_ascii_lowercase();
        if lower_scheme != "http" && lower_scheme != "https" {
            return None;
        }
        (lower_scheme, after)
    } else {
        let authority_end = trimmed.find(['/', '?', '#']).unwrap_or(trimmed.len());
        let prefix = &trimmed[..authority_end];
        if let Some((before_colon, after_colon)) = prefix.split_once(':') {
            let is_bracketed_ipv6 = prefix.starts_with('[');
            let is_port = !before_colon.is_empty()
                && !after_colon.is_empty()
                && after_colon
                    .split(['/', '?', '#'])
                    .next()
                    .unwrap_or("")
                    .chars()
                    .all(|c| c.is_ascii_digit());
            if !is_bracketed_ipv6 && !is_port {
                return None;
            }
        }
        ("https".to_owned(), trimmed)
    };

    let authority_end = rest.find(['/', '?', '#']).unwrap_or(rest.len());
    let authority = &rest[..authority_end];
    let host = extract_host(authority)?;
    if host.chars().any(char::is_whitespace) || is_placeholder_host(host) {
        return None;
    }

    let mut normalized = format!("{scheme}://{rest}");
    let has_query_or_fragment = rest[authority_end..].contains(['?', '#']);
    if !has_query_or_fragment && !normalized.ends_with('/') {
        normalized.push('/');
    }
    Some(normalized)
}

/// Returns the normalized Arch API base URL (with scheme and trailing `/`), if configured.
pub fn arch_api_url() -> Option<String> {
    std::env::var("ARCH_API_URL")
        .ok()
        .and_then(|value| normalize_arch_api_url(&value))
        .or_else(|| option_env!("ARCH_API_URL").and_then(normalize_arch_api_url))
}

/// Returns the Arch API client key, if configured.
pub fn arch_client_key() -> Option<String> {
    resolve_secret("ARCH_CLIENT_KEY", option_env!("ARCH_CLIENT_KEY"))
}

/// Returns the TMDB API key, if configured.
pub fn tmdb_api_key() -> Option<String> {
    resolve_secret("TMDB_API_KEY", option_env!("TMDB_API_KEY"))
}

/// Returns the Fanart.tv API key, if configured.
pub fn fanart_api_key() -> Option<String> {
    resolve_secret("FANART_API_KEY", option_env!("FANART_API_KEY"))
}

/// Returns the OpenSubtitles API key, if configured.
pub fn opensubtitles_api_key() -> Option<String> {
    resolve_secret("OPENSUBTITLES_API_KEY", option_env!("OPENSUBTITLES_API_KEY"))
}

/// Returns the Trakt client ID, if configured.
pub fn trakt_client_id() -> Option<String> {
    resolve_secret("TRAKT_CLIENT_ID", option_env!("TRAKT_CLIENT_ID"))
}

/// Returns the Simkl client ID, if configured.
pub fn simkl_client_id() -> Option<String> {
    resolve_secret("SIMKL_CLIENT_ID", option_env!("SIMKL_CLIENT_ID"))
}

/// Returns the WeTrakr client ID, if configured.
pub fn wetrakr_client_id() -> Option<String> {
    resolve_secret("WETRAKR_CLIENT_ID", option_env!("WETRAKR_CLIENT_ID"))
}

/// Returns the MDBList device client ID, if configured.
pub fn mdblist_device_client_id() -> Option<String> {
    resolve_secret(
        "MDBLIST_DEVICE_CLIENT_ID",
        option_env!("MDBLIST_DEVICE_CLIENT_ID"),
    )
}

/// Returns the AniList client ID, if configured.
pub fn anilist_client_id() -> Option<String> {
    resolve_secret("ANILIST_CLIENT_ID", option_env!("ANILIST_CLIENT_ID"))
}

/// Returns the MyAnimeList client ID, if configured.
pub fn mal_client_id() -> Option<String> {
    resolve_secret("MAL_CLIENT_ID", option_env!("MAL_CLIENT_ID"))
}

/// Returns the TheTVDB API key, if configured.
pub fn tvdb_api_key() -> Option<String> {
    resolve_secret("TVDB_API_KEY", option_env!("TVDB_API_KEY"))
}

/// Returns the OMDb API key, if configured.
pub fn omdb_api_key() -> Option<String> {
    resolve_secret("OMDB_API_KEY", option_env!("OMDB_API_KEY"))
}

/// Returns the Sentry DSN, if configured.
pub fn sentry_dsn() -> Option<String> {
    resolve_secret("SENTRY_DSN", option_env!("SENTRY_DSN"))
}

#[cfg(test)]
mod tests {
    use super::normalize_arch_api_url;

    #[test]
    fn normalizes_scheme_and_trailing_slash() {
        assert_eq!(
            normalize_arch_api_url("api.kryptonplayer.org"),
            Some("https://api.kryptonplayer.org/".to_owned())
        );
        assert_eq!(
            normalize_arch_api_url("  https://api.kryptonplayer.org/v1  "),
            Some("https://api.kryptonplayer.org/v1/".to_owned())
        );
        assert_eq!(
            normalize_arch_api_url("HTTP://127.0.0.1:8787/api/"),
            Some("http://127.0.0.1:8787/api/".to_owned())
        );
        assert_eq!(
            normalize_arch_api_url("localhost:8080/proxy"),
            Some("https://localhost:8080/proxy/".to_owned())
        );
    }

    #[test]
    fn rejects_empty_placeholder_and_non_http_urls() {
        for invalid in [
            "",
            "   ",
            "https://your-worker.domain.workers.dev",
            "https://your-backup.onrender.com/api",
            "https://example.com",
            "https://sub.example.com/v1",
            "https://demo.streamlit.app",
            "ftp://files.kryptonplayer.org/",
            "file:///etc/passwd",
            "javascript:alert(1)",
            "https://",
        ] {
            assert_eq!(normalize_arch_api_url(invalid), None, "expected None for {invalid:?}");
        }
    }
}
