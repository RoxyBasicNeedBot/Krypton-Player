use std::collections::HashMap;
use std::io::SeekFrom;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU64, Ordering};
use std::sync::{Arc, Mutex, RwLock};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use futures_util::StreamExt;
use krypton_core::telemetry::{record_breadcrumb, Level};
use reqwest::header::{HeaderMap, HeaderName, HeaderValue, RANGE};
use tokio::io::{AsyncBufReadExt, AsyncReadExt, AsyncSeekExt, AsyncWriteExt, BufReader};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{watch, Mutex as AsyncMutex};

use crate::client::TdlibController;
use crate::error::{Result, TdlibError};
use crate::models::{TdlibFile, TdlibStreamSource};

const PREBUFFER_TIMEOUT: Duration = Duration::from_secs(45);
const DOWNLOAD_SLICE_BYTES: u64 = 1_048_576; // 1 MiB
const INITIAL_WINDOW_BYTES: u64 = 2 * 1024 * 1024; // 2 MiB
const READ_IO_BUF_BYTES: usize = 128 * 1024;
const COORDINATOR_POLL_MS: u64 = 35;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ByteRange {
    pub start: u64,
    pub end: u64, // inclusive
}

/// Parses an HTTP `Range: bytes=...` header against a known `total_size`.
pub fn parse_range_header(header: Option<&str>, total_size: Option<u64>) -> std::result::Result<Option<ByteRange>, ()> {
    let Some(raw) = header.map(str::trim).filter(|s| !s.is_empty()) else {
        return Ok(None);
    };
    let Some(spec) = raw
        .strip_prefix("bytes=")
        .or_else(|| raw.strip_prefix("BYTES="))
        .map(str::trim)
    else {
        return Err(());
    };
    if spec.contains(',') {
        // Multi-range not needed by mpv; reject cleanly or handle first range.
        return Err(());
    }
    let Some((left, right)) = spec.split_once('-') else {
        return Err(());
    };
    let left = left.trim();
    let right = right.trim();

    if left.is_empty() {
        // Suffix byte range: `-N`
        let suffix: u64 = right.parse().map_err(|_| ())?;
        let Some(total) = total_size else {
            return Err(());
        };
        if suffix == 0 || total == 0 {
            return Err(());
        }
        let start = total.saturating_sub(suffix);
        return Ok(Some(ByteRange {
            start,
            end: total - 1,
        }));
    }

    let start: u64 = left.parse().map_err(|_| ())?;
    if let Some(total) = total_size {
        if start >= total {
            return Err(());
        }
        let end = if right.is_empty() {
            total - 1
        } else {
            let parsed_end: u64 = right.parse().map_err(|_| ())?;
            if parsed_end < start {
                return Err(());
            }
            parsed_end.min(total - 1)
        };
        Ok(Some(ByteRange { start, end }))
    } else {
        let end = if right.is_empty() {
            u64::MAX - 1
        } else {
            let parsed_end: u64 = right.parse().map_err(|_| ())?;
            if parsed_end < start {
                return Err(());
            }
            parsed_end
        };
        Ok(Some(ByteRange { start, end }))
    }
}

/// Pure coordination planner deciding which TDLib range window should be prioritized across
/// multiple concurrent HTTP readers (e.g. moov atom probe at EOF + sequential playback at 0).
#[derive(Debug, Default)]
pub struct FileStreamCoordinator {
    readers: HashMap<u64, u64>, // reader_id -> current desired byte offset
    last_requested_offset: Option<u64>,
    last_requested_at: Option<Instant>,
}

impl FileStreamCoordinator {
    pub fn register_reader(&mut self, reader_id: u64, offset: u64) {
        self.readers.insert(reader_id, offset);
    }

    pub fn update_reader(&mut self, reader_id: u64, offset: u64) {
        self.readers.insert(reader_id, offset);
    }

    pub fn unregister_reader(&mut self, reader_id: u64) {
        self.readers.remove(&reader_id);
    }

    pub fn active_readers_count(&self) -> usize {
        self.readers.len()
    }

    /// Computes the next `(offset, limit, priority)` window for TDLib without thrashing
    /// the download cursor when multiple readers probe simultaneously.
    pub fn plan_window(
        &mut self,
        requested_offset: u64,
        total_size: u64,
        now: Instant,
    ) -> Option<(u64, u64, i32)> {
        // Align downward cleanly to 64 KiB boundary so prefix cache hits stay cohesive.
        let aligned = requested_offset & !65_535u64;
        let window_size = if requested_offset < INITIAL_WINDOW_BYTES && self.readers.len() <= 1 {
            INITIAL_WINDOW_BYTES
        } else {
            DOWNLOAD_SLICE_BYTES
        };
        let limit = if total_size > 0 {
            window_size.min(total_size.saturating_sub(aligned)).max(1)
        } else {
            window_size
        };

        let same_region = self
            .last_requested_offset
            .is_some_and(|prev| prev.abs_diff(aligned) < 512 * 1024);
        let too_recent = self
            .last_requested_at
            .is_some_and(|ts| now.duration_since(ts) < Duration::from_millis(220));

        if same_region && too_recent {
            return None;
        }

        // Prioritize smaller offsets (headers / sequential cursor) slightly unless EOF probe is active.
        let priority = if self.readers.values().min().copied() == Some(requested_offset) {
            32
        } else {
            28
        };

        self.last_requested_offset = Some(aligned);
        self.last_requested_at = Some(now);
        Some((aligned, limit, priority))
    }
}

#[derive(Clone)]
enum ProxyTarget {
    Tdlib {
        source: TdlibStreamSource,
        active_file_id: Arc<AtomicI32>,
        coordinator: Arc<AsyncMutex<FileStreamCoordinator>>,
        resolve_lock: Arc<AsyncMutex<()>>,
    },
    Remote {
        url: String,
        headers: HashMap<String, String>,
    },
}

#[derive(Clone)]
struct RegisteredStream {
    token: String,
    filename: String,
    target: ProxyTarget,
    cancelled: Arc<AtomicBool>,
}

/// Built-in local HTTP/1.1 Range server bridging `libmpv` to TDLib chunks and authenticated gateway URLs.
pub struct StreamingProxyServer {
    port: u16,
    controller: Arc<TdlibController>,
    http_client: reqwest::Client,
    entries: Arc<RwLock<HashMap<String, RegisteredStream>>>,
    next_token: AtomicU64,
    next_reader_id: AtomicU64,
    shutdown_tx: watch::Sender<bool>,
}

impl StreamingProxyServer {
    /// Starts the async HTTP/1.1 Range server on `127.0.0.1:0` (ephemeral loopback port).
    pub async fn start(controller: Arc<TdlibController>) -> Result<Arc<Self>> {
        let listener = TcpListener::bind("127.0.0.1:0").await?;
        let port = listener.local_addr()?.port();
        let http_client = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(15))
            .timeout(Duration::from_secs(120))
            .build()
            .map_err(TdlibError::Http)?;
        let (shutdown_tx, shutdown_rx) = watch::channel(false);

        let server = Arc::new(Self {
            port,
            controller,
            http_client,
            entries: Arc::new(RwLock::new(HashMap::new())),
            next_token: AtomicU64::new(1),
            next_reader_id: AtomicU64::new(1),
            shutdown_tx,
        });

        let accept_srv = Arc::clone(&server);
        tokio::spawn(async move {
            accept_loop(accept_srv, listener, shutdown_rx).await;
        });

        record_breadcrumb(
            "proxy",
            &format!("Streaming proxy listening on 127.0.0.1:{port}"),
            Level::Info,
            None,
        );
        Ok(server)
    }

    pub fn port(&self) -> u16 {
        self.port
    }

    pub fn base_url(&self) -> String {
        format!("http://127.0.0.1:{}", self.port)
    }

    pub fn should_proxy(&self, raw_url: &str) -> bool {
        let lower = raw_url.trim().to_ascii_lowercase();
        if lower.is_empty() {
            return false;
        }
        if lower.starts_with(&format!("http://127.0.0.1:{}", self.port))
            || lower.starts_with("http://127.0.0.1/")
            || lower.starts_with("http://localhost/")
        {
            return false;
        }
        lower.starts_with("tdlib://")
            || lower.starts_with("http://")
            || lower.starts_with("https://")
    }

    pub fn register_tdlib_stream(&self, source: TdlibStreamSource) -> String {
        let token = self.gen_token();
        let safe_name = sanitize_url_filename(&source.file_name);
        let initial_id = source.file_id.unwrap_or(0);
        let entry = RegisteredStream {
            token: token.clone(),
            filename: safe_name.clone(),
            target: ProxyTarget::Tdlib {
                source,
                active_file_id: Arc::new(AtomicI32::new(initial_id)),
                coordinator: Arc::new(AsyncMutex::new(FileStreamCoordinator::default())),
                resolve_lock: Arc::new(AsyncMutex::new(())),
            },
            cancelled: Arc::new(AtomicBool::new(false)),
        };
        if let Ok(mut map) = self.entries.write() {
            map.insert(token.clone(), entry);
        }
        format!("http://127.0.0.1:{}/stream/{}/{}", self.port, token, urlencoding::encode(&safe_name))
    }

    pub fn register_remote_stream(
        &self,
        url: impl Into<String>,
        headers: HashMap<String, String>,
        filename: Option<&str>,
    ) -> String {
        let raw_url = url.into();
        if !self.should_proxy(&raw_url) {
            return raw_url;
        }
        let token = self.gen_token();
        let fallback_name = raw_url
            .split('/')
            .next_back()
            .and_then(|s| s.split('?').next())
            .filter(|s| !s.is_empty())
            .unwrap_or("stream.mkv");
        let safe_name = sanitize_url_filename(filename.unwrap_or(fallback_name));
        let entry = RegisteredStream {
            token: token.clone(),
            filename: safe_name.clone(),
            target: ProxyTarget::Remote {
                url: raw_url,
                headers,
            },
            cancelled: Arc::new(AtomicBool::new(false)),
        };
        if let Ok(mut map) = self.entries.write() {
            map.insert(token.clone(), entry);
        }
        format!("http://127.0.0.1:{}/stream/{}/{}", self.port, token, urlencoding::encode(&safe_name))
    }

    /// Cancels and releases leases for any registered stream except `keep_url`.
    /// Prevents TDLib download lease accumulation when switching tracks or stopping playback.
    pub fn evict_other_streams(&self, keep_url: Option<&str>) {
        let keep_token = keep_url.and_then(extract_stream_token);
        let removed: Vec<RegisteredStream> = if let Ok(mut map) = self.entries.write() {
            let keys_to_remove: Vec<String> = map
                .keys()
                .filter(|k| keep_token.as_deref() != Some(k.as_str()))
                .cloned()
                .collect();
            keys_to_remove
                .into_iter()
                .filter_map(|k| map.remove(&k))
                .collect()
        } else {
            Vec::new()
        };

        for entry in removed {
            self.cleanup_entry(&entry);
        }
    }

    pub fn unregister_url(&self, local_url: &str) {
        let Some(token) = extract_stream_token(local_url) else {
            return;
        };
        let removed = self
            .entries
            .write()
            .ok()
            .and_then(|mut m| m.remove(&token));
        if let Some(entry) = removed {
            self.cleanup_entry(&entry);
        }
    }

    pub fn clear_all(&self) {
        let all: Vec<RegisteredStream> = if let Ok(mut map) = self.entries.write() {
            map.drain().map(|(_, v)| v).collect()
        } else {
            Vec::new()
        };
        for entry in all {
            self.cleanup_entry(&entry);
        }
    }

    fn cleanup_entry(&self, entry: &RegisteredStream) {
        entry.cancelled.store(true, Ordering::SeqCst);
        if let ProxyTarget::Tdlib { active_file_id, .. } = &entry.target {
            let fid = active_file_id.load(Ordering::SeqCst);
            if fid > 0 {
                self.controller
                    .release_streaming_lease(fid, Duration::from_secs(2));
            }
        }
    }

    pub fn shutdown(&self) {
        self.clear_all();
        let _ = self.shutdown_tx.send(true);
    }

    fn gen_token(&self) -> String {
        let seq = self.next_token.fetch_add(1, Ordering::SeqCst);
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_nanos() as u64)
            .unwrap_or(0);
        format!("{seq:x}{:08x}", (nanos ^ 0xA5A5_5A5A) & 0xFFFF_FFFF)
    }
}

impl Drop for StreamingProxyServer {
    fn drop(&mut self) {
        let _ = self.shutdown_tx.send(true);
    }
}

async fn accept_loop(
    server: Arc<StreamingProxyServer>,
    listener: TcpListener,
    mut shutdown_rx: watch::Receiver<bool>,
) {
    loop {
        tokio::select! {
            _ = shutdown_rx.changed() => {
                if *shutdown_rx.borrow() {
                    break;
                }
            }
            accepted = listener.accept() => {
                let Ok((socket, _addr)) = accepted else {
                    break;
                };
                let srv = Arc::clone(&server);
                tokio::spawn(async move {
                    if let Err(err) = handle_connection(srv, socket).await {
                        tracing::debug!("Proxy client closed/errored: {err}");
                    }
                });
            }
        }
    }
}

async fn handle_connection(server: Arc<StreamingProxyServer>, mut socket: TcpStream) -> Result<()> {
    let (read_half, mut write_half) = socket.split();
    let mut reader = BufReader::new(read_half);

    let mut request_line = String::new();
    let n = reader.read_line(&mut request_line).await?;
    if n == 0 {
        return Ok(());
    }

    let mut parts = request_line.split_whitespace();
    let method = parts.next().unwrap_or("");
    let target_path = parts.next().unwrap_or("");

    let mut range_header: Option<String> = None;
    loop {
        let mut line = String::new();
        let bytes = reader.read_line(&mut line).await?;
        if bytes == 0 || line == "\r\n" || line == "\n" {
            break;
        }
        if let Some((k, v)) = line.split_once(':') {
            if k.trim().eq_ignore_ascii_case("range") {
                range_header = Some(v.trim().to_string());
            }
        }
    }

    let is_head = method.eq_ignore_ascii_case("HEAD");
    if !is_head && !method.eq_ignore_ascii_case("GET") {
        write_simple_response(&mut write_half, "405 Method Not Allowed", "Method Not Allowed").await?;
        return Ok(());
    }

    let Some(token) = extract_stream_token(target_path) else {
        write_simple_response(&mut write_half, "404 Not Found", "Invalid stream path").await?;
        return Ok(());
    };

    let entry = server
        .entries
        .read()
        .ok()
        .and_then(|map| map.get(&token).cloned());

    let Some(entry) = entry else {
        write_simple_response(&mut write_half, "404 Not Found", "Stream token expired").await?;
        return Ok(());
    };

    match &entry.target {
        ProxyTarget::Tdlib {
            source,
            active_file_id,
            coordinator,
            resolve_lock,
        } => {
            serve_tdlib_request(
                &server,
                &entry,
                source,
                active_file_id,
                coordinator,
                resolve_lock,
                range_header.as_deref(),
                is_head,
                &mut write_half,
            )
            .await
        }
        ProxyTarget::Remote { url, headers } => {
            serve_remote_request(
                &server,
                url,
                headers,
                range_header.as_deref(),
                is_head,
                &entry.filename,
                &mut write_half,
            )
            .await
        }
    }
}

#[allow(clippy::too_many_arguments)]
async fn serve_tdlib_request(
    server: &StreamingProxyServer,
    entry: &RegisteredStream,
    source: &TdlibStreamSource,
    active_file_id: &AtomicI32,
    coordinator: &AsyncMutex<FileStreamCoordinator>,
    resolve_lock: &AsyncMutex<()>,
    range_header: Option<&str>,
    is_head: bool,
    write_half: &mut tokio::net::tcp::WriteHalf<'_>,
) -> Result<()> {
    let resolved = resolve_tdlib_source(
        &server.controller,
        source,
        active_file_id,
        resolve_lock,
    )
    .await;

    let file = match resolved {
        Ok(Some(f)) => f,
        Ok(None) | Err(_) => {
            if let Some(ref fb_url) = source.fallback_url {
                return serve_remote_request(
                    server,
                    fb_url,
                    &source.fallback_headers,
                    range_header,
                    is_head,
                    &entry.filename,
                    write_half,
                )
                .await;
            }
            write_simple_response(write_half, "404 Not Found", "TDLib media could not be resolved").await?;
            return Ok(());
        }
    };

    let file_id = file.id;
    let total_size = file.effective_size().max(source.file_size);
    if total_size == 0 {
        if let Some(ref fb_url) = source.fallback_url {
            return serve_remote_request(
                server,
                fb_url,
                &source.fallback_headers,
                range_header,
                is_head,
                &entry.filename,
                write_half,
            )
            .await;
        }
        write_simple_response(write_half, "503 Service Unavailable", "Media size unknown").await?;
        return Ok(());
    }

    let range = match parse_range_header(range_header, Some(total_size)) {
        Ok(Some(r)) => Some(r),
        Ok(None) => None,
        Err(()) => {
            let hdr = format!(
                "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */{total_size}\r\nAccept-Ranges: bytes\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            );
            write_half.write_all(hdr.as_bytes()).await?;
            return Ok(());
        }
    };

    let (start, end, is_partial) = match range {
        Some(r) => (r.start, r.end, true),
        None => (0, total_size - 1, false),
    };
    let content_len = end - start + 1;
    let content_type = guess_mime(source.mime_type.as_deref(), &entry.filename);

    let header = if is_partial {
        format!(
            "HTTP/1.1 206 Partial Content\r\n\
             Content-Type: {content_type}\r\n\
             Accept-Ranges: bytes\r\n\
             Content-Range: bytes {start}-{end}/{total_size}\r\n\
             Content-Length: {content_len}\r\n\
             Connection: close\r\n\r\n"
        )
    } else {
        format!(
            "HTTP/1.1 200 OK\r\n\
             Content-Type: {content_type}\r\n\
             Accept-Ranges: bytes\r\n\
             Content-Length: {content_len}\r\n\
             Connection: close\r\n\r\n"
        )
    };
    write_half.write_all(header.as_bytes()).await?;
    if is_head {
        write_half.flush().await?;
        return Ok(());
    }

    let reader_id = server.next_reader_id.fetch_add(1, Ordering::SeqCst);
    {
        let mut coord = coordinator.lock().await;
        coord.register_reader(reader_id, start);
    }

    let mut updates_rx = server.controller.subscribe_file_updates();
    let mut cursor = start;
    let mut buf = vec![0u8; READ_IO_BUF_BYTES];

    let stream_res: Result<()> = async {
        while cursor <= end {
            if entry.cancelled.load(Ordering::SeqCst) {
                break;
            }
            {
                let mut coord = coordinator.lock().await;
                coord.update_reader(reader_id, cursor);
            }

            let wait_end = (cursor + 65_536 - 1).min(end);
            let local_path = wait_for_bytes_available(
                &server.controller,
                coordinator,
                &entry.cancelled,
                &mut updates_rx,
                file_id,
                cursor,
                wait_end,
                total_size,
            )
            .await?;

            let mut f = tokio::fs::File::open(&local_path).await?;
            let meta_len = f.metadata().await?.len();
            if meta_len <= cursor {
                tokio::time::sleep(Duration::from_millis(COORDINATOR_POLL_MS)).await;
                continue;
            }

            f.seek(SeekFrom::Start(cursor)).await?;
            let max_step = ((end - cursor + 1) as usize).min(buf.len()).min((meta_len - cursor) as usize);
            if max_step == 0 {
                tokio::time::sleep(Duration::from_millis(COORDINATOR_POLL_MS)).await;
                continue;
            }
            let read_n = f.read(&mut buf[..max_step]).await?;
            if read_n == 0 {
                tokio::time::sleep(Duration::from_millis(COORDINATOR_POLL_MS)).await;
                continue;
            }
            write_half.write_all(&buf[..read_n]).await?;
            cursor += read_n as u64;
        }
        write_half.flush().await?;
        Ok(())
    }
    .await;

    {
        let mut coord = coordinator.lock().await;
        coord.unregister_reader(reader_id);
    }

    stream_res
}

async fn resolve_tdlib_source(
    controller: &TdlibController,
    source: &TdlibStreamSource,
    active_file_id: &AtomicI32,
    resolve_lock: &AsyncMutex<()>,
) -> Result<Option<TdlibFile>> {
    let existing_id = active_file_id.load(Ordering::SeqCst);
    if existing_id > 0 {
        if let Some(cached) = controller.get_cached_file(existing_id) {
            return Ok(Some(cached));
        }
        if let Ok(f) = controller.get_file(existing_id).await {
            return Ok(Some(f));
        }
    }

    let _guard = resolve_lock.lock().await;
    let recheck = active_file_id.load(Ordering::SeqCst);
    if recheck > 0 {
        if let Some(cached) = controller.get_cached_file(recheck) {
            return Ok(Some(cached));
        }
    }

    let mut resolved: Option<TdlibFile> = None;
    if let (Some(chat_id), Some(message_id)) = (source.chat_id, source.message_id) {
        if let Ok(Some(f)) = controller
            .resolve_file_from_message(
                chat_id,
                message_id,
                source.channel_username.as_deref(),
                source.file_size,
            )
            .await
        {
            resolved = Some(f);
        }
    }
    if resolved.is_none() && !source.remote_file_id.trim().is_empty() {
        if let Ok(Some(f)) = controller.resolve_remote_file(&source.remote_file_id).await {
            resolved = Some(f);
        }
    }
    if let Some(ref f) = resolved {
        if f.id > 0 {
            let prev = active_file_id.swap(f.id, Ordering::SeqCst);
            if prev == 0 {
                controller.acquire_streaming_lease(f.id);
            }
        }
    }
    Ok(resolved)
}

#[allow(clippy::too_many_arguments)]
async fn wait_for_bytes_available(
    controller: &TdlibController,
    coordinator: &AsyncMutex<FileStreamCoordinator>,
    cancelled: &AtomicBool,
    updates_rx: &mut tokio::sync::broadcast::Receiver<TdlibFile>,
    file_id: i32,
    offset: u64,
    need_end: u64,
    total_size: u64,
) -> Result<PathBuf> {
    let deadline = Instant::now() + PREBUFFER_TIMEOUT;
    let min_bytes_needed = need_end.saturating_sub(offset) + 1;

    loop {
        if cancelled.load(Ordering::SeqCst) {
            return Err(TdlibError::Stream("Stream cancelled".to_string()));
        }

        // 1. Check cached TdlibFile local.path + real physical disk size
        if let Some(file) = controller.get_cached_file(file_id) {
            if !file.local.path.is_empty() {
                let p = PathBuf::from(&file.local.path);
                let disk_len = tokio::fs::metadata(&p).await.map(|m| m.len()).unwrap_or(0);
                if file.local.is_downloading_completed && disk_len > offset {
                    return Ok(p);
                }
                if disk_len > offset {
                    let prefix = controller
                        .get_file_downloaded_prefix_size(file_id, offset)
                        .await
                        .unwrap_or(0);
                    if prefix >= min_bytes_needed && disk_len >= offset + prefix.min(min_bytes_needed) {
                        return Ok(p);
                    }
                }
            }
        }

        if Instant::now() >= deadline {
            return Err(TdlibError::Timeout);
        }

        // 2. Ask coordinator whether to issue downloadFile for this window now
        {
            let mut coord = coordinator.lock().await;
            if let Some((win_offset, win_limit, prio)) =
                coord.plan_window(offset, total_size, Instant::now())
            {
                controller.request_download_range(file_id, win_offset, win_limit, prio);
            }
        }

        // 3. Wait briefly for updateFile or poll timer
        let _ = tokio::time::timeout(Duration::from_millis(COORDINATOR_POLL_MS * 2), async {
            loop {
                match updates_rx.recv().await {
                    Ok(f) if f.id == file_id => break,
                    Ok(_) => continue,
                    Err(_) => break,
                }
            }
        })
        .await;
    }
}

async fn serve_remote_request(
    server: &StreamingProxyServer,
    url: &str,
    headers: &HashMap<String, String>,
    range_header: Option<&str>,
    is_head: bool,
    filename: &str,
    write_half: &mut tokio::net::tcp::WriteHalf<'_>,
) -> Result<()> {
    let mut hmap = HeaderMap::new();
    for (k, v) in headers {
        if let (Ok(name), Ok(val)) = (
            HeaderName::from_bytes(k.as_bytes()),
            HeaderValue::from_str(v),
        ) {
            hmap.insert(name, val);
        }
    }
    if let Some(r) = range_header {
        if let Ok(val) = HeaderValue::from_str(r) {
            hmap.insert(RANGE, val);
        }
    }

    let req = if is_head {
        server.http_client.head(url).headers(hmap)
    } else {
        server.http_client.get(url).headers(hmap)
    };
    let resp = req.send().await?;
    let status = resp.status();
    let status_line = format!(
        "HTTP/1.1 {} {}\r\n",
        status.as_u16(),
        status.canonical_reason().unwrap_or("OK")
    );
    let mut hdr_buf = String::from(&status_line);

    let resp_headers = resp.headers();
    let content_type = resp_headers
        .get("content-type")
        .and_then(|v| v.to_str().ok())
        .map(str::to_string)
        .unwrap_or_else(|| guess_mime(None, filename).to_string());
    hdr_buf.push_str(&format!("Content-Type: {content_type}\r\n"));
    hdr_buf.push_str("Accept-Ranges: bytes\r\n");

    if let Some(cr) = resp_headers.get("content-range").and_then(|v| v.to_str().ok()) {
        hdr_buf.push_str(&format!("Content-Range: {cr}\r\n"));
    }
    if let Some(cl) = resp_headers.get("content-length").and_then(|v| v.to_str().ok()) {
        hdr_buf.push_str(&format!("Content-Length: {cl}\r\n"));
    }
    hdr_buf.push_str("Connection: close\r\n\r\n");
    write_half.write_all(hdr_buf.as_bytes()).await?;

    if is_head {
        write_half.flush().await?;
        return Ok(());
    }

    let mut stream = resp.bytes_stream();
    while let Some(chunk) = stream.next().await {
        let data = chunk?;
        write_half.write_all(&data).await?;
    }
    write_half.flush().await?;
    Ok(())
}

async fn write_simple_response(
    write_half: &mut tokio::net::tcp::WriteHalf<'_>,
    status: &str,
    body: &str,
) -> Result<()> {
    let resp = format!(
        "HTTP/1.1 {status}\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
        body.len()
    );
    write_half.write_all(resp.as_bytes()).await?;
    write_half.flush().await?;
    Ok(())
}

fn extract_stream_token(path_or_url: &str) -> Option<String> {
    let idx = path_or_url.find("/stream/")?;
    let rest = &path_or_url[idx + "/stream/".len()..];
    let token = rest.split(['/', '?', '#']).next().unwrap_or("").trim();
    if token.is_empty() {
        None
    } else {
        Some(token.to_string())
    }
}

fn sanitize_url_filename(name: &str) -> String {
    let leaf = Path::new(name)
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("video.mkv");
    let clean: String = leaf
        .chars()
        .filter(|c| !c.is_control() && *c != '/' && *c != '\\')
        .collect();
    if clean.is_empty() {
        "video.mkv".to_string()
    } else {
        clean
    }
}

fn guess_mime(explicit: Option<&str>, filename: &str) -> &'static str {
    if let Some(m) = explicit {
        let lower = m.trim().to_ascii_lowercase();
        if lower.starts_with("video/") || lower.starts_with("audio/") {
            if lower.contains("mp4") {
                return "video/mp4";
            }
            if lower.contains("matroska") {
                return "video/x-matroska";
            }
            if lower.contains("webm") {
                return "video/webm";
            }
            if lower.contains("mpeg") || lower.contains("mp3") {
                return "audio/mpeg";
            }
        }
    }
    let ext = Path::new(filename)
        .extension()
        .and_then(|e| e.to_str())
        .map(|s| s.to_ascii_lowercase())
        .unwrap_or_default();
    match ext.as_str() {
        "mp4" | "m4v" => "video/mp4",
        "mkv" => "video/x-matroska",
        "webm" => "video/webm",
        "mov" => "video/quicktime",
        "avi" => "video/x-msvideo",
        "ts" | "m2ts" | "mts" => "video/mp2t",
        "mp3" => "audio/mpeg",
        "flac" => "audio/flac",
        "m4a" | "aac" => "audio/mp4",
        "opus" => "audio/opus",
        _ => "application/octet-stream",
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_open_bounded_and_suffix_ranges() {
        assert_eq!(
            parse_range_header(Some("bytes=0-1023"), Some(5000)),
            Ok(Some(ByteRange { start: 0, end: 1023 }))
        );
        assert_eq!(
            parse_range_header(Some("bytes=100-"), Some(5000)),
            Ok(Some(ByteRange { start: 100, end: 4999 }))
        );
        assert_eq!(
            parse_range_header(Some("bytes=-512"), Some(5000)),
            Ok(Some(ByteRange { start: 4488, end: 4999 }))
        );
        assert_eq!(
            parse_range_header(Some("bytes=0-99999"), Some(500)),
            Ok(Some(ByteRange { start: 0, end: 499 }))
        );
        assert!(parse_range_header(Some("bytes=5000-5010"), Some(5000)).is_err());
        assert!(parse_range_header(Some("bytes=200-100"), Some(5000)).is_err());
        assert_eq!(parse_range_header(None, Some(5000)), Ok(None));
    }

    #[test]
    fn coordinator_avoids_thrashing_same_window() {
        let mut coord = FileStreamCoordinator::default();
        coord.register_reader(1, 0);
        let t0 = Instant::now();
        let w1 = coord.plan_window(0, 10_000_000, t0);
        assert_eq!(w1, Some((0, INITIAL_WINDOW_BYTES, 32)));

        // Second request within 220ms near same window is suppressed cleanly
        let w2 = coord.plan_window(32_768, 10_000_000, t0 + Duration::from_millis(50));
        assert!(w2.is_none());

        // Second concurrent reader probing EOF gets planned cleanly without waiting for cooldown
        coord.register_reader(2, 9_900_000);
        let w3 = coord.plan_window(9_900_000, 10_000_000, t0 + Duration::from_millis(50));
        assert!(w3.is_some());
        let (off, lim, prio) = w3.unwrap();
        assert_eq!(off, 9_900_000 & !65_535u64);
        assert!(lim <= 10_000_000 - off);
        assert_eq!(prio, 28);
    }

    #[test]
    fn token_extraction_and_mime_work() {
        assert_eq!(
            extract_stream_token("/stream/abc123/movie.mkv?x=1"),
            Some("abc123".to_string())
        );
        assert_eq!(
            extract_stream_token("http://127.0.0.1:45123/stream/tok9/My%20Video.mp4"),
            Some("tok9".to_string())
        );
        assert_eq!(guess_mime(None, "Anime.mkv"), "video/x-matroska");
        assert_eq!(guess_mime(Some("video/mp4"), "unknown"), "video/mp4");
    }
}
