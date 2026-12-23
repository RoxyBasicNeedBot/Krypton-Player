#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod player_ui;
mod screens;
mod state;
mod theme_ui;

use std::sync::{Arc, Mutex};
use std::time::Duration;

use eframe::egui::{self, Align2, Color32, CornerRadius, Id, Margin, RichText, Stroke, Vec2};
use krypton_core::ipc::{send_command, IpcCommand, SingleInstanceAcquire, SingleInstanceGuard};
use krypton_core::telemetry::{flush_telemetry, init_telemetry, record_breadcrumb, set_sentry_enabled, Level};
use krypton_core::{build_config, AppPaths, PreferencesStore, ResolvedThemeColors};

use crate::player_ui::{render_mini_player, render_player_overlay, GlVideoSurface};
use crate::screens::{explore, home, search, settings, telegram};
use crate::state::{KryptonAppState, NavTab};
use crate::theme_ui::{accent_pill_button, apply_theme_visuals, m3_glass_frame, to_color32, tonal_pill_button};

struct KryptonApp {
    state: KryptonAppState,
    gl_video: Arc<Mutex<GlVideoSurface>>,
}

impl KryptonApp {
    fn new(cc: &eframe::CreationContext<'_>, paths: AppPaths, telemetry: krypton_core::TelemetryGuard, initial_files: Vec<String>) -> Self {
        let state = KryptonAppState::bootstrap(cc, paths, telemetry, initial_files);
        Self {
            state,
            gl_video: Arc::new(Mutex::new(GlVideoSurface::default())),
        }
    }
}

impl eframe::App for KryptonApp {
    fn logic(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.state.poll_background_events(ctx);
    }

    fn ui(&mut self, ui: &mut egui::Ui, _frame: &mut eframe::Frame) {
        let ctx = ui.ctx().clone();

        // Handle dropped files anywhere over the window
        let dropped: Vec<String> = ctx.input(|i| {
            i.raw
                .dropped_files
                .iter()
                .map(|f| f.path().to_string_lossy().to_string())
                .filter(|s| !s.is_empty())
                .collect()
        });
        if !dropped.is_empty() {
            self.state.open_local_paths(&dropped);
        }

        // Dispatch active keyboard shortcuts when not typing in a text field
        if !ctx.egui_wants_keyboard_input() && self.state.rebinding_action.is_none() {
            self.state.handle_player_shortcuts(&ctx);
        }

        let resolved = apply_theme_visuals(&ctx, &self.state.app_prefs);

        if self.state.is_player_open {
            render_player_overlay(ui, &mut self.state, &self.gl_video, &resolved);
        } else {
            render_main_shell(ui, &mut self.state, &self.gl_video, &resolved);
        }

        render_toast_banner(&ctx, &mut self.state, &resolved);
    }

    fn on_exit(&mut self, gl: Option<&eframe::glow::Context>) {
        record_breadcrumb("lifecycle", "Application shutdown started", Level::Info, None);
        if let Some(gl_ctx) = gl {
            if let Ok(mut guard) = self.gl_video.lock() {
                guard.destroy(gl_ctx);
            }
        }
        self.state.mpv.free_gl_render_context();
        self.state.mpv.shutdown();
        self.state.sync_client.disconnect();
        let tdlib = Arc::clone(&self.state.tdlib);
        self.state.rt.block_on(async move {
            let _ = tokio::time::timeout(Duration::from_secs(3), tdlib.shutdown_async()).await;
        });
        if let Some(mut ipc) = self.state.ipc_server.take() {
            ipc.stop();
        }
        flush_telemetry();
    }
}

fn render_main_shell(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    gl_video: &Arc<Mutex<GlVideoSurface>>,
    resolved: &ResolvedThemeColors,
) {
    // Bottom Mini Player bar when playback is active while browsing
    render_mini_player(ui, state, gl_video, resolved);

    // Mochi Navigation Rail / Sidebar
    egui::Panel::left("krypton_nav_sidebar")
        .exact_size(220.0)
        .frame(
            egui::Frame::new()
                .fill(to_color32(resolved.surface_container_low, 252))
                .stroke(Stroke::new(1.0, to_color32(resolved.outline, 70)))
                .inner_margin(Margin::same(16)),
        )
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                if let Some(ref tex) = state.logo_tex {
                    let sized = egui::load::SizedTexture::new(tex.id(), tex.resolution_vec2());
                    ui.add(
                        egui::Image::from_texture(sized)
                            .fit_to_exact_size(Vec2::splat(36.0))
                            .corner_radius(CornerRadius::same(10)),
                    );
                }
                ui.vertical(|ui| {
                    ui.label(
                        RichText::new("Krypton")
                            .size(18.0)
                            .strong()
                            .color(to_color32(resolved.on_surface, 255)),
                    );
                    ui.label(
                        RichText::new(format!("v{}", build_config::APP_VERSION_NAME))
                            .size(11.0)
                            .color(to_color32(resolved.on_surface_variant, 255)),
                    );
                });
            });

            ui.add_space(18.0);

            for (tab, label) in [
                (NavTab::Home, "Library Home"),
                (NavTab::Explore, "Explore Cinema"),
                (NavTab::Telegram, "Telegram Cloud"),
                (NavTab::Search, "Unified Search"),
                (NavTab::Settings, "Settings"),
            ] {
                let active = state.active_tab == tab;
                let fill = if active {
                    to_color32(resolved.primary, 42)
                } else {
                    Color32::TRANSPARENT
                };
                let stroke = if active {
                    Stroke::new(1.1, to_color32(resolved.primary, 150))
                } else {
                    Stroke::NONE
                };
                let fg = if active {
                    to_color32(resolved.primary, 255)
                } else {
                    to_color32(resolved.on_surface, 235)
                };
                let btn = egui::Button::new(RichText::new(label).size(14.0).color(fg).strong())
                    .min_size(Vec2::new(ui.available_width(), 38.0))
                    .fill(fill)
                    .stroke(stroke)
                    .corner_radius(CornerRadius::same(14));
                if ui.add(btn).clicked() {
                    state.active_tab = tab;
                    if tab == NavTab::Settings && state.dump_report_preview.is_empty() {
                        state.refresh_dump_preview();
                    }
                }
                ui.add_space(4.0);
            }

            ui.with_layout(egui::Layout::bottom_up(egui::Align::Min), |ui| {
                ui.label(
                    RichText::new("Rust + Native libmpv • Sentry Guarded")
                        .size(11.0)
                        .color(to_color32(resolved.on_surface_variant, 180)),
                );
                if state.mpv.snapshot().current_item.is_some() {
                    ui.add_space(6.0);
                    if accent_pill_button(ui, "Open Video Stage", resolved).clicked() {
                        state.is_player_open = true;
                    }
                }
            });
        });

    egui::CentralPanel::default()
        .frame(
            egui::Frame::new()
                .fill(to_color32(resolved.background, 255))
                .inner_margin(Margin::symmetric(22, 18)),
        )
        .show(ui, |ui| {
            // Optional First-Launch Crash Reporting Notice
            if !state.app_prefs.crash_consent_prompted {
                m3_glass_frame(resolved, 0.94).show(ui, |ui| {
                    ui.horizontal(|ui| {
                        ui.label(
                            RichText::new(if cfg!(windows) {
                                "Crash Telemetry Active: Anonymized Win32 SEH & crash traces go to Sentry (paths & tokens scrubbed)."
                            } else {
                                "Crash Telemetry Active: Anonymized crash traces go to Sentry (paths & tokens scrubbed)."
                            })
                                .size(12.5)
                                .color(to_color32(resolved.on_surface, 255)),
                        );
                        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                            if tonal_pill_button(ui, "Disable", false, resolved).clicked() {
                                set_sentry_enabled(false);
                                if let Ok(up) = state.store.update_app_preferences(|ap| {
                                    ap.sentry_enabled = false;
                                    ap.crash_consent_prompted = true;
                                }) {
                                    state.app_prefs = up;
                                }
                            }
                            if accent_pill_button(ui, "Keep Enabled", resolved).clicked() {
                                set_sentry_enabled(true);
                                if let Ok(up) = state.store.update_app_preferences(|ap| {
                                    ap.sentry_enabled = true;
                                    ap.crash_consent_prompted = true;
                                }) {
                                    state.app_prefs = up;
                                }
                            }
                        });
                    });
                });
                ui.add_space(10.0);
            }

            match state.active_tab {
                NavTab::Home => home::render_home_screen(ui, state, resolved),
                NavTab::Explore => explore::render_explore_screen(ui, state, resolved),
                NavTab::Telegram => telegram::render_telegram_screen(ui, state, resolved),
                NavTab::Search => search::render_search_screen(ui, state, resolved),
                NavTab::Settings => settings::render_settings_screen(ui, state, resolved),
            }
        });
}

fn render_toast_banner(
    ctx: &egui::Context,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    let active_msg = state.toast_message.as_ref().and_then(|(msg, ts)| {
        if ts.elapsed() < Duration::from_secs(4) {
            Some(msg.clone())
        } else {
            None
        }
    });
    if active_msg.is_none() {
        state.toast_message = None;
        return;
    }
    if let Some(msg) = active_msg {
        egui::Area::new(Id::unique("krypton_floating_toast"))
            .anchor(Align2::RIGHT_TOP, Vec2::new(-22.0, 22.0))
            .order(egui::Order::Tooltip)
            .show(ctx, |ui| {
                m3_glass_frame(resolved, 0.96).show(ui, |ui| {
                    ui.label(
                        RichText::new(msg)
                            .size(13.0)
                            .color(to_color32(resolved.on_surface, 255)),
                    );
                });
            });
    }
}

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let media_args: Vec<String> = args
        .into_iter()
        .filter(|a| !a.starts_with("--"))
        .collect();

    let instance_guard = match SingleInstanceGuard::acquire() {
        Ok(SingleInstanceAcquire::Primary(g)) => g,
        Ok(SingleInstanceAcquire::Secondary) => {
            let cmd = if media_args.is_empty() {
                IpcCommand::FocusWindow
            } else {
                IpcCommand::OpenPaths(media_args)
            };
            let _ = send_command(&cmd);
            return;
        }
        Err(_) => {
            // If mutex creation failed unexpectedly, continue safely rather than silently vanishing
            match SingleInstanceGuard::acquire_named(r"Local\KryptonPlayerFallbackInstance") {
                Ok(SingleInstanceAcquire::Primary(g)) => g,
                _ => return,
            }
        }
    };

    let paths = AppPaths::new();
    let _ = paths.ensure_directories();
    let initial_sentry_opt_in = PreferencesStore::open(&paths.datastore)
        .app_preferences()
        .sentry_enabled;

    let telemetry = init_telemetry(&paths, initial_sentry_opt_in, build_config::APP_VERSION_NAME);
    record_breadcrumb("lifecycle", "Krypton Player Desktop starting", Level::Info, None);

    let mut viewport = egui::ViewportBuilder::default()
        .with_title("Krypton Player")
        .with_app_id("io.github.roxybasicneedbot.Krypton-Player")
        .with_inner_size([1240.0, 780.0])
        .with_min_inner_size([840.0, 540.0])
        .with_decorations(true)
        .with_drag_and_drop(true);

    if let Ok(icon) = eframe::icon_data::from_png_bytes(include_bytes!("../../../assets/icons/logo.png")) {
        viewport = viewport.with_icon(Arc::new(icon));
    }

    let native_options = eframe::NativeOptions {
        viewport,
        renderer: eframe::Renderer::Glow,
        ..Default::default()
    };

    let paths_for_ui = paths.clone();
    let run_res = eframe::run_native(
        "Krypton Player",
        native_options,
        Box::new(move |cc| {
            Ok(Box::new(KryptonApp::new(
                cc,
                paths_for_ui,
                telemetry,
                media_args,
            )))
        }),
    );

    if let Err(err) = run_res {
        krypton_core::telemetry::capture_message(
            &format!("eframe exited with error: {err}"),
            Level::Error,
        );
    }

    drop(instance_guard);
    flush_telemetry();
}
