use regex::Regex;
use sentry_setup as sentry;
use sentry::protocol::{Breadcrumb, Value};
use sentry::{ClientInitGuard, ClientOptions, IntoDsn, Level};
use std::sync::{Arc, OnceLock};
use std::time::Duration;

static WIN_USER_RE: OnceLock<Regex> = OnceLock::new();

fn scrub(input: &str) -> String {
    let re = WIN_USER_RE.get_or_init(|| {
        Regex::new(r#"(?i)([A-Za-z]:[\\/]+Users[\\/]+)([^\\/\s'"`<>|]+)"#).expect("valid regex")
    });
    re.replace_all(input, "${1}[user]").into_owned()
}

fn scrub_value(v: Value) -> Value {
    match v {
        Value::String(s) => Value::String(scrub(&s)),
        Value::Array(arr) => Value::Array(arr.into_iter().map(scrub_value).collect()),
        Value::Object(map) => Value::Object(map.into_iter().map(|(k, v)| (k, scrub_value(v))).collect()),
        other => other,
    }
}

pub struct SetupTelemetryGuard(Option<ClientInitGuard>);

impl SetupTelemetryGuard {
    pub fn flush(mut self) {
        if let Some(guard) = self.0.take() {
            let _ = guard.close(Some(Duration::from_secs(3)));
        }
    }
}

impl Drop for SetupTelemetryGuard {
    fn drop(&mut self) {
        if let Some(guard) = self.0.take() {
            let _ = guard.close(Some(Duration::from_secs(2)));
        }
    }
}

pub fn init_setup_sentry(version: &str) -> SetupTelemetryGuard {
    let raw_dsn = std::env::var("KRYPTON_SENTRY_DSN")
        .ok()
        .filter(|s| !s.trim().is_empty())
        .or_else(|| std::env::var("SENTRY_DSN").ok().filter(|s| !s.trim().is_empty()))
        .unwrap_or_else(|| option_env!("SENTRY_DSN").unwrap_or("").to_string());

    let lower = raw_dsn.to_ascii_lowercase();
    if raw_dsn.trim().is_empty()
        || lower.contains("your-sentry")
        || lower.contains("your_sentry")
        || lower.contains("example.com")
    {
        return SetupTelemetryGuard(None);
    }

    let Ok(Some(dsn)) = raw_dsn.trim().into_dsn() else {
        return SetupTelemetryGuard(None);
    };

    let options = ClientOptions {
        dsn: Some(dsn),
        release: Some(format!("krypton-setup@{version}").into()),
        environment: Some("windows-installer".into()),
        send_default_pii: false,
        attach_stacktrace: true,
        before_send: Some(Arc::new(|mut event| {
            event.user = None;
            event.server_name = None;
            if let Some(ref mut msg) = event.message {
                *msg = scrub(msg);
            }
            for exc in &mut event.exception.values {
                if let Some(ref mut val) = exc.value {
                    *val = scrub(val);
                }
            }
            let old_extra = std::mem::take(&mut event.extra);
            event.extra = old_extra
                .into_iter()
                .map(|(k, v)| (k, scrub_value(v)))
                .collect();
            Some(event)
        })),
        before_breadcrumb: Some(Arc::new(|mut crumb: Breadcrumb| {
            if let Some(ref mut msg) = crumb.message {
                *msg = scrub(msg);
            }
            Some(crumb)
        })),
        ..Default::default()
    };

    let guard = sentry::init(options);
    sentry::configure_scope(|scope| {
        scope.set_tag("component", "setup-installer");
        scope.set_tag("platform", "windows-x64");
    });
    SetupTelemetryGuard(Some(guard))
}

pub fn capture_setup_error(context: &str, err: &anyhow::Error) {
    let clean_msg = scrub(&format!("{context}: {err:#}"));
    sentry::with_scope(
        |scope| {
            scope.set_tag("setup_stage", context);
        },
        || {
            sentry::capture_message(&clean_msg, Level::Error);
        },
    );
}
