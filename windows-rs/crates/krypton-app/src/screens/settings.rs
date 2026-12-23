use eframe::egui::{self, Align, CornerRadius, Layout, RichText, ScrollArea, Slider, Stroke, Vec2};
use krypton_core::telemetry::{
    capture_message, export_sanitized_dump_log, recent_diagnostic_events, record_breadcrumb,
    set_sentry_enabled, Level,
};
use krypton_core::themes::{
    decode_preference_value, encode_preference_value, export_theme_json, import_theme_json,
    MOCHI_PALETTES,
};
use krypton_core::{
    build_config, Anime4KMode, Anime4KQuality, HdrOutputMode, HdrToneMapProfile, HwDecoder,
    KeyChord, ResolvedThemeColors, ResumeMode, SeekbarStyle, ShortcutCatalog,
};

use crate::state::{KryptonAppState, SettingsSubTab};
use crate::theme_ui::{
    accent_pill_button, badge_chip, install_fonts, m3_card_frame, to_color32, tonal_pill_button,
};

pub fn render_settings_screen(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    ui.label(
        RichText::new("Settings & Diagnostics")
            .size(24.0)
            .strong()
            .color(to_color32(resolved.on_surface, 255)),
    );
    ui.add_space(8.0);

    ui.horizontal_wrapped(|ui| {
        for (tab, lbl) in [
            (SettingsSubTab::Appearance, "Appearance"),
            (SettingsSubTab::Playback, "Playback & Subtitles"),
            (SettingsSubTab::ShadersHdr, "Shaders & HDR"),
            (SettingsSubTab::Shortcuts, "Shortcuts (24)"),
            (SettingsSubTab::TelemetrySentry, "Sentry & Logs"),
            (SettingsSubTab::StorageAbout, "Storage & Updates"),
        ] {
            if tonal_pill_button(ui, lbl, state.settings_tab == tab, resolved).clicked() {
                state.settings_tab = tab;
                if tab == SettingsSubTab::TelemetrySentry && state.dump_report_preview.is_empty() {
                    state.refresh_dump_preview();
                }
            }
        }
    });

    ui.add_space(12.0);
    ScrollArea::vertical().show(ui, |ui| match state.settings_tab {
        SettingsSubTab::Appearance => render_appearance_tab(ui, state, resolved),
        SettingsSubTab::Playback => render_playback_tab(ui, state, resolved),
        SettingsSubTab::ShadersHdr => render_shaders_hdr_tab(ui, state, resolved),
        SettingsSubTab::Shortcuts => render_shortcuts_tab(ui, state, resolved),
        SettingsSubTab::TelemetrySentry => render_telemetry_tab(ui, state, resolved),
        SettingsSubTab::StorageAbout => render_storage_about_tab(ui, state, resolved),
    });
}

fn render_appearance_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("Mochi Theme Palettes (26 Presets)").size(16.0).strong());
        ui.add_space(6.0);
        let active_id = resolved.palette_id.clone();
        let cols = ((ui.available_width() / 168.0).floor() as usize).clamp(2, 6);
        egui::Grid::new("mochi_palettes_grid")
            .num_columns(cols)
            .spacing([8.0, 8.0])
            .show(ui, |ui| {
                for (i, p) in MOCHI_PALETTES.iter().enumerate() {
                    let is_active = p.id == active_id;
                    let stroke = if is_active {
                        Stroke::new(2.0, to_color32(p.primary, 255))
                    } else {
                        Stroke::new(1.0, to_color32(resolved.outline, 80))
                    };
                    let card_resp = egui::Frame::new()
                        .fill(to_color32(resolved.surface_container_high, 230))
                        .stroke(stroke)
                        .corner_radius(CornerRadius::same(14))
                        .inner_margin(8.0)
                        .show(ui, |ui| {
                            ui.set_min_size(Vec2::new(146.0, 44.0));
                            ui.horizontal(|ui| {
                                let (swatch_rect, _) = ui.allocate_exact_size(Vec2::splat(20.0), egui::Sense::hover());
                                ui.painter().circle_filled(swatch_rect.center(), 9.5, to_color32(p.primary, 255));
                                ui.add(
                                    egui::Label::new(
                                        RichText::new(p.name)
                                            .size(12.0)
                                            .strong()
                                            .color(if is_active {
                                                to_color32(p.primary, 255)
                                            } else {
                                                to_color32(resolved.on_surface, 255)
                                            }),
                                    )
                                    .truncate(),
                                );
                            });
                        })
                        .response
                        .interact(egui::Sense::click());
                    if card_resp.clicked() {
                        let id_s = p.id.to_string();
                        if let Ok(updated) = state.store.update_app_preferences(|ap| {
                            ap.custom_theme_value = id_s;
                        }) {
                            state.app_prefs = updated;
                        }
                    }
                    if (i + 1) % cols == 0 {
                        ui.end_row();
                    }
                }
            });
    });

    ui.add_space(10.0);
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("Surface & Typography").size(16.0).strong());
        let mut pure_black = state.app_prefs.pure_black;
        let mut high_contrast = state.app_prefs.use_high_contrast_dark_theme;
        let mut sys_font = state.app_prefs.use_system_font;
        let mut disable_blur = state.app_prefs.disable_blur;

        let changed_pb = ui.checkbox(&mut pure_black, "Pure Black AMOLED surface").changed();
        let changed_hc = ui.checkbox(&mut high_contrast, "High Contrast accents & strokes").changed();
        let changed_sf = ui.checkbox(&mut sys_font, "Use Windows system font instead of bundled Inter").changed();
        let changed_bl = ui.checkbox(&mut disable_blur, "Reduce translucent surface effects").changed();

        if changed_pb || changed_hc || changed_sf || changed_bl {
            if let Ok(updated) = state.store.update_app_preferences(|ap| {
                ap.pure_black = pure_black;
                ap.use_high_contrast_dark_theme = high_contrast;
                ap.use_system_font = sys_font;
                ap.disable_blur = disable_blur;
            }) {
                state.app_prefs = updated;
            }
            if changed_sf {
                install_fonts(ui.ctx(), sys_font);
            }
        }

        ui.add_space(6.0);
        ui.label("Seekbar Visual Style:");
        let current_sb = state.app_prefs.seekbar_style();
        ui.horizontal_wrapped(|ui| {
            for (style, lbl) in [
                (SeekbarStyle::Standard, "Standard"),
                (SeekbarStyle::Wavy, "Wavy"),
                (SeekbarStyle::Thick, "Thick Pill"),
                (SeekbarStyle::Simple, "Slim"),
            ] {
                if tonal_pill_button(ui, lbl, current_sb == style, resolved).clicked() {
                    if let Ok(updated) = state.store.update_app_preferences(|ap| {
                        ap.set_seekbar_style(style);
                    }) {
                        state.app_prefs = updated;
                    }
                }
            }
        });
    });

    ui.add_space(10.0);
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("Custom Theme JSON Import / Export").size(16.0).strong());
        ui.add(
            egui::TextEdit::multiline(&mut state.theme_import_json)
                .desired_rows(4)
                .desired_width(f32::INFINITY)
                .hint_text("Paste ThemeExportV1 JSON or click Export Current..."),
        );
        ui.horizontal(|ui| {
            if tonal_pill_button(ui, "Export Current Theme JSON", false, resolved).clicked() {
                let pal = decode_preference_value(&state.app_prefs.custom_theme_value)
                    .or_else(|| krypton_core::find_palette_by_id(&state.app_prefs.custom_theme_value))
                    .unwrap_or_else(|| MOCHI_PALETTES[0].to_owned_palette());
                if let Ok(json) = export_theme_json(&pal) {
                    state.theme_import_json = json;
                }
            }
            if accent_pill_button(ui, "Apply Imported Theme JSON", resolved).clicked() {
                match import_theme_json(&state.theme_import_json)
                    .and_then(|pal| encode_preference_value(&pal))
                {
                    Ok(encoded) => {
                        if let Ok(updated) = state.store.update_app_preferences(|ap| {
                            ap.custom_theme_value = encoded;
                        }) {
                            state.app_prefs = updated;
                            state.push_toast("Custom theme imported and activated");
                        }
                    }
                    Err(e) => state.push_toast(format!("Invalid theme JSON: {e}")),
                }
            }
        });
    });
}

fn render_playback_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("Hardware Decoder & Audio Pipeline").size(16.0).strong());
        ui.horizontal_wrapped(|ui| {
            for hw in [
                HwDecoder::Auto,
                HwDecoder::D3d11va,
                HwDecoder::Dxva2,
                HwDecoder::Nvdec,
                HwDecoder::Vulkan,
                HwDecoder::Software,
            ] {
                if tonal_pill_button(
                    ui,
                    hw.display_name(),
                    state.player_prefs.hw_decoder == hw,
                    resolved,
                )
                .clicked()
                {
                    if let Ok(updated) = state.store.update_player_preferences(|p| {
                        p.hw_decoder = hw;
                    }) {
                        state.player_prefs = updated.clone();
                        state.mpv.update_preferences(&updated);
                    }
                }
            }
        });

        ui.add_space(8.0);
        let mut resume = state.player_prefs.resume == ResumeMode::Yes;
        let mut autoplay = state.player_prefs.autoplay;
        let mut skip_silence = state.player_prefs.skip_silence;
        let mut boost = state.player_prefs.enable_volume_boost;
        let mut sub_size = state.player_prefs.subtitle_text_size;
        let mut sub_bold = state.player_prefs.subtitle_text_bold;
        let mut sub_bg = state.player_prefs.subtitle_background;
        let mut seek_inc = state.player_prefs.seek_increment;

        let mut dirty = false;
        dirty |= ui.checkbox(&mut resume, "Resume playback from last saved position").changed();
        dirty |= ui.checkbox(&mut autoplay, "Autoplay next item in folder / playlist").changed();
        dirty |= ui.checkbox(&mut skip_silence, "Skip silence filter by default").changed();
        dirty |= ui.checkbox(&mut boost, "Allow volume boost up to 150%").changed();
        dirty |= ui.add(Slider::new(&mut seek_inc, 3..=60).text("Seek step (seconds)")).changed();
        dirty |= ui.add(Slider::new(&mut sub_size, 12..=52).text("Subtitle font size")).changed();
        dirty |= ui.checkbox(&mut sub_bold, "Bold subtitles").changed();
        dirty |= ui.checkbox(&mut sub_bg, "Draw subtitle background box").changed();

        if dirty {
            if let Ok(updated) = state.store.update_player_preferences(|p| {
                p.resume = if resume { ResumeMode::Yes } else { ResumeMode::No };
                p.autoplay = autoplay;
                p.skip_silence = skip_silence;
                p.enable_volume_boost = boost;
                p.subtitle_text_size = sub_size;
                p.subtitle_text_bold = sub_bold;
                p.subtitle_background = sub_bg;
                p.seek_increment = seek_inc;
            }) {
                state.player_prefs = updated.clone();
                state.mpv.update_preferences(&updated);
            }
        }
    });
}

fn render_shaders_hdr_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("Default Anime4K & ArtCNN Shaders (OpenGL Zero-Copy)").size(16.0).strong());
        ui.horizontal_wrapped(|ui| {
            for mode in Anime4KMode::ALL {
                if tonal_pill_button(
                    ui,
                    mode.display_name(),
                    state.player_prefs.anime4k_mode == *mode,
                    resolved,
                )
                .clicked()
                {
                    if let Ok(updated) = state.store.update_player_preferences(|p| {
                        p.anime4k_mode = *mode;
                    }) {
                        state.player_prefs = updated.clone();
                        state.mpv.update_preferences(&updated);
                    }
                }
            }
        });

        ui.add_space(6.0);
        ui.horizontal(|ui| {
            ui.label("Preset Tier:");
            for q in [Anime4KQuality::Fast, Anime4KQuality::Balanced, Anime4KQuality::High] {
                if tonal_pill_button(
                    ui,
                    q.display_name(),
                    state.player_prefs.anime4k_quality == q,
                    resolved,
                )
                .clicked()
                {
                    if let Ok(updated) = state.store.update_player_preferences(|p| {
                        p.anime4k_quality = q;
                    }) {
                        state.player_prefs = updated.clone();
                        state.mpv.update_preferences(&updated);
                    }
                }
            }
        });

        ui.add_space(12.0);
        ui.label(RichText::new("HDR Display Output & Tone Mapping").size(16.0).strong());
        ui.horizontal_wrapped(|ui| {
            for hm in [
                HdrOutputMode::Off,
                HdrOutputMode::Linear,
                HdrOutputMode::Pq,
                HdrOutputMode::Hlg,
                HdrOutputMode::Bt2020,
            ] {
                if tonal_pill_button(
                    ui,
                    hm.display_name(),
                    state.player_prefs.hdr_output_mode == hm,
                    resolved,
                )
                .clicked()
                {
                    if let Ok(updated) = state.store.update_player_preferences(|p| {
                        p.hdr_output_mode = hm;
                    }) {
                        state.player_prefs = updated.clone();
                        state.mpv.update_preferences(&updated);
                    }
                }
            }
        });
        ui.horizontal_wrapped(|ui| {
            for (tp, lbl) in [
                (HdrToneMapProfile::Off, "Tone Map: Auto"),
                (HdrToneMapProfile::Bt2390, "BT.2390"),
                (HdrToneMapProfile::Bt2446a, "BT.2446A"),
                (HdrToneMapProfile::St2094_10, "ST.2094-10"),
                (HdrToneMapProfile::Reinhard, "Reinhard"),
            ] {
                if tonal_pill_button(
                    ui,
                    lbl,
                    state.player_prefs.hdr_tone_map_profile == tp,
                    resolved,
                )
                .clicked()
                {
                    if let Ok(updated) = state.store.update_player_preferences(|p| {
                        p.hdr_tone_map_profile = tp;
                    }) {
                        state.player_prefs = updated.clone();
                        state.mpv.update_preferences(&updated);
                    }
                }
            }
        });
    });
}

fn render_shortcuts_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    // Capture key chord if currently rebinding an action
    if let Some(target_action) = state.rebinding_action {
        if let Some(captured) = capture_egui_chord(ui.ctx()) {
            if captured.key == "Escape" && !captured.ctrl && !captured.alt && !captured.shift {
                state.rebinding_action = None;
            } else {
                let candidate = captured.format();
                if let Some(conflict) = ShortcutCatalog::find_conflict(
                    target_action,
                    &candidate,
                    &state.lib_state.custom_shortcuts,
                ) {
                    state.push_toast(format!(
                        "`{candidate}` already bound to {}",
                        ShortcutCatalog::spec(conflict).label
                    ));
                } else {
                    let _ = state.store.set_shortcut(target_action.id(), &candidate);
                    state.lib_state = state.store.library_state();
                    state.rebinding_action = None;
                    state.push_toast(format!(
                        "Bound {} -> `{candidate}`",
                        ShortcutCatalog::spec(target_action).label
                    ));
                }
            }
        }
    }

    m3_card_frame(resolved).show(ui, |ui| {
        ui.horizontal(|ui| {
            ui.label(RichText::new("Customizable Keyboard Shortcuts").size(16.0).strong());
            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                if tonal_pill_button(ui, "Reset All Defaults", false, resolved).clicked() {
                    let _ = state.store.reset_all_shortcuts();
                    state.lib_state = state.store.library_state();
                    state.rebinding_action = None;
                }
            });
        });
        ui.add_space(8.0);

        for spec in ShortcutCatalog::entries() {
            let current_key = ShortcutCatalog::key_for(spec.action, &state.lib_state.custom_shortcuts);
            let is_waiting = state.rebinding_action == Some(spec.action);
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(RichText::new(spec.label).strong());
                    ui.label(
                        RichText::new(spec.description)
                            .size(11.5)
                            .color(to_color32(resolved.on_surface_variant, 255)),
                    );
                });
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    let btn_lbl = if is_waiting {
                        "Press new key (Esc cancels)...".to_string()
                    } else {
                        current_key
                    };
                    if tonal_pill_button(ui, &btn_lbl, is_waiting, resolved).clicked() {
                        state.rebinding_action = if is_waiting { None } else { Some(spec.action) };
                    }
                    if state.lib_state.custom_shortcuts.contains_key(spec.id)
                        && tonal_pill_button(ui, "Default", false, resolved).clicked()
                    {
                        let _ = state.store.set_shortcut(spec.id, "");
                        state.lib_state = state.store.library_state();
                    }
                });
            });
            ui.separator();
        }
    });
}

fn render_telemetry_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        ui.horizontal(|ui| {
            ui.label(RichText::new("Sentry.io Crash Reporting & PII Scrubber").size(16.0).strong());
            badge_chip(
                ui,
                if state._telemetry.dsn_configured {
                    "DSN Active"
                } else {
                    "Local Only (No DSN)"
                },
                to_color32(resolved.primary, 255),
                to_color32(resolved.primary, 34),
            );
        });
        ui.add_space(6.0);

        let mut sentry_on = state.app_prefs.sentry_enabled;
        if ui
            .checkbox(
                &mut sentry_on,
                "Send anonymized crash traces, native SEH faults, and breadcrumbs to Sentry.io",
            )
            .changed()
        {
            set_sentry_enabled(sentry_on);
            if let Ok(updated) = state.store.update_app_preferences(|ap| {
                ap.sentry_enabled = sentry_on;
                ap.crash_consent_prompted = true;
            }) {
                state.app_prefs = updated;
            }
        }
        ui.label(
            RichText::new("PII Scrubber automatically strips Windows usernames, bot tokens, auth headers, and emails before storage or upload.")
                .size(12.0)
                .color(to_color32(resolved.on_surface_variant, 255)),
        );
        ui.add_space(8.0);
        ui.horizontal(|ui| {
            if accent_pill_button(ui, "Export Sanitized Dump Log", resolved).clicked() {
                let snap = state.mpv.snapshot();
                match export_sanitized_dump_log(
                    &state.paths,
                    Some(&snap.diagnostics_summary),
                    Some(&state.td_summary_lines()),
                ) {
                    Ok(p) => {
                        state.refresh_dump_preview();
                        let _ = open::that(&state.paths.logs);
                        state.push_toast(format!("Exported: {}", p.display()));
                    }
                    Err(e) => state.push_toast(format!("Export failed: {e}")),
                }
            }
            if tonal_pill_button(ui, "Refresh Preview", false, resolved).clicked() {
                state.refresh_dump_preview();
            }
            if tonal_pill_button(ui, "Send Test Event", false, resolved).clicked() {
                record_breadcrumb("settings", "User triggered Sentry test breadcrumb", Level::Info, None);
                capture_message("Krypton Player Windows diagnostic test event", Level::Info);
                state.push_toast("Sent sanitized diagnostic test event");
            }
        });
    });

    ui.add_space(10.0);
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("Recent Ring-Buffer Events").size(15.0).strong());
        let events = recent_diagnostic_events();
        for ev in events.iter().rev().take(20) {
            ui.monospace(format!("[{}] [{}/{}] {}", ev.timestamp, ev.level, ev.category, ev.message));
        }
    });

    if !state.dump_report_preview.is_empty() {
        ui.add_space(10.0);
        m3_card_frame(resolved).show(ui, |ui| {
            ui.label(RichText::new("Sanitized Dump Report Preview").size(15.0).strong());
            ui.monospace(&state.dump_report_preview);
        });
    }
}

fn render_storage_about_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(
            RichText::new(format!(
                "Krypton Player Desktop (Rust Native) v{} ({})",
                build_config::APP_VERSION_NAME,
                build_config::APP_VERSION_CODE
            ))
            .size(16.0)
            .strong(),
        );
        ui.label(format!(
            "Channel: {} | Data Root: {}",
            if cfg!(feature = "store-msix") {
                "Microsoft Store MSIX (self-update disabled)"
            } else {
                "Windows Desktop Setup / Portable"
            },
            state.paths.root.display()
        ));
        ui.add_space(8.0);
        ui.horizontal_wrapped(|ui| {
            if tonal_pill_button(ui, "Open Data Folder", false, resolved).clicked() {
                let _ = open::that(&state.paths.root);
            }
            if tonal_pill_button(ui, "Open Logs Folder", false, resolved).clicked() {
                let _ = open::that(&state.paths.logs);
            }
            if tonal_pill_button(ui, "Clear Image Texture Cache", false, resolved).clicked() {
                state.textures.clear();
                state.push_toast("Cleared decoded image texture cache");
            }
        });
    });

    if build_config::ENABLE_SELF_UPDATE {
        ui.add_space(10.0);
        m3_card_frame(resolved).show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.label(RichText::new("Updates (GitHub Releases)").size(16.0).strong());
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    let lbl = if state.update_checking {
                        "Checking..."
                    } else {
                        "Check for Updates"
                    };
                    if accent_pill_button(ui, lbl, resolved).clicked() {
                        state.trigger_update_check(ui.ctx().clone());
                    }
                });
            });
            if let Some(ref st) = state.update_status {
                ui.label(st);
            }
            if let Some(ref rel) = state.latest_release {
                ui.add_space(6.0);
                ui.label(
                    RichText::new(format!(
                        "Latest Tag: {} ({}) — Update Available: {}",
                        rel.tag_name, rel.release_date, rel.is_update_available
                    ))
                    .strong(),
                );
                if cfg!(windows) {
                    if let Some(ref url) = rel.windows_download_url {
                        if accent_pill_button(ui, "Download Latest Windows Installer", resolved).clicked() {
                            let _ = open::that(url);
                        }
                    } else if !rel.release_url.is_empty() {
                        if tonal_pill_button(ui, "Open Release Page", false, resolved).clicked() {
                            let _ = open::that(&rel.release_url);
                        }
                    }
                } else if !rel.release_url.is_empty() {
                    if accent_pill_button(ui, "Open Latest Release Page", resolved).clicked() {
                        let _ = open::that(&rel.release_url);
                    }
                }
                ui.add_space(6.0);
                ui.label(&rel.cleaned_changelog);
            }
        });
    }
}

fn capture_egui_chord(ctx: &egui::Context) -> Option<KeyChord> {
    ctx.input(|i| {
        for ev in &i.events {
            if let egui::Event::Key {
                key,
                pressed: true,
                modifiers,
                ..
            } = ev
            {
                let key_name = crate::theme_ui::key_name_from_egui(*key);
                return Some(KeyChord {
                    ctrl: modifiers.ctrl || modifiers.command,
                    shift: modifiers.shift,
                    alt: modifiers.alt,
                    meta: modifiers.mac_cmd,
                    key: key_name.to_string(),
                });
            }
        }
        None
    })
}
