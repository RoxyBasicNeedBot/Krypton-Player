use std::sync::Arc;

use eframe::egui::{self, Align, Color32, Layout, RichText, ScrollArea, Vec2};
use krypton_core::ResolvedThemeColors;
use krypton_net::TmdbSearchResult;

use crate::screens::paint_remote_image;
use crate::state::{BackgroundEvent, ExploreDetailTarget, KryptonAppState};
use crate::theme_ui::{
    accent_pill_button, badge_chip, m3_card_frame, to_color32, tonal_pill_button,
};

pub fn render_search_screen(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    ui.label(
        RichText::new("Unified Search")
            .size(24.0)
            .strong()
            .color(to_color32(resolved.on_surface, 255)),
    );
    ui.label(
        RichText::new("Search local media library, TMDB catalog, and Telegram Cloud together.")
            .size(12.5)
            .color(to_color32(resolved.on_surface_variant, 255)),
    );
    ui.add_space(10.0);

    let mut trigger_submit = false;
    ui.horizontal(|ui| {
        let te = ui.add(
            egui::TextEdit::singleline(&mut state.search_input)
                .desired_width((ui.available_width() - 120.0).max(200.0))
                .hint_text("Search movies, series, files, or Telegram cloud..."),
        );
        if te.lost_focus() && ui.input(|i| i.key_pressed(egui::Key::Enter)) {
            trigger_submit = true;
        }
        if accent_pill_button(ui, "Search TMDB", resolved).clicked() {
            trigger_submit = true;
        }
    });

    if trigger_submit {
        trigger_unified_search(state, ui.ctx().clone());
    }

    // Recent search history pills
    if !state.search_history.queries.is_empty() {
        ui.add_space(6.0);
        ui.horizontal_wrapped(|ui| {
            ui.label(
                RichText::new("Recent:")
                    .size(12.0)
                    .color(to_color32(resolved.on_surface_variant, 255)),
            );
            let hist = state.search_history.queries.clone();
            for q in hist {
                if tonal_pill_button(ui, &q, false, resolved).clicked() {
                    state.search_input = q;
                    trigger_unified_search(state, ui.ctx().clone());
                }
            }
            if tonal_pill_button(ui, "Clear", false, resolved).clicked() {
                if let Ok(sh) = state.store.clear_search_history() {
                    state.search_history = sh;
                }
            }
        });
    }

    ui.add_space(12.0);
    let q_lower = state.search_input.trim().to_ascii_lowercase();

    ScrollArea::vertical().show(ui, |ui| {
        // Local Media Matches
        if !q_lower.is_empty() {
            let local_matches: Vec<_> = state
                .scan_result
                .items
                .iter()
                .filter(|it| {
                    it.display_name.to_ascii_lowercase().contains(&q_lower)
                        || it.name_with_extension.to_ascii_lowercase().contains(&q_lower)
                })
                .take(15)
                .cloned()
                .collect();

            if !local_matches.is_empty() {
                ui.label(RichText::new("Local Library Matches").size(16.5).strong());
                ui.add_space(4.0);
                for (i, item) in local_matches.iter().enumerate() {
                    m3_card_frame(resolved).show(ui, |ui| {
                        ui.horizontal(|ui| {
                            ui.label(RichText::new(&item.display_name).strong());
                            ui.label(
                                RichText::new(format!("{} • {}", item.extension.to_ascii_uppercase(), item.formatted_size))
                                    .size(11.5)
                                    .color(to_color32(resolved.on_surface_variant, 255)),
                            );
                            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                if accent_pill_button(ui, "Play", resolved).clicked() {
                                    state.play_scanned_items(&local_matches, i);
                                }
                            });
                        });
                    });
                    ui.add_space(4.0);
                }
                ui.add_space(10.0);
            }

            // Telegram Cloud Matches
            let tg_matches: Vec<_> = state
                .tg_videos
                .iter()
                .filter(|v| {
                    v.file_name
                        .as_deref()
                        .unwrap_or("")
                        .to_ascii_lowercase()
                        .contains(&q_lower)
                })
                .take(12)
                .cloned()
                .collect();
            if !tg_matches.is_empty() {
                ui.label(RichText::new("Telegram Cloud Matches").size(16.5).strong());
                ui.add_space(4.0);
                for v in tg_matches {
                    let name = v.file_name.clone().unwrap_or_else(|| "Cloud Video".into());
                    let fid = v.file_id.clone().unwrap_or_default();
                    m3_card_frame(resolved).show(ui, |ui| {
                        ui.horizontal(|ui| {
                            ui.label(RichText::new(&name).strong());
                            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                if accent_pill_button(ui, "Stream", resolved).clicked() {
                                    state.play_tdlib_source(krypton_tdlib::TdlibStreamSource {
                                        file_id: None,
                                        remote_file_id: fid,
                                        chat_id: v.chat_id.or(v.channel_id),
                                        message_id: v.message_id,
                                        channel_username: None,
                                        file_name: name,
                                        file_size: v.file_size.unwrap_or(0).max(0) as u64,
                                        mime_type: v.mime_type.clone(),
                                        fallback_url: None,
                                        fallback_headers: Default::default(),
                                    });
                                }
                            });
                        });
                    });
                    ui.add_space(4.0);
                }
                ui.add_space(10.0);
            }
        }

        // TMDB Catalog Search Results
        if state.search_loading {
            ui.label("Searching TMDB catalog...");
        }
        if let Some(ref err) = state.search_error {
            ui.label(RichText::new(err).color(Color32::from_rgb(248, 113, 113)));
        }
        if !state.search_tmdb.is_empty() {
            ui.label(RichText::new("TMDB Catalog Results").size(16.5).strong());
            ui.add_space(6.0);
            let tmdb = state.search_tmdb.clone();
            for item in tmdb {
                match item {
                    TmdbSearchResult::Movie(m) => {
                        m3_card_frame(resolved).show(ui, |ui| {
                            ui.horizontal(|ui| {
                                let poster = m
                                    .poster_path
                                    .as_deref()
                                    .map(|p| format!("https://image.tmdb.org/t/p/w185{p}"))
                                    .unwrap_or_default();
                                let _ = paint_remote_image(ui, &poster, Vec2::new(62.0, 92.0), 10, "", state, resolved);
                                ui.vertical(|ui| {
                                    ui.horizontal(|ui| {
                                        ui.label(RichText::new(&m.title).strong().size(15.0));
                                        badge_chip(ui, "MOVIE", to_color32(resolved.primary, 255), to_color32(resolved.primary, 30));
                                    });
                                    if let Some(ref ov) = m.overview {
                                        let short: String = ov.chars().take(160).collect();
                                        ui.label(RichText::new(short).size(12.0).color(to_color32(resolved.on_surface_variant, 255)));
                                    }
                                });
                                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                    if accent_pill_button(ui, "Open Details", resolved).clicked() {
                                        state.open_explore_detail(
                                            ExploreDetailTarget::Movie {
                                                id: m.id,
                                                title: m.title,
                                            },
                                            ui.ctx().clone(),
                                        );
                                    }
                                });
                            });
                        });
                    }
                    TmdbSearchResult::TvShow(tv) => {
                        m3_card_frame(resolved).show(ui, |ui| {
                            ui.horizontal(|ui| {
                                let poster = tv
                                    .poster_path
                                    .as_deref()
                                    .map(|p| format!("https://image.tmdb.org/t/p/w185{p}"))
                                    .unwrap_or_default();
                                let _ = paint_remote_image(ui, &poster, Vec2::new(62.0, 92.0), 10, "", state, resolved);
                                ui.vertical(|ui| {
                                    ui.horizontal(|ui| {
                                        ui.label(RichText::new(&tv.name).strong().size(15.0));
                                        badge_chip(ui, "SERIES", to_color32(resolved.secondary, 255), to_color32(resolved.secondary, 30));
                                    });
                                    if let Some(ref ov) = tv.overview {
                                        let short: String = ov.chars().take(160).collect();
                                        ui.label(RichText::new(short).size(12.0).color(to_color32(resolved.on_surface_variant, 255)));
                                    }
                                });
                                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                    if accent_pill_button(ui, "Open Details", resolved).clicked() {
                                        state.open_explore_detail(
                                            ExploreDetailTarget::Tv {
                                                id: tv.id,
                                                title: tv.name,
                                            },
                                            ui.ctx().clone(),
                                        );
                                    }
                                });
                            });
                        });
                    }
                    TmdbSearchResult::Person(p) => {
                        m3_card_frame(resolved).show(ui, |ui| {
                            ui.horizontal(|ui| {
                                ui.label(RichText::new(&p.name).strong());
                                if let Some(ref dept) = p.known_for_department {
                                    badge_chip(ui, dept, to_color32(resolved.on_surface_variant, 255), to_color32(resolved.surface_container_high, 255));
                                }
                            });
                        });
                    }
                }
                ui.add_space(6.0);
            }
        }
    });
}

fn trigger_unified_search(state: &mut KryptonAppState, ctx: egui::Context) {
    let q = state.search_input.trim().to_string();
    if q.is_empty() {
        return;
    }
    if let Ok(sh) = state.store.add_search_query(&q) {
        state.search_history = sh;
    }
    state.search_loading = true;
    state.search_error = None;
    let net = Arc::clone(&state.net);
    let tx = state.ev_tx.clone();
    state.rt.spawn(async move {
        match net.tmdb_search_multi(&q, 1).await {
            Ok(res) => {
                let _ = tx.send(BackgroundEvent::SearchResultsLoaded {
                    query: q,
                    tmdb: res.results,
                    error: None,
                });
            }
            Err(e) => {
                let _ = tx.send(BackgroundEvent::SearchResultsLoaded {
                    query: q,
                    tmdb: Vec::new(),
                    error: Some(e.to_string()),
                });
            }
        }
        ctx.request_repaint();
    });
}
