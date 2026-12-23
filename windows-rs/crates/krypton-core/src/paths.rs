use std::collections::HashSet;
use std::ffi::OsStr;
use std::fs::{self, File};
use std::io::{self, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use uuid::Uuid;

const APP_FOLDER_NAME: &str = "KryptonPlayer";
const DEVICE_ID_FILE_NAME: &str = "device_id";

pub const KNOWN_NATIVE_DLLS: &[&str] = &[
    "libmpv-2.dll",
    "mpv-2.dll",
    "mpv-1.dll",
    "tdjson.dll",
    "tdjni.dll",
    "libcrypto-3-x64.dll",
    "libssl-3-x64.dll",
    "zlib1.dll",
    "libmpv.so.2",
    "libmpv.so",
    "libtdjson.so",
    "libtdjson.so.1",
];

static TEMP_FILE_SEQ: AtomicU64 = AtomicU64::new(1);

/// Store-safe Windows directory and bundled resource locator.
///
/// All user data, datastores, TDLib session files, caches, shaders, crash dumps,
/// and logs live strictly under `%LOCALAPPDATA%\KryptonPlayer\`.
#[derive(Debug, Clone)]
pub struct AppPaths {
    pub root: PathBuf,
    pub datastore: PathBuf,
    pub tdlib: PathBuf,
    pub cache: PathBuf,
    pub image_cache: PathBuf,
    pub subtitle_cache: PathBuf,
    pub logs: PathBuf,
    pub crashes: PathBuf,
    pub shaders: PathBuf,
    pub anime4k_shaders: PathBuf,
    pub hdr_toys_shaders: PathBuf,
    pub offline_media: PathBuf,
    pub device_id_file: PathBuf,
    device_id_cache: Arc<Mutex<Option<String>>>,
}

impl Default for AppPaths {
    fn default() -> Self {
        Self::new()
    }
}

impl AppPaths {
    /// Resolves `%LOCALAPPDATA%\KryptonPlayer\` on Windows (or XDG data fallback on non-Windows).
    pub fn new() -> Self {
        Self::from_root(resolve_default_root_dir())
    }

    /// Creates an `AppPaths` rooted at an explicit directory (useful for portable mode and tests).
    pub fn from_root(root: impl Into<PathBuf>) -> Self {
        let root = root.into();
        let cache = root.join("cache");
        let shaders = root.join("shaders");
        let device_id_file = root.join(DEVICE_ID_FILE_NAME);
        Self {
            datastore: root.join("datastore"),
            tdlib: root.join("tdlib"),
            image_cache: cache.join("images"),
            subtitle_cache: cache.join("subtitles"),
            logs: root.join("logs"),
            crashes: root.join("crashes"),
            anime4k_shaders: shaders.join("anime4k"),
            hdr_toys_shaders: shaders.join("hdr-toys"),
            offline_media: root.join("offline_media"),
            cache,
            shaders,
            device_id_file,
            root,
            device_id_cache: Arc::new(Mutex::new(None)),
        }
    }

    /// Creates all Krypton Player user data directories if they do not exist.
    pub fn ensure_directories(&self) -> io::Result<()> {
        for dir in [
            &self.root,
            &self.datastore,
            &self.tdlib,
            &self.cache,
            &self.image_cache,
            &self.subtitle_cache,
            &self.logs,
            &self.crashes,
            &self.shaders,
            &self.anime4k_shaders,
            &self.hdr_toys_shaders,
            &self.offline_media,
        ] {
            fs::create_dir_all(dir)?;
        }
        Ok(())
    }

    /// Candidate directories searched for bundled native DLLs (`libmpv-2.dll`, `tdjson.dll`, etc.)
    /// relative to `current_exe()` and working directory without any `MAX_PATH` 260 limitation.
    pub fn native_search_candidate_dirs(&self) -> Vec<PathBuf> {
        let mut candidates = Vec::new();
        let mut seen = HashSet::new();

        let mut push_dir = |p: PathBuf| {
            if p.is_dir() {
                let key = normalize_dir_key(&p);
                if seen.insert(key) {
                    candidates.push(p);
                }
            }
        };

        if let Ok(exe_path) = std::env::current_exe() {
            if let Some(exe_dir) = exe_path.parent() {
                push_dir(exe_dir.to_path_buf());
                push_dir(exe_dir.join("windows-x64"));
                #[cfg(unix)]
                push_dir(exe_dir.join("linux-x64"));
                push_dir(exe_dir.join("bin"));
                push_dir(exe_dir.join("lib"));
                push_dir(exe_dir.join("resources").join("windows-x64"));
                #[cfg(unix)]
                push_dir(exe_dir.join("resources").join("linux-x64"));
                push_dir(exe_dir.join("assets").join("windows-x64"));
                #[cfg(unix)]
                push_dir(exe_dir.join("assets").join("linux-x64"));

                let mut ancestor = exe_dir.parent();
                for _ in 0..4 {
                    if let Some(dir) = ancestor {
                        push_dir(dir.to_path_buf());
                        push_dir(dir.join("windows-x64"));
                        #[cfg(unix)]
                        {
                            push_dir(dir.join("linux-x64"));
                            push_dir(dir.join("lib"));
                        }
                        push_dir(dir.join("bin"));
                        push_dir(dir.join("resources").join("windows-x64"));
                        push_dir(dir.join("desktopApp").join("resources").join("windows-x64"));
                        ancestor = dir.parent();
                    } else {
                        break;
                    }
                }
            }
        }

        if let Ok(cwd) = std::env::current_dir() {
            push_dir(cwd.clone());
            push_dir(cwd.join("windows-x64"));
            #[cfg(unix)]
            push_dir(cwd.join("linux-x64"));
            push_dir(cwd.join("bin"));
            push_dir(cwd.join("resources").join("windows-x64"));
            push_dir(cwd.join("desktopApp").join("resources").join("windows-x64"));
            push_dir(cwd.join("windows-rs").join("assets").join("windows-x64"));
        }

        #[cfg(target_os = "linux")]
        {
            push_dir(PathBuf::from("/usr/lib/x86_64-linux-gnu"));
            push_dir(PathBuf::from("/usr/lib64"));
            push_dir(PathBuf::from("/usr/lib"));
            push_dir(PathBuf::from("/app/lib"));
        }

        candidates
    }

    /// Returns the first directory containing any known native runtime DLL (`libmpv-2.dll`, `tdjson.dll`, etc.).
    pub fn resolve_bundled_native_dir(&self) -> Option<PathBuf> {
        self.native_search_candidate_dirs().into_iter().find(|dir| {
            KNOWN_NATIVE_DLLS
                .iter()
                .any(|dll| dir.join(dll).is_file())
        })
    }

    /// Finds the first matching native library file across candidate directories.
    pub fn find_native_library(&self, file_names: &[&str]) -> Option<PathBuf> {
        for dir in self.native_search_candidate_dirs() {
            for name in file_names {
                let candidate = dir.join(name);
                if candidate.is_file() {
                    return Some(candidate);
                }
            }
        }
        None
    }

    /// Candidate base directories for bundled application assets (`shaders`, `fonts`, `icons`).
    pub fn resource_base_candidate_dirs(&self) -> Vec<PathBuf> {
        let mut candidates = Vec::new();
        let mut seen = HashSet::new();

        let mut push_dir = |p: PathBuf| {
            if p.is_dir() {
                let key = normalize_dir_key(&p);
                if seen.insert(key) {
                    candidates.push(p);
                }
            }
        };

        if let Ok(exe_path) = std::env::current_exe() {
            if let Some(exe_dir) = exe_path.parent() {
                push_dir(exe_dir.to_path_buf());
                push_dir(exe_dir.join("assets"));
                push_dir(exe_dir.join("resources"));
                push_dir(exe_dir.join("resources").join("common"));

                let mut ancestor = exe_dir.parent();
                for _ in 0..5 {
                    if let Some(dir) = ancestor {
                        push_dir(dir.to_path_buf());
                        push_dir(dir.join("assets"));
                        push_dir(dir.join("resources"));
                        push_dir(dir.join("resources").join("common"));
                        push_dir(dir.join("windows-rs").join("assets"));
                        push_dir(dir.join("desktopApp").join("resources").join("common"));
                        ancestor = dir.parent();
                    } else {
                        break;
                    }
                }
            }
        }

        if let Ok(cwd) = std::env::current_dir() {
            push_dir(cwd.clone());
            push_dir(cwd.join("assets"));
            push_dir(cwd.join("windows-rs").join("assets"));
            push_dir(cwd.join("resources").join("common"));
            push_dir(cwd.join("desktopApp").join("resources").join("common"));
        }

        #[cfg(target_os = "linux")]
        {
            if let Some(xdg) = non_empty_env_path("XDG_DATA_HOME") {
                push_dir(xdg.join("krypton-player"));
            } else if let Some(home) = non_empty_env_path("HOME") {
                push_dir(home.join(".local").join("share").join("krypton-player"));
            }
            push_dir(PathBuf::from("/usr/share/krypton-player"));
            push_dir(PathBuf::from("/usr/local/share/krypton-player"));
            push_dir(PathBuf::from("/app/share/krypton-player"));
        }

        candidates
    }

    /// Resolves the root bundled `assets` / `resources` directory if present.
    pub fn resolve_bundled_assets_dir(&self) -> Option<PathBuf> {
        self.resource_base_candidate_dirs().into_iter().next()
    }

    /// Resolves the bundled `fonts` directory (`inter_regular.otf`, etc.) if present.
    pub fn resolve_bundled_fonts_dir(&self) -> Option<PathBuf> {
        for base in self.resource_base_candidate_dirs() {
            let dir = base.join("fonts");
            if dir.is_dir() {
                return Some(dir);
            }
        }
        None
    }

    /// Resolves the bundled `icons` directory (`krypton.ico`, `logo.png`) if present.
    pub fn resolve_bundled_icons_dir(&self) -> Option<PathBuf> {
        for base in self.resource_base_candidate_dirs() {
            let dir = base.join("icons");
            if dir.is_dir() {
                return Some(dir);
            }
        }
        None
    }

    /// Resolves a bundled shader tree (`"anime4k"` or `"hdr-toys"`), falling back to installed user shaders.
    pub fn resolve_bundled_shaders_dir(&self, sub_dir: &str) -> Option<PathBuf> {
        for base in self.resource_base_candidate_dirs() {
            let candidate = base.join("shaders").join(sub_dir);
            if contains_glsl_recursive(&candidate) {
                return Some(candidate);
            }
        }
        let installed = self.shaders.join(sub_dir);
        if contains_glsl_recursive(&installed) {
            Some(installed)
        } else {
            None
        }
    }

    /// Seeds bundled `anime4k` and `hdr-toys` GLSL shaders into `%LOCALAPPDATA%\KryptonPlayer\shaders\`
    /// when missing or stale (size or modification timestamp mismatch).
    pub fn ensure_bundled_shaders_installed(&self) -> io::Result<PathBuf> {
        self.ensure_directories()?;
        if let Some(src) = self.resolve_bundled_shaders_dir("anime4k") {
            copy_glsl_tree_if_stale(&src, &self.anime4k_shaders)?;
        }
        if let Some(src) = self.resolve_bundled_shaders_dir("hdr-toys") {
            copy_glsl_tree_if_stale(&src, &self.hdr_toys_shaders)?;
        }
        Ok(self.shaders.clone())
    }

    /// Seeds shaders from explicit source roots (useful for tests or custom asset layouts).
    pub fn seed_shaders_from(&self, shaders_source_root: &Path) -> io::Result<()> {
        self.ensure_directories()?;
        let a4k = shaders_source_root.join("anime4k");
        if a4k.is_dir() {
            copy_glsl_tree_if_stale(&a4k, &self.anime4k_shaders)?;
        }
        let hdr = shaders_source_root.join("hdr-toys");
        if hdr.is_dir() {
            copy_glsl_tree_if_stale(&hdr, &self.hdr_toys_shaders)?;
        }
        Ok(())
    }

    /// Returns a stable 16-hex-char device ID persisted atomically in `%LOCALAPPDATA%\KryptonPlayer\device_id`.
    pub fn get_or_create_device_id(&self) -> io::Result<String> {
        let mut guard = self
            .device_id_cache
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        if let Some(ref cached) = *guard {
            if !cached.trim().is_empty() {
                return Ok(cached.clone());
            }
        }

        self.ensure_directories()?;
        if self.device_id_file.is_file() {
            if let Ok(content) = fs::read_to_string(&self.device_id_file) {
                let trimmed = content.trim();
                if !trimmed.is_empty() {
                    let existing = trimmed.to_string();
                    *guard = Some(existing.clone());
                    return Ok(existing);
                }
            }
        }

        let full = Uuid::new_v4().simple().to_string();
        let generated = full[..16].to_string();
        write_text_atomically(&self.device_id_file, &generated)?;
        *guard = Some(generated.clone());
        Ok(generated)
    }
}

fn resolve_default_root_dir() -> PathBuf {
    if let Some(local_app_data) = non_empty_env_path("LOCALAPPDATA") {
        return local_app_data.join(APP_FOLDER_NAME);
    }

    #[cfg(windows)]
    {
        if let Some(profile) = non_empty_env_path("USERPROFILE") {
            return profile.join("AppData").join("Local").join(APP_FOLDER_NAME);
        }
        PathBuf::from(".").join(APP_FOLDER_NAME)
    }

    #[cfg(not(windows))]
    {
        if let Some(xdg) = non_empty_env_path("XDG_DATA_HOME") {
            return xdg.join(APP_FOLDER_NAME);
        }
        if let Some(home) = non_empty_env_path("HOME") {
            return home.join(".local").join("share").join(APP_FOLDER_NAME);
        }
        PathBuf::from(".").join(APP_FOLDER_NAME)
    }
}

fn non_empty_env_path(var: &str) -> Option<PathBuf> {
    let raw = std::env::var_os(var)?;
    let s = raw.to_string_lossy();
    let trimmed = s.trim();
    if trimmed.is_empty() {
        None
    } else {
        Some(PathBuf::from(trimmed))
    }
}

fn normalize_dir_key(path: &Path) -> String {
    let resolved = fs::canonicalize(path).unwrap_or_else(|_| path.to_path_buf());
    resolved.to_string_lossy().to_ascii_lowercase()
}

fn is_glsl_file(path: &Path) -> bool {
    path.is_file()
        && path
            .extension()
            .and_then(OsStr::to_str)
            .is_some_and(|ext| ext.eq_ignore_ascii_case("glsl"))
}

fn contains_glsl_recursive(dir: &Path) -> bool {
    if !dir.is_dir() {
        return false;
    }
    let Ok(entries) = fs::read_dir(dir) else {
        return false;
    };
    for entry in entries.flatten() {
        let p = entry.path();
        if p.is_dir() {
            if contains_glsl_recursive(&p) {
                return true;
            }
        } else if is_glsl_file(&p) {
            return true;
        }
    }
    false
}

fn copy_glsl_tree_if_stale(src_root: &Path, dst_root: &Path) -> io::Result<()> {
    let src_canon = fs::canonicalize(src_root).unwrap_or_else(|_| src_root.to_path_buf());
    let dst_canon = fs::canonicalize(dst_root).unwrap_or_else(|_| dst_root.to_path_buf());
    if src_canon == dst_canon {
        return Ok(());
    }
    copy_glsl_tree_inner(src_root, src_root, dst_root)
}

fn copy_glsl_tree_inner(src_root: &Path, current_dir: &Path, dst_root: &Path) -> io::Result<()> {
    let entries = match fs::read_dir(current_dir) {
        Ok(e) => e,
        Err(_) => return Ok(()),
    };
    for entry in entries.flatten() {
        let path = entry.path();
        if path.is_dir() {
            copy_glsl_tree_inner(src_root, &path, dst_root)?;
        } else if is_glsl_file(&path) {
            if let Ok(rel) = path.strip_prefix(src_root) {
                let dest = dst_root.join(rel);
                if should_copy_file(&path, &dest) {
                    if let Some(parent) = dest.parent() {
                        fs::create_dir_all(parent)?;
                    }
                    let bytes = fs::read(&path)?;
                    write_bytes_atomically(&dest, &bytes)?;
                }
            }
        }
    }
    Ok(())
}

fn should_copy_file(src: &Path, dst: &Path) -> bool {
    let Ok(src_meta) = fs::metadata(src) else {
        return false;
    };
    let Ok(dst_meta) = fs::metadata(dst) else {
        return true;
    };
    if src_meta.len() != dst_meta.len() {
        return true;
    }
    match (src_meta.modified(), dst_meta.modified()) {
        (Ok(s_mod), Ok(d_mod)) => s_mod > d_mod,
        _ => false,
    }
}

/// Writes `content` to `target` atomically via a unique temporary file and replace-existing rename.
pub fn write_text_atomically(target: &Path, content: &str) -> io::Result<()> {
    write_bytes_atomically(target, content.as_bytes())
}

/// Writes `bytes` to `target` atomically via a unique temporary file, flush/sync, and rename.
pub fn write_bytes_atomically(target: &Path, bytes: &[u8]) -> io::Result<()> {
    let parent = target.parent().unwrap_or_else(|| Path::new("."));
    fs::create_dir_all(parent)?;

    let file_name = target
        .file_name()
        .and_then(OsStr::to_str)
        .unwrap_or("krypton");
    let seq = TEMP_FILE_SEQ.fetch_add(1, Ordering::Relaxed);
    let pid = std::process::id();
    let tmp_path = parent.join(format!(".{file_name}.{pid}.{seq}.tmp"));

    let write_res = (|| -> io::Result<()> {
        let mut f = File::create(&tmp_path)?;
        f.write_all(bytes)?;
        f.flush()?;
        f.sync_all()?;
        Ok(())
    })();

    if let Err(err) = write_res {
        let _ = fs::remove_file(&tmp_path);
        return Err(err);
    }

    if let Err(err) = rename_replace_existing(&tmp_path, target) {
        let _ = fs::remove_file(&tmp_path);
        return Err(err);
    }

    Ok(())
}

fn rename_replace_existing(src: &Path, dst: &Path) -> io::Result<()> {
    // On Windows, AV scanners / Search Indexer may transiently hold a file handle for a few ms.
    let mut last_err = None;
    for attempt in 0..5 {
        match fs::rename(src, dst) {
            Ok(()) => return Ok(()),
            Err(err) => {
                let retryable = err.kind() == io::ErrorKind::PermissionDenied
                    || matches!(err.raw_os_error(), Some(5) | Some(32));
                if !retryable || attempt == 4 {
                    last_err = Some(err);
                    break;
                }
                std::thread::sleep(Duration::from_millis(8 * (attempt as u64 + 1)));
                last_err = Some(err);
            }
        }
    }
    Err(last_err.unwrap_or_else(|| io::Error::other("atomic rename failed")))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn app_paths_subdirectories_and_device_id_persist() {
        let root = std::env::temp_dir().join(format!("krypton_paths_test_{}", Uuid::new_v4()));
        let paths = AppPaths::from_root(&root);
        paths.ensure_directories().expect("create dirs");

        assert!(paths.datastore.is_dir());
        assert!(paths.tdlib.is_dir());
        assert!(paths.image_cache.is_dir());
        assert!(paths.subtitle_cache.is_dir());
        assert!(paths.logs.is_dir());
        assert!(paths.crashes.is_dir());
        assert!(paths.anime4k_shaders.is_dir());
        assert!(paths.hdr_toys_shaders.is_dir());
        assert!(paths.offline_media.is_dir());

        let id1 = paths.get_or_create_device_id().expect("device id 1");
        assert_eq!(id1.len(), 16);
        assert!(id1.chars().all(|c| c.is_ascii_hexdigit()));

        let paths2 = AppPaths::from_root(&root);
        let id2 = paths2.get_or_create_device_id().expect("device id 2");
        assert_eq!(id1, id2);

        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn seed_shaders_copies_missing_and_stale_files() {
        let base = std::env::temp_dir().join(format!("krypton_shader_seed_{}", Uuid::new_v4()));
        let src = base.join("bundled_shaders");
        let dst = base.join("user_data");
        fs::create_dir_all(src.join("anime4k")).unwrap();
        fs::create_dir_all(src.join("hdr-toys/tone-mapping")).unwrap();

        fs::write(src.join("anime4k/test.glsl"), b"// v1").unwrap();
        fs::write(src.join("hdr-toys/tone-mapping/bt2390.glsl"), b"// hdr").unwrap();

        let paths = AppPaths::from_root(&dst);
        paths.seed_shaders_from(&src).unwrap();

        assert_eq!(
            fs::read(paths.anime4k_shaders.join("test.glsl")).unwrap(),
            b"// v1"
        );
        assert_eq!(
            fs::read(paths.hdr_toys_shaders.join("tone-mapping/bt2390.glsl")).unwrap(),
            b"// hdr"
        );

        // Update bundled source with different size -> should overwrite stale destination
        fs::write(src.join("anime4k/test.glsl"), b"// v2 updated").unwrap();
        paths.seed_shaders_from(&src).unwrap();
        assert_eq!(
            fs::read(paths.anime4k_shaders.join("test.glsl")).unwrap(),
            b"// v2 updated"
        );

        let _ = fs::remove_dir_all(&base);
    }
}
