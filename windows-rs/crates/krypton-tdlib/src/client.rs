use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicU64, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex as StdMutex, RwLock as StdRwLock};
use std::thread::JoinHandle;
use std::time::{Duration, Instant};

use krypton_core::build_config;
use krypton_core::telemetry::{capture_anyhow, record_breadcrumb, Level};
use serde_json::{json, Value};
use tokio::runtime::Handle;
use tokio::sync::{broadcast, oneshot, watch, Notify, Semaphore};

use crate::error::{Result, TdlibError};
use crate::ffi::TdJsonLibrary;
use crate::models::{
    TdlibAuthState, TdlibChat, TdlibCredentials, TdlibDiagnosticsSnapshot, TdlibDownloadStatus,
    TdlibDownloadTask, TdlibFile, TdlibMediaMessage,
};

const MAX_CONCURRENT_DOWNLOADS: usize = 2;
const DEFAULT_RPC_TIMEOUT: Duration = Duration::from_secs(15);
const CLOSE_WAIT_TIMEOUT: Duration = Duration::from_millis(2500);

/// Pure-Rust SHA-256 hex prefix (first 8 bytes) used to derive deterministic session directories
/// without needing external hash crates.
fn session_hash_id(label: &str) -> String {
    const K: [u32; 64] = [
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4,
        0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe,
        0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f,
        0x4a7484aa, 0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7,
        0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc,
        0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b,
        0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116,
        0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7,
        0xc67178f2,
    ];
    let mut h: [u32; 8] = [
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab,
        0x5be0cd19,
    ];
    let mut msg = label.as_bytes().to_vec();
    let bit_len = (msg.len() as u64) * 8;
    msg.push(0x80);
    while (msg.len() % 64) != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_be_bytes());
    for chunk in msg.chunks_exact(64) {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([
                chunk[i * 4],
                chunk[i * 4 + 1],
                chunk[i * 4 + 2],
                chunk[i * 4 + 3],
            ]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16]
                .wrapping_add(s0)
                .wrapping_add(w[i - 7])
                .wrapping_add(s1);
        }
        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut hh] = h;
        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let temp1 = hh
                .wrapping_add(s1)
                .wrapping_add(ch)
                .wrapping_add(K[i])
                .wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let temp2 = s0.wrapping_add(maj);
            hh = g;
            g = f;
            f = e;
            e = d.wrapping_add(temp1);
            d = c;
            c = b;
            b = a;
            a = temp1.wrapping_add(temp2);
        }
        h[0] = h[0].wrapping_add(a);
        h[1] = h[1].wrapping_add(b);
        h[2] = h[2].wrapping_add(c);
        h[3] = h[3].wrapping_add(d);
        h[4] = h[4].wrapping_add(e);
        h[5] = h[5].wrapping_add(f);
        h[6] = h[6].wrapping_add(g);
        h[7] = h[7].wrapping_add(hh);
    }
    let bytes: Vec<u8> = h.iter().take(2).flat_map(|x| x.to_be_bytes()).collect();
    let hex: String = bytes.iter().map(|b| format!("{b:02x}")).collect();
    format!("session_{hex}")
}

struct ActiveClientRuntime {
    client_id: i32,
    generation: u64,
    stop_flag: Arc<AtomicBool>,
    closed_notify: Arc<Notify>,
    pump_thread: Option<JoinHandle<()>>,
}

struct DownloadCancelHandle {
    cancelled: Arc<AtomicBool>,
    notify: Arc<Notify>,
    file_id: i32,
}

/// Thread-safe, pure-Rust TDLib controller managing `tdjson.dll`, MTProto auth,
/// `Saved Messages` / chat discovery, progressive streaming leases, and max-2 concurrent downloads.
pub struct TdlibController {
    tdlib_root_dir: PathBuf,
    custom_dll_dir: Option<PathBuf>,
    tokio_handle: Option<Handle>,

    native_lib: StdMutex<Option<Arc<TdJsonLibrary>>>,
    native_load_attempted: AtomicBool,

    credentials: StdRwLock<Option<TdlibCredentials>>,
    session_id: StdRwLock<String>,
    my_user_id: AtomicI64,
    generation: AtomicU64,
    next_extra: AtomicU64,
    next_download_seq: AtomicU64,
    last_network_optimize_ms: AtomicU64,
    last_error: StdRwLock<String>,

    active_runtime: StdMutex<Option<ActiveClientRuntime>>,
    pending_requests: Arc<StdMutex<HashMap<u64, oneshot::Sender<Value>>>>,
    pending_file_errors: Arc<StdMutex<HashMap<u64, i32>>>,

    auth_tx: watch::Sender<TdlibAuthState>,
    diag_tx: watch::Sender<TdlibDiagnosticsSnapshot>,
    file_updates_tx: broadcast::Sender<TdlibFile>,
    file_errors_tx: broadcast::Sender<(i32, i32, String)>,
    download_tasks_tx: watch::Sender<Vec<TdlibDownloadTask>>,

    cached_files: Arc<StdRwLock<HashMap<i32, TdlibFile>>>,
    remote_file_ids: Arc<StdRwLock<HashMap<String, i32>>>,
    channel_usernames: Arc<StdRwLock<HashMap<i64, String>>>,
    resolved_public_chats: Arc<StdRwLock<HashMap<String, TdlibChat>>>,
    resolved_chats_by_id: Arc<StdRwLock<HashMap<i64, TdlibChat>>>,

    streaming_leases: Arc<StdMutex<HashMap<i32, usize>>>,
    pending_cancel_timers: Arc<StdMutex<HashMap<i32, Arc<AtomicBool>>>>,
    explicit_full_downloads: Arc<StdMutex<HashSet<i32>>>,

    download_semaphore: Arc<Semaphore>,
    download_tasks: Arc<StdMutex<HashMap<String, TdlibDownloadTask>>>,
    download_cancels: Arc<StdMutex<HashMap<String, DownloadCancelHandle>>>,
}

impl TdlibController {
    pub fn new(tdlib_root_dir: PathBuf) -> Arc<Self> {
        Self::with_options(tdlib_root_dir, None, Handle::try_current().ok())
    }

    pub fn with_options(
        tdlib_root_dir: PathBuf,
        custom_dll_dir: Option<PathBuf>,
        tokio_handle: Option<Handle>,
    ) -> Arc<Self> {
        let (auth_tx, _) = watch::channel(TdlibAuthState::Idle);
        let (diag_tx, _) = watch::channel(TdlibDiagnosticsSnapshot {
            status: "Idle".to_string(),
            session_id: "none".to_string(),
            ..Default::default()
        });
        let (file_updates_tx, _) = broadcast::channel(256);
        let (file_errors_tx, _) = broadcast::channel(64);
        let (download_tasks_tx, _) = watch::channel(Vec::new());

        Arc::new(Self {
            tdlib_root_dir,
            custom_dll_dir,
            tokio_handle,
            native_lib: StdMutex::new(None),
            native_load_attempted: AtomicBool::new(false),
            credentials: StdRwLock::new(None),
            session_id: StdRwLock::new("none".to_string()),
            my_user_id: AtomicI64::new(0),
            generation: AtomicU64::new(0),
            next_extra: AtomicU64::new(1),
            next_download_seq: AtomicU64::new(1),
            last_network_optimize_ms: AtomicU64::new(0),
            last_error: StdRwLock::new(String::new()),
            active_runtime: StdMutex::new(None),
            pending_requests: Arc::new(StdMutex::new(HashMap::new())),
            pending_file_errors: Arc::new(StdMutex::new(HashMap::new())),
            auth_tx,
            diag_tx,
            file_updates_tx,
            file_errors_tx,
            download_tasks_tx,
            cached_files: Arc::new(StdRwLock::new(HashMap::new())),
            remote_file_ids: Arc::new(StdRwLock::new(HashMap::new())),
            channel_usernames: Arc::new(StdRwLock::new(HashMap::new())),
            resolved_public_chats: Arc::new(StdRwLock::new(HashMap::new())),
            resolved_chats_by_id: Arc::new(StdRwLock::new(HashMap::new())),
            streaming_leases: Arc::new(StdMutex::new(HashMap::new())),
            pending_cancel_timers: Arc::new(StdMutex::new(HashMap::new())),
            explicit_full_downloads: Arc::new(StdMutex::new(HashSet::new())),
            download_semaphore: Arc::new(Semaphore::new(MAX_CONCURRENT_DOWNLOADS)),
            download_tasks: Arc::new(StdMutex::new(HashMap::new())),
            download_cancels: Arc::new(StdMutex::new(HashMap::new())),
        })
    }

    pub fn ensure_native_loaded(&self) -> bool {
        if let Ok(guard) = self.native_lib.lock() {
            if guard.is_some() {
                return true;
            }
        }
        if self.native_load_attempted.swap(true, Ordering::SeqCst) {
            return self
                .native_lib
                .lock()
                .map(|g| g.is_some())
                .unwrap_or(false);
        }

        match TdJsonLibrary::load(self.custom_dll_dir.as_deref()) {
            Ok(lib) => {
                let path = lib.loaded_path().to_string();
                if let Ok(mut guard) = self.native_lib.lock() {
                    *guard = Some(Arc::new(lib));
                }
                tracing::info!("Loaded TDLib native library: {path}");
                record_breadcrumb("tdlib", "Loaded native tdjson library", Level::Info, None);
                self.publish_diagnostics();
                true
            }
            Err(err) => {
                let msg = err.to_string();
                if let Ok(mut e) = self.last_error.write() {
                    *e = msg.clone();
                }
                let _ = self
                    .auth_tx
                    .send(TdlibAuthState::NativeMissing { reason: msg.clone() });
                tracing::warn!("TDLib native library unavailable: {msg}");
                self.publish_diagnostics();
                false
            }
        }
    }

    pub fn is_native_loaded(&self) -> bool {
        self.native_lib
            .lock()
            .map(|g| g.is_some())
            .unwrap_or(false)
    }

    pub fn auth_state(&self) -> TdlibAuthState {
        self.auth_tx.borrow().clone()
    }

    pub fn subscribe_auth(&self) -> watch::Receiver<TdlibAuthState> {
        self.auth_tx.subscribe()
    }

    pub fn diagnostics(&self) -> TdlibDiagnosticsSnapshot {
        self.diag_tx.borrow().clone()
    }

    pub fn subscribe_diagnostics(&self) -> watch::Receiver<TdlibDiagnosticsSnapshot> {
        self.diag_tx.subscribe()
    }

    pub fn subscribe_file_updates(&self) -> broadcast::Receiver<TdlibFile> {
        self.file_updates_tx.subscribe()
    }

    pub fn subscribe_file_errors(&self) -> broadcast::Receiver<(i32, i32, String)> {
        self.file_errors_tx.subscribe()
    }

    pub fn download_tasks(&self) -> Vec<TdlibDownloadTask> {
        self.download_tasks_tx.borrow().clone()
    }

    pub fn subscribe_download_tasks(&self) -> watch::Receiver<Vec<TdlibDownloadTask>> {
        self.download_tasks_tx.subscribe()
    }

    pub fn is_ready(&self) -> bool {
        matches!(&*self.auth_tx.borrow(), TdlibAuthState::Ready)
    }

    pub fn active_session_id(&self) -> String {
        self.session_id
            .read()
            .map(|s| s.clone())
            .unwrap_or_else(|_| "none".to_string())
    }

    pub fn get_cached_file(&self, file_id: i32) -> Option<TdlibFile> {
        self.cached_files
            .read()
            .ok()
            .and_then(|m| m.get(&file_id).cloned())
    }

    pub fn get_cached_remote_file(&self, remote_file_id: &str) -> Option<TdlibFile> {
        let normalized = normalize_remote_file_id(remote_file_id);
        let id = self
            .remote_file_ids
            .read()
            .ok()
            .and_then(|m| m.get(&normalized).copied())?;
        self.get_cached_file(id).filter(|f| {
            (f.local.can_be_downloaded || f.local.is_downloading_completed)
                && (f.size > 0 || !f.local.path.is_empty() || f.local.is_downloading_active)
        })
    }

    pub fn has_permanent_auth_failure(&self) -> bool {
        match self.auth_state() {
            TdlibAuthState::NativeMissing { .. } => true,
            TdlibAuthState::Error { message } => {
                let upper = message.to_ascii_uppercase();
                upper.contains("UNAUTHORIZED")
                    || upper.contains("ACCESS_TOKEN")
                    || upper.contains("API_ID")
                    || upper.contains("API_HASH")
            }
            _ => false,
        }
    }

    pub fn is_initialized_for_bot(&self, bot_token: &str, api_id: i32, api_hash: &str) -> bool {
        let Ok(creds) = self.credentials.read() else {
            return false;
        };
        matches!(
            creds.as_ref(),
            Some(TdlibCredentials::Bot {
                bot_token: bt,
                api_id: id,
                api_hash: hash,
            }) if bt == bot_token.trim() && *id == api_id && hash == api_hash.trim()
        ) && self.active_runtime.lock().map(|r| r.is_some()).unwrap_or(false)
    }

    /// Initializes TDLib in Bot MTProto mode using `stream_config` credentials from Gateway auth.
    pub fn start_with_bot(
        self: &Arc<Self>,
        bot_token: &str,
        api_id: i32,
        api_hash: &str,
    ) -> Result<()> {
        let clean_token = bot_token.trim().to_string();
        let clean_hash = api_hash.trim().to_string();
        if clean_token.is_empty() || api_id == 0 || clean_hash.is_empty() {
            let msg = "Missing Telegram bot_token, api_id, or api_hash".to_string();
            self.set_auth_error(msg.clone());
            return Err(TdlibError::InvalidRequest(msg));
        }

        if self.is_initialized_for_bot(&clean_token, api_id, &clean_hash) {
            return Ok(());
        }

        let creds = TdlibCredentials::Bot {
            bot_token: clean_token.clone(),
            api_id,
            api_hash: clean_hash,
        };
        let sess_id = session_hash_id(&format!("{api_id}:{clean_token}"));
        self.start_client(creds, sess_id)
    }

    /// Initializes TDLib in User MTProto mode (supporting Phone Number & QR Code login + Saved Messages).
    pub fn start_with_user(self: &Arc<Self>, api_id: i32, api_hash: &str) -> Result<()> {
        let clean_hash = api_hash.trim().to_string();
        if api_id == 0 || clean_hash.is_empty() {
            let msg = "Missing Telegram api_id or api_hash".to_string();
            self.set_auth_error(msg.clone());
            return Err(TdlibError::InvalidRequest(msg));
        }
        let creds = TdlibCredentials::User {
            api_id,
            api_hash: clean_hash.clone(),
        };
        let sess_id = session_hash_id(&format!("user:{api_id}:{clean_hash}"));
        self.start_client(creds, sess_id)
    }

    fn start_client(
        self: &Arc<Self>,
        creds: TdlibCredentials,
        sess_id: String,
    ) -> Result<()> {
        if !self.ensure_native_loaded() {
            return Err(TdlibError::NativeLibraryMissing(
                "tdjson.dll unavailable".to_string(),
            ));
        }

        // Cleanly shut down any prior generation before spinning up a new client.
        self.shutdown();

        let lib = self
            .native_lib
            .lock()
            .ok()
            .and_then(|g| g.clone())
            .ok_or_else(|| TdlibError::NativeLibraryMissing("tdjson.dll unavailable".to_string()))?;

        if let Ok(mut c) = self.credentials.write() {
            *c = Some(creds);
        }
        if let Ok(mut s) = self.session_id.write() {
            *s = sess_id.clone();
        }
        if let Ok(mut e) = self.last_error.write() {
            e.clear();
        }
        self.my_user_id.store(0, Ordering::SeqCst);

        let _ = self.auth_tx.send(TdlibAuthState::Initializing);
        self.publish_diagnostics();

        let gen = self.generation.fetch_add(1, Ordering::SeqCst) + 1;
        let client_id = lib.create_client_id();
        let stop_flag = Arc::new(AtomicBool::new(false));
        let closed_notify = Arc::new(Notify::new());

        let pump_self = Arc::clone(self);
        let pump_lib = Arc::clone(&lib);
        let pump_stop = Arc::clone(&stop_flag);
        let pump_closed = Arc::clone(&closed_notify);

        let handle = std::thread::Builder::new()
            .name(format!("krypton-tdlib-pump-{client_id}"))
            .spawn(move || {
                tracing::debug!("TDLib receive pump started (client_id={client_id}, gen={gen})");
                while !pump_stop.load(Ordering::Acquire) {
                    let Some(raw_json) = pump_lib.receive(0.5) else {
                        continue;
                    };
                    let Ok(val) = serde_json::from_str::<Value>(&raw_json) else {
                        continue;
                    };

                    if let Some(msg_client_id) = val.get("@client_id").and_then(|v| v.as_i64()) {
                        if msg_client_id as i32 != client_id {
                            continue;
                        }
                    }

                    if let Some(extra) = val.get("@extra").and_then(|v| v.as_u64()) {
                        let pending_tx = pump_self
                            .pending_requests
                            .lock()
                            .ok()
                            .and_then(|mut map| map.remove(&extra));
                        if let Some(tx) = pending_tx {
                            let _ = tx.send(val);
                            continue;
                        }

                        let file_err_id = pump_self
                            .pending_file_errors
                            .lock()
                            .ok()
                            .and_then(|mut map| map.remove(&extra));
                        if let Some(file_id) = file_err_id {
                            if val.get("@type").and_then(|v| v.as_str()) == Some("error") {
                                let code = val.get("code").and_then(|v| v.as_i64()).unwrap_or(0) as i32;
                                let msg = val
                                    .get("message")
                                    .and_then(|v| v.as_str())
                                    .unwrap_or("TDLib file error")
                                    .to_string();
                                let _ = pump_self.file_errors_tx.send((file_id, code, msg));
                            }
                            continue;
                        }
                    }

                    let is_closed_event = pump_self.handle_update(gen, client_id, &val);
                    if is_closed_event {
                        pump_closed.notify_waiters();
                        break;
                    }
                }
                pump_closed.notify_waiters();
                tracing::debug!("TDLib receive pump exited (client_id={client_id}, gen={gen})");
            })
            .map_err(|e| TdlibError::Other(format!("Failed spawning TDLib pump thread: {e}")))?;

        if let Ok(mut rt) = self.active_runtime.lock() {
            *rt = Some(ActiveClientRuntime {
                client_id,
                generation: gen,
                stop_flag,
                closed_notify,
                pump_thread: Some(handle),
            });
        }

        // Kick TDLib's state machine into emitting authorizationStateWaitTdlibParameters.
        let _ = self.send_raw(client_id, json!({ "@type": "getAuthorizationState" }));
        Ok(())
    }

    fn handle_update(&self, gen: u64, client_id: i32, val: &Value) -> bool {
        let update_type = val.get("@type").and_then(|v| v.as_str()).unwrap_or("");
        let is_current = gen == self.generation.load(Ordering::SeqCst);

        match update_type {
            "updateAuthorizationState" => {
                if let Some(auth_state) = val.get("authorization_state") {
                    let state_name = auth_state
                        .get("@type")
                        .and_then(|v| v.as_str())
                        .unwrap_or("");
                    if state_name == "authorizationStateClosed" {
                        if is_current {
                            let _ = self.auth_tx.send(TdlibAuthState::Closed);
                            self.publish_diagnostics();
                        }
                        return true;
                    }
                    if is_current {
                        self.handle_auth_state_update(client_id, state_name, auth_state);
                    }
                }
            }
            "updateFile" if is_current => {
                if let Some(file_val) = val.get("file") {
                    if let Some(file) = TdlibFile::from_td_value(file_val) {
                        if let Ok(mut cache) = self.cached_files.write() {
                            cache.insert(file.id, file.clone());
                        }
                        if !file.remote.id.is_empty() {
                            let norm = normalize_remote_file_id(&file.remote.id);
                            if let Ok(mut rmap) = self.remote_file_ids.write() {
                                rmap.insert(norm, file.id);
                            }
                        }
                        let _ = self.file_updates_tx.send(file);
                    }
                }
            }
            "updateOption" if is_current => {
                if val.get("name").and_then(|v| v.as_str()) == Some("my_id") {
                    if let Some(my_id) = val
                        .get("value")
                        .and_then(|v| v.get("value"))
                        .and_then(|v| v.as_i64())
                    {
                        self.my_user_id.store(my_id, Ordering::SeqCst);
                    }
                }
            }
            _ => {}
        }
        false
    }

    fn handle_auth_state_update(&self, client_id: i32, state_name: &str, auth_state: &Value) {
        tracing::info!("TDLib auth state -> {state_name}");
        match state_name {
            "authorizationStateWaitTdlibParameters" => {
                let _ = self.auth_tx.send(TdlibAuthState::WaitTdlibParameters);
                let creds = self.credentials.read().ok().and_then(|g| g.clone());
                let Some(creds) = creds else {
                    self.set_auth_error("TDLib credentials not configured".to_string());
                    return;
                };
                let sess_id = self.active_session_id();
                let session_dir = self.tdlib_root_dir.join(if sess_id.is_empty() {
                    "default"
                } else {
                    &sess_id
                });
                let db_dir = session_dir.join("db");
                let files_dir = session_dir.join("files");
                if let Err(err) = std::fs::create_dir_all(&db_dir)
                    .and_then(|_| std::fs::create_dir_all(&files_dir))
                {
                    self.set_auth_error(format!("Failed creating TDLib directories: {err}"));
                    return;
                }

                let params = json!({
                    "@type": "setTdlibParameters",
                    "use_test_dc": false,
                    "database_directory": db_dir.to_string_lossy(),
                    "files_directory": files_dir.to_string_lossy(),
                    "database_encryption_key": "",
                    "use_file_database": true,
                    "use_chat_info_database": true,
                    "use_message_database": true,
                    "use_secret_chats": false,
                    "api_id": creds.api_id(),
                    "api_hash": creds.api_hash(),
                    "system_language_code": "en",
                    "device_model": "Windows Desktop",
                    "system_version": std::env::consts::OS,
                    "application_version": build_config::APP_VERSION_NAME,
                });
                if let Err(err) = self.send_raw(client_id, params) {
                    self.set_auth_error(format!("setTdlibParameters failed: {err}"));
                }
            }
            "authorizationStateWaitPhoneNumber" => {
                let bot_token = self
                    .credentials
                    .read()
                    .ok()
                    .and_then(|g| g.as_ref().and_then(|c| c.bot_token().map(str::to_string)));
                if let Some(token) = bot_token {
                    let req = json!({
                        "@type": "checkAuthenticationBotToken",
                        "token": token,
                    });
                    if let Err(err) = self.send_raw(client_id, req) {
                        self.set_auth_error(format!("Bot auth failed: {err}"));
                    }
                } else {
                    let _ = self.auth_tx.send(TdlibAuthState::WaitPhoneNumber);
                }
            }
            "authorizationStateWaitOtherDeviceConfirmation" => {
                let link = auth_state
                    .get("link")
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .to_string();
                let _ = self.auth_tx.send(TdlibAuthState::WaitQrCode { link });
            }
            "authorizationStateWaitCode" => {
                let code_info = auth_state.get("code_info");
                let phone_number = code_info
                    .and_then(|ci| ci.get("phone_number"))
                    .and_then(|v| v.as_str())
                    .map(str::to_string);
                let code_type = code_info
                    .and_then(|ci| ci.get("type"))
                    .and_then(|t| t.get("@type"))
                    .and_then(|v| v.as_str())
                    .map(str::to_string);
                let _ = self.auth_tx.send(TdlibAuthState::WaitCode {
                    phone_number,
                    code_type,
                });
            }
            "authorizationStateWaitPassword" => {
                let password_hint = auth_state
                    .get("password_hint")
                    .and_then(|v| v.as_str())
                    .map(str::to_string);
                let has_recovery_email = auth_state
                    .get("has_recovery_email_address")
                    .and_then(|v| v.as_bool())
                    .unwrap_or(false);
                let _ = self.auth_tx.send(TdlibAuthState::WaitPassword {
                    password_hint,
                    has_recovery_email,
                });
            }
            "authorizationStateWaitRegistration" => {
                let _ = self.auth_tx.send(TdlibAuthState::WaitRegistration);
            }
            "authorizationStateReady" => {
                if let Ok(mut e) = self.last_error.write() {
                    e.clear();
                }
                let _ = self.auth_tx.send(TdlibAuthState::Ready);
                record_breadcrumb("tdlib", "TDLib authorization ready", Level::Info, None);
                self.optimize_network_for_download(true);
            }
            "authorizationStateClosing" => {
                let _ = self.auth_tx.send(TdlibAuthState::Closing);
            }
            _ => {}
        }
        self.publish_diagnostics();
    }

    fn set_auth_error(&self, message: String) {
        if let Ok(mut e) = self.last_error.write() {
            *e = message.clone();
        }
        let _ = self.auth_tx.send(TdlibAuthState::Error { message });
        self.publish_diagnostics();
    }

    fn current_client_id(&self) -> Result<i32> {
        self.active_runtime
            .lock()
            .ok()
            .and_then(|g| g.as_ref().map(|r| r.client_id))
            .ok_or(TdlibError::NotInitialized)
    }

    fn send_raw(&self, client_id: i32, payload: Value) -> Result<()> {
        let lib = self
            .native_lib
            .lock()
            .ok()
            .and_then(|g| g.clone())
            .ok_or(TdlibError::NotInitialized)?;
        let raw = serde_json::to_string(&payload)?;
        lib.send(client_id, &raw)
    }

    /// Sends a correlated JSON request (`@extra`) and awaits the matching TDLib response via `oneshot`.
    pub async fn send_request(&self, mut payload: Value, timeout: Duration) -> Result<Value> {
        let client_id = self.current_client_id()?;
        let extra = self.next_extra.fetch_add(1, Ordering::SeqCst);
        if let Some(obj) = payload.as_object_mut() {
            obj.insert("@extra".to_string(), json!(extra));
        }

        let (tx, rx) = oneshot::channel();
        if let Ok(mut map) = self.pending_requests.lock() {
            map.insert(extra, tx);
        }

        if let Err(err) = self.send_raw(client_id, payload) {
            if let Ok(mut map) = self.pending_requests.lock() {
                map.remove(&extra);
            }
            return Err(err);
        }

        match tokio::time::timeout(timeout, rx).await {
            Ok(Ok(val)) => {
                if val.get("@type").and_then(|v| v.as_str()) == Some("error") {
                    let code = val.get("code").and_then(|v| v.as_i64()).unwrap_or(0) as i32;
                    let message = val
                        .get("message")
                        .and_then(|v| v.as_str())
                        .unwrap_or("Unknown TDLib error")
                        .to_string();
                    return Err(TdlibError::Api { code, message });
                }
                Ok(val)
            }
            Ok(Err(_)) => Err(TdlibError::NotInitialized),
            Err(_) => {
                if let Ok(mut map) = self.pending_requests.lock() {
                    map.remove(&extra);
                }
                Err(TdlibError::Timeout)
            }
        }
    }

    // ── Auth State Actions ───────────────────────────────────────────────────

    pub async fn await_ready(&self, timeout: Duration) -> bool {
        if self.is_ready() {
            return true;
        }
        if self.has_permanent_auth_failure() {
            return false;
        }
        let mut rx = self.auth_tx.subscribe();
        let deadline = tokio::time::Instant::now() + timeout;
        loop {
            let state = rx.borrow().clone();
            if matches!(state, TdlibAuthState::Ready) {
                return true;
            }
            if matches!(
                state,
                TdlibAuthState::NativeMissing { .. } | TdlibAuthState::Closed
            ) || self.has_permanent_auth_failure()
            {
                return false;
            }
            let remaining = deadline.saturating_duration_since(tokio::time::Instant::now());
            if remaining.is_zero() {
                return false;
            }
            if tokio::time::timeout(remaining, rx.changed()).await.is_err() {
                return self.is_ready();
            }
        }
    }

    pub async fn submit_phone_number(&self, phone: &str) -> Result<()> {
        let req = json!({
            "@type": "setAuthenticationPhoneNumber",
            "phone_number": phone.trim(),
        });
        let _ = self.send_request(req, DEFAULT_RPC_TIMEOUT).await?;
        Ok(())
    }

    pub async fn request_qr_code(&self) -> Result<()> {
        let req = json!({
            "@type": "requestQrCodeAuthentication",
            "other_user_ids": [],
        });
        let _ = self.send_request(req, DEFAULT_RPC_TIMEOUT).await?;
        Ok(())
    }

    pub async fn submit_auth_code(&self, code: &str) -> Result<()> {
        let req = json!({
            "@type": "checkAuthenticationCode",
            "code": code.trim(),
        });
        let _ = self.send_request(req, DEFAULT_RPC_TIMEOUT).await?;
        Ok(())
    }

    pub async fn submit_password(&self, password: &str) -> Result<()> {
        let req = json!({
            "@type": "checkAuthenticationPassword",
            "password": password,
        });
        let _ = self.send_request(req, DEFAULT_RPC_TIMEOUT).await?;
        Ok(())
    }

    // ── Chats, Saved Messages & Media Discovery ──────────────────────────────

    pub async fn get_me(&self) -> Result<Value> {
        let res = self
            .send_request(json!({ "@type": "getMe" }), DEFAULT_RPC_TIMEOUT)
            .await?;
        if let Some(id) = res.get("id").and_then(|v| v.as_i64()) {
            self.my_user_id.store(id, Ordering::SeqCst);
        }
        Ok(res)
    }

    /// Fetches playable media from Telegram "Saved Messages" for the authenticated user account.
    pub async fn fetch_saved_messages(
        &self,
        from_message_id: i64,
        limit: i32,
    ) -> Result<Vec<TdlibMediaMessage>> {
        if !self.is_ready() {
            return Err(TdlibError::NotReady);
        }
        let mut my_id = self.my_user_id.load(Ordering::SeqCst);
        if my_id == 0 {
            let me = self.get_me().await?;
            my_id = me.get("id").and_then(|v| v.as_i64()).unwrap_or(0);
        }
        if my_id == 0 {
            return Err(TdlibError::Api {
                code: 400,
                message: "Unable to resolve current user id for Saved Messages".to_string(),
            });
        }

        let chat_val = self
            .send_request(
                json!({
                    "@type": "createPrivateChat",
                    "user_id": my_id,
                    "force": true,
                }),
                DEFAULT_RPC_TIMEOUT,
            )
            .await?;
        let chat_id = chat_val
            .get("id")
            .and_then(|v| v.as_i64())
            .unwrap_or(my_id);

        self.fetch_chat_media(chat_id, from_message_id, limit, None)
            .await
    }

    /// Fetches the user's main chat list (including Saved Messages, private chats, groups, channels).
    pub async fn fetch_chats(&self, limit: i32) -> Result<Vec<TdlibChat>> {
        if !self.is_ready() {
            return Err(TdlibError::NotReady);
        }
        let capped = limit.clamp(1, 200);
        let _ = self
            .send_request(
                json!({
                    "@type": "loadChats",
                    "chat_list": { "@type": "chatListMain" },
                    "limit": capped,
                }),
                Duration::from_secs(8),
            )
            .await;

        let chats_val = self
            .send_request(
                json!({
                    "@type": "getChats",
                    "chat_list": { "@type": "chatListMain" },
                    "limit": capped,
                }),
                DEFAULT_RPC_TIMEOUT,
            )
            .await?;

        let my_id = self.my_user_id.load(Ordering::SeqCst);
        let ids: Vec<i64> = chats_val
            .get("chat_ids")
            .and_then(|v| v.as_array())
            .map(|arr| arr.iter().filter_map(|v| v.as_i64()).collect())
            .unwrap_or_default();

        let mut chats = Vec::with_capacity(ids.len());
        for chat_id in ids {
            if let Ok(chat_val) = self
                .send_request(
                    json!({ "@type": "getChat", "chat_id": chat_id }),
                    Duration::from_secs(5),
                )
                .await
            {
                if let Some(chat) = self.parse_and_cache_chat(&chat_val, my_id) {
                    chats.push(chat);
                }
            }
        }
        self.publish_diagnostics();
        Ok(chats)
    }

    /// Fetches video/document/audio messages from a chat or channel.
    /// `filter`: optional `"video"`, `"audio"`, `"document"`, or `None` (uses `getChatHistory`).
    pub async fn fetch_chat_media(
        &self,
        chat_id: i64,
        from_message_id: i64,
        limit: i32,
        filter: Option<&str>,
    ) -> Result<Vec<TdlibMediaMessage>> {
        if !self.is_ready() {
            return Err(TdlibError::NotReady);
        }
        let effective_chat_id = self.resolve_effective_chat_id(chat_id);
        let _ = self.ensure_chat(effective_chat_id).await;
        let capped = limit.clamp(1, 100);

        let resp = if let Some(filter_name) = filter {
            let td_filter = match filter_name {
                "video" => json!({ "@type": "searchMessagesFilterVideo" }),
                "audio" => json!({ "@type": "searchMessagesFilterAudio" }),
                "document" => json!({ "@type": "searchMessagesFilterDocument" }),
                "animation" => json!({ "@type": "searchMessagesFilterAnimation" }),
                _ => json!({ "@type": "searchMessagesFilterVideoAndPhoto" }),
            };
            self.send_request(
                json!({
                    "@type": "searchChatMessages",
                    "chat_id": effective_chat_id,
                    "query": "",
                    "from_message_id": from_message_id,
                    "offset": 0,
                    "limit": capped,
                    "filter": td_filter,
                }),
                DEFAULT_RPC_TIMEOUT,
            )
            .await?
        } else {
            self.send_request(
                json!({
                    "@type": "getChatHistory",
                    "chat_id": effective_chat_id,
                    "from_message_id": from_message_id,
                    "offset": 0,
                    "limit": capped,
                    "only_local": false,
                }),
                DEFAULT_RPC_TIMEOUT,
            )
            .await?
        };

        let mut media = Vec::new();
        if let Some(messages) = resp.get("messages").and_then(|v| v.as_array()) {
            for msg in messages {
                if let Some(item) = self.extract_media_message(msg) {
                    media.push(item);
                }
            }
        }
        Ok(media)
    }

    pub async fn search_public_chat(&self, username: &str) -> Result<Option<TdlibChat>> {
        let clean = username
            .trim()
            .trim_start_matches('@')
            .trim_start_matches("https://t.me/")
            .trim()
            .to_string();
        if clean.is_empty() {
            return Ok(None);
        }
        let key = clean.to_ascii_lowercase();
        if let Ok(cache) = self.resolved_public_chats.read() {
            if let Some(chat) = cache.get(&key) {
                return Ok(Some(chat.clone()));
            }
        }

        let res = self
            .send_request(
                json!({ "@type": "searchPublicChat", "username": clean }),
                Duration::from_secs(8),
            )
            .await;

        match res {
            Ok(chat_val) => {
                let my_id = self.my_user_id.load(Ordering::SeqCst);
                if let Some(mut chat) = self.parse_and_cache_chat(&chat_val, my_id) {
                    if chat.username.is_none() {
                        chat.username = Some(clean.clone());
                    }
                    self.register_channel_username(chat.id, &clean);
                    if let Ok(mut pub_cache) = self.resolved_public_chats.write() {
                        pub_cache.insert(key, chat.clone());
                    }
                    Ok(Some(chat))
                } else {
                    Ok(None)
                }
            }
            Err(_) => Ok(None),
        }
    }

    pub async fn ensure_chat(&self, chat_id: i64) -> Result<bool> {
        if !self.is_ready() {
            return Ok(false);
        }
        if self
            .resolved_chats_by_id
            .read()
            .ok()
            .is_some_and(|m| m.contains_key(&chat_id))
        {
            return Ok(true);
        }
        if let Some(username) = self.get_registered_channel_username(chat_id) {
            if self.search_public_chat(&username).await?.is_some() {
                return Ok(true);
            }
        }

        if let Ok(chat_val) = self
            .send_request(
                json!({ "@type": "getChat", "chat_id": chat_id }),
                Duration::from_secs(6),
            )
            .await
        {
            let my_id = self.my_user_id.load(Ordering::SeqCst);
            let _ = self.parse_and_cache_chat(&chat_val, my_id);
            return Ok(true);
        }

        let abs_id = chat_id.abs();
        let bare_id = if abs_id > 1_000_000_000_000 {
            abs_id - 1_000_000_000_000
        } else {
            abs_id
        };
        let is_supergroup =
            abs_id > 1_000_000_000_000 || self.get_registered_channel_username(chat_id).is_some();

        let create_res = if is_supergroup {
            self.send_request(
                json!({
                    "@type": "createSupergroupChat",
                    "supergroup_id": bare_id,
                    "force": false,
                }),
                Duration::from_secs(6),
            )
            .await
        } else if chat_id > 0 {
            self.send_request(
                json!({
                    "@type": "createPrivateChat",
                    "user_id": chat_id,
                    "force": false,
                }),
                Duration::from_secs(6),
            )
            .await
        } else {
            self.send_request(
                json!({
                    "@type": "createBasicGroupChat",
                    "basic_group_id": abs_id,
                    "force": false,
                }),
                Duration::from_secs(6),
            )
            .await
        };

        if let Ok(chat_val) = create_res {
            let my_id = self.my_user_id.load(Ordering::SeqCst);
            let _ = self.parse_and_cache_chat(&chat_val, my_id);
            return Ok(true);
        }
        Ok(false)
    }

    pub async fn resolve_remote_file(&self, remote_file_id: &str) -> Result<Option<TdlibFile>> {
        if !self.await_ready(Duration::from_secs(12)).await {
            return Ok(None);
        }
        let clean = normalize_remote_file_id(remote_file_id);
        if clean.is_empty() {
            return Ok(None);
        }
        if let Some(cached) = self.get_cached_remote_file(&clean) {
            return Ok(Some(cached));
        }

        let padded = match clean.len() % 4 {
            2 => format!("{clean}=="),
            3 => format!("{clean}="),
            _ => clean.clone(),
        };

        let mut candidates: Vec<(String, Option<&str>)> = vec![(clean.clone(), None)];
        if padded != clean {
            candidates.push((padded, None));
        }
        candidates.push((clean.clone(), Some("fileTypeVideo")));
        candidates.push((clean.clone(), Some("fileTypeDocument")));

        for (candidate_id, file_type) in candidates {
            let mut req = json!({
                "@type": "getRemoteFile",
                "remote_file_id": candidate_id,
            });
            if let Some(ft) = file_type {
                if let Some(obj) = req.as_object_mut() {
                    obj.insert("file_type".to_string(), json!({ "@type": ft }));
                }
            }
            if let Ok(val) = self.send_request(req, Duration::from_secs(12)).await {
                if let Some(file) = TdlibFile::from_td_value(&val) {
                    self.cache_file(&file, Some(&clean));
                    return Ok(Some(file));
                }
            }
        }
        Ok(None)
    }

    pub async fn resolve_file_from_message(
        &self,
        chat_id: i64,
        message_id: i64,
        channel_username: Option<&str>,
        expected_size: u64,
    ) -> Result<Option<TdlibFile>> {
        if !self.await_ready(Duration::from_secs(12)).await {
            return Ok(None);
        }
        if let Some(uname) = channel_username.filter(|s| !s.trim().is_empty()) {
            self.register_channel_username(chat_id, uname);
            let _ = self.search_public_chat(uname).await;
        }

        let effective_chat_id = self.resolve_effective_chat_id(chat_id);
        let _ = self.ensure_chat(effective_chat_id).await;

        let is_shifted = message_id >= 1_048_576 && (message_id & 0xFFFFF) == 0;
        let shifted_id = if is_shifted {
            message_id
        } else {
            message_id << 20
        };
        let raw_id = if is_shifted {
            message_id >> 20
        } else {
            message_id
        };

        let msg_val = match self
            .send_request(
                json!({
                    "@type": "getMessage",
                    "chat_id": effective_chat_id,
                    "message_id": shifted_id,
                }),
                Duration::from_secs(8),
            )
            .await
        {
            Ok(m) => Some(m),
            Err(_) if shifted_id != raw_id => self
                .send_request(
                    json!({
                        "@type": "getMessage",
                        "chat_id": effective_chat_id,
                        "message_id": raw_id,
                    }),
                    Duration::from_secs(8),
                )
                .await
                .ok(),
            Err(_) => None,
        };

        let Some(msg) = msg_val else {
            return Ok(None);
        };

        if let Some(mut file) = extract_file_from_message_value(&msg) {
            if file.size == 0 && expected_size > 0 {
                file.size = expected_size;
            }
            self.cache_file(&file, None);
            return Ok(Some(file));
        }
        Ok(None)
    }

    // ── File Download & Range Control ────────────────────────────────────────

    pub async fn get_file(&self, file_id: i32) -> Result<TdlibFile> {
        let val = self
            .send_request(
                json!({ "@type": "getFile", "file_id": file_id }),
                Duration::from_secs(8),
            )
            .await?;
        let file = TdlibFile::from_td_value(&val)
            .ok_or_else(|| TdlibError::Other("Invalid TDLib File response".to_string()))?;
        self.cache_file(&file, None);
        Ok(file)
    }

    pub async fn get_file_downloaded_prefix_size(
        &self,
        file_id: i32,
        offset: u64,
    ) -> Result<u64> {
        let val = self
            .send_request(
                json!({
                    "@type": "getFileDownloadedPrefixSize",
                    "file_id": file_id,
                    "offset": offset as i64,
                }),
                Duration::from_secs(5),
            )
            .await?;
        Ok(val.get("size").and_then(|v| v.as_u64()).unwrap_or(0))
    }

    /// Issues `downloadFile(file_id, priority, offset, limit, synchronous: false)` and awaits TDLib's `file` acknowledgement.
    pub async fn download_file(
        &self,
        file_id: i32,
        offset: u64,
        limit: u64,
        priority: i32,
    ) -> Result<TdlibFile> {
        let val = self
            .send_request(
                json!({
                    "@type": "downloadFile",
                    "file_id": file_id,
                    "priority": priority.clamp(1, 32),
                    "offset": offset as i64,
                    "limit": limit as i64,
                    "synchronous": false,
                }),
                Duration::from_secs(10),
            )
            .await?;
        let file = TdlibFile::from_td_value(&val)
            .ok_or_else(|| TdlibError::Other("Invalid TDLib downloadFile response".to_string()))?;
        self.cache_file(&file, None);
        Ok(file)
    }

    /// Non-blocking fire-and-forget `downloadFile` used by `FileStreamCoordinator` inside the proxy loop.
    pub fn request_download_range(&self, file_id: i32, offset: u64, limit: u64, priority: i32) {
        let Ok(client_id) = self.current_client_id() else {
            return;
        };
        let extra = self.next_extra.fetch_add(1, Ordering::SeqCst);
        if let Ok(mut map) = self.pending_file_errors.lock() {
            map.insert(extra, file_id);
        }
        let req = json!({
            "@type": "downloadFile",
            "@extra": extra,
            "file_id": file_id,
            "priority": priority.clamp(1, 32),
            "offset": offset as i64,
            "limit": limit as i64,
            "synchronous": false,
        });
        if self.send_raw(client_id, req).is_err() {
            if let Ok(mut map) = self.pending_file_errors.lock() {
                map.remove(&extra);
            }
        }
    }

    pub async fn cancel_download_file(
        &self,
        file_id: i32,
        only_if_pending: bool,
    ) -> Result<()> {
        let _ = self
            .send_request(
                json!({
                    "@type": "cancelDownloadFile",
                    "file_id": file_id,
                    "only_if_pending": only_if_pending,
                }),
                Duration::from_secs(6),
            )
            .await?;
        Ok(())
    }

    pub fn cancel_download_file_nowait(&self, file_id: i32, only_if_pending: bool) {
        if let Ok(client_id) = self.current_client_id() {
            let _ = self.send_raw(
                client_id,
                json!({
                    "@type": "cancelDownloadFile",
                    "file_id": file_id,
                    "only_if_pending": only_if_pending,
                }),
            );
        }
    }

    // ── Streaming Lease Management ───────────────────────────────────────────

    pub fn acquire_streaming_lease(&self, file_id: i32) -> usize {
        self.keep_streaming_download(file_id);
        let count = if let Ok(mut leases) = self.streaming_leases.lock() {
            let entry = leases.entry(file_id).or_insert(0);
            *entry += 1;
            *entry
        } else {
            1
        };
        if count == 1 {
            self.optimize_network_for_download(false);
        }
        self.publish_diagnostics();
        count
    }

    pub fn release_streaming_lease(self: &Arc<Self>, file_id: i32, delay: Duration) {
        let remaining = if let Ok(mut leases) = self.streaming_leases.lock() {
            let cur = leases.get_mut(&file_id);
            match cur {
                Some(v) if *v > 1 => {
                    *v -= 1;
                    *v
                }
                Some(_) => {
                    leases.remove(&file_id);
                    0
                }
                None => 0,
            }
        } else {
            0
        };

        if remaining == 0 && !self.is_explicit_full_download(file_id) {
            self.cancel_streaming_download(file_id, delay);
        }
        self.publish_diagnostics();
    }

    pub fn keep_streaming_download(&self, file_id: i32) {
        if let Ok(mut timers) = self.pending_cancel_timers.lock() {
            if let Some(flag) = timers.remove(&file_id) {
                flag.store(true, Ordering::SeqCst);
            }
        }
    }

    pub fn cancel_streaming_download(self: &Arc<Self>, file_id: i32, delay: Duration) {
        if self.is_explicit_full_download(file_id) {
            return;
        }
        let has_lease = self
            .streaming_leases
            .lock()
            .ok()
            .and_then(|m| m.get(&file_id).copied())
            .unwrap_or(0)
            > 0;
        if has_lease {
            return;
        }

        let cancel_flag = Arc::new(AtomicBool::new(false));
        if let Ok(mut timers) = self.pending_cancel_timers.lock() {
            if let Some(prev) = timers.insert(file_id, Arc::clone(&cancel_flag)) {
                prev.store(true, Ordering::SeqCst);
            }
        }

        if delay.is_zero() {
            self.cancel_download_file_nowait(file_id, false);
            return;
        }

        let this = Arc::clone(self);
        let flag = Arc::clone(&cancel_flag);
        if let Some(ref handle) = self.tokio_handle {
            handle.spawn(async move {
                tokio::time::sleep(delay).await;
                if flag.load(Ordering::SeqCst) {
                    return;
                }
                if let Ok(mut timers) = this.pending_cancel_timers.lock() {
                    timers.remove(&file_id);
                }
                let active_lease = this
                    .streaming_leases
                    .lock()
                    .ok()
                    .and_then(|m| m.get(&file_id).copied())
                    .unwrap_or(0)
                    > 0;
                if !active_lease && !this.is_explicit_full_download(file_id) {
                    this.cancel_download_file_nowait(file_id, false);
                }
            });
        }
    }

    pub fn is_explicit_full_download(&self, file_id: i32) -> bool {
        self.explicit_full_downloads
            .lock()
            .map(|s| s.contains(&file_id))
            .unwrap_or(false)
    }

    // ── Concurrent Max-2 Download Manager ────────────────────────────────────

    /// Enqueues a full file download capped at 2 concurrent active transfers via `Semaphore(2)`.
    /// Returns the `task_key` that can be passed to `cancel_full_download`.
    pub fn enqueue_full_download(
        self: &Arc<Self>,
        file_id: i32,
        file_name: String,
        dest_path: Option<PathBuf>,
        total_bytes: u64,
    ) -> String {
        let seq = self.next_download_seq.fetch_add(1, Ordering::SeqCst);
        let task_key = format!("dl_{file_id}_{seq}");
        let cancelled = Arc::new(AtomicBool::new(false));
        let cancel_notify = Arc::new(Notify::new());

        if let Ok(mut exp) = self.explicit_full_downloads.lock() {
            exp.insert(file_id);
        }
        self.keep_streaming_download(file_id);

        let initial_task = TdlibDownloadTask {
            task_key: task_key.clone(),
            file_id,
            file_name: file_name.clone(),
            dest_path: dest_path.clone(),
            total_bytes,
            downloaded_bytes: 0,
            progress: 0.0,
            status: TdlibDownloadStatus::Queued,
            error: None,
        };
        if let Ok(mut tasks) = self.download_tasks.lock() {
            tasks.insert(task_key.clone(), initial_task);
        }
        if let Ok(mut cancels) = self.download_cancels.lock() {
            cancels.insert(
                task_key.clone(),
                DownloadCancelHandle {
                    cancelled: Arc::clone(&cancelled),
                    notify: Arc::clone(&cancel_notify),
                    file_id,
                },
            );
        }
        self.publish_download_tasks();

        let this = Arc::clone(self);
        let key_clone = task_key.clone();
        if let Some(ref handle) = self.tokio_handle {
            handle.spawn(async move {
                this.run_managed_download(
                    key_clone,
                    file_id,
                    dest_path,
                    total_bytes,
                    cancelled,
                    cancel_notify,
                )
                .await;
            });
        } else {
            tracing::warn!("No Tokio handle available for enqueue_full_download({file_id})");
        }

        task_key
    }

    pub fn cancel_full_download(&self, task_key: &str) {
        let handle = self
            .download_cancels
            .lock()
            .ok()
            .and_then(|mut m| m.remove(task_key));
        if let Some(h) = handle {
            h.cancelled.store(true, Ordering::SeqCst);
            h.notify.notify_waiters();
            if let Ok(mut exp) = self.explicit_full_downloads.lock() {
                exp.remove(&h.file_id);
            }
            self.cancel_download_file_nowait(h.file_id, false);
        }
        self.update_download_task(task_key, |t| {
            t.status = TdlibDownloadStatus::Cancelled;
        });
    }

    async fn run_managed_download(
        self: Arc<Self>,
        task_key: String,
        file_id: i32,
        dest_path: Option<PathBuf>,
        known_total: u64,
        cancelled: Arc<AtomicBool>,
        cancel_notify: Arc<Notify>,
    ) {
        let permit = tokio::select! {
            p = self.download_semaphore.clone().acquire_owned() => match p {
                Ok(p) => p,
                Err(_) => return,
            },
            _ = cancel_notify.notified() => {
                return;
            }
        };

        if cancelled.load(Ordering::SeqCst) {
            drop(permit);
            return;
        }

        self.update_download_task(&task_key, |t| {
            t.status = TdlibDownloadStatus::Downloading;
        });
        self.optimize_network_for_download(false);

        let mut updates_rx = self.file_updates_tx.subscribe();
        let mut errors_rx = self.file_errors_tx.subscribe();

        if let Err(err) = self.download_file(file_id, 0, 0, 32).await {
            self.finish_download_error(&task_key, file_id, err.to_string());
            drop(permit);
            return;
        }

        // Check immediately if already completed on disk
        if let Some(cached) = self.get_cached_file(file_id) {
            if cached.local.is_downloading_completed && !cached.local.path.is_empty() {
                self.complete_managed_download(
                    &task_key,
                    file_id,
                    &cached,
                    dest_path.as_deref(),
                    known_total,
                )
                .await;
                drop(permit);
                return;
            }
        }

        loop {
            if cancelled.load(Ordering::SeqCst) {
                self.cancel_download_file_nowait(file_id, false);
                break;
            }
            tokio::select! {
                _ = cancel_notify.notified() => {
                    self.cancel_download_file_nowait(file_id, false);
                    break;
                }
                upd = updates_rx.recv() => {
                    if let Ok(file) = upd {
                        if file.id != file_id {
                            continue;
                        }
                        let total = file.effective_size().max(known_total);
                        let downloaded = file.local.downloaded_size;
                        let progress = if total > 0 {
                            (downloaded as f32 / total as f32).clamp(0.0, 1.0)
                        } else {
                            0.0
                        };
                        self.update_download_task(&task_key, |t| {
                            t.total_bytes = total;
                            t.downloaded_bytes = downloaded;
                            t.progress = progress;
                        });
                        if file.local.is_downloading_completed && !file.local.path.is_empty() {
                            self.complete_managed_download(
                                &task_key,
                                file_id,
                                &file,
                                dest_path.as_deref(),
                                total,
                            ).await;
                            break;
                        }
                    }
                }
                err_evt = errors_rx.recv() => {
                    if let Ok((err_file_id, code, msg)) = err_evt {
                        if err_file_id == file_id {
                            self.finish_download_error(
                                &task_key,
                                file_id,
                                format!("TDLib download error ({code}): {msg}"),
                            );
                            break;
                        }
                    }
                }
            }
        }

        if let Ok(mut cancels) = self.download_cancels.lock() {
            cancels.remove(&task_key);
        }
        if let Ok(mut exp) = self.explicit_full_downloads.lock() {
            exp.remove(&file_id);
        }
        drop(permit);
        self.publish_diagnostics();
    }

    async fn complete_managed_download(
        &self,
        task_key: &str,
        file_id: i32,
        file: &TdlibFile,
        dest_path: Option<&Path>,
        known_total: u64,
    ) {
        let total = file.effective_size().max(known_total);
        if let Some(dest) = dest_path {
            if let Some(parent) = dest.parent() {
                let _ = tokio::fs::create_dir_all(parent).await;
            }
            if let Err(err) = tokio::fs::copy(&file.local.path, dest).await {
                self.finish_download_error(
                    task_key,
                    file_id,
                    format!("Failed copying completed download to {}: {err}", dest.display()),
                );
                return;
            }
        }
        self.update_download_task(task_key, |t| {
            t.total_bytes = total;
            t.downloaded_bytes = total;
            t.progress = 1.0;
            t.status = TdlibDownloadStatus::Completed;
            t.error = None;
        });
    }

    fn finish_download_error(&self, task_key: &str, file_id: i32, msg: String) {
        let err = anyhow::anyhow!("{msg}");
        capture_anyhow(&err);
        if let Ok(mut exp) = self.explicit_full_downloads.lock() {
            exp.remove(&file_id);
        }
        self.update_download_task(task_key, |t| {
            t.status = TdlibDownloadStatus::Failed;
            t.error = Some(msg.clone());
        });
    }

    fn update_download_task<F: FnOnce(&mut TdlibDownloadTask)>(&self, task_key: &str, f: F) {
        if let Ok(mut tasks) = self.download_tasks.lock() {
            if let Some(task) = tasks.get_mut(task_key) {
                f(task);
            }
        }
        self.publish_download_tasks();
    }

    fn publish_download_tasks(&self) {
        if let Ok(tasks) = self.download_tasks.lock() {
            let list: Vec<TdlibDownloadTask> = tasks.values().cloned().collect();
            let _ = self.download_tasks_tx.send(list);
        }
        self.publish_diagnostics();
    }

    // ── Non-Blocking Sign Out & Shutdown ─────────────────────────────────────

    /// Logs out of the active Telegram account asynchronously without blocking the UI thread.
    pub fn sign_out(self: &Arc<Self>) {
        record_breadcrumb("tdlib", "sign_out requested", Level::Info, None);
        let Ok(client_id) = self.current_client_id() else {
            return;
        };
        let _ = self.send_raw(client_id, json!({ "@type": "logOut" }));
    }

    /// Sends explicit `close` to TDLib and cleans up the receive pump thread on a background reaper
    /// so the UI thread NEVER blocks waiting on TDLib database flushes.
    pub fn shutdown(&self) {
        self.generation.fetch_add(1, Ordering::SeqCst);

        // Cancel pending streaming & full-download tasks promptly.
        if let Ok(mut timers) = self.pending_cancel_timers.lock() {
            for (_, flag) in timers.drain() {
                flag.store(true, Ordering::SeqCst);
            }
        }
        if let Ok(mut cancels) = self.download_cancels.lock() {
            for (_, handle) in cancels.drain() {
                handle.cancelled.store(true, Ordering::SeqCst);
                handle.notify.notify_waiters();
            }
        }
        if let Ok(mut reqs) = self.pending_requests.lock() {
            reqs.clear();
        }
        if let Ok(mut errs) = self.pending_file_errors.lock() {
            errs.clear();
        }

        let runtime = self.active_runtime.lock().ok().and_then(|mut g| g.take());
        if let Some(mut rt) = runtime {
            let _ = self.send_raw(rt.client_id, json!({ "@type": "close" }));
            let join_handle = rt.pump_thread.take();
            let stop_flag = Arc::clone(&rt.stop_flag);
            let closed_notify = Arc::clone(&rt.closed_notify);

            if let Some(handle) = join_handle {
                if let Some(ref tokio_rt) = self.tokio_handle {
                    tokio_rt.spawn(async move {
                        let _ = tokio::time::timeout(CLOSE_WAIT_TIMEOUT, closed_notify.notified())
                            .await;
                        stop_flag.store(true, Ordering::Release);
                        let _ = tokio::task::spawn_blocking(move || {
                            let _ = handle.join();
                        })
                        .await;
                    });
                } else {
                    let _ = std::thread::Builder::new()
                        .name("krypton-tdlib-reaper".to_string())
                        .spawn(move || {
                            std::thread::sleep(Duration::from_millis(500));
                            stop_flag.store(true, Ordering::Release);
                            let _ = handle.join();
                        });
                }
            }
        }

        if let Ok(mut leases) = self.streaming_leases.lock() {
            leases.clear();
        }
        if let Ok(mut cache) = self.cached_files.write() {
            cache.clear();
        }
        if let Ok(mut rmap) = self.remote_file_ids.write() {
            rmap.clear();
        }

        let next_state = if !self.is_native_loaded()
            && self.native_load_attempted.load(Ordering::SeqCst)
        {
            TdlibAuthState::NativeMissing {
                reason: self
                    .last_error
                    .read()
                    .map(|e| e.clone())
                    .unwrap_or_else(|_| "TDLib DLL missing".to_string()),
            }
        } else {
            TdlibAuthState::Idle
        };
        let _ = self.auth_tx.send(next_state);
        self.publish_diagnostics();
    }

    /// Async graceful shutdown for app exit: sends `close`, waits up to 2.5s for `AuthorizationStateClosed`,
    /// and joins the pump thread on `spawn_blocking`.
    pub async fn shutdown_async(&self) {
        self.generation.fetch_add(1, Ordering::SeqCst);
        let runtime = self.active_runtime.lock().ok().and_then(|mut g| g.take());
        if let Some(mut rt) = runtime {
            let _ = self.send_raw(rt.client_id, json!({ "@type": "close" }));
            let _ = tokio::time::timeout(CLOSE_WAIT_TIMEOUT, rt.closed_notify.notified()).await;
            rt.stop_flag.store(true, Ordering::Release);
            if let Some(handle) = rt.pump_thread.take() {
                let _ = tokio::task::spawn_blocking(move || {
                    let _ = handle.join();
                })
                .await;
            }
        }
        let _ = self.auth_tx.send(TdlibAuthState::Idle);
        self.publish_diagnostics();
    }

    // ── Internal Helpers ─────────────────────────────────────────────────────

    pub fn optimize_network_for_download(&self, force: bool) {
        let Ok(client_id) = self.current_client_id() else {
            return;
        };
        let now_ms = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_millis() as u64)
            .unwrap_or(0);
        let prev = self.last_network_optimize_ms.load(Ordering::SeqCst);
        if !force && now_ms.saturating_sub(prev) < 15_000 {
            return;
        }
        self.last_network_optimize_ms.store(now_ms, Ordering::SeqCst);

        let _ = self.send_raw(
            client_id,
            json!({
                "@type": "setNetworkType",
                "type": { "@type": "networkTypeWiFi" },
            }),
        );
        let bool_opts = [
            ("use_pfs", false),
            ("use_quick_ack", true),
            ("use_storage_optimizer", true),
            ("ignore_background_updates", true),
            ("online", true),
            ("prefer_ipv6", false),
            ("disable_persistent_network_statistics", true),
            ("disable_network_statistics", true),
        ];
        for (name, val) in bool_opts {
            let _ = self.send_raw(
                client_id,
                json!({
                    "@type": "setOption",
                    "name": name,
                    "value": { "@type": "optionValueBoolean", "value": val },
                }),
            );
        }
        let int_opts = [
            ("storage_max_files_size", 50_i64 * 1024 * 1024 * 1024),
            ("storage_max_file_count", 100_000_i64),
            ("storage_immunity_delay", 86_400_i64),
        ];
        for (name, val) in int_opts {
            let _ = self.send_raw(
                client_id,
                json!({
                    "@type": "setOption",
                    "name": name,
                    "value": { "@type": "optionValueInteger", "value": val },
                }),
            );
        }
    }

    pub fn register_channel_username(&self, channel_id: i64, username: &str) {
        let clean = username
            .trim()
            .trim_start_matches('@')
            .trim_start_matches("https://t.me/")
            .trim()
            .to_string();
        if clean.is_empty() {
            return;
        }
        let abs_id = channel_id.abs();
        let bare_id = if abs_id > 1_000_000_000_000 {
            abs_id - 1_000_000_000_000
        } else {
            abs_id
        };
        let full_id = 1_000_000_000_000 + bare_id;
        if let Ok(mut map) = self.channel_usernames.write() {
            for key in [
                channel_id,
                -channel_id,
                bare_id,
                -bare_id,
                full_id,
                -full_id,
            ] {
                map.insert(key, clean.clone());
            }
        }
    }

    pub fn get_registered_channel_username(&self, channel_id: i64) -> Option<String> {
        let map = self.channel_usernames.read().ok()?;
        if let Some(u) = map.get(&channel_id).or_else(|| map.get(&-channel_id)) {
            return Some(u.clone());
        }
        let abs_id = channel_id.abs();
        let bare_id = if abs_id > 1_000_000_000_000 {
            abs_id - 1_000_000_000_000
        } else {
            abs_id
        };
        let full_id = 1_000_000_000_000 + bare_id;
        map.get(&bare_id)
            .or_else(|| map.get(&-bare_id))
            .or_else(|| map.get(&full_id))
            .or_else(|| map.get(&-full_id))
            .cloned()
    }

    fn resolve_effective_chat_id(&self, chat_id: i64) -> i64 {
        let abs_id = chat_id.abs();
        let bare_id = if abs_id > 1_000_000_000_000 {
            abs_id - 1_000_000_000_000
        } else {
            abs_id
        };
        let is_supergroup =
            abs_id > 1_000_000_000_000 || self.get_registered_channel_username(chat_id).is_some();
        if is_supergroup && chat_id > 0 {
            -(1_000_000_000_000 + bare_id)
        } else {
            chat_id
        }
    }

    fn cache_file(&self, file: &TdlibFile, remote_hint: Option<&str>) {
        if let Ok(mut cache) = self.cached_files.write() {
            cache.insert(file.id, file.clone());
        }
        if let Ok(mut rmap) = self.remote_file_ids.write() {
            if !file.remote.id.is_empty() {
                rmap.insert(normalize_remote_file_id(&file.remote.id), file.id);
            }
            if let Some(hint) = remote_hint.filter(|s| !s.is_empty()) {
                rmap.insert(normalize_remote_file_id(hint), file.id);
            }
        }
        self.publish_diagnostics();
    }

    pub fn invalidate_file_cache(&self, file_id: Option<i32>, remote_file_id: Option<&str>) {
        if let Some(fid) = file_id {
            if let Ok(mut cache) = self.cached_files.write() {
                cache.remove(&fid);
            }
            if let Ok(mut rmap) = self.remote_file_ids.write() {
                rmap.retain(|_, v| *v != fid);
            }
        }
        if let Some(rid) = remote_file_id.filter(|s| !s.trim().is_empty()) {
            if let Ok(mut rmap) = self.remote_file_ids.write() {
                rmap.remove(&normalize_remote_file_id(rid));
            }
        }
        self.publish_diagnostics();
    }

    fn parse_and_cache_chat(&self, val: &Value, my_id: i64) -> Option<TdlibChat> {
        let id = val.get("id")?.as_i64()?;
        let title = val
            .get("title")
            .and_then(|v| v.as_str())
            .unwrap_or("Telegram Chat")
            .to_string();
        let chat_type = val
            .get("type")
            .and_then(|t| t.get("@type"))
            .and_then(|v| v.as_str())
            .unwrap_or("unknown")
            .to_string();
        let unread_count = val
            .get("unread_count")
            .and_then(|v| v.as_i64())
            .unwrap_or(0) as i32;
        let is_saved_messages = my_id != 0 && id == my_id;

        let chat = TdlibChat {
            id,
            title: if is_saved_messages {
                "Saved Messages".to_string()
            } else {
                title
            },
            username: self.get_registered_channel_username(id),
            chat_type,
            unread_count,
            is_saved_messages,
        };

        if let Ok(mut cache) = self.resolved_chats_by_id.write() {
            cache.insert(id, chat.clone());
        }
        Some(chat)
    }

    fn extract_media_message(&self, msg: &Value) -> Option<TdlibMediaMessage> {
        let message_id = msg.get("id")?.as_i64()?;
        let chat_id = msg.get("chat_id")?.as_i64()?;
        let date = msg.get("date").and_then(|v| v.as_i64()).unwrap_or(0);
        let content = msg.get("content")?;
        let ctype = content.get("@type").and_then(|v| v.as_str())?;
        let caption = content
            .get("caption")
            .and_then(|c| c.get("text"))
            .and_then(|t| t.as_str())
            .unwrap_or("")
            .to_string();

        let (media_obj, file_obj, default_name) = match ctype {
            "messageVideo" => {
                let video = content.get("video")?;
                (video, video.get("video")?, "video.mp4")
            }
            "messageDocument" => {
                let doc = content.get("document")?;
                (doc, doc.get("document")?, "document")
            }
            "messageAnimation" => {
                let anim = content.get("animation")?;
                (anim, anim.get("animation")?, "animation.mp4")
            }
            "messageAudio" => {
                let audio = content.get("audio")?;
                (audio, audio.get("audio")?, "audio.mp3")
            }
            "messageVideoNote" => {
                let note = content.get("video_note")?;
                (note, note.get("video")?, "video_note.mp4")
            }
            _ => return None,
        };

        let file = TdlibFile::from_td_value(file_obj)?;
        self.cache_file(&file, None);

        let file_name = media_obj
            .get("file_name")
            .and_then(|v| v.as_str())
            .filter(|s| !s.trim().is_empty())
            .unwrap_or(default_name)
            .to_string();
        let mime_type = media_obj
            .get("mime_type")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();
        let duration_secs = media_obj
            .get("duration")
            .and_then(|v| v.as_i64())
            .unwrap_or(0) as i32;
        let width = media_obj.get("width").and_then(|v| v.as_i64()).unwrap_or(0) as i32;
        let height = media_obj
            .get("height")
            .and_then(|v| v.as_i64())
            .unwrap_or(0) as i32;
        let thumb_file_id = media_obj
            .get("thumbnail")
            .and_then(|t| t.get("file"))
            .and_then(|f| f.get("id"))
            .and_then(|v| v.as_i64())
            .map(|id| id as i32);

        Some(TdlibMediaMessage {
            chat_id,
            message_id,
            file_id: file.id,
            remote_file_id: file.remote.id.clone(),
            file_name,
            mime_type,
            file_size: file.effective_size(),
            duration_secs,
            width,
            height,
            caption,
            date,
            thumb_file_id,
        })
    }

    fn publish_diagnostics(&self) {
        let state = self.auth_state();
        let status = match &state {
            TdlibAuthState::Idle => "Idle".to_string(),
            TdlibAuthState::Initializing => "Initializing".to_string(),
            TdlibAuthState::WaitTdlibParameters => "WaitTdlibParameters".to_string(),
            TdlibAuthState::WaitPhoneNumber => "WaitPhoneNumber".to_string(),
            TdlibAuthState::WaitQrCode { .. } => "WaitQrCode".to_string(),
            TdlibAuthState::WaitCode { .. } => "WaitCode".to_string(),
            TdlibAuthState::WaitPassword { .. } => "WaitPassword".to_string(),
            TdlibAuthState::WaitRegistration => "WaitRegistration".to_string(),
            TdlibAuthState::Ready => "Ready".to_string(),
            TdlibAuthState::Closing => "Closing".to_string(),
            TdlibAuthState::Closed => "Closed".to_string(),
            TdlibAuthState::NativeMissing { .. } => "Fallback / Native DLL Missing".to_string(),
            TdlibAuthState::Error { message } => format!("Error: {message}"),
        };

        let native_dll_path = self
            .native_lib
            .lock()
            .ok()
            .and_then(|g| g.as_ref().map(|l| l.loaded_path().to_string()));

        let creds_ok = self.credentials.read().ok().is_some_and(|g| g.is_some());
        let cached_files_count = self.cached_files.read().map(|m| m.len()).unwrap_or(0);
        let resolved_chats_count = self
            .resolved_chats_by_id
            .read()
            .map(|m| m.len())
            .unwrap_or(0);
        let active_leases_count = self
            .streaming_leases
            .lock()
            .map(|m| m.values().filter(|v| **v > 0).count())
            .unwrap_or(0);
        let active_downloads_count = self
            .download_tasks
            .lock()
            .map(|m| {
                m.values()
                    .filter(|t| {
                        matches!(
                            t.status,
                            TdlibDownloadStatus::Queued | TdlibDownloadStatus::Downloading
                        )
                    })
                    .count()
            })
            .unwrap_or(0);

        let snap = TdlibDiagnosticsSnapshot {
            status,
            native_loaded: native_dll_path.is_some(),
            native_dll_path,
            is_ready: matches!(state, TdlibAuthState::Ready),
            session_id: self.active_session_id(),
            credentials_configured: creds_ok,
            cached_files_count,
            resolved_chats_count,
            active_leases_count,
            active_downloads_count,
            last_error: self
                .last_error
                .read()
                .map(|e| e.clone())
                .unwrap_or_default(),
        };
        let _ = self.diag_tx.send(snap);
    }
}

impl Drop for TdlibController {
    fn drop(&mut self) {
        self.shutdown();
    }
}

fn extract_file_from_message_value(msg: &Value) -> Option<TdlibFile> {
    let content = msg.get("content")?;
    let ctype = content.get("@type").and_then(|v| v.as_str())?;
    let file_obj = match ctype {
        "messageVideo" => content.get("video")?.get("video")?,
        "messageDocument" => content.get("document")?.get("document")?,
        "messageAnimation" => content.get("animation")?.get("animation")?,
        "messageAudio" => content.get("audio")?.get("audio")?,
        "messageVideoNote" => content.get("video_note")?.get("video")?,
        _ => return None,
    };
    TdlibFile::from_td_value(file_obj)
}

pub fn normalize_remote_file_id(remote_file_id: &str) -> String {
    remote_file_id
        .trim()
        .replace(' ', "-")
        .replace('+', "-")
        .replace('/', "_")
        .trim_end_matches('=')
        .to_string()
}

// Keep unused imports clean if Instant/AtomicUsize aren't used directly elsewhere
const _KEEP_ALIVE_TYPES: fn() = || {
    let _ = Instant::now();
    let _ = AtomicUsize::new(0);
};
