//! Sentry crash and diagnostic error reporting for Krypton Player (Windows).
//!
//! Captures:
//! - Rust panics (chained with the local `logs/error.log` panic hook via `sentry-panic`).
//! - Backend `ERROR` log events (throttled to avoid quota floods).
//! - Frontend React ErrorBoundary, `window.onerror`, and unhandled Promise rejections
//!   forwarded through `report_frontend_log` IPC (no WebView2 CSP changes or bundled DSN).
//! - `WARN` / `INFO` events recorded as Sentry breadcrumbs for crash context.
//!
//! When no valid DSN is configured (via `KRYPTON_SENTRY_DSN`, `SENTRY_DSN`, or build-time
//! `option_env!("SENTRY_DSN")`), reporting stays silently disabled with zero network overhead.

use std::collections::hash_map::DefaultHasher;
use std::collections::HashMap;
use std::hash::{Hash, Hasher};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{LazyLock, Mutex};
use std::time::{Duration, Instant};

const PLACEHOLDER_TOKENS: &[&str] = &["your_sentry_dsn", "your-sentry"];
const ERROR_DEDUP_WINDOW_SECS: u64 = 60;
const ERROR_DEDUP_MAX_ENTRIES: usize = 256;
const MAX_MESSAGE_CHARS: usize = 2000;

static SENTRY_ENABLED: AtomicBool = AtomicBool::new(false);
static ERROR_DEDUP_CACHE: LazyLock<Mutex<HashMap<u64, Instant>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

/// Returns `true` when Sentry was initialized with a valid DSN for this session.
pub fn is_enabled() -> bool {
    SENTRY_ENABLED.load(Ordering::Relaxed)
}

/// Validates and parses a raw DSN string, rejecting empty values and placeholders.
fn parse_dsn_str(raw: &str) -> Option<sentry::types::Dsn> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    let lower = trimmed.to_ascii_lowercase();
    if PLACEHOLDER_TOKENS.iter().any(|tok| lower.contains(tok)) {
        return None;
    }
    trimmed.parse::<sentry::types::Dsn>().ok()
}

/// Resolves runtime override DSN (`KRYPTON_SENTRY_DSN`, `SENTRY_DSN`) first,
/// then falls back to CI-baked `option_env!("SENTRY_DSN")`.
fn resolve_sentry_dsn() -> Option<sentry::types::Dsn> {
    for key in ["KRYPTON_SENTRY_DSN", "SENTRY_DSN"] {
        if let Ok(val) = std::env::var(key) {
            if let Some(dsn) = parse_dsn_str(&val) {
                return Some(dsn);
            }
        }
    }
    option_env!("SENTRY_DSN").and_then(parse_dsn_str)
}

fn resolve_environment() -> String {
    for key in ["SENTRY_ENVIRONMENT", "KRYPTON_ENV"] {
        if let Ok(val) = std::env::var(key) {
            let trimmed = val.trim();
            if !trimmed.is_empty() {
                return trimmed.to_ascii_lowercase();
            }
        }
    }
    if cfg!(debug_assertions) {
        "development".to_string()
    } else {
        "production".to_string()
    }
}

/// Scrubs user profile folder names, bearer tokens, and common secret query values.
pub(crate) fn sanitize_text(input: &str) -> String {
    let mut out = scrub_user_segments(input, "\\Users\\", '\\');
    out = scrub_user_segments(&out, "/Users/", '/');
    out = scrub_user_segments(&out, "/home/", '/');
    out = scrub_bearer_tokens(&out);
    out = scrub_kv_secrets(&out);
    if out.chars().count() > MAX_MESSAGE_CHARS {
        let truncated: String = out.chars().take(MAX_MESSAGE_CHARS).collect();
        format!("{truncated}...")
    } else {
        out
    }
}

fn scrub_user_segments(input: &str, marker: &str, sep: char) -> String {
    let marker_lower = marker.to_ascii_lowercase();
    let lower = input.to_ascii_lowercase();
    let mut result = String::with_capacity(input.len());
    let mut cursor = 0;

    while let Some(rel) = lower[cursor..].find(&marker_lower) {
        let start = cursor + rel;
        let after_marker = start + marker.len();
        result.push_str(&input[cursor..after_marker]);
        let rest = &input[after_marker..];
        let seg_end = rest
            .find(|c: char| c == sep || c == '/' || c == '\\' || c.is_whitespace() || c == '"' || c == '\'' || c == ')' || c == ']')
            .unwrap_or(rest.len());
        if seg_end > 0 {
            result.push_str("<user>");
        }
        cursor = after_marker + seg_end;
    }
    result.push_str(&input[cursor..]);
    result
}

fn scrub_bearer_tokens(input: &str) -> String {
    let lower = input.to_ascii_lowercase();
    let needle = "bearer ";
    let mut result = String::with_capacity(input.len());
    let mut cursor = 0;

    while let Some(rel) = lower[cursor..].find(needle) {
        let start = cursor + rel;
        let token_start = start + needle.len();
        result.push_str(&input[cursor..token_start]);
        let rest = &input[token_start..];
        let token_end = rest
            .find(|c: char| c.is_whitespace() || matches!(c, '"' | '\'' | ',' | ';' | ')' | ']'))
            .unwrap_or(rest.len());
        if token_end > 0 {
            result.push_str("<redacted>");
        }
        cursor = token_start + token_end;
    }
    result.push_str(&input[cursor..]);
    result
}

fn scrub_kv_secrets(input: &str) -> String {
    let mut out = input.to_string();
    for key in ["api_key=", "apikey=", "token=", "access_token=", "secret=", "client_secret=", "password="] {
        out = scrub_single_kv(&out, key);
    }
    out
}

fn scrub_single_kv(input: &str, key: &str) -> String {
    let lower = input.to_ascii_lowercase();
    let mut result = String::with_capacity(input.len());
    let mut cursor = 0;

    while let Some(rel) = lower[cursor..].find(key) {
        let start = cursor + rel;
        let val_start = start + key.len();
        result.push_str(&input[cursor..val_start]);
        let rest = &input[val_start..];
        let val_end = rest
            .find(|c: char| c.is_whitespace() || matches!(c, '&' | '"' | '\'' | ',' | ';' | ')' | ']'))
            .unwrap_or(rest.len());
        if val_end > 0 {
            result.push_str("<redacted>");
        }
        cursor = val_start + val_end;
    }
    result.push_str(&input[cursor..]);
    result
}

fn sanitize_event(mut event: sentry::protocol::Event<'static>) -> Option<sentry::protocol::Event<'static>> {
    // Never send local machine hostnames or user identity.
    event.server_name = None;
    event.user = None;

    if let Some(msg) = event.message.take() {
        event.message = Some(sanitize_text(&msg));
    }
    for exc in &mut event.exception.values {
        if let Some(val) = exc.value.take() {
            exc.value = Some(sanitize_text(&val));
        }
    }
    for crumb in &mut event.breadcrumbs.values {
        if let Some(msg) = crumb.message.take() {
            crumb.message = Some(sanitize_text(&msg));
        }
    }
    Some(event)
}

fn should_send_error(context: &str, message: &str) -> bool {
    let mut hasher = DefaultHasher::new();
    context.hash(&mut hasher);
    message.hash(&mut hasher);
    let key = hasher.finish();

    let now = Instant::now();
    let mut cache = ERROR_DEDUP_CACHE.lock().unwrap_or_else(|p| p.into_inner());
    match cache.get(&key) {
        Some(&last) if now.duration_since(last).as_secs() < ERROR_DEDUP_WINDOW_SECS => false,
        _ => {
            cache.insert(key, now);
            if cache.len() > ERROR_DEDUP_MAX_ENTRIES {
                if let Some(&victim) = cache.keys().find(|&&k| k != key) {
                    cache.remove(&victim);
                }
            }
            true
        }
    }
}

/// Initializes Sentry crash reporting if a valid DSN is available.
/// Keep the returned guard alive for the duration of `run()` so queued events flush on exit.
pub fn init() -> Option<sentry::ClientInitGuard> {
    let dsn = resolve_sentry_dsn()?;
    let release = format!("krypton-player-windows@{}", env!("CARGO_PKG_VERSION"));
    let environment = resolve_environment();

    let mut options = sentry::ClientOptions::new()
        .release(release)
        .environment(environment)
        .sample_rate(1.0)
        .attach_stacktrace(true)
        .send_default_pii(false)
        .auto_session_tracking(true)
        .session_mode(sentry::SessionMode::Application)
        .shutdown_timeout(Duration::from_secs(3))
        .before_send(sanitize_event);
    options.dsn = Some(dsn);

    let guard = sentry::init(options);
    let enabled = guard.is_enabled();
    SENTRY_ENABLED.store(enabled, Ordering::Relaxed);

    if enabled {
        sentry::configure_scope(|scope| {
            scope.set_tag("platform", "windows");
            scope.set_tag("app_name", "krypton-player");
            scope.set_tag("arch", std::env::consts::ARCH);
            scope.set_tag("os", std::env::consts::OS);
            scope.set_tag("version", env!("CARGO_PKG_VERSION"));
        });
        println!("[Krypton Player] Sentry crash reporting enabled.");
    }

    Some(guard)
}

/// Mirrors a structured log entry into Sentry (breadcrumbs for INFO/WARN, deduplicated events for ERROR).
pub fn capture_log_event(level: &str, context: &str, details: &str) {
    if !is_enabled() {
        return;
    }
    let clean_ctx = sanitize_text(context);
    let clean_msg = sanitize_text(details);

    match level {
        "ERROR" => {
            if !should_send_error(&clean_ctx, &clean_msg) {
                return;
            }
            sentry::capture_message(
                &format!("[{clean_ctx}] {clean_msg}"),
                sentry::Level::Error,
            );
        }
        "WARN" | "WARNING" => {
            sentry::add_breadcrumb(sentry::Breadcrumb {
                category: Some(clean_ctx),
                level: sentry::Level::Warning,
                message: Some(clean_msg),
                ..Default::default()
            });
        }
        _ => {
            sentry::add_breadcrumb(sentry::Breadcrumb {
                category: Some(clean_ctx),
                level: sentry::Level::Info,
                message: Some(clean_msg),
                ..Default::default()
            });
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_empty_and_placeholder_dsns() {
        assert!(parse_dsn_str("").is_none());
        assert!(parse_dsn_str("   ").is_none());
        assert!(parse_dsn_str("https://your-sentry-dsn@o0.ingest.sentry.io/0").is_none());
        assert!(parse_dsn_str("not-a-dsn").is_none());
    }

    #[test]
    fn scrubs_user_paths_and_tokens() {
        let raw = r"Failed opening C:\Users\alice\Videos\clip.mkv with Bearer secret123 and api_key=abc999";
        let scrubbed = sanitize_text(raw);
        assert!(!scrubbed.contains("alice"));
        assert!(!scrubbed.contains("secret123"));
        assert!(!scrubbed.contains("abc999"));
        assert!(scrubbed.contains("<user>"));
        assert!(scrubbed.contains("<redacted>"));
    }
}
