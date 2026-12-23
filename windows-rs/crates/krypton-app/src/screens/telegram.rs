use std::collections::HashMap;
use std::sync::Arc;

use eframe::egui::{self, Align, Color32, Layout, RichText, ScrollArea, Vec2};
use krypton_core::scanner::format_file_size;
use krypton_core::{build_config, ResolvedThemeColors, WatchLaterEntry};
use krypton_tdlib::{TdlibAuthState, TdlibDownloadStatus, TdlibStreamSource};

use crate::screens::paint_remote_image;
use crate::state::{BackgroundEvent, CloudFilter, KryptonAppState, TelegramSubTab};
use crate::theme_ui::{
    accent_pill_button, badge_chip, format_duration_secs, m3_card_frame, to_color32,
    tonal_pill_button,
};

pub fn render_telegram_screen(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    // Profile Header Bar
    m3_card_frame(resolved).show(ui, |ui| {
        ui.horizontal(|ui| {
            let avatar_url = state
                .tg_profile
                .as_ref()
                .and_then(|p| p.profile_photo.clone())
                .or_else(|| state.lib_state.profile_avatar_path.clone())
                .unwrap_or_default();
            if !avatar_url.is_empty() {
                let _ = paint_remote_image(ui, &avatar_url, Vec2::new(48.0, 48.0), 24, "", state, resolved);
            }

            ui.vertical(|ui| {
                let display_name = state
                    .tg_profile
                    .as_ref()
                    .and_then(|p| p.first_name.clone())
                    .unwrap_or_else(|| state.lib_state.profile_name.clone());
                ui.label(
                    RichText::new(display_name)
                        .size(18.0)
                        .strong()
                        .color(to_color32(resolved.on_surface, 255)),
                );
                let subline = state
                    .tg_profile
                    .as_ref()
                    .and_then(|p| p.username.as_deref())
                    .map(|u| format!("@{u} • Native MTProto TDLib"))
                    .unwrap_or_else(|| format!("TDLib: {}", state.tg_diag.status));
                ui.label(
                    RichText::new(subline)
                        .size(12.0)
                        .color(to_color32(resolved.on_surface_variant, 255)),
                );
            });

            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                if !state.tg_approval_status.is_empty() {
                    badge_chip(
                        ui,
                        &state.tg_approval_status,
                        to_color32(resolved.secondary, 255),
                        to_color32(resolved.secondary, 30),
                    );
                }

                let td_ready = matches!(state.tg_auth_state, TdlibAuthState::Ready);
                badge_chip(
                    ui,
                    if td_ready {
                        "TDLib Ready"
                    } else if state.tg_diag.native_loaded {
                        "MTProto Stand-By"
                    } else {
                        "TDLib DLL Missing"
                    },
                    if td_ready {
                        Color32::from_rgb(74, 222, 128)
                    } else {
                        to_color32(resolved.primary, 255)
                    },
                    Color32::from_black_alpha(120),
                );

                if td_ready && tonal_pill_button(ui, "Sign Out TDLib", false, resolved).clicked() {
                    state.tdlib.sign_out();
                    state.tg_saved_msgs.clear();
                    state.tg_chats.clear();
                }

                if tonal_pill_button(ui, "Sync Cloud", false, resolved).clicked() {
                    state.ensure_device_approval_and_cloud(ui.ctx().clone());
                    if matches!(state.tg_auth_state, TdlibAuthState::Ready) {
                        state.fetch_tdlib_saved_and_chats(ui.ctx().clone());
                    }
                }
            });
        });
    });

    ui.add_space(10.0);

    // Sub-Tabs
    ui.horizontal(|ui| {
        for (tab, lbl) in [
            (TelegramSubTab::MyCloud, "My Cloud"),
            (TelegramSubTab::Channels, "Channels Feed"),
            (TelegramSubTab::Downloads, "Downloads"),
        ] {
            let count_suffix = if tab == TelegramSubTab::Downloads && !state.tg_downloads.is_empty() {
                format!(" ({})", state.tg_downloads.len())
            } else {
                String::new()
            };
            if tonal_pill_button(
                ui,
                &format!("{lbl}{count_suffix}"),
                state.telegram_sub == tab,
                resolved,
            )
            .clicked()
            {
                state.telegram_sub = tab;
            }
        }
    });

    ui.add_space(10.0);

    // Render Native TDLib Onboarding if not yet authenticated (zero manual API ID/Hash fields!)
    if !matches!(state.tg_auth_state, TdlibAuthState::Ready) {
        render_tdlib_auth_box(ui, state, resolved);
        ui.add_space(10.0);
    }

    ScrollArea::vertical().show(ui, |ui| match state.telegram_sub {
        TelegramSubTab::MyCloud => render_my_cloud_tab(ui, state, resolved),
        TelegramSubTab::Channels => render_channels_tab(ui, state, resolved),
        TelegramSubTab::Downloads => render_downloads_tab(ui, state, resolved),
    });
}

fn render_tdlib_auth_box(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    m3_card_frame(resolved).show(ui, |ui| {
        ui.label(RichText::new("Connect Telegram Cloud / MTProto Direct Stream").size(16.0).strong());
        ui.label(
            RichText::new("Pre-configured Telegram API credentials load automatically from Krypton Gateway / app bundle.")
                .size(12.0)
                .color(to_color32(resolved.on_surface_variant, 255)),
        );
        ui.add_space(8.0);

        // Pre-configured API credentials populated automatically from Krypton Gateway / session
        let api_id = state.player_prefs.telegram_api_id;
        let api_hash = state.player_prefs.telegram_api_hash.clone();

        match &state.tg_auth_state.clone() {
            TdlibAuthState::NativeMissing { reason } => {
                let lib_name = if cfg!(windows) { "tdjson.dll" } else { "libtdjson.so" };
                ui.label(RichText::new(format!("{lib_name} unavailable: {reason}")).color(Color32::from_rgb(248, 113, 113)));
            }
            TdlibAuthState::Idle | TdlibAuthState::Closed | TdlibAuthState::Error { .. } => {
                if let TdlibAuthState::Error { message } = &state.tg_auth_state {
                    ui.label(RichText::new(format!("TDLib Error: {message}")).color(Color32::from_rgb(248, 113, 113)));
                }
                ui.horizontal(|ui| {
                    if api_id > 0 && !api_hash.is_empty() {
                        if accent_pill_button(ui, "Connect Personal Telegram (QR / Phone)", resolved).clicked() {
                            let _ = state.tdlib.start_with_user(api_id, &api_hash);
                        }
                    } else {
                        ui.label(
                            RichText::new("Awaiting Telegram API provisioning via Gateway or CI secrets.")
                                .size(12.0)
                                .color(to_color32(resolved.on_surface_variant, 255)),
                        );
                    }
                    if !state.player_prefs.telegram_bot_token.is_empty() && api_id > 0 && !api_hash.is_empty() {
                        if tonal_pill_button(ui, "Start Built-in Bot Streamer", false, resolved).clicked() {
                            let _ = state.tdlib.start_with_bot(
                                &state.player_prefs.telegram_bot_token,
                                api_id,
                                &api_hash,
                            );
                        }
                    }
                });
            }
            TdlibAuthState::WaitPhoneNumber => {
                ui.horizontal(|ui| {
                    ui.label("Phone (+countrycode):");
                    ui.text_edit_singleline(&mut state.tg_phone_input);
                    if accent_pill_button(ui, "Send Code", resolved).clicked() {
                        let td = Arc::clone(&state.tdlib);
                        let phone = state.tg_phone_input.trim().to_string();
                        state.rt.spawn(async move {
                            let _ = td.submit_phone_number(&phone).await;
                        });
                    }
                    if tonal_pill_button(ui, "Show QR Code Instead", false, resolved).clicked() {
                        let td = Arc::clone(&state.tdlib);
                        state.rt.spawn(async move {
                            let _ = td.request_qr_code().await;
                        });
                    }
                });
            }
            TdlibAuthState::WaitQrCode { .. } => {
                ui.horizontal(|ui| {
                    if let Some((_, ref tex)) = state.tg_qr_tex {
                        ui.image(egui::load::SizedTexture::new(tex.id(), Vec2::splat(180.0)));
                    }
                    ui.vertical(|ui| {
                        ui.label(RichText::new("Scan with Telegram Mobile -> Settings -> Devices -> Link Desktop Device").strong());
                        ui.label("Once scanned, Saved Messages and chats load immediately.");
                    });
                });
            }
            TdlibAuthState::WaitCode { phone_number, .. } => {
                ui.horizontal(|ui| {
                    ui.label(format!("Enter OTP code sent to {}:", phone_number.as_deref().unwrap_or("Telegram")));
                    ui.text_edit_singleline(&mut state.tg_code_input);
                    if accent_pill_button(ui, "Verify Code", resolved).clicked() {
                        let td = Arc::clone(&state.tdlib);
                        let code = state.tg_code_input.trim().to_string();
                        state.rt.spawn(async move {
                            let _ = td.submit_auth_code(&code).await;
                        });
                    }
                });
            }
            TdlibAuthState::WaitPassword { password_hint, .. } => {
                ui.horizontal(|ui| {
                    ui.label(format!("2FA Password ({}):", password_hint.as_deref().unwrap_or("required")));
                    ui.add(egui::TextEdit::singleline(&mut state.tg_password_input).password(true));
                    if accent_pill_button(ui, "Unlock Session", resolved).clicked() {
                        let td = Arc::clone(&state.tdlib);
                        let pw = state.tg_password_input.clone();
                        state.rt.spawn(async move {
                            let _ = td.submit_password(&pw).await;
                        });
                    }
                });
            }
            other => {
                ui.label(format!("TDLib State: {other:?}"));
            }
        }

        // Gateway User Link Token (only if user wants cloud sync via Gateway)
        if build_config::is_gateway_configured() && state.tg_profile.is_none() {
            ui.separator();
            ui.horizontal(|ui| {
                ui.label("Gateway Link Code / Token:");
                ui.add(egui::TextEdit::singleline(&mut state.tg_token_input).desired_width(240.0));
                if tonal_pill_button(ui, "Link Gateway Account", false, resolved).clicked() {
                    let tok = state.tg_token_input.trim().to_string();
                    if let Ok(updated) = state.store.update_player_preferences(|p| {
                        p.telegram_token = tok;
                    }) {
                        state.player_prefs = updated;
                    }
                    state.ensure_device_approval_and_cloud(ui.ctx().clone());
                }
            });
        }
    });
}

fn render_my_cloud_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    ui.horizontal_wrapped(|ui| {
        for (flt, lbl) in [
            (CloudFilter::All, "All Cloud Videos"),
            (CloudFilter::Liked, "Liked"),
            (CloudFilter::WatchLater, "Watch Later"),
            (CloudFilter::SavedMessages, "TDLib Saved & Chats"),
        ] {
            if tonal_pill_button(ui, lbl, state.cloud_filter == flt, resolved).clicked() {
                state.cloud_filter = flt;
            }
        }
    });
    ui.add_space(10.0);

    match state.cloud_filter {
        CloudFilter::SavedMessages => {
            if !state.tg_chats.is_empty() {
                ui.label(RichText::new("Your Telegram Chats").strong());
                ScrollArea::horizontal().id_salt("tg_chats_bar").show(ui, |ui| {
                    ui.horizontal(|ui| {
                        let chats = state.tg_chats.clone();
                        for chat in chats {
                            if tonal_pill_button(ui, &chat.title, false, resolved).clicked() {
                                let td = Arc::clone(&state.tdlib);
                                let tx = state.ev_tx.clone();
                                let title = chat.title.clone();
                                let cid = chat.id;
                                let ctx_c = ui.ctx().clone();
                                state.rt.spawn(async move {
                                    if let Ok(items) = td.fetch_chat_media(cid, 0, 50, None).await {
                                        let _ = tx.send(BackgroundEvent::TdlibChatMediaLoaded { title, items });
                                    }
                                    ctx_c.request_repaint();
                                });
                            }
                        }
                    });
                });
                ui.add_space(8.0);
            }

            let (section_title, msgs) = if let Some((ref t, ref items)) = state.tg_active_chat_media {
                (format!("Chat Media: {t}"), items.clone())
            } else {
                ("Saved Messages Media".to_string(), state.tg_saved_msgs.clone())
            };
            ui.label(RichText::new(section_title).size(16.0).strong());
            if msgs.is_empty() {
                ui.label("No TDLib media loaded yet (sign in with QR/phone above to stream Saved Messages & Chats).");
            }
            for msg in msgs {
                m3_card_frame(resolved).show(ui, |ui| {
                    ui.horizontal(|ui| {
                        ui.vertical(|ui| {
                            ui.label(RichText::new(&msg.file_name).strong().size(14.0));
                            ui.label(
                                RichText::new(format!(
                                    "{} • {}",
                                    format_file_size(msg.file_size),
                                    format_duration_secs(msg.duration_secs as f64)
                                ))
                                .size(12.0)
                                .color(to_color32(resolved.on_surface_variant, 255)),
                            );
                        });
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if accent_pill_button(ui, "Stream", resolved).clicked() {
                                state.play_tdlib_source(TdlibStreamSource {
                                    file_id: Some(msg.file_id),
                                    remote_file_id: msg.remote_file_id.clone(),
                                    chat_id: Some(msg.chat_id),
                                    message_id: Some(msg.message_id),
                                    channel_username: None,
                                    file_name: msg.file_name.clone(),
                                    file_size: msg.file_size,
                                    mime_type: Some(msg.mime_type.clone()),
                                    fallback_url: None,
                                    fallback_headers: HashMap::new(),
                                });
                            }
                            if tonal_pill_button(ui, "Download", false, resolved).clicked() {
                                let dest = state.paths.offline_media.join(&msg.file_name);
                                state.tdlib.enqueue_full_download(
                                    msg.file_id,
                                    msg.file_name.clone(),
                                    Some(dest),
                                    msg.file_size,
                                );
                                state.telegram_sub = TelegramSubTab::Downloads;
                            }
                        });
                    });
                });
                ui.add_space(6.0);
            }
        }
        _ => {
            let videos = state.tg_videos.clone();
            let filtered: Vec<_> = videos
                .into_iter()
                .filter(|v| {
                    let fid = v.file_id.as_deref().unwrap_or("");
                    match state.cloud_filter {
                        CloudFilter::Liked => state.lib_state.liked_cloud_ids.contains(fid),
                        CloudFilter::WatchLater => state.lib_state.watch_later.iter().any(|w| w.file_id == fid),
                        _ => true,
                    }
                })
                .collect();

            if filtered.is_empty() {
                ui.label("No gateway cloud videos found in this filter.");
            }
            for v in filtered {
                let title = v
                    .file_name
                    .clone()
                    .unwrap_or_else(|| "Cloud Video".to_string());
                let fid = v.file_id.clone().unwrap_or_default();
                let is_liked = state.lib_state.liked_cloud_ids.contains(&fid);
                let in_wl = state.lib_state.watch_later.iter().any(|w| w.file_id == fid);

                m3_card_frame(resolved).show(ui, |ui| {
                    ui.horizontal(|ui| {
                        if let Some(ref tu) = v.thumb_url {
                            let _ = paint_remote_image(ui, tu, Vec2::new(112.0, 64.0), 10, "", state, resolved);
                        }
                        ui.vertical(|ui| {
                            ui.label(RichText::new(&title).strong().size(14.0));
                            ui.label(
                                RichText::new(format!(
                                    "{} • {}",
                                    format_file_size(v.file_size.unwrap_or(0).max(0) as u64),
                                    format_duration_secs(v.duration.unwrap_or(0.0))
                                ))
                                .size(12.0)
                                .color(to_color32(resolved.on_surface_variant, 255)),
                            );
                        });
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if accent_pill_button(ui, "Stream", resolved).clicked() {
                                let gw_stream = if !fid.is_empty() {
                                    state.net_cfg.stream_url(&fid, &state.player_prefs.telegram_token)
                                } else {
                                    None
                                };
                                state.play_tdlib_source(TdlibStreamSource {
                                    file_id: None,
                                    remote_file_id: fid.clone(),
                                    chat_id: v.chat_id.or(v.channel_id),
                                    message_id: v.message_id,
                                    channel_username: None,
                                    file_name: title.clone(),
                                    file_size: v.file_size.unwrap_or(0).max(0) as u64,
                                    mime_type: v.mime_type.clone(),
                                    fallback_url: gw_stream,
                                    fallback_headers: HashMap::new(),
                                });
                            }
                            if tonal_pill_button(ui, if is_liked { "Liked" } else { "Like" }, is_liked, resolved).clicked() {
                                let _ = state.store.toggle_liked_cloud(&fid);
                                state.lib_state = state.store.library_state();
                            }
                            if tonal_pill_button(ui, if in_wl { "Saved" } else { "+ Later" }, in_wl, resolved).clicked() {
                                let _ = state.store.toggle_watch_later(WatchLaterEntry {
                                    file_id: fid.clone(),
                                    chat_id: v.chat_id.unwrap_or(0),
                                    message_id: v.message_id.unwrap_or(0),
                                    title: title.clone(),
                                    subtitle: String::new(),
                                    file_size: v.file_size.unwrap_or(0),
                                    duration_seconds: v.duration.unwrap_or(0.0) as i64,
                                    stream_url: String::new(),
                                    artwork_uri: v.thumb_url.clone(),
                                    ..Default::default()
                                });
                                state.lib_state = state.store.library_state();
                            }
                        });
                    });
                });
                ui.add_space(6.0);
            }
        }
    }
}

fn render_channels_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    ui.horizontal(|ui| {
        ui.label("Add Channel (@username or link):");
        ui.text_edit_singleline(&mut state.tg_add_channel_input);
        if accent_pill_button(ui, "Add Channel", resolved).clicked() && !state.tg_add_channel_input.trim().is_empty() {
            let net = Arc::clone(&state.net);
            let tok = state.player_prefs.telegram_token.clone();
            let uname = state.tg_add_channel_input.trim().to_string();
            let tx = state.ev_tx.clone();
            let ctx_c = ui.ctx().clone();
            state.tg_add_channel_input.clear();
            state.rt.spawn(async move {
                match net.add_channel(&tok, &uname).await {
                    Ok(_) => {
                        let _ = tx.send(BackgroundEvent::Toast(format!("Channel added: {uname}")));
                    }
                    Err(e) => {
                        let _ = tx.send(BackgroundEvent::Toast(format!("Failed to add channel: {e}")));
                    }
                }
                ctx_c.request_repaint();
            });
        }
    });
    ui.add_space(8.0);

    // Channel Chips
    let channels = state.tg_channels.clone();
    ui.horizontal_wrapped(|ui| {
        for ch in &channels {
            let lbl = ch
                .channel_title
                .as_deref()
                .or(ch.channel_username.as_deref())
                .unwrap_or("Channel");
            let selected = state.tg_selected_channel_id == Some(ch.channel_id);
            if tonal_pill_button(ui, lbl, selected, resolved).clicked() {
                state.tg_selected_channel_id = Some(ch.channel_id);
                if let Some(ref uname) = ch.channel_username {
                    state.tdlib.register_channel_username(ch.channel_id, uname);
                }
                let net = Arc::clone(&state.net);
                let tok = state.player_prefs.telegram_token.clone();
                let cid = ch.channel_id;
                let tx = state.ev_tx.clone();
                let ctx_c = ui.ctx().clone();
                state.rt.spawn(async move {
                    let (posts, vids, stats) = tokio::join!(
                        net.get_channel_posts(cid, &tok, 1, 40, None, None),
                        net.get_channel_videos(cid, &tok, 1, 40, None),
                        net.get_channel_stats(cid, &tok),
                    );
                    let _ = tx.send(BackgroundEvent::ChannelFeedLoaded {
                        channel_id: cid,
                        posts: posts.map(|r| r.posts).unwrap_or_default(),
                        videos: vids.unwrap_or_default(),
                        stats: stats.ok(),
                        error: None,
                    });
                    ctx_c.request_repaint();
                });
            }
        }
    });

    if let Some(ref st) = state.tg_channel_stats {
        ui.add_space(6.0);
        ui.horizontal_wrapped(|ui| {
            badge_chip(ui, &format!("Total: {}", st.total), to_color32(resolved.on_surface, 255), to_color32(resolved.surface_container_high, 255));
            badge_chip(ui, &format!("Videos: {}", st.video), to_color32(resolved.primary, 255), to_color32(resolved.primary, 32));
            badge_chip(ui, &format!("Albums: {}", st.album), to_color32(resolved.secondary, 255), to_color32(resolved.secondary, 32));
        });
    }

    ui.add_space(8.0);
    let posts = state.tg_channel_posts.clone();
    let sel_uname = state
        .tg_channels
        .iter()
        .find(|c| Some(c.channel_id) == state.tg_selected_channel_id)
        .and_then(|c| c.channel_username.clone());

    for post in posts {
        m3_card_frame(resolved).show(ui, |ui| {
            if let Some(ref cap) = post.caption {
                if !cap.trim().is_empty() {
                    ui.label(RichText::new(cap).size(13.5));
                    ui.add_space(4.0);
                }
            }
            if let Some(ref items) = post.media_items {
                for m in items {
                    let fname = m.file_name.clone().unwrap_or_else(|| "Channel Video".into());
                    ui.horizontal(|ui| {
                        ui.label(&fname);
                        if accent_pill_button(ui, "Stream", resolved).clicked() {
                            state.play_tdlib_source(TdlibStreamSource {
                                file_id: None,
                                remote_file_id: m.file_id.clone(),
                                chat_id: Some(post.channel_id),
                                message_id: m.message_id.or(Some(post.message_id)),
                                channel_username: sel_uname.clone(),
                                file_name: fname,
                                file_size: m.file_size.unwrap_or(0).max(0) as u64,
                                mime_type: m.mime_type.clone(),
                                fallback_url: None,
                                fallback_headers: HashMap::new(),
                            });
                        }
                    });
                }
            } else if let Some(ref fid) = post.file_id {
                let fname = post.file_name.clone().unwrap_or_else(|| "Channel Video".into());
                ui.horizontal(|ui| {
                    ui.label(&fname);
                    if accent_pill_button(ui, "Stream", resolved).clicked() {
                        state.play_tdlib_source(TdlibStreamSource {
                            file_id: None,
                            remote_file_id: fid.clone(),
                            chat_id: Some(post.channel_id),
                            message_id: Some(post.message_id),
                            channel_username: sel_uname.clone(),
                            file_name: fname,
                            file_size: post.file_size.unwrap_or(0).max(0) as u64,
                            mime_type: post.mime_type.clone(),
                            fallback_url: None,
                            fallback_headers: HashMap::new(),
                        });
                    }
                });
            }
        });
        ui.add_space(6.0);
    }
}

fn render_downloads_tab(
    ui: &mut egui::Ui,
    state: &mut KryptonAppState,
    resolved: &ResolvedThemeColors,
) {
    if state.tg_downloads.is_empty() {
        ui.label("No active or completed TDLib downloads.");
        return;
    }
    let tasks = state.tg_downloads.clone();
    for task in tasks {
        m3_card_frame(resolved).show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(RichText::new(&task.file_name).strong());
                    ui.label(format!(
                        "{:?} • {} / {}",
                        task.status,
                        format_file_size(task.downloaded_bytes),
                        format_file_size(task.total_bytes)
                    ));
                    ui.add(egui::ProgressBar::new(task.progress.clamp(0.0, 1.0)).show_percentage());
                    if let Some(ref err) = task.error {
                        ui.label(RichText::new(err).color(Color32::from_rgb(248, 113, 113)));
                    }
                });
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if task.status == TdlibDownloadStatus::Completed {
                        if let Some(ref dest) = task.dest_path {
                            let s = dest.to_string_lossy().to_string();
                            if accent_pill_button(ui, "Play Local", resolved).clicked() {
                                state.open_local_paths(&[s]);
                            }
                        }
                    } else if matches!(
                        task.status,
                        TdlibDownloadStatus::Queued | TdlibDownloadStatus::Downloading
                    ) && tonal_pill_button(ui, "Cancel", false, resolved).clicked()
                    {
                        state.tdlib.cancel_full_download(&task.task_key);
                    }
                });
            });
        });
        ui.add_space(6.0);
    }
}
