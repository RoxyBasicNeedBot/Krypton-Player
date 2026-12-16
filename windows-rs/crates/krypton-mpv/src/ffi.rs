use std::collections::HashSet;
use std::ffi::{c_char, c_int, c_void, CStr, CString};
use std::path::{Path, PathBuf};
use std::ptr;
use std::sync::Arc;

use libloading::Library;
use thiserror::Error;
use tracing::{debug, info};

// -----------------------------------------------------------------------------
// libmpv C ABI Constants (client.h / render.h / render_gl.h)
// -----------------------------------------------------------------------------

pub const MPV_FORMAT_NONE: c_int = 0;
pub const MPV_FORMAT_STRING: c_int = 1;
pub const MPV_FORMAT_OSD_STRING: c_int = 2;
pub const MPV_FORMAT_FLAG: c_int = 3;
pub const MPV_FORMAT_INT64: c_int = 4;
pub const MPV_FORMAT_DOUBLE: c_int = 5;
pub const MPV_FORMAT_NODE: c_int = 6;

pub const MPV_EVENT_NONE: c_int = 0;
pub const MPV_EVENT_SHUTDOWN: c_int = 1;
pub const MPV_EVENT_LOG_MESSAGE: c_int = 2;
pub const MPV_EVENT_GET_PROPERTY_REPLY: c_int = 3;
pub const MPV_EVENT_SET_PROPERTY_REPLY: c_int = 4;
pub const MPV_EVENT_COMMAND_REPLY: c_int = 5;
pub const MPV_EVENT_START_FILE: c_int = 6;
pub const MPV_EVENT_END_FILE: c_int = 7;
pub const MPV_EVENT_FILE_LOADED: c_int = 8;
pub const MPV_EVENT_VIDEO_RECONFIG: c_int = 17;
pub const MPV_EVENT_AUDIO_RECONFIG: c_int = 18;
pub const MPV_EVENT_SEEK: c_int = 20;
pub const MPV_EVENT_PLAYBACK_RESTART: c_int = 21;
pub const MPV_EVENT_PROPERTY_CHANGE: c_int = 22;
pub const MPV_EVENT_QUEUE_OVERFLOW: c_int = 24;

pub const MPV_END_FILE_REASON_EOF: c_int = 0;
pub const MPV_END_FILE_REASON_STOP: c_int = 2;
pub const MPV_END_FILE_REASON_QUIT: c_int = 3;
pub const MPV_END_FILE_REASON_ERROR: c_int = 4;
pub const MPV_END_FILE_REASON_REDIRECT: c_int = 5;

pub const MPV_RENDER_PARAM_INVALID: c_int = 0;
pub const MPV_RENDER_PARAM_API_TYPE: c_int = 1;
pub const MPV_RENDER_PARAM_OPENGL_INIT_PARAMS: c_int = 2;
pub const MPV_RENDER_PARAM_OPENGL_FBO: c_int = 3;
pub const MPV_RENDER_PARAM_FLIP_Y: c_int = 4;
pub const MPV_RENDER_PARAM_ADVANCED_CONTROL: c_int = 10;
pub const MPV_RENDER_PARAM_NEXT_FRAME_INFO: c_int = 11;
pub const MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME: c_int = 12;
pub const MPV_RENDER_PARAM_SKIP_RENDERING: c_int = 13;
pub const MPV_RENDER_PARAM_SW_SIZE: c_int = 17;
pub const MPV_RENDER_PARAM_SW_FORMAT: c_int = 18;
pub const MPV_RENDER_PARAM_SW_STRIDE: c_int = 19;
pub const MPV_RENDER_PARAM_SW_POINTER: c_int = 20;

pub const MPV_RENDER_UPDATE_FRAME: u64 = 1;

pub const MPV_ERROR_SUCCESS: c_int = 0;
pub const MPV_ERROR_INVALID_PARAMETER: c_int = -4;
pub const MPV_ERROR_PROPERTY_NOT_FOUND: c_int = -8;
pub const MPV_ERROR_PROPERTY_UNAVAILABLE: c_int = -10;

pub const MPV_RENDER_API_TYPE_OPENGL: &CStr = c"opengl";
pub const MPV_RENDER_API_TYPE_SW: &CStr = c"sw";
pub const MPV_SW_FORMAT_BGRA: &CStr = c"bgra";

// -----------------------------------------------------------------------------
// Opaque Handles & #[repr(C)] ABI Structs
// -----------------------------------------------------------------------------

#[repr(C)]
pub struct MpvHandle {
    _private: [u8; 0],
}

#[repr(C)]
pub struct MpvRenderContext {
    _private: [u8; 0],
}

#[repr(C)]
#[derive(Debug, Copy, Clone)]
pub struct MpvEvent {
    pub event_id: c_int,
    pub error: c_int,
    pub reply_userdata: u64,
    pub data: *mut c_void,
}

#[repr(C)]
#[derive(Debug, Copy, Clone)]
pub struct MpvEventProperty {
    pub name: *const c_char,
    pub format: c_int,
    pub data: *mut c_void,
}

#[repr(C)]
#[derive(Debug, Copy, Clone)]
pub struct MpvEventLogMessage {
    pub prefix: *const c_char,
    pub level: *const c_char,
    pub text: *const c_char,
    pub log_level: c_int,
}

#[repr(C)]
#[derive(Debug, Copy, Clone)]
pub struct MpvEventEndFile {
    pub reason: c_int,
    pub error: c_int,
    pub playlist_entry_id: i64,
    pub playlist_insert_id: i64,
    pub playlist_insert_num_entries: c_int,
}

#[repr(C)]
#[derive(Debug, Copy, Clone)]
pub struct MpvRenderParam {
    pub param_type: c_int,
    pub data: *mut c_void,
}

impl MpvRenderParam {
    #[inline]
    pub const fn invalid() -> Self {
        Self {
            param_type: MPV_RENDER_PARAM_INVALID,
            data: ptr::null_mut(),
        }
    }
}

pub type MpvRenderUpdateFn = unsafe extern "C" fn(ctx: *mut c_void);
pub type MpvOpenGlGetProcAddressFn =
    unsafe extern "C" fn(ctx: *mut c_void, name: *const c_char) -> *mut c_void;

#[repr(C)]
#[derive(Debug, Copy, Clone)]
pub struct MpvOpenGlInitParams {
    pub get_proc_address: Option<MpvOpenGlGetProcAddressFn>,
    pub get_proc_address_ctx: *mut c_void,
    pub extra_exts: *const c_char,
}

#[repr(C)]
#[derive(Debug, Copy, Clone)]
pub struct MpvOpenGlFbo {
    pub fbo: c_int,
    pub w: c_int,
    pub h: c_int,
    pub internal_format: c_int,
}

// -----------------------------------------------------------------------------
// Function Pointer Types
// -----------------------------------------------------------------------------

pub type MpvCreateFn = unsafe extern "C" fn() -> *mut MpvHandle;
pub type MpvInitializeFn = unsafe extern "C" fn(ctx: *mut MpvHandle) -> c_int;
pub type MpvDestroyFn = unsafe extern "C" fn(ctx: *mut MpvHandle);
pub type MpvTerminateDestroyFn = unsafe extern "C" fn(ctx: *mut MpvHandle);
pub type MpvSetOptionStringFn =
    unsafe extern "C" fn(ctx: *mut MpvHandle, name: *const c_char, data: *const c_char) -> c_int;
pub type MpvCommandFn =
    unsafe extern "C" fn(ctx: *mut MpvHandle, args: *const *const c_char) -> c_int;
pub type MpvCommandAsyncFn = unsafe extern "C" fn(
    ctx: *mut MpvHandle,
    reply_userdata: u64,
    args: *const *const c_char,
) -> c_int;
pub type MpvSetPropertyFn = unsafe extern "C" fn(
    ctx: *mut MpvHandle,
    name: *const c_char,
    format: c_int,
    data: *mut c_void,
) -> c_int;
pub type MpvSetPropertyAsyncFn = unsafe extern "C" fn(
    ctx: *mut MpvHandle,
    reply_userdata: u64,
    name: *const c_char,
    format: c_int,
    data: *mut c_void,
) -> c_int;
pub type MpvSetPropertyStringFn =
    unsafe extern "C" fn(ctx: *mut MpvHandle, name: *const c_char, data: *const c_char) -> c_int;
pub type MpvGetPropertyFn = unsafe extern "C" fn(
    ctx: *mut MpvHandle,
    name: *const c_char,
    format: c_int,
    data: *mut c_void,
) -> c_int;
pub type MpvGetPropertyStringFn =
    unsafe extern "C" fn(ctx: *mut MpvHandle, name: *const c_char) -> *mut c_char;
pub type MpvFreeFn = unsafe extern "C" fn(data: *mut c_void);
pub type MpvObservePropertyFn = unsafe extern "C" fn(
    mpv: *mut MpvHandle,
    reply_userdata: u64,
    name: *const c_char,
    format: c_int,
) -> c_int;
pub type MpvWaitEventFn = unsafe extern "C" fn(ctx: *mut MpvHandle, timeout: f64) -> *mut MpvEvent;
pub type MpvWakeupFn = unsafe extern "C" fn(ctx: *mut MpvHandle);
pub type MpvErrorStringFn = unsafe extern "C" fn(error: c_int) -> *const c_char;
pub type MpvRequestLogMessagesFn =
    unsafe extern "C" fn(ctx: *mut MpvHandle, min_level: *const c_char) -> c_int;

pub type MpvRenderContextCreateFn = unsafe extern "C" fn(
    res: *mut *mut MpvRenderContext,
    mpv: *mut MpvHandle,
    params: *mut MpvRenderParam,
) -> c_int;
pub type MpvRenderContextSetUpdateCallbackFn = unsafe extern "C" fn(
    ctx: *mut MpvRenderContext,
    callback: Option<MpvRenderUpdateFn>,
    callback_ctx: *mut c_void,
);
pub type MpvRenderContextUpdateFn = unsafe extern "C" fn(ctx: *mut MpvRenderContext) -> u64;
pub type MpvRenderContextRenderFn =
    unsafe extern "C" fn(ctx: *mut MpvRenderContext, params: *mut MpvRenderParam) -> c_int;
pub type MpvRenderContextReportSwapFn = unsafe extern "C" fn(ctx: *mut MpvRenderContext);
pub type MpvRenderContextFreeFn = unsafe extern "C" fn(ctx: *mut MpvRenderContext);

// -----------------------------------------------------------------------------
// Errors
// -----------------------------------------------------------------------------

#[derive(Debug, Error)]
pub enum MpvFfiError {
    #[error("Failed to load libmpv dynamic library ({searched}): {details}")]
    LibraryNotFound { searched: String, details: String },

    #[error("Failed to resolve libmpv symbol `{symbol}`: {source}")]
    SymbolLookup {
        symbol: &'static str,
        #[source]
        source: libloading::Error,
    },

    #[error("String argument contains interior NUL byte: {0}")]
    InvalidCString(#[from] std::ffi::NulError),

    #[error("libmpv returned error ({code}): {message}")]
    MpvApi { code: c_int, message: String },

    #[error("Null handle encountered during `{0}`")]
    NullHandle(&'static str),
}

// -----------------------------------------------------------------------------
// Dynamic Library Binding Holder
// -----------------------------------------------------------------------------

/// Dynamically loaded `libmpv-2.dll` / `mpv-2.dll` API table.
///
/// Field drop order matters: `_library` is declared LAST so all function pointers
/// remain valid until every reference to `MpvApi` has been dropped.
pub struct MpvApi {
    pub mpv_create: MpvCreateFn,
    pub mpv_initialize: MpvInitializeFn,
    pub mpv_destroy: MpvDestroyFn,
    pub mpv_terminate_destroy: MpvTerminateDestroyFn,
    pub mpv_set_option_string: MpvSetOptionStringFn,
    pub mpv_command: MpvCommandFn,
    pub mpv_command_async: MpvCommandAsyncFn,
    pub mpv_set_property: MpvSetPropertyFn,
    pub mpv_set_property_async: MpvSetPropertyAsyncFn,
    pub mpv_set_property_string: MpvSetPropertyStringFn,
    pub mpv_get_property: MpvGetPropertyFn,
    pub mpv_get_property_string: MpvGetPropertyStringFn,
    pub mpv_free: MpvFreeFn,
    pub mpv_observe_property: MpvObservePropertyFn,
    pub mpv_wait_event: MpvWaitEventFn,
    pub mpv_wakeup: MpvWakeupFn,
    pub mpv_error_string: MpvErrorStringFn,
    pub mpv_request_log_messages: Option<MpvRequestLogMessagesFn>,

    pub mpv_render_context_create: MpvRenderContextCreateFn,
    pub mpv_render_context_set_update_callback: MpvRenderContextSetUpdateCallbackFn,
    pub mpv_render_context_update: MpvRenderContextUpdateFn,
    pub mpv_render_context_render: MpvRenderContextRenderFn,
    pub mpv_render_context_report_swap: Option<MpvRenderContextReportSwapFn>,
    pub mpv_render_context_free: MpvRenderContextFreeFn,

    loaded_path: PathBuf,
    _library: Library,
}

// Safety: `libloading::Library` and `extern "C" fn` pointers are thread-safe to share;
// individual libmpv handle calls follow libmpv's thread-safety rules in `engine.rs`.
unsafe impl Send for MpvApi {}
unsafe impl Sync for MpvApi {}

struct MpvFreeGuard<'a> {
    api: &'a MpvApi,
    ptr: *mut c_void,
}

impl Drop for MpvFreeGuard<'_> {
    fn drop(&mut self) {
        if !self.ptr.is_null() {
            unsafe { (self.api.mpv_free)(self.ptr) };
        }
    }
}

impl MpvApi {
    pub fn candidate_library_names() -> &'static [&'static str] {
        #[cfg(windows)]
        {
            &["libmpv-2.dll", "mpv-2.dll", "mpv-1.dll"]
        }
        #[cfg(target_os = "macos")]
        {
            &["libmpv.2.dylib", "libmpv.dylib"]
        }
        #[cfg(all(not(windows), not(target_os = "macos")))]
        {
            &["libmpv.so.2", "libmpv.so"]
        }
    }

    /// Loads `libmpv-2.dll` (`mpv-2.dll` fallback) from default exe/cwd/system locations.
    pub fn load_default() -> Result<Arc<Self>, MpvFfiError> {
        let mut dirs = Vec::new();
        if let Ok(exe_path) = std::env::current_exe() {
            if let Some(exe_dir) = exe_path.parent() {
                dirs.push(exe_dir.to_path_buf());
                dirs.push(exe_dir.join("windows-x64"));
                dirs.push(exe_dir.join("bin"));
                if let Some(parent) = exe_dir.parent() {
                    dirs.push(parent.join("windows-x64"));
                    dirs.push(parent.join("resources").join("windows-x64"));
                }
            }
        }
        if let Ok(cwd) = std::env::current_dir() {
            dirs.push(cwd.clone());
            dirs.push(cwd.join("windows-x64"));
            dirs.push(cwd.join("resources").join("windows-x64"));
            dirs.push(cwd.join("desktopApp").join("resources").join("windows-x64"));
        }
        Self::load_from_dirs(&dirs)
    }

    /// Loads `libmpv-2.dll` (`mpv-2.dll` fallback) searching explicit directories before system PATH.
    pub fn load_from_dirs(search_dirs: &[PathBuf]) -> Result<Arc<Self>, MpvFfiError> {
        let mut tried = Vec::new();
        let mut last_error = String::new();
        let mut seen = HashSet::new();

        for dir in search_dirs {
            if !dir.is_dir() {
                continue;
            }
            for name in Self::candidate_library_names() {
                let candidate = dir.join(name);
                if !candidate.is_file() {
                    continue;
                }
                let key = candidate.to_string_lossy().to_string();
                if !seen.insert(key.clone()) {
                    continue;
                }
                tried.push(key);
                match Self::load_from_path(&candidate) {
                    Ok(api) => {
                        info!(path = %candidate.display(), "Loaded libmpv library");
                        return Ok(api);
                    }
                    Err(err) => {
                        debug!(path = %candidate.display(), error = %err, "Candidate libmpv load failed");
                        last_error = err.to_string();
                    }
                }
            }
        }

        for name in Self::candidate_library_names() {
            tried.push((*name).to_string());
            match Self::load_from_path(Path::new(name)) {
                Ok(api) => {
                    info!(library = %name, "Loaded system libmpv library");
                    return Ok(api);
                }
                Err(err) => {
                    last_error = err.to_string();
                }
            }
        }

        Err(MpvFfiError::LibraryNotFound {
            searched: tried.join(", "),
            details: if last_error.is_empty() {
                "libmpv-2.dll / mpv-2.dll not found".to_string()
            } else {
                last_error
            },
        })
    }

    /// Loads `libmpv` from an explicit file path or bare library name.
    pub fn load_from_path(path: &Path) -> Result<Arc<Self>, MpvFfiError> {
        let library = open_library_with_deps(path).map_err(|err| MpvFfiError::LibraryNotFound {
            searched: path.display().to_string(),
            details: err.to_string(),
        })?;

        unsafe {
            macro_rules! load_sym {
                ($sym:literal, $ty:ty) => {{
                    let symbol = library
                        .get::<$ty>($sym.as_bytes())
                        .map_err(|source| MpvFfiError::SymbolLookup { symbol: $sym, source })?;
                    *symbol
                }};
            }

            macro_rules! load_opt_sym {
                ($sym:literal, $ty:ty) => {{
                    library.get::<$ty>($sym.as_bytes()).ok().map(|s| *s)
                }};
            }

            let api = Self {
                mpv_create: load_sym!("mpv_create\0", MpvCreateFn),
                mpv_initialize: load_sym!("mpv_initialize\0", MpvInitializeFn),
                mpv_destroy: load_sym!("mpv_destroy\0", MpvDestroyFn),
                mpv_terminate_destroy: load_sym!("mpv_terminate_destroy\0", MpvTerminateDestroyFn),
                mpv_set_option_string: load_sym!("mpv_set_option_string\0", MpvSetOptionStringFn),
                mpv_command: load_sym!("mpv_command\0", MpvCommandFn),
                mpv_command_async: load_sym!("mpv_command_async\0", MpvCommandAsyncFn),
                mpv_set_property: load_sym!("mpv_set_property\0", MpvSetPropertyFn),
                mpv_set_property_async: load_sym!("mpv_set_property_async\0", MpvSetPropertyAsyncFn),
                mpv_set_property_string: load_sym!(
                    "mpv_set_property_string\0",
                    MpvSetPropertyStringFn
                ),
                mpv_get_property: load_sym!("mpv_get_property\0", MpvGetPropertyFn),
                mpv_get_property_string: load_sym!(
                    "mpv_get_property_string\0",
                    MpvGetPropertyStringFn
                ),
                mpv_free: load_sym!("mpv_free\0", MpvFreeFn),
                mpv_observe_property: load_sym!("mpv_observe_property\0", MpvObservePropertyFn),
                mpv_wait_event: load_sym!("mpv_wait_event\0", MpvWaitEventFn),
                mpv_wakeup: load_sym!("mpv_wakeup\0", MpvWakeupFn),
                mpv_error_string: load_sym!("mpv_error_string\0", MpvErrorStringFn),
                mpv_request_log_messages: load_opt_sym!(
                    "mpv_request_log_messages\0",
                    MpvRequestLogMessagesFn
                ),

                mpv_render_context_create: load_sym!(
                    "mpv_render_context_create\0",
                    MpvRenderContextCreateFn
                ),
                mpv_render_context_set_update_callback: load_sym!(
                    "mpv_render_context_set_update_callback\0",
                    MpvRenderContextSetUpdateCallbackFn
                ),
                mpv_render_context_update: load_sym!(
                    "mpv_render_context_update\0",
                    MpvRenderContextUpdateFn
                ),
                mpv_render_context_render: load_sym!(
                    "mpv_render_context_render\0",
                    MpvRenderContextRenderFn
                ),
                mpv_render_context_report_swap: load_opt_sym!(
                    "mpv_render_context_report_swap\0",
                    MpvRenderContextReportSwapFn
                ),
                mpv_render_context_free: load_sym!(
                    "mpv_render_context_free\0",
                    MpvRenderContextFreeFn
                ),

                loaded_path: path.to_path_buf(),
                _library: library,
            };

            Ok(Arc::new(api))
        }
    }

    pub fn loaded_path(&self) -> &Path {
        &self.loaded_path
    }

    pub fn error_string(&self, code: c_int) -> String {
        unsafe {
            let ptr = (self.mpv_error_string)(code);
            if ptr.is_null() {
                return format!("unknown mpv error ({code})");
            }
            CStr::from_ptr(ptr).to_string_lossy().into_owned()
        }
    }

    #[inline]
    pub fn check_rc(&self, rc: c_int) -> Result<(), MpvFfiError> {
        if rc >= 0 {
            Ok(())
        } else {
            Err(MpvFfiError::MpvApi {
                code: rc,
                message: self.error_string(rc),
            })
        }
    }

    pub fn create(&self) -> Result<*mut MpvHandle, MpvFfiError> {
        let handle = unsafe { (self.mpv_create)() };
        if handle.is_null() {
            Err(MpvFfiError::NullHandle("mpv_create"))
        } else {
            Ok(handle)
        }
    }

    /// # Safety
    /// `handle` must be a valid non-null `MpvHandle` created by `create()`.
    pub unsafe fn initialize(&self, handle: *mut MpvHandle) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_initialize"));
        }
        let rc = (self.mpv_initialize)(handle);
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be valid and not used after this call.
    pub unsafe fn destroy(&self, handle: *mut MpvHandle) {
        if !handle.is_null() {
            (self.mpv_destroy)(handle);
        }
    }

    /// # Safety
    /// `handle` must be valid and all render contexts attached to it must already be freed.
    pub unsafe fn terminate_destroy(&self, handle: *mut MpvHandle) {
        if !handle.is_null() {
            (self.mpv_terminate_destroy)(handle);
        }
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn set_option_string(
        &self,
        handle: *mut MpvHandle,
        name: &str,
        value: &str,
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_set_option_string"));
        }
        let c_name = CString::new(name)?;
        let c_val = CString::new(value)?;
        let rc = (self.mpv_set_option_string)(handle, c_name.as_ptr(), c_val.as_ptr());
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn set_property_string(
        &self,
        handle: *mut MpvHandle,
        name: &str,
        value: &str,
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_set_property_string"));
        }
        let c_name = CString::new(name)?;
        let c_val = CString::new(value)?;
        let rc = (self.mpv_set_property_string)(handle, c_name.as_ptr(), c_val.as_ptr());
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn set_property_flag(
        &self,
        handle: *mut MpvHandle,
        name: &str,
        value: bool,
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_set_property(flag)"));
        }
        let c_name = CString::new(name)?;
        let mut flag: c_int = if value { 1 } else { 0 };
        let rc = (self.mpv_set_property)(
            handle,
            c_name.as_ptr(),
            MPV_FORMAT_FLAG,
            (&mut flag as *mut c_int).cast(),
        );
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn set_property_i64(
        &self,
        handle: *mut MpvHandle,
        name: &str,
        value: i64,
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_set_property(int64)"));
        }
        let c_name = CString::new(name)?;
        let mut val = value;
        let rc = (self.mpv_set_property)(
            handle,
            c_name.as_ptr(),
            MPV_FORMAT_INT64,
            (&mut val as *mut i64).cast(),
        );
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn set_property_f64(
        &self,
        handle: *mut MpvHandle,
        name: &str,
        value: f64,
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_set_property(double)"));
        }
        let c_name = CString::new(name)?;
        let mut val = value;
        let rc = (self.mpv_set_property)(
            handle,
            c_name.as_ptr(),
            MPV_FORMAT_DOUBLE,
            (&mut val as *mut f64).cast(),
        );
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn set_property_async_f64(
        &self,
        handle: *mut MpvHandle,
        reply_userdata: u64,
        name: &str,
        value: f64,
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_set_property_async(double)"));
        }
        let c_name = CString::new(name)?;
        let mut val = value;
        let rc = (self.mpv_set_property_async)(
            handle,
            reply_userdata,
            c_name.as_ptr(),
            MPV_FORMAT_DOUBLE,
            (&mut val as *mut f64).cast(),
        );
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn get_property_string(
        &self,
        handle: *mut MpvHandle,
        name: &str,
    ) -> Result<Option<String>, MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_get_property_string"));
        }
        let c_name = CString::new(name)?;
        let ptr = (self.mpv_get_property_string)(handle, c_name.as_ptr());
        if ptr.is_null() {
            return Ok(None);
        }
        let _guard = MpvFreeGuard {
            api: self,
            ptr: ptr.cast(),
        };
        Ok(Some(CStr::from_ptr(ptr).to_string_lossy().into_owned()))
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn get_property_i64(&self, handle: *mut MpvHandle, name: &str) -> Option<i64> {
        if handle.is_null() {
            return None;
        }
        let c_name = CString::new(name).ok()?;
        let mut val: i64 = 0;
        let rc = (self.mpv_get_property)(
            handle,
            c_name.as_ptr(),
            MPV_FORMAT_INT64,
            (&mut val as *mut i64).cast(),
        );
        if rc >= 0 {
            Some(val)
        } else {
            None
        }
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn get_property_f64(&self, handle: *mut MpvHandle, name: &str) -> Option<f64> {
        if handle.is_null() {
            return None;
        }
        let c_name = CString::new(name).ok()?;
        let mut val: f64 = 0.0;
        let rc = (self.mpv_get_property)(
            handle,
            c_name.as_ptr(),
            MPV_FORMAT_DOUBLE,
            (&mut val as *mut f64).cast(),
        );
        if rc >= 0 {
            Some(val)
        } else {
            None
        }
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn get_property_flag(&self, handle: *mut MpvHandle, name: &str) -> Option<bool> {
        if handle.is_null() {
            return None;
        }
        let c_name = CString::new(name).ok()?;
        let mut val: c_int = 0;
        let rc = (self.mpv_get_property)(
            handle,
            c_name.as_ptr(),
            MPV_FORMAT_FLAG,
            (&mut val as *mut c_int).cast(),
        );
        if rc >= 0 {
            Some(val != 0)
        } else {
            None
        }
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn command(&self, handle: *mut MpvHandle, args: &[&str]) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_command"));
        }
        let c_args = args
            .iter()
            .map(|arg| CString::new(*arg))
            .collect::<Result<Vec<_>, _>>()?;
        let mut ptrs: Vec<*const c_char> = c_args.iter().map(|s| s.as_ptr()).collect();
        ptrs.push(ptr::null());
        let rc = (self.mpv_command)(handle, ptrs.as_ptr());
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn command_async(
        &self,
        handle: *mut MpvHandle,
        reply_userdata: u64,
        args: &[&str],
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_command_async"));
        }
        let c_args = args
            .iter()
            .map(|arg| CString::new(*arg))
            .collect::<Result<Vec<_>, _>>()?;
        let mut ptrs: Vec<*const c_char> = c_args.iter().map(|s| s.as_ptr()).collect();
        ptrs.push(ptr::null());
        let rc = (self.mpv_command_async)(handle, reply_userdata, ptrs.as_ptr());
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn observe_property(
        &self,
        handle: *mut MpvHandle,
        reply_userdata: u64,
        name: &str,
        format: c_int,
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_observe_property"));
        }
        let c_name = CString::new(name)?;
        let rc = (self.mpv_observe_property)(handle, reply_userdata, c_name.as_ptr(), format);
        self.check_rc(rc)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`.
    pub unsafe fn request_log_messages(
        &self,
        handle: *mut MpvHandle,
        min_level: &str,
    ) -> Result<(), MpvFfiError> {
        if handle.is_null() {
            return Err(MpvFfiError::NullHandle("mpv_request_log_messages"));
        }
        if let Some(func) = self.mpv_request_log_messages {
            let c_level = CString::new(min_level)?;
            let rc = func(handle, c_level.as_ptr());
            return self.check_rc(rc);
        }
        Ok(())
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle`. Only one thread may poll `wait_event` at a time.
    pub unsafe fn wait_event(&self, handle: *mut MpvHandle, timeout_sec: f64) -> *mut MpvEvent {
        if handle.is_null() {
            return ptr::null_mut();
        }
        (self.mpv_wait_event)(handle, timeout_sec)
    }

    /// # Safety
    /// `handle` must be a valid `MpvHandle` (thread-safe to call from any thread).
    pub unsafe fn wakeup(&self, handle: *mut MpvHandle) {
        if !handle.is_null() {
            (self.mpv_wakeup)(handle);
        }
    }
}

fn open_library_with_deps(path: &Path) -> Result<Library, libloading::Error> {
    #[cfg(windows)]
    {
        if path.is_absolute() {
            // `LOAD_WITH_ALTERED_SEARCH_PATH` (0x00000008) allows sibling FFmpeg/OpenSSL/zlib DLLs
            // living alongside `libmpv-2.dll` to resolve cleanly without mutating global PATH.
            const LOAD_WITH_ALTERED_SEARCH_PATH: u32 = 0x0000_0008;
            if let Ok(win_lib) = unsafe {
                libloading::os::windows::Library::load_with_flags(
                    path,
                    LOAD_WITH_ALTERED_SEARCH_PATH,
                )
            } {
                return Ok(win_lib.into());
            }
        }
    }
    unsafe { Library::new(path) }
}

/// Resolves OpenGL function pointers on Windows via `wglGetProcAddress` for extensions
/// and `GetModuleHandleA("opengl32.dll")` + `GetProcAddress` for core OpenGL 1.1 symbols.
#[cfg(windows)]
pub fn resolve_wgl_proc_address(name: &CStr) -> *const c_void {
    use windows_sys::Win32::Foundation::HMODULE;
    use windows_sys::Win32::Graphics::OpenGL::wglGetProcAddress;
    use windows_sys::Win32::System::LibraryLoader::{GetModuleHandleA, GetProcAddress};

    unsafe {
        let proc_fn = wglGetProcAddress(name.as_ptr() as *const u8);
        let wgl_raw: *const c_void = std::mem::transmute(proc_fn);
        let addr = wgl_raw as usize;
        if addr != 0 && addr != 1 && addr != 2 && addr != 3 && addr != usize::MAX {
            return wgl_raw;
        }

        let module: HMODULE = GetModuleHandleA(b"opengl32.dll\0".as_ptr());
        if !module.is_null() {
            let core_fn = GetProcAddress(module, name.as_ptr() as *const u8);
            let core_raw: *const c_void = std::mem::transmute(core_fn);
            return core_raw;
        }
    }

    ptr::null()
}

/// Non-Windows stub returning null (tests & cross-platform compilation).
#[cfg(not(windows))]
pub fn resolve_wgl_proc_address(_name: &CStr) -> *const c_void {
    ptr::null()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::mem::{align_of, offset_of, size_of};

    #[test]
    fn mpv_constants_match_c_abi() {
        assert_eq!(MPV_FORMAT_NONE, 0);
        assert_eq!(MPV_FORMAT_STRING, 1);
        assert_eq!(MPV_FORMAT_FLAG, 3);
        assert_eq!(MPV_FORMAT_INT64, 4);
        assert_eq!(MPV_FORMAT_DOUBLE, 5);

        assert_eq!(MPV_EVENT_SHUTDOWN, 1);
        assert_eq!(MPV_EVENT_LOG_MESSAGE, 2);
        assert_eq!(MPV_EVENT_START_FILE, 6);
        assert_eq!(MPV_EVENT_END_FILE, 7);
        assert_eq!(MPV_EVENT_FILE_LOADED, 8);
        assert_eq!(MPV_EVENT_VIDEO_RECONFIG, 17);
        assert_eq!(MPV_EVENT_PLAYBACK_RESTART, 21);
        assert_eq!(MPV_EVENT_PROPERTY_CHANGE, 22);

        assert_eq!(MPV_RENDER_PARAM_INVALID, 0);
        assert_eq!(MPV_RENDER_PARAM_API_TYPE, 1);
        assert_eq!(MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, 2);
        assert_eq!(MPV_RENDER_PARAM_OPENGL_FBO, 3);
        assert_eq!(MPV_RENDER_PARAM_FLIP_Y, 4);
        assert_eq!(MPV_RENDER_PARAM_ADVANCED_CONTROL, 10);
        assert_eq!(MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME, 12);
        assert_eq!(MPV_RENDER_PARAM_SW_SIZE, 17);
        assert_eq!(MPV_RENDER_PARAM_SW_FORMAT, 18);
        assert_eq!(MPV_RENDER_PARAM_SW_STRIDE, 19);
        assert_eq!(MPV_RENDER_PARAM_SW_POINTER, 20);
        assert_eq!(MPV_RENDER_UPDATE_FRAME, 1);
    }

    #[test]
    fn mpv_c_structs_match_64bit_abi_layout() {
        assert_eq!(size_of::<MpvEvent>(), 24);
        assert_eq!(align_of::<MpvEvent>(), 8);
        assert_eq!(offset_of!(MpvEvent, event_id), 0);
        assert_eq!(offset_of!(MpvEvent, error), 4);
        assert_eq!(offset_of!(MpvEvent, reply_userdata), 8);
        assert_eq!(offset_of!(MpvEvent, data), 16);

        assert_eq!(size_of::<MpvEventProperty>(), 24);
        assert_eq!(offset_of!(MpvEventProperty, name), 0);
        assert_eq!(offset_of!(MpvEventProperty, format), 8);
        assert_eq!(offset_of!(MpvEventProperty, data), 16);

        assert_eq!(size_of::<MpvEventLogMessage>(), 32);
        assert_eq!(offset_of!(MpvEventLogMessage, prefix), 0);
        assert_eq!(offset_of!(MpvEventLogMessage, level), 8);
        assert_eq!(offset_of!(MpvEventLogMessage, text), 16);
        assert_eq!(offset_of!(MpvEventLogMessage, log_level), 24);

        assert_eq!(size_of::<MpvEventEndFile>(), 32);
        assert_eq!(offset_of!(MpvEventEndFile, reason), 0);
        assert_eq!(offset_of!(MpvEventEndFile, error), 4);
        assert_eq!(offset_of!(MpvEventEndFile, playlist_entry_id), 8);
        assert_eq!(offset_of!(MpvEventEndFile, playlist_insert_id), 16);
        assert_eq!(offset_of!(MpvEventEndFile, playlist_insert_num_entries), 24);

        assert_eq!(size_of::<MpvRenderParam>(), 16);
        assert_eq!(offset_of!(MpvRenderParam, param_type), 0);
        assert_eq!(offset_of!(MpvRenderParam, data), 8);

        assert_eq!(size_of::<MpvOpenGlInitParams>(), 24);
        assert_eq!(offset_of!(MpvOpenGlInitParams, get_proc_address), 0);
        assert_eq!(offset_of!(MpvOpenGlInitParams, get_proc_address_ctx), 8);
        assert_eq!(offset_of!(MpvOpenGlInitParams, extra_exts), 16);

        assert_eq!(size_of::<MpvOpenGlFbo>(), 16);
        assert_eq!(offset_of!(MpvOpenGlFbo, fbo), 0);
        assert_eq!(offset_of!(MpvOpenGlFbo, w), 4);
        assert_eq!(offset_of!(MpvOpenGlFbo, h), 8);
        assert_eq!(offset_of!(MpvOpenGlFbo, internal_format), 12);
    }

    #[test]
    fn missing_library_returns_structured_error_without_panicking() {
        let temp = std::env::temp_dir().join("krypton_mpv_nonexistent_test_dir");
        let err = match MpvApi::load_from_dirs(&[temp]) {
            Ok(_) => return, // Skip assertion if system libmpv happens to be installed on host.
            Err(e) => e,
        };
        assert!(matches!(err, MpvFfiError::LibraryNotFound { .. }));
    }
}
