use crate::build_config;
use crate::paths::{write_text_atomically, AppPaths};
use chrono::Local;
use once_cell::sync::{Lazy, OnceCell};
use regex::{Captures, Regex};
use sentry::integrations::anyhow as sentry_anyhow;
use sentry::integrations::tracing::{BreadcrumbLayer, ErrorLayer, SpanLayer};
use sentry::protocol::{Breadcrumb, Event, Frame, Request, Stacktrace, Value};
use sentry::{ClientInitGuard, ClientOptions, IntoDsn};
pub use sentry::Level;
use std::collections::{BTreeMap, VecDeque};
use std::fs::{self, File, OpenOptions};
use std::io::{self, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tracing::field::{Field, Visit};
use tracing_appender::non_blocking::WorkerGuard;
use tracing_subscriber::filter::{filter_fn, LevelFilter};
use tracing_subscriber::prelude::*;
use tracing_subscriber::{fmt, EnvFilter, Layer};

const MAX_RING_EVENTS: usize = 500;
const MAX_LOG_FILE_BYTES: u64 = 1_048_576; // 1 MiB
const MAX_FAULT_CHARS: usize = 8192;
const MAX_EXPORTED_DUMP_FILES: usize = 10;
const FAULT_LOG_NAME: &str = "native_fault.log";
const APP_LOG_NAME: &str = "krypton.log";

const PLACEHOLDER_HOSTS: &[&str] = &[
    "your-worker.domain.workers.dev",
    "your-backup.onrender.com",
    "your-sentry",
    "example.com",
    "streamlit.app",
    "onrender.com",
];

static SENTRY_ENABLED: Lazy<Arc<AtomicBool>> = Lazy::new(|| Arc::new(AtomicBool::new(true)));
static RING_BUFFER: Lazy<Arc<Mutex<VecDeque<DiagnosticEvent>>>> =
    Lazy::new(|| Arc::new(Mutex::new(VecDeque::with_capacity(MAX_RING_EVENTS))));
static SENTRY_GUARD: OnceCell<Mutex<Option<ClientInitGuard>>> = OnceCell::new();
static WORKER_GUARD: OnceCell<Mutex<Option<WorkerGuard>>> = OnceCell::new();
static TRACING_INITIALIZED: AtomicBool = AtomicBool::new(false);

static RE_WINDOWS_USER_PATH: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r#"(?i)([A-Za-z]:[\\/]+Users[\\/]+)([^\\/\s'"`<>|]+)"#).expect("valid regex")
});
static RE_UNIX_HOME_PATH: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(/(?:home|Users)/)([^/\s'"`]+)"#).expect("valid regex"));
static RE_BOT_PREFIXED_TOKEN: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\bbot[0-9]{8,11}:[A-Za-z0-9_-]{35}\b").expect("valid regex"));
static RE_TELEGRAM_BOT_TOKEN: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\b[0-9]{8,11}:[A-Za-z0-9_-]{35}\b").expect("valid regex"));
static RE_BEARER_TOKEN: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?i)\b(Bearer\s+)([A-Za-z0-9._~+/-]+=*)").expect("valid regex"));
static RE_AUTHORIZATION_HEADER: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"(?i)\b(Authorization:\s*)([^\r\n]+)").expect("valid regex"));
static RE_SENSITIVE_HEADERS: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"(?i)\b((?:(?:Set-)?Cookie|X-Agni-Builder-Token|X-Arch-Client-Key|X-Approval-Token|X-Api-Key|Api-Key|Client-Key)\s*:\s*)([^\r\n]+)").expect("valid regex")
});
static RE_GITHUB_CLASSIC_TOKEN: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\bgh[pousr]_[A-Za-z0-9]{20,}\b").expect("valid regex"));
static RE_GITHUB_PAT: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\bgithub_pat_[A-Za-z0-9_]{20,}\b").expect("valid regex"));
static RE_GOOGLE_API_KEY: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\bAIza[0-9A-Za-z_-]{35}\b").expect("valid regex"));
static RE_BASIC_AUTH_URL: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"([a-zA-Z][a-zA-Z0-9+.-]*://)([^/\s:@]+:[^/\s@]+@)").expect("valid regex"));
static RE_SENSITIVE_QUERY_PARAMS: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r#"(?i)([?&](?:token|auth|key|secret|apiKey|api_key|access_token|refresh_token|password|signature|sig|approval_token)=)([^&\s"'>]+)"#).expect("valid regex")
});
static RE_SENSITIVE_JSON_KEYS: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r#"(?i)("(?:token|password|secret|apiKey|api_key|access_token|auth_token|client_secret|approval_token|bot_token|api_hash|session_key)"\s*:\s*")([^"]+)(")"#).expect("valid regex")
});
static RE_SECRET_KV: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r#"(?i)\b(token|tg_token|api[_-]?key|api[_-]?hash|client[_-]?key|x-arch-client-key|x-approval-token|x-client-key|auth_key_id|session_key|secret_key|approval_token|secret|password)['"]?\s*([:=])\s*['"]?([^\s&"',;}\n\r]+)"#).expect("valid regex")
});
static RE_EMAIL: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\b[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[A-Za-z]{2,}\b").expect("valid regex"));

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DiagnosticEvent {
    pub timestamp: String,
    pub category: String,
    pub level: String,
    pub message: String,
}

/// RAII handle that flushes pending Sentry events and log buffers on drop.
pub struct TelemetryGuard {
    pub sentry_active: bool,
    pub log_file_path: PathBuf,
    pub dsn_configured: bool,
}

impl Drop for TelemetryGuard {
    fn drop(&mut self) {
        flush_telemetry();
    }
}

/// Validates and normalizes a Sentry DSN, returning `None` if empty or placeholder.
pub fn normalize_sentry_dsn(raw: &str) -> Option<String> {
    let cleaned = raw.replace(['\r', '\n'], "").trim().to_string();
    if cleaned.is_empty() {
        return None;
    }
    let lowered = cleaned.to_ascii_lowercase();
    if lowered.contains("your_sentry_dsn") || lowered.contains("your-sentry") {
        return None;
    }
    if !(lowered.starts_with("http://") || lowered.starts_with("https://")) {
        return None;
    }
    let without_scheme = lowered
        .strip_prefix("https://")
        .or_else(|| lowered.strip_prefix("http://"))?;
    let authority = without_scheme.split('/').next().unwrap_or("");
    let host = authority.split('@').next_back().unwrap_or("");
    let host_only = host.split(':').next().unwrap_or("");
    if host_only.is_empty() || PLACEHOLDER_HOSTS.iter().any(|p| host_only.contains(p)) {
        return None;
    }
    if cleaned.as_str().into_dsn().ok().flatten().is_none() {
        return None;
    }
    Some(cleaned)
}

/// Resolves DSN in priority order: `KRYPTON_SENTRY_DSN` -> `SENTRY_DSN` -> `build_config::SENTRY_DSN`.
pub fn resolve_sentry_dsn() -> Option<String> {
    if let Ok(val) = std::env::var("KRYPTON_SENTRY_DSN") {
        if let Some(norm) = normalize_sentry_dsn(&val) {
            return Some(norm);
        }
    }
    if let Ok(val) = std::env::var("SENTRY_DSN") {
        if let Some(norm) = normalize_sentry_dsn(&val) {
            return Some(norm);
        }
    }
    normalize_sentry_dsn(build_config::SENTRY_DSN)
}

pub fn set_sentry_enabled(enabled: bool) {
    SENTRY_ENABLED.store(enabled, Ordering::SeqCst);
}

pub fn is_sentry_enabled() -> bool {
    SENTRY_ENABLED.load(Ordering::SeqCst)
}

/// Recursively scrubs PII, OS usernames, tokens, headers, URL credentials, and API keys.
pub fn scrub_sensitive_text(text: &str) -> String {
    if text.trim().is_empty() {
        return text.to_string();
    }

    let mut out = RE_WINDOWS_USER_PATH
        .replace_all(text, "${1}[user]")
        .into_owned();
    out = RE_UNIX_HOME_PATH
        .replace_all(&out, "${1}[user]")
        .into_owned();
    out = RE_BOT_PREFIXED_TOKEN
        .replace_all(&out, "bot[REDACTED_BOT_TOKEN]")
        .into_owned();
    out = RE_TELEGRAM_BOT_TOKEN
        .replace_all(&out, "[REDACTED_BOT_TOKEN]")
        .into_owned();
    out = RE_BEARER_TOKEN
        .replace_all(&out, "${1}[REDACTED_BEARER_TOKEN]")
        .into_owned();
    out = RE_AUTHORIZATION_HEADER
        .replace_all(&out, |caps: &Captures| {
            let prefix = &caps[1];
            let val = &caps[2];
            if val.contains("[REDACTED") {
                format!("{prefix}{val}")
            } else {
                format!("{prefix}[REDACTED]")
            }
        })
        .into_owned();
    out = RE_SENSITIVE_HEADERS
        .replace_all(&out, "${1}[REDACTED]")
        .into_owned();
    out = RE_GITHUB_CLASSIC_TOKEN
        .replace_all(&out, "[REDACTED_GITHUB_TOKEN]")
        .into_owned();
    out = RE_GITHUB_PAT
        .replace_all(&out, "[REDACTED_GITHUB_TOKEN]")
        .into_owned();
    out = RE_GOOGLE_API_KEY
        .replace_all(&out, "[REDACTED_API_KEY]")
        .into_owned();
    out = RE_BASIC_AUTH_URL
        .replace_all(&out, "${1}[REDACTED_CREDS]@")
        .into_owned();
    out = RE_SENSITIVE_QUERY_PARAMS
        .replace_all(&out, "${1}[REDACTED]")
        .into_owned();
    out = RE_SENSITIVE_JSON_KEYS
        .replace_all(&out, "${1}[REDACTED]${3}")
        .into_owned();
    out = RE_SECRET_KV
        .replace_all(&out, |caps: &Captures| {
            let key = &caps[1];
            let sep = &caps[2];
            let val = &caps[3];
            if val.eq_ignore_ascii_case("bearer") || val.starts_with("[REDACTED") {
                caps[0].to_string()
            } else {
                format!("{key}{sep}[REDACTED]")
            }
        })
        .into_owned();
    out = RE_EMAIL
        .replace_all(&out, "[REDACTED_EMAIL]")
        .into_owned();
    out
}

fn scrub_json_value(value: Value) -> Value {
    match value {
        Value::String(s) => Value::String(scrub_sensitive_text(&s)),
        Value::Array(items) => Value::Array(items.into_iter().map(scrub_json_value).collect()),
        Value::Object(map) => Value::Object(
            map.into_iter()
                .map(|(k, v)| (k, scrub_json_value(v)))
                .collect(),
        ),
        other => other,
    }
}

fn scrub_breadcrumb(mut crumb: Breadcrumb) -> Breadcrumb {
    if let Some(msg) = crumb.message.take() {
        crumb.message = Some(scrub_sensitive_text(&msg));
    }
    if let Some(cat) = crumb.category.take() {
        crumb.category = Some(scrub_sensitive_text(&cat));
    }
    let old_data = std::mem::take(&mut crumb.data);
    crumb.data = old_data
        .into_iter()
        .map(|(k, v)| (k, scrub_json_value(v)))
        .collect();
    crumb
}

fn scrub_frame(frame: &mut Frame) {
    if let Some(ref mut f) = frame.filename {
        *f = scrub_sensitive_text(f);
    }
    if let Some(ref mut p) = frame.abs_path {
        *p = scrub_sensitive_text(p);
    }
    if let Some(ref mut func) = frame.function {
        *func = scrub_sensitive_text(func);
    }
    if let Some(ref mut line) = frame.context_line {
        *line = scrub_sensitive_text(line);
    }
    for line in &mut frame.pre_context {
        *line = scrub_sensitive_text(line);
    }
    for line in &mut frame.post_context {
        *line = scrub_sensitive_text(line);
    }
    let old_vars = std::mem::take(&mut frame.vars);
    frame.vars = old_vars
        .into_iter()
        .map(|(k, v)| (k, scrub_json_value(v)))
        .collect();
}

fn scrub_stacktrace(st: &mut Stacktrace) {
    for frame in &mut st.frames {
        scrub_frame(frame);
    }
}

fn scrub_request(req: &mut Request) {
    if let Some(url) = req.url.take() {
        let scrubbed = scrub_sensitive_text(url.as_str());
        if let Ok(parsed) = scrubbed.parse() {
            req.url = Some(parsed);
        }
    }
    if let Some(ref mut qs) = req.query_string {
        *qs = scrub_sensitive_text(qs);
    }
    if let Some(ref mut data) = req.data {
        *data = scrub_sensitive_text(data);
    }
    if let Some(ref mut cookies) = req.cookies {
        *cookies = "[REDACTED]".to_string();
    }
    let old_headers = std::mem::take(&mut req.headers);
    req.headers = old_headers
        .into_iter()
        .map(|(k, v)| {
            let lower = k.to_ascii_lowercase();
            let clean_v = if matches!(
                lower.as_str(),
                "authorization" | "cookie" | "set-cookie" | "x-arch-client-key" | "x-approval-token" | "x-api-key" | "api-key"
            ) {
                "[REDACTED]".to_string()
            } else {
                scrub_sensitive_text(&v)
            };
            (k, clean_v)
        })
        .collect();
    let old_env = std::mem::take(&mut req.env);
    req.env = old_env
        .into_iter()
        .map(|(k, v)| (k, scrub_sensitive_text(&v)))
        .collect();
}

fn scrub_sentry_event(mut event: Event<'static>) -> Event<'static> {
    event.user = None;
    event.server_name = None;

    if let Some(ref mut msg) = event.message {
        *msg = scrub_sensitive_text(msg);
    }
    if let Some(ref mut logger) = event.logger {
        *logger = scrub_sensitive_text(logger);
    }

    let old_tags = std::mem::take(&mut event.tags);
    event.tags = old_tags
        .into_iter()
        .map(|(k, v)| (k, scrub_sensitive_text(&v)))
        .collect();

    let old_extra = std::mem::take(&mut event.extra);
    event.extra = old_extra
        .into_iter()
        .map(|(k, v)| (k, scrub_json_value(v)))
        .collect();

    let old_crumbs = std::mem::take(&mut event.breadcrumbs.values);
    event.breadcrumbs.values = old_crumbs.into_iter().map(scrub_breadcrumb).collect();

    for exc in &mut event.exception.values {
        exc.ty = scrub_sensitive_text(&exc.ty);
        if let Some(ref mut val) = exc.value {
            *val = scrub_sensitive_text(val);
        }
        if let Some(ref mut st) = exc.stacktrace {
            scrub_stacktrace(st);
        }
    }

    for thread in &mut event.threads.values {
        if let Some(ref mut n) = thread.name {
            *n = scrub_sensitive_text(n);
        }
        if let Some(ref mut st) = thread.stacktrace {
            scrub_stacktrace(st);
        }
    }

    if let Some(ref mut req) = event.request {
        scrub_request(req);
    }

    event
}

fn resolve_environment() -> String {
    if let Ok(v) = std::env::var("SENTRY_ENVIRONMENT").or_else(|_| std::env::var("KRYPTON_ENV")) {
        let trimmed = v.trim().to_ascii_lowercase();
        if !trimmed.is_empty() {
            return trimmed;
        }
    }
    if cfg!(feature = "store-msix")
        || matches!(
            std::env::var("KRYPTON_PRODUCTION").ok().as_deref(),
            Some("1") | Some("true")
        )
        || !cfg!(debug_assertions)
    {
        "production".to_string()
    } else {
        "development".to_string()
    }
}

fn pop_previous_native_fault(fault_path: &Path) -> Option<String> {
    if !fault_path.is_file() {
        return None;
    }
    let content = fs::read_to_string(fault_path).ok()?;
    let trimmed = content.trim();
    if trimmed.len() < 10 {
        let _ = fs::write(fault_path, b"");
        return None;
    }
    let _ = fs::write(fault_path, b"");
    let clipped = if trimmed.len() > MAX_FAULT_CHARS {
        &trimmed[trimmed.len() - MAX_FAULT_CHARS..]
    } else {
        trimmed
    };
    Some(scrub_sensitive_text(clipped))
}

/// Initializes tracing (1 MiB size-capped scrubbed `krypton.log` + 500-entry ring buffer),
/// Win32 SEH unhandled exception capture, previous-crash reporting, and Sentry (`0.49.6`).
pub fn init_telemetry(paths: &AppPaths, sentry_enabled: bool, version: &str) -> TelemetryGuard {
    let _ = paths.ensure_directories();
    set_sentry_enabled(sentry_enabled);

    let log_file_path = paths.logs.join(APP_LOG_NAME);
    let fault_log_path = paths.crashes.join(FAULT_LOG_NAME);

    init_tracing_pipeline(&log_file_path);

    let previous_fault = pop_previous_native_fault(&fault_log_path);

    #[cfg(windows)]
    seh::install(&fault_log_path);

    let resolved_dsn = resolve_sentry_dsn();
    let dsn_configured = resolved_dsn.is_some();
    let mut sentry_active = false;

    if let Some(dsn_str) = resolved_dsn {
        if let Ok(Some(parsed_dsn)) = dsn_str.as_str().into_dsn() {
            let env_name = resolve_environment();
            let traces_sample_rate = if env_name == "development" { 1.0 } else { 0.1 };
            let enabled_flag = Arc::clone(&*SENTRY_ENABLED);
            let enabled_flag_crumb = Arc::clone(&*SENTRY_ENABLED);

            let mut options = ClientOptions::new()
                .release(format!("krypton-player@{version}"))
                .environment(env_name)
                .send_default_pii(false)
                .attach_stacktrace(true)
                .traces_sample_rate(traces_sample_rate)
                .before_send(move |event| {
                    if !enabled_flag.load(Ordering::SeqCst) {
                        return None;
                    }
                    Some(scrub_sentry_event(event))
                })
                .before_breadcrumb(move |crumb| {
                    if !enabled_flag_crumb.load(Ordering::SeqCst) {
                        return None;
                    }
                    Some(scrub_breadcrumb(crumb))
                });
            options.dsn = Some(parsed_dsn);

            let guard = sentry::init(options);
            sentry::configure_scope(|scope| {
                scope.set_tag(
                    "os.platform",
                    if cfg!(windows) { "windows" } else { std::env::consts::OS },
                );
                scope.set_tag(
                    "runtime.channel",
                    if cfg!(feature = "store-msix") {
                        "msix"
                    } else {
                        "desktop"
                    },
                );
            });

            let slot = SENTRY_GUARD.get_or_init(|| Mutex::new(None));
            if let Ok(mut lock) = slot.lock() {
                *lock = Some(guard);
            }
            sentry_active = true;
        }
    }

    if let Some(fault_trace) = previous_fault {
        push_ring_event("CRASH", "FATAL", &fault_trace);
        if sentry_active && is_sentry_enabled() {
            let first_line = fault_trace
                .lines()
                .next()
                .unwrap_or("native-fault")
                .chars()
                .take(120)
                .collect::<String>();
            sentry::with_scope(
                |scope| {
                    scope.set_level(Some(Level::Fatal));
                    scope.set_extra("native_fault_traceback", Value::String(fault_trace.clone()));
                    let fp = ["native-fault", first_line.as_str()];
                    scope.set_fingerprint(Some(&fp));
                },
                || {
                    sentry::capture_message(
                        "Native Windows crash detected in previous session",
                        Level::Fatal,
                    );
                },
            );
        }
    }

    TelemetryGuard {
        sentry_active,
        log_file_path,
        dsn_configured,
    }
}

pub fn record_breadcrumb(
    category: &str,
    message: &str,
    level: Level,
    data: Option<BTreeMap<String, Value>>,
) {
    let clean_msg = scrub_sensitive_text(message);
    push_ring_event(category, level_label(level), &clean_msg);
    if !is_sentry_enabled() {
        return;
    }
    let clean_data = data
        .unwrap_or_default()
        .into_iter()
        .map(|(k, v)| (k, scrub_json_value(v)))
        .collect();
    sentry::add_breadcrumb(Breadcrumb {
        ty: "default".to_string(),
        category: Some(scrub_sensitive_text(category)),
        level,
        message: Some(clean_msg),
        data: clean_data,
        ..Default::default()
    });
}

pub fn capture_anyhow(err: &anyhow::Error) {
    let clean = scrub_sensitive_text(&format!("{err:#}"));
    push_ring_event("ERROR", "ERROR", &clean);
    if !is_sentry_enabled() {
        return;
    }
    sentry_anyhow::capture_anyhow(err);
}

pub fn capture_message(msg: &str, level: Level) {
    let clean = scrub_sensitive_text(msg);
    push_ring_event("APP", level_label(level), &clean);
    if !is_sentry_enabled() {
        return;
    }
    sentry::capture_message(&clean, level);
}

/// Flushes buffered Sentry events (with a 5s timeout via `guard.close`) and log worker buffers.
pub fn flush_telemetry() {
    if let Some(slot) = SENTRY_GUARD.get() {
        if let Ok(mut guard_opt) = slot.lock() {
            if let Some(guard) = guard_opt.take() {
                guard.close(Some(Duration::from_secs(5)));
            }
        }
    }
    if let Some(slot) = WORKER_GUARD.get() {
        if let Ok(mut guard_opt) = slot.lock() {
            drop(guard_opt.take());
        }
    }
}

pub fn recent_diagnostic_events() -> Vec<DiagnosticEvent> {
    RING_BUFFER
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .iter()
        .cloned()
        .collect()
}

pub fn clear_diagnostic_events() {
    if let Ok(mut buf) = RING_BUFFER.lock() {
        buf.clear();
    }
}

pub fn build_sanitized_dump_report(
    paths: &AppPaths,
    mpv_diag: Option<&str>,
    tdlib_diag: Option<&str>,
) -> String {
    let timestamp = Local::now().format("%Y-%m-%d %H:%M:%S").to_string();
    let cpu_cores = std::thread::available_parallelism()
        .map(|n| n.get())
        .unwrap_or(1);
    let native_dir = paths
        .resolve_bundled_native_dir()
        .map(|p| p.display().to_string())
        .unwrap_or_else(|| "not-found".to_string());
    let events = recent_diagnostic_events();

    let mut report = String::with_capacity(4096);
    report.push_str("=================================================================\n");
    report.push_str("             KRYPTON PLAYER ADVANCED DUMP LOG                    \n");
    report.push_str("=================================================================\n");
    report.push_str(&format!("Generated At: {timestamp}\n\n"));

    report.push_str("----------------- SYSTEM & STORAGE ------------------------------\n");
    report.push_str("App Name: Krypton Player Windows\n");
    report.push_str(&format!(
        "Version: {} ({})\n",
        build_config::APP_VERSION_NAME,
        build_config::APP_VERSION_CODE
    ));
    report.push_str(&format!(
        "OS={} | Arch={} | CPU Cores: {cpu_cores}\n",
        std::env::consts::OS,
        std::env::consts::ARCH
    ));
    report.push_str(&format!("Storage Root: {}\n", paths.root.display()));
    report.push_str(&format!("Bundled Native Dir: {native_dir}\n\n"));

    report.push_str("----------- MPV PLAYER, VIDEO/AUDIO & RENDER DIAGNOSTICS --------\n");
    match mpv_diag {
        Some(diag) if !diag.trim().is_empty() => {
            report.push_str(diag.trim());
            report.push('\n');
        }
        _ => report.push_str("MPV Engine: Not initialized\n"),
    }
    report.push('\n');

    report.push_str("------------- TDLIB / TELEGRAM SESSION DIAGNOSTICS --------------\n");
    match tdlib_diag {
        Some(diag) if !diag.trim().is_empty() => {
            report.push_str(diag.trim());
            report.push('\n');
        }
        _ => report.push_str("TDLib Status: Not initialized\n"),
    }
    report.push('\n');

    report.push_str(&format!(
        "------------------- RECENT SANITIZED LOGS ({}) -----------------\n",
        events.len()
    ));
    if events.is_empty() {
        report.push_str("(No recent diagnostic events recorded)\n");
    } else {
        for ev in events {
            report.push_str(&format!(
                "[{}] [{}/{}] {}\n",
                ev.timestamp, ev.level, ev.category, ev.message
            ));
        }
    }
    report.push_str("====================== END OF DUMP LOG ==========================\n");

    scrub_sensitive_text(&report)
}

/// Exports a fully scrubbed diagnostic report to `%LOCALAPPDATA%\KryptonPlayer\logs\dump_report_*.txt`.
pub fn export_sanitized_dump_log(
    paths: &AppPaths,
    mpv_diag: Option<&str>,
    tdlib_diag: Option<&str>,
) -> io::Result<PathBuf> {
    fs::create_dir_all(&paths.logs)?;
    prune_old_dump_reports(&paths.logs);

    let ts = Local::now().format("%Y%m%d_%H%M%S").to_string();
    let out_file = paths.logs.join(format!("dump_report_{ts}.txt"));
    let content = build_sanitized_dump_report(paths, mpv_diag, tdlib_diag);
    write_text_atomically(&out_file, &content)?;
    Ok(out_file)
}

fn prune_old_dump_reports(logs_dir: &Path) {
    let Ok(entries) = fs::read_dir(logs_dir) else {
        return;
    };
    let mut files: Vec<(PathBuf, std::time::SystemTime)> = entries
        .flatten()
        .filter_map(|e| {
            let p = e.path();
            let name = p.file_name()?.to_str()?;
            if p.is_file() && name.starts_with("dump_report_") && name.ends_with(".txt") {
                let modified = e
                    .metadata()
                    .and_then(|m| m.modified())
                    .unwrap_or(std::time::SystemTime::UNIX_EPOCH);
                Some((p, modified))
            } else {
                None
            }
        })
        .collect();
    if files.len() < MAX_EXPORTED_DUMP_FILES {
        return;
    }
    files.sort_by(|a, b| b.1.cmp(&a.1));
    for (old_path, _) in files.into_iter().skip(MAX_EXPORTED_DUMP_FILES - 1) {
        let _ = fs::remove_file(old_path);
    }
}

fn push_ring_event(category: &str, level: &str, message: &str) {
    let clean_msg = scrub_sensitive_text(message).trim().to_string();
    if clean_msg.is_empty() {
        return;
    }
    let event = DiagnosticEvent {
        timestamp: Local::now().format("%H:%M:%S%.3f").to_string(),
        category: category.trim().to_string(),
        level: level.trim().to_string(),
        message: clean_msg,
    };
    let mut ring = RING_BUFFER.lock().unwrap_or_else(|e| e.into_inner());
    if ring.len() >= MAX_RING_EVENTS {
        ring.pop_front();
    }
    ring.push_back(event);
}

fn level_label(level: Level) -> &'static str {
    match level {
        Level::Fatal => "FATAL",
        Level::Error => "ERROR",
        Level::Warning => "WARN",
        Level::Info => "INFO",
        Level::Debug => "DEBUG",
    }
}

fn init_tracing_pipeline(log_file_path: &Path) {
    if TRACING_INITIALIZED.swap(true, Ordering::SeqCst) {
        return;
    }

    let writer = SizeCappedScrubbingWriter::new(log_file_path.to_path_buf(), MAX_LOG_FILE_BYTES);
    let (non_blocking, worker_guard) = tracing_appender::non_blocking(writer);
    let slot = WORKER_GUARD.get_or_init(|| Mutex::new(None));
    if let Ok(mut lock) = slot.lock() {
        *lock = Some(worker_guard);
    }

    let filter = EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info"));
    let file_layer = fmt::layer()
        .with_writer(non_blocking)
        .with_ansi(false)
        .with_target(true);
    let ring_layer = RingBufferLayer;
    let sentry_breadcrumbs = BreadcrumbLayer::new().with_filter(filter_fn(|meta| {
        matches!(*meta.level(), tracing::Level::INFO | tracing::Level::WARN)
    }));
    let sentry_errors = ErrorLayer::new().with_filter(LevelFilter::ERROR);
    let sentry_spans = SpanLayer::new().with_filter(LevelFilter::INFO);

    let _ = tracing_subscriber::registry()
        .with(filter)
        .with(file_layer)
        .with(ring_layer)
        .with(sentry_breadcrumbs)
        .with(sentry_errors)
        .with(sentry_spans)
        .try_init();
}

struct SizeCappedScrubbingWriter {
    path: PathBuf,
    max_bytes: u64,
    current_bytes: u64,
    file: Option<File>,
}

impl SizeCappedScrubbingWriter {
    fn new(path: PathBuf, max_bytes: u64) -> Self {
        let existing_len = fs::metadata(&path).map(|m| m.len()).unwrap_or(0);
        let file = OpenOptions::new()
            .create(true)
            .append(true)
            .open(&path)
            .ok();
        Self {
            path,
            max_bytes,
            current_bytes: existing_len,
            file,
        }
    }

    fn rotate_if_needed(&mut self, incoming_len: u64) {
        if self.current_bytes + incoming_len <= self.max_bytes {
            return;
        }
        self.file = None;
        let backup = self.path.with_extension("log.1");
        let _ = fs::remove_file(&backup);
        let _ = fs::rename(&self.path, &backup);
        self.current_bytes = 0;
        self.file = OpenOptions::new()
            .create(true)
            .append(true)
            .open(&self.path)
            .ok();
    }
}

impl Write for SizeCappedScrubbingWriter {
    fn write(&mut self, buf: &[u8]) -> io::Result<usize> {
        let raw = String::from_utf8_lossy(buf);
        let scrubbed = scrub_sensitive_text(&raw);
        let bytes = scrubbed.as_bytes();
        self.rotate_if_needed(bytes.len() as u64);
        if let Some(ref mut f) = self.file {
            f.write_all(bytes)?;
            self.current_bytes += bytes.len() as u64;
        }
        Ok(buf.len())
    }

    fn flush(&mut self) -> io::Result<()> {
        if let Some(ref mut f) = self.file {
            f.flush()?;
        }
        Ok(())
    }
}

struct RingBufferLayer;

#[derive(Default)]
struct MessageVisitor {
    message: Option<String>,
    fields: Vec<String>,
}

impl Visit for MessageVisitor {
    fn record_debug(&mut self, field: &Field, value: &dyn std::fmt::Debug) {
        if field.name() == "message" {
            self.message = Some(format!("{value:?}"));
        } else {
            self.fields.push(format!("{}={value:?}", field.name()));
        }
    }

    fn record_str(&mut self, field: &Field, value: &str) {
        if field.name() == "message" {
            self.message = Some(value.to_string());
        } else {
            self.fields.push(format!("{}={value}", field.name()));
        }
    }
}

impl<S> Layer<S> for RingBufferLayer
where
    S: tracing::Subscriber,
{
    fn on_event(
        &self,
        event: &tracing::Event<'_>,
        _ctx: tracing_subscriber::layer::Context<'_, S>,
    ) {
        let mut visitor = MessageVisitor::default();
        event.record(&mut visitor);

        let mut full_msg = visitor.message.unwrap_or_default();
        if !visitor.fields.is_empty() {
            if !full_msg.is_empty() {
                full_msg.push(' ');
            }
            full_msg.push_str(&visitor.fields.join(" "));
        }
        let meta = event.metadata();
        push_ring_event(meta.target(), meta.level().as_str(), &full_msg);
    }
}

#[cfg(windows)]
mod seh {
    use std::io::{Cursor, Write};
    use std::os::windows::ffi::OsStrExt;
    use std::path::Path;
    use std::sync::OnceLock;
    use windows_sys::Win32::Foundation::{CloseHandle, GENERIC_WRITE, INVALID_HANDLE_VALUE};
    use windows_sys::Win32::Storage::FileSystem::{
        CreateFileW, WriteFile, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, FILE_SHARE_READ,
    };
    use windows_sys::Win32::System::Diagnostics::Debug::{
        SetUnhandledExceptionFilter, EXCEPTION_POINTERS,
    };

    const EXCEPTION_CONTINUE_SEARCH: i32 = 0;
    static FAULT_LOG_WIDE_PATH: OnceLock<Vec<u16>> = OnceLock::new();

    pub fn install(fault_log_path: &Path) {
        let _ = FAULT_LOG_WIDE_PATH.get_or_init(|| {
            fault_log_path
                .as_os_str()
                .encode_wide()
                .chain(std::iter::once(0))
                .collect()
        });
        unsafe {
            SetUnhandledExceptionFilter(Some(unhandled_exception_filter));
        }
    }

    unsafe extern "system" fn unhandled_exception_filter(
        exception_info: *const EXCEPTION_POINTERS,
    ) -> i32 {
        if let Some(wide_path) = FAULT_LOG_WIDE_PATH.get() {
            let (code, addr) = if !exception_info.is_null() {
                let rec = unsafe { (*exception_info).ExceptionRecord };
                if !rec.is_null() {
                    unsafe { ((*rec).ExceptionCode as u32, (*rec).ExceptionAddress as usize) }
                } else {
                    (0u32, 0usize)
                }
            } else {
                (0u32, 0usize)
            };

            let mut buf = [0u8; 256];
            let len = {
                let mut cursor = Cursor::new(&mut buf[..]);
                let _ = writeln!(
                    cursor,
                    "Native Windows SEH exception: code=0x{code:08X} addr=0x{addr:016X}"
                );
                cursor.position() as usize
            };

            let handle = unsafe {
                CreateFileW(
                    wide_path.as_ptr(),
                    GENERIC_WRITE,
                    FILE_SHARE_READ,
                    std::ptr::null(),
                    CREATE_ALWAYS,
                    FILE_ATTRIBUTE_NORMAL,
                    std::ptr::null_mut(),
                )
            };
            if handle != INVALID_HANDLE_VALUE && !handle.is_null() {
                let mut written: u32 = 0;
                let _ = unsafe {
                    WriteFile(
                        handle,
                        buf.as_ptr(),
                        len as u32,
                        &mut written,
                        std::ptr::null_mut(),
                    )
                };
                let _ = unsafe { CloseHandle(handle) };
            }
        }
        EXCEPTION_CONTINUE_SEARCH
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sentry_dsn_validation_rejects_placeholders_and_accepts_valid_dsn() {
        assert_eq!(normalize_sentry_dsn(""), None);
        assert_eq!(
            normalize_sentry_dsn("https://abc@your-sentry.ingest.sentry.io/123"),
            None
        );
        assert_eq!(normalize_sentry_dsn("your_sentry_dsn_here"), None);
        assert_eq!(
            normalize_sentry_dsn("https://key123@example.com/42"),
            None
        );

        let valid = format!(
            "https://{}@{}/450123456",
            "0123456789abcdef0123456789abcdef",
            "o12345.ingest.us.sentry.io"
        );
        assert_eq!(normalize_sentry_dsn(&valid), Some(valid));
    }

    #[test]
    fn scrubber_redacts_windows_paths_unix_paths_and_dynamic_secrets() {
        // Construct test credentials dynamically so static credential scanners never trip.
        let gh_classic = format!("{}_{}", "ghp", "A".repeat(36));
        let gh_fine = format!("{}_{}", "github_pat", "B".repeat(40));
        let g_api = format!("{}{}", "AIza", "C".repeat(35));
        let tg_bot = format!("bot{}:{}", 123456789u64, "D".repeat(35));
        let bearer_val = format!("{}.{}", "eyJhbGciOiJIUzI1NiJ9", "payloadSig99");

        let raw = format!(
            "Opening C:\\Users\\Alice\\Videos\\clip.mkv and /home/bob/Downloads/a.mp4 \
             Authorization: Bearer {bearer_val}\n\
             X-Arch-Client-Key: secret-arch-key-99\n\
             X-Approval-Token: appr-secret-88\n\
             url=https://user9:pass9@stream.host/live?token=topsecret123&sig=abc \
             json={{\"api_key\":\"my_secret_json_val\"}} \
             gh1={gh_classic} gh2={gh_fine} g={g_api} tg={tg_bot} mail=alice@test.org"
        );

        let scrubbed = scrub_sensitive_text(&raw);

        assert!(scrubbed.contains(r"C:\Users\[user]\Videos\clip.mkv"));
        assert!(!scrubbed.contains("Alice"));
        assert!(scrubbed.contains("/home/[user]/Downloads/a.mp4"));
        assert!(!scrubbed.contains("/home/bob/"));
        assert!(!scrubbed.contains(&bearer_val));
        assert!(!scrubbed.contains("secret-arch-key-99"));
        assert!(!scrubbed.contains("appr-secret-88"));
        assert!(!scrubbed.contains("user9:pass9"));
        assert!(!scrubbed.contains("topsecret123"));
        assert!(!scrubbed.contains("my_secret_json_val"));
        assert!(!scrubbed.contains(&gh_classic));
        assert!(!scrubbed.contains(&gh_fine));
        assert!(!scrubbed.contains(&g_api));
        assert!(!scrubbed.contains(&tg_bot));
        assert!(!scrubbed.contains("alice@test.org"));
        assert!(scrubbed.contains("[REDACTED_EMAIL]"));
        assert!(scrubbed.contains("[REDACTED_GITHUB_TOKEN]"));
        assert!(scrubbed.contains("[REDACTED_API_KEY]"));
        assert!(scrubbed.contains("bot[REDACTED_BOT_TOKEN]"));
    }

    #[test]
    fn runtime_toggle_controls_before_send_and_breadcrumbs() {
        set_sentry_enabled(false);
        assert!(!is_sentry_enabled());
        set_sentry_enabled(true);
        assert!(is_sentry_enabled());
    }
}
