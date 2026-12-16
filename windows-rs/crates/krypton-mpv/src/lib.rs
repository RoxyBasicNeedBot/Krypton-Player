pub mod engine;
pub mod ffi;
pub mod shaders;

pub use engine::{
    is_loopback_stream_uri, next_index_on_eof, next_playlist_index, parse_track_list_json,
    prev_playlist_index, resolve_start_position_sec, scale_mode_mpv_properties,
    GlGetProcAddressFn, MediaItem, MpvCommand, MpvEngine, MpvEngineConfig, MpvSnapshot,
    RenderBackend, RenderWakeCallback, ScaleMode, ScaleMpvProperties, ScreenshotMode,
    SwVideoFrame, TrackInfo, VideoEq,
};
pub use ffi::{
    resolve_wgl_proc_address, MpvApi, MpvEvent, MpvEventEndFile, MpvEventLogMessage,
    MpvEventProperty, MpvFfiError, MpvHandle, MpvOpenGlFbo, MpvOpenGlInitParams,
    MpvRenderContext, MpvRenderParam, MPV_END_FILE_REASON_EOF, MPV_END_FILE_REASON_ERROR,
    MPV_END_FILE_REASON_QUIT, MPV_END_FILE_REASON_REDIRECT, MPV_END_FILE_REASON_STOP,
    MPV_ERROR_INVALID_PARAMETER, MPV_ERROR_PROPERTY_NOT_FOUND, MPV_ERROR_PROPERTY_UNAVAILABLE,
    MPV_ERROR_SUCCESS, MPV_EVENT_AUDIO_RECONFIG, MPV_EVENT_COMMAND_REPLY, MPV_EVENT_END_FILE,
    MPV_EVENT_FILE_LOADED, MPV_EVENT_GET_PROPERTY_REPLY, MPV_EVENT_LOG_MESSAGE, MPV_EVENT_NONE,
    MPV_EVENT_PLAYBACK_RESTART, MPV_EVENT_PROPERTY_CHANGE, MPV_EVENT_QUEUE_OVERFLOW,
    MPV_EVENT_SEEK, MPV_EVENT_SET_PROPERTY_REPLY, MPV_EVENT_SHUTDOWN, MPV_EVENT_START_FILE,
    MPV_EVENT_VIDEO_RECONFIG, MPV_FORMAT_DOUBLE, MPV_FORMAT_FLAG, MPV_FORMAT_INT64,
    MPV_FORMAT_NODE, MPV_FORMAT_NONE, MPV_FORMAT_OSD_STRING, MPV_FORMAT_STRING,
    MPV_RENDER_API_TYPE_OPENGL, MPV_RENDER_API_TYPE_SW, MPV_RENDER_PARAM_ADVANCED_CONTROL,
    MPV_RENDER_PARAM_API_TYPE, MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME, MPV_RENDER_PARAM_FLIP_Y,
    MPV_RENDER_PARAM_INVALID, MPV_RENDER_PARAM_NEXT_FRAME_INFO, MPV_RENDER_PARAM_OPENGL_FBO,
    MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, MPV_RENDER_PARAM_SKIP_RENDERING,
    MPV_RENDER_PARAM_SW_FORMAT, MPV_RENDER_PARAM_SW_POINTER, MPV_RENDER_PARAM_SW_SIZE,
    MPV_RENDER_PARAM_SW_STRIDE, MPV_RENDER_UPDATE_FRAME, MPV_SW_FORMAT_BGRA,
};
pub use krypton_core::LoopMode;
pub use shaders::{
    anime4k_shader_filenames, anime4k_shader_paths, build_shader_chain_plan,
    default_shaders_root_dir, ensure_and_resolve_shaders_root, hdr_mpv_options,
    hdr_toys_shader_paths, Anime4KMode, Anime4KQuality, HdrMode, HdrMpvOptions, HdrOutputMode,
    HdrToneMapProfile, ShaderChainPlan,
};
