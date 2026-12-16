use thiserror::Error;

/// Typed errors for TDLib FFI, authentication, media resolution, and loopback HTTP streaming.
#[derive(Debug, Error)]
pub enum TdlibError {
    #[error("TDLib native library not found or failed to load: {0}")]
    NativeLibraryMissing(String),

    #[error("TDLib symbol lookup failed for `{symbol}`: {reason}")]
    SymbolMissing { symbol: &'static str, reason: String },

    #[error("TDLib request contained invalid NUL byte or JSON error: {0}")]
    InvalidRequest(String),

    #[error("TDLib client is not initialized")]
    NotInitialized,

    #[error("TDLib session is not ready")]
    NotReady,

    #[error("TDLib API error ({code}): {message}")]
    Api { code: i32, message: String },

    #[error("TDLib request timed out")]
    Timeout,

    #[error("TDLib streaming error: {0}")]
    Stream(String),

    #[error("I/O error: {0}")]
    Io(#[from] std::io::Error),

    #[error("HTTP upstream error: {0}")]
    Http(#[from] reqwest::Error),

    #[error("JSON parse error: {0}")]
    Json(#[from] serde_json::Error),

    #[error("TDLib error: {0}")]
    Other(String),
}

pub type Result<T> = std::result::Result<T, TdlibError>;
