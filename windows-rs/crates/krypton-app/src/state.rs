use std::collections::{HashMap, HashSet, VecDeque};
use std::path::PathBuf;
use std::sync::Arc;
use std::time::{Duration, Instant};

use eframe::egui::{self, ColorImage, TextureHandle, TextureOptions};
use image::GenericImageView;
use krypton_core::ipc::{IpcCommand, IpcServerHandle};
use krypton_core::preferences::{
    ApplicationPreferences, DesktopLibraryState, PlayerPreferences, PreferencesStore, SearchHistory,
};
use krypton_core::scanner::{
    find_companion_subtitles, pretty_media_title, resolve_dropped_paths, scan_directories,
    ScanResult, ScannedMediaItem,
};
use krypton_core::shortcuts::ShortcutCatalog;
use krypton_core::telemetry::{
    build_sanitized_dump_report, export_sanitized_dump_log, record_breadcrumb, set_sentry_enabled,
    Level, TelemetryGuard,
};
use krypton_core::{build_config, AppPaths, KeyChord};
use krypton_mpv::{MediaItem, MpvEngine, MpvEngineConfig, MpvSnapshot};
use krypton_net::{
    ChannelPostDto, ChannelResponse, ChannelStatsResponse, FanartMovieResponse, FanartTvResponse,
    ImdbBoxOffice, ImdbTitle, KryptonNetClient, LyricLine, NetworkConfig, ReleaseInfo,
    SubtitleSearchItem, SyncEvent, TelegramUserProfileResponse, TelegramVideoDto, TmdbMovie,
    TmdbMovieDetails, TmdbSearchResult, TmdbTvSeasonDetails, TmdbTvShow, TmdbTvShowDetails,
    WatchPartyClient,
};
use krypton_tdlib::{
    StreamingProxyServer, TdlibAuthState, TdlibChat, TdlibController, TdlibDiagnosticsSnapshot,
    TdlibDownloadTask, TdlibMediaMessage, TdlibStreamSource,
};
use qrcode::QrCode;
use tokio::runtime::Runtime;
use tokio::sync::mpsc;

const MAX_CACHED_TEXTURES: usize = 96;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NavTab {
    Home,
    Explore,
    Telegram,
    Search,
    Settings,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum HomeSubView {
    Library,
    Folder(usize),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ExploreCategory {
    Trending,
    Movies,
    Series,
    TopRated,
    Upcoming,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ExploreDetailTarget {
    Movie { id: i32, title: String },
    Tv { id: i32, title: String },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TelegramSubTab {
    MyCloud,
    Channels,
    Downloads,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CloudFilter {
    All,
    Liked,
    WatchLater,
    SavedMessages,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SettingsSubTab {
    Appearance,
    Playback,
    ShadersHdr,
    Shortcuts,
    TelemetrySentry,
    StorageAbout,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PlayerSidePanel {
    None,
    Tracks,
    OnlineSubs,
    Lyrics,
    ShadersHdr,
    WatchParty,
    StatsHud,
}

#[derive(Debug, Clone)]
pub enum ExploreDetailData {
    Loading(String),
    Movie {
        details: TmdbMovieDetails,
        fanart: Option<FanartMovieResponse>,
        box_office: Option<ImdbBoxOffice>,
        imdb_info: Option<ImdbTitle>,
    },
    Tv {
        details: TmdbTvShowDetails,
        fanart: Option<FanartTvResponse>,
        selected_season: i32,
        season_details: Option<TmdbTvSeasonDetails>,
    },
    Failed(String),
}

pub enum BackgroundEvent {
    LibraryScanned(ScanResult),
    ImageDecoded {
        url: String,
        width: usize,
        height: usize,
        rgba: Vec<u8>,
    },
    ImageFailed(String),
    ExploreLoaded {
        trending_movies: Vec<TmdbMovie>,
        trending_tv: Vec<TmdbTvShow>,
        popular_movies: Vec<TmdbMovie>,
        popular_tv: Vec<TmdbTvShow>,
        top_rated_movies: Vec<TmdbMovie>,
        upcoming_movies: Vec<TmdbMovie>,
        error: Option<String>,
    },
    ExploreDetailLoaded(ExploreDetailData),
    TvSeasonLoaded {
        tv_id: i32,
        season_number: i32,
        details: TmdbTvSeasonDetails,
    },
    SearchResultsLoaded {
        query: String,
        tmdb: Vec<TmdbSearchResult>,
        error: Option<String>,
    },
    DeviceApprovalPolled {
        status: String,
        approval_token: Option<String>,
        message: Option<String>,
    },
    GatewayAuthVerified {
        profile: Option<TelegramUserProfileResponse>,
        videos: Vec<TelegramVideoDto>,
        channels: Vec<ChannelResponse>,
        bot_token: Option<String>,
        api_id: Option<i32>,
        api_hash: Option<String>,
        error: Option<String>,
    },
    ChannelFeedLoaded {
        channel_id: i64,
        posts: Vec<ChannelPostDto>,
        videos: Vec<TelegramVideoDto>,
        stats: Option<ChannelStatsResponse>,
        error: Option<String>,
    },
    SavedMessagesLoaded(Vec<TdlibMediaMessage>),
    TdlibChatsLoaded(Vec<TdlibChat>),
    TdlibChatMediaLoaded {
        title: String,
        items: Vec<TdlibMediaMessage>,
    },
    OnlineSubsLoaded {
        query: String,
        items: Vec<SubtitleSearchItem>,
        error: Option<String>,
    },
    OnlineSubDownloaded {
        local_path: String,
    },
    TranslatedNoteReady(String),
    LyricsLoaded {
        title: String,
        lines: Vec<LyricLine>,
        plain: Option<String>,
        error: Option<String>,
    },
    SyncRoomJoined {
        room_id: String,
        host: String,
        stream_url: Option<String>,
        error: Option<String>,
    },
    SyncWsEvent(SyncEvent),
    UpdateChecked {
        release: Option<ReleaseInfo>,
        error: Option<String>,
    },
    Toast(String),
}

pub struct TextureLruCache {
    map: HashMap<String, TextureHandle>,
    order: VecDeque<String>,
    in_flight: HashSet<String>,
    failed: HashSet<String>,
}

impl TextureLruCache {
    pub fn new() -> Self {
        Self {
            map: HashMap::new(),
            order: VecDeque::new(),
            in_flight: HashSet::new(),
            failed: HashSet::new(),
        }
    }

    pub fn insert(&mut self, ctx: &egui::Context, url: String, w: usize, h: usize, rgba: Vec<u8>) {
        self.in_flight.remove(&url);
        self.failed.remove(&url);
        let img = ColorImage::from_rgba_unmultiplied([w, h], &rgba);
        let tex = ctx.load_texture(format!("img:{url}"), img, TextureOptions::LINEAR);
        self.map.insert(url.clone(), tex);
        self.order.retain(|u| u != &url);
        self.order.push_back(url);
        while self.order.len() > MAX_CACHED_TEXTURES {
            if let Some(evict) = self.order.pop_front() {
                self.map.remove(&evict);
            }
        }
    }

    pub fn mark_failed(&mut self, url: String) {
        self.in_flight.remove(&url);
        self.failed.insert(url);
    }

    pub fn get_or_fetch(
        &mut self,
        url: &str,
        rt: &Runtime,
        http: reqwest::Client,
        tx: &mpsc::UnboundedSender<BackgroundEvent>,
        ctx: &egui::Context,
    ) -> Option<TextureHandle> {
        let clean = url.trim();
        if clean.is_empty() {
            return None;
        }
        if let Some(tex) = self.map.get(clean) {
            return Some(tex.clone());
        }
        if self.in_flight.contains(clean) || self.failed.contains(clean) {
            return None;
        }
        self.in_flight.insert(clean.to_string());
        let target = clean.to_string();
        let tx = tx.clone();
        let ctx_c = ctx.clone();

        rt.spawn(async move {
            let loaded = if target.starts_with("http://") || target.starts_with("https://") {
                match http.get(&target).timeout(Duration::from_secs(12)).send().await {
                    Ok(resp) if resp.status().is_success() => resp.bytes().await.ok().map(|b| b.to_vec()),
                    _ => None,
                }
            } else {
                tokio::fs::read(&target).await.ok()
            };

            if let Some(bytes) = loaded {
                let decoded = tokio::task::spawn_blocking(move || {
                    let img = image::load_from_memory(&bytes).ok()?;
                    let (w, h) = img.dimensions();
                    let thumb = if w > 560 || h > 560 {
                        img.thumbnail(560, 560)
                    } else {
                        img
                    };
                    let (tw, th) = thumb.dimensions();
                    let rgba = thumb.to_rgba8().into_raw();
                    Some((tw as usize, th as usize, rgba))
                })
                .await
                .ok()
                .flatten();

                if let Some((tw, th, rgba)) = decoded {
                    let _ = tx.send(BackgroundEvent::ImageDecoded {
                        url: target,
                        width: tw,
                        height: th,
                        rgba,
                    });
                    ctx_c.request_repaint();
                    return;
                }
            }
            let _ = tx.send(BackgroundEvent::ImageFailed(target));
            ctx_c.request_repaint();
        });
        None
    }

    pub fn clear(&mut self) {
        self.map.clear();
        self.order.clear();
        self.failed.clear();
    }
}

pub struct KryptonAppState {
    pub rt: Runtime,
    pub paths: AppPaths,
    pub store: PreferencesStore,
    pub app_prefs: ApplicationPreferences,
    pub player_prefs: PlayerPreferences,
    pub lib_state: DesktopLibraryState,
    pub search_history: SearchHistory,

    pub net_cfg: NetworkConfig,
    pub mpv: Arc<MpvEngine>,
    pub tdlib: Arc<TdlibController>,
    pub proxy: Arc<StreamingProxyServer>,
    pub net: Arc<KryptonNetClient>,
    pub sync_client: Arc<WatchPartyClient>,
    pub _telemetry: TelemetryGuard,
    pub ipc_server: Option<IpcServerHandle>,

    pub ev_tx: mpsc::UnboundedSender<BackgroundEvent>,
    pub ev_rx: mpsc::UnboundedReceiver<BackgroundEvent>,
    pub ipc_rx: mpsc::UnboundedReceiver<IpcCommand>,

    pub active_tab: NavTab,
    pub home_sub: HomeSubView,
    pub settings_tab: SettingsSubTab,
    pub telegram_sub: TelegramSubTab,
    pub cloud_filter: CloudFilter,
    pub explore_category: ExploreCategory,
    pub explore_detail: Option<(ExploreDetailTarget, ExploreDetailData)>,

    pub logo_tex: Option<TextureHandle>,
    pub sw_video_tex: Option<TextureHandle>,
    pub textures: TextureLruCache,

    pub is_player_open: bool,
    pub is_fullscreen: bool,
    pub player_panel: PlayerSidePanel,
    pub last_osd_activity: Instant,
    pub seek_drag_secs: Option<f64>,
    pub ab_loop_a: Option<f64>,
    pub ab_loop_b: Option<f64>,

    // Home Library
    pub scan_result: ScanResult,
    pub scanning_library: bool,
    pub stream_url_modal: bool,
    pub stream_url_input: String,
    pub stream_title_input: String,

    // Explore
    pub trending_movies: Vec<TmdbMovie>,
    pub trending_tv: Vec<TmdbTvShow>,
    pub popular_movies: Vec<TmdbMovie>,
    pub popular_tv: Vec<TmdbTvShow>,
    pub top_rated_movies: Vec<TmdbMovie>,
    pub upcoming_movies: Vec<TmdbMovie>,
    pub explore_hero_idx: usize,
    pub explore_hero_last_tick: Instant,
    pub explore_loading: bool,
    pub explore_error: Option<String>,

    // Search
    pub search_input: String,
    pub search_tmdb: Vec<TmdbSearchResult>,
    pub search_loading: bool,
    pub search_error: Option<String>,

    // Telegram Cloud
    pub tg_auth_state: TdlibAuthState,
    pub tg_diag: TdlibDiagnosticsSnapshot,
    pub tg_downloads: Vec<TdlibDownloadTask>,
    pub tg_qr_tex: Option<(String, TextureHandle)>,
    pub tg_token_input: String,
    pub tg_phone_input: String,
    pub tg_code_input: String,
    pub tg_password_input: String,
    pub tg_profile: Option<TelegramUserProfileResponse>,
    pub tg_videos: Vec<TelegramVideoDto>,
    pub tg_saved_msgs: Vec<TdlibMediaMessage>,
    pub tg_chats: Vec<TdlibChat>,
    pub tg_active_chat_media: Option<(String, Vec<TdlibMediaMessage>)>,
    pub tg_channels: Vec<ChannelResponse>,
    pub tg_selected_channel_id: Option<i64>,
    pub tg_channel_posts: Vec<ChannelPostDto>,
    pub tg_channel_videos: Vec<TelegramVideoDto>,
    pub tg_channel_stats: Option<ChannelStatsResponse>,
    pub tg_add_channel_input: String,
    pub tg_approval_status: String,

    // Player tools
    pub online_sub_query: String,
    pub online_sub_lang: String,
    pub online_subs: Vec<SubtitleSearchItem>,
    pub online_subs_loading: bool,
    pub translated_sub_preview: Option<String>,
    pub lyrics_lines: Vec<LyricLine>,
    pub lyrics_plain: Option<String>,
    pub lyrics_title: String,
    pub lyrics_loading: bool,
    pub watch_party_room_id: Option<String>,
    pub watch_party_join_input: String,
    pub watch_party_chat_input: String,
    pub watch_party_messages: Vec<(String, String)>,
    pub watch_party_host: String,

    // Settings / Rebinder / Diagnostics / Updates
    pub rebinding_action: Option<krypton_core::ShortcutAction>,
    pub theme_import_json: String,
    pub dump_report_preview: String,
    pub latest_release: Option<ReleaseInfo>,
    pub update_checking: bool,
    pub update_status: Option<String>,
    pub toast_message: Option<(String, Instant)>,
}

impl KryptonAppState {
    pub fn bootstrap(
        cc: &eframe::CreationContext<'_>,
        paths: AppPaths,
        telemetry: TelemetryGuard,
        initial_open_files: Vec<String>,
    ) -> Self {
        crate::theme_ui::install_fonts(&cc.egui_ctx, false);

        let store = PreferencesStore::open(paths.datastore.clone());
        let app_prefs = store.app_preferences();
        let player_prefs = store.player_preferences();
        let lib_state = store.library_state();
        let search_history = store.search_history();
        set_sentry_enabled(app_prefs.sentry_enabled);

        if app_prefs.use_system_font {
            crate::theme_ui::install_fonts(&cc.egui_ctx, true);
        }

        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(4)
            .thread_name("krypton-tokio")
            .enable_all()
            .build()
            .expect("tokio runtime");

        let device_id = paths
            .get_or_create_device_id()
            .unwrap_or_else(|_| "unknown-device".to_string());
        let net_cfg = NetworkConfig::from_build_config(device_id, lib_state.approval_token.clone());
        let net = Arc::new(KryptonNetClient::new(net_cfg.clone()).expect("reqwest client"));
        let sync_client = Arc::new(WatchPartyClient::new(net_cfg.clone()));

        let tdlib = TdlibController::with_options(
            paths.tdlib.clone(),
            paths.resolve_bundled_native_dir(),
            Some(rt.handle().clone()),
        );
        let proxy = rt
            .block_on(StreamingProxyServer::start(Arc::clone(&tdlib)))
            .expect("start streaming proxy");

        let mpv = Arc::new(MpvEngine::with_preferences_store(
            MpvEngineConfig::from_preferences(paths.clone(), &player_prefs),
            store.clone(),
        ));
        if let Err(err) = mpv.initialize() {
            tracing::warn!("libmpv init deferred/unavailable: {err:#}");
        }

        if mpv.is_initialized() {
            let gl_ctx = cc.egui_ctx.clone();
            let wake = Arc::new(move || {
                gl_ctx.request_repaint();
            });
            if let Some(ref get_proc) = cc.get_proc_address {
                let gp = Arc::clone(get_proc);
                if let Err(err) = mpv.init_gl_render_context(move |name| gp(name), move || wake()) {
                    tracing::warn!("OpenGL mpv render context fell back: {err:#}");
                    let sw_ctx = cc.egui_ctx.clone();
                    let _ = mpv.init_sw_render_context(move || sw_ctx.request_repaint());
                }
            } else {
                #[cfg(windows)]
                {
                    let wgl_ctx = cc.egui_ctx.clone();
                    if mpv.init_gl_render_context_wgl(move || wgl_ctx.request_repaint()).is_err() {
                        let sw_ctx = cc.egui_ctx.clone();
                        let _ = mpv.init_sw_render_context(move || sw_ctx.request_repaint());
                    }
                }
                #[cfg(not(windows))]
                {
                    let sw_ctx = cc.egui_ctx.clone();
                    let _ = mpv.init_sw_render_context(move || sw_ctx.request_repaint());
                }
            }
        }

        let (ev_tx, ev_rx) = mpsc::unbounded_channel();
        let (ipc_tx, ipc_rx) = mpsc::unbounded_channel();
        let ipc_server = krypton_core::ipc::start_ipc_server(move |cmd| {
            let _ = ipc_tx.send(cmd);
        })
        .ok();

        let logo_tex = image::load_from_memory(include_bytes!("../../../assets/icons/logo.png"))
            .ok()
            .map(|img| {
                let thumb = img.thumbnail(128, 128);
                let (w, h) = thumb.dimensions();
                let ci = ColorImage::from_rgba_unmultiplied([w as usize, h as usize], &thumb.to_rgba8().into_raw());
                cc.egui_ctx.load_texture("krypton-brand-logo", ci, TextureOptions::LINEAR)
            });

        let tg_token_input = player_prefs.telegram_token.clone();

        let mut state = Self {
            rt,
            paths,
            store,
            app_prefs,
            player_prefs,
            lib_state,
            search_history,
            net_cfg,
            mpv,
            tdlib,
            proxy,
            net,
            sync_client,
            _telemetry: telemetry,
            ipc_server,
            ev_tx,
            ev_rx,
            ipc_rx,
            active_tab: NavTab::Home,
            home_sub: HomeSubView::Library,
            settings_tab: SettingsSubTab::Appearance,
            telegram_sub: TelegramSubTab::MyCloud,
            cloud_filter: CloudFilter::All,
            explore_category: ExploreCategory::Trending,
            explore_detail: None,
            logo_tex,
            sw_video_tex: None,
            textures: TextureLruCache::new(),
            is_player_open: false,
            is_fullscreen: false,
            player_panel: PlayerSidePanel::None,
            last_osd_activity: Instant::now(),
            seek_drag_secs: None,
            ab_loop_a: None,
            ab_loop_b: None,
            scan_result: ScanResult::default(),
            scanning_library: false,
            stream_url_modal: false,
            stream_url_input: String::new(),
            stream_title_input: String::new(),
            trending_movies: Vec::new(),
            trending_tv: Vec::new(),
            popular_movies: Vec::new(),
            popular_tv: Vec::new(),
            top_rated_movies: Vec::new(),
            upcoming_movies: Vec::new(),
            explore_hero_idx: 0,
            explore_hero_last_tick: Instant::now(),
            explore_loading: false,
            explore_error: None,
            search_input: String::new(),
            search_tmdb: Vec::new(),
            search_loading: false,
            search_error: None,
            tg_auth_state: TdlibAuthState::Idle,
            tg_diag: TdlibDiagnosticsSnapshot::default(),
            tg_downloads: Vec::new(),
            tg_qr_tex: None,
            tg_token_input,
            tg_phone_input: String::new(),
            tg_code_input: String::new(),
            tg_password_input: String::new(),
            tg_profile: None,
            tg_videos: Vec::new(),
            tg_saved_msgs: Vec::new(),
            tg_chats: Vec::new(),
            tg_active_chat_media: None,
            tg_channels: Vec::new(),
            tg_selected_channel_id: None,
            tg_channel_posts: Vec::new(),
            tg_channel_videos: Vec::new(),
            tg_channel_stats: None,
            tg_add_channel_input: String::new(),
            tg_approval_status: String::new(),
            online_sub_query: String::new(),
            online_sub_lang: "en".to_string(),
            online_subs: Vec::new(),
            online_subs_loading: false,
            translated_sub_preview: None,
            lyrics_lines: Vec::new(),
            lyrics_plain: None,
            lyrics_title: String::new(),
            lyrics_loading: false,
            watch_party_room_id: None,
            watch_party_join_input: String::new(),
            watch_party_chat_input: String::new(),
            watch_party_messages: Vec::new(),
            watch_party_host: String::new(),
            rebinding_action: None,
            theme_import_json: String::new(),
            dump_report_preview: String::new(),
            latest_release: None,
            update_checking: false,
            update_status: None,
            toast_message: None,
        };

        // Bridge incoming WatchParty sync events straight into BackgroundEvent queue
        let mut ws_rx = state.sync_client.subscribe();
        let ws_tx = state.ev_tx.clone();
        let ws_ctx = cc.egui_ctx.clone();
        state.rt.spawn(async move {
            while let Ok(ev) = ws_rx.recv().await {
                let _ = ws_tx.send(BackgroundEvent::SyncWsEvent(ev));
                ws_ctx.request_repaint();
            }
        });

        state.trigger_library_scan(cc.egui_ctx.clone());
        state.trigger_explore_load(cc.egui_ctx.clone());
        if build_config::ENABLE_SELF_UPDATE {
            state.trigger_update_check(cc.egui_ctx.clone());
        }
        state.ensure_device_approval_and_cloud(cc.egui_ctx.clone());

        if !initial_open_files.is_empty() {
            state.open_local_paths(&initial_open_files);
        }

        state
    }

    pub fn push_toast(&mut self, msg: impl Into<String>) {
        self.toast_message = Some((msg.into(), Instant::now()));
    }

    pub fn open_local_paths(&mut self, paths: &[String]) {
        let valid = resolve_dropped_paths(
            paths,
            &self.app_prefs.exclude_folders,
            &self.lib_state.watch_history,
        );
        if !valid.media.is_empty() {
            self.play_scanned_items(&valid.media, 0);
            record_breadcrumb(
                "player",
                &format!("Opened {} local media file(s)", valid.media.len()),
                Level::Info,
                None,
            );
            return;
        }
        if let Some(sub) = valid.subtitles.first() {
            let _ = self.mpv.add_external_sub(&sub.to_string_lossy().to_string(), true);
            self.push_toast(format!(
                "Loaded external subtitle: {}",
                sub.file_name().unwrap_or_default().to_string_lossy()
            ));
        }
    }

    pub fn play_scanned_items(&mut self, items: &[ScannedMediaItem], start_index: usize) {
        if items.is_empty() {
            return;
        }
        self.proxy.evict_other_streams(None);
        let mapped: Vec<MediaItem> = items
            .iter()
            .map(|it| {
                let subs = find_companion_subtitles(&it.path)
                    .into_iter()
                    .map(|p| p.to_string_lossy().to_string())
                    .collect();
                MediaItem {
                    media_id: it.id.to_string(),
                    uri: it.path.to_string_lossy().to_string(),
                    title: pretty_media_title(&it.name_with_extension),
                    position_sec: (it.playback_position_ms.max(0) as f64) / 1000.0,
                    external_subtitles: subs,
                    ..Default::default()
                }
            })
            .collect();
        let _ = self.mpv.load_playlist(mapped, start_index.min(items.len() - 1), None, Some(true));
        self.is_player_open = true;
        self.last_osd_activity = Instant::now();
    }

    pub fn play_stream_url(&mut self, raw_url: &str, title: &str) {
        let clean = raw_url.trim();
        if clean.is_empty() {
            return;
        }
        let target = if self.proxy.should_proxy(clean) {
            self.proxy.register_remote_stream(clean, HashMap::new(), Some(title))
        } else {
            clean.to_string()
        };
        self.proxy.evict_other_streams(Some(&target));
        let item = MediaItem {
            media_id: clean.to_string(),
            uri: target,
            title: title.to_string(),
            duration_sec: 0.0,
            external_subtitles: Vec::new(),
            ..Default::default()
        };
        let _ = self.mpv.load_playlist(vec![item], 0, None, Some(true));
        self.is_player_open = true;
        self.last_osd_activity = Instant::now();
    }

    pub fn play_tdlib_source(&mut self, source: TdlibStreamSource) {
        let title = pretty_media_title(&source.file_name);
        let media_id = format!("tg:{}", source.remote_file_id);
        let url = self.proxy.register_tdlib_stream(source);
        self.proxy.evict_other_streams(Some(&url));
        let item = MediaItem {
            media_id,
            uri: url,
            title,
            duration_sec: 0.0,
            external_subtitles: Vec::new(),
            ..Default::default()
        };
        let _ = self.mpv.load_playlist(vec![item], 0, None, Some(true));
        self.is_player_open = true;
        self.last_osd_activity = Instant::now();
    }

    pub fn trigger_library_scan(&mut self, ctx: egui::Context) {
        if self.scanning_library {
            return;
        }
        self.scanning_library = true;
        let custom = self.lib_state.custom_folders.clone();
        let excluded = self.app_prefs.exclude_folders.clone();
        let history = self.lib_state.watch_history.clone();
        let sort_by = self.app_prefs.sort_by;
        let sort_order = self.app_prefs.sort_order;
        let tx = self.ev_tx.clone();
        self.rt.spawn(async move {
            let res = tokio::task::spawn_blocking(move || {
                let mut roots = krypton_core::default_scan_roots();
                for c in custom {
                    let p = PathBuf::from(c);
                    if !roots.contains(&p) {
                        roots.push(p);
                    }
                }
                scan_directories(&roots, &excluded, &history, sort_by, sort_order)
            })
            .await
            .unwrap_or_default();
            let _ = tx.send(BackgroundEvent::LibraryScanned(res));
            ctx.request_repaint();
        });
    }

    pub fn trigger_explore_load(&mut self, ctx: egui::Context) {
        if self.explore_loading {
            return;
        }
        self.explore_loading = true;
        self.explore_error = None;
        let net = Arc::clone(&self.net);
        let tx = self.ev_tx.clone();
        self.rt.spawn(async move {
            let (tm, tt, pm, pt, tr, up) = tokio::join!(
                net.tmdb_trending_movies(1),
                net.tmdb_trending_tv(1),
                net.tmdb_popular_movies(1),
                net.tmdb_popular_tv(1),
                net.tmdb_top_rated_movies(1),
                net.tmdb_upcoming_movies(1),
            );
            let error = if tm.is_err() && tt.is_err() && pm.is_err() {
                Some(
                    tm.as_ref()
                        .err()
                        .map(|e| e.to_string())
                        .unwrap_or_else(|| "TMDB gateway not configured".to_string()),
                )
            } else {
                None
            };
            let _ = tx.send(BackgroundEvent::ExploreLoaded {
                trending_movies: tm.map(|r| r.results).unwrap_or_default(),
                trending_tv: tt.map(|r| r.results).unwrap_or_default(),
                popular_movies: pm.map(|r| r.results).unwrap_or_default(),
                popular_tv: pt.map(|r| r.results).unwrap_or_default(),
                top_rated_movies: tr.map(|r| r.results).unwrap_or_default(),
                upcoming_movies: up.map(|r| r.results).unwrap_or_default(),
                error,
            });
            ctx.request_repaint();
        });
    }

    pub fn open_explore_detail(&mut self, target: ExploreDetailTarget, ctx: egui::Context) {
        let title = match &target {
            ExploreDetailTarget::Movie { title, .. } | ExploreDetailTarget::Tv { title, .. } => {
                title.clone()
            }
        };
        self.explore_detail = Some((target.clone(), ExploreDetailData::Loading(title)));
        self.active_tab = NavTab::Explore;
        let net = Arc::clone(&self.net);
        let tx = self.ev_tx.clone();
        self.rt.spawn(async move {
            let ev = match target {
                ExploreDetailTarget::Movie { id, .. } => match net.tmdb_movie_details(id).await {
                    Ok(details) => {
                        let imdb_id = details
                            .external_ids
                            .as_ref()
                            .and_then(|e| e.imdb_id.clone())
                            .or_else(|| details.imdb_id.clone());
                        let id_str = id.to_string();
                        let (fanart, box_office, imdb_info) = tokio::join!(
                            net.fanart_movie(&id_str),
                            async {
                                match imdb_id.as_deref() {
                                    Some(iid) => net.imdb_box_office(iid).await.ok(),
                                    None => None,
                                }
                            },
                            async {
                                match imdb_id.as_deref() {
                                    Some(iid) => net.imdb_title(iid).await.ok(),
                                    None => None,
                                }
                            }
                        );
                        ExploreDetailData::Movie {
                            details,
                            fanart: fanart.ok(),
                            box_office,
                            imdb_info,
                        }
                    }
                    Err(e) => ExploreDetailData::Failed(e.to_string()),
                },
                ExploreDetailTarget::Tv { id, .. } => match net.tmdb_tv_details(id).await {
                    Ok(details) => {
                        let first_season = details
                            .seasons
                            .as_deref()
                            .and_then(|list| list.iter().find(|s| s.season_number >= 1))
                            .map(|s| s.season_number)
                            .unwrap_or(1);
                        let id_str = id.to_string();
                        let (fanart, season_res) =
                            tokio::join!(net.fanart_tv(&id_str), net.tmdb_tv_season(id, first_season));
                        ExploreDetailData::Tv {
                            details,
                            fanart: fanart.ok(),
                            selected_season: first_season,
                            season_details: season_res.ok(),
                        }
                    }
                    Err(e) => ExploreDetailData::Failed(e.to_string()),
                },
            };
            let _ = tx.send(BackgroundEvent::ExploreDetailLoaded(ev));
            ctx.request_repaint();
        });
    }

    pub fn load_tv_season(&self, tv_id: i32, season_number: i32, ctx: egui::Context) {
        let net = Arc::clone(&self.net);
        let tx = self.ev_tx.clone();
        self.rt.spawn(async move {
            if let Ok(details) = net.tmdb_tv_season(tv_id, season_number).await {
                let _ = tx.send(BackgroundEvent::TvSeasonLoaded {
                    tv_id,
                    season_number,
                    details,
                });
                ctx.request_repaint();
            }
        });
    }

    pub fn trigger_update_check(&mut self, ctx: egui::Context) {
        if !build_config::ENABLE_SELF_UPDATE || self.update_checking {
            return;
        }
        self.update_checking = true;
        let net = Arc::clone(&self.net);
        let tx = self.ev_tx.clone();
        self.rt.spawn(async move {
            match net.check_latest_release().await {
                Ok(rel) => {
                    let _ = tx.send(BackgroundEvent::UpdateChecked {
                        release: rel,
                        error: None,
                    });
                }
                Err(e) => {
                    let _ = tx.send(BackgroundEvent::UpdateChecked {
                        release: None,
                        error: Some(e.to_string()),
                    });
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn ensure_device_approval_and_cloud(&mut self, ctx: egui::Context) {
        let token = self.player_prefs.telegram_token.clone();
        let net = Arc::clone(&self.net);
        let device_id = self
            .paths
            .get_or_create_device_id()
            .unwrap_or_else(|_| "unknown-device".to_string());
        let tx = self.ev_tx.clone();

        self.rt.spawn(async move {
            if build_config::is_gateway_configured() {
                if let Ok(status) = net.get_device_status(&device_id).await {
                    if let Some(ref ap) = status.approval_token {
                        net.update_approval_token(Some(ap.clone())).await;
                    }
                    let _ = tx.send(BackgroundEvent::DeviceApprovalPolled {
                        status: status.status,
                        approval_token: status.approval_token,
                        message: status.message,
                    });
                } else if let Ok(signup) = net
                    .signup_device("Windows", "PC x64", "Windows 11")
                    .await
                {
                    if let Some(ref ap) = signup.approval_token {
                        net.update_approval_token(Some(ap.clone())).await;
                    }
                    let _ = tx.send(BackgroundEvent::DeviceApprovalPolled {
                        status: signup.status,
                        approval_token: signup.approval_token,
                        message: signup.message,
                    });
                }
            }

            if !token.trim().is_empty() && build_config::is_gateway_configured() {
                let auth = net.verify_telegram_auth(&token).await;
                match auth {
                    Ok(resp) => {
                        let profile = net.get_user_profile(&token).await.ok();
                        let videos = net.get_videos(&token).await.unwrap_or_default();
                        let channels = net.get_channels(&token).await.unwrap_or_default();
                        let stream_cfg = resp.stream_config.as_ref();
                        let _ = tx.send(BackgroundEvent::GatewayAuthVerified {
                            profile: profile.or(Some(TelegramUserProfileResponse {
                                first_name: resp.first_name,
                                username: resp.username,
                                profile_photo: resp.profile_photo,
                            })),
                            videos,
                            channels,
                            bot_token: stream_cfg.and_then(|c| c.bot_token.clone()),
                            api_id: stream_cfg.and_then(|c| c.api_id),
                            api_hash: stream_cfg.and_then(|c| c.api_hash.clone()),
                            error: None,
                        });
                    }
                    Err(e) => {
                        let _ = tx.send(BackgroundEvent::GatewayAuthVerified {
                            profile: None,
                            videos: Vec::new(),
                            channels: Vec::new(),
                            bot_token: None,
                            api_id: None,
                            api_hash: None,
                            error: Some(e.to_string()),
                        });
                    }
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn poll_background_events(&mut self, ctx: &egui::Context) {
        let new_auth = self.tdlib.auth_state();
        if new_auth != self.tg_auth_state {
            if new_auth == TdlibAuthState::Ready && self.tg_auth_state != TdlibAuthState::Ready {
                self.fetch_tdlib_saved_and_chats(ctx.clone());
            }
            self.tg_auth_state = new_auth;
        }
        self.tg_diag = self.tdlib.diagnostics();
        self.tg_downloads = self.tdlib.download_tasks();

        if let TdlibAuthState::WaitQrCode { ref link } = self.tg_auth_state {
            let need_regen = self
                .tg_qr_tex
                .as_ref()
                .is_none_or(|(prev, _)| prev != link);
            if need_regen {
                if let Ok(code) = QrCode::new(link.as_bytes()) {
                    let mods = code.width();
                    let colors = code.to_colors();
                    let quiet = 2usize;
                    let total_mods = mods + quiet * 2;
                    let scale = (220usize / total_mods).max(1);
                    let dim = total_mods * scale;
                    let mut rgba = vec![255u8; dim * dim * 4];
                    for my in 0..mods {
                        for mx in 0..mods {
                            if colors[my * mods + mx] == qrcode::Color::Dark {
                                let ox = (mx + quiet) * scale;
                                let oy = (my + quiet) * scale;
                                for dy in 0..scale {
                                    for dx in 0..scale {
                                        let idx = ((oy + dy) * dim + (ox + dx)) * 4;
                                        rgba[idx] = 10;
                                        rgba[idx + 1] = 10;
                                        rgba[idx + 2] = 14;
                                        rgba[idx + 3] = 255;
                                    }
                                }
                            }
                        }
                    }
                    let ci = ColorImage::from_rgba_unmultiplied([dim, dim], &rgba);
                    let tex = ctx.load_texture("tg-login-qr", ci, TextureOptions::NEAREST);
                    self.tg_qr_tex = Some((link.clone(), tex));
                }
            }
        }

        while let Ok(cmd) = self.ipc_rx.try_recv() {
            match cmd {
                IpcCommand::OpenPaths(paths) => {
                    self.open_local_paths(&paths);
                    ctx.send_viewport_cmd(egui::ViewportCommand::Focus);
                }
                IpcCommand::QuitForUpgrade => {
                    ctx.send_viewport_cmd(egui::ViewportCommand::Close);
                }
                IpcCommand::FocusWindow => {
                    ctx.send_viewport_cmd(egui::ViewportCommand::Focus);
                }
            }
        }

        while let Ok(ev) = self.ev_rx.try_recv() {
            match ev {
                BackgroundEvent::LibraryScanned(res) => {
                    self.scan_result = res;
                    self.scanning_library = false;
                }
                BackgroundEvent::ImageDecoded { url, width, height, rgba } => {
                    self.textures.insert(ctx, url, width, height, rgba);
                }
                BackgroundEvent::ImageFailed(url) => {
                    self.textures.mark_failed(url);
                }
                BackgroundEvent::ExploreLoaded {
                    trending_movies,
                    trending_tv,
                    popular_movies,
                    popular_tv,
                    top_rated_movies,
                    upcoming_movies,
                    error,
                } => {
                    self.trending_movies = trending_movies;
                    self.trending_tv = trending_tv;
                    self.popular_movies = popular_movies;
                    self.popular_tv = popular_tv;
                    self.top_rated_movies = top_rated_movies;
                    self.upcoming_movies = upcoming_movies;
                    self.explore_error = error;
                    self.explore_loading = false;
                }
                BackgroundEvent::ExploreDetailLoaded(detail) => {
                    if let Some((target, _)) = &self.explore_detail {
                        let target_c = target.clone();
                        self.explore_detail = Some((target_c, detail));
                    }
                }
                BackgroundEvent::TvSeasonLoaded { tv_id, season_number, details } => {
                    if let Some((
                        ExploreDetailTarget::Tv { id, .. },
                        ExploreDetailData::Tv {
                            selected_season,
                            season_details,
                            ..
                        },
                    )) = &mut self.explore_detail
                    {
                        if *id == tv_id {
                            *selected_season = season_number;
                            *season_details = Some(details);
                        }
                    }
                }
                BackgroundEvent::SearchResultsLoaded { query: _, tmdb, error } => {
                    self.search_tmdb = tmdb;
                    self.search_error = error;
                    self.search_loading = false;
                }
                BackgroundEvent::DeviceApprovalPolled { status: _, approval_token, message } => {
                    if let Some(tok) = approval_token {
                        self.net_cfg.set_approval_token(Some(tok.clone()));
                        let _ = self.store.set_approval_token(Some(tok.as_str()));
                        self.lib_state = self.store.library_state();
                    }
                    if let Some(m) = message {
                        self.tg_approval_status = m;
                    }
                }
                BackgroundEvent::GatewayAuthVerified {
                    profile,
                    videos,
                    channels,
                    bot_token,
                    api_id,
                    api_hash,
                    error,
                } => {
                    if let Some(err) = error {
                        self.push_toast(format!("Telegram Gateway error: {err}"));
                    } else {
                        if let Some(ref p) = profile {
                            let name = p
                                .first_name
                                .clone()
                                .or_else(|| p.username.clone())
                                .unwrap_or_else(|| "Telegram User".to_string());
                            let _ = self.store.set_profile(&name, p.profile_photo.as_deref());
                            self.lib_state = self.store.library_state();
                        }
                        self.tg_profile = profile;
                        self.tg_videos = videos;
                        self.tg_channels = channels;
                        if let (Some(bt), Some(id), Some(hash)) = (bot_token, api_id, api_hash) {
                            let bt_c = bt.clone();
                            let hash_c = hash.clone();
                            let _ = self.store.update_player_preferences(|p| {
                                p.telegram_bot_token = bt_c;
                                p.telegram_api_id = id;
                                p.telegram_api_hash = hash_c;
                            });
                            self.player_prefs = self.store.player_preferences();
                            if !self.tdlib.is_initialized_for_bot(&bt, id, &hash)
                                && !self.tdlib.is_ready()
                            {
                                let _ = self.tdlib.start_with_bot(&bt, id, &hash);
                            }
                        }
                    }
                }
                BackgroundEvent::ChannelFeedLoaded {
                    channel_id,
                    posts,
                    videos,
                    stats,
                    error,
                } => {
                    if self.tg_selected_channel_id == Some(channel_id) {
                        self.tg_channel_posts = posts;
                        self.tg_channel_videos = videos;
                        self.tg_channel_stats = stats;
                    }
                    if let Some(err) = error {
                        self.push_toast(format!("Channel load error: {err}"));
                    }
                }
                BackgroundEvent::SavedMessagesLoaded(items) => {
                    self.tg_saved_msgs = items;
                }
                BackgroundEvent::TdlibChatsLoaded(chats) => {
                    self.tg_chats = chats;
                }
                BackgroundEvent::TdlibChatMediaLoaded { title, items } => {
                    self.tg_active_chat_media = Some((title, items));
                }
                BackgroundEvent::OnlineSubsLoaded { query: _, items, error } => {
                    self.online_subs = items;
                    self.online_subs_loading = false;
                    if let Some(err) = error {
                        self.push_toast(format!("Subtitle search error: {err}"));
                    }
                }
                BackgroundEvent::OnlineSubDownloaded { local_path } => {
                    let _ = self.mpv.add_external_sub(local_path, true);
                    self.push_toast("Subtitle loaded into active player");
                }
                BackgroundEvent::TranslatedNoteReady(txt) => {
                    self.translated_sub_preview = Some(txt);
                }
                BackgroundEvent::LyricsLoaded { title, lines, plain, error } => {
                    self.lyrics_title = title;
                    self.lyrics_lines = lines;
                    self.lyrics_plain = plain;
                    self.lyrics_loading = false;
                    if let Some(e) = error {
                        self.push_toast(e);
                    }
                }
                BackgroundEvent::SyncRoomJoined { room_id, host, stream_url, error } => {
                    if let Some(e) = error {
                        self.push_toast(format!("Watch Party error: {e}"));
                    } else {
                        self.watch_party_room_id = Some(room_id.clone());
                        self.watch_party_host = host;
                        self.push_toast(format!("Joined Watch Party room {room_id}"));
                        if let Some(url) = stream_url {
                            self.play_stream_url(&url, &format!("Watch Party ({room_id})"));
                        }
                    }
                }
                BackgroundEvent::SyncWsEvent(se) => {
                    self.handle_sync_event(se);
                }
                BackgroundEvent::UpdateChecked { release, error } => {
                    self.update_checking = false;
                    self.latest_release = release;
                    if let Some(e) = error {
                        self.update_status = Some(e);
                    }
                }
                BackgroundEvent::Toast(msg) => {
                    self.push_toast(msg);
                }
            }
        }

        if let Some((_, at)) = &self.toast_message {
            if at.elapsed() > Duration::from_secs(4) {
                self.toast_message = None;
            }
        }
    }

    pub fn fetch_tdlib_saved_and_chats(&self, ctx: egui::Context) {
        let tdlib = Arc::clone(&self.tdlib);
        let tx = self.ev_tx.clone();
        self.rt.spawn(async move {
            if let Ok(saved) = tdlib.fetch_saved_messages(0, 60).await {
                let _ = tx.send(BackgroundEvent::SavedMessagesLoaded(saved));
            }
            if let Ok(chats) = tdlib.fetch_chats(40).await {
                let _ = tx.send(BackgroundEvent::TdlibChatsLoaded(chats));
            }
            ctx.request_repaint();
        });
    }

    fn handle_sync_event(&mut self, event: SyncEvent) {
        let snap = self.mpv.snapshot();
        match event {
            SyncEvent::Play { position_ms, from_user, .. } => {
                let target_s = position_ms as f64 / 1000.0;
                if (snap.position_sec - target_s).abs() > 1.5 {
                    let _ = self.mpv.seek_abs(target_s);
                }
                let _ = self.mpv.play();
                self.watch_party_messages
                    .push(("System".into(), format!("{from_user} resumed at {target_s:.1}s")));
            }
            SyncEvent::Pause { position_ms, from_user, .. } => {
                let target_s = position_ms as f64 / 1000.0;
                let _ = self.mpv.pause();
                if (snap.position_sec - target_s).abs() > 1.5 {
                    let _ = self.mpv.seek_abs(target_s);
                }
                self.watch_party_messages
                    .push(("System".into(), format!("{from_user} paused at {target_s:.1}s")));
            }
            SyncEvent::Seek { position_ms, from_user, .. } => {
                let target_s = position_ms as f64 / 1000.0;
                let _ = self.mpv.seek_abs(target_s);
                self.watch_party_messages
                    .push(("System".into(), format!("{from_user} seeked to {target_s:.1}s")));
            }
            SyncEvent::Chat { message, from_user, .. } => {
                self.watch_party_messages.push((from_user, message));
            }
            SyncEvent::Connected { room_id } => {
                self.watch_party_room_id = Some(room_id);
                self.watch_party_messages
                    .push(("Room".into(), "Connected to Watch Party".into()));
            }
            SyncEvent::RoomInfo { room_id, host_username, member_count, .. } => {
                self.watch_party_room_id = Some(room_id);
                self.watch_party_host = host_username;
                self.watch_party_messages
                    .push(("Room".into(), format!("Connected ({member_count} members)")));
            }
            SyncEvent::UserJoined { username, member_count } => {
                self.watch_party_messages
                    .push(("Room".into(), format!("{username} joined ({member_count} online)")));
            }
            SyncEvent::UserLeft { username, member_count } => {
                self.watch_party_messages
                    .push(("Room".into(), format!("{username} left ({member_count} online)")));
            }
            SyncEvent::RoomClosed | SyncEvent::Disconnected => {
                self.watch_party_room_id = None;
                self.watch_party_messages.push(("Room".into(), "Disconnected".into()));
            }
            SyncEvent::Error { message } => {
                self.push_toast(format!("Watch Party: {message}"));
            }
        }
    }

    pub fn refresh_dump_preview(&mut self) {
        let snap = self.mpv.snapshot();
        let td = self.td_summary_lines();
        self.dump_report_preview = build_sanitized_dump_report(
            &self.paths,
            Some(&snap.diagnostics_summary),
            Some(&td),
        );
    }

    pub fn td_summary_lines(&self) -> String {
        format!(
            "status={} native={} ready={} session={} leases={} downloads={} err={}",
            self.tg_diag.status,
            self.tg_diag.native_loaded,
            self.tg_diag.is_ready,
            self.tg_diag.session_id,
            self.tg_diag.active_leases_count,
            self.tg_downloads.len(),
            self.tg_diag.last_error,
        )
    }

    pub fn export_dump_file(&mut self) {
        let snap = self.mpv.snapshot();
        let td = self.td_summary_lines();
        match export_sanitized_dump_log(&self.paths, Some(&snap.diagnostics_summary), Some(&td)) {
            Ok(path) => {
                self.refresh_dump_preview();
                let _ = open::that(&self.paths.logs);
                self.push_toast(format!(
                    "Exported sanitized dump log: {}",
                    path.file_name().unwrap_or_default().to_string_lossy()
                ));
            }
            Err(e) => self.push_toast(format!("Dump log export failed: {e}")),
        }
    }

    pub fn handle_player_shortcuts(&mut self, ctx: &egui::Context) {
        if !self.is_player_open || ctx.egui_wants_keyboard_input() || self.rebinding_action.is_some() {
            return;
        }
        use krypton_core::ShortcutAction;
        let pressed_chords: Vec<KeyChord> = ctx.input(|i| {
            let ctrl = i.modifiers.ctrl || i.modifiers.command;
            let shift = i.modifiers.shift;
            let alt = i.modifiers.alt;
            let meta = i.modifiers.mac_cmd;
            i.events
                .iter()
                .filter_map(|ev| {
                    if let egui::Event::Key { key, pressed: true, repeat: false, .. } = ev {
                        Some(KeyChord {
                            ctrl,
                            shift,
                            alt,
                            meta,
                            key: crate::theme_ui::key_name_from_egui(*key).to_string(),
                        })
                    } else {
                        None
                    }
                })
                .collect()
        });
        for chord in pressed_chords {
            if let Some(action) = ShortcutCatalog::match_chord(&chord, &self.lib_state.custom_shortcuts) {
                match action {
                    ShortcutAction::PlayPause => {
                        let _ = self.mpv.toggle_pause();
                        self.last_osd_activity = Instant::now();
                    }
                    ShortcutAction::SeekForward => {
                        let _ = self.mpv.seek_rel(self.player_prefs.seek_increment as f64);
                        self.last_osd_activity = Instant::now();
                    }
                    ShortcutAction::SeekBackward => {
                        let _ = self.mpv.seek_rel(-(self.player_prefs.seek_increment as f64));
                        self.last_osd_activity = Instant::now();
                    }
                    ShortcutAction::VolumeUp => {
                        let snap = self.mpv.snapshot();
                        let _ = self.mpv.set_volume((snap.volume + 5.0).min(200.0));
                        self.last_osd_activity = Instant::now();
                    }
                    ShortcutAction::VolumeDown => {
                        let snap = self.mpv.snapshot();
                        let _ = self.mpv.set_volume((snap.volume - 5.0).max(0.0));
                        self.last_osd_activity = Instant::now();
                    }
                    ShortcutAction::ToggleMute => {
                        let _ = self.mpv.toggle_mute();
                        self.last_osd_activity = Instant::now();
                    }
                    ShortcutAction::ToggleFullscreen => {
                        self.is_fullscreen = !self.is_fullscreen;
                        ctx.send_viewport_cmd(egui::ViewportCommand::Fullscreen(self.is_fullscreen));
                    }
                    ShortcutAction::ToggleStats => {
                        self.player_panel = if self.player_panel == PlayerSidePanel::StatsHud {
                            PlayerSidePanel::None
                        } else {
                            PlayerSidePanel::StatsHud
                        };
                    }
                    ShortcutAction::CycleSubtitles => {
                        self.player_panel = PlayerSidePanel::Tracks;
                    }
                    ShortcutAction::CycleAnime4k => {
                        let next_mode = match self.player_prefs.anime4k_mode {
                            krypton_core::Anime4KMode::Off => krypton_core::Anime4KMode::A,
                            krypton_core::Anime4KMode::A => krypton_core::Anime4KMode::B,
                            krypton_core::Anime4KMode::B => krypton_core::Anime4KMode::C,
                            krypton_core::Anime4KMode::C => krypton_core::Anime4KMode::ArtCnn,
                            _ => krypton_core::Anime4KMode::Off,
                        };
                        let q = self.player_prefs.anime4k_quality;
                        let _ = self.store.update_player_preferences(|p| {
                            p.anime4k_mode = next_mode;
                        });
                        self.player_prefs = self.store.player_preferences();
                        let (m_mpv, q_mpv) = anime4k_to_mpv(next_mode, q);
                        let _ = self.mpv.set_anime4k(m_mpv, q_mpv);
                        self.push_toast(format!("Anime4K preset: {}", next_mode.display_name()));
                    }
                    ShortcutAction::FrameStep => { let _ = self.mpv.frame_step(); }
                    ShortcutAction::FrameBack => { let _ = self.mpv.frame_back(); }
                    ShortcutAction::SpeedUp => {
                        let s = self.mpv.snapshot().speed;
                        let _ = self.mpv.set_speed((s + 0.25).min(4.0));
                    }
                    ShortcutAction::SpeedDown => {
                        let s = self.mpv.snapshot().speed;
                        let _ = self.mpv.set_speed((s - 0.25).max(0.25));
                    }
                    ShortcutAction::SpeedReset => { let _ = self.mpv.set_speed(1.0); }
                    ShortcutAction::LoopAb => {
                        let pos = self.mpv.snapshot().position_sec;
                        match (self.ab_loop_a, self.ab_loop_b) {
                            (None, _) => {
                                self.ab_loop_a = Some(pos);
                                let _ = self.mpv.set_ab_loop(self.ab_loop_a, None);
                                self.push_toast(format!("A-B Loop start: {pos:.1}s"));
                            }
                            (Some(a), None) => {
                                self.ab_loop_b = Some(pos);
                                let _ = self.mpv.set_ab_loop(Some(a), Some(pos));
                                self.push_toast(format!("A-B Loop: {a:.1}s -> {pos:.1}s"));
                            }
                            _ => {
                                self.ab_loop_a = None;
                                self.ab_loop_b = None;
                                let _ = self.mpv.set_ab_loop(None, None);
                                self.push_toast("A-B Loop cleared");
                            }
                        }
                    }
                    ShortcutAction::LoopFile => {
                        let cur = self.mpv.snapshot().loop_mode;
                        let next = match cur {
                            krypton_core::LoopMode::Off => krypton_core::LoopMode::One,
                            krypton_core::LoopMode::One => krypton_core::LoopMode::All,
                            krypton_core::LoopMode::All => krypton_core::LoopMode::Off,
                        };
                        let _ = self.mpv.set_loop_mode(next);
                        self.push_toast(format!("Loop mode: {next:?}"));
                    }
                    ShortcutAction::NextChapter => { let _ = self.mpv.next(); }
                    ShortcutAction::PrevChapter => { let _ = self.mpv.prev(); }
                    ShortcutAction::SubDelayPlus => {
                        let d = self.mpv.snapshot().sub_delay_sec;
                        let _ = self.mpv.set_sub_delay(d + 0.1);
                    }
                    ShortcutAction::SubDelayMinus => {
                        let d = self.mpv.snapshot().sub_delay_sec;
                        let _ = self.mpv.set_sub_delay(d - 0.1);
                    }
                    ShortcutAction::AudioDelayPlus => {
                        let d = self.mpv.snapshot().audio_delay_sec;
                        let _ = self.mpv.set_audio_delay(d + 0.05);
                    }
                    ShortcutAction::AudioDelayMinus => {
                        let d = self.mpv.snapshot().audio_delay_sec;
                        let _ = self.mpv.set_audio_delay(d - 0.05);
                    }
                    ShortcutAction::Screenshot => {
                        let shots_dir = self.paths.root.join("screenshots");
                        let _ = std::fs::create_dir_all(&shots_dir);
                        let ts = chrono::Utc::now().format("%Y%m%d_%H%M%S");
                        let shot_path = shots_dir.join(format!("krypton_{ts}.png"));
                        let _ = self.mpv.capture_screenshot(
                            Some(shot_path.to_string_lossy().to_string()),
                            krypton_mpv::ScreenshotMode::Subtitles,
                        );
                        self.push_toast("Screenshot saved");
                    }
                }
            }
        }
    }

    pub fn fetch_online_subtitles(&mut self, query: &str, ctx: egui::Context) {
        let q = query.trim().to_string();
        if q.is_empty() {
            return;
        }
        self.online_subs_loading = true;
        let lang = if self.online_sub_lang.trim().is_empty() {
            None
        } else {
            Some(self.online_sub_lang.clone())
        };
        let net = Arc::clone(&self.net);
        let tx = self.ev_tx.clone();
        self.rt.spawn(async move {
            match net.search_subtitles(&q, lang.as_deref()).await {
                Ok(items) => {
                    let _ = tx.send(BackgroundEvent::OnlineSubsLoaded {
                        query: q,
                        items,
                        error: None,
                    });
                }
                Err(e) => {
                    let _ = tx.send(BackgroundEvent::OnlineSubsLoaded {
                        query: q,
                        items: Vec::new(),
                        error: Some(e.to_string()),
                    });
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn fetch_lyrics_for_active(&mut self, title: &str, ctx: egui::Context) {
        let clean_title = krypton_net::clean_song_title(title);
        if clean_title.is_empty() {
            return;
        }
        self.lyrics_loading = true;
        let net = Arc::clone(&self.net);
        let tx = self.ev_tx.clone();
        self.rt.spawn(async move {
            match net.fetch_synced_lyrics(&clean_title, None, None).await {
                Ok(data) => {
                    let _ = tx.send(BackgroundEvent::LyricsLoaded {
                        title: clean_title,
                        lines: data.lines,
                        plain: data.plain_lyrics,
                        error: None,
                    });
                }
                Err(e) => {
                    let _ = tx.send(BackgroundEvent::LyricsLoaded {
                        title: clean_title,
                        lines: Vec::new(),
                        plain: None,
                        error: Some(e.to_string()),
                    });
                }
            }
            ctx.request_repaint();
        });
    }
}

pub fn anime4k_to_mpv(
    m: krypton_core::Anime4KMode,
    q: krypton_core::Anime4KQuality,
) -> (krypton_mpv::Anime4KMode, krypton_mpv::Anime4KQuality) {
    let mode = match m {
        krypton_core::Anime4KMode::Off => krypton_mpv::Anime4KMode::Off,
        krypton_core::Anime4KMode::A => krypton_mpv::Anime4KMode::ModeA,
        krypton_core::Anime4KMode::B => krypton_mpv::Anime4KMode::ModeB,
        krypton_core::Anime4KMode::C => krypton_mpv::Anime4KMode::ModeC,
        krypton_core::Anime4KMode::APlus => krypton_mpv::Anime4KMode::ModeAPlus,
        krypton_core::Anime4KMode::BPlus => krypton_mpv::Anime4KMode::ModeBPlus,
        krypton_core::Anime4KMode::CPlus => krypton_mpv::Anime4KMode::ModeCPlus,
        krypton_core::Anime4KMode::ArtCnn => krypton_mpv::Anime4KMode::ArtCnn,
    };
    let qual = match q {
        krypton_core::Anime4KQuality::Fast => krypton_mpv::Anime4KQuality::Fast,
        krypton_core::Anime4KQuality::Balanced => krypton_mpv::Anime4KQuality::Balanced,
        krypton_core::Anime4KQuality::High => krypton_mpv::Anime4KQuality::High,
    };
    (mode, qual)
}

pub fn current_snapshot_or_default(mpv: &MpvEngine) -> MpvSnapshot {
    mpv.snapshot()
}
