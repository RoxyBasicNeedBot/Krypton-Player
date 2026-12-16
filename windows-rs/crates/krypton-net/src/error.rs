use thiserror::Error;

/// Typed errors emitted by `krypton-net` HTTP and Watch Party operations.
#[derive(Debug, Error)]
pub enum NetError {
    #[error("Arch gateway URL is not configured (placeholder or empty)")]
    GatewayNotConfigured,

    #[error("Required API key `{0}` is not configured and gateway fallback failed")]
    MissingApiKey(&'static str),

    #[error("HTTP request failed with status {status}: {body}")]
    HttpStatus { status: u16, body: String },

    #[error("Invalid URL or WebSocket address: {0}")]
    InvalidUrl(String),

    #[error("Network transport error: {0}")]
    Transport(#[from] reqwest::Error),

    #[error("JSON serialization/deserialization error: {0}")]
    Json(#[from] serde_json::Error),

    #[error("WebSocket error: {0}")]
    WebSocket(String),

    #[error("Not connected to Watch Party room")]
    NotConnected,

    #[error("{0}")]
    Other(String),
}

pub type Result<T> = std::result::Result<T, NetError>;
