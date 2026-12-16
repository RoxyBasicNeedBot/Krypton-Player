use std::collections::BTreeMap;
use std::ffi::{c_char, c_int, c_void, CStr};
use std::path::PathBuf;
use std::ptr;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::mpsc::{self, Receiver, Sender};
use std::sync::{Arc, Condvar, Mutex, RwLock};
use std::thread::{self, JoinHandle};
use std::time::{Duration, Instant};

use anyhow::{anyhow, Context, Result};
use krypton_core::{
    scrub_sensitive_text, AppPaths, HwDecoder, LoopMode, PlayerPreferences, PreferencesStore,
    ResumeMode, SubtitleFont, VideoContentScale,
};
use serde::{Deserialize, Serialize};
use tracing::{debug, error, info, warn};

use crate::ffi::{
    resolve_wgl_proc_address, MpvApi, MpvEvent, MpvEventEndFile, MpvEventLogMessage,
    MpvEventProperty, MpvFfiError, MpvHandle, MpvOpenGlFbo, MpvOpenGlInitParams,
    MpvRenderContext, MpvRenderParam, MPV_END_FILE_REASON_EOF, MPV_END_FILE_REASON_ERROR,
    MPV_END_FILE_REASON_REDIRECT, MPV_END_FILE_REASON_STOP, MPV_ERROR_INVALID_PARAMETER,
    MPV_EVENT_END_FILE, MPV_EVENT_FILE_LOADED, MPV_EVENT_LOG_MESSAGE, MPV_EVENT_NONE,
    MPV_EVENT_PLAYBACK_RESTART, MPV_EVENT_PROPERTY_CHANGE, MPV_EVENT_SHUTDOWN,
    MPV_EVENT_START_FILE, MPV_EVENT_VIDEO_RECONFIG, MPV_FORMAT_DOUBLE, MPV_FORMAT_FLAG,
    MPV_FORMAT_INT64, MPV_FORMAT_NONE, MPV_FORMAT_STRING, MPV_RENDER_API_TYPE_OPENGL,
    MPV_RENDER_API_TYPE_SW, MPV_RENDER_PARAM_ADVANCED_CONTROL, MPV_RENDER_PARAM_API_TYPE,
    MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME, MPV_RENDER_PARAM_FLIP_Y, MPV_RENDER_PARAM_OPENGL_FBO,
    MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, MPV_RENDER_PARAM_SW_FORMAT, MPV_RENDER_PARAM_SW_POINTER,
    MPV_RENDER_PARAM_SW_SIZE, MPV_RENDER_PARAM_SW_STRIDE, MPV_RENDER_UPDATE_FRAME,
    MPV_SW_FORMAT_BGRA,
};
use crate::shaders::{
    build_shader_chain_plan, ensure_and_resolve_shaders_root, Anime4KMode, Anime4KQuality, HdrMode,
};

const POSITION_PERSIST_INTERVAL: Duration = Duration::from_secs(3);
const SW_DEFAULT_WIDTH: u32 = 1280;
const SW_DEFAULT_HEIGHT: u32 = 720;
const SW_MIN_DIM: u32 = 64;
const SW_MAX_WIDTH: u32 = 3840;
const SW_MAX_HEIGHT: u32 = 2160;

// -----------------------------------------------------------------------------
// Public Domain Types & Commands
// -----------------------------------------------------------------------------

pub type GlGetProcAddressFn = Arc<dyn Fn(&CStr) -> *const c_void + Send + Sync>;
pub type RenderWakeCallback = Arc<dyn Fn() + Send + Sync>;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum RenderBackend {
    #[default]
    None,
    OpenGl,
    Software,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ScaleMode {
    #[default]
    Fit,
    Crop,
    Stretch,
}

impl ScaleMode {
    pub const ALL: &'static [Self] = &[Self::Fit, Self::Crop, Self::Stretch];

    pub const fn display_name(self) -> &'static str {
        match self {
            Self::Fit => "Fit",
            Self::Crop => "Fill / Crop",
            Self::Stretch => "Stretch",
        }
    }

    pub fn next(self) -> Self {
        match self {
            Self::Fit => Self::Crop,
            Self::Crop => Self::Stretch,
            Self::Stretch => Self::Fit,
        }
    }
}

impl From<VideoContentScale> for ScaleMode {
    fn from(scale: VideoContentScale) -> Self {
        match scale {
            VideoContentScale::BestFit | VideoContentScale::HundredPercent => Self::Fit,
            VideoContentScale::Crop => Self::Crop,
            VideoContentScale::Stretch => Self::Stretch,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct ScaleMpvProperties {
    pub keepaspect: &'static str,
    pub panscan: f64,
    pub video_aspect_override: &'static str,
}

/// Maps `ScaleMode` (`Fit` / `Crop` / `Stretch`) to exact mpv render geometry properties.
pub const fn scale_mode_mpv_properties(mode: ScaleMode) -> ScaleMpvProperties {
    match mode {
        ScaleMode::Fit => ScaleMpvProperties {
            keepaspect: "yes",
            panscan: 0.0,
            video_aspect_override: "-1",
        },
        ScaleMode::Crop => ScaleMpvProperties {
            keepaspect: "yes",
            panscan: 1.0,
            video_aspect_override: "-1",
        },
        ScaleMode::Stretch => ScaleMpvProperties {
            keepaspect: "no",
            panscan: 0.0,
            video_aspect_override: "-1",
        },
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize, Default)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ScreenshotMode {
    #[default]
    Subtitles,
    Video,
    Window,
}

impl ScreenshotMode {
    pub const fn as_mpv_arg(self) -> &'static str {
        match self {
            Self::Subtitles => "subtitles",
            Self::Video => "video",
            Self::Window => "window",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
pub struct VideoEq {
    pub brightness: i32,
    pub contrast: i32,
    pub saturation: i32,
    pub gamma: i32,
    pub hue: i32,
}

impl VideoEq {
    pub fn clamped(self) -> Self {
        Self {
            brightness: self.brightness.clamp(-100, 100),
            contrast: self.contrast.clamp(-100, 100),
            saturation: self.saturation.clamp(-100, 100),
            gamma: self.gamma.clamp(-100, 100),
            hue: self.hue.clamp(-100, 100),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, Default)]
pub struct TrackInfo {
    pub id: i64,
    pub index: usize,
    pub track_type: String,
    pub title: String,
    pub language: Option<String>,
    pub codec: Option<String>,
    pub is_selected: bool,
    pub is_default: bool,
    pub is_forced: bool,
    pub is_external: bool,
    pub channels: i64,
    pub sample_rate: i64,
    pub bitrate: i64,
    pub width: i64,
    pub height: i64,
    pub fps: f64,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, Default)]
pub struct MediaItem {
    pub media_id: String,
    pub uri: String,
    pub title: String,
    pub duration_sec: f64,
    pub position_sec: f64,
    pub headers: BTreeMap<String, String>,
    pub external_subtitles: Vec<String>,
    pub audio_track_index: Option<i64>,
    pub subtitle_track_index: Option<i64>,
}

#[derive(Debug, Clone)]
pub struct SwVideoFrame {
    pub width: u32,
    pub height: u32,
    pub stride: usize,
    pub bgra: Vec<u8>,
    pub sequence: u64,
}

impl SwVideoFrame {
    /// Converts the BGRA8888 frame buffer produced by libmpv `"sw"` into RGBA8888.
    pub fn to_rgba_vec(&self) -> Vec<u8> {
        let mut rgba = self.bgra.clone();
        for px in rgba.chunks_exact_mut(4) {
            px.swap(0, 2);
        }
        rgba
    }
}

#[derive(Debug, Clone)]
pub struct MpvEngineConfig {
    pub paths: AppPaths,
    pub native_search_dirs: Vec<PathBuf>,
    pub screenshots_dir: Option<PathBuf>,
    pub hwdec: String,
    pub ao: String,
    pub preferred_audio_language: String,
    pub preferred_subtitle_language: String,
    pub subtitle_text_encoding: String,
    pub subtitle_text_size: i32,
    pub subtitle_background: bool,
    pub subtitle_font: String,
    pub subtitle_text_bold: bool,
    pub apply_embedded_styles: bool,
    pub default_playback_speed: f64,
    pub loop_mode: LoopMode,
    pub resume_enabled: bool,
    pub autoplay: bool,
    pub enable_volume_boost: bool,
    pub initial_volume: f64,
    pub anime4k_mode: Anime4KMode,
    pub anime4k_quality: Anime4KQuality,
    pub hdr_mode: HdrMode,
    pub scale_mode: ScaleMode,
    pub skip_silence: bool,
    pub gl_advanced_control: bool,
}

impl Default for MpvEngineConfig {
    fn default() -> Self {
        let paths = AppPaths::new();
        let native_search_dirs = paths.native_search_candidate_dirs();
        Self {
            screenshots_dir: Some(paths.root.join("screenshots")),
            paths,
            native_search_dirs,
            hwdec: HwDecoder::Auto.mpv_hwdec_option().to_string(),
            ao: if cfg!(windows) {
                "wasapi".to_string()
            } else {
                "auto".to_string()
            },
            preferred_audio_language: String::new(),
            preferred_subtitle_language: String::new(),
            subtitle_text_encoding: String::new(),
            subtitle_text_size: 20,
            subtitle_background: false,
            subtitle_font: "sans-serif".to_string(),
            subtitle_text_bold: true,
            apply_embedded_styles: true,
            default_playback_speed: 1.0,
            loop_mode: LoopMode::Off,
            resume_enabled: true,
            autoplay: true,
            enable_volume_boost: true,
            initial_volume: 100.0,
            anime4k_mode: Anime4KMode::Off,
            anime4k_quality: Anime4KQuality::Balanced,
            hdr_mode: HdrMode::Off,
            scale_mode: ScaleMode::Fit,
            skip_silence: false,
            gl_advanced_control: true,
        }
    }
}

impl MpvEngineConfig {
    pub fn from_preferences(paths: AppPaths, prefs: &PlayerPreferences) -> Self {
        let native_search_dirs = paths.native_search_candidate_dirs();
        let sub_font = match prefs.subtitle_font {
            SubtitleFont::Default | SubtitleFont::SansSerif => "sans-serif",
            SubtitleFont::Monospace => "monospace",
            SubtitleFont::Serif => "serif",
        };
        Self {
            screenshots_dir: Some(paths.root.join("screenshots")),
            paths,
            native_search_dirs,
            hwdec: prefs.hw_decoder.mpv_hwdec_option().to_string(),
            ao: if cfg!(windows) {
                "wasapi".to_string()
            } else {
                "auto".to_string()
            },
            preferred_audio_language: prefs.preferred_audio_language.clone(),
            preferred_subtitle_language: prefs.preferred_subtitle_language.clone(),
            subtitle_text_encoding: prefs.subtitle_text_encoding.clone(),
            subtitle_text_size: prefs.subtitle_text_size,
            subtitle_background: prefs.subtitle_background,
            subtitle_font: sub_font.to_string(),
            subtitle_text_bold: prefs.subtitle_text_bold,
            apply_embedded_styles: prefs.apply_embedded_styles,
            default_playback_speed: (prefs.default_playback_speed as f64).clamp(0.25, 4.0),
            loop_mode: prefs.loop_mode,
            resume_enabled: prefs.resume == ResumeMode::Yes,
            autoplay: prefs.autoplay,
            enable_volume_boost: prefs.enable_volume_boost,
            initial_volume: prefs.volume_percent.clamp(0.0, 200.0),
            anime4k_mode: prefs.anime4k_mode.into(),
            anime4k_quality: prefs.anime4k_quality,
            hdr_mode: HdrMode::from_preferences(prefs.hdr_output_mode, prefs.hdr_tone_map_profile),
            scale_mode: ScaleMode::from(prefs.player_video_zoom),
            skip_silence: prefs.skip_silence,
            gl_advanced_control: true,
        }
    }
}

#[derive(Debug, Clone)]
pub enum MpvCommand {
    LoadPlaylist {
        items: Vec<MediaItem>,
        start_index: usize,
        start_position_sec: Option<f64>,
        play_when_ready: Option<bool>,
        resume: Option<bool>,
        autoplay: Option<bool>,
    },
    Play,
    Pause,
    TogglePause,
    SeekAbs(f64),
    SeekRel(f64),
    SetVolume(f64),
    ToggleMute,
    SetSpeed(f64),
    Next,
    Prev,
    FrameStep,
    FrameBack,
    SetAudioTrack(i64),
    SetSubTrack(i64),
    AddExternalSub {
        path: String,
        select: bool,
    },
    SetSubDelay(f64),
    SetAudioDelay(f64),
    SetScaleMode(ScaleMode),
    SetAnime4K {
        mode: Anime4KMode,
        quality: Anime4KQuality,
    },
    SetHdr(HdrMode),
    SetAbLoop {
        a_sec: Option<f64>,
        b_sec: Option<f64>,
    },
    SetVideoEq(VideoEq),
    CaptureScreenshot {
        path: Option<String>,
        mode: ScreenshotMode,
    },
    SetLoopMode(LoopMode),
    SetSkipSilence(bool),
    Stop {
        clear_playlist: bool,
    },
    Shutdown,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct MpvSnapshot {
    pub is_available: bool,
    pub is_initialized: bool,
    pub is_playing: bool,
    pub is_paused: bool,
    pub is_loading: bool,
    pub is_ended: bool,
    pub is_core_idle: bool,
    pub paused_for_cache: bool,
    pub position_sec: f64,
    pub duration_sec: f64,
    pub demuxer_cache_sec: f64,
    pub volume: f64,
    pub muted: bool,
    pub speed: f64,
    pub video_width: i64,
    pub video_height: i64,
    pub video_aspect: f64,
    pub fps: f64,
    pub video_bitrate: i64,
    pub audio_bitrate: i64,
    pub video_codec: Option<String>,
    pub audio_codec: Option<String>,
    pub hwdec_active: Option<String>,
    pub dropped_frames: i64,
    pub video_tracks: Vec<TrackInfo>,
    pub audio_tracks: Vec<TrackInfo>,
    pub subtitle_tracks: Vec<TrackInfo>,
    pub playlist: Vec<MediaItem>,
    pub current_item: Option<MediaItem>,
    pub playlist_index: Option<usize>,
    pub loop_mode: LoopMode,
    pub scale_mode: ScaleMode,
    pub anime4k_mode: Anime4KMode,
    pub anime4k_quality: Anime4KQuality,
    pub hdr_mode: HdrMode,
    pub render_backend: RenderBackend,
    pub sub_delay_sec: f64,
    pub audio_delay_sec: f64,
    pub ab_loop_a_sec: Option<f64>,
    pub ab_loop_b_sec: Option<f64>,
    pub video_eq: VideoEq,
    pub skip_silence_enabled: bool,
    pub resume_enabled: bool,
    pub autoplay: bool,
    pub last_error: Option<String>,
    pub diagnostics_summary: String,
}

impl Default for MpvSnapshot {
    fn default() -> Self {
        let mut snap = Self {
            is_available: false,
            is_initialized: false,
            is_playing: false,
            is_paused: true,
            is_loading: false,
            is_ended: false,
            is_core_idle: true,
            paused_for_cache: false,
            position_sec: 0.0,
            duration_sec: 0.0,
            demuxer_cache_sec: 0.0,
            volume: 100.0,
            muted: false,
            speed: 1.0,
            video_width: 0,
            video_height: 0,
            video_aspect: 0.0,
            fps: 0.0,
            video_bitrate: 0,
            audio_bitrate: 0,
            video_codec: None,
            audio_codec: None,
            hwdec_active: None,
            dropped_frames: 0,
            video_tracks: Vec::new(),
            audio_tracks: Vec::new(),
            subtitle_tracks: Vec::new(),
            playlist: Vec::new(),
            current_item: None,
            playlist_index: None,
            loop_mode: LoopMode::Off,
            scale_mode: ScaleMode::Fit,
            anime4k_mode: Anime4KMode::Off,
            anime4k_quality: Anime4KQuality::Balanced,
            hdr_mode: HdrMode::Off,
            render_backend: RenderBackend::None,
            sub_delay_sec: 0.0,
            audio_delay_sec: 0.0,
            ab_loop_a_sec: None,
            ab_loop_b_sec: None,
            video_eq: VideoEq::default(),
            skip_silence_enabled: false,
            resume_enabled: true,
            autoplay: true,
            last_error: None,
            diagnostics_summary: String::new(),
        };
        snap.refresh_diagnostics_summary();
        snap
    }
}

impl MpvSnapshot {
    pub fn refresh_diagnostics_summary(&mut self) {
        let state_label = if !self.is_available {
            "UNAVAILABLE"
        } else if self.last_error.is_some() {
            "ERROR"
        } else if self.is_loading {
            "LOADING"
        } else if self.paused_for_cache {
            "BUFFERING"
        } else if self.is_playing {
            "PLAYING"
        } else if self.is_ended {
            "ENDED"
        } else if self.is_paused {
            "PAUSED"
        } else {
            "IDLE"
        };

        let backend = match self.render_backend {
            RenderBackend::None => "None",
            RenderBackend::OpenGl => "OpenGL",
            RenderBackend::Software => "Software(BGRA)",
        };

        let res = if self.video_width > 0 && self.video_height > 0 {
            format!("{}x{}@{:.2}fps", self.video_width, self.video_height, self.fps)
        } else {
            "none".to_string()
        };

        let vcodec = self.video_codec.as_deref().unwrap_or("none");
        let hwdec = self.hwdec_active.as_deref().unwrap_or("sw");
        let acodec = self.audio_codec.as_deref().unwrap_or("none");

        self.diagnostics_summary = format!(
            "backend={backend} | state={state_label} | res={res} | vcodec={vcodec} ({hwdec}) | acodec={acodec} | cache={:.1}s | dropped={} | anime4k={}({}) | hdr={:?}",
            self.demuxer_cache_sec,
            self.dropped_frames,
            self.anime4k_mode.short_name(),
            self.anime4k_quality.suffix(),
            self.hdr_mode,
        );
    }
}

// -----------------------------------------------------------------------------
// Internal Handle / Render Context Holders
// -----------------------------------------------------------------------------

#[derive(Copy, Clone)]
struct SendMpvHandle(*mut MpvHandle);
unsafe impl Send for SendMpvHandle {}
unsafe impl Sync for SendMpvHandle {}

#[derive(Copy, Clone)]
struct SendMpvRenderContext(*mut MpvRenderContext);
unsafe impl Send for SendMpvRenderContext {}
unsafe impl Sync for SendMpvRenderContext {}

struct GlProcBox {
    func: GlGetProcAddressFn,
}

struct RenderWakeBox {
    dirty: Arc<AtomicBool>,
    sw_signal: Option<Arc<(Mutex<bool>, Condvar)>>,
    wake_callback: RenderWakeCallback,
}

struct ActiveRenderContext {
    backend: RenderBackend,
    ctx: SendMpvRenderContext,
    wake_box: *mut RenderWakeBox,
    gl_proc_box: Option<*mut GlProcBox>,
    sw_running: Option<Arc<AtomicBool>>,
    sw_signal: Option<Arc<(Mutex<bool>, Condvar)>>,
    sw_thread: Option<JoinHandle<()>>,
}

unsafe impl Send for ActiveRenderContext {}
unsafe impl Sync for ActiveRenderContext {}

struct PendingExternalSub {
    path: String,
    select: bool,
}

struct RuntimeSession {
    api: Arc<MpvApi>,
    handle: SendMpvHandle,
    cmd_tx: Sender<MpvCommand>,
    worker_thread: Option<JoinHandle<()>>,
}

unsafe impl Send for RuntimeSession {}
unsafe impl Sync for RuntimeSession {}

// -----------------------------------------------------------------------------
// MpvEngine
// -----------------------------------------------------------------------------

/// Thread-safe pure-Rust `libmpv-2.dll` playback engine with zero-copy OpenGL FBO rendering
/// and automatic software BGRA fallback for bare VMs.
///
/// UI callers interact exclusively through non-blocking `send(MpvCommand)` and `snapshot()`.
pub struct MpvEngine {
    config: RwLock<MpvEngineConfig>,
    prefs_store: Option<PreferencesStore>,
    snapshot: Arc<RwLock<MpvSnapshot>>,
    running: Arc<AtomicBool>,
    shutting_down: AtomicBool,

    /// Read lock held only momentarily by UI threads to send `mpv_wakeup`;
    /// Write lock acquired by `shutdown()` ONLY after `worker_thread` has joined.
    alive_handle: RwLock<Option<SendMpvHandle>>,
    api_ref: RwLock<Option<Arc<MpvApi>>>,
    session_lock: Mutex<Option<RuntimeSession>>,
    render_state: Mutex<Option<ActiveRenderContext>>,

    gl_dirty: Arc<AtomicBool>,
    sw_viewport: Arc<Mutex<(u32, u32)>>,
    sw_frame_slot: Arc<RwLock<Option<SwVideoFrame>>>,
}

impl MpvEngine {
    pub fn new(config: MpvEngineConfig) -> Self {
        Self::create_internal(config, None)
    }

    pub fn with_preferences_store(config: MpvEngineConfig, store: PreferencesStore) -> Self {
        Self::create_internal(config, Some(store))
    }

    fn create_internal(config: MpvEngineConfig, prefs_store: Option<PreferencesStore>) -> Self {
        let mut initial = MpvSnapshot {
            speed: config.default_playback_speed.clamp(0.25, 4.0),
            loop_mode: config.loop_mode,
            scale_mode: config.scale_mode,
            volume: config.initial_volume.clamp(0.0, 200.0),
            muted: config.initial_volume <= 0.0,
            anime4k_mode: config.anime4k_mode,
            anime4k_quality: config.anime4k_quality,
            hdr_mode: config.hdr_mode,
            skip_silence_enabled: config.skip_silence,
            resume_enabled: config.resume_enabled,
            autoplay: config.autoplay,
            ..MpvSnapshot::default()
        };
        initial.refresh_diagnostics_summary();

        Self {
            config: RwLock::new(config),
            prefs_store,
            snapshot: Arc::new(RwLock::new(initial)),
            running: Arc::new(AtomicBool::new(false)),
            shutting_down: AtomicBool::new(false),
            alive_handle: RwLock::new(None),
            api_ref: RwLock::new(None),
            session_lock: Mutex::new(None),
            render_state: Mutex::new(None),
            gl_dirty: Arc::new(AtomicBool::new(false)),
            sw_viewport: Arc::new(Mutex::new((SW_DEFAULT_WIDTH, SW_DEFAULT_HEIGHT))),
            sw_frame_slot: Arc::new(RwLock::new(None)),
        }
    }

    pub fn snapshot(&self) -> MpvSnapshot {
        self.snapshot
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn snapshot_handle(&self) -> Arc<RwLock<MpvSnapshot>> {
        Arc::clone(&self.snapshot)
    }

    pub fn is_available(&self) -> bool {
        self.snapshot().is_available
    }

    pub fn is_initialized(&self) -> bool {
        self.snapshot().is_initialized
    }

    pub fn render_backend(&self) -> RenderBackend {
        self.snapshot().render_backend
    }

    pub fn has_pending_frame(&self) -> bool {
        self.gl_dirty.load(Ordering::Acquire)
    }

    pub fn set_sw_viewport_size(&self, width: u32, height: u32) {
        let clamped_w = width.clamp(SW_MIN_DIM, SW_MAX_WIDTH);
        let clamped_h = height.clamp(SW_MIN_DIM, SW_MAX_HEIGHT);
        if let Ok(mut vp) = self.sw_viewport.lock() {
            if *vp != (clamped_w, clamped_h) {
                *vp = (clamped_w, clamped_h);
                if let Ok(guard) = self.render_state.lock() {
                    if let Some(ref active) = *guard {
                        if let Some(ref sig) = active.sw_signal {
                            if let Ok(mut flag) = sig.0.lock() {
                                *flag = true;
                                sig.1.notify_one();
                            }
                        }
                    }
                }
            }
        }
    }

    pub fn latest_sw_frame(&self) -> Option<SwVideoFrame> {
        self.sw_frame_slot
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    pub fn update_preferences(&self, prefs: &PlayerPreferences) {
        {
            let mut cfg = self.config.write().unwrap_or_else(|e| e.into_inner());
            let old_paths = cfg.paths.clone();
            *cfg = MpvEngineConfig::from_preferences(old_paths, prefs);
        }
        {
            let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.resume_enabled = prefs.resume == ResumeMode::Yes;
            snap.autoplay = prefs.autoplay;
            snap.loop_mode = prefs.loop_mode;
            snap.scale_mode = ScaleMode::from(prefs.player_video_zoom);
            snap.refresh_diagnostics_summary();
        }
        let _ = self.send(MpvCommand::SetLoopMode(prefs.loop_mode));
        let _ = self.send(MpvCommand::SetScaleMode(ScaleMode::from(
            prefs.player_video_zoom,
        )));
    }

    /// Initializes libmpv handle, sets core options, observes properties, and starts the
    /// dedicated non-blocking worker/event pump thread.
    pub fn initialize(&self) -> Result<()> {
        let mut session_guard = self.session_lock.lock().unwrap_or_else(|e| e.into_inner());
        if session_guard.is_some() && self.running.load(Ordering::Acquire) {
            return Ok(());
        }

        self.shutting_down.store(false, Ordering::SeqCst);
        let cfg = self.config.read().unwrap_or_else(|e| e.into_inner()).clone();
        let _ = cfg.paths.ensure_directories();
        let _ = ensure_and_resolve_shaders_root(&cfg.paths);

        let api = match Self::load_mpv_api(&cfg) {
            Ok(api) => api,
            Err(err) => {
                let msg = format!("{err:#}");
                self.record_init_failure(&msg);
                return Err(err);
            }
        };

        let handle = match api.create() {
            Ok(h) => h,
            Err(err) => {
                let msg = format!("mpv_create failed: {err}");
                self.record_init_failure(&msg);
                return Err(anyhow!(msg));
            }
        };

        if let Err(err) = unsafe { Self::configure_pre_init_options(&api, handle, &cfg) } {
            unsafe { api.terminate_destroy(handle) };
            let msg = format!("libmpv pre-init configuration failed: {err:#}");
            self.record_init_failure(&msg);
            return Err(anyhow!(msg));
        }

        if let Err(err) = unsafe { api.initialize(handle) } {
            unsafe { api.terminate_destroy(handle) };
            let msg = format!("mpv_initialize failed: {err}");
            self.record_init_failure(&msg);
            return Err(anyhow!(msg));
        }

        unsafe { Self::observe_core_properties(&api, handle) };

        let (cmd_tx, cmd_rx) = mpsc::channel::<MpvCommand>();
        let send_handle = SendMpvHandle(handle);

        *self.api_ref.write().unwrap_or_else(|e| e.into_inner()) = Some(Arc::clone(&api));
        *self.alive_handle.write().unwrap_or_else(|e| e.into_inner()) = Some(send_handle);
        self.running.store(true, Ordering::SeqCst);

        let worker_api = Arc::clone(&api);
        let worker_snap = Arc::clone(&self.snapshot);
        let worker_running = Arc::clone(&self.running);
        let worker_cfg = cfg.clone();
        let worker_store = self.prefs_store.clone();
        let worker_render_state = Arc::new(AtomicBool::new(false));
        let _ = &worker_render_state;

        let worker_thread = thread::Builder::new()
            .name("krypton-mpv-worker".to_string())
            .spawn(move || {
                run_worker_loop(
                    worker_api,
                    send_handle,
                    cmd_rx,
                    worker_snap,
                    worker_running,
                    worker_cfg,
                    worker_store,
                );
            })
            .context("Failed to spawn krypton-mpv-worker thread")?;

        *session_guard = Some(RuntimeSession {
            api,
            handle: send_handle,
            cmd_tx,
            worker_thread: Some(worker_thread),
        });

        {
            let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.is_available = true;
            snap.is_initialized = true;
            snap.last_error = None;
            snap.refresh_diagnostics_summary();
        }

        info!("libmpv initialized cleanly (vo=libmpv, worker thread active)");
        Ok(())
    }

    fn load_mpv_api(cfg: &MpvEngineConfig) -> Result<Arc<MpvApi>> {
        let mut dirs = cfg.native_search_dirs.clone();
        for d in cfg.paths.native_search_candidate_dirs() {
            if !dirs.contains(&d) {
                dirs.push(d);
            }
        }
        MpvApi::load_from_dirs(&dirs)
            .or_else(|_| MpvApi::load_default())
            .map_err(|e| anyhow!(e))
    }

    fn record_init_failure(&self, message: &str) {
        error!(error = %message, "libmpv initialization failed");
        let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
        snap.is_available = false;
        snap.is_initialized = false;
        snap.last_error = Some(message.to_string());
        snap.refresh_diagnostics_summary();
    }

    /// Lazily initializes the primary OpenGL `mpv_render_context` on the active WGL/OpenGL thread.
    ///
    /// If OpenGL render context creation fails (e.g. headless or bare VM without compatible GL),
    /// transparently falls back to `"sw"` BGRA rendering so playback still succeeds.
    pub fn init_gl_render_context<F, W>(
        &self,
        get_proc_address_fn: F,
        wake_callback: W,
    ) -> Result<RenderBackend>
    where
        F: Fn(&CStr) -> *const c_void + Send + Sync + 'static,
        W: Fn() + Send + Sync + 'static,
    {
        if !self.is_initialized() {
            self.initialize()?;
        }

        let api = self
            .api_ref
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
            .ok_or_else(|| anyhow!("libmpv API not loaded"))?;

        let handle = (*self
            .alive_handle
            .read()
            .unwrap_or_else(|e| e.into_inner()))
        .ok_or_else(|| anyhow!("libmpv handle unavailable"))?;

        let wake_cb: RenderWakeCallback = Arc::new(wake_callback);
        let gl_proc_cb: GlGetProcAddressFn = Arc::new(get_proc_address_fn);

        // If an OpenGL context is already active, return immediately; if SW was active, replace it.
        {
            let guard = self.render_state.lock().unwrap_or_else(|e| e.into_inner());
            if let Some(ref active) = *guard {
                if active.backend == RenderBackend::OpenGl {
                    return Ok(RenderBackend::OpenGl);
                }
            }
        }
        self.free_gl_render_context();

        let cfg = self.config.read().unwrap_or_else(|e| e.into_inner()).clone();
        let proc_box = Box::into_raw(Box::new(GlProcBox { func: gl_proc_cb }));

        let mut gl_init = MpvOpenGlInitParams {
            get_proc_address: Some(gl_get_proc_trampoline),
            get_proc_address_ctx: proc_box.cast(),
            extra_exts: ptr::null(),
        };
        let mut adv_control: c_int = if cfg.gl_advanced_control { 1 } else { 0 };
        let mut params = if cfg.gl_advanced_control {
            vec![
                MpvRenderParam {
                    param_type: MPV_RENDER_PARAM_API_TYPE,
                    data: MPV_RENDER_API_TYPE_OPENGL.as_ptr() as *mut c_void,
                },
                MpvRenderParam {
                    param_type: MPV_RENDER_PARAM_OPENGL_INIT_PARAMS,
                    data: (&mut gl_init as *mut MpvOpenGlInitParams).cast(),
                },
                MpvRenderParam {
                    param_type: MPV_RENDER_PARAM_ADVANCED_CONTROL,
                    data: (&mut adv_control as *mut c_int).cast(),
                },
                MpvRenderParam::invalid(),
            ]
        } else {
            vec![
                MpvRenderParam {
                    param_type: MPV_RENDER_PARAM_API_TYPE,
                    data: MPV_RENDER_API_TYPE_OPENGL.as_ptr() as *mut c_void,
                },
                MpvRenderParam {
                    param_type: MPV_RENDER_PARAM_OPENGL_INIT_PARAMS,
                    data: (&mut gl_init as *mut MpvOpenGlInitParams).cast(),
                },
                MpvRenderParam::invalid(),
            ]
        };

        let mut render_ctx: *mut MpvRenderContext = ptr::null_mut();
        let rc = unsafe {
            (api.mpv_render_context_create)(&mut render_ctx, handle.0, params.as_mut_ptr())
        };

        if rc >= 0 && !render_ctx.is_null() {
            let wake_box = Box::into_raw(Box::new(RenderWakeBox {
                dirty: Arc::clone(&self.gl_dirty),
                sw_signal: None,
                wake_callback: Arc::clone(&wake_cb),
            }));
            unsafe {
                (api.mpv_render_context_set_update_callback)(
                    render_ctx,
                    Some(render_update_trampoline),
                    wake_box.cast(),
                );
            }

            {
                let mut guard = self.render_state.lock().unwrap_or_else(|e| e.into_inner());
                *guard = Some(ActiveRenderContext {
                    backend: RenderBackend::OpenGl,
                    ctx: SendMpvRenderContext(render_ctx),
                    wake_box,
                    gl_proc_box: Some(proc_box),
                    sw_running: None,
                    sw_signal: None,
                    sw_thread: None,
                });
            }

            {
                let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
                snap.render_backend = RenderBackend::OpenGl;
                snap.refresh_diagnostics_summary();
            }

            // Re-apply Anime4K and HDR chains cleanly once GL pipeline is confirmed ready.
            let snap_now = self.snapshot();
            let _ = self.send(MpvCommand::SetAnime4K {
                mode: snap_now.anime4k_mode,
                quality: snap_now.anime4k_quality,
            });
            let _ = self.send(MpvCommand::SetHdr(snap_now.hdr_mode));

            info!("Initialized zero-copy OpenGL mpv_render_context");
            return Ok(RenderBackend::OpenGl);
        }

        // OpenGL creation failed: reclaim GlProcBox and fall back to `"sw"` BGRA buffer.
        unsafe { drop(Box::from_raw(proc_box)) };
        let err_text = api.error_string(rc);
        warn!(
            code = rc,
            error = %err_text,
            "OpenGL mpv_render_context failed; falling back to software BGRA renderer"
        );

        self.init_sw_render_context_arc(wake_cb)
    }

    /// Convenience wrapper initializing OpenGL `mpv_render_context` using Win32
    /// `wglGetProcAddress` + `GetModuleHandleA("opengl32.dll")` `GetProcAddress`.
    pub fn init_gl_render_context_wgl<W>(&self, wake_callback: W) -> Result<RenderBackend>
    where
        W: Fn() + Send + Sync + 'static,
    {
        self.init_gl_render_context(resolve_wgl_proc_address, wake_callback)
    }

    /// Explicitly initializes the `"sw"` BGRA fallback render context.
    pub fn init_sw_render_context<W>(&self, wake_callback: W) -> Result<RenderBackend>
    where
        W: Fn() + Send + Sync + 'static,
    {
        if !self.is_initialized() {
            self.initialize()?;
        }
        self.init_sw_render_context_arc(Arc::new(wake_callback))
    }

    fn init_sw_render_context_arc(
        &self,
        wake_cb: RenderWakeCallback,
    ) -> Result<RenderBackend> {
        self.free_gl_render_context();

        let api = self
            .api_ref
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
            .ok_or_else(|| anyhow!("libmpv API not loaded"))?;

        let handle = (*self
            .alive_handle
            .read()
            .unwrap_or_else(|e| e.into_inner()))
        .ok_or_else(|| anyhow!("libmpv handle unavailable"))?;

        let mut adv_control: c_int = 1;
        let mut params = [
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_API_TYPE,
                data: MPV_RENDER_API_TYPE_SW.as_ptr() as *mut c_void,
            },
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_ADVANCED_CONTROL,
                data: (&mut adv_control as *mut c_int).cast(),
            },
            MpvRenderParam::invalid(),
        ];

        let mut render_ctx: *mut MpvRenderContext = ptr::null_mut();
        let rc = unsafe {
            (api.mpv_render_context_create)(&mut render_ctx, handle.0, params.as_mut_ptr())
        };
        if rc < 0 || render_ctx.is_null() {
            let msg = format!(
                "mpv_render_context_create('sw') failed ({rc}): {}",
                api.error_string(rc)
            );
            error!(error = %msg);
            let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.last_error = Some(msg.clone());
            snap.refresh_diagnostics_summary();
            return Err(anyhow!(msg));
        }

        let sw_running = Arc::new(AtomicBool::new(true));
        let sw_signal = Arc::new((Mutex::new(false), Condvar::new()));
        let wake_box = Box::into_raw(Box::new(RenderWakeBox {
            dirty: Arc::clone(&self.gl_dirty),
            sw_signal: Some(Arc::clone(&sw_signal)),
            wake_callback: Arc::clone(&wake_cb),
        }));

        unsafe {
            (api.mpv_render_context_set_update_callback)(
                render_ctx,
                Some(render_update_trampoline),
                wake_box.cast(),
            );
        }

        let send_ctx = SendMpvRenderContext(render_ctx);
        let thread_api = Arc::clone(&api);
        let thread_running = Arc::clone(&sw_running);
        let thread_signal = Arc::clone(&sw_signal);
        let thread_viewport = Arc::clone(&self.sw_viewport);
        let thread_slot = Arc::clone(&self.sw_frame_slot);
        let thread_wake = Arc::clone(&wake_cb);

        let sw_thread = thread::Builder::new()
            .name("krypton-mpv-sw-render".to_string())
            .spawn(move || {
                run_sw_render_loop(
                    thread_api,
                    send_ctx,
                    thread_running,
                    thread_signal,
                    thread_viewport,
                    thread_slot,
                    thread_wake,
                );
            })
            .context("Failed to spawn krypton-mpv-sw-render thread")?;

        {
            let mut guard = self.render_state.lock().unwrap_or_else(|e| e.into_inner());
            *guard = Some(ActiveRenderContext {
                backend: RenderBackend::Software,
                ctx: send_ctx,
                wake_box,
                gl_proc_box: None,
                sw_running: Some(sw_running),
                sw_signal: Some(sw_signal),
                sw_thread: Some(sw_thread),
            });
        }

        {
            let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.render_backend = RenderBackend::Software;
            snap.refresh_diagnostics_summary();
        }

        info!("Initialized software BGRA fallback mpv_render_context");
        Ok(RenderBackend::Software)
    }

    /// Polls `mpv_render_context_update` for the active GL context.
    pub fn gl_update_flags(&self) -> u64 {
        let api = match self.api_ref.read().unwrap_or_else(|e| e.into_inner()).clone() {
            Some(a) => a,
            None => return 0,
        };
        let guard = self.render_state.lock().unwrap_or_else(|e| e.into_inner());
        let Some(ref active) = *guard else {
            return 0;
        };
        if active.backend != RenderBackend::OpenGl {
            return 0;
        }
        unsafe { (api.mpv_render_context_update)(active.ctx.0) }
    }

    /// Renders directly into the caller's OpenGL FBO (`fbo_id`, full HiDPI `width` x `height`).
    ///
    /// Zero CPU copies; honors arbitrary 4K/5K/8K viewport resolutions without any 1080p clamp.
    /// Returns `Ok(true)` when libmpv had a newly updated frame (`MPV_RENDER_UPDATE_FRAME`).
    pub fn render_gl_frame(
        &self,
        fbo_id: i32,
        width: i32,
        height: i32,
        flip_y: bool,
    ) -> Result<bool> {
        self.render_gl_frame_internal(fbo_id, width, height, flip_y, false)
    }

    /// Renders into the caller's OpenGL FBO only if `MPV_RENDER_UPDATE_FRAME` is set.
    /// Ideal for persistent offscreen FBO textures that retain their last image between video frames.
    pub fn render_gl_frame_if_updated(
        &self,
        fbo_id: i32,
        width: i32,
        height: i32,
        flip_y: bool,
    ) -> Result<bool> {
        self.render_gl_frame_internal(fbo_id, width, height, flip_y, true)
    }

    fn render_gl_frame_internal(
        &self,
        fbo_id: i32,
        width: i32,
        height: i32,
        flip_y: bool,
        only_if_updated: bool,
    ) -> Result<bool> {
        if self.shutting_down.load(Ordering::Acquire) {
            return Ok(false);
        }
        let w = width.max(1);
        let h = height.max(1);

        let api = self
            .api_ref
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
            .ok_or_else(|| anyhow!("libmpv API unavailable"))?;

        let guard = self.render_state.lock().unwrap_or_else(|e| e.into_inner());
        let Some(ref active) = *guard else {
            return Ok(false);
        };
        if active.backend != RenderBackend::OpenGl {
            return Ok(false);
        }

        let flags = unsafe { (api.mpv_render_context_update)(active.ctx.0) };
        let has_new_frame = (flags & MPV_RENDER_UPDATE_FRAME) != 0;
        self.gl_dirty.store(false, Ordering::Release);

        if only_if_updated && !has_new_frame {
            return Ok(false);
        }

        let mut fbo = MpvOpenGlFbo {
            fbo: fbo_id,
            w,
            h,
            internal_format: 0,
        };
        let mut flip_y_flag: c_int = if flip_y { 1 } else { 0 };
        let mut block_flag: c_int = 0;

        let mut params = [
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_OPENGL_FBO,
                data: (&mut fbo as *mut MpvOpenGlFbo).cast(),
            },
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_FLIP_Y,
                data: (&mut flip_y_flag as *mut c_int).cast(),
            },
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME,
                data: (&mut block_flag as *mut c_int).cast(),
            },
            MpvRenderParam::invalid(),
        ];

        let rc = unsafe { (api.mpv_render_context_render)(active.ctx.0, params.as_mut_ptr()) };
        if rc < 0 {
            return Err(anyhow!(MpvFfiError::MpvApi {
                code: rc,
                message: api.error_string(rc),
            }));
        }

        if let Some(report_swap) = api.mpv_render_context_report_swap {
            unsafe { report_swap(active.ctx.0) };
        }

        Ok(has_new_frame)
    }

    pub fn report_gl_swap(&self) {
        let Some(api) = self.api_ref.read().unwrap_or_else(|e| e.into_inner()).clone() else {
            return;
        };
        let Some(report_swap) = api.mpv_render_context_report_swap else {
            return;
        };
        let guard = self.render_state.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(ref active) = *guard {
            if active.backend == RenderBackend::OpenGl {
                unsafe { report_swap(active.ctx.0) };
            }
        }
    }

    /// Sends a command asynchronously to the dedicated worker thread and wakes `mpv_wait_event`.
    /// Never blocks the UI thread on libmpv locks.
    pub fn send(&self, cmd: MpvCommand) -> Result<()> {
        if self.shutting_down.load(Ordering::Acquire) {
            return Ok(());
        }

        self.apply_optimistic_snapshot(&cmd);

        let session_guard = self.session_lock.lock().unwrap_or_else(|e| e.into_inner());
        let Some(ref session) = *session_guard else {
            return Err(anyhow!("MpvEngine not initialized"));
        };

        session
            .cmd_tx
            .send(cmd)
            .map_err(|_| anyhow!("MpvEngine worker channel closed"))?;

        let handle_guard = self.alive_handle.read().unwrap_or_else(|e| e.into_inner());
        if let Some(handle) = *handle_guard {
            unsafe { session.api.wakeup(handle.0) };
        }
        Ok(())
    }

    fn apply_optimistic_snapshot(&self, cmd: &MpvCommand) {
        let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
        match cmd {
            MpvCommand::LoadPlaylist {
                items,
                start_index,
                start_position_sec,
                play_when_ready,
                resume,
                autoplay,
            } => {
                if let Some(r) = resume {
                    snap.resume_enabled = *r;
                }
                if let Some(a) = autoplay {
                    snap.autoplay = *a;
                }
                if items.is_empty() {
                    snap.playlist.clear();
                    snap.playlist_index = None;
                    snap.current_item = None;
                    snap.is_loading = false;
                    snap.is_playing = false;
                    snap.is_paused = true;
                    snap.is_ended = false;
                    snap.position_sec = 0.0;
                    snap.duration_sec = 0.0;
                    snap.last_error = None;
                } else {
                    let safe_idx = (*start_index).min(items.len() - 1);
                    let item = items[safe_idx].clone();
                    let saved_sec = self.lookup_saved_position_sec(&item);
                    let start_sec = resolve_start_position_sec(
                        *start_position_sec,
                        item.position_sec,
                        saved_sec,
                        snap.resume_enabled,
                    );
                    let will_play = play_when_ready.unwrap_or(snap.autoplay);
                    snap.playlist = items.clone();
                    snap.playlist_index = Some(safe_idx);
                    snap.duration_sec = item.duration_sec.max(0.0);
                    snap.current_item = Some(item);
                    snap.position_sec = start_sec;
                    snap.is_loading = true;
                    snap.is_ended = false;
                    snap.is_paused = !will_play;
                    snap.is_playing = false;
                    snap.last_error = None;
                }
            }
            MpvCommand::SetScaleMode(mode) => snap.scale_mode = *mode,
            MpvCommand::SetAnime4K { mode, quality } => {
                snap.anime4k_mode = *mode;
                snap.anime4k_quality = *quality;
            }
            MpvCommand::SetHdr(mode) => snap.hdr_mode = *mode,
            MpvCommand::SetAbLoop { a_sec, b_sec } => {
                snap.ab_loop_a_sec = *a_sec;
                snap.ab_loop_b_sec = *b_sec;
            }
            MpvCommand::SetVideoEq(eq) => snap.video_eq = eq.clamped(),
            MpvCommand::SetLoopMode(mode) => snap.loop_mode = *mode,
            MpvCommand::SetSkipSilence(enabled) => snap.skip_silence_enabled = *enabled,
            MpvCommand::SetSubDelay(sec) => snap.sub_delay_sec = *sec,
            MpvCommand::SetAudioDelay(sec) => snap.audio_delay_sec = *sec,
            MpvCommand::SetSpeed(spd) => snap.speed = spd.clamp(0.25, 4.0),
            _ => return,
        }
        snap.refresh_diagnostics_summary();
    }

    fn lookup_saved_position_sec(&self, item: &MediaItem) -> f64 {
        let Some(ref store) = self.prefs_store else {
            return 0.0;
        };
        let pos_ms = store
            .get_playback_position(&item.uri)
            .or_else(|| store.get_playback_position(&item.media_id))
            .unwrap_or(0);
        if pos_ms > 0 {
            (pos_ms as f64) / 1000.0
        } else {
            0.0
        }
    }

    // -------------------------------------------------------------------------
    // Ergonomic Non-Blocking Helpers
    // -------------------------------------------------------------------------

    pub fn load_media(
        &self,
        uri: impl Into<String>,
        title: impl Into<String>,
        start_position_sec: Option<f64>,
        play_when_ready: Option<bool>,
    ) -> Result<()> {
        let uri_str = uri.into();
        let title_str = title.into();
        let item = MediaItem {
            media_id: uri_str.clone(),
            uri: uri_str,
            title: title_str,
            ..Default::default()
        };
        self.load_playlist(vec![item], 0, start_position_sec, play_when_ready)
    }

    pub fn load_playlist(
        &self,
        items: Vec<MediaItem>,
        start_index: usize,
        start_position_sec: Option<f64>,
        play_when_ready: Option<bool>,
    ) -> Result<()> {
        self.send(MpvCommand::LoadPlaylist {
            items,
            start_index,
            start_position_sec,
            play_when_ready,
            resume: None,
            autoplay: None,
        })
    }

    pub fn play(&self) -> Result<()> {
        self.send(MpvCommand::Play)
    }

    pub fn pause(&self) -> Result<()> {
        self.send(MpvCommand::Pause)
    }

    pub fn toggle_pause(&self) -> Result<()> {
        self.send(MpvCommand::TogglePause)
    }

    pub fn seek_abs(&self, position_sec: f64) -> Result<()> {
        self.send(MpvCommand::SeekAbs(position_sec))
    }

    pub fn seek_rel(&self, delta_sec: f64) -> Result<()> {
        self.send(MpvCommand::SeekRel(delta_sec))
    }

    pub fn set_volume(&self, volume: f64) -> Result<()> {
        self.send(MpvCommand::SetVolume(volume))
    }

    pub fn toggle_mute(&self) -> Result<()> {
        self.send(MpvCommand::ToggleMute)
    }

    pub fn set_speed(&self, speed: f64) -> Result<()> {
        self.send(MpvCommand::SetSpeed(speed))
    }

    pub fn next(&self) -> Result<()> {
        self.send(MpvCommand::Next)
    }

    pub fn prev(&self) -> Result<()> {
        self.send(MpvCommand::Prev)
    }

    pub fn frame_step(&self) -> Result<()> {
        self.send(MpvCommand::FrameStep)
    }

    pub fn frame_back(&self) -> Result<()> {
        self.send(MpvCommand::FrameBack)
    }

    pub fn set_audio_track(&self, track_id: i64) -> Result<()> {
        self.send(MpvCommand::SetAudioTrack(track_id))
    }

    pub fn set_sub_track(&self, track_id: i64) -> Result<()> {
        self.send(MpvCommand::SetSubTrack(track_id))
    }

    pub fn add_external_sub(&self, path: impl Into<String>, select: bool) -> Result<()> {
        self.send(MpvCommand::AddExternalSub {
            path: path.into(),
            select,
        })
    }

    pub fn set_sub_delay(&self, delay_sec: f64) -> Result<()> {
        self.send(MpvCommand::SetSubDelay(delay_sec))
    }

    pub fn set_audio_delay(&self, delay_sec: f64) -> Result<()> {
        self.send(MpvCommand::SetAudioDelay(delay_sec))
    }

    pub fn set_scale_mode(&self, mode: ScaleMode) -> Result<()> {
        self.send(MpvCommand::SetScaleMode(mode))
    }

    pub fn set_anime4k(&self, mode: Anime4KMode, quality: Anime4KQuality) -> Result<()> {
        self.send(MpvCommand::SetAnime4K { mode, quality })
    }

    pub fn set_hdr(&self, mode: HdrMode) -> Result<()> {
        self.send(MpvCommand::SetHdr(mode))
    }

    pub fn set_ab_loop(&self, a_sec: Option<f64>, b_sec: Option<f64>) -> Result<()> {
        self.send(MpvCommand::SetAbLoop { a_sec, b_sec })
    }

    pub fn set_video_eq(&self, eq: VideoEq) -> Result<()> {
        self.send(MpvCommand::SetVideoEq(eq))
    }

    pub fn capture_screenshot(
        &self,
        path: Option<String>,
        mode: ScreenshotMode,
    ) -> Result<()> {
        self.send(MpvCommand::CaptureScreenshot { path, mode })
    }

    pub fn set_loop_mode(&self, mode: LoopMode) -> Result<()> {
        self.send(MpvCommand::SetLoopMode(mode))
    }

    pub fn set_skip_silence(&self, enabled: bool) -> Result<()> {
        self.send(MpvCommand::SetSkipSilence(enabled))
    }

    pub fn stop(&self, clear_playlist: bool) -> Result<()> {
        self.send(MpvCommand::Stop { clear_playlist })
    }

    // -------------------------------------------------------------------------
    // Deterministic Teardown (Eliminates Exit UAF Crashes)
    // -------------------------------------------------------------------------

    /// Safely stops the render update callback, joins any software render thread,
    /// and calls `mpv_render_context_free`. Must be called on the GL thread BEFORE
    /// window GL teardown when using OpenGL rendering.
    pub fn free_gl_render_context(&self) {
        let Some(api) = self.api_ref.read().unwrap_or_else(|e| e.into_inner()).clone() else {
            return;
        };

        // Step A: stop update callback + signal SW thread, then drop lock before joining.
        let (ctx_opt, wake_box_opt, proc_box_opt, sw_thread_opt) = {
            let mut guard = self.render_state.lock().unwrap_or_else(|e| e.into_inner());
            let Some(mut active) = guard.take() else {
                return;
            };

            unsafe {
                (api.mpv_render_context_set_update_callback)(
                    active.ctx.0,
                    None,
                    ptr::null_mut(),
                );
            }
            if let Some(ref sw_run) = active.sw_running {
                sw_run.store(false, Ordering::SeqCst);
            }
            if let Some(ref sig) = active.sw_signal {
                if let Ok(mut pending) = sig.0.lock() {
                    *pending = true;
                    sig.1.notify_all();
                }
            }
            (
                Some(active.ctx),
                Some(active.wake_box),
                active.gl_proc_box,
                active.sw_thread.take(),
            )
        };

        // Step B: join SW render thread completely before freeing context/callbacks.
        if let Some(handle) = sw_thread_opt {
            let _ = handle.join();
        }

        // Step C: free `mpv_render_context` on current GL thread, then drop callback state boxes.
        if let Some(ctx) = ctx_opt {
            unsafe { (api.mpv_render_context_free)(ctx.0) };
        }
        if let Some(wake_ptr) = wake_box_opt {
            if !wake_ptr.is_null() {
                unsafe { drop(Box::from_raw(wake_ptr)) };
            }
        }
        if let Some(proc_ptr) = proc_box_opt {
            if !proc_ptr.is_null() {
                unsafe { drop(Box::from_raw(proc_ptr)) };
            }
        }

        let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
        snap.render_backend = RenderBackend::None;
        snap.refresh_diagnostics_summary();
    }

    /// Deterministic shutdown sequence:
    /// 1. Stop render update callback immediately
    /// 2. Signal atomic shutdown + enqueue `MpvCommand::Shutdown` + `mpv_wakeup`
    /// 3. Join worker/event thread (and SW render thread if active) completely
    /// 4. Call `mpv_render_context_free` (on GL thread while context is still current)
    /// 5. Call `mpv_terminate_destroy`
    pub fn shutdown(&self) {
        if self
            .shutting_down
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
            .is_err()
        {
            return;
        }

        // Persist current position cleanly before tearing down.
        self.persist_current_position();

        // 1. Stop render update callback & SW render loop first (without destroying GL context yet).
        let api_opt = self
            .api_ref
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone();

        if let Some(ref api) = api_opt {
            let sw_thread = {
                let guard = self.render_state.lock().unwrap_or_else(|e| e.into_inner());
                if let Some(ref active) = *guard {
                    unsafe {
                        (api.mpv_render_context_set_update_callback)(
                            active.ctx.0,
                            None,
                            ptr::null_mut(),
                        );
                    }
                    if let Some(ref sw_run) = active.sw_running {
                        sw_run.store(false, Ordering::SeqCst);
                    }
                    if let Some(ref sig) = active.sw_signal {
                        if let Ok(mut pending) = sig.0.lock() {
                            *pending = true;
                            sig.1.notify_all();
                        }
                    }
                }
                None::<JoinHandle<()>>
            };
            let _ = sw_thread;
        }

        // 2. Signal atomic shutdown + wake worker thread.
        self.running.store(false, Ordering::SeqCst);

        let mut session_opt = self
            .session_lock
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .take();

        if let Some(ref mut session) = session_opt {
            let _ = session.cmd_tx.send(MpvCommand::Shutdown);
            let handle_guard = self.alive_handle.read().unwrap_or_else(|e| e.into_inner());
            if let Some(handle) = *handle_guard {
                unsafe { session.api.wakeup(handle.0) };
            }
        }

        // 3. Join worker/event thread completely before freeing any mpv contexts/handles.
        if let Some(ref mut session) = session_opt {
            if let Some(worker) = session.worker_thread.take() {
                let _ = worker.join();
            }
        }

        // 4. Free `mpv_render_context` (joins SW render thread & frees GL context while GL is current).
        self.free_gl_render_context();

        // 5. Disarm `alive_handle` under write lock, then call `mpv_terminate_destroy`.
        let dead_handle = self
            .alive_handle
            .write()
            .unwrap_or_else(|e| e.into_inner())
            .take();

        if let Some(session) = session_opt {
            let handle_ptr = dead_handle.map(|h| h.0).unwrap_or(session.handle.0);
            unsafe { session.api.terminate_destroy(handle_ptr) };
        }

        *self.api_ref.write().unwrap_or_else(|e| e.into_inner()) = None;

        {
            let mut snap = self.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.is_initialized = false;
            snap.is_playing = false;
            snap.is_paused = true;
            snap.is_loading = false;
            snap.paused_for_cache = false;
            snap.render_backend = RenderBackend::None;
            snap.refresh_diagnostics_summary();
        }

        info!("libmpv shut down deterministically");
    }

    fn persist_current_position(&self) {
        let Some(ref store) = self.prefs_store else {
            return;
        };
        let snap = self.snapshot();
        if let Some(item) = snap.current_item {
            if snap.position_sec > 0.0 {
                let pos_ms = (snap.position_sec * 1000.0) as i64;
                let _ = store.save_playback_position(&item.uri, pos_ms);
            }
        }
    }

    unsafe fn configure_pre_init_options(
        api: &MpvApi,
        handle: *mut MpvHandle,
        cfg: &MpvEngineConfig,
    ) -> Result<()> {
        let root_str = cfg.paths.root.to_string_lossy().into_owned();
        let cache_str = cfg.paths.cache.to_string_lossy().into_owned();

        api.set_option_string(handle, "config", "no")?;
        api.set_option_string(handle, "ytdl", "no")?;
        api.set_option_string(handle, "config-dir", &root_str)?;
        api.set_option_string(handle, "gpu-shader-cache-dir", &cache_str)?;
        api.set_option_string(handle, "icc-cache-dir", &cache_str)?;
        api.set_option_string(handle, "vo", "libmpv")?;
        api.set_option_string(handle, "hwdec", &cfg.hwdec)?;
        api.set_option_string(handle, "ao", &cfg.ao)?;
        api.set_option_string(handle, "volume-max", "200")?;
        api.set_option_string(handle, "keep-open", "no")?;
        api.set_option_string(handle, "idle", "yes")?;
        api.set_option_string(handle, "hr-seek", "yes")?;
        api.set_option_string(handle, "hr-seek-framedrop", "yes")?;
        api.set_option_string(handle, "cache", "yes")?;
        api.set_option_string(handle, "cache-on-disk", "no")?;
        api.set_option_string(handle, "cache-secs", "120")?;
        api.set_option_string(handle, "demuxer-readahead-secs", "45")?;
        api.set_option_string(handle, "demuxer-max-bytes", "128MiB")?;
        api.set_option_string(handle, "demuxer-max-back-bytes", "48MiB")?;
        api.set_option_string(handle, "opengl-pbo", "yes")?;
        api.set_option_string(handle, "vd-lavc-dr", "yes")?;
        api.set_option_string(handle, "screenshot-format", "png")?;

        if let Some(ref shots_dir) = cfg.screenshots_dir {
            let _ = std::fs::create_dir_all(shots_dir);
            let _ = api.set_option_string(
                handle,
                "screenshot-directory",
                &shots_dir.to_string_lossy(),
            );
        }

        if !cfg.preferred_audio_language.trim().is_empty() {
            let _ = api.set_option_string(handle, "alang", &cfg.preferred_audio_language);
        }
        if !cfg.preferred_subtitle_language.trim().is_empty() {
            let _ = api.set_option_string(handle, "slang", &cfg.preferred_subtitle_language);
        }
        let _ = api.set_option_string(
            handle,
            "sub-ass-override",
            if cfg.apply_embedded_styles {
                "no"
            } else {
                "force"
            },
        );
        if !cfg.subtitle_font.trim().is_empty() {
            let _ = api.set_option_string(handle, "sub-font", &cfg.subtitle_font);
        }
        let _ = api.set_option_string(
            handle,
            "sub-font-size",
            &(cfg.subtitle_text_size * 2).clamp(16, 120).to_string(),
        );
        let _ = api.set_option_string(
            handle,
            "sub-bold",
            if cfg.subtitle_text_bold { "yes" } else { "no" },
        );
        if cfg.subtitle_background {
            let _ = api.set_option_string(handle, "sub-back-color", "#80000000");
        }
        if !cfg.subtitle_text_encoding.trim().is_empty() {
            let _ = api.set_option_string(handle, "sub-codepage", &cfg.subtitle_text_encoding);
        }

        let _ = api.request_log_messages(handle, "warn");
        Ok(())
    }

    unsafe fn observe_core_properties(api: &MpvApi, handle: *mut MpvHandle) {
        let doubles = [
            "time-pos",
            "duration",
            "demuxer-cache-duration",
            "speed",
            "video-params/aspect",
            "container-fps",
        ];
        for name in doubles {
            let _ = api.observe_property(handle, 0, name, MPV_FORMAT_DOUBLE);
        }

        let flags = ["pause", "core-idle", "paused-for-cache", "eof-reached"];
        for name in flags {
            let _ = api.observe_property(handle, 0, name, MPV_FORMAT_FLAG);
        }

        let ints = [
            "video-params/w",
            "video-params/h",
            "video-bitrate",
            "audio-bitrate",
            "frame-drop-count",
        ];
        for name in ints {
            let _ = api.observe_property(handle, 0, name, MPV_FORMAT_INT64);
        }

        let strings = [
            "video-codec",
            "audio-codec",
            "hwdec-current",
            "aid",
            "sid",
        ];
        for name in strings {
            let _ = api.observe_property(handle, 0, name, MPV_FORMAT_STRING);
        }

        let _ = api.observe_property(handle, 0, "track-list", MPV_FORMAT_NONE);
    }
}

impl Drop for MpvEngine {
    fn drop(&mut self) {
        self.shutdown();
    }
}

// -----------------------------------------------------------------------------
// FFI Trampolines (Panic-Safe)
// -----------------------------------------------------------------------------

unsafe extern "C" fn gl_get_proc_trampoline(
    ctx: *mut c_void,
    name: *const c_char,
) -> *mut c_void {
    if ctx.is_null() || name.is_null() {
        return ptr::null_mut();
    }
    let res = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let holder = &*(ctx as *const GlProcBox);
        let c_name = CStr::from_ptr(name);
        (holder.func)(c_name) as *mut c_void
    }));
    res.unwrap_or(ptr::null_mut())
}

unsafe extern "C" fn render_update_trampoline(ctx: *mut c_void) {
    if ctx.is_null() {
        return;
    }
    let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let state = &*(ctx as *const RenderWakeBox);
        state.dirty.store(true, Ordering::Release);
        if let Some(ref sig) = state.sw_signal {
            if let Ok(mut pending) = sig.0.lock() {
                *pending = true;
                sig.1.notify_one();
            }
        } else {
            (state.wake_callback)();
        }
    }));
}

// -----------------------------------------------------------------------------
// Worker Command & Event Pump Thread
// -----------------------------------------------------------------------------

struct WorkerState {
    api: Arc<MpvApi>,
    handle: SendMpvHandle,
    snapshot: Arc<RwLock<MpvSnapshot>>,
    running: Arc<AtomicBool>,
    cfg: MpvEngineConfig,
    prefs_store: Option<PreferencesStore>,
    shaders_root: PathBuf,

    file_loaded: bool,
    pending_external_subs: Vec<PendingExternalSub>,
    pending_audio_track_index: Option<i64>,
    pending_subtitle_track_index: Option<i64>,
    last_volume_before_mute: f64,
    custom_user_agent_applied: bool,
    last_position_persist: Instant,
}

fn run_worker_loop(
    api: Arc<MpvApi>,
    handle: SendMpvHandle,
    cmd_rx: Receiver<MpvCommand>,
    snapshot: Arc<RwLock<MpvSnapshot>>,
    running: Arc<AtomicBool>,
    cfg: MpvEngineConfig,
    prefs_store: Option<PreferencesStore>,
) {
    let shaders_root = ensure_and_resolve_shaders_root(&cfg.paths);
    let initial_vol = cfg.initial_volume.clamp(0.0, 200.0);
    let mut state = WorkerState {
        api,
        handle,
        snapshot,
        running: Arc::clone(&running),
        shaders_root,
        file_loaded: false,
        pending_external_subs: Vec::new(),
        pending_audio_track_index: None,
        pending_subtitle_track_index: None,
        last_volume_before_mute: if initial_vol > 0.0 { initial_vol } else { 100.0 },
        custom_user_agent_applied: false,
        last_position_persist: Instant::now(),
        cfg,
        prefs_store,
    };

    // Apply initial runtime properties cleanly on worker startup.
    unsafe {
        let _ = state
            .api
            .set_property_f64(state.handle.0, "volume", initial_vol);
        let _ = state
            .api
            .set_property_flag(state.handle.0, "mute", initial_vol <= 0.0);
        let _ = state.api.set_property_f64(
            state.handle.0,
            "speed",
            state.cfg.default_playback_speed.clamp(0.25, 4.0),
        );
        apply_loop_property(&state.api, state.handle.0, state.cfg.loop_mode);
        apply_scale_mode_properties(&state.api, state.handle.0, state.cfg.scale_mode);
        if state.cfg.skip_silence {
            apply_skip_silence(&state.api, state.handle.0, true);
        }
    }

    while running.load(Ordering::Acquire) {
        // 1. Drain all queued UI commands without waiting.
        while let Ok(cmd) = cmd_rx.try_recv() {
            if matches!(cmd, MpvCommand::Shutdown) {
                running.store(false, Ordering::SeqCst);
                return;
            }
            execute_command(&mut state, cmd);
        }

        if !running.load(Ordering::Acquire) {
            break;
        }

        // 2. Wait for next libmpv event (woken instantaneously by `mpv_wakeup`).
        let event_ptr = unsafe { state.api.wait_event(state.handle.0, 0.25) };
        if event_ptr.is_null() {
            continue;
        }
        let mut current_ptr = event_ptr;
        loop {
            let ev = unsafe { *current_ptr };
            if ev.event_id == MPV_EVENT_NONE {
                break;
            }
            let should_exit = handle_mpv_event(&mut state, &ev);
            if should_exit || !running.load(Ordering::Acquire) {
                return;
            }
            current_ptr = unsafe { state.api.wait_event(state.handle.0, 0.0) };
            if current_ptr.is_null() {
                break;
            }
        }

        // 3. Periodic playback position persistence (~3s while playing).
        if state.last_position_persist.elapsed() >= POSITION_PERSIST_INTERVAL {
            state.last_position_persist = Instant::now();
            persist_worker_position(&state, false);
        }
    }
}

fn execute_command(state: &mut WorkerState, cmd: MpvCommand) {
    let h = state.handle.0;
    let api = &state.api;

    match cmd {
        MpvCommand::LoadPlaylist {
            items,
            start_index,
            start_position_sec,
            play_when_ready,
            resume,
            autoplay,
        } => {
            if let Some(r) = resume {
                state.cfg.resume_enabled = r;
            }
            if let Some(a) = autoplay {
                state.cfg.autoplay = a;
            }
            if items.is_empty() {
                execute_command(
                    state,
                    MpvCommand::Stop {
                        clear_playlist: true,
                    },
                );
                return;
            }
            let safe_idx = start_index.min(items.len() - 1);
            load_playlist_index(state, items, safe_idx, start_position_sec, play_when_ready);
        }
        MpvCommand::Play => {
            let (is_ended, playlist, idx) = {
                let s = state.snapshot.read().unwrap_or_else(|e| e.into_inner());
                (s.is_ended, s.playlist.clone(), s.playlist_index)
            };
            if is_ended {
                if let Some(i) = idx {
                    if i < playlist.len() {
                        load_playlist_index(state, playlist, i, Some(0.0), Some(true));
                        return;
                    }
                }
            }
            unsafe {
                let _ = api.set_property_flag(h, "pause", false);
            }
        }
        MpvCommand::Pause => {
            unsafe {
                let _ = api.set_property_flag(h, "pause", true);
            }
            persist_worker_position(state, false);
        }
        MpvCommand::TogglePause => {
            let (is_ended, playlist, idx) = {
                let s = state.snapshot.read().unwrap_or_else(|e| e.into_inner());
                (s.is_ended, s.playlist.clone(), s.playlist_index)
            };
            if is_ended {
                if let Some(i) = idx {
                    if i < playlist.len() {
                        load_playlist_index(state, playlist, i, Some(0.0), Some(true));
                        return;
                    }
                }
            }
            unsafe {
                let paused = api.get_property_flag(h, "pause").unwrap_or(true);
                let _ = api.set_property_flag(h, "pause", !paused);
                if !paused {
                    persist_worker_position(state, false);
                }
            }
        }
        MpvCommand::SeekAbs(pos_sec) => {
            let dur = state
                .snapshot
                .read()
                .unwrap_or_else(|e| e.into_inner())
                .duration_sec;
            let clamped = if dur > 0.0 {
                pos_sec.clamp(0.0, dur)
            } else {
                pos_sec.max(0.0)
            };
            let arg = format!("{clamped:.3}");
            unsafe {
                let _ = api.command(h, &["seek", &arg, "absolute"]);
            }
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.position_sec = clamped;
            snap.is_ended = false;
            snap.refresh_diagnostics_summary();
        }
        MpvCommand::SeekRel(delta_sec) => {
            let arg = format!("{delta_sec:.3}");
            unsafe {
                let _ = api.command(h, &["seek", &arg, "relative"]);
            }
        }
        MpvCommand::SetVolume(vol) => {
            let clamped = vol.clamp(0.0, 200.0);
            if clamped > 0.0 {
                state.last_volume_before_mute = clamped;
            }
            let muted = clamped <= 0.0;
            unsafe {
                let _ = api.set_property_f64(h, "volume", clamped);
                let _ = api.set_property_flag(h, "mute", muted);
            }
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.volume = clamped;
            snap.muted = muted;
            snap.refresh_diagnostics_summary();
        }
        MpvCommand::ToggleMute => {
            let currently_muted = state
                .snapshot
                .read()
                .unwrap_or_else(|e| e.into_inner())
                .muted;
            if currently_muted {
                let restore = if state.last_volume_before_mute > 0.0 {
                    state.last_volume_before_mute
                } else {
                    100.0
                };
                unsafe {
                    let _ = api.set_property_flag(h, "mute", false);
                    let _ = api.set_property_f64(h, "volume", restore);
                }
                let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
                snap.muted = false;
                snap.volume = restore;
                snap.refresh_diagnostics_summary();
            } else {
                let cur_vol = state
                    .snapshot
                    .read()
                    .unwrap_or_else(|e| e.into_inner())
                    .volume;
                if cur_vol > 0.0 {
                    state.last_volume_before_mute = cur_vol;
                }
                unsafe {
                    let _ = api.set_property_flag(h, "mute", true);
                }
                let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
                snap.muted = true;
                snap.refresh_diagnostics_summary();
            }
        }
        MpvCommand::SetSpeed(speed) => {
            let clamped = speed.clamp(0.25, 4.0);
            unsafe {
                let _ = api.set_property_f64(h, "speed", clamped);
            }
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.speed = clamped;
            snap.refresh_diagnostics_summary();
        }
        MpvCommand::Next => {
            let (playlist, idx, loop_mode) = {
                let s = state.snapshot.read().unwrap_or_else(|e| e.into_inner());
                (s.playlist.clone(), s.playlist_index, s.loop_mode)
            };
            if let Some(next_i) = next_playlist_index(playlist.len(), idx, loop_mode) {
                persist_worker_position(state, false);
                load_playlist_index(state, playlist, next_i, Some(0.0), Some(true));
            }
        }
        MpvCommand::Prev => {
            let (playlist, idx, loop_mode) = {
                let s = state.snapshot.read().unwrap_or_else(|e| e.into_inner());
                (s.playlist.clone(), s.playlist_index, s.loop_mode)
            };
            if let Some(prev_i) = prev_playlist_index(playlist.len(), idx, loop_mode) {
                persist_worker_position(state, false);
                load_playlist_index(state, playlist, prev_i, Some(0.0), Some(true));
            }
        }
        MpvCommand::FrameStep => unsafe {
            let _ = api.command(h, &["frame-step"]);
        },
        MpvCommand::FrameBack => unsafe {
            let _ = api.command(h, &["frame-back-step"]);
        },
        MpvCommand::SetAudioTrack(track_id) => {
            let val = if track_id <= 0 {
                "no".to_string()
            } else {
                track_id.to_string()
            };
            unsafe {
                let _ = api.set_property_string(h, "aid", &val);
            }
            refresh_tracks(api, h, &state.snapshot);
        }
        MpvCommand::SetSubTrack(track_id) => {
            let val = if track_id <= 0 {
                "no".to_string()
            } else {
                track_id.to_string()
            };
            unsafe {
                let _ = api.set_property_string(h, "sid", &val);
            }
            refresh_tracks(api, h, &state.snapshot);
        }
        MpvCommand::AddExternalSub { path, select } => {
            if path.trim().is_empty() {
                return;
            }
            if !state.file_loaded {
                // Defer until `MPV_EVENT_FILE_LOADED` so mpv never drops early `sub-add` calls.
                state.pending_external_subs.push(PendingExternalSub {
                    path,
                    select,
                });
                return;
            }
            let mode = if select { "select" } else { "auto" };
            unsafe {
                if let Err(err) = api.command(h, &["sub-add", &path, mode]) {
                    warn!(error = %err, "sub-add failed");
                }
            }
            refresh_tracks(api, h, &state.snapshot);
        }
        MpvCommand::SetSubDelay(delay_sec) => {
            unsafe {
                let _ = api.set_property_f64(h, "sub-delay", delay_sec);
            }
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.sub_delay_sec = delay_sec;
        }
        MpvCommand::SetAudioDelay(delay_sec) => {
            unsafe {
                let _ = api.set_property_f64(h, "audio-delay", delay_sec);
            }
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.audio_delay_sec = delay_sec;
        }
        MpvCommand::SetScaleMode(mode) => {
            unsafe { apply_scale_mode_properties(api, h, mode) };
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.scale_mode = mode;
            snap.refresh_diagnostics_summary();
        }
        MpvCommand::SetAnime4K { mode, quality } => {
            let (hdr_mode, gl_ready) = {
                let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
                snap.anime4k_mode = mode;
                snap.anime4k_quality = quality;
                snap.refresh_diagnostics_summary();
                (snap.hdr_mode, snap.render_backend == RenderBackend::OpenGl)
            };
            apply_shaders_and_hdr(api, h, &state.shaders_root, mode, quality, hdr_mode, gl_ready);
        }
        MpvCommand::SetHdr(mode) => {
            let (a4k_mode, a4k_q, gl_ready) = {
                let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
                snap.hdr_mode = mode;
                snap.refresh_diagnostics_summary();
                (
                    snap.anime4k_mode,
                    snap.anime4k_quality,
                    snap.render_backend == RenderBackend::OpenGl,
                )
            };
            apply_shaders_and_hdr(
                api,
                h,
                &state.shaders_root,
                a4k_mode,
                a4k_q,
                mode,
                gl_ready,
            );
        }
        MpvCommand::SetAbLoop { a_sec, b_sec } => {
            let a_str = a_sec
                .map(|v| format!("{:.3}", v.max(0.0)))
                .unwrap_or_else(|| "no".to_string());
            let b_str = b_sec
                .map(|v| format!("{:.3}", v.max(0.0)))
                .unwrap_or_else(|| "no".to_string());
            unsafe {
                let _ = api.set_property_string(h, "ab-loop-a", &a_str);
                let _ = api.set_property_string(h, "ab-loop-b", &b_str);
            }
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.ab_loop_a_sec = a_sec;
            snap.ab_loop_b_sec = b_sec;
        }
        MpvCommand::SetVideoEq(eq) => {
            let clamped = eq.clamped();
            unsafe {
                let _ = api.set_property_i64(h, "brightness", clamped.brightness as i64);
                let _ = api.set_property_i64(h, "contrast", clamped.contrast as i64);
                let _ = api.set_property_i64(h, "saturation", clamped.saturation as i64);
                let _ = api.set_property_i64(h, "gamma", clamped.gamma as i64);
                let _ = api.set_property_i64(h, "hue", clamped.hue as i64);
            }
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.video_eq = clamped;
        }
        MpvCommand::CaptureScreenshot { path, mode } => {
            let mode_arg = mode.as_mpv_arg();
            let res = unsafe {
                if let Some(ref file_path) = path {
                    api.command(h, &["screenshot-to-file", file_path, mode_arg])
                } else {
                    api.command(h, &["screenshot", mode_arg])
                }
            };
            if let Err(err) = res {
                warn!(error = %err, "Screenshot capture failed");
            }
        }
        MpvCommand::SetLoopMode(mode) => {
            unsafe { apply_loop_property(api, h, mode) };
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.loop_mode = mode;
        }
        MpvCommand::SetSkipSilence(enabled) => {
            unsafe { apply_skip_silence(api, h, enabled) };
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.skip_silence_enabled = enabled;
        }
        MpvCommand::Stop { clear_playlist } => {
            persist_worker_position(state, false);
            state.file_loaded = false;
            state.pending_external_subs.clear();
            state.pending_audio_track_index = None;
            state.pending_subtitle_track_index = None;
            unsafe {
                let _ = api.set_property_flag(h, "pause", true);
                let _ = api.command(h, &["stop"]);
            }
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.is_loading = false;
            snap.paused_for_cache = false;
            snap.is_playing = false;
            snap.is_paused = true;
            snap.is_ended = false;
            snap.position_sec = 0.0;
            snap.duration_sec = 0.0;
            snap.video_tracks.clear();
            snap.audio_tracks.clear();
            snap.subtitle_tracks.clear();
            snap.last_error = None;
            if clear_playlist {
                snap.playlist.clear();
                snap.playlist_index = None;
                snap.current_item = None;
            }
            snap.refresh_diagnostics_summary();
        }
        MpvCommand::Shutdown => {
            state.running.store(false, Ordering::SeqCst);
        }
    }
}

fn load_playlist_index(
    state: &mut WorkerState,
    items: Vec<MediaItem>,
    index: usize,
    start_position_sec: Option<f64>,
    play_when_ready: Option<bool>,
) {
    let item = items[index].clone();
    let saved_sec = state
        .prefs_store
        .as_ref()
        .and_then(|store| {
            store
                .get_playback_position(&item.uri)
                .or_else(|| store.get_playback_position(&item.media_id))
        })
        .map(|ms| if ms > 0 { (ms as f64) / 1000.0 } else { 0.0 })
        .unwrap_or(0.0);

    let effective_start = resolve_start_position_sec(
        start_position_sec,
        item.position_sec,
        saved_sec,
        state.cfg.resume_enabled,
    );
    let effective_play = play_when_ready.unwrap_or(state.cfg.autoplay);

    // Queue external subtitles to be added ONLY after `MPV_EVENT_FILE_LOADED`.
    state.file_loaded = false;
    state.pending_external_subs.clear();
    for (idx, sub_path) in item.external_subtitles.iter().enumerate() {
        if !sub_path.trim().is_empty() {
            state.pending_external_subs.push(PendingExternalSub {
                path: sub_path.clone(),
                select: idx == 0 && item.subtitle_track_index.is_none(),
            });
        }
    }
    state.pending_audio_track_index = item.audio_track_index;
    state.pending_subtitle_track_index = item.subtitle_track_index;

    let h = state.handle.0;
    let api = &state.api;

    // Headers
    let mut user_agent: Option<String> = None;
    let mut extra_headers = Vec::new();
    for (k, v) in &item.headers {
        if k.eq_ignore_ascii_case("user-agent") {
            if !v.trim().is_empty() {
                user_agent = Some(v.clone());
            }
        } else {
            extra_headers.push(format!("{k}:{v}"));
        }
    }

    unsafe {
        if let Some(ref ua) = user_agent {
            let _ = api.set_property_string(h, "user-agent", ua);
            state.custom_user_agent_applied = true;
        } else if state.custom_user_agent_applied {
            let _ = api.set_property_string(h, "user-agent", "libmpv");
            state.custom_user_agent_applied = false;
        }
        let _ = api.set_property_string(h, "http-header-fields", &extra_headers.join(","));
        let _ = api.set_property_string(h, "force-media-title", &item.title);

        // Reset `demuxer-lavf-o` / `stream-lavf-o` cleanly on non-`127.0.0.1` sources!
        if is_loopback_stream_uri(&item.uri) {
            let _ = api.set_property_string(
                h,
                "demuxer-lavf-o",
                "rw_timeout=120000000,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1,reconnect_delay_max=3",
            );
            let _ = api.set_property_string(
                h,
                "stream-lavf-o",
                "http_persistent=0,rw_timeout=120000000,reconnect=1,reconnect_on_network_error=1,reconnect_streamed=1,reconnect_delay_max=3",
            );
        } else {
            let _ = api.set_property_string(h, "demuxer-lavf-o", "");
            let _ = api.set_property_string(h, "stream-lavf-o", "");
        }

        let _ = api.set_property_flag(h, "pause", !effective_play);
    }

    let mut opts = format!("pause={}", if effective_play { "no" } else { "yes" });
    if effective_start > 0.0 {
        opts.push_str(&format!(",start={effective_start:.3}"));
    }

    let load_res = unsafe {
        match api.command(h, &["loadfile", &item.uri, "replace", "-1", &opts]) {
            Err(MpvFfiError::MpvApi {
                code: MPV_ERROR_INVALID_PARAMETER,
                ..
            }) => api.command(h, &["loadfile", &item.uri, "replace", &opts]),
            other => other,
        }
    };

    let loop_mode = {
        let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
        snap.playlist = items;
        snap.playlist_index = Some(index);
        snap.duration_sec = item.duration_sec.max(0.0);
        snap.position_sec = effective_start;
        snap.is_loading = load_res.is_ok();
        snap.is_ended = false;
        snap.is_paused = !effective_play;
        snap.is_playing = false;
        snap.last_error = load_res.as_ref().err().map(|e| e.to_string());
        snap.current_item = Some(item.clone());
        snap.refresh_diagnostics_summary();
        snap.loop_mode
    };

    unsafe {
        apply_loop_property(api, h, loop_mode);
    }

    if let Err(err) = load_res {
        error!(error = %err, "loadfile failed");
    } else {
        info!(
            title = %scrub_sensitive_text(&item.title),
            start_sec = effective_start,
            play = effective_play,
            "Queued media in libmpv"
        );
    }
}

fn handle_mpv_event(state: &mut WorkerState, ev: &MpvEvent) -> bool {
    match ev.event_id {
        MPV_EVENT_START_FILE => {
            state.file_loaded = false;
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.is_loading = true;
            snap.is_ended = false;
            snap.last_error = None;
            snap.refresh_diagnostics_summary();
        }
        MPV_EVENT_FILE_LOADED => {
            state.file_loaded = true;
            let h = state.handle.0;
            let api = &state.api;

            // Execute deferred `sub-add` calls ONLY after `MPV_EVENT_FILE_LOADED`!
            let subs = std::mem::take(&mut state.pending_external_subs);
            for sub in subs {
                let mode = if sub.select { "select" } else { "auto" };
                unsafe {
                    if let Err(err) = api.command(h, &["sub-add", &sub.path, mode]) {
                        warn!(error = %err, "Deferred sub-add failed after FILE_LOADED");
                    }
                }
            }

            refresh_tracks(api, h, &state.snapshot);

            // Apply optional preferred track indices once track list is populated.
            let audio_idx = state.pending_audio_track_index.take();
            let sub_idx = state.pending_subtitle_track_index.take();
            if audio_idx.is_some() || sub_idx.is_some() {
                let (a_id, s_id) = {
                    let snap = state.snapshot.read().unwrap_or_else(|e| e.into_inner());
                    let a = audio_idx.and_then(|i| {
                        if i < 0 {
                            Some(-1)
                        } else {
                            snap.audio_tracks.get(i as usize).map(|t| t.id)
                        }
                    });
                    let s = sub_idx.and_then(|i| {
                        if i < 0 {
                            Some(-1)
                        } else {
                            snap.subtitle_tracks.get(i as usize).map(|t| t.id)
                        }
                    });
                    (a, s)
                };
                unsafe {
                    if let Some(id) = a_id {
                        let val = if id <= 0 {
                            "no".to_string()
                        } else {
                            id.to_string()
                        };
                        let _ = api.set_property_string(h, "aid", &val);
                    }
                    if let Some(id) = s_id {
                        let val = if id <= 0 {
                            "no".to_string()
                        } else {
                            id.to_string()
                        };
                        let _ = api.set_property_string(h, "sid", &val);
                    }
                }
                refresh_tracks(api, h, &state.snapshot);
            }

            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.is_loading = false;
            snap.is_playing = !snap.is_paused && !snap.paused_for_cache;
            snap.last_error = None;
            snap.refresh_diagnostics_summary();
        }
        MPV_EVENT_VIDEO_RECONFIG => {
            let h = state.handle.0;
            let api = &state.api;
            let w = unsafe { api.get_property_i64(h, "video-params/w") }.unwrap_or(0);
            let height = unsafe { api.get_property_i64(h, "video-params/h") }.unwrap_or(0);
            let aspect = unsafe { api.get_property_f64(h, "video-params/aspect") }.unwrap_or(0.0);
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            if w > 0 {
                snap.video_width = w;
            }
            if height > 0 {
                snap.video_height = height;
            }
            if aspect > 0.0 {
                snap.video_aspect = aspect;
            }
            snap.refresh_diagnostics_summary();
        }
        MPV_EVENT_PLAYBACK_RESTART => {
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.is_loading = false;
            snap.refresh_diagnostics_summary();
        }
        MPV_EVENT_END_FILE => {
            state.file_loaded = false;
            if !ev.data.is_null() {
                let end_ev = unsafe { *(ev.data as *const MpvEventEndFile) };
                match end_ev.reason {
                    MPV_END_FILE_REASON_EOF => handle_playback_eof(state),
                    MPV_END_FILE_REASON_ERROR => {
                        let msg = if end_ev.error != 0 {
                            state.api.error_string(end_ev.error)
                        } else {
                            "Playback error".to_string()
                        };
                        error!(code = end_ev.error, error = %msg, "MPV_EVENT_END_FILE error");
                        let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
                        snap.is_loading = false;
                        snap.paused_for_cache = false;
                        snap.is_playing = false;
                        snap.last_error = Some(msg);
                        snap.refresh_diagnostics_summary();
                    }
                    MPV_END_FILE_REASON_STOP | MPV_END_FILE_REASON_REDIRECT => {
                        let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
                        snap.is_loading = false;
                        snap.paused_for_cache = false;
                        snap.refresh_diagnostics_summary();
                    }
                    _ => {}
                }
            }
        }
        MPV_EVENT_LOG_MESSAGE => {
            if !ev.data.is_null() {
                let msg = unsafe { *(ev.data as *const MpvEventLogMessage) };
                let prefix = c_ptr_to_lossy(msg.prefix);
                let level = c_ptr_to_lossy(msg.level);
                let text = scrub_sensitive_text(c_ptr_to_lossy(msg.text).trim());
                if !text.is_empty() {
                    if level.eq_ignore_ascii_case("error") || level.eq_ignore_ascii_case("fatal") {
                        error!(target: "libmpv", prefix = %prefix, "{text}");
                    } else if level.eq_ignore_ascii_case("warn") {
                        warn!(target: "libmpv", prefix = %prefix, "{text}");
                    } else {
                        debug!(target: "libmpv", prefix = %prefix, "{text}");
                    }
                }
            }
        }
        MPV_EVENT_PROPERTY_CHANGE => {
            if !ev.data.is_null() {
                let prop = unsafe { *(ev.data as *const MpvEventProperty) };
                if !prop.name.is_null() {
                    let name = unsafe { CStr::from_ptr(prop.name) }.to_string_lossy();
                    handle_property_change(state, &name, prop.format, prop.data);
                }
            }
        }
        MPV_EVENT_SHUTDOWN => {
            state.running.store(false, Ordering::SeqCst);
            let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
            snap.is_initialized = false;
            snap.is_playing = false;
            snap.refresh_diagnostics_summary();
            return true;
        }
        _ => {}
    }
    false
}

fn handle_playback_eof(state: &mut WorkerState) {
    persist_worker_position(state, true);
    let (playlist, current_index, loop_mode, autoplay) = {
        let s = state.snapshot.read().unwrap_or_else(|e| e.into_inner());
        (
            s.playlist.clone(),
            s.playlist_index,
            s.loop_mode,
            state.cfg.autoplay,
        )
    };

    if let Some(next_idx) = next_index_on_eof(playlist.len(), current_index, loop_mode, autoplay) {
        load_playlist_index(state, playlist, next_idx, Some(0.0), Some(true));
    } else {
        let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
        snap.is_ended = true;
        snap.is_playing = false;
        snap.is_loading = false;
        snap.paused_for_cache = false;
        snap.refresh_diagnostics_summary();
    }
}

fn handle_property_change(
    state: &mut WorkerState,
    name: &str,
    format: c_int,
    data: *mut c_void,
) {
    if name == "track-list" {
        refresh_tracks(&state.api, state.handle.0, &state.snapshot);
        return;
    }
    if data.is_null() {
        return;
    }

    let mut snap = state.snapshot.write().unwrap_or_else(|e| e.into_inner());
    match (name, format) {
        ("time-pos", MPV_FORMAT_DOUBLE) => {
            snap.position_sec = (unsafe { *(data as *const f64) }).max(0.0);
        }
        ("duration", MPV_FORMAT_DOUBLE) => {
            snap.duration_sec = (unsafe { *(data as *const f64) }).max(0.0);
            snap.refresh_diagnostics_summary();
        }
        ("demuxer-cache-duration", MPV_FORMAT_DOUBLE) => {
            snap.demuxer_cache_sec = (unsafe { *(data as *const f64) }).max(0.0);
        }
        ("speed", MPV_FORMAT_DOUBLE) => {
            snap.speed = unsafe { *(data as *const f64) };
        }
        ("video-params/aspect", MPV_FORMAT_DOUBLE) => {
            snap.video_aspect = unsafe { *(data as *const f64) };
        }
        ("container-fps", MPV_FORMAT_DOUBLE) => {
            snap.fps = unsafe { *(data as *const f64) };
            snap.refresh_diagnostics_summary();
        }
        ("pause", MPV_FORMAT_FLAG) => {
            let paused = unsafe { *(data as *const c_int) } != 0;
            snap.is_paused = paused;
            snap.is_playing =
                !paused && !snap.paused_for_cache && !snap.is_loading && !snap.is_ended;
            snap.refresh_diagnostics_summary();
        }
        ("core-idle", MPV_FORMAT_FLAG) => {
            snap.is_core_idle = unsafe { *(data as *const c_int) } != 0;
        }
        ("paused-for-cache", MPV_FORMAT_FLAG) => {
            let buffering = unsafe { *(data as *const c_int) } != 0;
            snap.paused_for_cache = buffering;
            snap.is_playing =
                !snap.is_paused && !buffering && !snap.is_loading && !snap.is_ended;
            snap.refresh_diagnostics_summary();
        }
        ("eof-reached", MPV_FORMAT_FLAG) => {
            snap.is_ended = unsafe { *(data as *const c_int) } != 0;
            snap.refresh_diagnostics_summary();
        }
        ("video-params/w", MPV_FORMAT_INT64) => {
            snap.video_width = unsafe { *(data as *const i64) };
            snap.refresh_diagnostics_summary();
        }
        ("video-params/h", MPV_FORMAT_INT64) => {
            snap.video_height = unsafe { *(data as *const i64) };
            snap.refresh_diagnostics_summary();
        }
        ("video-bitrate", MPV_FORMAT_INT64) => {
            snap.video_bitrate = unsafe { *(data as *const i64) };
        }
        ("audio-bitrate", MPV_FORMAT_INT64) => {
            snap.audio_bitrate = unsafe { *(data as *const i64) };
        }
        ("frame-drop-count", MPV_FORMAT_INT64) => {
            snap.dropped_frames = unsafe { *(data as *const i64) }.max(0);
        }
        ("video-codec", MPV_FORMAT_STRING) => {
            let c_ptr = unsafe { *(data as *const *const c_char) };
            snap.video_codec = c_ptr_to_opt_string(c_ptr);
            snap.refresh_diagnostics_summary();
        }
        ("audio-codec", MPV_FORMAT_STRING) => {
            let c_ptr = unsafe { *(data as *const *const c_char) };
            snap.audio_codec = c_ptr_to_opt_string(c_ptr);
            snap.refresh_diagnostics_summary();
        }
        ("hwdec-current", MPV_FORMAT_STRING) => {
            let c_ptr = unsafe { *(data as *const *const c_char) };
            snap.hwdec_active = c_ptr_to_opt_string(c_ptr);
            snap.refresh_diagnostics_summary();
        }
        ("aid", MPV_FORMAT_STRING) | ("sid", MPV_FORMAT_STRING) => {
            drop(snap);
            refresh_tracks(&state.api, state.handle.0, &state.snapshot);
        }
        _ => {}
    }
}

fn persist_worker_position(state: &WorkerState, reset_to_zero: bool) {
    let Some(ref store) = state.prefs_store else {
        return;
    };
    let snap = state.snapshot.read().unwrap_or_else(|e| e.into_inner());
    let Some(ref item) = snap.current_item else {
        return;
    };
    if !reset_to_zero && (!snap.is_playing || snap.position_sec <= 0.0) {
        return;
    }
    let pos_ms = if reset_to_zero {
        0
    } else {
        (snap.position_sec * 1000.0) as i64
    };
    let _ = store.save_playback_position(&item.uri, pos_ms);
}

fn refresh_tracks(api: &MpvApi, handle: *mut MpvHandle, snapshot: &Arc<RwLock<MpvSnapshot>>) {
    let Ok(Some(raw_json)) = (unsafe { api.get_property_string(handle, "track-list") }) else {
        return;
    };
    if let Ok((video_tracks, audio_tracks, subtitle_tracks)) = parse_track_list_json(&raw_json) {
        let mut snap = snapshot.write().unwrap_or_else(|e| e.into_inner());
        snap.video_tracks = video_tracks;
        snap.audio_tracks = audio_tracks;
        snap.subtitle_tracks = subtitle_tracks;
    }
}

unsafe fn apply_loop_property(api: &MpvApi, handle: *mut MpvHandle, mode: LoopMode) {
    let val = if mode == LoopMode::One { "inf" } else { "no" };
    let _ = api.set_property_string(handle, "loop-file", val);
}

unsafe fn apply_scale_mode_properties(api: &MpvApi, handle: *mut MpvHandle, mode: ScaleMode) {
    let props = scale_mode_mpv_properties(mode);
    let _ = api.set_property_string(handle, "keepaspect", props.keepaspect);
    let _ = api.set_property_f64(handle, "panscan", props.panscan);
    let _ = api.set_property_string(handle, "video-aspect-override", props.video_aspect_override);
}

unsafe fn apply_skip_silence(api: &MpvApi, handle: *mut MpvHandle, enabled: bool) {
    let filter = if enabled {
        "silenceremove=stop_periods=-1:stop_duration=0.3:stop_threshold=-40dB"
    } else {
        ""
    };
    let _ = api.command(handle, &["af", "set", filter]);
}

fn apply_shaders_and_hdr(
    api: &MpvApi,
    handle: *mut MpvHandle,
    shaders_root: &std::path::Path,
    anime4k_mode: Anime4KMode,
    anime4k_quality: Anime4KQuality,
    hdr_mode: HdrMode,
    gl_pipeline_ready: bool,
) {
    let plan = build_shader_chain_plan(
        shaders_root,
        anime4k_mode,
        anime4k_quality,
        hdr_mode,
        gl_pipeline_ready,
        true,
    );

    unsafe {
        let _ = api.set_property_string(
            handle,
            "target-colorspace-hint",
            plan.hdr_options.target_colorspace_hint,
        );
        let _ = api.set_property_string(handle, "target-trc", plan.hdr_options.target_trc);
        let _ = api.set_property_string(handle, "target-prim", plan.hdr_options.target_prim);
        let _ = api.set_property_string(handle, "tone-mapping", plan.hdr_options.tone_mapping);
        let _ = api.set_property_string(
            handle,
            "hdr-compute-peak",
            plan.hdr_options.hdr_compute_peak,
        );

        let _ = api.command(handle, &["change-list", "glsl-shaders", "clr", ""]);
        for shader_path in &plan.glsl_shaders {
            let p_str = shader_path.to_string_lossy();
            if let Err(err) = api.command(handle, &["change-list", "glsl-shaders", "append", &p_str])
            {
                warn!(shader = %p_str, error = %err, "Failed to append GLSL shader");
            }
        }
    }

    if plan.anime4k_missing {
        warn!(mode = ?anime4k_mode, quality = ?anime4k_quality, "Anime4K shaders missing on disk");
    }
    if plan.hdr_toys_missing {
        warn!(mode = ?hdr_mode, "hdr-toys GLSL shaders missing on disk; using mpv built-in tone mapping");
    }
}

// -----------------------------------------------------------------------------
// Software Fallback Render Thread
// -----------------------------------------------------------------------------

fn run_sw_render_loop(
    api: Arc<MpvApi>,
    ctx: SendMpvRenderContext,
    running: Arc<AtomicBool>,
    signal: Arc<(Mutex<bool>, Condvar)>,
    viewport: Arc<Mutex<(u32, u32)>>,
    frame_slot: Arc<RwLock<Option<SwVideoFrame>>>,
    wake_callback: RenderWakeCallback,
) {
    let mut scratch_bgra: Vec<u8> = Vec::new();
    let seq_counter = AtomicU64::new(1);

    while running.load(Ordering::Acquire) {
        {
            let mut pending = signal.0.lock().unwrap_or_else(|e| e.into_inner());
            if !*pending && running.load(Ordering::Acquire) {
                let (guard, _) = signal
                    .1
                    .wait_timeout(pending, Duration::from_millis(250))
                    .unwrap_or_else(|e| e.into_inner());
                pending = guard;
            }
            *pending = false;
        }
        if !running.load(Ordering::Acquire) {
            break;
        }

        let flags = unsafe { (api.mpv_render_context_update)(ctx.0) };
        if (flags & MPV_RENDER_UPDATE_FRAME) == 0 {
            continue;
        }

        let (w, h) = *viewport.lock().unwrap_or_else(|e| e.into_inner());
        let w = w.clamp(SW_MIN_DIM, SW_MAX_WIDTH);
        let h = h.clamp(SW_MIN_DIM, SW_MAX_HEIGHT);
        let stride = (w as usize) * 4;
        let byte_len = stride * (h as usize);

        if scratch_bgra.len() != byte_len {
            scratch_bgra.resize(byte_len, 0);
        }

        let mut sw_size: [c_int; 2] = [w as c_int, h as c_int];
        let mut sw_stride: usize = stride;
        let mut block_time: c_int = 0;

        let mut params = [
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_SW_SIZE,
                data: sw_size.as_mut_ptr().cast(),
            },
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_SW_FORMAT,
                data: MPV_SW_FORMAT_BGRA.as_ptr() as *mut c_void,
            },
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_SW_STRIDE,
                data: (&mut sw_stride as *mut usize).cast(),
            },
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_SW_POINTER,
                data: scratch_bgra.as_mut_ptr().cast(),
            },
            MpvRenderParam {
                param_type: MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME,
                data: (&mut block_time as *mut c_int).cast(),
            },
            MpvRenderParam::invalid(),
        ];

        let rc = unsafe { (api.mpv_render_context_render)(ctx.0, params.as_mut_ptr()) };
        if rc >= 0 {
            let seq = seq_counter.fetch_add(1, Ordering::Relaxed);
            {
                let mut slot = frame_slot.write().unwrap_or_else(|e| e.into_inner());
                *slot = Some(SwVideoFrame {
                    width: w,
                    height: h,
                    stride,
                    bgra: scratch_bgra.clone(),
                    sequence: seq,
                });
            }
            if let Some(report_swap) = api.mpv_render_context_report_swap {
                unsafe { report_swap(ctx.0) };
            }
            wake_callback();
        }
    }
}

// -----------------------------------------------------------------------------
// Pure Helper Functions (Testable Without `libmpv-2.dll`)
// -----------------------------------------------------------------------------

pub fn is_loopback_stream_uri(uri: &str) -> bool {
    let lower = uri.trim().to_ascii_lowercase();
    lower.starts_with("http://127.0.0.1") || lower.starts_with("http://localhost")
}

pub fn resolve_start_position_sec(
    explicit_start_sec: Option<f64>,
    item_position_sec: f64,
    saved_history_sec: f64,
    resume_enabled: bool,
) -> f64 {
    if let Some(explicit) = explicit_start_sec {
        return explicit.max(0.0);
    }
    if !resume_enabled {
        return 0.0;
    }
    if item_position_sec > 0.0 {
        item_position_sec
    } else {
        saved_history_sec.max(0.0)
    }
}

pub fn next_index_on_eof(
    playlist_len: usize,
    current_index: Option<usize>,
    loop_mode: LoopMode,
    autoplay: bool,
) -> Option<usize> {
    if playlist_len == 0 {
        return None;
    }
    let idx = current_index?;
    if idx >= playlist_len {
        return None;
    }
    if loop_mode == LoopMode::One {
        return Some(idx);
    }
    if !autoplay {
        return None;
    }
    if idx + 1 < playlist_len {
        Some(idx + 1)
    } else if loop_mode == LoopMode::All {
        Some(0)
    } else {
        None
    }
}

pub fn next_playlist_index(
    playlist_len: usize,
    current_index: Option<usize>,
    loop_mode: LoopMode,
) -> Option<usize> {
    if playlist_len == 0 {
        return None;
    }
    let idx = current_index?;
    if idx + 1 < playlist_len {
        Some(idx + 1)
    } else if loop_mode == LoopMode::All {
        Some(0)
    } else {
        None
    }
}

pub fn prev_playlist_index(
    playlist_len: usize,
    current_index: Option<usize>,
    loop_mode: LoopMode,
) -> Option<usize> {
    if playlist_len == 0 {
        return None;
    }
    let idx = current_index?;
    if idx > 0 {
        Some(idx - 1)
    } else if loop_mode == LoopMode::All {
        Some(playlist_len - 1)
    } else {
        None
    }
}

pub fn parse_track_list_json(
    raw_json: &str,
) -> Result<(Vec<TrackInfo>, Vec<TrackInfo>, Vec<TrackInfo>)> {
    let val: serde_json::Value = serde_json::from_str(raw_json)?;
    let arr = val
        .as_array()
        .ok_or_else(|| anyhow!("Expected JSON array for track-list"))?;

    let mut video_tracks = Vec::new();
    let mut audio_tracks = Vec::new();
    let mut subtitle_tracks = Vec::new();

    for entry in arr {
        let Some(obj) = entry.as_object() else {
            continue;
        };
        let Some(track_type) = obj.get("type").and_then(|v| v.as_str()) else {
            continue;
        };
        let Some(id) = obj.get("id").and_then(|v| v.as_i64()) else {
            continue;
        };
        let raw_title = obj
            .get("title")
            .and_then(|v| v.as_str())
            .unwrap_or_default();
        let lang = obj
            .get("lang")
            .and_then(|v| v.as_str())
            .map(ToString::to_string);
        let codec = obj
            .get("codec")
            .and_then(|v| v.as_str())
            .map(ToString::to_string);
        let is_selected = obj.get("selected").and_then(|v| v.as_bool()) == Some(true);
        let is_default = obj.get("default").and_then(|v| v.as_bool()) == Some(true);
        let is_forced = obj.get("forced").and_then(|v| v.as_bool()) == Some(true);
        let is_external = obj.get("external").and_then(|v| v.as_bool()) == Some(true);
        let channels = obj
            .get("demux-channel-count")
            .and_then(|v| v.as_i64())
            .or_else(|| obj.get("audio-channels").and_then(|v| v.as_i64()))
            .unwrap_or(0);
        let sample_rate = obj
            .get("demux-samplerate")
            .and_then(|v| v.as_i64())
            .unwrap_or(0);
        let bitrate = obj
            .get("demux-bitrate")
            .and_then(|v| v.as_i64())
            .unwrap_or(0);
        let width = obj.get("demux-w").and_then(|v| v.as_i64()).unwrap_or(0);
        let height = obj.get("demux-h").and_then(|v| v.as_i64()).unwrap_or(0);
        let fps = obj.get("demux-fps").and_then(|v| v.as_f64()).unwrap_or(0.0);

        let target = match track_type {
            "video" => &mut video_tracks,
            "audio" => &mut audio_tracks,
            "sub" => &mut subtitle_tracks,
            _ => continue,
        };
        let idx = target.len();
        let title = build_track_title(track_type, idx, lang.as_deref(), raw_title);
        target.push(TrackInfo {
            id,
            index: idx,
            track_type: track_type.to_string(),
            title,
            language: lang,
            codec,
            is_selected,
            is_default,
            is_forced,
            is_external,
            channels,
            sample_rate,
            bitrate,
            width,
            height,
            fps,
        });
    }

    Ok((video_tracks, audio_tracks, subtitle_tracks))
}

fn build_track_title(track_type: &str, index: usize, lang: Option<&str>, raw_title: &str) -> String {
    let clean_title = raw_title.trim();
    let clean_lang = lang
        .map(str::trim)
        .filter(|s| !s.is_empty() && !s.eq_ignore_ascii_case("und"));

    match (clean_title.is_empty(), clean_lang) {
        (false, Some(l))
            if !clean_title
                .to_ascii_lowercase()
                .contains(&l.to_ascii_lowercase()) =>
        {
            format!("{clean_title} ({l})")
        }
        (false, _) => clean_title.to_string(),
        (true, Some(l)) => format!("{} Track {}", l.to_ascii_uppercase(), index + 1),
        (true, None) => match track_type {
            "audio" => format!("Audio Track {}", index + 1),
            "sub" => format!("Subtitle Track {}", index + 1),
            _ => format!("Video Track {}", index + 1),
        },
    }
}

fn c_ptr_to_lossy<'a>(ptr: *const c_char) -> std::borrow::Cow<'a, str> {
    if ptr.is_null() {
        std::borrow::Cow::Borrowed("")
    } else {
        unsafe { CStr::from_ptr(ptr) }.to_string_lossy()
    }
}

fn c_ptr_to_opt_string(ptr: *const c_char) -> Option<String> {
    if ptr.is_null() {
        None
    } else {
        Some(unsafe { CStr::from_ptr(ptr) }.to_string_lossy().into_owned())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn scale_mode_mapping_matches_mpv_properties() {
        let fit = scale_mode_mpv_properties(ScaleMode::Fit);
        assert_eq!(fit.keepaspect, "yes");
        assert_eq!(fit.panscan, 0.0);
        assert_eq!(fit.video_aspect_override, "-1");

        let crop = scale_mode_mpv_properties(ScaleMode::Crop);
        assert_eq!(crop.keepaspect, "yes");
        assert_eq!(crop.panscan, 1.0);
        assert_eq!(crop.video_aspect_override, "-1");

        let stretch = scale_mode_mpv_properties(ScaleMode::Stretch);
        assert_eq!(stretch.keepaspect, "no");
        assert_eq!(stretch.panscan, 0.0);
        assert_eq!(stretch.video_aspect_override, "-1");

        assert_eq!(ScaleMode::Fit.next(), ScaleMode::Crop);
        assert_eq!(ScaleMode::Crop.next(), ScaleMode::Stretch);
        assert_eq!(ScaleMode::Stretch.next(), ScaleMode::Fit);
    }

    #[test]
    fn resume_and_autoplay_state_transitions() {
        // Explicit start always wins.
        assert_eq!(resolve_start_position_sec(Some(42.5), 10.0, 99.0, false), 42.5);
        // Resume disabled ignores both item_position_sec and saved history.
        assert_eq!(resolve_start_position_sec(None, 10.0, 99.0, false), 0.0);
        // Resume enabled uses item position first, then saved history.
        assert_eq!(resolve_start_position_sec(None, 15.0, 99.0, true), 15.0);
        assert_eq!(resolve_start_position_sec(None, 0.0, 99.0, true), 99.0);

        // EOF transitions honor LoopMode and autoplay.
        assert_eq!(next_index_on_eof(3, Some(1), LoopMode::One, false), Some(1));
        assert_eq!(next_index_on_eof(3, Some(1), LoopMode::Off, false), None);
        assert_eq!(next_index_on_eof(3, Some(1), LoopMode::Off, true), Some(2));
        assert_eq!(next_index_on_eof(3, Some(2), LoopMode::Off, true), None);
        assert_eq!(next_index_on_eof(3, Some(2), LoopMode::All, true), Some(0));
        assert_eq!(next_index_on_eof(3, Some(2), LoopMode::All, false), None);
    }

    #[test]
    fn loopback_uri_detection_distinguishes_proxy_from_direct_sources() {
        assert!(is_loopback_stream_uri("http://127.0.0.1:54321/stream/abc/video.mkv"));
        assert!(is_loopback_stream_uri("http://localhost:8080/stream/1"));
        assert!(!is_loopback_stream_uri("https://cdn.example.invalid/movie.mp4"));
        assert!(!is_loopback_stream_uri("C:\\Videos\\episode.mkv"));
    }

    #[test]
    fn track_list_json_parses_video_audio_and_subtitles() {
        let raw = r#"[
            {"id":1,"type":"video","codec":"hevc","selected":true,"demux-w":3840,"demux-h":2160,"demux-fps":23.976},
            {"id":2,"type":"audio","title":"Japanese","lang":"jpn","codec":"flac","selected":true,"default":true,"demux-channel-count":2,"demux-samplerate":48000},
            {"id":3,"type":"sub","title":"Signs","lang":"eng","codec":"ass","selected":false,"forced":true,"external":true}
        ]"#;

        let (v, a, s) = parse_track_list_json(raw).expect("valid track list JSON");
        assert_eq!(v.len(), 1);
        assert_eq!(v[0].width, 3840);
        assert_eq!(v[0].height, 2160);
        assert_eq!(v[0].codec.as_deref(), Some("hevc"));

        assert_eq!(a.len(), 1);
        assert_eq!(a[0].id, 2);
        assert_eq!(a[0].title, "Japanese (jpn)");
        assert_eq!(a[0].channels, 2);
        assert!(a[0].is_selected);

        assert_eq!(s.len(), 1);
        assert_eq!(s[0].id, 3);
        assert!(s[0].is_forced);
        assert!(s[0].is_external);
    }

    #[test]
    fn engine_clean_state_transitions_and_shutdown_without_dll() {
        let cfg = MpvEngineConfig {
            paths: AppPaths::from_root(std::env::temp_dir().join("krypton_mpv_unit_state_test")),
            native_search_dirs: vec![std::env::temp_dir().join("krypton_mpv_nonexistent_dll_dir")],
            ..MpvEngineConfig::default()
        };
        let engine = MpvEngine::new(cfg);

        assert!(!engine.is_initialized());
        assert_eq!(engine.render_backend(), RenderBackend::None);
        assert!(engine.send(MpvCommand::Play).is_err());

        // Optimistic snapshot state updates cleanly even before initialize().
        let _ = engine.set_scale_mode(ScaleMode::Crop);
        let _ = engine.set_anime4k(Anime4KMode::ModeA, Anime4KQuality::High);
        let _ = engine.set_hdr(HdrMode::Bt2390);
        let _ = engine.set_video_eq(VideoEq {
            brightness: 250,
            contrast: -200,
            saturation: 15,
            gamma: 5,
            hue: -10,
        });
        let _ = engine.set_ab_loop(Some(10.0), Some(20.0));

        let snap = engine.snapshot();
        assert_eq!(snap.scale_mode, ScaleMode::Crop);
        assert_eq!(snap.anime4k_mode, Anime4KMode::ModeA);
        assert_eq!(snap.anime4k_quality, Anime4KQuality::High);
        assert_eq!(snap.hdr_mode, HdrMode::Bt2390);
        assert_eq!(snap.video_eq.brightness, 100);
        assert_eq!(snap.video_eq.contrast, -100);
        assert_eq!(snap.ab_loop_a_sec, Some(10.0));
        assert_eq!(snap.ab_loop_b_sec, Some(20.0));
        assert!(snap.diagnostics_summary.contains("backend=None"));

        // Shutdown & free_gl_render_context are idempotent and panic-free when uninitialized.
        engine.free_gl_render_context();
        engine.shutdown();
        engine.shutdown();
    }
}
