use std::time::{Duration, Instant};

use eframe::egui::{self, Align, Color32, Layout, Pos2, Rect, RichText, ScrollArea, Vec2};
use krypton_core::ResolvedThemeColors;
use krypton_net::{TmdbMovie, TmdbTvShow};

use crate::screens::{draw_bottom_gradient_scrim, paint_remote_image, poster_card_title};
use crate::state::{
    ExploreCategory, ExploreDetailData, ExploreDetailTarget, KryptonAppState, NavTab,
};
use crate::theme_ui::{
    accent_pill_button, badge_chip, m3_card_frame, to_color32, tonal_pill_button,
};

fn tmdb_img(path: Option<&str>, size: &str) -> String {
    match path {
        Some(p) if !p.trim().is_empty() => format!("https://image.tmdb.org/t/p/{size}{p}"),
        _ => String::new(),
    }
}

pub fn render_explore_screen(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    if state.explore_detail.is_some() {
        render_explore_detail_view(ui, state, resolved);
        return;
    }

    // Auto-advance hero banner every 7 seconds
    if !state.trending_movies.is_empty()
        && state.explore_hero_last_tick.elapsed() >= Duration::from_secs(7)
    {
        let count = state.trending_movies.len().min(6);
        if count > 0 {
            state.explore_hero_idx = (state.explore_hero_idx + 1) % count;
        }
        state.explore_hero_last_tick = Instant::now();
    }
    ui.ctx().request_repaint_after(Duration::from_secs(2));

    ui.horizontal(|ui| {
        ui.label(
            RichText::new("Explore Cinema")
                .size(24.0)
                .strong()
                .color(to_color32(resolved.on_surface, 255)),
        );
        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
            let lbl = if state.explore_loading {
                "Refreshing..."
            } else {
                "Refresh Catalog"
            };
            if tonal_pill_button(ui, lbl, state.explore_loading, resolved).clicked() {
                state.trigger_explore_load(ui.ctx().clone());
            }
        });
    });

    ui.add_space(6.0);
    ui.horizontal_wrapped(|ui| {
        for (cat, lbl) in [
            (ExploreCategory::Trending, "Trending"),
            (ExploreCategory::Movies, "Movies"),
            (ExploreCategory::Series, "TV Series"),
            (ExploreCategory::TopRated, "Top Rated"),
            (ExploreCategory::Upcoming, "Upcoming"),
        ] {
            if tonal_pill_button(ui, lbl, state.explore_category == cat, resolved).clicked() {
                state.explore_category = cat;
            }
        }
    });

    ui.add_space(10.0);

    if let Some(ref err) = state.explore_error {
        m3_card_frame(resolved).show(ui, |ui| {
            ui.label(
                RichText::new(format!("Metadata Notice: {err}"))
                    .color(Color32::from_rgb(248, 113, 113)),
            );
        });
        ui.add_space(8.0);
    }

    ScrollArea::vertical().show(ui, |ui| {
        render_hero_carousel(ui, state, resolved);
        ui.add_space(16.0);

        match state.explore_category {
            ExploreCategory::Trending => {
                let movies = state.trending_movies.clone();
                let tv = state.trending_tv.clone();
                let pop_movies = state.popular_movies.clone();
                render_movie_rail(ui, "Trending Movies", "tr_m", &movies, state, resolved);
                render_tv_rail(ui, "Trending Series", "tr_t", &tv, state, resolved);
                render_movie_rail(ui, "Popular Right Now", "pop_m", &pop_movies, state, resolved);
            }
            ExploreCategory::Movies => {
                let pop = state.popular_movies.clone();
                let top = state.top_rated_movies.clone();
                let up = state.upcoming_movies.clone();
                render_movie_rail(ui, "Popular Movies", "cat_pm", &pop, state, resolved);
                render_movie_rail(ui, "Top Rated Cinema", "cat_tr", &top, state, resolved);
                render_movie_rail(ui, "Coming Soon", "cat_up", &up, state, resolved);
            }
            ExploreCategory::Series => {
                let tr = state.trending_tv.clone();
                let pop = state.popular_tv.clone();
                render_tv_rail(ui, "Trending Series", "cat_tt", &tr, state, resolved);
                render_tv_rail(ui, "Popular Shows", "cat_pt", &pop, state, resolved);
            }
            ExploreCategory::TopRated => {
                let top = state.top_rated_movies.clone();
                render_movie_rail(ui, "Critically Acclaimed", "tr_only", &top, state, resolved);
            }
            ExploreCategory::Upcoming => {
                let up = state.upcoming_movies.clone();
                render_movie_rail(ui, "Upcoming Releases", "up_only", &up, state, resolved);
            }
        }
    });
}

fn render_hero_carousel(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    let count = state.trending_movies.len().min(6);
    if count == 0 {
        return;
    }
    let idx = state.explore_hero_idx % count;
    let movie = state.trending_movies[idx].clone();
    let backdrop_url = tmdb_img(
        movie
            .backdrop_path
            .as_deref()
            .or(movie.poster_path.as_deref()),
        "w1280",
    );

    let hero_w = ui.available_width().max(320.0);
    let hero_h = (hero_w * 0.36).clamp(240.0, 360.0);
    let resp = paint_remote_image(
        ui,
        &backdrop_url,
        Vec2::new(hero_w, hero_h),
        22,
        &movie.title,
        state,
        resolved,
    );
    let rect = resp.rect;
    draw_bottom_gradient_scrim(ui, rect);

    let overlay_rect = Rect::from_min_max(
        Pos2::new(rect.left() + 24.0, rect.center().y - 10.0),
        Pos2::new(rect.right() - 24.0, rect.bottom() - 18.0),
    );
    let mut overlay_ui = ui.new_child(egui::UiBuilder::new().max_rect(overlay_rect));
    overlay_ui.vertical(|ui| {
        ui.horizontal(|ui| {
            badge_chip(
                ui,
                &format!("FEATURED #{}/{}", idx + 1, count),
                to_color32(resolved.primary, 255),
                to_color32(resolved.primary, 42),
            );
            badge_chip(
                ui,
                &format!("TMDB {:.1}", movie.vote_average),
                Color32::from_rgb(250, 204, 21),
                Color32::from_rgba_unmultiplied(250, 204, 21, 35),
            );
            if let Some(ref date) = movie.release_date {
                if date.len() >= 4 {
                    badge_chip(
                        ui,
                        &date[..4],
                        Color32::WHITE,
                        Color32::from_black_alpha(120),
                    );
                }
            }
        });

        ui.label(
            RichText::new(&movie.title)
                .size(28.0)
                .strong()
                .color(Color32::WHITE),
        );
        if let Some(ref ov) = movie.overview {
            let short: String = ov.chars().take(190).collect();
            let suffix = if ov.len() > 190 { "..." } else { "" };
            ui.label(
                RichText::new(format!("{short}{suffix}"))
                    .size(13.0)
                    .color(Color32::from_gray(225)),
            );
        }
        ui.add_space(6.0);
        ui.horizontal(|ui| {
            if accent_pill_button(ui, "Open Movie Details", resolved).clicked() {
                state.open_explore_detail(
                    ExploreDetailTarget::Movie {
                        id: movie.id,
                        title: movie.title.clone(),
                    },
                    ui.ctx().clone(),
                );
            }
            if tonal_pill_button(ui, "<", false, resolved).clicked() {
                state.explore_hero_idx = (idx + count - 1) % count;
                state.explore_hero_last_tick = Instant::now();
            }
            if tonal_pill_button(ui, ">", false, resolved).clicked() {
                state.explore_hero_idx = (idx + 1) % count;
                state.explore_hero_last_tick = Instant::now();
            }
        });
    });

    if resp.clicked() {
        state.open_explore_detail(
            ExploreDetailTarget::Movie {
                id: movie.id,
                title: movie.title,
            },
            ui.ctx().clone(),
        );
    }
}

fn render_movie_rail(
    ui: &mut egui::Ui,
    heading: &str,
    salt: &str,
    movies: &[TmdbMovie],
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    if movies.is_empty() {
        return;
    }
    ui.label(
        RichText::new(heading)
            .size(17.5)
            .strong()
            .color(to_color32(resolved.on_surface, 255)),
    );
    ui.add_space(6.0);

    ScrollArea::horizontal().id_salt(salt).show(ui, |ui| {
        ui.horizontal(|ui| {
            for m in movies {
                ui.vertical(|ui| {
                    let poster = tmdb_img(m.poster_path.as_deref(), "w500");
                    let resp = paint_remote_image(
                        ui,
                        &poster,
                        Vec2::new(146.0, 218.0),
                        16,
                        &m.title,
                        state,
                        resolved,
                    );
                    poster_card_title(ui, &m.title, 146.0, resolved);
                    let year = m
                        .release_date
                        .as_deref()
                        .and_then(|d| d.get(..4))
                        .unwrap_or("—");
                    ui.label(
                        RichText::new(format!("{year} • {:.1} ★", m.vote_average))
                            .size(11.0)
                            .color(to_color32(resolved.on_surface_variant, 255)),
                    );
                    if resp.clicked() {
                        state.open_explore_detail(
                            ExploreDetailTarget::Movie {
                                id: m.id,
                                title: m.title.clone(),
                            },
                            ui.ctx().clone(),
                        );
                    }
                });
                ui.add_space(8.0);
            }
        });
    });
    ui.add_space(14.0);
}

fn render_tv_rail(
    ui: &mut egui::Ui,
    heading: &str,
    salt: &str,
    shows: &[TmdbTvShow],
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    if shows.is_empty() {
        return;
    }
    ui.label(
        RichText::new(heading)
            .size(17.5)
            .strong()
            .color(to_color32(resolved.on_surface, 255)),
    );
    ui.add_space(6.0);

    ScrollArea::horizontal().id_salt(salt).show(ui, |ui| {
        ui.horizontal(|ui| {
            for s in shows {
                ui.vertical(|ui| {
                    let poster = tmdb_img(s.poster_path.as_deref(), "w500");
                    let resp = paint_remote_image(
                        ui,
                        &poster,
                        Vec2::new(146.0, 218.0),
                        16,
                        &s.name,
                        state,
                        resolved,
                    );
                    poster_card_title(ui, &s.name, 146.0, resolved);
                    let year = s
                        .first_air_date
                        .as_deref()
                        .and_then(|d| d.get(..4))
                        .unwrap_or("—");
                    ui.label(
                        RichText::new(format!("{year} • {:.1} ★", s.vote_average))
                            .size(11.0)
                            .color(to_color32(resolved.on_surface_variant, 255)),
                    );
                    if resp.clicked() {
                        state.open_explore_detail(
                            ExploreDetailTarget::Tv {
                                id: s.id,
                                title: s.name.clone(),
                            },
                            ui.ctx().clone(),
                        );
                    }
                });
                ui.add_space(8.0);
            }
        });
    });
    ui.add_space(14.0);
}

fn render_explore_detail_view(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    let Some((target, data)) = state.explore_detail.clone() else {
        return;
    };

    ui.horizontal(|ui| {
        if tonal_pill_button(ui, "← Back to Explore", false, resolved).clicked() {
            state.explore_detail = None;
            return;
        }
        let crumb = match &target {
            ExploreDetailTarget::Movie { title, .. } => format!("Movie  /  {title}"),
            ExploreDetailTarget::Tv { title, .. } => format!("Series  /  {title}"),
        };
        ui.label(
            RichText::new(crumb)
                .size(14.0)
                .color(to_color32(resolved.on_surface_variant, 255)),
        );
    });
    ui.add_space(10.0);

    ScrollArea::vertical().show(ui, |ui| match data {
        ExploreDetailData::Loading(t) => {
            m3_card_frame(resolved).show(ui, |ui| {
                ui.label(RichText::new(format!("Loading {t} from TMDB / Fanart.tv / IMDb...")).size(15.0));
            });
        }
        ExploreDetailData::Failed(err) => {
            m3_card_frame(resolved).show(ui, |ui| {
                ui.label(RichText::new(format!("Failed to load title details: {err}")).color(Color32::from_rgb(248, 113, 113)));
            });
        }
        ExploreDetailData::Movie {
            details,
            fanart,
            box_office,
            imdb_info,
        } => {
            let backdrop = tmdb_img(
                details
                    .backdrop_path
                    .as_deref()
                    .or(details.poster_path.as_deref()),
                "w1280",
            );
            let bw = ui.available_width().max(320.0);
            let bh = (bw * 0.34).clamp(220.0, 340.0);
            let resp = paint_remote_image(ui, &backdrop, Vec2::new(bw, bh), 22, &details.title, state, resolved);
            draw_bottom_gradient_scrim(ui, resp.rect);

            let logo_url = fanart.as_ref().and_then(|f| {
                f.hdmovielogo
                    .as_ref()
                    .and_then(|v| v.first())
                    .or_else(|| f.movielogo.as_ref().and_then(|v| v.first()))
                    .map(|img| img.url.clone())
            });

            let overlay_rect = Rect::from_min_max(
                Pos2::new(resp.rect.left() + 24.0, resp.rect.top() + 30.0),
                Pos2::new(resp.rect.right() - 24.0, resp.rect.bottom() - 18.0),
            );
            let mut ov_ui = ui.new_child(egui::UiBuilder::new().max_rect(overlay_rect));
            ov_ui.with_layout(Layout::bottom_up(Align::Min), |ui| {
                ui.horizontal(|ui| {
                    if accent_pill_button(ui, "Search Cloud & Local", resolved).clicked() {
                        state.search_input = details.title.clone();
                        state.active_tab = NavTab::Search;
                    }
                    if let Some(videos) = details.videos.as_ref().and_then(|v| v.results.as_ref()) {
                        if let Some(tr) = videos.iter().find(|v| v.site.eq_ignore_ascii_case("YouTube")) {
                            if tonal_pill_button(ui, "Watch Trailer", false, resolved).clicked() {
                                let _ = open::that(format!("https://www.youtube.com/watch?v={}", tr.key));
                            }
                        }
                    }
                });

                ui.horizontal_wrapped(|ui| {
                    badge_chip(
                        ui,
                        &format!("TMDB {:.1} ★", details.vote_average),
                        Color32::from_rgb(250, 204, 21),
                        Color32::from_rgba_unmultiplied(250, 204, 21, 35),
                    );
                    if let Some(ref imdb) = imdb_info {
                        if let Some(r) = imdb.rating.as_ref().and_then(|r| r.aggregate_rating) {
                            badge_chip(
                                ui,
                                &format!("IMDb {r:.1}"),
                                Color32::from_rgb(245, 197, 24),
                                Color32::from_black_alpha(150),
                            );
                        }
                    }
                    if let Some(rt) = details.runtime {
                        badge_chip(ui, &format!("{rt} min"), Color32::WHITE, Color32::from_black_alpha(130));
                    }
                    if let Some(ref gs) = details.genres {
                        for g in gs.iter().take(4) {
                            badge_chip(ui, &g.name, to_color32(resolved.on_surface, 255), Color32::from_black_alpha(130));
                        }
                    }
                });

                if let Some(ref lu) = logo_url {
                    let _ = paint_remote_image(ui, lu, Vec2::new(260.0, 92.0), 8, "", state, resolved);
                } else {
                    ui.label(RichText::new(&details.title).size(30.0).strong().color(Color32::WHITE));
                }
            });

            ui.add_space(12.0);
            if let Some(ref ov) = details.overview {
                m3_card_frame(resolved).show(ui, |ui| {
                    if let Some(ref tag) = details.tagline {
                        if !tag.trim().is_empty() {
                            ui.label(RichText::new(tag).italics().color(to_color32(resolved.primary, 240)));
                            ui.add_space(4.0);
                        }
                    }
                    ui.label(ov);
                    if let Some(ref bo) = box_office {
                        ui.add_space(8.0);
                        ui.horizontal_wrapped(|ui| {
                            if let Some(ref ww) = bo.worldwide_gross {
                                badge_chip(ui, &format!("Worldwide: {} {}", ww.currency, ww.amount), to_color32(resolved.secondary, 255), to_color32(resolved.secondary, 30));
                            }
                            if let Some(ref bud) = bo.production_budget {
                                badge_chip(ui, &format!("Budget: {} {}", bud.currency, bud.amount), to_color32(resolved.on_surface_variant, 255), to_color32(resolved.surface_container_high, 255));
                            }
                        });
                    }
                });
            }

            if let Some(cast) = details.credits.as_ref().and_then(|c| c.cast.as_ref()) {
                render_cast_strip(ui, cast, state, resolved);
            }
            if let Some(sim) = details.similar.as_ref().map(|r| r.results.clone()) {
                render_movie_rail(ui, "More Like This", "detail_sim_m", &sim, state, resolved);
            }
        }
        ExploreDetailData::Tv {
            details,
            fanart,
            selected_season,
            season_details,
        } => {
            let backdrop = tmdb_img(
                details
                    .backdrop_path
                    .as_deref()
                    .or(details.poster_path.as_deref()),
                "w1280",
            );
            let bw = ui.available_width().max(320.0);
            let bh = (bw * 0.34).clamp(220.0, 340.0);
            let resp = paint_remote_image(ui, &backdrop, Vec2::new(bw, bh), 22, &details.name, state, resolved);
            draw_bottom_gradient_scrim(ui, resp.rect);

            let logo_url = fanart.as_ref().and_then(|f| {
                f.hdtvlogo
                    .as_ref()
                    .and_then(|v| v.first())
                    .or_else(|| f.clearlogo.as_ref().and_then(|v| v.first()))
                    .map(|img| img.url.clone())
            });

            let overlay_rect = Rect::from_min_max(
                Pos2::new(resp.rect.left() + 24.0, resp.rect.top() + 30.0),
                Pos2::new(resp.rect.right() - 24.0, resp.rect.bottom() - 18.0),
            );
            let mut ov_ui = ui.new_child(egui::UiBuilder::new().max_rect(overlay_rect));
            ov_ui.with_layout(Layout::bottom_up(Align::Min), |ui| {
                if accent_pill_button(ui, "Search Episodes in Cloud & Local", resolved).clicked() {
                    state.search_input = details.name.clone();
                    state.active_tab = NavTab::Search;
                }
                if let Some(ref lu) = logo_url {
                    let _ = paint_remote_image(ui, lu, Vec2::new(260.0, 92.0), 8, "", state, resolved);
                } else {
                    ui.label(RichText::new(&details.name).size(30.0).strong().color(Color32::WHITE));
                }
            });

            ui.add_space(12.0);
            if let Some(ref ov) = details.overview {
                m3_card_frame(resolved).show(ui, |ui| {
                    ui.label(ov);
                });
            }

            if let Some(ref seasons) = details.seasons {
                ui.add_space(12.0);
                ui.label(RichText::new("Seasons & Episodes").size(17.0).strong());
                ui.horizontal_wrapped(|ui| {
                    for s in seasons.iter().filter(|s| s.season_number >= 0) {
                        if tonal_pill_button(
                            ui,
                            &format!("Season {}", s.season_number),
                            selected_season == s.season_number,
                            resolved,
                        )
                        .clicked()
                        {
                            state.load_tv_season(details.id, s.season_number, ui.ctx().clone());
                        }
                    }
                });
            }

            if let Some(ref sd) = season_details {
                if let Some(ref eps) = sd.episodes {
                    ui.add_space(8.0);
                    for ep in eps {
                        m3_card_frame(resolved).show(ui, |ui| {
                            ui.horizontal(|ui| {
                                let still = tmdb_img(ep.still_path.as_deref(), "w500");
                                if !still.is_empty() {
                                    let _ = paint_remote_image(ui, &still, Vec2::new(140.0, 80.0), 10, "", state, resolved);
                                }
                                ui.vertical(|ui| {
                                    ui.label(
                                        RichText::new(format!("E{:02} • {}", ep.episode_number, ep.name))
                                            .strong()
                                            .size(14.0),
                                    );
                                    if let Some(ref ov) = ep.overview {
                                        ui.label(RichText::new(ov).size(12.0).color(to_color32(resolved.on_surface_variant, 255)));
                                    }
                                });
                            });
                        });
                        ui.add_space(6.0);
                    }
                }
            }

            if let Some(cast) = details.credits.as_ref().and_then(|c| c.cast.as_ref()) {
                render_cast_strip(ui, cast, state, resolved);
            }
            if let Some(sim) = details.similar.as_ref().map(|r| r.results.clone()) {
                render_tv_rail(ui, "More Series Like This", "detail_sim_tv", &sim, state, resolved);
            }
        }
    });
}

fn render_cast_strip(
    ui: &mut egui::Ui,
    cast: &[krypton_net::TmdbCastMember],
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    if cast.is_empty() {
        return;
    }
    ui.add_space(12.0);
    ui.label(RichText::new("Top Cast").size(17.0).strong());
    ui.add_space(6.0);
    ScrollArea::horizontal().id_salt("explore_cast_strip").show(ui, |ui| {
        ui.horizontal(|ui| {
            for person in cast.iter().take(18) {
                ui.vertical(|ui| {
                    let img = tmdb_img(person.profile_path.as_deref(), "w185");
                    let _ = paint_remote_image(ui, &img, Vec2::new(92.0, 124.0), 14, &person.name, state, resolved);
                    ui.add_sized([92.0, 18.0], egui::Label::new(RichText::new(&person.name).size(12.0).strong()).truncate());
                    if let Some(ref ch) = person.character {
                        ui.add_sized([92.0, 16.0], egui::Label::new(RichText::new(ch).size(11.0).color(to_color32(resolved.on_surface_variant, 255))).truncate());
                    }
                });
                ui.add_space(8.0);
            }
        });
    });
}
