use serde::{Deserialize, Serialize};
use std::io;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::thread::JoinHandle;
use thiserror::Error;

pub const SINGLE_INSTANCE_MUTEX_NAME: &str = r"Local\KryptonPlayerSingleInstance";
pub const IPC_PIPE_NAME: &str = r"\\.\pipe\KryptonPlayerIPC";

#[derive(Debug, Error)]
pub enum IpcError {
    #[error("IPC I/O error: {0}")]
    Io(#[from] io::Error),
    #[error("IPC JSON serialization error: {0}")]
    Json(#[from] serde_json::Error),
    #[error("IPC message exceeded maximum allowed size")]
    MessageTooLarge,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "command", content = "payload", rename_all = "snake_case")]
pub enum IpcCommand {
    OpenPaths(Vec<String>),
    QuitForUpgrade,
    FocusWindow,
}

impl IpcCommand {
    pub fn to_json_line(&self) -> Result<String, serde_json::Error> {
        let mut s = serde_json::to_string(self)?;
        s.push('\n');
        Ok(s)
    }

    pub fn from_json_line(line: &str) -> Result<Self, serde_json::Error> {
        serde_json::from_str(line.trim())
    }
}

pub enum SingleInstanceAcquire {
    Primary(SingleInstanceGuard),
    Secondary,
}

pub struct SingleInstanceGuard {
    #[cfg(windows)]
    handle: windows_sys::Win32::Foundation::HANDLE,
    #[cfg(not(windows))]
    _marker: (),
}

#[cfg(windows)]
unsafe impl Send for SingleInstanceGuard {}
#[cfg(windows)]
unsafe impl Sync for SingleInstanceGuard {}

impl Drop for SingleInstanceGuard {
    fn drop(&mut self) {
        #[cfg(windows)]
        unsafe {
            if !self.handle.is_null() {
                windows_sys::Win32::Foundation::CloseHandle(self.handle);
                self.handle = std::ptr::null_mut();
            }
        }
    }
}

impl SingleInstanceGuard {
    /// Attempts to acquire the default single-instance named mutex (`Local\KryptonPlayerSingleInstance`).
    pub fn acquire() -> Result<SingleInstanceAcquire, IpcError> {
        Self::acquire_named(SINGLE_INSTANCE_MUTEX_NAME)
    }

    /// Attempts to acquire a named single-instance mutex (or checks the Unix IPC socket on Linux/macOS).
    pub fn acquire_named(mutex_name: &str) -> Result<SingleInstanceAcquire, IpcError> {
        #[cfg(windows)]
        {
            use std::os::windows::ffi::OsStrExt;
            use windows_sys::Win32::Foundation::{CloseHandle, GetLastError, ERROR_ALREADY_EXISTS};
            use windows_sys::Win32::System::Threading::CreateMutexW;

            let wide: Vec<u16> = std::ffi::OsStr::new(mutex_name)
                .encode_wide()
                .chain(std::iter::once(0))
                .collect();
            let handle = unsafe { CreateMutexW(std::ptr::null(), 0, wide.as_ptr()) };
            if handle.is_null() {
                return Err(IpcError::Io(io::Error::last_os_error()));
            }
            let last_err = unsafe { GetLastError() };
            if last_err == ERROR_ALREADY_EXISTS {
                unsafe {
                    let _ = CloseHandle(handle);
                }
                return Ok(SingleInstanceAcquire::Secondary);
            }
            Ok(SingleInstanceAcquire::Primary(Self { handle }))
        }

        #[cfg(unix)]
        {
            use std::os::unix::net::UnixStream;
            let sock_path = resolve_unix_socket_path(mutex_name);
            if sock_path.exists() && UnixStream::connect(&sock_path).is_ok() {
                return Ok(SingleInstanceAcquire::Secondary);
            }
            Ok(SingleInstanceAcquire::Primary(Self { _marker: () }))
        }

        #[cfg(all(not(windows), not(unix)))]
        {
            let _ = mutex_name;
            Ok(SingleInstanceAcquire::Primary(Self { _marker: () }))
        }
    }
}

/// Sends an `IpcCommand` as UTF-8 JSON to the active primary instance over `\\.\pipe\KryptonPlayerIPC`.
pub fn send_command(cmd: &IpcCommand) -> Result<(), IpcError> {
    send_command_to_pipe(IPC_PIPE_NAME, cmd)
}

/// Sends an `IpcCommand` as UTF-8 JSON to an explicit named pipe path.
pub fn send_command_to_pipe(pipe_name: &str, cmd: &IpcCommand) -> Result<(), IpcError> {
    let payload = cmd.to_json_line()?;

    #[cfg(windows)]
    {
        use std::os::windows::ffi::OsStrExt;
        use windows_sys::Win32::Foundation::{
            CloseHandle, GetLastError, GENERIC_WRITE, INVALID_HANDLE_VALUE,
        };
        use windows_sys::Win32::Storage::FileSystem::{
            CreateFileW, FlushFileBuffers, WriteFile, FILE_ATTRIBUTE_NORMAL, OPEN_EXISTING,
        };
        use windows_sys::Win32::System::Pipes::WaitNamedPipeW;

        const ERROR_PIPE_BUSY: u32 = 231;

        let wide: Vec<u16> = std::ffi::OsStr::new(pipe_name)
            .encode_wide()
            .chain(std::iter::once(0))
            .collect();

        let mut handle = INVALID_HANDLE_VALUE;
        for attempt in 0..5 {
            handle = unsafe {
                CreateFileW(
                    wide.as_ptr(),
                    GENERIC_WRITE,
                    0,
                    std::ptr::null(),
                    OPEN_EXISTING,
                    FILE_ATTRIBUTE_NORMAL,
                    std::ptr::null_mut(),
                )
            };
            if handle != INVALID_HANDLE_VALUE && !handle.is_null() {
                break;
            }
            let err = unsafe { GetLastError() };
            if err == ERROR_PIPE_BUSY && attempt < 4 {
                unsafe {
                    let _ = WaitNamedPipeW(wide.as_ptr(), 1500);
                }
            } else {
                return Err(IpcError::Io(io::Error::from_raw_os_error(err as i32)));
            }
        }

        if handle == INVALID_HANDLE_VALUE || handle.is_null() {
            return Err(IpcError::Io(io::Error::last_os_error()));
        }

        let bytes = payload.as_bytes();
        let mut total_written = 0usize;
        let write_result = (|| -> io::Result<()> {
            while total_written < bytes.len() {
                let mut written: u32 = 0;
                let ok = unsafe {
                    WriteFile(
                        handle,
                        bytes[total_written..].as_ptr(),
                        (bytes.len() - total_written) as u32,
                        &mut written,
                        std::ptr::null_mut(),
                    )
                };
                if ok == 0 {
                    return Err(io::Error::last_os_error());
                }
                if written == 0 {
                    break;
                }
                total_written += written as usize;
            }
            unsafe {
                let _ = FlushFileBuffers(handle);
            }
            Ok(())
        })();

        unsafe {
            let _ = CloseHandle(handle);
        }

        write_result?;
        Ok(())
    }

    #[cfg(unix)]
    {
        use std::io::Write;
        use std::os::unix::net::UnixStream;
        use std::time::Duration;

        let sock_path = resolve_unix_socket_path(pipe_name);
        let mut stream = UnixStream::connect(&sock_path)?;
        let _ = stream.set_write_timeout(Some(Duration::from_secs(2)));
        stream.write_all(payload.as_bytes())?;
        stream.flush()?;
        Ok(())
    }

    #[cfg(all(not(windows), not(unix)))]
    {
        let _ = (pipe_name, payload);
        Ok(())
    }
}

/// Handle controlling the background Win32 Named Pipe listener thread.
pub struct IpcServerHandle {
    pipe_name: String,
    running: Arc<AtomicBool>,
    join_handle: Option<JoinHandle<()>>,
}

impl IpcServerHandle {
    pub fn stop(&mut self) {
        if !self.running.swap(false, Ordering::SeqCst) {
            return;
        }
        if let Some(handle) = self.join_handle.take() {
            #[cfg(windows)]
            {
                for _ in 0..25 {
                    wake_pipe_server(&self.pipe_name);
                    if handle.is_finished() {
                        break;
                    }
                    std::thread::sleep(std::time::Duration::from_millis(10));
                }
            }
            #[cfg(unix)]
            {
                let sock_path = resolve_unix_socket_path(&self.pipe_name);
                let _ = std::os::unix::net::UnixStream::connect(&sock_path);
            }
            #[cfg(all(not(windows), not(unix)))]
            let _ = &self.pipe_name;

            let _ = handle.join();
        }
    }
}

impl Drop for IpcServerHandle {
    fn drop(&mut self) {
        self.stop();
    }
}

/// Starts the background Named Pipe IPC listener on `\\.\pipe\KryptonPlayerIPC`.
pub fn start_ipc_server<F>(on_command: F) -> Result<IpcServerHandle, IpcError>
where
    F: Fn(IpcCommand) + Send + Sync + 'static,
{
    start_ipc_server_on(IPC_PIPE_NAME, on_command)
}

/// Starts a background Named Pipe IPC listener on an explicit pipe name.
pub fn start_ipc_server_on<F>(pipe_name: &str, on_command: F) -> Result<IpcServerHandle, IpcError>
where
    F: Fn(IpcCommand) + Send + Sync + 'static,
{
    let running = Arc::new(AtomicBool::new(true));
    let thread_running = Arc::clone(&running);
    let owned_pipe = pipe_name.to_string();
    let thread_pipe = owned_pipe.clone();

    #[cfg(unix)]
    let unix_listener = {
        use std::os::unix::fs::PermissionsExt;
        use std::os::unix::net::{UnixListener, UnixStream};

        let sock_path = resolve_unix_socket_path(pipe_name);
        if let Some(parent) = sock_path.parent() {
            let _ = std::fs::create_dir_all(parent);
        }
        if sock_path.exists() {
            if UnixStream::connect(&sock_path).is_ok() {
                return Err(IpcError::Io(io::Error::new(
                    io::ErrorKind::AddrInUse,
                    "IPC socket is already active",
                )));
            }
            let _ = std::fs::remove_file(&sock_path);
        }
        let listener = UnixListener::bind(&sock_path)?;
        let _ = std::fs::set_permissions(&sock_path, std::fs::Permissions::from_mode(0o600));
        (listener, sock_path)
    };

    let join_handle = std::thread::Builder::new()
        .name("krypton-ipc-server".to_string())
        .spawn(move || {
            #[cfg(windows)]
            run_windows_pipe_loop(&thread_pipe, &thread_running, on_command);
            #[cfg(unix)]
            {
                let _ = &thread_pipe;
                run_unix_socket_loop(unix_listener.0, unix_listener.1, &thread_running, on_command);
            }
            #[cfg(all(not(windows), not(unix)))]
            let _ = (thread_pipe, thread_running, on_command);
        })?;

    Ok(IpcServerHandle {
        pipe_name: owned_pipe,
        running,
        join_handle: Some(join_handle),
    })
}

#[cfg(windows)]
fn wake_pipe_server(pipe_name: &str) {
    use std::os::windows::ffi::OsStrExt;
    use windows_sys::Win32::Foundation::{CloseHandle, GENERIC_WRITE, INVALID_HANDLE_VALUE};
    use windows_sys::Win32::Storage::FileSystem::{
        CreateFileW, FILE_ATTRIBUTE_NORMAL, OPEN_EXISTING,
    };

    let wide: Vec<u16> = std::ffi::OsStr::new(pipe_name)
        .encode_wide()
        .chain(std::iter::once(0))
        .collect();
    let handle = unsafe {
        CreateFileW(
            wide.as_ptr(),
            GENERIC_WRITE,
            0,
            std::ptr::null(),
            OPEN_EXISTING,
            FILE_ATTRIBUTE_NORMAL,
            std::ptr::null_mut(),
        )
    };
    if handle != INVALID_HANDLE_VALUE && !handle.is_null() {
        unsafe {
            let _ = CloseHandle(handle);
        }
    }
}

#[cfg(windows)]
fn run_windows_pipe_loop<F>(pipe_name: &str, running: &AtomicBool, on_command: F)
where
    F: Fn(IpcCommand) + Send + Sync + 'static,
{
    use std::os::windows::ffi::OsStrExt;
    use windows_sys::Win32::Foundation::{CloseHandle, GetLastError, INVALID_HANDLE_VALUE};
    use windows_sys::Win32::Storage::FileSystem::ReadFile;
    use windows_sys::Win32::System::Pipes::{
        ConnectNamedPipe, CreateNamedPipeW, DisconnectNamedPipe,
    };

    const PIPE_ACCESS_INBOUND: u32 = 0x0000_0001;
    const PIPE_TYPE_BYTE: u32 = 0x0000_0000;
    const PIPE_READMODE_BYTE: u32 = 0x0000_0000;
    const PIPE_WAIT: u32 = 0x0000_0000;
    const PIPE_UNLIMITED_INSTANCES: u32 = 255;
    const ERROR_PIPE_CONNECTED: u32 = 535;
    const ERROR_NO_DATA: u32 = 232;
    const MAX_FRAME_BYTES: usize = 1_048_576;

    let wide: Vec<u16> = std::ffi::OsStr::new(pipe_name)
        .encode_wide()
        .chain(std::iter::once(0))
        .collect();

    while running.load(Ordering::SeqCst) {
        let pipe = unsafe {
            CreateNamedPipeW(
                wide.as_ptr(),
                PIPE_ACCESS_INBOUND,
                PIPE_TYPE_BYTE | PIPE_READMODE_BYTE | PIPE_WAIT,
                PIPE_UNLIMITED_INSTANCES,
                65_536,
                65_536,
                50,
                std::ptr::null(),
            )
        };
        if pipe == INVALID_HANDLE_VALUE || pipe.is_null() {
            tracing::warn!(
                target: "krypton::ipc",
                "CreateNamedPipeW failed: {}",
                io::Error::last_os_error()
            );
            std::thread::sleep(std::time::Duration::from_millis(100));
            continue;
        }

        let connected = unsafe { ConnectNamedPipe(pipe, std::ptr::null_mut()) };
        let conn_err = unsafe { GetLastError() };
        let is_connected =
            connected != 0 || conn_err == ERROR_PIPE_CONNECTED || conn_err == ERROR_NO_DATA;

        if !running.load(Ordering::SeqCst) {
            unsafe {
                let _ = DisconnectNamedPipe(pipe);
                let _ = CloseHandle(pipe);
            }
            break;
        }

        if is_connected {
            let mut buffer = Vec::with_capacity(4096);
            let mut chunk = [0u8; 4096];
            loop {
                let mut read: u32 = 0;
                let ok = unsafe {
                    ReadFile(
                        pipe,
                        chunk.as_mut_ptr(),
                        chunk.len() as u32,
                        &mut read,
                        std::ptr::null_mut(),
                    )
                };
                if ok == 0 || read == 0 {
                    break;
                }
                if buffer.len() + (read as usize) > MAX_FRAME_BYTES {
                    tracing::warn!(target: "krypton::ipc", "Dropping oversized IPC frame");
                    buffer.clear();
                    break;
                }
                buffer.extend_from_slice(&chunk[..read as usize]);
            }

            if !buffer.is_empty() {
                let text = String::from_utf8_lossy(&buffer);
                for line in text.lines() {
                    let trimmed = line.trim();
                    if trimmed.is_empty() {
                        continue;
                    }
                    match IpcCommand::from_json_line(trimmed) {
                        Ok(cmd) => on_command(cmd),
                        Err(err) => {
                            tracing::warn!(target: "krypton::ipc", "Invalid IPC command JSON: {err}");
                        }
                    }
                }
            }
        }

        unsafe {
            let _ = DisconnectNamedPipe(pipe);
            let _ = CloseHandle(pipe);
        }
    }
}

#[cfg(unix)]
fn resolve_unix_socket_path(name: &str) -> std::path::PathBuf {
    use std::path::PathBuf;

    if name.starts_with('/') {
        return PathBuf::from(name);
    }

    let base_dir = std::env::var_os("XDG_RUNTIME_DIR")
        .filter(|v| !v.is_empty())
        .map(PathBuf::from)
        .filter(|p| p.is_absolute() && p.is_dir())
        .unwrap_or_else(std::env::temp_dir);

    if name == IPC_PIPE_NAME || name == SINGLE_INSTANCE_MUTEX_NAME {
        let user_raw = std::env::var("USER")
            .or_else(|_| std::env::var("LOGNAME"))
            .unwrap_or_else(|_| "user".to_string());
        let user_clean: String = user_raw
            .chars()
            .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
            .take(24)
            .collect();
        let user_tag = if user_clean.is_empty() {
            "user"
        } else {
            user_clean.as_str()
        };
        return base_dir.join(format!("krypton-player-{user_tag}.sock"));
    }

    let cleaned: String = name
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
        .collect();
    let suffix = if cleaned.len() > 32 {
        &cleaned[cleaned.len() - 32..]
    } else if cleaned.is_empty() {
        "ipc"
    } else {
        cleaned.as_str()
    };
    base_dir.join(format!("krypton-{suffix}.sock"))
}

#[cfg(unix)]
fn run_unix_socket_loop<F>(
    listener: std::os::unix::net::UnixListener,
    sock_path: std::path::PathBuf,
    running: &AtomicBool,
    on_command: F,
) where
    F: Fn(IpcCommand) + Send + Sync + 'static,
{
    use std::io::Read;
    use std::time::Duration;

    const MAX_FRAME_BYTES: usize = 1_048_576;

    for stream_res in listener.incoming() {
        if !running.load(Ordering::SeqCst) {
            break;
        }
        let Ok(mut stream) = stream_res else {
            if !running.load(Ordering::SeqCst) {
                break;
            }
            continue;
        };
        let _ = stream.set_read_timeout(Some(Duration::from_secs(2)));
        let mut buf = Vec::new();
        if stream
            .take((MAX_FRAME_BYTES + 1) as u64)
            .read_to_end(&mut buf)
            .is_err()
        {
            continue;
        }
        if buf.is_empty() || buf.len() > MAX_FRAME_BYTES {
            continue;
        }
        if let Ok(text) = std::str::from_utf8(&buf) {
            for line in text.lines() {
                let trimmed = line.trim();
                if trimmed.is_empty() {
                    continue;
                }
                if let Ok(cmd) = IpcCommand::from_json_line(trimmed) {
                    on_command(cmd);
                }
            }
        }
    }

    let _ = std::fs::remove_file(&sock_path);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ipc_command_json_roundtrip() {
        let open_cmd = IpcCommand::OpenPaths(vec![
            r"C:\Videos\episode_01.mkv".to_string(),
            r"C:\Videos\episode_01.ass".to_string(),
        ]);
        let line = open_cmd.to_json_line().unwrap();
        assert_eq!(IpcCommand::from_json_line(&line).unwrap(), open_cmd);

        let quit_cmd = IpcCommand::QuitForUpgrade;
        let quit_line = quit_cmd.to_json_line().unwrap();
        assert_eq!(IpcCommand::from_json_line(&quit_line).unwrap(), quit_cmd);

        let focus_cmd = IpcCommand::FocusWindow;
        let focus_line = focus_cmd.to_json_line().unwrap();
        assert_eq!(IpcCommand::from_json_line(&focus_line).unwrap(), focus_cmd);
    }

    #[test]
    fn single_instance_guard_acquires_cleanly() {
        let res = SingleInstanceGuard::acquire_named(r"Local\KryptonPlayerTestMutex_Unit")
            .expect("mutex acquire");
        match res {
            SingleInstanceAcquire::Primary(_guard) => {}
            SingleInstanceAcquire::Secondary => panic!("expected primary test mutex owner"),
        }
    }
}
