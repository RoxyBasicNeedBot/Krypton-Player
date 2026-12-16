use eframe::egui::{self, Align, CornerRadius, Id, Layout, RichText, ScrollArea, Vec2};
use krypton_core::scanner::pretty_media_title;
use krypton_core::{MediaLayoutMode, MediaViewMode, ResolvedThemeColors, SortBy, SortOrder};
use rfd::FileDialog;

use crate::state::{HomeSubView, KryptonAppState};
use crate::theme_ui::{
    accent_pill_button, badge_chip, format_duration_ms, m3_card_frame, to_color32,
    tonal_pill_button,
};

pub fn render_home_screen(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    ui.horizontal(|ui| {
        ui.vertical(|ui| {
            ui.label(
                RichText::new("Media Library")
                    .size(24.0)
                    .strong()
                    .color(to_color32(resolved.on_surface, 255)),
            );
            ui.label(
                RichText::new(format!(
                    "{} media files across {} folders",
                    state.scan_result.items.len(),
                    state.scan_result.folders.len()
                ))
                .size(12.5)
                .color(to_color32(resolved.on_surface_variant, 255)),
            );
        });

        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            if accent_pill_button(ui, "Open Files...", resolved).clicked() {
                if let Some(files) = FileDialog::new()
                    .add_filter(
                        "Media & Subtitles",
                        &[
                            "mp4", "mkv", "webm", "mov", "avi", "flv", "m4v", "ts", "wmv",
                            "mp3", "flac", "m4a", "aac", "opus", "wav", "srt", "ass", "vtt",
                        ],
                    )
                    .pick_files()
                {
                    let paths: Vec<String> = files
                        .into_iter()
                        .map(|p| p.to_string_lossy().to_string())
                        .collect();
                    state.open_local_paths(&paths);
                }
            }

            if tonal_pill_button(ui, "Open URL", false, resolved).clicked() {
                state.stream_url_modal = true;
            }

            if tonal_pill_button(ui, "Add Folder...", false, resolved).clicked() {
                if let Some(folder) = FileDialog::new().pick_folder() {
                    let s = folder.to_string_lossy().to_string();
                    let _ = state.store.add_custom_folder(&s);
                    state.lib_state = state.store.library_state();
                    state.trigger_library_scan(ui.ctx().clone());
                }
            }

            let rescan_lbl = if state.scanning_library {
                "Scanning..."
            } else {
                "Rescan"
            };
            if tonal_pill_button(ui, rescan_lbl, state.scanning_library, resolved).clicked() {
                state.trigger_library_scan(ui.ctx().clone());
            }
        });
    });

    ui.add_space(10.0);

    // View mode & Sort controls
    ui.horizontal_wrapped(|ui| {
        if tonal_pill_button(
            ui,
            "Folders",
            state.app_prefs.media_view_mode == MediaViewMode::Folders,
            resolved,
        )
        .clicked()
        {
            if let Ok(updated) = state.store.update_app_preferences(|p| {
                p.media_view_mode = MediaViewMode::Folders;
            }) {
                state.app_prefs = updated;
            }
            state.home_sub = HomeSubView::Library;
        }
        if tonal_pill_button(
            ui,
            "All Media",
            state.app_prefs.media_view_mode == MediaViewMode::Videos,
            resolved,
        )
        .clicked()
        {
            if let Ok(updated) = state.store.update_app_preferences(|p| {
                p.media_view_mode = MediaViewMode::Videos;
            }) {
                state.app_prefs = updated;
            }
            state.home_sub = HomeSubView::Library;
        }

        ui.separator();

        let layout_lbl = match state.app_prefs.media_layout_mode {
            MediaLayoutMode::Grid => "Layout: Grid",
            MediaLayoutMode::List => "Layout: List",
        };
        if tonal_pill_button(ui, layout_lbl, false, resolved).clicked() {
            if let Ok(updated) = state.store.update_app_preferences(|p| {
                p.media_layout_mode = match p.media_layout_mode {
                    MediaLayoutMode::Grid => MediaLayoutMode::List,
                    MediaLayoutMode::List => MediaLayoutMode::Grid,
                };
            }) {
                state.app_prefs = updated;
            }
        }

        for (sb, lbl) in [
            (SortBy::Title, "Name"),
            (SortBy::Date, "Date"),
            (SortBy::Size, "Size"),
        ] {
            let active = state.app_prefs.sort_by == sb;
            if tonal_pill_button(ui, lbl, active, resolved).clicked() {
                if let Ok(updated) = state.store.update_app_preferences(|p| {
                    if p.sort_by == sb {
                        p.sort_order = match p.sort_order {
                            SortOrder::Ascending => SortOrder::Descending,
                            SortOrder::Descending => SortOrder::Ascending,
                        };
                    } else {
                        p.sort_by = sb;
                        p.sort_order = SortOrder::Ascending;
                    }
                }) {
                    state.app_prefs = updated;
                }
                state.trigger_library_scan(ui.ctx().clone());
            }
        }

        // Custom folder chips
        let folders = state.lib_state.custom_folders.clone();
        for cf in folders {
            let name = std::path::Path::new(&cf)
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or(&cf);
            if tonal_pill_button(ui, &format!("Folder: {name} ×"), false, resolved).clicked() {
                let _ = state.store.remove_custom_folder(&cf);
                state.lib_state = state.store.library_state();
                state.trigger_library_scan(ui.ctx().clone());
            }
        }
    });

    ui.add_space(12.0);

    ScrollArea::vertical().show(ui, |ui| {
        // Continue Watching MRU section
        if !state.lib_state.watch_history_recent.is_empty() && state.home_sub == HomeSubView::Library {
            ui.label(
                RichText::new("Continue Watching")
                    .size(16.0)
                    .strong()
                    .color(to_color32(resolved.on_surface, 255)),
            );
            ui.add_space(6.0);
            ScrollArea::horizontal().id_salt("continue_watching_rail").show(ui, |ui| {
                ui.horizontal(|ui| {
                    let recent: Vec<(String, i64)> = state
                        .lib_state
                        .watch_history_recent
                        .iter()
                        .take(12)
                        .cloned()
                        .collect();
                    for (path_key, pos_ms) in recent {
                        let p = std::path::Path::new(&path_key);
                        let label = p
                            .file_stem()
                            .and_then(|s| s.to_str())
                            .map(pretty_media_title)
                            .unwrap_or_else(|| path_key.clone());
                        m3_card_frame(resolved).show(ui, |ui| {
                            ui.set_min_size(Vec2::new(210.0, 74.0));
                            ui.vertical(|ui| {
                                ui.add(
                                    egui::Label::new(
                                        RichText::new(&label)
                                            .strong()
                                            .size(13.0)
                                            .color(to_color32(resolved.on_surface, 255)),
                                    )
                                    .truncate(),
                                );
                                ui.label(
                                    RichText::new(format!("Resume @ {}", format_duration_ms(pos_ms)))
                                        .size(11.5)
                                        .color(to_color32(resolved.primary, 240)),
                                );
                                if tonal_pill_button(ui, "Resume", true, resolved).clicked() {
                                    if path_key.starts_with("http://") || path_key.starts_with("https://") {
                                        state.play_stream_url(&path_key, &label);
                                    } else {
                                        state.open_local_paths(&[path_key]);
                                    }
                                }
                            });
                        });
                    }
                });
            });
            ui.add_space(14.0);
        }

        match state.home_sub {
            HomeSubView::Folder(idx) => {
                if let Some(folder) = state.scan_result.folders.get(idx).cloned() {
                    ui.horizontal(|ui| {
                        if tonal_pill_button(ui, "← All Folders", false, resolved).clicked() {
                            state.home_sub = HomeSubView::Library;
                        }
                        ui.label(
                            RichText::new(&folder.name)
                                .size(18.0)
                                .strong()
                                .color(to_color32(resolved.on_surface, 255)),
                        );
                        badge_chip(
                            ui,
                            &format!("{} files • {}", folder.items.len(), folder.formatted_size),
                            to_color32(resolved.primary, 255),
                            to_color32(resolved.primary, 32),
                        );
                    });
                    ui.add_space(10.0);
                    render_media_items(ui, &folder.items, state, resolved);
                } else {
                    state.home_sub = HomeSubView::Library;
                }
            }
            HomeSubView::Library => {
                if state.app_prefs.media_view_mode == MediaViewMode::Folders {
                    let folders = state.scan_result.folders.clone();
                    if folders.is_empty() {
                        empty_library_card(ui, state, resolved);
                    } else {
                        let cols = ((ui.available_width() / 240.0).floor() as usize).clamp(1, 5);
                        egui::Grid::new("folders_grid")
                            .num_columns(cols)
                            .spacing([12.0, 12.0])
                            .show(ui, |ui| {
                                for (idx, folder) in folders.iter().enumerate() {
                                    m3_card_frame(resolved).show(ui, |ui| {
                                        ui.set_min_size(Vec2::new(210.0, 96.0));
                                        ui.vertical(|ui| {
                                            ui.add(
                                                egui::Label::new(
                                                    RichText::new(&folder.name)
                                                        .strong()
                                                        .size(14.5)
                                                        .color(to_color32(resolved.on_surface, 255)),
                                                )
                                                .truncate(),
                                            );
                                            ui.label(
                                                RichText::new(format!(
                                                    "{} items • {}",
                                                    folder.items.len(),
                                                    folder.formatted_size
                                                ))
                                                .size(12.0)
                                                .color(to_color32(resolved.on_surface_variant, 255)),
                                            );
                                            ui.add_space(6.0);
                                            ui.horizontal(|ui| {
                                                if accent_pill_button(ui, "Open", resolved).clicked() {
                                                    state.home_sub = HomeSubView::Folder(idx);
                                                }
                                                if tonal_pill_button(ui, "Play All", false, resolved).clicked() {
                                                    state.play_scanned_items(&folder.items, 0);
                                                }
                                            });
                                        });
                                    });
                                    if (idx + 1) % cols == 0 {
                                        ui.end_row();
                                    }
                                }
                            });
                    }
                } else {
                    let items = state.scan_result.items.clone();
                    if items.is_empty() {
                        empty_library_card(ui, state, resolved);
                    } else {
                        render_media_items(ui, &items, state, resolved);
                    }
                }
            }
        }
    });

    if state.stream_url_modal {
        egui::Modal::new(Id::unique("open_stream_url_modal")).show(ui.ctx(), |ui| {
            ui.set_min_width(420.0);
            ui.label(RichText::new("Play Network Stream (HTTP / HLS / DASH)").size(16.0).strong());
            ui.add_space(8.0);
            ui.label("Stream URL:");
            ui.text_edit_singleline(&mut state.stream_url_input);
            ui.add_space(6.0);
            ui.label("Display Title (optional):");
            ui.text_edit_singleline(&mut state.stream_title_input);
            ui.add_space(10.0);
            ui.horizontal(|ui| {
                if accent_pill_button(ui, "Stream Now", resolved).clicked() {
                    let url = state.stream_url_input.clone();
                    let title = if state.stream_title_input.trim().is_empty() {
                        "Network Stream".to_string()
                    } else {
                        state.stream_title_input.clone()
                    };
                    state.play_stream_url(&url, &title);
                    state.stream_url_modal = false;
                }
                if tonal_pill_button(ui, "Cancel", false, resolved).clicked() {
                    state.stream_url_modal = false;
                }
            });
        });
    }
}

fn render_media_items(
    ui: &mut egui::Ui,
    items: &[krypton_core::ScannedMediaItem],
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    let is_grid = state.app_prefs.media_layout_mode == MediaLayoutMode::Grid;
    if is_grid {
        let cols = ((ui.available_width() / 245.0).floor() as usize).clamp(1, 5);
        egui::Grid::new("media_items_grid")
            .num_columns(cols)
            .spacing([12.0, 12.0])
            .show(ui, |ui| {
                for (i, it) in items.iter().enumerate() {
                    render_single_media_card(ui, it, i, items, state, resolved, Some(220.0));
                    if (i + 1) % cols == 0 {
                        ui.end_row();
                    }
                }
            });
    } else {
        for (i, it) in items.iter().enumerate() {
            render_single_media_card(ui, it, i, items, state, resolved, None);
            ui.add_space(6.0);
        }
    }
}

fn render_single_media_card(
    ui: &mut egui::Ui,
    it: &krypton_core::ScannedMediaItem,
    index: usize,
    playlist: &[krypton_core::ScannedMediaItem],
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
    fixed_width: Option<f32>,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        if let Some(w) = fixed_width {
            ui.set_min_width(w);
            ui.set_max_width(w);
        }
        ui.horizontal(|ui| {
            if let Some(ref art) = it.artwork_path {
                let art_str = art.to_string_lossy().to_string();
                let _ = super::paint_remote_image(
                    ui,
                    &art_str,
                    Vec2::new(72.0, 48.0),
                    10,
                    "",
                    state,
                    resolved,
                );
            } else {
                let (r, _) = ui.allocate_exact_size(Vec2::new(72.0, 48.0), egui::Sense::hover());
                ui.painter().rect_filled(
                    r,
                    CornerRadius::same(10),
                    to_color32(resolved.surface_container_high, 255),
                );
                ui.painter().text(
                    r.center(),
                    egui::Align2::CENTER_CENTER,
                    it.extension.to_ascii_uppercase(),
                    egui::FontId::proportional(11.0),
                    to_color32(resolved.primary, 230),
                );
            }

            ui.vertical(|ui| {
                ui.add(
                    egui::Label::new(
                        RichText::new(&it.display_name)
                            .strong()
                            .size(13.5)
                            .color(to_color32(resolved.on_surface, 255)),
                    )
                    .truncate(),
                );
                let mut meta = format!("{} • {}", it.extension.to_ascii_uppercase(), it.formatted_size);
                if it.playback_position_ms > 0 {
                    meta.push_str(&format!(" • @{}", format_duration_ms(it.playback_position_ms)));
                }
                if !it.companion_subtitles.is_empty() {
                    meta.push_str(&format!(" • {} sub", it.companion_subtitles.len()));
                }
                ui.label(
                    RichText::new(meta)
                        .size(11.5)
                        .color(to_color32(resolved.on_surface_variant, 255)),
                );
            });

            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                if accent_pill_button(ui, "Play", resolved).clicked() {
                    state.play_scanned_items(playlist, index);
                }
            });
        });
    });
}

fn empty_library_card(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        ui.vertical_centered(|ui| {
            ui.add_space(16.0);
            ui.label(RichText::new("No local media files found in standard folders.").size(15.0).strong());
            ui.label(
                RichText::new("Drop any video/audio file anywhere onto Krypton Player, or add your media folders.")
                    .size(12.5)
                    .color(to_color32(resolved.on_surface_variant, 255)),
            );
            ui.add_space(10.0);
            if accent_pill_button(ui, "Choose Folder...", resolved).clicked() {
                if let Some(folder) = FileDialog::new().pick_folder() {
                    let _ = state.store.add_custom_folder(&folder.to_string_lossy());
                    state.lib_state = state.store.library_state();
                    state.trigger_library_scan(ui.ctx().clone());
                }
            }
            ui.add_space(16.0);
        });
    });
}
