# telegram_page.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

import logging
import os
import threading
from concurrent.futures import ThreadPoolExecutor
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, Gdk, GdkPixbuf, GLib, Gtk, Pango

from .api_client import (
    ApiError,
    TelegramApiClient,
    TelegramChannelItem,
    TelegramProfile,
    TelegramVideoItem,
    download_to_file,
    fetch_cached_image,
)
from .crash_reporting import scrub_sensitive_text
from .media_scanner import format_duration, format_size

logger = logging.getLogger(__name__)
from .preferences import settings
from .storage import (
    clean_telegram_token,
    clear_telegram_token,
    load_auth_secrets,
    resolve_api_base_url,
    save_auth_secrets,
)
from .telegram_mtproto import get_mtproto_proxy
from .ui_helpers import make_page_header


class TelegramPage(Gtk.Box):
    """Strictly token-gated Telegram Cloud & Channels view backed by API URL."""

    def __init__(
        self,
        on_play_stream: Callable[[str, str], None],
        on_toast: Callable[[str], None],
        get_parent_window: Callable[[], Gtk.Window],
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0)
        self.add_css_class("krypton-hub-page")

        self._on_play_stream = on_play_stream
        self._on_toast = on_toast
        self._get_window = get_parent_window

        self._authenticated = False
        self._profile: TelegramProfile | None = None
        self._cloud_mode = "videos"  # "videos" | "channels"
        self._selected_channel: TelegramChannelItem | None = None
        self._videos: list[TelegramVideoItem] = []
        self._channels: list[TelegramChannelItem] = []
        self._search_query = ""
        self._sort_mode = 0
        self._img_pool = ThreadPoolExecutor(max_workers=3, thread_name_prefix="krypton-tg-img")

        self._build_ui()
        self.sync_auth_state()

    def _build_ui(self) -> None:
        self._outer_stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._outer_stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)

        # 1. Token Gate Screen (always shown when unauthenticated)
        self._outer_stack.add_named(self._build_connect_gate(), "connect")

        # 2. Loading indicator during token check
        loading_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        sp = Adw.Spinner()
        sp.set_size_request(40, 40)
        loading_box.append(sp)
        loading_box.append(Gtk.Label(label=_("Verifying Telegram session…")))
        self._outer_stack.add_named(loading_box, "verifying")

        # 3. Authenticated Cloud Screen
        self._outer_stack.add_named(self._build_cloud_screen(), "cloud")

        self.append(self._outer_stack)

    def _build_connect_gate(self) -> Gtk.Widget:
        scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        clamp = Adw.Clamp(maximum_size=520)
        clamp.set_valign(Gtk.Align.CENTER)
        clamp.set_margin_top(24)
        clamp.set_margin_bottom(32)
        clamp.set_margin_start(16)
        clamp.set_margin_end(16)

        card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=16)
        card.add_css_class("krypton-auth-card")

        tg_badge = Gtk.Box(
            width_request=64,
            height_request=64,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        tg_badge.add_css_class("krypton-tg-badge")
        icon = Gtk.Image.new_from_icon_name("krypton-telegram-symbolic")
        icon.set_pixel_size(30)
        icon.set_halign(Gtk.Align.CENTER)
        icon.set_valign(Gtk.Align.CENTER)
        icon.set_hexpand(True)
        icon.set_vexpand(True)
        tg_badge.append(icon)
        card.append(tg_badge)

        title = Gtk.Label(label=_("Access Telegram Cloud"), justify=Gtk.Justification.CENTER)
        title.add_css_class("title-2")
        card.append(title)

        desc = Gtk.Label(
            label=_("Paste your personal Telegram linking token below to unlock your cloud videos and channels."),
            wrap=True,
            justify=Gtk.Justification.CENTER,
        )
        desc.add_css_class("dim-label")
        card.append(desc)

        # 3-step instructions (mirrors Android TelegramConnectScreen)
        steps_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8)
        steps_box.set_margin_top(4)
        step1_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        step1_lbl = Gtk.Label(label="1. " + _("Open Telegram bot:"), xalign=0)
        step1_link = Gtk.LinkButton(
            uri="https://t.me/kryptonplayerbot",
            label="t.me/kryptonplayerbot",
        )
        step1_row.append(step1_lbl)
        step1_row.append(step1_link)
        steps_box.append(step1_row)
        steps_box.append(
            Gtk.Label(
                label="2. " + _("Send /start, /token or /learn to get your linking code"),
                xalign=0,
                wrap=True,
            )
        )
        steps_box.append(
            Gtk.Label(
                label="3. " + _("Paste your linking token below"),
                xalign=0,
                wrap=True,
            )
        )
        card.append(steps_box)

        group = Adw.PreferencesGroup()
        self._token_row = Adw.PasswordEntryRow(title=_("Telegram Linking Token"))
        self._token_row.connect("entry-activated", lambda *_: self._on_link_clicked())
        group.add(self._token_row)
        card.append(group)

        self._gate_error_lbl = Gtk.Label(label="", wrap=True, xalign=0, visible=False)
        self._gate_error_lbl.add_css_class("error")
        card.append(self._gate_error_lbl)

        self._link_btn = Gtk.Button(label=_("Link Account"))
        self._link_btn.add_css_class("suggested-action")
        self._link_btn.add_css_class("pill")
        self._link_btn.connect("clicked", lambda *_: self._on_link_clicked())
        card.append(self._link_btn)

        clamp.set_child(card)
        scroll.set_child(clamp)
        return scroll

    def _build_cloud_screen(self) -> Gtk.Widget:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)

        self._chan_back_btn = Gtk.Button(
            icon_name="krypton-back-symbolic",
            tooltip_text=_("Back to Channels"),
            visible=False,
        )
        self._chan_back_btn.add_css_class("circular")
        self._chan_back_btn.add_css_class("krypton-icon-pill")
        self._chan_back_btn.connect("clicked", lambda *_: self._exit_channel())

        self._search_entry = Gtk.SearchEntry(placeholder_text=_("Search Telegram…"))
        self._search_entry.set_width_chars(18)
        self._search_entry.connect("search-changed", self._on_search_changed)

        sort_model = Gtk.StringList.new([
            _("Recent"),
            _("Name (A–Z)"),
            _("Largest First"),
            _("Duration"),
        ])
        self._sort_dropdown = Gtk.DropDown(model=sort_model, tooltip_text=_("Sort"))
        self._sort_dropdown.add_css_class("krypton-pill-dropdown")
        self._sort_dropdown.connect("notify::selected", self._on_sort_changed)

        self._add_channel_btn = Gtk.Button(
            icon_name="krypton-list-add-symbolic",
            tooltip_text=_("Add Channel"),
            visible=False,
        )
        self._add_channel_btn.add_css_class("circular")
        self._add_channel_btn.add_css_class("krypton-icon-pill")
        self._add_channel_btn.connect("clicked", lambda *_: self._prompt_add_channel())

        refresh_btn = Gtk.Button(
            icon_name="krypton-refresh-symbolic",
            tooltip_text=_("Refresh Telegram"),
        )
        refresh_btn.add_css_class("circular")
        refresh_btn.add_css_class("krypton-icon-pill")
        refresh_btn.connect("clicked", lambda *_: self._fetch_cloud_data())

        disconnect_btn = Gtk.Button(label=_("Disconnect"))
        disconnect_btn.add_css_class("pill")
        disconnect_btn.add_css_class("destructive-action")
        disconnect_btn.connect("clicked", lambda *_: self._disconnect_account())

        toolbar, self._profile_label = make_page_header(
            _("Telegram Cloud"),
            subtitle=_("Stream videos and browse channels from your linked Telegram bot."),
            leading=[self._chan_back_btn],
            actions=[
                self._search_entry,
                self._sort_dropdown,
                self._add_channel_btn,
                refresh_btn,
                disconnect_btn,
            ],
        )
        box.append(toolbar)

        sub_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=2)
        sub_row.add_css_class("krypton-segmented-box")
        sub_row.set_halign(Gtk.Align.START)
        sub_row.set_margin_start(28)
        sub_row.set_margin_end(28)
        sub_row.set_margin_bottom(12)
        self._cloud_vid_btn = Gtk.ToggleButton(label=_("Cloud Videos"), active=True)
        self._cloud_vid_btn.add_css_class("krypton-subnav-tab")
        self._cloud_chan_btn = Gtk.ToggleButton(label=_("Channels"), group=self._cloud_vid_btn)
        self._cloud_chan_btn.add_css_class("krypton-subnav-tab")
        self._cloud_vid_btn.connect("toggled", self._on_cloud_sub_toggled)
        sub_row.append(self._cloud_vid_btn)
        sub_row.append(self._cloud_chan_btn)
        self._cloud_sub_box = sub_row
        box.append(sub_row)

        self._cloud_stack = Gtk.Stack(vexpand=True, hexpand=True)
        c_loading = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        c_sp = Adw.Spinner()
        c_sp.set_size_request(36, 36)
        c_loading.append(c_sp)
        c_loading.append(Gtk.Label(label=_("Loading from Telegram API…")))
        self._cloud_stack.add_named(c_loading, "loading")

        scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        clamp = Adw.Clamp(maximum_size=880, tightening_threshold=640)
        clamp.set_margin_top(6)
        clamp.set_margin_bottom(56)
        clamp.set_margin_start(12)
        clamp.set_margin_end(12)

        self._list_box = Gtk.ListBox(selection_mode=Gtk.SelectionMode.NONE)
        self._list_box.add_css_class("krypton-song-list")
        self._list_box.connect("row-activated", self._on_row_activated)
        clamp.set_child(self._list_box)
        scroll.set_child(clamp)
        self._cloud_stack.add_named(scroll, "list")

        self._cloud_empty = Adw.StatusPage(
            icon_name="krypton-cloud-symbolic",
            title=_("Nothing Here Yet"),
            description=_("Send videos to @kryptonplayerbot or add a channel."),
        )
        self._cloud_stack.add_named(self._cloud_empty, "empty")

        box.append(self._cloud_stack)
        return box

    def sync_auth_state(self) -> None:
        """Keep Telegram strictly locked until a valid token verifies against built-in backend."""
        secrets = load_auth_secrets()
        token = secrets.get("telegram_token", "").strip()
        api_url = resolve_api_base_url()

        if not token or not api_url:
            self._authenticated = False
            self._outer_stack.set_visible_child_name("connect")
            return

        self._outer_stack.set_visible_child_name("verifying")
        client = TelegramApiClient(api_url, token, secrets.get("api_client_key", ""))

        def worker() -> None:
            try:
                profile = client.verify_token()
                GLib.idle_add(self._on_session_verified, profile)
            except Exception as err:
                GLib.idle_add(self._on_session_failed, str(err))

        threading.Thread(target=worker, daemon=True, name="krypton-tg-verify").start()

    def _on_link_clicked(self) -> None:
        api_url = resolve_api_base_url()
        secrets = load_auth_secrets()
        client_key = secrets.get("api_client_key", "")
        token = clean_telegram_token(self._token_row.get_text())

        if not api_url:
            self._show_gate_error(_("Built-in backend URL is not bundled in this local build. Install the official Snap/Flatpak release build."))
            return
        if not token:
            self._show_gate_error(_("Paste your Telegram linking token from @kryptonplayerbot."))
            return

        self._gate_error_lbl.set_visible(False)
        self._link_btn.set_sensitive(False)
        self._link_btn.set_label(_("Verifying…"))

        client = TelegramApiClient(api_url, token, client_key)

        def worker() -> None:
            try:
                profile = client.verify_token()
                GLib.idle_add(self._complete_linking, token, profile)
            except Exception as err:
                GLib.idle_add(self._fail_linking, str(err))

        threading.Thread(target=worker, daemon=True, name="krypton-tg-link").start()

    def _show_gate_error(self, msg: str) -> None:
        self._gate_error_lbl.set_text(msg)
        self._gate_error_lbl.set_visible(True)

    def _complete_linking(
        self,
        token: str,
        profile: TelegramProfile,
    ) -> bool:
        settings.set_string("telegram-username", profile.username)
        settings.set_string("telegram-first-name", profile.first_name)
        save_auth_secrets({"telegram_token": token})
        self._token_row.set_text("")
        self._link_btn.set_sensitive(True)
        self._link_btn.set_label(_("Link Account"))
        self._on_session_verified(profile)
        self._on_toast(_("Telegram Cloud linked successfully"))
        return False

    def _fail_linking(self, err_msg: str) -> bool:
        self._link_btn.set_sensitive(True)
        self._link_btn.set_label(_("Link Account"))
        self._show_gate_error(err_msg)
        return False

    def _on_session_verified(self, profile: TelegramProfile) -> bool:
        self._authenticated = True
        self._profile = profile
        if profile.stream_config is not None:
            sc = profile.stream_config
            get_mtproto_proxy().configure(sc.bot_token, sc.api_id, sc.api_hash)
            logger.info(
                "Telegram session verified (@%s); MTProto stream_config active (api_id=%d)",
                profile.username or profile.first_name or "user",
                sc.api_id,
            )
        else:
            logger.warning(
                "Telegram session verified (@%s) without MTProto stream_config; HTTP fallback only",
                profile.username or profile.first_name or "user",
            )
        label = profile.first_name or (f"@{profile.username}" if profile.username else _("Telegram Cloud"))
        self._profile_label.set_text(label)
        self._outer_stack.set_visible_child_name("cloud")
        self._fetch_cloud_data()
        return False

    def _on_session_failed(self, err_msg: str) -> bool:
        logger.warning("Telegram session check failed: %s", scrub_sensitive_text(err_msg))
        self._authenticated = False
        self._outer_stack.set_visible_child_name("connect")
        self._show_gate_error(err_msg)
        return False

    def _disconnect_account(self) -> None:
        clear_telegram_token()
        get_mtproto_proxy().reset()
        settings.set_string("telegram-username", "")
        settings.set_string("telegram-first-name", "")
        self._authenticated = False
        self._videos.clear()
        self._channels.clear()
        self._selected_channel = None
        self._gate_error_lbl.set_visible(False)
        self._outer_stack.set_visible_child_name("connect")
        self._on_toast(_("Disconnected from Telegram Cloud"))

    def _active_client(self) -> TelegramApiClient | None:
        secrets = load_auth_secrets()
        api_url = resolve_api_base_url()
        token = secrets.get("telegram_token", "").strip()
        if not api_url or not token:
            return None
        return TelegramApiClient(api_url, token, secrets.get("api_client_key", ""))

    def _fetch_cloud_data(self) -> None:
        client = self._active_client()
        if not client:
            self._disconnect_account()
            return
        self._cloud_stack.set_visible_child_name("loading")
        sel_chan = self._selected_channel
        mode = self._cloud_mode

        def worker() -> None:
            try:
                if sel_chan is not None:
                    vids = client.get_channel_videos(
                        sel_chan.channel_id,
                        channel_username=sel_chan.username,
                    )
                    logger.info(
                        "Telegram channel %s loaded %d videos",
                        sel_chan.username or sel_chan.channel_id,
                        len(vids),
                    )
                    GLib.idle_add(self._apply_videos, vids, None)
                elif mode == "channels":
                    chans = client.get_channels()
                    logger.info("Telegram Cloud loaded %d channels", len(chans))
                    GLib.idle_add(self._apply_channels, chans, None)
                else:
                    vids = client.get_videos()
                    logger.info("Telegram Cloud loaded %d items", len(vids))
                    GLib.idle_add(self._apply_videos, vids, None)
            except Exception as err:
                logger.warning("Telegram Cloud fetch failed: %s", scrub_sensitive_text(str(err)))
                GLib.idle_add(self._apply_fetch_error, str(err))

        threading.Thread(target=worker, daemon=True, name="krypton-tg-fetch").start()

    def _apply_fetch_error(self, err_msg: str) -> bool:
        self._clear_list()
        self._cloud_empty.set_title(_("API Error"))
        self._cloud_empty.set_description(err_msg)
        self._cloud_stack.set_visible_child_name("empty")
        return False

    def _apply_videos(self, vids: list[TelegramVideoItem], _err: str | None) -> bool:
        self._videos = vids
        self._render_cloud_list()
        return False

    def _apply_channels(self, chans: list[TelegramChannelItem], _err: str | None) -> bool:
        self._channels = chans
        self._render_cloud_list()
        return False

    def _on_cloud_sub_toggled(self, btn: Gtk.ToggleButton) -> None:
        self._cloud_mode = "videos" if btn.get_active() else "channels"
        self._selected_channel = None
        self._fetch_cloud_data()

    def _on_search_changed(self, entry: Gtk.SearchEntry) -> None:
        self._search_query = entry.get_text().strip().lower()
        self._render_cloud_list()

    def _on_sort_changed(self, dd: Gtk.DropDown, _gp) -> None:
        self._sort_mode = dd.get_selected()
        self._render_cloud_list()

    def _exit_channel(self) -> None:
        self._selected_channel = None
        self._fetch_cloud_data()

    def _clear_list(self) -> None:
        while True:
            r = self._list_box.get_row_at_index(0)
            if r is None:
                break
            self._list_box.remove(r)

    def _render_cloud_list(self) -> None:
        self._clear_list()
        q = self._search_query

        if self._selected_channel is not None:
            self._chan_back_btn.set_visible(True)
            self._cloud_sub_box.set_visible(False)
            self._add_channel_btn.set_visible(False)
            self._profile_label.set_text(self._selected_channel.title)
        else:
            self._chan_back_btn.set_visible(False)
            self._cloud_sub_box.set_visible(True)
            self._add_channel_btn.set_visible(self._cloud_mode == "channels")
            prof_name = (
                self._profile.first_name
                if self._profile and self._profile.first_name
                else (f"@{self._profile.username}" if self._profile and self._profile.username else _("Telegram Cloud"))
            )
            self._profile_label.set_text(prof_name)

        if self._cloud_mode == "channels" and self._selected_channel is None:
            chans = [c for c in self._channels if not q or q in c.title.lower() or q in c.username.lower()]
            if not chans:
                self._cloud_empty.set_title(_("No Channels Connected"))
                self._cloud_empty.set_description(_("Click + Add Channel to connect a Telegram channel."))
                self._cloud_stack.set_visible_child_name("empty")
                return
            for ch in chans:
                self._list_box.append(self._make_channel_row(ch))
            self._cloud_stack.set_visible_child_name("list")
            return

        vids = [v for v in self._videos if not q or q in v.title.lower()]
        if self._sort_mode == 1:
            vids.sort(key=lambda v: v.title.lower())
        elif self._sort_mode == 2:
            vids.sort(key=lambda v: v.file_size, reverse=True)
        elif self._sort_mode == 3:
            vids.sort(key=lambda v: v.duration_sec, reverse=True)

        if not vids:
            self._cloud_empty.set_title(_("No Telegram Videos"))
            self._cloud_empty.set_description(_("Forward or upload media to your bot, then click Refresh."))
            self._cloud_stack.set_visible_child_name("empty")
            return

        client = self._active_client()
        headers = {"X-Arch-Client-Key": client.client_key} if client and client.client_key else None

        for v in vids:
            self._list_box.append(self._make_video_row(v, headers))
        self._cloud_stack.set_visible_child_name("list")

    def _make_channel_row(self, ch: TelegramChannelItem) -> Gtk.ListBoxRow:
        row = Gtk.ListBoxRow()
        row._channel = ch  # type: ignore[attr-defined]
        box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
        box.set_margin_start(12)
        box.set_margin_end(12)
        box.set_margin_top(8)
        box.set_margin_bottom(8)

        icon = Gtk.Image.new_from_icon_name("krypton-cloud-symbolic")
        icon.set_pixel_size(24)
        box.append(icon)

        text_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2, hexpand=True)
        title = Gtk.Label(label=ch.title, xalign=0, ellipsize=Pango.EllipsizeMode.END)
        title.add_css_class("heading")
        sub_txt = f"@{ch.username} • {ch.video_count} videos" if ch.username else f"{ch.video_count} videos"
        sub = Gtk.Label(label=sub_txt, xalign=0)
        sub.add_css_class("caption")
        sub.add_css_class("dim-label")
        text_box.append(title)
        text_box.append(sub)
        box.append(text_box)

        rm_btn = Gtk.Button(icon_name="krypton-delete-symbolic", tooltip_text=_("Remove Channel"))
        rm_btn.add_css_class("flat")
        rm_btn.add_css_class("circular")
        rm_btn.connect("clicked", lambda *_, cid=ch.channel_id: self._remove_channel(cid))
        box.append(rm_btn)

        box.append(Gtk.Image.new_from_icon_name("krypton-forward-symbolic"))
        row.set_child(box)
        return row

    def _make_video_row(self, v: TelegramVideoItem, headers: dict[str, str] | None) -> Gtk.ListBoxRow:
        row = Gtk.ListBoxRow()
        row._tg_video = v  # type: ignore[attr-defined]
        box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
        box.set_margin_start(12)
        box.set_margin_end(12)
        box.set_margin_top(8)
        box.set_margin_bottom(8)

        t_clamp = Adw.Clamp(
            maximum_size=96,
            tightening_threshold=96,
            valign=Gtk.Align.CENTER,
            hexpand=False,
            vexpand=False,
        )
        t_frame = Gtk.Frame(hexpand=False, vexpand=False, valign=Gtk.Align.CENTER)
        t_frame.add_css_class("krypton-thumb-box")
        t_frame.set_overflow(Gtk.Overflow.HIDDEN)
        t_frame.set_size_request(96, 54)
        t_stack = Gtk.Stack(hexpand=False, vexpand=False)
        t_stack.set_size_request(96, 54)
        t_stack.add_named(Gtk.Image.new_from_icon_name("krypton-video-x-generic-symbolic"), "icon")
        pic = Gtk.Picture(can_shrink=True, hexpand=False, vexpand=False, content_fit=Gtk.ContentFit.COVER)
        pic.set_size_request(96, 54)
        t_stack.add_named(pic, "pic")
        t_frame.set_child(t_stack)
        t_clamp.set_child(t_frame)
        box.append(t_clamp)

        text_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=3, hexpand=True)
        title = Gtk.Label(label=v.title, xalign=0, ellipsize=Pango.EllipsizeMode.END)
        title.add_css_class("heading")
        parts = []
        if v.width > 0 and v.height > 0:
            parts.append(f"{v.width}×{v.height}")
        dur = format_duration(v.duration_sec)
        if dur:
            parts.append(dur)
        if v.file_size > 0:
            parts.append(format_size(v.file_size))
        sub = Gtk.Label(label=" • ".join(parts) or v.mime_type, xalign=0, ellipsize=Pango.EllipsizeMode.END)
        sub.add_css_class("caption")
        sub.add_css_class("dim-label")
        text_box.append(title)
        text_box.append(sub)
        box.append(text_box)

        dl_btn = Gtk.Button(icon_name="krypton-download-symbolic", tooltip_text=_("Download"))
        dl_btn.add_css_class("circular")
        dl_btn.add_css_class("krypton-icon-pill")
        dl_btn.connect("clicked", lambda *_, vid=v: self._download_video(vid))
        box.append(dl_btn)

        play_btn = Gtk.Button(icon_name="krypton-playback-start-symbolic", tooltip_text=_("Stream Video"))
        play_btn.add_css_class("circular")
        play_btn.add_css_class("suggested-action")
        play_btn.connect("clicked", lambda *_, vid=v: self._play_video(vid))
        box.append(play_btn)

        row.set_child(box)

        if v.thumb_url and v.thumb_url.startswith(("http://", "https://")):
            def load_thumb():
                p = fetch_cached_image(v.thumb_url, headers=headers)
                if p:
                    def set_pic():
                        try:
                            pb = GdkPixbuf.Pixbuf.new_from_file_at_scale(p, 192, 108, True)
                            pic.set_paintable(Gdk.Texture.new_for_pixbuf(pb))
                            t_stack.set_visible_child_name("pic")
                        except GLib.Error:
                            pass
                        return False
                    GLib.idle_add(set_pic)
            self._img_pool.submit(load_thumb)

        return row

    def _on_row_activated(self, _lb: Gtk.ListBox, row: Gtk.ListBoxRow) -> None:
        ch = getattr(row, "_channel", None)
        if ch is not None:
            self._selected_channel = ch
            self._fetch_cloud_data()
            return
        v = getattr(row, "_tg_video", None)
        if v is not None:
            self._play_video(v)

    def _resolve_playable_url(self, video: TelegramVideoItem) -> str:
        client = self._active_client()
        headers = (
            {"X-Arch-Client-Key": client.client_key}
            if client and client.client_key
            else None
        )
        return get_mtproto_proxy().resolve_stream_url(video, headers=headers)

    def _play_video(self, video: TelegramVideoItem) -> None:
        url = self._resolve_playable_url(video)
        logger.info(
            "Telegram play title=%r msg_id=%d size=%d url=%s",
            video.title,
            video.message_id,
            video.file_size,
            scrub_sensitive_text(url),
        )
        self._on_play_stream(url, video.title)

    def _prompt_add_channel(self) -> None:
        dialog = Adw.AlertDialog(
            heading=_("Add Telegram Channel"),
            body=_("Enter the channel username (e.g. @channelname) or t.me link."),
        )
        entry = Gtk.Entry(placeholder_text="@channelname")
        dialog.set_extra_child(entry)
        dialog.add_response("cancel", _("Cancel"))
        dialog.add_response("add", _("Add"))
        dialog.set_response_appearance("add", Adw.ResponseAppearance.SUGGESTED)

        def on_resp(_d: Adw.AlertDialog, resp: str) -> None:
            if resp != "add":
                return
            username = entry.get_text().strip()
            client = self._active_client()
            if not client or not username:
                return

            def work():
                try:
                    client.add_channel(username)
                    GLib.idle_add(lambda: (self._on_toast(_("Channel added")), self._fetch_cloud_data()) and False)
                except ApiError as err:
                    GLib.idle_add(self._on_toast, str(err))

            threading.Thread(target=work, daemon=True).start()

        dialog.connect("response", on_resp)
        dialog.present(self._get_window())

    def _remove_channel(self, channel_id: int) -> None:
        client = self._active_client()
        if not client:
            return

        def work():
            try:
                client.remove_channel(channel_id)
                GLib.idle_add(lambda: (self._on_toast(_("Channel removed")), self._fetch_cloud_data()) and False)
            except ApiError as err:
                GLib.idle_add(self._on_toast, str(err))

        threading.Thread(target=work, daemon=True).start()

    def _download_video(self, video: TelegramVideoItem) -> None:
        client = self._active_client()
        if not client:
            return
        dl_dir = GLib.get_user_special_dir(GLib.UserDirectory.DIRECTORY_DOWNLOAD) or os.path.expanduser("~/Downloads")
        dest = os.path.join(dl_dir, "Krypton Player", os.path.basename(video.title) or f"{video.file_id}.mp4")
        source_url = self._resolve_playable_url(video)
        self._on_toast(_("Downloading {name}…").format(name=video.title))

        def work():
            try:
                download_to_file(source_url, dest, client_key=client.client_key)
                GLib.idle_add(self._on_toast, _("Saved to {path}").format(path=dest))
            except Exception as err:
                GLib.idle_add(self._on_toast, _("Download failed: {err}").format(err=err))

        threading.Thread(target=work, daemon=True).start()

    def can_go_back(self) -> bool:
        return self._selected_channel is not None

    def navigate_up(self) -> None:
        self._exit_channel()

    def set_search_query(self, query: str) -> None:
        if hasattr(self, "_search_entry"):
            self._search_entry.set_text(query)
