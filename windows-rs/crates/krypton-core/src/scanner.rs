use crate::preferences::{SortBy, SortOrder};
use chrono::Utc;
use serde::{Deserialize, Serialize};
use std::cmp::Ordering;
use std::collections::{HashMap, HashSet};
use std::ffi::OsStr;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering as AtomicOrdering};
use std::sync::Arc;
use std::thread::JoinHandle;
use std::time::UNIX_EPOCH;

const MAX_SCAN_DEPTH: usize = 12;

/// All 21 supported video file extensions.
pub const VIDEO_EXTENSIONS: &[&str] = &[
    "mp4", "mkv", "webm", "mov", "avi", "flv", "m4v", "ts", "wmv", "mpg", "mpeg", "m2ts", "mts",
    "vob", "3gp", "3g2", "ogv", "rmvb", "asf", "divx", "f4v",
];

/// All 6 supported audio file extensions.
pub const AUDIO_EXTENSIONS: &[&str] = &["mp3", "flac", "m4a", "aac", "opus", "wav"];

/// Combined 27 supported media extensions (21 video + 6 audio).
pub const MEDIA_EXTENSIONS: &[&str] = &[
    "mp4", "mkv", "webm", "mov", "avi", "flv", "m4v", "ts", "wmv", "mpg", "mpeg", "m2ts", "mts",
    "vob", "3gp", "3g2", "ogv", "rmvb", "asf", "divx", "f4v", "mp3", "flac", "m4a", "aac", "opus",
    "wav",
];

/// Supported sidecar subtitle extensions.
pub const SUBTITLE_EXTENSIONS: &[&str] = &["srt", "ass", "ssa", "vtt", "sub", "ttml"];

/// Supported companion thumbnail extensions.
pub const THUMBNAIL_EXTENSIONS: &[&str] = &["jpg", "jpeg", "png", "webp"];

const IGNORED_DIR_NAMES: &[&str] = &[
    "$recycle.bin",
    "system volume information",
    "node_modules",
    ".git",
    "appdata",
    "__pycache__",
    "target",
];

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum MediaKind {
    Video,
    Audio,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ScannedMediaItem {
    pub id: i64,
    pub kind: MediaKind,
    pub path: PathBuf,
    pub parent_path: PathBuf,
    pub uri_string: String,
    pub name_with_extension: String,
    pub display_name: String,
    pub extension: String,
    pub size_bytes: u64,
    pub formatted_size: String,
    pub date_modified_ms: i64,
    pub playback_position_ms: i64,
    pub artwork_path: Option<PathBuf>,
    pub companion_subtitles: Vec<PathBuf>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ScannedFolder {
    pub name: String,
    pub path: PathBuf,
    pub parent_path: Option<PathBuf>,
    pub date_modified_ms: i64,
    pub total_size_bytes: u64,
    pub formatted_size: String,
    pub items: Vec<ScannedMediaItem>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ScanResult {
    pub items: Vec<ScannedMediaItem>,
    pub folders: Vec<ScannedFolder>,
    pub scanned_at_ms: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct DropResult {
    pub media: Vec<ScannedMediaItem>,
    pub subtitles: Vec<PathBuf>,
    pub folders: Vec<PathBuf>,
}

pub fn is_video_extension(ext: &str) -> bool {
    let clean = ext.trim().trim_start_matches('.');
    VIDEO_EXTENSIONS
        .iter()
        .any(|e| e.eq_ignore_ascii_case(clean))
}

pub fn is_audio_extension(ext: &str) -> bool {
    let clean = ext.trim().trim_start_matches('.');
    AUDIO_EXTENSIONS
        .iter()
        .any(|e| e.eq_ignore_ascii_case(clean))
}

pub fn is_media_extension(ext: &str) -> bool {
    is_video_extension(ext) || is_audio_extension(ext)
}

pub fn is_subtitle_extension(ext: &str) -> bool {
    let clean = ext.trim().trim_start_matches('.');
    SUBTITLE_EXTENSIONS
        .iter()
        .any(|e| e.eq_ignore_ascii_case(clean))
}

pub fn is_video_file(path: &Path) -> bool {
    path.extension()
        .and_then(OsStr::to_str)
        .is_some_and(is_video_extension)
}

pub fn is_audio_file(path: &Path) -> bool {
    path.extension()
        .and_then(OsStr::to_str)
        .is_some_and(is_audio_extension)
}

pub fn is_media_file(path: &Path) -> bool {
    path.extension()
        .and_then(OsStr::to_str)
        .is_some_and(is_media_extension)
}

pub fn is_subtitle_file(path: &Path) -> bool {
    path.extension()
        .and_then(OsStr::to_str)
        .is_some_and(is_subtitle_extension)
}

/// Resolves default Windows media folders (`Videos`, `Downloads`, `Desktop`, `Music`).
pub fn default_scan_roots() -> Vec<PathBuf> {
    let mut homes = Vec::new();
    for var in ["USERPROFILE", "HOME"] {
        if let Some(raw) = std::env::var_os(var) {
            let s = raw.to_string_lossy();
            let trimmed = s.trim();
            if !trimmed.is_empty() {
                homes.push(PathBuf::from(trimmed));
            }
        }
    }

    let mut roots = Vec::new();
    let mut seen = HashSet::new();
    for home in homes {
        for sub in ["Videos", "Downloads", "Desktop", "Music"] {
            let dir = home.join(sub);
            if dir.is_dir() {
                let norm = normalize_path(&dir.to_string_lossy());
                if seen.insert(norm) {
                    roots.push(dir);
                }
            }
        }
    }
    roots
}

/// Finds sidecar subtitle files sharing the media file's stem (`movie.srt`, `movie.en.ass`, etc.).
pub fn find_companion_subtitles(media_file: &Path) -> Vec<PathBuf> {
    let Some(parent) = media_file.parent() else {
        return Vec::new();
    };
    let Some(stem) = media_file.file_stem().and_then(OsStr::to_str) else {
        return Vec::new();
    };
    if stem.trim().is_empty() {
        return Vec::new();
    }
    let stem_lower = stem.to_ascii_lowercase();

    let mut found = Vec::new();
    let mut seen = HashSet::new();

    for ext in SUBTITLE_EXTENSIONS {
        let exact = parent.join(format!("{stem}.{ext}"));
        if exact.is_file() {
            let key = normalize_path(&exact.to_string_lossy());
            if seen.insert(key) {
                found.push(exact);
            }
        }
    }

    // Also match language-tagged sidecars like `movie.en.srt` or `movie.jpn.ass`
    if let Ok(entries) = fs::read_dir(parent) {
        for entry in entries.flatten() {
            let path = entry.path();
            if !path.is_file() || !is_subtitle_file(&path) {
                continue;
            }
            let Some(file_stem) = path.file_stem().and_then(OsStr::to_str) else {
                continue;
            };
            let file_stem_lower = file_stem.to_ascii_lowercase();
            if file_stem_lower == stem_lower
                || file_stem_lower.starts_with(&format!("{stem_lower}."))
            {
                let key = normalize_path(&path.to_string_lossy());
                if seen.insert(key) {
                    found.push(path);
                }
            }
        }
    }

    found.sort();
    found
}

/// Finds companion thumbnail artwork next to a media file (`file.mp4.thumb.jpg`, `file.jpg`, etc.).
pub fn find_companion_thumbnail(media_file: &Path) -> Option<PathBuf> {
    let parent = media_file.parent()?;
    let file_name = media_file.file_name()?.to_str()?;
    let stem = media_file.file_stem()?.to_str()?;

    let mut candidates = vec![
        parent.join(format!("{file_name}.thumb.jpg")),
        parent.join(format!("{file_name}.thumb.png")),
    ];
    for ext in THUMBNAIL_EXTENSIONS {
        candidates.push(parent.join(format!("{stem}.{ext}")));
    }

    candidates
        .into_iter()
        .find(|p| p.is_file() && fs::metadata(p).is_ok_and(|m| m.len() > 0))
}

pub fn file_to_scanned_item(
    file: &Path,
    watch_history: &HashMap<String, i64>,
) -> Option<ScannedMediaItem> {
    let ext = file
        .extension()
        .and_then(OsStr::to_str)?
        .to_ascii_lowercase();
    let kind = if is_video_extension(&ext) {
        MediaKind::Video
    } else if is_audio_extension(&ext) {
        MediaKind::Audio
    } else {
        return None;
    };

    let abs_path = fs::canonicalize(file).unwrap_or_else(|_| file.to_path_buf());
    let path_str = abs_path.to_string_lossy().to_string();
    let uri_string = path_to_file_uri(&abs_path);
    let meta = fs::metadata(&abs_path).ok();
    let size_bytes = meta.as_ref().map(|m| m.len()).unwrap_or(0);
    let date_modified_ms = meta
        .as_ref()
        .and_then(|m| m.modified().ok())
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0);

    let playback_position_ms = watch_history
        .get(&uri_string)
        .or_else(|| watch_history.get(&path_str))
        .copied()
        .unwrap_or(0);

    let name_with_extension = abs_path
        .file_name()
        .and_then(OsStr::to_str)
        .unwrap_or("")
        .to_string();
    let stem = abs_path
        .file_stem()
        .and_then(OsStr::to_str)
        .unwrap_or(&name_with_extension);

    Some(ScannedMediaItem {
        id: stable_path_id(&abs_path),
        kind,
        parent_path: abs_path
            .parent()
            .map(Path::to_path_buf)
            .unwrap_or_default(),
        uri_string,
        display_name: pretty_media_title(stem),
        name_with_extension,
        extension: ext,
        size_bytes,
        formatted_size: format_file_size(size_bytes),
        date_modified_ms,
        playback_position_ms,
        artwork_path: find_companion_thumbnail(&abs_path),
        companion_subtitles: find_companion_subtitles(&abs_path),
        path: abs_path,
    })
}

/// Scans `roots` synchronously, pruning excluded/ignored dirs and symlink cycles,
/// and groups/sorts items into `ScanResult`.
pub fn scan_directories(
    roots: &[PathBuf],
    excluded_folders: &[String],
    watch_history: &HashMap<String, i64>,
    sort_by: SortBy,
    sort_order: SortOrder,
) -> ScanResult {
    scan_directories_with_cancel(
        roots,
        excluded_folders,
        watch_history,
        sort_by,
        sort_order,
        None,
    )
}

pub fn scan_directories_with_cancel(
    roots: &[PathBuf],
    excluded_folders: &[String],
    watch_history: &HashMap<String, i64>,
    sort_by: SortBy,
    sort_order: SortOrder,
    cancel: Option<&AtomicBool>,
) -> ScanResult {
    let excluded_normalized: HashSet<String> = excluded_folders
        .iter()
        .map(|s| normalize_path(s))
        .filter(|s| !s.is_empty())
        .collect();

    let mut dedup_roots = Vec::new();
    let mut seen_roots = HashSet::new();
    for r in roots {
        if r.is_dir() {
            let norm = normalize_path(&r.to_string_lossy());
            if seen_roots.insert(norm) {
                dedup_roots.push(r.clone());
            }
        }
    }

    let mut visited_dirs = HashSet::new();
    let mut seen_media = HashSet::new();
    let mut items = Vec::new();

    for root in &dedup_roots {
        if cancel.is_some_and(|c| c.load(AtomicOrdering::Relaxed)) {
            break;
        }
        scan_dir_recursive(
            root,
            &excluded_normalized,
            &mut visited_dirs,
            &mut seen_media,
            watch_history,
            &mut items,
            0,
            cancel,
        );
    }

    items.sort_by(|a, b| compare_items(a, b, sort_by, sort_order));

    let mut by_folder: HashMap<PathBuf, Vec<ScannedMediaItem>> = HashMap::new();
    for item in &items {
        if !item.parent_path.as_os_str().is_empty() {
            by_folder
                .entry(item.parent_path.clone())
                .or_default()
                .push(item.clone());
        }
    }

    let mut folders: Vec<ScannedFolder> = by_folder
        .into_iter()
        .map(|(dir_path, mut folder_items)| {
            folder_items.sort_by(|a, b| compare_items(a, b, sort_by, sort_order));
            let total_size_bytes: u64 = folder_items.iter().map(|i| i.size_bytes).sum();
            let date_modified_ms = fs::metadata(&dir_path)
                .ok()
                .and_then(|m| m.modified().ok())
                .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                .map(|d| d.as_millis() as i64)
                .filter(|&ms| ms > 0)
                .unwrap_or_else(|| {
                    folder_items
                        .iter()
                        .map(|i| i.date_modified_ms)
                        .max()
                        .unwrap_or(0)
                });
            let name = dir_path
                .file_name()
                .and_then(OsStr::to_str)
                .filter(|s| !s.is_empty())
                .map(str::to_string)
                .unwrap_or_else(|| dir_path.to_string_lossy().to_string());
            let parent_path = dir_path.parent().map(Path::to_path_buf);
            ScannedFolder {
                name,
                path: dir_path,
                parent_path,
                date_modified_ms,
                total_size_bytes,
                formatted_size: format_file_size(total_size_bytes),
                items: folder_items,
            }
        })
        .collect();

    folders.sort_by(|a, b| compare_folders(a, b, sort_by, sort_order));

    ScanResult {
        items,
        folders,
        scanned_at_ms: Utc::now().timestamp_millis(),
    }
}

/// Spawns a background thread to scan `roots`, invoking `on_complete` when finished.
pub fn spawn_background_scan<F>(
    roots: Vec<PathBuf>,
    excluded_folders: Vec<String>,
    watch_history: HashMap<String, i64>,
    sort_by: SortBy,
    sort_order: SortOrder,
    cancel: Option<Arc<AtomicBool>>,
    on_complete: F,
) -> std::io::Result<JoinHandle<ScanResult>>
where
    F: FnOnce(&ScanResult) + Send + 'static,
{
    std::thread::Builder::new()
        .name("krypton-media-scanner".to_string())
        .spawn(move || {
            let result = scan_directories_with_cancel(
                &roots,
                &excluded_folders,
                &watch_history,
                sort_by,
                sort_order,
                cancel.as_deref(),
            );
            on_complete(&result);
            result
        })
}

#[allow(clippy::too_many_arguments)]
fn scan_dir_recursive(
    dir: &Path,
    excluded_normalized: &HashSet<String>,
    visited_dirs: &mut HashSet<String>,
    seen_media: &mut HashSet<String>,
    watch_history: &HashMap<String, i64>,
    out_items: &mut Vec<ScannedMediaItem>,
    depth: usize,
    cancel: Option<&AtomicBool>,
) {
    if depth > MAX_SCAN_DEPTH || !dir.is_dir() {
        return;
    }
    if cancel.is_some_and(|c| c.load(AtomicOrdering::Relaxed)) {
        return;
    }

    if let Some(name) = dir.file_name().and_then(OsStr::to_str) {
        let lower_name = name.to_ascii_lowercase();
        if lower_name.starts_with('.') || IGNORED_DIR_NAMES.contains(&lower_name.as_str()) {
            return;
        }
    }

    let dir_norm = normalize_path(&dir.to_string_lossy());
    if is_excluded_path(&dir_norm, excluded_normalized) {
        return;
    }

    let canonical = fs::canonicalize(dir).unwrap_or_else(|_| dir.to_path_buf());
    if !visited_dirs.insert(normalize_path(&canonical.to_string_lossy())) {
        return;
    }

    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        if cancel.is_some_and(|c| c.load(AtomicOrdering::Relaxed)) {
            break;
        }
        let path = entry.path();
        if path.is_dir() {
            scan_dir_recursive(
                &path,
                excluded_normalized,
                visited_dirs,
                seen_media,
                watch_history,
                out_items,
                depth + 1,
                cancel,
            );
        } else if path.is_file() && is_media_file(&path) {
            let norm = normalize_path(&path.to_string_lossy());
            if seen_media.insert(norm) {
                if let Some(item) = file_to_scanned_item(&path, watch_history) {
                    out_items.push(item);
                }
            }
        }
    }
}

/// Resolves dragged-and-dropped or CLI file/folder paths into media items, subtitles, and folders.
pub fn resolve_dropped_paths(
    raw_paths: &[String],
    excluded_folders: &[String],
    watch_history: &HashMap<String, i64>,
) -> DropResult {
    let excluded_normalized: HashSet<String> = excluded_folders
        .iter()
        .map(|s| normalize_path(s))
        .filter(|s| !s.is_empty())
        .collect();

    let mut result = DropResult::default();
    let mut visited_dirs = HashSet::new();
    let mut seen_media = HashSet::new();
    let mut seen_subs = HashSet::new();

    for raw in raw_paths {
        let Some(path) = parse_raw_path(raw) else {
            continue;
        };
        if !path.exists() {
            continue;
        }
        if path.is_dir() {
            result.folders.push(path.clone());
            scan_dropped_dir(
                &path,
                &excluded_normalized,
                &mut visited_dirs,
                &mut seen_media,
                &mut seen_subs,
                watch_history,
                &mut result,
                0,
            );
        } else if path.is_file() {
            if is_media_file(&path) {
                let norm = normalize_path(&path.to_string_lossy());
                if seen_media.insert(norm) {
                    if let Some(item) = file_to_scanned_item(&path, watch_history) {
                        result.media.push(item);
                    }
                }
            } else if is_subtitle_file(&path) {
                let norm = normalize_path(&path.to_string_lossy());
                if seen_subs.insert(norm) {
                    result.subtitles.push(path);
                }
            }
        }
    }

    result
}

#[allow(clippy::too_many_arguments)]
fn scan_dropped_dir(
    dir: &Path,
    excluded_normalized: &HashSet<String>,
    visited_dirs: &mut HashSet<String>,
    seen_media: &mut HashSet<String>,
    seen_subs: &mut HashSet<String>,
    watch_history: &HashMap<String, i64>,
    out: &mut DropResult,
    depth: usize,
) {
    if depth > MAX_SCAN_DEPTH || !dir.is_dir() {
        return;
    }
    let dir_norm = normalize_path(&dir.to_string_lossy());
    if is_excluded_path(&dir_norm, excluded_normalized) {
        return;
    }
    let canonical = fs::canonicalize(dir).unwrap_or_else(|_| dir.to_path_buf());
    if !visited_dirs.insert(normalize_path(&canonical.to_string_lossy())) {
        return;
    }
    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        let path = entry.path();
        if path.is_dir() {
            scan_dropped_dir(
                &path,
                excluded_normalized,
                visited_dirs,
                seen_media,
                seen_subs,
                watch_history,
                out,
                depth + 1,
            );
        } else if path.is_file() {
            if is_media_file(&path) {
                let norm = normalize_path(&path.to_string_lossy());
                if seen_media.insert(norm) {
                    if let Some(item) = file_to_scanned_item(&path, watch_history) {
                        out.media.push(item);
                    }
                }
            } else if is_subtitle_file(&path) {
                let norm = normalize_path(&path.to_string_lossy());
                if seen_subs.insert(norm) {
                    out.subtitles.push(path);
                }
            }
        }
    }
}

fn parse_raw_path(raw: &str) -> Option<PathBuf> {
    let cleaned = raw.trim().trim_matches(&['"', '\''][..]);
    if cleaned.is_empty() {
        return None;
    }
    if let Some(rest) = cleaned.strip_prefix("file:///") {
        // Windows `file:///C:/...` vs POSIX `file:///home/...`
        let decoded = percent_decode_basic(rest);
        if cfg!(windows) || decoded.chars().nth(1) == Some(':') {
            return Some(PathBuf::from(decoded));
        }
        return Some(PathBuf::from(format!("/{decoded}")));
    }
    Some(PathBuf::from(cleaned))
}

fn percent_decode_basic(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let (Some(h), Some(l)) = (
                (bytes[i + 1] as char).to_digit(16),
                (bytes[i + 2] as char).to_digit(16),
            ) {
                out.push(((h << 4) | l) as u8);
                i += 3;
                continue;
            }
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

fn path_to_file_uri(path: &Path) -> String {
    let raw = path.to_string_lossy().replace('\\', "/");
    if raw.starts_with('/') {
        format!("file://{raw}")
    } else {
        format!("file:///{raw}")
    }
}

fn is_excluded_path(dir_norm: &str, excluded: &HashSet<String>) -> bool {
    excluded
        .iter()
        .any(|excl| dir_norm == excl || dir_norm.starts_with(&format!("{excl}/")))
}

fn normalize_path(path: &str) -> String {
    path.trim()
        .replace('\\', "/")
        .trim_end_matches('/')
        .to_ascii_lowercase()
}

/// FNV-1a 64-bit hash masked to positive `i64`, matching `DesktopMediaScanner.stablePathId`.
pub fn stable_path_id(path: &Path) -> i64 {
    let norm = normalize_path(&path.to_string_lossy());
    let mut hash: u64 = 0xcbf2_9ce4_8422_2325;
    for ch in norm.encode_utf16() {
        hash ^= ch as u64;
        hash = hash.wrapping_mul(0x0000_0100_0000_01b3);
    }
    (hash & (i64::MAX as u64)) as i64
}

pub fn format_file_size(bytes: u64) -> String {
    if bytes == 0 {
        return "0 B".to_string();
    }
    let kb = bytes as f64 / 1024.0;
    let mb = kb / 1024.0;
    let gb = mb / 1024.0;
    if gb >= 1.0 {
        format!("{gb:.2} GB")
    } else if mb >= 1.0 {
        format!("{mb:.2} MB")
    } else if kb >= 1.0 {
        format!("{kb:.0} KB")
    } else {
        format!("{bytes} B")
    }
}

pub fn pretty_media_title(raw: &str) -> String {
    let replaced = raw.replace(['.', '_'], " ");
    replaced
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}

/// Natural alphanumeric comparator matching `Sort.kt`.
pub fn natural_cmp(a: &str, b: &str) -> Ordering {
    let a_bytes = a.as_bytes();
    let b_bytes = b.as_bytes();
    let mut ia = 0;
    let mut ib = 0;

    while ia < a_bytes.len() && ib < b_bytes.len() {
        let ca = a_bytes[ia];
        let cb = b_bytes[ib];
        if ca.is_ascii_digit() && cb.is_ascii_digit() {
            let start_a = ia;
            while ia < a_bytes.len() && a_bytes[ia].is_ascii_digit() {
                ia += 1;
            }
            let start_b = ib;
            while ib < b_bytes.len() && b_bytes[ib].is_ascii_digit() {
                ib += 1;
            }
            let num_a = &a_bytes[start_a..ia];
            let num_b = &b_bytes[start_b..ib];
            match num_a.len().cmp(&num_b.len()) {
                Ordering::Equal => match num_a.cmp(num_b) {
                    Ordering::Equal => continue,
                    ord => return ord,
                },
                ord => return ord,
            }
        } else {
            let la = ca.to_ascii_lowercase();
            let lb = cb.to_ascii_lowercase();
            match la.cmp(&lb) {
                Ordering::Equal => {
                    ia += 1;
                    ib += 1;
                }
                ord => return ord,
            }
        }
    }

    a_bytes.len().cmp(&b_bytes.len())
}

fn compare_items(
    a: &ScannedMediaItem,
    b: &ScannedMediaItem,
    sort_by: SortBy,
    sort_order: SortOrder,
) -> Ordering {
    let base = match sort_by {
        SortBy::Title | SortBy::Length => natural_cmp(&a.display_name, &b.display_name),
        SortBy::Path => natural_cmp(&a.path.to_string_lossy(), &b.path.to_string_lossy()),
        SortBy::Size => a
            .size_bytes
            .cmp(&b.size_bytes)
            .then_with(|| natural_cmp(&a.display_name, &b.display_name)),
        SortBy::Date => a
            .date_modified_ms
            .cmp(&b.date_modified_ms)
            .then_with(|| natural_cmp(&a.display_name, &b.display_name)),
    };
    match sort_order {
        SortOrder::Ascending => base,
        SortOrder::Descending => base.reverse(),
    }
}

fn compare_folders(
    a: &ScannedFolder,
    b: &ScannedFolder,
    sort_by: SortBy,
    sort_order: SortOrder,
) -> Ordering {
    let base = match sort_by {
        SortBy::Title => natural_cmp(&a.name, &b.name),
        SortBy::Length => a
            .items
            .len()
            .cmp(&b.items.len())
            .then_with(|| natural_cmp(&a.name, &b.name)),
        SortBy::Path => natural_cmp(&a.path.to_string_lossy(), &b.path.to_string_lossy()),
        SortBy::Size => a
            .total_size_bytes
            .cmp(&b.total_size_bytes)
            .then_with(|| natural_cmp(&a.name, &b.name)),
        SortBy::Date => a
            .date_modified_ms
            .cmp(&b.date_modified_ms)
            .then_with(|| natural_cmp(&a.name, &b.name)),
    };
    match sort_order {
        SortOrder::Ascending => base,
        SortOrder::Descending => base.reverse(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use uuid::Uuid;

    #[test]
    fn all_27_media_and_6_subtitle_extensions_match() {
        assert_eq!(MEDIA_EXTENSIONS.len(), 27);
        assert_eq!(SUBTITLE_EXTENSIONS.len(), 6);

        let expected_27 = [
            "mp4", "mkv", "webm", "mov", "avi", "flv", "m4v", "ts", "wmv", "mpg", "mpeg", "m2ts",
            "mts", "vob", "3gp", "3g2", "ogv", "rmvb", "asf", "divx", "f4v", "mp3", "flac", "m4a",
            "aac", "opus", "wav",
        ];
        for ext in expected_27 {
            assert!(is_media_extension(ext), "missing extension {ext}");
            assert!(
                is_media_extension(&ext.to_ascii_uppercase()),
                "case-insensitive match failed for {ext}"
            );
        }
        assert!(!is_media_extension("txt"));
        assert!(!is_media_extension("exe"));

        for sub in ["srt", "ass", "ssa", "vtt", "sub", "ttml"] {
            assert!(is_subtitle_extension(sub), "missing sub ext {sub}");
        }
    }

    #[test]
    fn scanner_discovers_media_sidecar_subtitles_and_thumbnails() {
        let root = std::env::temp_dir().join(format!("krypton_scan_test_{}", Uuid::new_v4()));
        let show_dir = root.join("Anime");
        let ignored_dir = root.join("node_modules");
        fs::create_dir_all(&show_dir).unwrap();
        fs::create_dir_all(&ignored_dir).unwrap();

        fs::write(show_dir.join("Episode.02.mkv"), b"video2").unwrap();
        fs::write(show_dir.join("Episode.10.mp4"), b"video10").unwrap();
        fs::write(show_dir.join("Episode.02.srt"), b"1\n00:00:00,000 --> 00:00:01,000\nhi\n")
            .unwrap();
        fs::write(show_dir.join("Episode.02.en.ass"), b"[Script Info]").unwrap();
        fs::write(show_dir.join("Episode.02.jpg"), b"thumb_bytes").unwrap();
        fs::write(show_dir.join("ost.flac"), b"audio").unwrap();
        fs::write(ignored_dir.join("junk.mp4"), b"ignored").unwrap();

        let mut history = HashMap::new();
        let ep2_canon = fs::canonicalize(show_dir.join("Episode.02.mkv")).unwrap();
        history.insert(ep2_canon.to_string_lossy().to_string(), 123_000);

        let res = scan_directories(
            std::slice::from_ref(&root),
            &[],
            &history,
            SortBy::Title,
            SortOrder::Ascending,
        );

        assert_eq!(res.items.len(), 3);
        assert_eq!(res.folders.len(), 1);
        // Natural ordering: Episode 02 before Episode 10
        assert_eq!(res.items[0].name_with_extension, "Episode.02.mkv");
        assert_eq!(res.items[0].playback_position_ms, 123_000);
        assert!(res.items[0].artwork_path.is_some());
        assert_eq!(res.items[0].companion_subtitles.len(), 2);
        assert_eq!(res.items[1].name_with_extension, "Episode.10.mp4");
        assert_eq!(res.items[2].kind, MediaKind::Audio);

        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn background_scan_executes_and_returns_results() {
        let root = std::env::temp_dir().join(format!("krypton_bg_scan_{}", Uuid::new_v4()));
        fs::create_dir_all(&root).unwrap();
        fs::write(root.join("track.opus"), b"opus").unwrap();

        let done = Arc::new(AtomicBool::new(false));
        let done_clone = Arc::clone(&done);
        let handle = spawn_background_scan(
            vec![root.clone()],
            Vec::new(),
            HashMap::new(),
            SortBy::Title,
            SortOrder::Ascending,
            None,
            move |res| {
                assert_eq!(res.items.len(), 1);
                done_clone.store(true, AtomicOrdering::SeqCst);
            },
        )
        .unwrap();

        let res = handle.join().unwrap();
        assert_eq!(res.items.len(), 1);
        assert!(done.load(AtomicOrdering::SeqCst));

        let _ = fs::remove_dir_all(&root);
    }
}
