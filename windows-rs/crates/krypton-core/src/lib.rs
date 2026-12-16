pub mod build_config;
pub mod ipc;
pub mod paths;
pub mod preferences;
pub mod scanner;
pub mod shortcuts;
pub mod telemetry;
pub mod themes;

pub use build_config::{gateway_base_url, is_gateway_configured, is_sentry_configured};
pub use ipc::{IpcCommand, IpcServerHandle, SingleInstanceAcquire, SingleInstanceGuard};
pub use paths::{write_bytes_atomically, write_text_atomically, AppPaths};
pub use preferences::{
    Anime4KMode, Anime4KQuality, ApplicationPreferences, ControlButtonsPosition, DecoderPriority,
    DesktopLibraryState, DoubleTapGesture, HdrOutputMode, HdrToneMapProfile, HwDecoder, LoopMode,
    MediaLayoutMode, MediaViewMode, PlayerPreferences, PreferencesStore, ResumeMode,
    ScreenOrientation, SearchHistory, SeekbarStyle, SortBy, SortOrder, SubtitleFont,
    TelegramAccount, ThemeConfig, ThumbnailGenerationStrategy, VideoContentScale,
    WatchLaterEntry,
};
pub use scanner::{
    default_scan_roots, find_companion_subtitles, find_companion_thumbnail, format_file_size,
    is_audio_extension, is_audio_file, is_media_extension, is_media_file, is_subtitle_extension,
    is_subtitle_file, is_video_extension, is_video_file, natural_cmp, pretty_media_title,
    resolve_dropped_paths, scan_directories, spawn_background_scan, stable_path_id, DropResult,
    MediaKind, ScanResult, ScannedFolder, ScannedMediaItem, AUDIO_EXTENSIONS, MEDIA_EXTENSIONS,
    SUBTITLE_EXTENSIONS, THUMBNAIL_EXTENSIONS, VIDEO_EXTENSIONS,
};
pub use shortcuts::{KeyChord, ShortcutAction, ShortcutCatalog, ShortcutCategory, ShortcutSpec};
pub use telemetry::{
    capture_anyhow, capture_message, export_sanitized_dump_log, flush_telemetry, init_telemetry,
    is_sentry_enabled, normalize_sentry_dsn, recent_diagnostic_events, record_breadcrumb,
    resolve_sentry_dsn, scrub_sensitive_text, set_sentry_enabled, DiagnosticEvent,
    TelemetryGuard,
};
pub use themes::{
    decode_preference_value, encode_preference_value, export_theme_json, find_palette_by_id,
    import_theme_json, resolve_theme, MochaThemePalette, MochiTokens, ResolvedThemeColors,
    RgbColor, ThemeExportV1, MOCHI_PALETTES,
};
