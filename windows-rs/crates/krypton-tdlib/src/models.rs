use std::collections::HashMap;
use std::path::PathBuf;

use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum TdlibAuthState {
    Idle,
    Initializing,
    WaitTdlibParameters,
    WaitPhoneNumber,
    WaitQrCode {
        link: String,
    },
    WaitCode {
        phone_number: Option<String>,
        code_type: Option<String>,
    },
    WaitPassword {
        password_hint: Option<String>,
        has_recovery_email: bool,
    },
    WaitRegistration,
    Ready,
    Closing,
    Closed,
    NativeMissing {
        reason: String,
    },
    Error {
        message: String,
    },
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum TdlibCredentials {
    Bot {
        bot_token: String,
        api_id: i32,
        api_hash: String,
    },
    User {
        api_id: i32,
        api_hash: String,
    },
}

impl TdlibCredentials {
    pub fn api_id(&self) -> i32 {
        match self {
            Self::Bot { api_id, .. } | Self::User { api_id, .. } => *api_id,
        }
    }

    pub fn api_hash(&self) -> &str {
        match self {
            Self::Bot { api_hash, .. } | Self::User { api_hash, .. } => api_hash,
        }
    }

    pub fn bot_token(&self) -> Option<&str> {
        match self {
            Self::Bot { bot_token, .. } => Some(bot_token),
            Self::User { .. } => None,
        }
    }
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TdlibLocalFile {
    pub path: String,
    pub can_be_downloaded: bool,
    pub can_be_deleted: bool,
    pub is_downloading_active: bool,
    pub is_downloading_completed: bool,
    pub download_offset: u64,
    pub downloaded_prefix_size: u64,
    pub downloaded_size: u64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TdlibRemoteFile {
    pub id: String,
    pub unique_id: String,
    pub is_uploading_active: bool,
    pub is_uploading_completed: bool,
    pub uploaded_size: u64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TdlibFile {
    pub id: i32,
    pub size: u64,
    pub expected_size: u64,
    pub local: TdlibLocalFile,
    pub remote: TdlibRemoteFile,
}

impl TdlibFile {
    pub fn from_td_value(v: &Value) -> Option<Self> {
        let id = v.get("id")?.as_i64()? as i32;
        let size = v.get("size").and_then(|x| x.as_u64()).unwrap_or(0);
        let expected_size = v.get("expected_size").and_then(|x| x.as_u64()).unwrap_or(0);

        let local_val = v.get("local");
        let local = TdlibLocalFile {
            path: local_val
                .and_then(|l| l.get("path"))
                .and_then(|x| x.as_str())
                .unwrap_or("")
                .to_string(),
            can_be_downloaded: local_val
                .and_then(|l| l.get("can_be_downloaded"))
                .and_then(|x| x.as_bool())
                .unwrap_or(false),
            can_be_deleted: local_val
                .and_then(|l| l.get("can_be_deleted"))
                .and_then(|x| x.as_bool())
                .unwrap_or(false),
            is_downloading_active: local_val
                .and_then(|l| l.get("is_downloading_active"))
                .and_then(|x| x.as_bool())
                .unwrap_or(false),
            is_downloading_completed: local_val
                .and_then(|l| l.get("is_downloading_completed"))
                .and_then(|x| x.as_bool())
                .unwrap_or(false),
            download_offset: local_val
                .and_then(|l| l.get("download_offset"))
                .and_then(|x| x.as_u64())
                .unwrap_or(0),
            downloaded_prefix_size: local_val
                .and_then(|l| l.get("downloaded_prefix_size"))
                .and_then(|x| x.as_u64())
                .unwrap_or(0),
            downloaded_size: local_val
                .and_then(|l| l.get("downloaded_size"))
                .and_then(|x| x.as_u64())
                .unwrap_or(0),
        };

        let remote_val = v.get("remote");
        let remote = TdlibRemoteFile {
            id: remote_val
                .and_then(|r| r.get("id"))
                .and_then(|x| x.as_str())
                .unwrap_or("")
                .to_string(),
            unique_id: remote_val
                .and_then(|r| r.get("unique_id"))
                .and_then(|x| x.as_str())
                .unwrap_or("")
                .to_string(),
            is_uploading_active: remote_val
                .and_then(|r| r.get("is_uploading_active"))
                .and_then(|x| x.as_bool())
                .unwrap_or(false),
            is_uploading_completed: remote_val
                .and_then(|r| r.get("is_uploading_completed"))
                .and_then(|x| x.as_bool())
                .unwrap_or(false),
            uploaded_size: remote_val
                .and_then(|r| r.get("uploaded_size"))
                .and_then(|x| x.as_u64())
                .unwrap_or(0),
        };

        Some(Self {
            id,
            size,
            expected_size,
            local,
            remote,
        })
    }

    pub fn effective_size(&self) -> u64 {
        if self.size > 0 {
            self.size
        } else {
            self.expected_size
        }
    }
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TdlibChat {
    pub id: i64,
    pub title: String,
    pub username: Option<String>,
    pub chat_type: String,
    pub unread_count: i32,
    pub is_saved_messages: bool,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TdlibMediaMessage {
    pub chat_id: i64,
    pub message_id: i64,
    pub file_id: i32,
    pub remote_file_id: String,
    pub file_name: String,
    pub mime_type: String,
    pub file_size: u64,
    pub duration_secs: i32,
    pub width: i32,
    pub height: i32,
    pub caption: String,
    pub date: i64,
    pub thumb_file_id: Option<i32>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum TdlibDownloadStatus {
    Queued,
    Downloading,
    Completed,
    Cancelled,
    Failed,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TdlibDownloadTask {
    pub task_key: String,
    pub file_id: i32,
    pub file_name: String,
    pub dest_path: Option<PathBuf>,
    pub total_bytes: u64,
    pub downloaded_bytes: u64,
    pub progress: f32,
    pub status: TdlibDownloadStatus,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct TdlibDiagnosticsSnapshot {
    pub status: String,
    pub native_loaded: bool,
    pub native_dll_path: Option<String>,
    pub is_ready: bool,
    pub session_id: String,
    pub credentials_configured: bool,
    pub cached_files_count: usize,
    pub resolved_chats_count: usize,
    pub active_leases_count: usize,
    pub active_downloads_count: usize,
    pub last_error: String,
}

#[derive(Debug, Clone, Default)]
pub struct TdlibStreamSource {
    pub file_id: Option<i32>,
    pub remote_file_id: String,
    pub chat_id: Option<i64>,
    pub message_id: Option<i64>,
    pub channel_username: Option<String>,
    pub file_name: String,
    pub file_size: u64,
    pub mime_type: Option<String>,
    pub fallback_url: Option<String>,
    pub fallback_headers: HashMap<String, String>,
}
