use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use eframe::egui::{
    self, Align, Color32, ColorImage, CornerRadius, Id, Layout, Margin, PaintCallback, Pos2, Rect,
    RichText, ScrollArea, Sense, Slider, Stroke, TextureHandle, TextureOptions, Vec2,
};
use eframe::egui_glow::{self, CallbackFn};
use eframe::glow::{self, HasContext as _};
use krypton_core::telemetry::{record_breadcrumb, Level};
use krypton_core::{Anime4KMode, Anime4KQuality, LoopMode, ResolvedThemeColors};
use krypton_mpv::{HdrMode, MpvEngine, RenderBackend, ScreenshotMode, VideoEq};
use rfd::FileDialog;

use crate::state::{BackgroundEvent, KryptonAppState, PlayerSidePanel};
use crate::theme_ui::{
    accent_pill_button, badge_chip, format_duration_secs, m3_card_frame, m3_glass_frame,
    to_color32, tonal_pill_button,
};

#[derive(Default)]
pub struct GlVideoSurface {
    fbo: Option<glow::Framebuffer>,
    tex: Option<glow::Texture>,
    width: i32,
    height: i32,
    sw_last_seq: u64,
    last_error: Option<String>,
}

impl GlVideoSurface {
    pub fn ensure_and_blit(
        &mut self,
        gl: &glow::Context,
        mpv: &MpvEngine,
        info: &egui::PaintCallbackInfo,
        target_fbo: Option<glow::Framebuffer>,
    ) {
        let vp = info.viewport_in_pixels();
        let vw = vp.width_px.max(1);
        let vh = vp.height_px.max(1);

        let resized = self.width != vw || self.height != vh || self.fbo.is_none() || self.tex.is_none();

        unsafe {
            if self.fbo.is_none() {
                match gl.create_framebuffer() {
                    Ok(fb) => self.fbo = Some(fb),
                    Err(err) => {
                        self.last_error = Some(err);
                        return;
                    }
                }
            }
            if self.tex.is_none() {
                match gl.create_texture() {
                    Ok(tx) => self.tex = Some(tx),
                    Err(err) => {
                        self.last_error = Some(err);
                        return;
                    }
                }
            }

            let (Some(fbo), Some(tex)) = (self.fbo, self.tex) else {
                return;
            };

            if resized {
                gl.bind_texture(glow::TEXTURE_2D, Some(tex));
                gl.tex_parameter_i32(
                    glow::TEXTURE_2D,
                    glow::TEXTURE_MIN_FILTER,
                    glow::LINEAR as i32,
                );
                gl.tex_parameter_i32(
                    glow::TEXTURE_2D,
                    glow::TEXTURE_MAG_FILTER,
                    glow::LINEAR as i32,
                );
                gl.tex_parameter_i32(
                    glow::TEXTURE_2D,
                    glow::TEXTURE_WRAP_S,
                    glow::CLAMP_TO_EDGE as i32,
                );
                gl.tex_parameter_i32(
                    glow::TEXTURE_2D,
                    glow::TEXTURE_WRAP_T,
                    glow::CLAMP_TO_EDGE as i32,
                );
                gl.tex_image_2d(
                    glow::TEXTURE_2D,
                    0,
                    glow::RGBA8 as i32,
                    vw,
                    vh,
                    0,
                    glow::RGBA,
                    glow::UNSIGNED_BYTE,
                    glow::PixelUnpackData::Slice(None),
                );
                gl.bind_texture(glow::TEXTURE_2D, None);

                gl.bind_framebuffer(glow::FRAMEBUFFER, Some(fbo));
                gl.framebuffer_texture_2d(
                    glow::FRAMEBUFFER,
                    glow::COLOR_ATTACHMENT0,
                    glow::TEXTURE_2D,
                    Some(tex),
                    0,
                );
                if gl.check_framebuffer_status(glow::FRAMEBUFFER) != glow::FRAMEBUFFER_COMPLETE {
                    self.last_error = Some("Incomplete GL video framebuffer".to_string());
                    gl.bind_framebuffer(glow::FRAMEBUFFER, target_fbo);
                    return;
                }
                gl.disable(glow::SCISSOR_TEST);
                gl.clear_color(0.0, 0.0, 0.0, 1.0);
                gl.clear(glow::COLOR_BUFFER_BIT);
                self.width = vw;
                self.height = vh;
            }

            gl.bind_framebuffer(glow::FRAMEBUFFER, Some(fbo));
            gl.disable(glow::SCISSOR_TEST);
            let res = if resized {
                mpv.render_gl_frame(fbo.0.get() as i32, vw, vh, true)
            } else {
                mpv.render_gl_frame_if_updated(fbo.0.get() as i32, vw, vh, true)
            };
            if let Err(err) = res {
                self.last_error = Some(err.to_string());
            }

            // Re-apply egui scissor clip so glBlitFramebuffer respects clip_rect
            let clip = info.clip_rect_in_pixels();
            if clip.width_px > 0 && clip.height_px > 0 {
                gl.enable(glow::SCISSOR_TEST);
                gl.scissor(
                    clip.left_px,
                    clip.from_bottom_px,
                    clip.width_px,
                    clip.height_px,
                );
            }

            gl.bind_framebuffer(glow::READ_FRAMEBUFFER, Some(fbo));
            gl.bind_framebuffer(glow::DRAW_FRAMEBUFFER, target_fbo);
            gl.blit_framebuffer(
                0,
                0,
                vw,
                vh,
                vp.left_px,
                vp.from_bottom_px,
                vp.left_px + vp.width_px,
                vp.from_bottom_px + vp.height_px,
                glow::COLOR_BUFFER_BIT,
                glow::LINEAR,
            );
            gl.bind_framebuffer(glow::FRAMEBUFFER, target_fbo);
        }
    }

    pub fn destroy(&mut self, gl: &glow::Context) {
        unsafe {
            if let Some(fb) = self.fbo.take() {
                gl.delete_framebuffer(fb);
            }
            if let Some(tx) = self.tex.take() {
                gl.delete_texture(tx);
            }
        }
        self.width = 0;
        self.height = 0;
    }
}

fn paint_video_canvas(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    gl_surface: &Arc<Mutex<GlVideoSurface>>,
    rect: Rect,
) -> egui::Response {
    ui.painter().rect_filled(rect, 0.0, Color32::BLACK);

    let backend = state.mpv.render_backend();
    match backend {
        RenderBackend::OpenGl => {
            let surf = Arc::clone(gl_surface);
            let mpv = Arc::clone(&state.mpv);
            let cb = CallbackFn::new(move |info, painter: &egui_glow::Painter| {
                if let Ok(mut guard) = surf.lock() {
                    guard.ensure_and_blit(painter.gl(), &mpv, &info, painter.intermediate_fbo());
                }
            });
            ui.painter().add(PaintCallback {
                rect,
                callback: Arc::new(cb),
            });
        }
        RenderBackend::Software => {
            let ppp = ui.ctx().pixels_per_point();
            let px_w = ((rect.width() * ppp).round() as u32).max(64);
            let px_h = ((rect.height() * ppp).round() as u32).max(64);
            state.mpv.set_sw_viewport_size(px_w, px_h);

            if let Some(frame) = state.mpv.latest_sw_frame() {
                let last_seq = gl_surface
                    .lock()
                    .map(|g| g.sw_last_seq)
                    .unwrap_or(0);
                if frame.sequence != last_seq || state.sw_video_tex.is_none() {
                    let rgba = frame.to_rgba_vec();
                    let ci = ColorImage::from_rgba_unmultiplied(
                        [frame.width as usize, frame.height as usize],
                        &rgba,
                    );
                    let handle: &mut TextureHandle = state.sw_video_tex.get_or_insert_with(|| {
                        ui.ctx()
                            .load_texture("krypton-sw-video", ci.clone(), TextureOptions::LINEAR)
                    });
                    handle.set(ci, TextureOptions::LINEAR);
                    if let Ok(mut guard) = gl_surface.lock() {
                        guard.sw_last_seq = frame.sequence;
                    }
                }
            }

            if let Some(ref tex) = state.sw_video_tex {
                let tex_size = tex.resolution_vec2();
                let draw_rect = fit_rect(rect, tex_size);
                ui.painter().image(
                    tex.id(),
                    draw_rect,
                    Rect::from_min_max(Pos2::ZERO, Pos2::new(1.0, 1.0)),
                    Color32::WHITE,
                );
            }
        }
        RenderBackend::None => {
            ui.painter().text(
                rect.center(),
                egui::Align2::CENTER_CENTER,
                if cfg!(windows) {
                    "libmpv renderer unavailable — check libmpv-2.dll beside Krypton Player.exe"
                } else {
                    "libmpv renderer unavailable — install libmpv (libmpv.so.2) or place it in lib/"
                },
                egui::FontId::proportional(15.0),
                Color32::from_gray(180),
            );
        }
    }

    ui.interact(
        rect,
        Id::unique("krypton-video-canvas-hit"),
        Sense::click().union(Sense::hover()),
    )
}

fn fit_rect(bounds: Rect, src: Vec2) -> Rect {
    if src.x <= 0.0 || src.y <= 0.0 || bounds.width() <= 0.0 || bounds.height() <= 0.0 {
        return bounds;
    }
    let scale = (bounds.width() / src.x).min(bounds.height() / src.y);
    let size = src * scale;
    Rect::from_center_size(bounds.center(), size)
}

pub fn render_player_overlay(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    gl_surface: &Arc<Mutex<GlVideoSurface>>,
    resolved: &ResolvedThemeColors,
) {
    let snap = state.mpv.snapshot();
    if snap.is_playing && !snap.is_paused {
        ui.ctx().request_repaint_after(Duration::from_millis(200));
    }

    // Track pointer movement for OSD auto-hide
    if let Some(pos) = ui.ctx().input(|i| i.pointer.latest_pos()) {
        if ui.ctx().input(|i| i.pointer.delta().length_sq() > 2.0) && ui.max_rect().contains(pos) {
            state.last_osd_activity = Instant::now();
        }
    }

    if state.player_panel != PlayerSidePanel::None {
        egui::Panel::right("krypton_player_inspector")
            .exact_size(356.0)
            .frame(
                egui::Frame::new()
                    .fill(to_color32(resolved.surface_container_low, 246))
                    .stroke(Stroke::new(1.0, to_color32(resolved.outline, 90)))
                    .inner_margin(Margin::same(14)),
            )
            .show(ui, |ui| {
                render_inspector_drawer(ui, state, &snap, resolved);
            });
    }

    egui::CentralPanel::no_frame().show(ui, |ui| {
        let full_rect = ui.available_rect_before_wrap();
        let canvas_resp = paint_video_canvas(ui, state, gl_surface, full_rect);

        if canvas_resp.double_clicked() {
            state.is_fullscreen = !state.is_fullscreen;
            ui.ctx()
                .send_viewport_cmd(egui::ViewportCommand::Fullscreen(state.is_fullscreen));
        } else if canvas_resp.clicked() {
            state.last_osd_activity = Instant::now();
            let _ = state.mpv.toggle_pause();
        }

        // Scroll volume on video surface
        if canvas_resp.hovered() {
            let scroll_y = ui.ctx().input(|i| i.smooth_scroll_delta.y);
            if scroll_y.abs() > 1.0 {
                state.last_osd_activity = Instant::now();
                let next_vol = (snap.volume + (scroll_y as f64 * 0.15)).clamp(0.0, 150.0);
                let _ = state.mpv.set_volume(next_vol);
            }
        }

        if snap.is_loading || snap.paused_for_cache {
            ui.painter().rect_filled(
                Rect::from_center_size(full_rect.center(), Vec2::new(220.0, 48.0)),
                CornerRadius::same(24),
                to_color32(resolved.surface_container_low, 220),
            );
            ui.painter().text(
                full_rect.center(),
                egui::Align2::CENTER_CENTER,
                if snap.paused_for_cache {
                    "Buffering MTProto / stream cache..."
                } else {
                    "Loading media..."
                },
                egui::FontId::proportional(13.5),
                to_color32(resolved.on_surface, 255),
            );
        }

        let hud_visible = !snap.is_playing
            || snap.is_paused
            || state.seek_drag_secs.is_some()
            || state.player_panel != PlayerSidePanel::None
            || state.last_osd_activity.elapsed().as_secs_f32() < 3.4;

        if hud_visible {
            render_top_cinema_bar(ui, state, &snap, full_rect, resolved);
            render_bottom_cinema_dock(ui, state, &snap, full_rect, resolved);
        }
    });
}

fn render_top_cinema_bar(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    snap: &krypton_mpv::MpvSnapshot,
    bounds: Rect,
    resolved: &ResolvedThemeColors,
) {
    let top_rect = Rect::from_min_max(
        Pos2::new(bounds.left() + 16.0, bounds.top() + 14.0),
        Pos2::new(bounds.right() - 16.0, bounds.top() + 68.0),
    );
    let mut child = ui.new_child(egui::UiBuilder::new().max_rect(top_rect));
    m3_glass_frame(resolved, 0.88).show(&mut child, |ui| {
        ui.horizontal(|ui| {
            if tonal_pill_button(ui, "Mini Player", false, resolved).clicked() {
                state.is_player_open = false;
                if state.is_fullscreen {
                    state.is_fullscreen = false;
                    ui.ctx()
                        .send_viewport_cmd(egui::ViewportCommand::Fullscreen(false));
                }
            }

            let title = snap
                .current_item
                .as_ref()
                .map(|m| m.title.as_str())
                .filter(|s| !s.is_empty())
                .unwrap_or("Now Playing");
            ui.label(
                RichText::new(title)
                    .size(15.0)
                    .strong()
                    .color(to_color32(resolved.on_surface, 255)),
            );

            if let Some(ref hw) = snap.hwdec_active {
                badge_chip(
                    ui,
                    &format!("{:?} | {hw}", snap.render_backend),
                    to_color32(resolved.secondary, 255),
                    to_color32(resolved.secondary, 36),
                );
            }

            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                let fs_label = if state.is_fullscreen { "Exit Full" } else { "Fullscreen" };
                if tonal_pill_button(ui, fs_label, state.is_fullscreen, resolved).clicked() {
                    state.is_fullscreen = !state.is_fullscreen;
                    ui.ctx()
                        .send_viewport_cmd(egui::ViewportCommand::Fullscreen(state.is_fullscreen));
                }

                let panels = [
                    (PlayerSidePanel::StatsHud, "Stats"),
                    (PlayerSidePanel::WatchParty, "Party"),
                    (PlayerSidePanel::ShadersHdr, "Shaders"),
                    (PlayerSidePanel::Lyrics, "Lyrics"),
                    (PlayerSidePanel::OnlineSubs, "Subs"),
                    (PlayerSidePanel::Tracks, "Tracks"),
                ];
                for (panel, label) in panels {
                    let active = state.player_panel == panel;
                    if tonal_pill_button(ui, label, active, resolved).clicked() {
                        state.player_panel = if active {
                            PlayerSidePanel::None
                        } else {
                            panel
                        };
                        if panel == PlayerSidePanel::Lyrics
                            && state.lyrics_lines.is_empty()
                            && state.lyrics_plain.is_none()
                            && !state.lyrics_loading
                        {
                            if let Some(ref item) = snap.current_item {
                                state.fetch_lyrics_for_active(&item.title, ui.ctx().clone());
                            }
                        }
                    }
                }

                if tonal_pill_button(ui, "Shot", false, resolved).clicked() {
                    let shots_dir = state.paths.root.join("screenshots");
                    let _ = std::fs::create_dir_all(&shots_dir);
                    let ts = chrono::Utc::now().format("%Y%m%d_%H%M%S");
                    let path = shots_dir.join(format!("krypton_{ts}.png"));
                    match state.mpv.capture_screenshot(
                        Some(path.to_string_lossy().to_string()),
                        ScreenshotMode::Subtitles,
                    ) {
                        Ok(_) => state.push_toast(format!("Screenshot saved: {}", path.display())),
                        Err(e) => state.push_toast(format!("Screenshot failed: {e}")),
                    }
                }
            });
        });
    });
}

fn render_bottom_cinema_dock(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    snap: &krypton_mpv::MpvSnapshot,
    bounds: Rect,
    resolved: &ResolvedThemeColors,
) {
    let dock_h = 114.0;
    let bottom_rect = Rect::from_min_max(
        Pos2::new(bounds.left() + 18.0, bounds.bottom() - dock_h - 14.0),
        Pos2::new(bounds.right() - 18.0, bounds.bottom() - 14.0),
    );
    let mut child = ui.new_child(egui::UiBuilder::new().max_rect(bottom_rect));
    m3_glass_frame(resolved, 0.90).show(&mut child, |ui| {
        ui.vertical(|ui| {
            // Seek Timeline + Demuxer Cache Indicator
            let dur = snap.duration_sec.max(0.0);
            let mut slider_val = state.seek_drag_secs.unwrap_or(snap.position_sec).clamp(0.0, dur.max(1.0));
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new(format_duration_secs(slider_val))
                        .size(12.5)
                        .color(to_color32(resolved.on_surface, 235)),
                );
                let avail_w = (ui.available_width() - 56.0).max(120.0);
                ui.spacing_mut().slider_width = avail_w;
                let resp = ui.add(
                    Slider::new(&mut slider_val, 0.0..=dur.max(1.0))
                        .show_value(false)
                        .trailing_fill(true),
                );
                if resp.dragged() {
                    state.seek_drag_secs = Some(slider_val);
                    state.last_osd_activity = Instant::now();
                } else if resp.drag_stopped() {
                    state.seek_drag_secs = None;
                    let _ = state.mpv.seek_abs(slider_val);
                    if state.sync_client.is_connected() {
                        let _ = state.sync_client.send_seek((slider_val * 1000.0) as u64);
                    }
                } else if resp.changed() && !resp.dragged() {
                    let _ = state.mpv.seek_abs(slider_val);
                }

                ui.label(
                    RichText::new(format_duration_secs(dur))
                        .size(12.5)
                        .color(to_color32(resolved.on_surface_variant, 235)),
                );
            });

            ui.add_space(4.0);

            // Transport + Larger Accessibility Control Buttons
            ui.horizontal(|ui| {
                if control_circle_btn(ui, "|<", 36.0, false, resolved).clicked() {
                    let _ = state.mpv.prev();
                }
                if control_circle_btn(ui, "-10", 36.0, false, resolved).clicked() {
                    let _ = state.mpv.seek_rel(-10.0);
                }
                let play_icon = if snap.is_paused { "Play" } else { "Pause" };
                if control_circle_btn(ui, play_icon, 44.0, true, resolved).clicked() {
                    let _ = state.mpv.toggle_pause();
                    if state.sync_client.is_connected() {
                        let pos_ms = (snap.position_sec * 1000.0) as u64;
                        if snap.is_paused {
                            let _ = state.sync_client.send_play(pos_ms);
                        } else {
                            let _ = state.sync_client.send_pause(pos_ms);
                        }
                    }
                }
                if control_circle_btn(ui, "+10", 36.0, false, resolved).clicked() {
                    let _ = state.mpv.seek_rel(10.0);
                }
                if control_circle_btn(ui, ">|", 36.0, false, resolved).clicked() {
                    let _ = state.mpv.next();
                }

                ui.separator();

                let vol_lbl = if snap.muted {
                    "Muted".to_string()
                } else {
                    format!("Vol {}%", snap.volume.round() as i32)
                };
                if tonal_pill_button(ui, &vol_lbl, snap.muted, resolved).clicked() {
                    let _ = state.mpv.toggle_mute();
                }
                let mut vol = snap.volume;
                ui.spacing_mut().slider_width = 96.0;
                if ui.add(Slider::new(&mut vol, 0.0..=150.0).show_value(false)).changed() {
                    let _ = state.mpv.set_volume(vol);
                }

                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if tonal_pill_button(ui, snap.scale_mode.display_name(), false, resolved).clicked() {
                        let _ = state.mpv.set_scale_mode(snap.scale_mode.next());
                    }

                    let spd = format!("{:.2}x", snap.speed);
                    if tonal_pill_button(ui, &spd, (snap.speed - 1.0).abs() > 0.01, resolved).clicked() {
                        let presets = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0];
                        let next = presets
                            .iter()
                            .copied()
                            .find(|p| *p > snap.speed + 0.05)
                            .unwrap_or(0.5);
                        let _ = state.mpv.set_speed(next);
                    }

                    let loop_lbl = match snap.loop_mode {
                        LoopMode::Off => "Loop: Off",
                        LoopMode::One => "Loop: One",
                        LoopMode::All => "Loop: All",
                    };
                    if tonal_pill_button(ui, loop_lbl, snap.loop_mode != LoopMode::Off, resolved).clicked() {
                        let next = match snap.loop_mode {
                            LoopMode::Off => LoopMode::One,
                            LoopMode::One => LoopMode::All,
                            LoopMode::All => LoopMode::Off,
                        };
                        let _ = state.mpv.set_loop_mode(next);
                    }

                    if tonal_pill_button(ui, "Silence", snap.skip_silence_enabled, resolved).clicked() {
                        let _ = state.mpv.set_skip_silence(!snap.skip_silence_enabled);
                    }

                    // A-B Loop Control
                    let ab_lbl = match (state.ab_loop_a, state.ab_loop_b) {
                        (Some(_), Some(_)) => "A-B: On",
                        (Some(_), None) => "Set B",
                        _ => "Set A",
                    };
                    if tonal_pill_button(ui, ab_lbl, state.ab_loop_a.is_some(), resolved).clicked() {
                        match (state.ab_loop_a, state.ab_loop_b) {
                            (None, _) => {
                                state.ab_loop_a = Some(snap.position_sec);
                                state.ab_loop_b = None;
                            }
                            (Some(a), None) => {
                                let b = snap.position_sec.max(a + 0.5);
                                state.ab_loop_b = Some(b);
                                let _ = state.mpv.set_ab_loop(Some(a), Some(b));
                            }
                            (Some(_), Some(_)) => {
                                state.ab_loop_a = None;
                                state.ab_loop_b = None;
                                let _ = state.mpv.set_ab_loop(None, None);
                            }
                        }
                    }

                    if tonal_pill_button(ui, "Step>", false, resolved).clicked() {
                        let _ = state.mpv.frame_step();
                    }
                    if tonal_pill_button(ui, "<Step", false, resolved).clicked() {
                        let _ = state.mpv.frame_back();
                    }
                });
            });
        });
    });
}

fn control_circle_btn(
    ui: &mut egui::Ui,
    text: &str,
    size_px: f32,
    primary: bool,
    resolved: &ResolvedThemeColors,
) -> egui::Response {
    let (fill, fg) = if primary {
        (
            to_color32(resolved.primary, 255),
            to_color32(resolved.on_primary, 255),
        )
    } else {
        (
            to_color32(resolved.surface_container_high, 235),
            to_color32(resolved.on_surface, 255),
        )
    };
    let btn = egui::Button::new(RichText::new(text).color(fg).strong().size(12.5))
        .min_size(Vec2::new(size_px, size_px))
        .fill(fill)
        .corner_radius(CornerRadius::same(99));
    ui.add(btn)
}

fn render_inspector_drawer(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    snap: &krypton_mpv::MpvSnapshot,
    resolved: &ResolvedThemeColors,
) {
    ui.horizontal(|ui| {
        let title = match state.player_panel {
            PlayerSidePanel::Tracks => "Audio & Subtitles",
            PlayerSidePanel::OnlineSubs => "Online Subtitles",
            PlayerSidePanel::Lyrics => "Synced Lyrics",
            PlayerSidePanel::ShadersHdr => "Anime4K, HDR & Video EQ",
            PlayerSidePanel::WatchParty => "Watch Party Sync",
            PlayerSidePanel::StatsHud => "Stats for Nerds",
            PlayerSidePanel::None => "",
        };
        ui.label(
            RichText::new(title)
                .size(16.0)
                .strong()
                .color(to_color32(resolved.on_surface, 255)),
        );
        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            if tonal_pill_button(ui, "Close", false, resolved).clicked() {
                state.player_panel = PlayerSidePanel::None;
            }
        });
    });
    ui.separator();

    ScrollArea::vertical().show(ui, |ui| match state.player_panel {
        PlayerSidePanel::Tracks => render_tracks_panel(ui, state, snap, resolved),
        PlayerSidePanel::OnlineSubs => render_online_subs_panel(ui, state, snap, resolved),
        PlayerSidePanel::Lyrics => render_lyrics_panel(ui, state, snap, resolved),
        PlayerSidePanel::ShadersHdr => render_shaders_panel(ui, state, snap, resolved),
        PlayerSidePanel::WatchParty => render_watch_party_panel(ui, state, snap, resolved),
        PlayerSidePanel::StatsHud => render_stats_panel(ui, snap, resolved),
        PlayerSidePanel::None => {}
    });
}

fn render_tracks_panel(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    snap: &krypton_mpv::MpvSnapshot,
    resolved: &ResolvedThemeColors,
) {
    ui.label(RichText::new("Audio Tracks").strong());
    if snap.audio_tracks.is_empty() {
        ui.label(RichText::new("No alternate audio tracks detected.").size(12.5).color(to_color32(resolved.on_surface_variant, 255)));
    } else {
        for tr in &snap.audio_tracks {
            let label = format!(
                "#{} {} {}",
                tr.id,
                if tr.title.is_empty() { "Track" } else { &tr.title },
                tr.language.as_deref().unwrap_or("")
            );
            if tonal_pill_button(ui, label.trim(), tr.is_selected, resolved).clicked() {
                let _ = state.mpv.set_audio_track(tr.id);
            }
        }
    }

    ui.add_space(10.0);
    let mut audio_delay = snap.audio_delay_sec;
    ui.label(format!("Audio Delay: {:+.2}s", audio_delay));
    if ui.add(Slider::new(&mut audio_delay, -10.0..=10.0).step_by(0.05)).changed() {
        let _ = state.mpv.set_audio_delay(audio_delay);
    }

    ui.add_space(12.0);
    ui.label(RichText::new("Subtitle Tracks").strong());
    if tonal_pill_button(
        ui,
        "Subtitles Off",
        snap.subtitle_tracks.iter().all(|t| !t.is_selected),
        resolved,
    )
    .clicked()
    {
        let _ = state.mpv.set_sub_track(0);
    }
    for tr in &snap.subtitle_tracks {
        let label = format!(
            "#{} {} {}",
            tr.id,
            if tr.title.is_empty() { "Subtitle" } else { &tr.title },
            tr.language.as_deref().unwrap_or("")
        );
        if tonal_pill_button(ui, label.trim(), tr.is_selected, resolved).clicked() {
            let _ = state.mpv.set_sub_track(tr.id);
        }
    }

    ui.add_space(8.0);
    if accent_pill_button(ui, "Load External Subtitle (.srt / .ass / .vtt)", resolved).clicked() {
        if let Some(file) = FileDialog::new()
            .add_filter("Subtitles", &["srt", "ass", "ssa", "vtt", "sub"])
            .pick_file()
        {
            let _ = state
                .mpv
                .add_external_sub(file.to_string_lossy().to_string(), true);
        }
    }

    ui.add_space(8.0);
    let mut sub_delay = snap.sub_delay_sec;
    ui.label(format!("Subtitle Delay: {:+.2}s", sub_delay));
    if ui.add(Slider::new(&mut sub_delay, -10.0..=10.0).step_by(0.05)).changed() {
        let _ = state.mpv.set_sub_delay(sub_delay);
    }
}

fn render_online_subs_panel(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    snap: &krypton_mpv::MpvSnapshot,
    resolved: &ResolvedThemeColors,
) {
    if state.online_sub_query.is_empty() {
        if let Some(ref item) = snap.current_item {
            state.online_sub_query = krypton_net::clean_media_search_query(&item.title);
        }
    }

    ui.label("Search Query:");
    ui.text_edit_singleline(&mut state.online_sub_query);
    ui.horizontal(|ui| {
        ui.label("Lang:");
        ui.add(egui::TextEdit::singleline(&mut state.online_sub_lang).desired_width(64.0));
        if accent_pill_button(ui, "Search", resolved).clicked() {
            let q = state.online_sub_query.clone();
            state.fetch_online_subtitles(&q, ui.ctx().clone());
        }
    });

    if state.online_subs_loading {
        ui.add_space(8.0);
        ui.label("Searching OpenSubtitles / SubDL / Stremio...");
    }

    ui.add_space(8.0);
    let items = state.online_subs.clone();
    for item in items.iter().take(25) {
        m3_card_frame(resolved).show(ui, |ui| {
            ui.label(RichText::new(&item.title).strong().size(13.0));
            ui.label(
                RichText::new(format!(
                    "{} | {} | {} downloads",
                    item.language, item.source, item.download_count
                ))
                .size(11.5)
                .color(to_color32(resolved.on_surface_variant, 255)),
            );
            ui.horizontal(|ui| {
                if accent_pill_button(ui, "Download & Load", resolved).clicked() {
                    let net = Arc::clone(&state.net);
                    let tx = state.ev_tx.clone();
                    let sub = item.clone();
                    let out_dir: PathBuf = state.paths.subtitle_cache.clone();
                    let ctx_c = ui.ctx().clone();
                    state.rt.spawn(async move {
                        match net.download_subtitle_to_file(&sub, &out_dir).await {
                            Ok(path) => {
                                let _ = tx.send(BackgroundEvent::OnlineSubDownloaded {
                                    local_path: path.to_string_lossy().to_string(),
                                });
                            }
                            Err(e) => {
                                let _ = tx.send(BackgroundEvent::Toast(format!(
                                    "Subtitle download failed: {e}"
                                )));
                            }
                        }
                        ctx_c.request_repaint();
                    });
                }
                if tonal_pill_button(ui, "Translate Sample", false, resolved).clicked() {
                    let net = Arc::clone(&state.net);
                    let tx = state.ev_tx.clone();
                    let lines = vec![item.title.clone(), item.release.clone()];
                    let ctx_c = ui.ctx().clone();
                    state.rt.spawn(async move {
                        if let Ok(tr) = net.translate_subtitle_lines(&lines, None, "en").await {
                            let _ = tx.send(BackgroundEvent::TranslatedNoteReady(tr.join(" — ")));
                        }
                        ctx_c.request_repaint();
                    });
                }
            });
        });
        ui.add_space(6.0);
    }

    if let Some(ref preview) = state.translated_sub_preview {
        ui.add_space(6.0);
        m3_card_frame(resolved).show(ui, |ui| {
            ui.label(RichText::new("Translated Preview").strong());
            ui.label(preview);
        });
    }
}

fn render_lyrics_panel(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    snap: &krypton_mpv::MpvSnapshot,
    resolved: &ResolvedThemeColors,
) {
    ui.horizontal(|ui| {
        if accent_pill_button(ui, "Fetch Lyrics", resolved).clicked() {
            if let Some(ref item) = snap.current_item {
                state.fetch_lyrics_for_active(&item.title, ui.ctx().clone());
            }
        }
        if !state.lyrics_title.is_empty() {
            ui.label(RichText::new(&state.lyrics_title).size(12.5));
        }
    });

    if state.lyrics_loading {
        ui.label("Searching LRCLib / Lyrics.ovh...");
        return;
    }

    if !state.lyrics_lines.is_empty() {
        let pos_ms = (snap.position_sec * 1000.0).max(0.0) as u64;
        let active_idx = state
            .lyrics_lines
            .iter()
            .rposition(|l| l.time_ms <= pos_ms);

        let lines = state.lyrics_lines.clone();
        for (i, line) in lines.iter().enumerate() {
            let is_active = active_idx == Some(i);
            let col = if is_active {
                to_color32(resolved.primary, 255)
            } else {
                to_color32(resolved.on_surface_variant, 220)
            };
            let rt = RichText::new(&line.text).color(col).size(if is_active { 15.0 } else { 13.0 });
            let rt = if is_active { rt.strong() } else { rt };
            if ui.add(egui::Button::new(rt).frame(false)).clicked() {
                let _ = state.mpv.seek_abs(line.time_ms as f64 / 1000.0);
            }
        }
    } else if let Some(ref plain) = state.lyrics_plain {
        ui.label(plain);
    } else {
        ui.label("No lyrics loaded yet.");
    }
}

fn render_shaders_panel(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    snap: &krypton_mpv::MpvSnapshot,
    resolved: &ResolvedThemeColors,
) {
    ui.label(RichText::new("Anime4K & ArtCNN Shaders").strong());
    let modes = [
        (Anime4KMode::Off, "Off"),
        (Anime4KMode::A, "Mode A"),
        (Anime4KMode::B, "Mode B"),
        (Anime4KMode::C, "Mode C"),
        (Anime4KMode::APlus, "Mode A+A"),
        (Anime4KMode::BPlus, "Mode B+B"),
        (Anime4KMode::CPlus, "Mode C+A"),
        (Anime4KMode::ArtCnn, "ArtCNN"),
    ];
    ui.horizontal_wrapped(|ui| {
        for (mode, lbl) in modes {
            let active = state.player_prefs.anime4k_mode == mode;
            if tonal_pill_button(ui, lbl, active, resolved).clicked() {
                state.player_prefs.anime4k_mode = mode;
                let _ = state.store.update_player_preferences(|p| {
                    p.anime4k_mode = mode;
                });
                let (m, q) = crate::state::anime4k_to_mpv(mode, state.player_prefs.anime4k_quality);
                let _ = state.mpv.set_anime4k(m, q);
            }
        }
    });

    ui.add_space(6.0);
    ui.label("Shader Quality:");
    ui.horizontal(|ui| {
        for (q, lbl) in [
            (Anime4KQuality::Fast, "Fast (S)"),
            (Anime4KQuality::Balanced, "Balanced (M)"),
            (Anime4KQuality::High, "High (L)"),
        ] {
            let active = state.player_prefs.anime4k_quality == q;
            if tonal_pill_button(ui, lbl, active, resolved).clicked() {
                state.player_prefs.anime4k_quality = q;
                let _ = state.store.update_player_preferences(|p| {
                    p.anime4k_quality = q;
                });
                let (m, qual) = crate::state::anime4k_to_mpv(state.player_prefs.anime4k_mode, q);
                let _ = state.mpv.set_anime4k(m, qual);
            }
        }
    });

    ui.add_space(12.0);
    ui.label(RichText::new("HDR Tone Mapping").strong());
    let hdr_modes = [
        (HdrMode::Off, "Off"),
        (HdrMode::Linear, "Linear"),
        (HdrMode::Pq, "PQ"),
        (HdrMode::Hlg, "HLG"),
        (HdrMode::Bt2020, "BT.2020"),
        (HdrMode::Bt2390, "BT.2390"),
        (HdrMode::Bt2446a, "BT.2446A"),
        (HdrMode::St2094_10, "ST2094-10"),
        (HdrMode::Reinhard, "Reinhard"),
    ];
    ui.horizontal_wrapped(|ui| {
        for (hm, lbl) in hdr_modes {
            if tonal_pill_button(ui, lbl, snap.hdr_mode == hm, resolved).clicked() {
                let _ = state.mpv.set_hdr(hm);
            }
        }
    });

    ui.add_space(12.0);
    ui.label(RichText::new("Video Equalizer").strong());
    let mut eq = snap.video_eq;
    let mut changed = false;
    changed |= ui.add(Slider::new(&mut eq.brightness, -100..=100).text("Brightness")).changed();
    changed |= ui.add(Slider::new(&mut eq.contrast, -100..=100).text("Contrast")).changed();
    changed |= ui.add(Slider::new(&mut eq.saturation, -100..=100).text("Saturation")).changed();
    changed |= ui.add(Slider::new(&mut eq.gamma, -100..=100).text("Gamma")).changed();
    changed |= ui.add(Slider::new(&mut eq.hue, -100..=100).text("Hue")).changed();
    if changed {
        let _ = state.mpv.set_video_eq(eq);
    }
    if tonal_pill_button(ui, "Reset Equalizer", false, resolved).clicked() {
        let _ = state.mpv.set_video_eq(VideoEq::default());
    }
}

fn render_watch_party_panel(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    snap: &krypton_mpv::MpvSnapshot,
    resolved: &ResolvedThemeColors,
) {
    if state.sync_client.is_connected() {
        if let Some(ref rid) = state.watch_party_room_id {
            badge_chip(
                ui,
                &format!("Connected Room: {rid}"),
                to_color32(resolved.primary, 255),
                to_color32(resolved.primary, 40),
            );
        }
        ui.add_space(6.0);
        ui.horizontal(|ui| {
            if accent_pill_button(ui, "Sync Position Now", resolved).clicked() {
                let _ = state
                    .sync_client
                    .send_sync_position((snap.position_sec * 1000.0) as u64);
            }
            if tonal_pill_button(ui, "Leave", false, resolved).clicked() {
                state.sync_client.disconnect();
                state.watch_party_room_id = None;
            }
        });

        ui.add_space(8.0);
        for (sender, text) in &state.watch_party_messages {
            ui.horizontal_wrapped(|ui| {
                ui.label(RichText::new(format!("{sender}:")).strong().color(to_color32(resolved.primary, 255)));
                ui.label(text);
            });
        }

        ui.horizontal(|ui| {
            ui.text_edit_singleline(&mut state.watch_party_chat_input);
            if accent_pill_button(ui, "Send", resolved).clicked() && !state.watch_party_chat_input.trim().is_empty() {
                let msg = state.watch_party_chat_input.trim().to_string();
                let _ = state.sync_client.send_chat(&msg);
                state.watch_party_messages.push(("You".to_string(), msg));
                state.watch_party_chat_input.clear();
            }
        });
    } else {
        ui.label("Host or join a synchronized Watch Party room.");
        let token = state.player_prefs.telegram_token.clone();
        if accent_pill_button(ui, "Create Watch Party Room", resolved).clicked() {
            let file_id = snap
                .current_item
                .as_ref()
                .map(|m| m.media_id.clone())
                .unwrap_or_default();
            let net = Arc::clone(&state.net);
            let sync = Arc::clone(&state.sync_client);
            let tx = state.ev_tx.clone();
            let ctx_c = ui.ctx().clone();
            state.rt.spawn(async move {
                match net.create_sync_room(&token, &file_id).await {
                    Ok(room) => {
                        let _ = sync.connect(&room.room_id, &token).await;
                        let _ = tx.send(BackgroundEvent::SyncRoomJoined {
                            room_id: room.room_id,
                            host: room.host_username,
                            stream_url: None,
                            error: None,
                        });
                    }
                    Err(e) => {
                        let _ = tx.send(BackgroundEvent::SyncRoomJoined {
                            room_id: String::new(),
                            host: String::new(),
                            stream_url: None,
                            error: Some(e.to_string()),
                        });
                    }
                }
                ctx_c.request_repaint();
            });
        }

        ui.add_space(10.0);
        ui.label("Join Room ID:");
        ui.horizontal(|ui| {
            ui.text_edit_singleline(&mut state.watch_party_join_input);
            if tonal_pill_button(ui, "Join", false, resolved).clicked() && !state.watch_party_join_input.trim().is_empty() {
                let rid = state.watch_party_join_input.trim().to_string();
                let net = Arc::clone(&state.net);
                let sync = Arc::clone(&state.sync_client);
                let tx = state.ev_tx.clone();
                let token = state.player_prefs.telegram_token.clone();
                let ctx_c = ui.ctx().clone();
                state.rt.spawn(async move {
                    match net.join_sync_room(&rid, &token).await {
                        Ok(room) => {
                            let _ = sync.connect(&room.room_id, &token).await;
                            let _ = tx.send(BackgroundEvent::SyncRoomJoined {
                                room_id: room.room_id,
                                host: room.host_username,
                                stream_url: None,
                                error: None,
                            });
                        }
                        Err(e) => {
                            let _ = tx.send(BackgroundEvent::SyncRoomJoined {
                                room_id: rid,
                                host: String::new(),
                                stream_url: None,
                                error: Some(e.to_string()),
                            });
                        }
                    }
                    ctx_c.request_repaint();
                });
            }
        });
    }
}

fn render_stats_panel(
    ui: &mut egui::Ui,
    snap: &krypton_mpv::MpvSnapshot,
    resolved: &ResolvedThemeColors,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("Real-Time Pipeline").strong());
        ui.label(format!("Render Backend: {:?}", snap.render_backend));
        ui.label(format!("Video: {}x{} @ {:.2} fps", snap.video_width, snap.video_height, snap.fps));
        ui.label(format!(
            "Video Codec: {} ({} kbps)",
            snap.video_codec.as_deref().unwrap_or("unknown"),
            snap.video_bitrate / 1000
        ));
        ui.label(format!(
            "Audio Codec: {} ({} kbps)",
            snap.audio_codec.as_deref().unwrap_or("unknown"),
            snap.audio_bitrate / 1000
        ));
        ui.label(format!("HW Decoder: {}", snap.hwdec_active.as_deref().unwrap_or("none")));
        ui.label(format!("Demuxer Cache: {:.2}s", snap.demuxer_cache_sec));
        ui.label(format!("Dropped Frames: {}", snap.dropped_frames));
        ui.label(format!("Anime4K: {:?} ({:?})", snap.anime4k_mode, snap.anime4k_quality));
        ui.label(format!("HDR Mode: {:?}", snap.hdr_mode));
        if let Some(ref err) = snap.last_error {
            ui.add_space(6.0);
            ui.label(RichText::new(format!("Last Error: {err}")).color(Color32::from_rgb(248, 113, 113)));
        }
    });
    ui.add_space(8.0);
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("mpv Diagnostics Summary").strong());
        ui.monospace(&snap.diagnostics_summary);
    });
}

pub fn render_mini_player(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    gl_surface: &Arc<Mutex<GlVideoSurface>>,
    resolved: &ResolvedThemeColors,
) {
    let snap = state.mpv.snapshot();
    if snap.current_item.is_none() && !snap.is_playing {
        return;
    }
    if snap.is_playing && !snap.is_paused {
        ui.ctx().request_repaint_after(Duration::from_millis(250));
    }

    egui::Panel::bottom("krypton_mini_player_bar")
        .exact_size(74.0)
        .frame(
            egui::Frame::new()
                .fill(to_color32(resolved.surface_container_low, 244))
                .stroke(Stroke::new(1.0, to_color32(resolved.primary, 95)))
                .inner_margin(Margin::symmetric(16, 10)),
        )
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                let (thumb_rect, thumb_resp) = ui.allocate_exact_size(Vec2::new(92.0, 52.0), Sense::click());
                paint_video_canvas(ui, state, gl_surface, thumb_rect);
                if thumb_resp.clicked() {
                    state.is_player_open = true;
                    state.last_osd_activity = Instant::now();
                }

                ui.add_space(10.0);
                ui.vertical(|ui| {
                    let title = snap
                        .current_item
                        .as_ref()
                        .map(|m| m.title.as_str())
                        .unwrap_or("Playing Media");
                    ui.label(
                        RichText::new(title)
                            .strong()
                            .size(13.5)
                            .color(to_color32(resolved.on_surface, 255)),
                    );
                    ui.label(
                        RichText::new(format!(
                            "{} / {}",
                            format_duration_secs(snap.position_sec),
                            format_duration_secs(snap.duration_sec)
                        ))
                        .size(11.5)
                        .color(to_color32(resolved.on_surface_variant, 255)),
                    );
                });

                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if tonal_pill_button(ui, "Close", false, resolved).clicked() {
                        let _ = state.mpv.stop(true);
                        state.proxy.evict_other_streams(None);
                        record_breadcrumb("player", "Closed playback from mini player", Level::Info, None);
                    }
                    if accent_pill_button(ui, "Expand", resolved).clicked() {
                        state.is_player_open = true;
                        state.last_osd_activity = Instant::now();
                    }
                    if control_circle_btn(ui, ">|", 34.0, false, resolved).clicked() {
                        let _ = state.mpv.next();
                    }
                    let pp = if snap.is_paused { "Play" } else { "Pause" };
                    if control_circle_btn(ui, pp, 38.0, true, resolved).clicked() {
                        let _ = state.mpv.toggle_pause();
                    }
                    if control_circle_btn(ui, "|<", 34.0, false, resolved).clicked() {
                        let _ = state.mpv.prev();
                    }
                });
            });
        });
}
