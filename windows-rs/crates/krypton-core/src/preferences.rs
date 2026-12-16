use crate::paths::write_text_atomically;
use chrono::Utc;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeSet, HashMap};
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};

pub const MAX_WATCH_HISTORY_ENTRIES: usize = 2000;
pub const MAX_SEARCH_HISTORY_ENTRIES: usize = 5;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum SortBy {
    #[default]
    Title,
    Length,
    Path,
    Size,
    Date,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum SortOrder {
    #[default]
    Ascending,
    Descending,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ThemeConfig {
    System,
    Off,
    #[default]
    On,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum MediaViewMode {
    FolderTree,
    #[default]
    Folders,
    Videos,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum MediaLayoutMode {
    #[default]
    List,
    Grid,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ThumbnailGenerationStrategy {
    FirstFrame,
    #[default]
    FrameAtPercentage,
    Hybrid,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ResumeMode {
    #[default]
    Yes,
    No,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ScreenOrientation {
    Automatic,
    Landscape,
    LandscapeReverse,
    LandscapeAuto,
    #[default]
    Portrait,
    VideoOrientation,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum VideoContentScale {
    #[default]
    BestFit,
    Stretch,
    Crop,
    HundredPercent,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum LoopMode {
    #[default]
    Off,
    One,
    All,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum DoubleTapGesture {
    PlayPause,
    FastForwardAndRewind,
    #[default]
    Both,
    None,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ControlButtonsPosition {
    #[default]
    Left,
    Right,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum SubtitleFont {
    #[default]
    Default,
    Monospace,
    SansSerif,
    Serif,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum DecoderPriority {
    #[default]
    PreferDevice,
    PreferApp,
    DeviceOnly,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum HwDecoder {
    #[default]
    Auto,
    D3d11va,
    Dxva2,
    Nvdec,
    Vulkan,
    Software,
}

impl HwDecoder {
    pub const fn mpv_hwdec_option(self) -> &'static str {
        match self {
            Self::Auto => "d3d11va-copy,dxva2-copy,auto-copy,no",
            Self::D3d11va => "d3d11va-copy,no",
            Self::Dxva2 => "dxva2-copy,no",
            Self::Nvdec => "nvdec-copy,d3d11va-copy,no",
            Self::Vulkan => "vulkan-copy,d3d11va-copy,no",
            Self::Software => "no",
        }
    }

    pub const fn display_name(self) -> &'static str {
        match self {
            Self::Auto => "Auto (D3D11VA / DXVA2)",
            Self::D3d11va => "D3D11VA",
            Self::Dxva2 => "DXVA2",
            Self::Nvdec => "NVDEC (CUDA)",
            Self::Vulkan => "Vulkan Video",
            Self::Software => "Software (CPU)",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Anime4KQuality {
    Fast,
    #[default]
    Balanced,
    High,
}

impl Anime4KQuality {
    pub const fn suffix(self) -> &'static str {
        match self {
            Self::Fast => "S",
            Self::Balanced => "M",
            Self::High => "L",
        }
    }

    pub const fn display_name(self) -> &'static str {
        match self {
            Self::Fast => "Fast",
            Self::Balanced => "Balanced",
            Self::High => "High",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Anime4KMode {
    #[default]
    Off,
    A,
    B,
    C,
    APlus,
    BPlus,
    CPlus,
    #[serde(rename = "ARTCNN")]
    ArtCnn,
}

impl Anime4KMode {
    pub const ALL: &'static [Self] = &[
        Self::Off,
        Self::A,
        Self::B,
        Self::C,
        Self::APlus,
        Self::BPlus,
        Self::CPlus,
        Self::ArtCnn,
    ];

    pub const fn display_name(self) -> &'static str {
        match self {
            Self::Off => "Off",
            Self::A => "Mode A (Restore + Upscale)",
            Self::B => "Mode B (Soft Restore + Upscale)",
            Self::C => "Mode C (Denoise + Upscale)",
            Self::APlus => "Mode A+A (Heavy Restore)",
            Self::BPlus => "Mode B+B (Heavy Soft)",
            Self::CPlus => "Mode C+A (Denoise + Restore)",
            Self::ArtCnn => "ArtCNN",
        }
    }

    pub fn next(self) -> Self {
        let idx = Self::ALL.iter().position(|&m| m == self).unwrap_or(0);
        Self::ALL[(idx + 1) % Self::ALL.len()]
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum HdrOutputMode {
    #[default]
    Off,
    Linear,
    Pq,
    Hlg,
    #[serde(rename = "BT2020")]
    Bt2020,
}

impl HdrOutputMode {
    pub const fn display_name(self) -> &'static str {
        match self {
            Self::Off => "Auto / SDR",
            Self::Linear => "HDR Linear",
            Self::Pq => "HDR10 (PQ)",
            Self::Hlg => "HLG",
            Self::Bt2020 => "Wide Gamut (BT.2020)",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum HdrToneMapProfile {
    #[default]
    Off,
    #[serde(rename = "BT2390")]
    Bt2390,
    #[serde(rename = "BT2446A")]
    Bt2446a,
    #[serde(rename = "ST2094_10")]
    St2094_10,
    Reinhard,
}

impl HdrToneMapProfile {
    pub const fn shader_relative_paths(self) -> &'static [&'static str] {
        match self {
            Self::Off => &[],
            Self::Bt2390 => &[
                "hdr-toys/transfer-function/pq_inv.glsl",
                "hdr-toys/utils/transform.glsl",
                "hdr-toys/tone-mapping/bt2390.glsl",
                "hdr-toys/gamut-mapping/bottosson.glsl",
                "hdr-toys/transfer-function/bt1886.glsl",
            ],
            Self::Bt2446a => &[
                "hdr-toys/transfer-function/pq_inv.glsl",
                "hdr-toys/utils/transform.glsl",
                "hdr-toys/tone-mapping/bt2446a.glsl",
                "hdr-toys/gamut-mapping/bottosson.glsl",
                "hdr-toys/transfer-function/bt1886.glsl",
            ],
            Self::St2094_10 => &[
                "hdr-toys/transfer-function/pq_inv.glsl",
                "hdr-toys/utils/transform.glsl",
                "hdr-toys/tone-mapping/st2094-10.glsl",
                "hdr-toys/gamut-mapping/jedypod.glsl",
                "hdr-toys/transfer-function/bt1886.glsl",
            ],
            Self::Reinhard => &[
                "hdr-toys/transfer-function/pq_inv.glsl",
                "hdr-toys/utils/transform.glsl",
                "hdr-toys/tone-mapping/reinhard.glsl",
                "hdr-toys/gamut-mapping/clip.glsl",
                "hdr-toys/transfer-function/bt1886.glsl",
            ],
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum SeekbarStyle {
    #[default]
    Standard,
    Wavy,
    Thick,
    #[serde(alias = "SLIM")]
    Simple,
}

impl SeekbarStyle {
    pub fn from_pref_str(raw: &str) -> Self {
        match raw.trim().to_ascii_uppercase().as_str() {
            "WAVY" => Self::Wavy,
            "THICK" => Self::Thick,
            "SIMPLE" | "SLIM" => Self::Simple,
            _ => Self::Standard,
        }
    }

    pub const fn as_pref_str(self) -> &'static str {
        match self {
            Self::Standard => "STANDARD",
            Self::Wavy => "WAVY",
            Self::Thick => "THICK",
            Self::Simple => "SIMPLE",
        }
    }
}

/// Persistent application preferences matching `ApplicationPreferences.kt` JSON schema (`app_preferences.json`).
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct ApplicationPreferences {
    pub sort_by: SortBy,
    pub sort_order: SortOrder,
    pub theme_config: ThemeConfig,
    pub use_high_contrast_dark_theme: bool,
    pub use_dynamic_colors: bool,
    pub mark_last_played_media: bool,
    pub exclude_folders: Vec<String>,
    pub media_view_mode: MediaViewMode,
    pub media_layout_mode: MediaLayoutMode,

    // Fields
    pub show_duration_field: bool,
    pub show_extension_field: bool,
    pub show_path_field: bool,
    pub show_resolution_field: bool,
    pub show_size_field: bool,
    pub show_thumbnail_field: bool,
    pub show_played_progress: bool,

    // Thumbnail generation
    pub thumbnail_generation_strategy: ThumbnailGenerationStrategy,
    pub thumbnail_frame_position: f32,

    // Dynamic theme & expressive styling
    pub custom_theme_value: String,
    pub random_theme_on_startup: bool,
    pub pure_black: bool,
    pub enable_mesh_background: bool,
    pub disable_blur: bool,
    pub blur_radius: f32,
    pub use_system_font: bool,
    pub player_design_style: String,
    pub player_background_style: String,
    pub hide_player_thumbnail: bool,
    pub player_buttons_style: String,
    pub player_slider_style: String,
    pub smart_trimmer: bool,
    pub max_song_cache_size: i32,
    pub max_image_cache_size: i32,
    pub download_directory: String,
    pub download_extract_audio: bool,
    pub download_video_resolution: i32,
    pub download_video_format: i32,
    pub download_subtitles: bool,
    pub download_embed_subtitles: bool,
    pub download_subtitle_language: String,
    pub download_use_aria2c: bool,
    pub download_use_archive: bool,
    pub download_proxy_enabled: bool,
    pub download_proxy_url: String,
    pub download_audio_format: String,
    pub download_allow_playlist: bool,
    pub download_embed_thumbnail: bool,
    pub download_custom_arguments: String,
    pub download_max_concurrent: i32,
    pub download_aria2c_connections: i32,
    pub download_network_restriction: String,
    pub download_sponsor_block_enabled: bool,
    pub download_sleep_interval: i32,
    pub download_player_client: String,
    pub metadata_provider: String,
    pub navigation_bar_style: String,

    // Crash reporting & privacy consent (Rust native client)
    pub sentry_enabled: bool,
    pub crash_consent_prompted: bool,
}

impl Default for ApplicationPreferences {
    fn default() -> Self {
        Self {
            sort_by: SortBy::Title,
            sort_order: SortOrder::Ascending,
            theme_config: ThemeConfig::On,
            use_high_contrast_dark_theme: true,
            use_dynamic_colors: false,
            mark_last_played_media: true,
            exclude_folders: Vec::new(),
            media_view_mode: MediaViewMode::Folders,
            media_layout_mode: MediaLayoutMode::List,
            show_duration_field: true,
            show_extension_field: false,
            show_path_field: true,
            show_resolution_field: false,
            show_size_field: false,
            show_thumbnail_field: true,
            show_played_progress: true,
            thumbnail_generation_strategy: ThumbnailGenerationStrategy::FrameAtPercentage,
            thumbnail_frame_position: 0.33,
            custom_theme_value: String::new(),
            random_theme_on_startup: false,
            pure_black: true,
            enable_mesh_background: false,
            disable_blur: false,
            blur_radius: 36.0,
            use_system_font: false,
            player_design_style: "V4".to_string(),
            player_background_style: "DEFAULT".to_string(),
            hide_player_thumbnail: false,
            player_buttons_style: "DEFAULT".to_string(),
            player_slider_style: "STANDARD".to_string(),
            smart_trimmer: false,
            max_song_cache_size: 1024,
            max_image_cache_size: 512,
            download_directory: String::new(),
            download_extract_audio: false,
            download_video_resolution: 3,
            download_video_format: 0,
            download_subtitles: false,
            download_embed_subtitles: true,
            download_subtitle_language: "en".to_string(),
            download_use_aria2c: true,
            download_use_archive: true,
            download_proxy_enabled: false,
            download_proxy_url: String::new(),
            download_audio_format: "mp3".to_string(),
            download_allow_playlist: false,
            download_embed_thumbnail: true,
            download_custom_arguments: String::new(),
            download_max_concurrent: 5,
            download_aria2c_connections: 16,
            download_network_restriction: "ANY".to_string(),
            download_sponsor_block_enabled: false,
            download_sleep_interval: 0,
            download_player_client: "default".to_string(),
            metadata_provider: "TMDB".to_string(),
            navigation_bar_style: "CURVED_DOCK".to_string(),
            sentry_enabled: true,
            crash_consent_prompted: false,
        }
    }
}

impl ApplicationPreferences {
    pub fn seekbar_style(&self) -> SeekbarStyle {
        SeekbarStyle::from_pref_str(&self.player_slider_style)
    }

    pub fn set_seekbar_style(&mut self, style: SeekbarStyle) {
        self.player_slider_style = style.as_pref_str().to_string();
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase", default)]
pub struct TelegramAccount {
    pub token: String,
    pub user_id: i64,
    pub username: String,
    pub first_name: String,
    pub profile_photo: String,
    pub bot_token: String,
    pub api_id: i32,
    pub api_hash: String,
    pub phone_number: String,
    pub is_phone_auth: bool,
    pub added_at: i64,
}

/// Persistent player preferences matching `PlayerPreferences.kt` JSON schema (`player_preferences.json`).
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct PlayerPreferences {
    pub resume: ResumeMode,
    pub remember_player_brightness: bool,
    pub player_brightness: f32,
    pub min_duration_for_fast_seek: i64,
    pub remember_selections: bool,
    pub player_screen_orientation: ScreenOrientation,
    pub player_video_zoom: VideoContentScale,
    pub default_playback_speed: f32,
    pub autoplay: bool,
    pub auto_pip: bool,
    pub auto_background_play: bool,
    pub loop_mode: LoopMode,

    // Controls
    pub use_swipe_controls: bool,
    pub enable_volume_swipe_gesture: bool,
    pub enable_brightness_swipe_gesture: bool,
    pub use_seek_controls: bool,
    pub use_zoom_controls: bool,
    pub enable_pan_gesture: bool,
    pub double_tap_gesture: DoubleTapGesture,
    pub use_long_press_controls: bool,
    pub long_press_controls_speed: f32,
    pub seek_increment: i32,
    pub seek_sensitivity: f32,
    pub volume_gesture_sensitivity: f32,
    pub brightness_gesture_sensitivity: f32,

    // Player Interface
    pub controller_auto_hide_timeout: i32,
    pub control_buttons_position: ControlButtonsPosition,
    pub hide_player_buttons_background: bool,
    pub use_material_you_controls: bool,
    pub show_seekbar_thumbnails: bool,

    // Audio
    pub preferred_audio_language: String,
    pub pause_on_headset_disconnect: bool,
    pub require_audio_focus: bool,
    pub show_system_volume_panel: bool,
    pub enable_volume_boost: bool,

    // Subtitles
    pub use_system_caption_style: bool,
    pub preferred_subtitle_language: String,
    pub subtitle_text_encoding: String,
    pub subtitle_text_size: i32,
    pub subtitle_background: bool,
    pub subtitle_font: SubtitleFont,
    pub subtitle_text_bold: bool,
    pub apply_embedded_styles: bool,
    pub auto_apply_downloaded_subtitles: bool,
    pub auto_search_online_subtitles: bool,
    pub subtitle_translation_target_lang: String,
    pub subtitle_translation_engine: String,

    // Lyrics
    pub lyrics_mode: String,
    pub lyrics_text_size: i32,
    pub lyrics_line_spacing: f32,
    pub lyrics_line_blur: bool,
    pub lyrics_auto_scroll: bool,
    pub lyrics_click_to_seek: bool,
    pub lyrics_sync_offset: i32,
    pub lyrics_romanize: bool,
    pub enable_lrc_lib: bool,
    pub enable_kugou: bool,
    pub enable_better_lyrics: bool,
    pub enable_paxsenix: bool,
    pub enable_net_ease: bool,

    // Decoder
    pub decoder_priority: DecoderPriority,

    // Onboarding
    pub onboarding_completed: bool,

    // Telegram Cloud Multi-User & Multi-Account Switcher
    pub telegram_token: String,
    pub telegram_user_id: i64,
    pub telegram_username: String,
    pub telegram_first_name: String,
    pub telegram_profile_photo: String,
    pub telegram_bot_token: String,
    pub telegram_api_id: i32,
    pub telegram_api_hash: String,
    pub telegram_channel_scroll_positions: HashMap<String, String>,
    pub saved_telegram_accounts: Vec<TelegramAccount>,

    // Telegram Storage & Cache Settings
    pub keep_media_index: i32,
    pub max_cache_size_index: i32,
    pub auto_save_videos_to_gallery: bool,
    pub auto_save_photos_to_gallery: bool,
    pub auto_download_mobile_data: bool,
    pub auto_download_wifi: bool,

    // Windows Desktop MPV & Shader Settings
    pub hw_decoder: HwDecoder,
    pub anime4k_mode: Anime4KMode,
    pub anime4k_quality: Anime4KQuality,
    pub hdr_output_mode: HdrOutputMode,
    pub hdr_tone_map_profile: HdrToneMapProfile,
    pub skip_silence: bool,
    pub volume_percent: f64,
}

impl Default for PlayerPreferences {
    fn default() -> Self {
        Self {
            resume: ResumeMode::Yes,
            remember_player_brightness: false,
            player_brightness: 0.5,
            min_duration_for_fast_seek: 120_000,
            remember_selections: true,
            player_screen_orientation: ScreenOrientation::Portrait,
            player_video_zoom: VideoContentScale::BestFit,
            default_playback_speed: 1.0,
            autoplay: true,
            auto_pip: true,
            auto_background_play: false,
            loop_mode: LoopMode::Off,
            use_swipe_controls: true,
            enable_volume_swipe_gesture: true,
            enable_brightness_swipe_gesture: true,
            use_seek_controls: true,
            use_zoom_controls: true,
            enable_pan_gesture: false,
            double_tap_gesture: DoubleTapGesture::Both,
            use_long_press_controls: true,
            long_press_controls_speed: 2.0,
            seek_increment: 10,
            seek_sensitivity: 0.50,
            volume_gesture_sensitivity: 0.50,
            brightness_gesture_sensitivity: 0.50,
            controller_auto_hide_timeout: 4,
            control_buttons_position: ControlButtonsPosition::Left,
            hide_player_buttons_background: false,
            use_material_you_controls: false,
            show_seekbar_thumbnails: true,
            preferred_audio_language: String::new(),
            pause_on_headset_disconnect: true,
            require_audio_focus: true,
            show_system_volume_panel: true,
            enable_volume_boost: true,
            use_system_caption_style: false,
            preferred_subtitle_language: String::new(),
            subtitle_text_encoding: String::new(),
            subtitle_text_size: 20,
            subtitle_background: false,
            subtitle_font: SubtitleFont::Default,
            subtitle_text_bold: true,
            apply_embedded_styles: true,
            auto_apply_downloaded_subtitles: true,
            auto_search_online_subtitles: true,
            subtitle_translation_target_lang: "en".to_string(),
            subtitle_translation_engine: "auto".to_string(),
            lyrics_mode: "ENHANCED".to_string(),
            lyrics_text_size: 24,
            lyrics_line_spacing: 1.3,
            lyrics_line_blur: true,
            lyrics_auto_scroll: true,
            lyrics_click_to_seek: true,
            lyrics_sync_offset: 0,
            lyrics_romanize: true,
            enable_lrc_lib: true,
            enable_kugou: true,
            enable_better_lyrics: true,
            enable_paxsenix: true,
            enable_net_ease: true,
            decoder_priority: DecoderPriority::PreferDevice,
            onboarding_completed: false,
            telegram_token: String::new(),
            telegram_user_id: 0,
            telegram_username: String::new(),
            telegram_first_name: String::new(),
            telegram_profile_photo: String::new(),
            telegram_bot_token: String::new(),
            telegram_api_id: 0,
            telegram_api_hash: String::new(),
            telegram_channel_scroll_positions: HashMap::new(),
            saved_telegram_accounts: Vec::new(),
            keep_media_index: 3,
            max_cache_size_index: 4,
            auto_save_videos_to_gallery: false,
            auto_save_photos_to_gallery: false,
            auto_download_mobile_data: false,
            auto_download_wifi: false,
            hw_decoder: HwDecoder::Auto,
            anime4k_mode: Anime4KMode::Off,
            anime4k_quality: Anime4KQuality::Balanced,
            hdr_output_mode: HdrOutputMode::Off,
            hdr_tone_map_profile: HdrToneMapProfile::Off,
            skip_silence: false,
            volume_percent: 100.0,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase", default)]
pub struct SearchHistory {
    pub queries: Vec<String>,
}

impl SearchHistory {
    pub fn add_query(&mut self, query: &str) -> bool {
        let normalized = query.trim();
        if normalized.is_empty() {
            return false;
        }
        let mut updated = Vec::with_capacity(MAX_SEARCH_HISTORY_ENTRIES);
        updated.push(normalized.to_string());
        for existing in &self.queries {
            if existing != normalized && updated.len() < MAX_SEARCH_HISTORY_ENTRIES {
                updated.push(existing.clone());
            }
        }
        if updated == self.queries {
            return false;
        }
        self.queries = updated;
        true
    }

    pub fn remove_query(&mut self, query: &str) {
        self.queries.retain(|q| q != query);
    }

    pub fn clear(&mut self) {
        self.queries.clear();
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct WatchLaterEntry {
    pub file_id: String,
    pub chat_id: i64,
    pub message_id: i64,
    pub title: String,
    pub subtitle: String,
    pub file_size: i64,
    pub duration_seconds: i64,
    pub stream_url: String,
    pub artwork_uri: Option<String>,
    pub status: String,
    pub progress: f32,
    pub added_at: i64,
    pub downloaded_at: Option<i64>,
    pub local_file_path: Option<String>,
}

impl Default for WatchLaterEntry {
    fn default() -> Self {
        Self {
            file_id: String::new(),
            chat_id: 0,
            message_id: 0,
            title: String::new(),
            subtitle: String::new(),
            file_size: 0,
            duration_seconds: 0,
            stream_url: String::new(),
            artwork_uri: None,
            status: "PENDING".to_string(),
            progress: 0.0,
            added_at: Utc::now().timestamp_millis(),
            downloaded_at: None,
            local_file_path: None,
        }
    }
}

/// Persistent library state matching `DesktopLibraryState` (`library_state.json`),
/// augmented with `watch_history_recent` to preserve true MRU recency across restarts.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct DesktopLibraryState {
    pub watch_history: HashMap<String, i64>,
    pub watch_history_recent: Vec<(String, i64)>,
    pub watch_later: Vec<WatchLaterEntry>,
    pub liked_cloud_ids: BTreeSet<String>,
    pub custom_folders: Vec<String>,
    pub custom_shortcuts: HashMap<String, String>,
    pub profile_name: String,
    pub profile_avatar_path: Option<String>,
    pub approval_token: Option<String>,
    pub dismissed_release_tag: Option<String>,
}

impl Default for DesktopLibraryState {
    fn default() -> Self {
        Self {
            watch_history: HashMap::new(),
            watch_history_recent: Vec::new(),
            watch_later: Vec::new(),
            liked_cloud_ids: BTreeSet::new(),
            custom_folders: Vec::new(),
            custom_shortcuts: HashMap::new(),
            profile_name: "Guest".to_string(),
            profile_avatar_path: None,
            approval_token: None,
            dismissed_release_tag: None,
        }
    }
}

impl DesktopLibraryState {
    /// Ensures `watch_history_recent` stays consistent if loaded from an older Kotlin JSON file.
    pub fn normalize_mru(&mut self) {
        if self.watch_history_recent.is_empty() && !self.watch_history.is_empty() {
            for (k, &pos) in &self.watch_history {
                self.watch_history_recent.push((k.clone(), pos));
            }
            if self.watch_history_recent.len() > MAX_WATCH_HISTORY_ENTRIES {
                self.watch_history_recent
                    .truncate(MAX_WATCH_HISTORY_ENTRIES);
            }
        }
    }

    pub fn record_playback_position(&mut self, media_key: &str, position_ms: i64) {
        let clean_key = media_key.trim();
        if clean_key.is_empty() {
            return;
        }
        let safe_pos = position_ms.max(0);
        self.watch_history_recent.retain(|(k, _)| k != clean_key);
        self.watch_history_recent
            .insert(0, (clean_key.to_string(), safe_pos));
        self.watch_history.insert(clean_key.to_string(), safe_pos);

        if self.watch_history_recent.len() > MAX_WATCH_HISTORY_ENTRIES {
            let dropped = self
                .watch_history_recent
                .split_off(MAX_WATCH_HISTORY_ENTRIES);
            for (evicted_key, _) in dropped {
                self.watch_history.remove(&evicted_key);
            }
        }
    }
}

/// Thread-safe, atomic JSON-backed preferences store under `%LOCALAPPDATA%\KryptonPlayer\datastore\`.
#[derive(Clone)]
pub struct PreferencesStore {
    datastore_dir: PathBuf,
    app_prefs: Arc<Mutex<ApplicationPreferences>>,
    player_prefs: Arc<Mutex<PlayerPreferences>>,
    search_history: Arc<Mutex<SearchHistory>>,
    library_state: Arc<Mutex<DesktopLibraryState>>,
}

impl PreferencesStore {
    pub fn open(datastore_dir: impl Into<PathBuf>) -> Self {
        let datastore_dir = datastore_dir.into();
        let app_prefs: ApplicationPreferences =
            read_json_or_default(&datastore_dir.join("app_preferences.json"));
        let player_prefs: PlayerPreferences =
            read_json_or_default(&datastore_dir.join("player_preferences.json"));
        let search_history: SearchHistory =
            read_json_or_default(&datastore_dir.join("search_history.json"));
        let mut library_state: DesktopLibraryState =
            read_json_or_default(&datastore_dir.join("library_state.json"));
        library_state.normalize_mru();

        Self {
            datastore_dir,
            app_prefs: Arc::new(Mutex::new(app_prefs)),
            player_prefs: Arc::new(Mutex::new(player_prefs)),
            search_history: Arc::new(Mutex::new(search_history)),
            library_state: Arc::new(Mutex::new(library_state)),
        }
    }

    pub fn datastore_dir(&self) -> &Path {
        &self.datastore_dir
    }

    pub fn app_preferences(&self) -> ApplicationPreferences {
        self.app_prefs
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn player_preferences(&self) -> PlayerPreferences {
        self.player_prefs
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn search_history(&self) -> SearchHistory {
        self.search_history
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn library_state(&self) -> DesktopLibraryState {
        self.library_state
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn update_app_preferences(
        &self,
        transform: impl FnOnce(&mut ApplicationPreferences),
    ) -> io::Result<ApplicationPreferences> {
        let mut guard = self.app_prefs.lock().unwrap_or_else(|e| e.into_inner());
        let mut updated = guard.clone();
        transform(&mut updated);
        write_json_atomically(&self.datastore_dir.join("app_preferences.json"), &updated)?;
        *guard = updated.clone();
        Ok(updated)
    }

    pub fn update_player_preferences(
        &self,
        transform: impl FnOnce(&mut PlayerPreferences),
    ) -> io::Result<PlayerPreferences> {
        let mut guard = self.player_prefs.lock().unwrap_or_else(|e| e.into_inner());
        let mut updated = guard.clone();
        transform(&mut updated);
        write_json_atomically(&self.datastore_dir.join("player_preferences.json"), &updated)?;
        *guard = updated.clone();
        Ok(updated)
    }

    pub fn add_search_query(&self, query: &str) -> io::Result<SearchHistory> {
        let mut guard = self.search_history.lock().unwrap_or_else(|e| e.into_inner());
        let mut updated = guard.clone();
        if updated.add_query(query) {
            write_json_atomically(&self.datastore_dir.join("search_history.json"), &updated)?;
            *guard = updated.clone();
        }
        Ok(updated)
    }

    pub fn remove_search_query(&self, query: &str) -> io::Result<SearchHistory> {
        let mut guard = self.search_history.lock().unwrap_or_else(|e| e.into_inner());
        let mut updated = guard.clone();
        updated.remove_query(query);
        write_json_atomically(&self.datastore_dir.join("search_history.json"), &updated)?;
        *guard = updated.clone();
        Ok(updated)
    }

    pub fn clear_search_history(&self) -> io::Result<SearchHistory> {
        let mut guard = self.search_history.lock().unwrap_or_else(|e| e.into_inner());
        let mut updated = guard.clone();
        updated.clear();
        write_json_atomically(&self.datastore_dir.join("search_history.json"), &updated)?;
        *guard = updated.clone();
        Ok(updated)
    }

    pub fn update_library_state(
        &self,
        transform: impl FnOnce(&mut DesktopLibraryState),
    ) -> io::Result<DesktopLibraryState> {
        let mut guard = self.library_state.lock().unwrap_or_else(|e| e.into_inner());
        let mut updated = guard.clone();
        transform(&mut updated);
        write_json_atomically(&self.datastore_dir.join("library_state.json"), &updated)?;
        *guard = updated.clone();
        Ok(updated)
    }

    pub fn save_playback_position(&self, media_key: &str, position_ms: i64) -> io::Result<()> {
        if media_key.trim().is_empty() {
            return Ok(());
        }
        self.update_library_state(|state| {
            state.record_playback_position(media_key, position_ms);
        })?;
        Ok(())
    }

    pub fn get_playback_position(&self, media_key: &str) -> Option<i64> {
        let clean = media_key.trim();
        if clean.is_empty() {
            return None;
        }
        let guard = self.library_state.lock().unwrap_or_else(|e| e.into_inner());
        guard.watch_history.get(clean).copied()
    }

    pub fn toggle_liked_cloud(&self, cloud_id: &str) -> io::Result<bool> {
        let clean = cloud_id.trim();
        if clean.is_empty() {
            return Ok(false);
        }
        let mut now_liked = false;
        self.update_library_state(|state| {
            if state.liked_cloud_ids.contains(clean) {
                state.liked_cloud_ids.remove(clean);
                now_liked = false;
            } else {
                state.liked_cloud_ids.insert(clean.to_string());
                now_liked = true;
            }
        })?;
        Ok(now_liked)
    }

    pub fn toggle_watch_later(&self, entry: WatchLaterEntry) -> io::Result<bool> {
        let clean = entry.file_id.trim().to_string();
        if clean.is_empty() {
            return Ok(false);
        }
        let mut added = false;
        self.update_library_state(|state| {
            if let Some(pos) = state.watch_later.iter().position(|e| e.file_id == clean) {
                state.watch_later.remove(pos);
                added = false;
            } else {
                state.watch_later.insert(0, entry);
                added = true;
            }
        })?;
        Ok(added)
    }

    pub fn add_custom_folder(&self, folder_path: &str) -> io::Result<bool> {
        let normalized = folder_path.trim();
        if normalized.is_empty() {
            return Ok(false);
        }
        let mut added = false;
        self.update_library_state(|state| {
            let exists = state
                .custom_folders
                .iter()
                .any(|f| f.eq_ignore_ascii_case(normalized));
            if !exists {
                state.custom_folders.push(normalized.to_string());
                added = true;
            }
        })?;
        Ok(added)
    }

    pub fn remove_custom_folder(&self, folder_path: &str) -> io::Result<()> {
        let normalized = folder_path.trim();
        if normalized.is_empty() {
            return Ok(());
        }
        self.update_library_state(|state| {
            state
                .custom_folders
                .retain(|f| !f.eq_ignore_ascii_case(normalized));
        })?;
        Ok(())
    }

    pub fn set_shortcut(&self, action: &str, shortcut: &str) -> io::Result<()> {
        let clean_action = action.trim();
        if clean_action.is_empty() {
            return Ok(());
        }
        let clean_shortcut = shortcut.trim();
        self.update_library_state(|state| {
            if clean_shortcut.is_empty() {
                state.custom_shortcuts.remove(clean_action);
            } else {
                state
                    .custom_shortcuts
                    .insert(clean_action.to_string(), clean_shortcut.to_string());
            }
        })?;
        Ok(())
    }

    pub fn reset_all_shortcuts(&self) -> io::Result<()> {
        self.update_library_state(|state| {
            state.custom_shortcuts.clear();
        })?;
        Ok(())
    }

    pub fn set_approval_token(&self, token: Option<&str>) -> io::Result<()> {
        let clean = token
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string);
        self.update_library_state(|state| {
            state.approval_token = clean;
        })?;
        Ok(())
    }

    pub fn set_dismissed_release_tag(&self, tag: Option<&str>) -> io::Result<()> {
        let clean = tag
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string);
        self.update_library_state(|state| {
            state.dismissed_release_tag = clean;
        })?;
        Ok(())
    }

    pub fn set_profile(&self, name: &str, avatar_path: Option<&str>) -> io::Result<()> {
        let clean_name = name.trim();
        let final_name = if clean_name.is_empty() {
            "Guest".to_string()
        } else {
            clean_name.to_string()
        };
        let clean_avatar = avatar_path
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string);
        self.update_library_state(|state| {
            state.profile_name = final_name;
            state.profile_avatar_path = clean_avatar;
        })?;
        Ok(())
    }
}

fn read_json_or_default<T>(path: &Path) -> T
where
    T: Default + for<'de> Deserialize<'de>,
{
    if !path.is_file() {
        return T::default();
    }
    let Ok(content) = fs::read_to_string(path) else {
        return T::default();
    };
    if content.trim().is_empty() {
        return T::default();
    }
    match serde_json::from_str::<T>(&content) {
        Ok(val) => val,
        Err(err) => {
            tracing::warn!(
                target: "krypton::store",
                "Failed to parse {}: {err}; falling back to defaults",
                path.display()
            );
            T::default()
        }
    }
}

fn write_json_atomically<T: Serialize>(path: &Path, value: &T) -> io::Result<()> {
    let serialized = serde_json::to_string_pretty(value)
        .map_err(|e| io::Error::new(io::ErrorKind::InvalidData, e))?;
    write_text_atomically(path, &serialized)
}

#[cfg(test)]
mod tests {
    use super::*;
    use uuid::Uuid;

    #[test]
    fn preferences_store_persists_atomically_and_preserves_mru_order() {
        let dir = std::env::temp_dir().join(format!("krypton_prefs_test_{}", Uuid::new_v4()));
        {
            let store = PreferencesStore::open(&dir);
            assert!(store.app_preferences().sentry_enabled);
            assert!(!store.app_preferences().crash_consent_prompted);

            store
                .update_app_preferences(|p| {
                    p.custom_theme_value = "coral_red".to_string();
                    p.sentry_enabled = false;
                    p.crash_consent_prompted = true;
                })
                .unwrap();

            store
                .update_player_preferences(|p| {
                    p.anime4k_mode = Anime4KMode::APlus;
                    p.anime4k_quality = Anime4KQuality::High;
                    p.hdr_output_mode = HdrOutputMode::Pq;
                    p.hdr_tone_map_profile = HdrToneMapProfile::Bt2390;
                    p.hw_decoder = HwDecoder::D3d11va;
                })
                .unwrap();

            store.save_playback_position("video_a.mkv", 10_000).unwrap();
            store.save_playback_position("video_b.mkv", 20_000).unwrap();
            store.save_playback_position("video_c.mkv", 30_000).unwrap();
            // Replay video_a.mkv -> must move to index 0 (most recent)
            store.save_playback_position("video_a.mkv", 45_000).unwrap();

            store.add_search_query("interstellar").unwrap();
            store.add_search_query("inception").unwrap();
            store.add_search_query("interstellar").unwrap();
        }

        // Reopen from disk to confirm atomic persistence & exact JSON roundtrip
        let reopened = PreferencesStore::open(&dir);
        let app = reopened.app_preferences();
        assert_eq!(app.custom_theme_value, "coral_red");
        assert!(!app.sentry_enabled);
        assert!(app.crash_consent_prompted);

        let player = reopened.player_preferences();
        assert_eq!(player.anime4k_mode, Anime4KMode::APlus);
        assert_eq!(player.anime4k_quality, Anime4KQuality::High);
        assert_eq!(player.hdr_output_mode, HdrOutputMode::Pq);
        assert_eq!(player.hdr_tone_map_profile, HdrToneMapProfile::Bt2390);
        assert_eq!(player.hw_decoder, HwDecoder::D3d11va);

        let lib = reopened.library_state();
        assert_eq!(
            lib.watch_history_recent,
            vec![
                ("video_a.mkv".to_string(), 45_000),
                ("video_c.mkv".to_string(), 30_000),
                ("video_b.mkv".to_string(), 20_000),
            ]
        );
        assert_eq!(lib.watch_history.get("video_a.mkv"), Some(&45_000));

        assert_eq!(
            reopened.search_history().queries,
            vec!["interstellar".to_string(), "inception".to_string()]
        );

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn kotlin_camel_case_json_deserializes_cleanly() {
        let kotlin_json = r#"{
            "sortBy": "DATE",
            "sortOrder": "DESCENDING",
            "mediaLayoutMode": "GRID",
            "pureBlack": false,
            "playerSliderStyle": "WAVY",
            "customThemeValue": "ocean_blue"
        }"#;
        let prefs: ApplicationPreferences = serde_json::from_str(kotlin_json).unwrap();
        assert_eq!(prefs.sort_by, SortBy::Date);
        assert_eq!(prefs.sort_order, SortOrder::Descending);
        assert_eq!(prefs.media_layout_mode, MediaLayoutMode::Grid);
        assert!(!prefs.pure_black);
        assert_eq!(prefs.seekbar_style(), SeekbarStyle::Wavy);
        assert!(prefs.sentry_enabled);
    }
}
