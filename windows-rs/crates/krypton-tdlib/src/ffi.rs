use std::ffi::{CStr, CString};
use std::os::raw::{c_char, c_int};
use std::path::{Path, PathBuf};

use crate::error::{Result, TdlibError};

#[cfg(windows)]
type PlatformLibrary = libloading::os::windows::Library;
#[cfg(not(windows))]
type PlatformLibrary = libloading::Library;

type TdCreateClientIdFn = unsafe extern "C" fn() -> c_int;
type TdSendFn = unsafe extern "C" fn(c_int, *const c_char);
type TdReceiveFn = unsafe extern "C" fn(f64) -> *const c_char;
type TdExecuteFn = unsafe extern "C" fn(*const c_char) -> *const c_char;

/// Dynamically loaded `tdjson.dll` (`libtdjson.so`) FFI wrapper.
///
/// Field drop order matters: `_tdjson_lib` is dropped before `_dep_libs`.
pub struct TdJsonLibrary {
    create_client_id_fn: TdCreateClientIdFn,
    send_fn: TdSendFn,
    receive_fn: TdReceiveFn,
    execute_fn: TdExecuteFn,
    loaded_path: String,
    _tdjson_lib: PlatformLibrary,
    _dep_libs: Vec<PlatformLibrary>,
}

// TDLib's `td_create_client_id`, `td_send`, `td_receive`, and `td_execute` are thread-safe.
// `td_receive` returns a thread-local buffer which is copied immediately into an owned `String`
// before returning, and only the single background pump thread calls `receive()`.
unsafe impl Send for TdJsonLibrary {}
unsafe impl Sync for TdJsonLibrary {}

impl TdJsonLibrary {
    /// Returns candidate directories where bundled `tdjson.dll` and OpenSSL/zlib dependencies may live.
    pub fn candidate_search_dirs(custom_dir: Option<&Path>) -> Vec<PathBuf> {
        let mut dirs = Vec::new();
        let mut push_unique = |p: PathBuf| {
            if !dirs.contains(&p) {
                dirs.push(p);
            }
        };

        if let Some(custom) = custom_dir {
            push_unique(custom.to_path_buf());
            push_unique(custom.join("tdlib"));
            push_unique(custom.join("resources").join("tdlib"));
        }

        if let Ok(exe_path) = std::env::current_exe() {
            if let Some(exe_dir) = exe_path.parent() {
                push_unique(exe_dir.to_path_buf());
                push_unique(exe_dir.join("tdlib"));
                push_unique(exe_dir.join("resources"));
                push_unique(exe_dir.join("resources").join("tdlib"));
                push_unique(exe_dir.join("resources").join("windows-x64"));
                #[cfg(unix)]
                {
                    push_unique(exe_dir.join("linux-x64"));
                    push_unique(exe_dir.join("lib"));
                    if let Some(parent) = exe_dir.parent() {
                        push_unique(parent.join("lib"));
                    }
                }
                push_unique(exe_dir.join("bin"));
            }
        }

        if let Ok(cwd) = std::env::current_dir() {
            push_unique(cwd.clone());
            push_unique(cwd.join("tdlib"));
            push_unique(cwd.join("resources"));
            push_unique(cwd.join("resources").join("tdlib"));
            push_unique(cwd.join("resources").join("windows-x64"));
            #[cfg(unix)]
            push_unique(cwd.join("resources").join("linux-x64"));
        }

        if let Ok(local_app_data) = std::env::var("LOCALAPPDATA") {
            let trimmed = local_app_data.trim();
            if !trimmed.is_empty() {
                let base = PathBuf::from(trimmed).join("KryptonPlayer");
                push_unique(base.join("tdlib"));
                push_unique(base.join("bin"));
            }
        }

        #[cfg(target_os = "linux")]
        {
            if let Ok(xdg) = std::env::var("XDG_DATA_HOME") {
                if !xdg.trim().is_empty() {
                    push_unique(PathBuf::from(xdg.trim()).join("KryptonPlayer").join("tdlib"));
                }
            } else if let Ok(home) = std::env::var("HOME") {
                if !home.trim().is_empty() {
                    push_unique(
                        PathBuf::from(home.trim())
                            .join(".local")
                            .join("share")
                            .join("KryptonPlayer")
                            .join("tdlib"),
                    );
                }
            }
            push_unique(PathBuf::from("/usr/lib/x86_64-linux-gnu"));
            push_unique(PathBuf::from("/usr/lib64"));
            push_unique(PathBuf::from("/usr/lib"));
            push_unique(PathBuf::from("/app/lib"));
        }

        dirs.into_iter().filter(|d| d.is_dir()).collect()
    }

    /// Loads `tdjson.dll` (and preloads `zlib1.dll`, `libcrypto-3-x64.dll`, `libssl-3-x64.dll` on Windows).
    pub fn load(custom_dir: Option<&Path>) -> Result<Self> {
        let candidates = Self::candidate_search_dirs(custom_dir);

        #[cfg(windows)]
        let (tdjson_lib, dep_libs, loaded_path) = Self::load_windows(&candidates)?;

        #[cfg(not(windows))]
        let (tdjson_lib, dep_libs, loaded_path) = Self::load_unix(&candidates)?;

        let create_client_id_fn = unsafe {
            *tdjson_lib
                .get::<TdCreateClientIdFn>(c"td_create_client_id")
                .map_err(|e| TdlibError::SymbolMissing {
                    symbol: "td_create_client_id",
                    reason: e.to_string(),
                })?
        };
        let send_fn = unsafe {
            *tdjson_lib
                .get::<TdSendFn>(c"td_send")
                .map_err(|e| TdlibError::SymbolMissing {
                    symbol: "td_send",
                    reason: e.to_string(),
                })?
        };
        let receive_fn = unsafe {
            *tdjson_lib
                .get::<TdReceiveFn>(c"td_receive")
                .map_err(|e| TdlibError::SymbolMissing {
                    symbol: "td_receive",
                    reason: e.to_string(),
                })?
        };
        let execute_fn = unsafe {
            *tdjson_lib
                .get::<TdExecuteFn>(c"td_execute")
                .map_err(|e| TdlibError::SymbolMissing {
                    symbol: "td_execute",
                    reason: e.to_string(),
                })?
        };

        let instance = Self {
            create_client_id_fn,
            send_fn,
            receive_fn,
            execute_fn,
            loaded_path,
            _tdjson_lib: tdjson_lib,
            _dep_libs: dep_libs,
        };

        // Keep TDLib internal C++ stdout/stderr noise suppressed cleanly.
        let _ = instance.execute(r#"{"@type":"setLogVerbosityLevel","new_verbosity_level":0}"#);
        Ok(instance)
    }

    #[cfg(windows)]
    fn load_windows(candidates: &[PathBuf]) -> Result<(PlatformLibrary, Vec<PlatformLibrary>, String)> {
        use std::os::windows::ffi::OsStrExt;
        use windows_sys::Win32::System::LibraryLoader::{
            AddDllDirectory, SetDefaultDllDirectories, SetDllDirectoryW,
            LOAD_LIBRARY_SEARCH_DEFAULT_DIRS, LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR,
        };

        let flags = LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_DEFAULT_DIRS;
        let dep_names = ["zlib1.dll", "libcrypto-3-x64.dll", "libssl-3-x64.dll"];

        let tdjson_dir = candidates
            .iter()
            .find(|dir| dir.join("tdjson.dll").is_file())
            .cloned();

        unsafe {
            let _ = SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_DEFAULT_DIRS);
            for dir in candidates {
                if dir.join("tdjson.dll").is_file()
                    || dep_names.iter().any(|dep| dir.join(dep).is_file())
                {
                    let wide: Vec<u16> = dir
                        .as_os_str()
                        .encode_wide()
                        .chain(std::iter::once(0))
                        .collect();
                    let _ = AddDllDirectory(wide.as_ptr());
                }
            }
            if let Some(ref primary) = tdjson_dir {
                let wide: Vec<u16> = primary
                    .as_os_str()
                    .encode_wide()
                    .chain(std::iter::once(0))
                    .collect();
                let _ = SetDllDirectoryW(wide.as_ptr());
            }
        }

        let mut dep_libs = Vec::new();
        for dep_name in dep_names {
            let dep_path = tdjson_dir
                .as_ref()
                .map(|d| d.join(dep_name))
                .filter(|p| p.is_file())
                .or_else(|| {
                    candidates
                        .iter()
                        .map(|d| d.join(dep_name))
                        .find(|p| p.is_file())
                });

            if let Some(path) = dep_path {
                match unsafe { PlatformLibrary::load_with_flags(&path, flags) } {
                    Ok(lib) => dep_libs.push(lib),
                    Err(err) => {
                        tracing::warn!(
                            "Optional TDLib dependency preload failed for {}: {}",
                            path.display(),
                            err
                        );
                    }
                }
            }
        }

        if let Some(dir) = tdjson_dir {
            let dll_path = dir.join("tdjson.dll");
            match unsafe { PlatformLibrary::load_with_flags(&dll_path, flags) } {
                Ok(lib) => {
                    return Ok((lib, dep_libs, dll_path.display().to_string()));
                }
                Err(err) => {
                    tracing::warn!(
                        "Failed loading tdjson.dll with explicit search flags at {}: {}",
                        dll_path.display(),
                        err
                    );
                }
            }
        }

        let lib = unsafe { PlatformLibrary::new("tdjson.dll") }.map_err(|e| {
            TdlibError::NativeLibraryMissing(format!("Unable to load tdjson.dll: {e}"))
        })?;
        Ok((lib, dep_libs, "system:tdjson.dll".to_string()))
    }

    #[cfg(not(windows))]
    fn load_unix(candidates: &[PathBuf]) -> Result<(PlatformLibrary, Vec<PlatformLibrary>, String)> {
        let lib_names = if cfg!(target_os = "macos") {
            ["libtdjson.dylib", "tdjson.dylib"]
        } else {
            ["libtdjson.so", "tdjson.so"]
        };

        for dir in candidates {
            for name in lib_names {
                let candidate = dir.join(name);
                if candidate.is_file() {
                    if let Ok(lib) = unsafe { PlatformLibrary::new(&candidate) } {
                        return Ok((lib, Vec::new(), candidate.display().to_string()));
                    }
                }
            }
        }

        for name in lib_names {
            if let Ok(lib) = unsafe { PlatformLibrary::new(name) } {
                return Ok((lib, Vec::new(), format!("system:{name}")));
            }
        }

        Err(TdlibError::NativeLibraryMissing(
            "tdjson shared library not found in bundled dirs or library path".to_string(),
        ))
    }

    pub fn loaded_path(&self) -> &str {
        &self.loaded_path
    }

    pub fn create_client_id(&self) -> i32 {
        unsafe { (self.create_client_id_fn)() }
    }

    pub fn send(&self, client_id: i32, request_json: &str) -> Result<()> {
        let cstr = CString::new(request_json)
            .map_err(|e| TdlibError::InvalidRequest(e.to_string()))?;
        unsafe {
            (self.send_fn)(client_id, cstr.as_ptr());
        }
        Ok(())
    }

    pub fn receive(&self, timeout_secs: f64) -> Option<String> {
        let ptr = unsafe { (self.receive_fn)(timeout_secs) };
        if ptr.is_null() {
            return None;
        }
        let s = unsafe { CStr::from_ptr(ptr) }.to_string_lossy().into_owned();
        if s.is_empty() {
            None
        } else {
            Some(s)
        }
    }

    pub fn execute(&self, request_json: &str) -> Result<Option<String>> {
        let cstr = CString::new(request_json)
            .map_err(|e| TdlibError::InvalidRequest(e.to_string()))?;
        let ptr = unsafe { (self.execute_fn)(cstr.as_ptr()) };
        if ptr.is_null() {
            return Ok(None);
        }
        let s = unsafe { CStr::from_ptr(ptr) }.to_string_lossy().into_owned();
        if s.is_empty() {
            Ok(None)
        } else {
            Ok(Some(s))
        }
    }
}
