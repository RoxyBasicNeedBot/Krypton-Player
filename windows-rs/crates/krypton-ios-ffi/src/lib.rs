//! C-ABI bridge exposing shared `krypton-core` and `krypton-net` services to Swift on iOS.

use krypton_core::build_config;
use krypton_net::{KryptonNetClient, NetworkConfig};
use once_cell::sync::Lazy;
use std::ffi::{CStr, CString};
use std::os::raw::c_char;
use tokio::runtime::Runtime;

static RUNTIME: Lazy<Runtime> = Lazy::new(|| {
    tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()
        .expect("Failed to initialize Krypton iOS Tokio runtime")
});

fn opt_str(ptr: *const c_char) -> Option<String> {
    if ptr.is_null() {
        return None;
    }
    unsafe { CStr::from_ptr(ptr) }
        .to_str()
        .ok()
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
}

fn into_c_string(value: String) -> *mut c_char {
    CString::new(value)
        .unwrap_or_else(|_| CString::new("{}").expect("valid fallback"))
        .into_raw()
}

fn make_client(
    gateway_url: Option<String>,
    client_key: Option<String>,
) -> Option<KryptonNetClient> {
    let device_id = "ios-ffi";
    let cfg = match gateway_url {
        Some(url) => NetworkConfig::with_gateway_url(
            &url,
            client_key.unwrap_or_default(),
            device_id,
            None,
        ),
        None => NetworkConfig::from_build_config(device_id, None),
    };
    KryptonNetClient::new(cfg).ok()
}

#[no_mangle]
pub extern "C" fn krypton_ffi_version() -> *mut c_char {
    into_c_string(build_config::APP_VERSION_NAME.to_string())
}

#[no_mangle]
pub extern "C" fn krypton_ffi_tmdb_trending(
    gateway_url: *const c_char,
    client_key: *const c_char,
) -> *mut c_char {
    let Some(client) = make_client(opt_str(gateway_url), opt_str(client_key)) else {
        return std::ptr::null_mut();
    };
    let result = RUNTIME.block_on(async { client.tmdb_trending("all", 1).await });
    match result.and_then(|v| serde_json::to_string(&v).map_err(Into::into)) {
        Ok(json) => into_c_string(json),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "C" fn krypton_ffi_fetch_lyrics(
    title: *const c_char,
    artist: *const c_char,
    duration_secs: f64,
) -> *mut c_char {
    let Some(title_str) = opt_str(title) else {
        return std::ptr::null_mut();
    };
    let artist_str = opt_str(artist);
    let Some(client) = make_client(None, None) else {
        return std::ptr::null_mut();
    };
    let dur = if duration_secs.is_finite() && duration_secs > 0.0 {
        Some(duration_secs.min(u32::MAX as f64) as u32)
    } else {
        None
    };
    let result = RUNTIME.block_on(async {
        client
            .fetch_synced_lyrics(&title_str, artist_str.as_deref(), dur)
            .await
    });
    match result.and_then(|v| serde_json::to_string(&v).map_err(Into::into)) {
        Ok(json) => into_c_string(json),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "C" fn krypton_ffi_search_subtitles(
    query: *const c_char,
    _imdb_id: *const c_char,
    language: *const c_char,
) -> *mut c_char {
    let query_str = opt_str(query).unwrap_or_default();
    if query_str.is_empty() {
        return std::ptr::null_mut();
    }
    let lang_str = opt_str(language).unwrap_or_else(|| "en".to_string());
    let Some(client) = make_client(None, None) else {
        return std::ptr::null_mut();
    };
    let result = RUNTIME.block_on(async {
        client
            .search_subtitles(&query_str, Some(lang_str.as_str()))
            .await
    });
    match result.and_then(|v| serde_json::to_string(&v).map_err(Into::into)) {
        Ok(json) => into_c_string(json),
        Err(_) => std::ptr::null_mut(),
    }
}

/// # Safety
/// `ptr` must have been returned by a `krypton_ffi_*` function or be null.
#[no_mangle]
pub unsafe extern "C" fn krypton_ffi_free_string(ptr: *mut c_char) {
    if !ptr.is_null() {
        drop(CString::from_raw(ptr));
    }
}
