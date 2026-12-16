pub mod client;
pub mod error;
pub mod ffi;
pub mod models;
pub mod proxy;

pub use client::{normalize_remote_file_id, TdlibController};
pub use error::{Result, TdlibError};
pub use ffi::TdJsonLibrary;
pub use models::{
    TdlibAuthState, TdlibChat, TdlibCredentials, TdlibDiagnosticsSnapshot, TdlibDownloadStatus,
    TdlibDownloadTask, TdlibFile, TdlibLocalFile, TdlibMediaMessage, TdlibRemoteFile,
    TdlibStreamSource,
};
pub use proxy::{parse_range_header, ByteRange, FileStreamCoordinator, StreamingProxyServer};
