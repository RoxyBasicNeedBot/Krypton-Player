//! Local video library scanner and cached FFmpeg JPEG thumbnail generator.

use super::config::default_video_folders;
use super::fs_atomic::{get_app_dir, get_config_dir, replace_file_atomic};
use super::heatmap::resolve_ffmpeg_path;
use super::history::{get_history_map, merge_history_maps, normalize_history_path, WatchHistoryItem};
use super::types::{natural_cmp, AppSettings};
use base64::Engine;
use serde::Serialize;
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const MAX_SCAN_DEPTH: usize = 4;
const MAX_SCAN_ENTRIES: usize = 1500;
const MAX_SCAN_DIRS: usize = 512;
const THUMB_TIMEOUT: Duration = Duration::from_secs(15);

#[cfg(windows)]
const CREATE_NO_WINDOW: u32 = 0x0800_0000;

/// Metadata for a root folder scanned by the local video library.
#[derive(Serialize, Clone, Debug)]
pub struct LibraryFolderInfo {
    pub path: String,
    pub name: String,
    pub video_count: usize,
    pub is_default: bool,
}

/// Metadata and watch progress for a single local video file.
#[derive(Serialize, Clone, Debug)]
pub struct LocalVideoItem {
    pub path: String,
    pub name: String,
    pub folder_name: String,
    pub folder_path: String,
    pub extension: String,
    pub size_bytes: u64,
    pub modified_epoch_secs: u64,
    pub position: f64,
    pub duration: f64,
    pub played_pct: f64,
    pub completed: bool,
}

/// Combined folder summary and video list returned by `scan_local_videos`.
#[derive(Serialize, Clone, Debug)]
pub struct LocalLibrarySnapshot {
    pub folders: Vec<LibraryFolderInfo>,
    pub videos: Vec<LocalVideoItem>,
}

fn is_library_video_ext(ext: &str) -> bool {
    matches!(
        ext.to_ascii_lowercase().as_str(),
        "mp4"
            | "mkv"
            | "avi"
            | "mov"
            | "webm"
            | "ts"
            | "m2ts"
            | "mts"
            | "m4v"
            | "flv"
            | "wmv"
            | "3gp"
            | "mpeg"
            | "mpg"
            | "vob"
            | "ogv"
            | "divx"
            | "asf"
    )
}

fn should_skip_dir_name(name: &str) -> bool {
    name.starts_with('.')
        || name.eq_ignore_ascii_case("$Recycle.Bin")
        || name.eq_ignore_ascii_case("System Volume Information")
        || name.eq_ignore_ascii_case("node_modules")
}

fn strip_verbatim_prefix(path: &Path) -> String {
    let raw = path.to_string_lossy().into_owned();
    if let Some(stripped) = raw.strip_prefix(r"\\?\UNC\") {
        format!(r"\\{stripped}")
    } else if let Some(stripped) = raw.strip_prefix(r"\\?\") {
        stripped.to_owned()
    } else {
        raw
    }
}

fn folder_dedupe_key(path: &str) -> String {
    let mut normalized = path.trim().replace('/', "\\");
    while normalized.len() > 3 && normalized.ends_with('\\') {
        normalized.pop();
    }
    normalized.to_lowercase()
}

fn canonical_path_key(path: &Path) -> String {
    match std::fs::canonicalize(path) {
        Ok(canonical) => strip_verbatim_prefix(&canonical).to_lowercase(),
        Err(_) => normalize_history_path(&strip_verbatim_prefix(path)),
    }
}

fn folder_display_name(path: &Path) -> String {
    path.file_name()
        .map(|name| name.to_string_lossy().into_owned())
        .filter(|name| !name.is_empty())
        .unwrap_or_else(|| strip_verbatim_prefix(path))
}

fn load_history_snapshot() -> HashMap<String, WatchHistoryItem> {
    let mut snapshot = get_history_map()
        .lock()
        .map(|guard| guard.clone())
        .unwrap_or_default();

    if let Ok(config_dir) = get_config_dir() {
        let history_path = config_dir.join("history.json");
        let tmp_path = config_dir.join("history.json.tmp");
        if let Ok(content) =
            std::fs::read_to_string(&history_path).or_else(|_| std::fs::read_to_string(&tmp_path))
        {
            if let Ok(parsed) =
                serde_json::from_str::<HashMap<String, WatchHistoryItem>>(&content)
            {
                merge_history_maps(&mut snapshot, parsed);
            }
        }
    }

    snapshot
}

fn system_time_to_epoch_secs(time: SystemTime) -> u64 {
    time.duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

fn build_video_item(
    path: &Path,
    meta: &std::fs::Metadata,
    history: &HashMap<String, WatchHistoryItem>,
) -> LocalVideoItem {
    let clean_path = strip_verbatim_prefix(path);
    let name = path
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_else(|| clean_path.clone());
    let parent = path.parent();
    let folder_path = parent
        .map(strip_verbatim_prefix)
        .unwrap_or_default();
    let folder_name = parent
        .map(folder_display_name)
        .unwrap_or_default();
    let extension = path
        .extension()
        .and_then(|ext| ext.to_str())
        .map(|ext| ext.to_ascii_lowercase())
        .unwrap_or_default();
    let size_bytes = meta.len();
    let modified_epoch_secs = meta
        .modified()
        .map(system_time_to_epoch_secs)
        .unwrap_or(0);

    let history_key = normalize_history_path(&clean_path);
    let (position, duration, completed) = match history.get(&history_key) {
        Some(item) => {
            let is_completed =
                item.completed || (item.duration > 15.0 && item.position == 0.0);
            (item.position, item.duration, is_completed)
        }
        None => (0.0, 0.0, false),
    };
    let played_pct = if completed {
        100.0
    } else if duration > 3.0 && position > 0.0 {
        ((position / duration) * 100.0).clamp(0.0, 100.0)
    } else {
        0.0
    };

    LocalVideoItem {
        path: clean_path,
        name,
        folder_name,
        folder_path,
        extension,
        size_bytes,
        modified_epoch_secs,
        position,
        duration,
        played_pct,
        completed,
    }
}

fn scan_folders(
    roots: Vec<(PathBuf, bool)>,
    history: &HashMap<String, WatchHistoryItem>,
) -> LocalLibrarySnapshot {
    let mut folders = Vec::new();
    let mut videos = Vec::new();
    let mut seen_video_keys = HashSet::new();
    let mut seen_dirs = HashSet::new();

    for (root_path, is_default) in roots {
        if !root_path.is_dir() {
            continue;
        }
        let mut root_video_count = 0usize;
        let mut visited_dirs = 0usize;
        let mut stack: Vec<(PathBuf, usize)> = vec![(root_path.clone(), 0)];

        while let Some((dir_path, depth)) = stack.pop() {
            if videos.len() >= MAX_SCAN_ENTRIES || visited_dirs >= MAX_SCAN_DIRS {
                break;
            }
            let dir_key = canonical_path_key(&dir_path);
            if !seen_dirs.insert(dir_key) {
                continue;
            }
            visited_dirs += 1;

            let Ok(read_dir) = std::fs::read_dir(&dir_path) else {
                continue;
            };

            let mut subdirs = Vec::new();
            for entry in read_dir.flatten() {
                if videos.len() >= MAX_SCAN_ENTRIES {
                    break;
                }
                let Ok(file_type) = entry.file_type() else {
                    continue;
                };
                let entry_path = entry.path();
                if file_type.is_dir() {
                    if depth >= MAX_SCAN_DEPTH || file_type.is_symlink() {
                        continue;
                    }
                    let dir_name = entry.file_name().to_string_lossy().into_owned();
                    if should_skip_dir_name(&dir_name) {
                        continue;
                    }
                    subdirs.push(entry_path);
                    continue;
                }
                if !file_type.is_file() {
                    continue;
                }
                let Some(ext) = entry_path.extension().and_then(|e| e.to_str()) else {
                    continue;
                };
                if !is_library_video_ext(ext) {
                    continue;
                }
                let video_key = canonical_path_key(&entry_path);
                if !seen_video_keys.insert(video_key) {
                    continue;
                }
                let Ok(meta) = entry.metadata() else {
                    continue;
                };
                if !meta.is_file() {
                    continue;
                }
                videos.push(build_video_item(&entry_path, &meta, history));
                root_video_count += 1;
            }

            // Push in reverse natural order so lower-sorted folders are popped first.
            subdirs.sort_by(|a, b| {
                natural_cmp(
                    &b.file_name().unwrap_or_default().to_string_lossy(),
                    &a.file_name().unwrap_or_default().to_string_lossy(),
                )
            });
            for sub in subdirs {
                stack.push((sub, depth + 1));
            }
        }

        folders.push(LibraryFolderInfo {
            path: strip_verbatim_prefix(&root_path),
            name: folder_display_name(&root_path),
            video_count: root_video_count,
            is_default,
        });
    }

    videos.sort_by(|a, b| {
        b.modified_epoch_secs
            .cmp(&a.modified_epoch_secs)
            .then_with(|| natural_cmp(&a.name, &b.name))
    });

    LocalLibrarySnapshot { folders, videos }
}

/// Scans configured, default (when enabled), and optional custom folders for local video files.
#[tauri::command]
pub async fn scan_local_videos(
    custom_folders: Option<Vec<String>>,
) -> Result<LocalLibrarySnapshot, String> {
    tauri::async_runtime::spawn_blocking(move || -> Result<LocalLibrarySnapshot, String> {
        let settings = AppSettings::load_portable_result()?;
        let defaults = default_video_folders();
        let default_keys: HashSet<String> =
            defaults.iter().map(|p| folder_dedupe_key(p)).collect();

        let mut seen_roots = HashSet::new();
        let mut roots: Vec<(PathBuf, bool)> = Vec::new();
        let mut push_root = |raw: &str| {
            let trimmed = raw.trim();
            if trimmed.is_empty() {
                return;
            }
            let key = folder_dedupe_key(trimmed);
            if seen_roots.insert(key.clone()) {
                roots.push((PathBuf::from(trimmed), default_keys.contains(&key)));
            }
        };

        if settings.library_scan_defaults {
            for folder in &defaults {
                push_root(folder);
            }
        }
        for folder in &settings.library_video_folders {
            push_root(folder);
        }
        if let Some(extras) = custom_folders {
            for folder in &extras {
                push_root(folder);
            }
        }

        let history = load_history_snapshot();
        Ok(scan_folders(roots, &history))
    })
    .await
    .map_err(|e| format!("Local video library scan failed: {e}"))?
}

fn is_valid_jpeg(bytes: &[u8]) -> bool {
    bytes.len() >= 3 && bytes[0] == 0xFF && bytes[1] == 0xD8 && bytes[2] == 0xFF
}

fn encode_jpeg_data_url(bytes: &[u8]) -> String {
    let encoded = base64::engine::general_purpose::STANDARD.encode(bytes);
    format!("data:image/jpeg;base64,{encoded}")
}

fn run_ffmpeg_thumb(ffmpeg: &Path, input: &str, seek: &str, output: &Path) -> bool {
    let out_str = output.to_string_lossy().into_owned();
    let mut cmd = Command::new(ffmpeg);
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        cmd.creation_flags(CREATE_NO_WINDOW);
    }
    cmd.args([
        "-nostdin",
        "-y",
        "-ss",
        seek,
        "-i",
        input,
        "-frames:v",
        "1",
        "-vf",
        "scale=320:-2",
        "-q:v",
        "5",
        &out_str,
    ])
    .stdin(Stdio::null())
    .stdout(Stdio::null())
    .stderr(Stdio::null());

    let Ok(mut child) = cmd.spawn() else {
        return false;
    };
    #[cfg(windows)]
    crate::process_job::assign_child_to_job(&child);

    let deadline = Instant::now() + THUMB_TIMEOUT;
    loop {
        match child.try_wait() {
            Ok(Some(status)) => return status.success(),
            Ok(None) => {
                if Instant::now() >= deadline {
                    let _ = child.kill();
                    let _ = child.wait();
                    return false;
                }
                std::thread::sleep(Duration::from_millis(25));
            }
            Err(_) => {
                let _ = child.kill();
                let _ = child.wait();
                return false;
            }
        }
    }
}

fn read_cached_jpeg(cache_path: &Path) -> Option<Vec<u8>> {
    let bytes = std::fs::read(cache_path).ok()?;
    if is_valid_jpeg(&bytes) {
        Some(bytes)
    } else {
        None
    }
}

/// Returns a base64 JPEG data URL thumbnail for a local video file, cached on disk via BLAKE3.
#[tauri::command]
pub async fn get_local_video_thumbnail(path: String) -> Result<Option<String>, String> {
    tauri::async_runtime::spawn_blocking(move || -> Result<Option<String>, String> {
        let trimmed = path.trim().to_owned();
        if trimmed.is_empty() {
            return Err("Video path must not be empty".to_owned());
        }
        let video_path = Path::new(&trimmed);
        if !video_path.is_file() {
            return Err("Video file does not exist".to_owned());
        }
        let Some(ext) = video_path.extension().and_then(|e| e.to_str()) else {
            return Err("File is not a supported video".to_owned());
        };
        if !is_library_video_ext(ext) {
            return Err("File is not a supported video".to_owned());
        }

        let meta = std::fs::metadata(video_path)
            .map_err(|e| format!("Failed to read video metadata: {e}"))?;
        let size = meta.len();
        let mtime_nanos = meta
            .modified()
            .ok()
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        let key = canonical_path_key(video_path);

        let mut hasher = blake3::Hasher::new();
        hasher.update(b"library-thumb-v1:");
        hasher.update(key.as_bytes());
        hasher.update(&size.to_le_bytes());
        hasher.update(&mtime_nanos.to_le_bytes());
        let hash = hasher.finalize().to_hex().to_string();

        let cache_dir = get_app_dir()?
            .join("data")
            .join("cache")
            .join("library_thumbs");
        std::fs::create_dir_all(&cache_dir)
            .map_err(|e| format!("Failed to create thumbnail cache directory: {e}"))?;
        let cache_path = cache_dir.join(format!("{hash}.jpg"));

        if let Some(cached) = read_cached_jpeg(&cache_path) {
            return Ok(Some(encode_jpeg_data_url(&cached)));
        }

        let ffmpeg = resolve_ffmpeg_path();
        let temp_path = cache_dir.join(format!("{hash}.{}.tmp.jpg", uuid::Uuid::new_v4()));

        let mut extracted = run_ffmpeg_thumb(&ffmpeg, &trimmed, "00:00:05", &temp_path)
            .then(|| read_cached_jpeg(&temp_path))
            .flatten();

        if extracted.is_none() {
            let _ = std::fs::remove_file(&temp_path);
            extracted = run_ffmpeg_thumb(&ffmpeg, &trimmed, "00:00:00", &temp_path)
                .then(|| read_cached_jpeg(&temp_path))
                .flatten();
        }

        let Some(bytes) = extracted else {
            let _ = std::fs::remove_file(&temp_path);
            return Ok(None);
        };

        if replace_file_atomic(&temp_path, &cache_path).is_err() {
            let _ = std::fs::remove_file(&temp_path);
        }

        Ok(Some(encode_jpeg_data_url(&bytes)))
    })
    .await
    .map_err(|e| format!("Thumbnail generation task failed: {e}"))?
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn matches_expected_video_extensions() {
        for ext in [
            "mp4", "MKV", "avi", "mov", "webm", "ts", "m2ts", "mts", "m4v", "flv", "wmv", "3gp",
            "mpeg", "mpg", "vob", "ogv", "divx", "asf",
        ] {
            assert!(is_library_video_ext(ext), "expected {ext} to match");
        }
        for ext in ["mp3", "srt", "jpg", "txt", "exe", "yuv"] {
            assert!(!is_library_video_ext(ext), "expected {ext} to be rejected");
        }
    }

    #[test]
    fn skips_system_hidden_and_node_modules_dirs() {
        assert!(should_skip_dir_name("$Recycle.Bin"));
        assert!(should_skip_dir_name("$RECYCLE.BIN"));
        assert!(should_skip_dir_name("System Volume Information"));
        assert!(should_skip_dir_name("node_modules"));
        assert!(should_skip_dir_name(".git"));
        assert!(!should_skip_dir_name("Movies"));
    }
}
