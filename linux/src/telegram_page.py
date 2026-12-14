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

import inspect
import json
import logging
import os
import random
import threading
import time
import urllib.parse
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field
from gettext import gettext as _
from typing import Any, Callable

from gi.repository import Adw, Gdk, GLib, Gtk, Pango

from . import api_client as _api_client_mod
from .api_client import (
    ApiError,
    TelegramApiClient,
    TelegramChannelItem,
    TelegramProfile,
    TelegramVideoItem,
    download_to_file,
)
from .crash_reporting import scrub_sensitive_text
from .media_scanner import format_duration, format_size
from .preferences import settings
from .storage import (
    clean_telegram_token,
    clear_telegram_token,
    load_auth_secrets,
    resolve_api_base_url,
    save_auth_secrets,
)
from .telegram_mtproto import get_mtproto_proxy
from .ui_helpers import (
    load_texture_from_file_or_cache,
    make_screenbox_card,
    reveal_in_file_manager,
)
from .utils import CONFIG_DIR

logger = logging.getLogger(__name__)


def _has_setting_key(key: str) -> bool:
    try:
        schema = settings.get_property("settings-schema")
        return bool(schema is not None and schema.has_key(key))
    except Exception:
        return False


def _safe_get_setting(key: str, default: str = "") -> str:
    if not _has_setting_key(key):
        return default
    try:
        return settings.get_string(key) or default
    except Exception:
        return default


def _safe_set_setting(key: str, value: str) -> None:
    if not _has_setting_key(key):
        return
    try:
        settings.set_string(key, value or "")
    except Exception:
        pass


def _attr_or_key(obj: Any, key: str, default: Any = None) -> Any:
    if obj is None:
        return default
    if isinstance(obj, dict):
        return obj.get(key, default)
    return getattr(obj, key, default)


def _format_compact_count(count: int) -> str:
    n = int(count or 0)
    if n >= 1_000_000:
        return f"{n / 1_000_000:.1f}M".replace(".0M", "M")
    if n >= 1_000:
        return f"{n / 1_000:.1f}K".replace(".0K", "K")
    return str(n)


def _resolve_image_src(
    raw_src: str,
    api_base_url: str = "",
    *,
    is_image: bool = False,
    stream_url: str = "",
) -> str:
    """Resolve Telegram URL, relative API path, thumb_file_id, or base64 photo safely."""
    fn = getattr(_api_client_mod, "resolve_telegram_image_src", None)
    if callable(fn):
        try:
            return str(
                fn(raw_src, api_base_url, is_image=is_image, stream_url=stream_url) or ""
            )
        except TypeError:
            try:
                return str(fn(raw_src, api_base_url) or "")
            except Exception:
                pass
        except Exception:
            pass

    src = str(raw_src or "").strip()
    if not src:
        return stream_url if is_image else ""
    if src.startswith(("http://", "https://", "data:image")):
        return src
    if src.startswith("/9j/") or src.startswith("iVBOR") or (
        len(src) > 80 and "/" not in src[:24] and " " not in src
    ):
        return f"data:image/jpeg;base64,{src}"
    if api_base_url:
        base = api_base_url.rstrip("/")
        if src.startswith("/"):
            return f"{base}{src}"
        return f"{base}/api/thumbnail/{urllib.parse.quote(src)}"
    return ""


def _build_avatar_circle(
    size: int,
    fallback_text: str = "T",
    fallback_icon: str = "",
) -> tuple[Gtk.Frame, Gtk.Label | Gtk.Image, Gtk.Picture]:
    """Build a crisp circular avatar frame with fallback initial/icon and async Gtk.Picture."""
    frame = Gtk.Frame(
        width_request=size,
        height_request=size,
        hexpand=False,
        vexpand=False,
        valign=Gtk.Align.CENTER,
        halign=Gtk.Align.CENTER,
        overflow=Gtk.Overflow.HIDDEN,
    )
    frame.add_css_class("krypton-avatar-circle")

    overlay = Gtk.Overlay(width_request=size, height_request=size)
    overlay.add_css_class("krypton-sidebar-avatar")

    if fallback_icon:
        fallback_w: Gtk.Label | Gtk.Image = Gtk.Image(
            icon_name=fallback_icon,
            pixel_size=max(16, size // 2),
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
    else:
        ch = (fallback_text or "T").strip()[:1].upper() or "T"
        fallback_w = Gtk.Label(
            label=ch,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        fallback_w.add_css_class("title-3" if size >= 48 else "heading")
    overlay.set_child(fallback_w)

    pic = Gtk.Picture(
        can_shrink=True,
        content_fit=Gtk.ContentFit.COVER,
        width_request=size,
        height_request=size,
        visible=False,
    )
    overlay.add_overlay(pic)
    frame.set_child(overlay)
    return frame, fallback_w, pic


@dataclass
class _ChannelPostEntry:
    post_id: str
    channel_id: int
    message_id: int
    post_type: str  # "video" | "photo" | "album" | "document" | "audio" | "text"
    caption: str = ""
    date: str = ""
    views: int = 0
    primary_item: TelegramVideoItem | None = None
    album_items: list[TelegramVideoItem] = field(default_factory=list)


class TelegramPage(Gtk.Box):
    """Netflix + Android Mochi style Telegram Cloud & Channels view."""

    _POSTS_PAGE_SIZE = 30

    def __init__(
        self,
        on_play_stream: Callable[[str, str], None],
        on_toast: Callable[[str], None],
        get_parent_window: Callable[[], Gtk.Window],
        on_auth_changed: Callable[[], None] | None = None,
        on_nav_changed: Callable[[], None] | None = None,
        on_profile_updated: Callable[[TelegramProfile | None], None] | None = None,
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)
        self.add_css_class("krypton-hub-page")

        self._on_play_stream = on_play_stream
        self._on_toast = on_toast
        self._get_window = get_parent_window
        self._on_auth_changed = on_auth_changed
        self._on_nav_changed = on_nav_changed
        self._on_profile_updated = on_profile_updated

        self._authenticated = False
        self._active_token = ""
        self._profile: TelegramProfile | None = None
        self._cloud_mode = "videos"  # "videos" | "channels"
        self._my_cloud_filter = "all"  # "all" | "videos" | "photos" | "downloaded"
        self._grid_mode = False
        self._search_query = ""
        self._sort_mode = 0

        self._videos: list[TelegramVideoItem] = []
        self._channels: list[TelegramChannelItem] = []
        self._selected_channel: TelegramChannelItem | None = None
        self._channel_posts: list[_ChannelPostEntry] = []
        self._channel_stats: dict[str, int] = {}
        self._channel_post_type: str | None = None
        self._channel_posts_can_load_more = False

        self._downloading_ids: set[str] = set()
        self._fetch_gen = 0
        self._channel_gen = 0
        self._img_pool = ThreadPoolExecutor(max_workers=4, thread_name_prefix="krypton-tg-img")

        self._build_ui()
        self.sync_auth_state()

    def _build_ui(self) -> None:
        self._outer_stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._outer_stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)

        # 1. Token Gate Screen
        self._outer_stack.add_named(self._build_connect_gate(), "connect")

        # 2. Verifying Session Screen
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
        root = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)

        # Top Switcher & Search Strip
        top_bar = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=10,
            margin_start=24,
            margin_end=24,
            margin_top=14,
            margin_bottom=10,
        )

        self._chan_back_btn = Gtk.Button(
            icon_name="krypton-back-symbolic",
            tooltip_text=_("Back to Channels"),
            visible=False,
        )
        self._chan_back_btn.add_css_class("circular")
        self._chan_back_btn.add_css_class("krypton-icon-pill")
        self._chan_back_btn.connect("clicked", lambda *_: self._exit_channel())
        top_bar.append(self._chan_back_btn)

        sub_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=2)
        sub_row.add_css_class("krypton-segmented-box")
        self._cloud_vid_btn = Gtk.ToggleButton(label=_("My Cloud"), active=True)
        self._cloud_vid_btn.add_css_class("krypton-subnav-tab")
        self._cloud_chan_btn = Gtk.ToggleButton(label=_("Channels"), group=self._cloud_vid_btn)
        self._cloud_chan_btn.add_css_class("krypton-subnav-tab")
        self._cloud_vid_btn.connect("toggled", self._on_cloud_sub_toggled)
        self._cloud_chan_btn.connect("toggled", self._on_cloud_sub_toggled)
        sub_row.append(self._cloud_vid_btn)
        sub_row.append(self._cloud_chan_btn)
        self._cloud_sub_box = sub_row
        top_bar.append(sub_row)

        top_bar.append(Gtk.Box(hexpand=True))

        self._search_entry = Gtk.SearchEntry(placeholder_text=_("Search Telegram…"))
        self._search_entry.set_width_chars(20)
        self._search_entry.connect("search-changed", self._on_search_changed)
        top_bar.append(self._search_entry)

        self._add_channel_btn = Gtk.Button(visible=False, tooltip_text=_("Add Channel"))
        self._add_channel_btn.add_css_class("pill")
        self._add_channel_btn.add_css_class("suggested-action")
        add_ch_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        add_ch_inner.append(Gtk.Image.new_from_icon_name("krypton-list-add-symbolic"))
        add_ch_inner.append(Gtk.Label(label=_("Add Channel")))
        self._add_channel_btn.set_child(add_ch_inner)
        self._add_channel_btn.connect("clicked", lambda *_: self._prompt_add_channel())
        top_bar.append(self._add_channel_btn)

        root.append(top_bar)

        # Stack switching cleanly between My Cloud, Channels Hub, and Channel Feed
        self._cloud_view_stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._cloud_view_stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)
        self._cloud_view_stack.add_named(self._build_my_cloud_page(), "my_cloud")
        self._cloud_view_stack.add_named(self._build_channels_hub_page(), "channels_hub")
        self._cloud_view_stack.add_named(self._build_channel_feed_page(), "channel_feed")

        root.append(self._cloud_view_stack)
        return root

    def _build_hero_banner(self) -> Gtk.Widget:
        hero = Gtk.Overlay()
        hero.add_css_class("krypton-tg-hero")
        hero.set_size_request(-1, 280)
        hero.set_overflow(Gtk.Overflow.HIDDEN)

        # Full-bleed backdrop + fallback watermark
        bg_box = Gtk.Overlay(hexpand=True, vexpand=True)
        bg_box.set_size_request(-1, 280)

        fallback_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            halign=Gtk.Align.FILL,
            valign=Gtk.Align.FILL,
            hexpand=True,
            vexpand=True,
        )
        fallback_wm = Gtk.Image(
            icon_name="krypton-telegram-symbolic",
            pixel_size=118,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            hexpand=True,
            vexpand=True,
        )
        fallback_wm.set_opacity(0.08)
        fallback_box.append(fallback_wm)
        self._hero_fallback_box = fallback_box
        bg_box.set_child(fallback_box)

        bg_pic = Gtk.Picture(
            can_shrink=True,
            content_fit=Gtk.ContentFit.COVER,
            hexpand=True,
            vexpand=True,
            visible=False,
        )
        self._hero_bg_pic = bg_pic
        bg_box.add_overlay(bg_pic)
        hero.set_child(bg_box)

        # Dark Netflix scrim fading cleanly into #0a0a0d
        scrim = Gtk.Box(hexpand=True, vexpand=True)
        scrim.add_css_class("krypton-tg-hero-scrim")
        scrim.set_can_target(False)
        hero.add_overlay(scrim)

        # Bottom-left foreground hero identity + stats + CTA pills
        fg = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=14,
            halign=Gtk.Align.FILL,
            valign=Gtk.Align.END,
            margin_start=28,
            margin_end=28,
            margin_bottom=22,
            margin_top=24,
        )

        id_row = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=14,
            valign=Gtk.Align.CENTER,
        )
        av_frame, av_fallback, av_pic = _build_avatar_circle(54, "T")
        self._hero_avatar_fallback = av_fallback
        self._hero_avatar_pic = av_pic
        id_row.append(av_frame)

        title_col = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=4,
            hexpand=True,
            valign=Gtk.Align.CENTER,
        )
        self._hero_title_lbl = Gtk.Label(
            label=_("Telegram Cloud"),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._hero_title_lbl.add_css_class("krypton-hero-title")
        title_col.append(self._hero_title_lbl)

        stats_row = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=6,
            valign=Gtk.Align.CENTER,
        )
        stats_icon = Gtk.Image(icon_name="krypton-telegram-symbolic", pixel_size=14)
        stats_icon.set_opacity(0.85)
        self._hero_stats_lbl = Gtk.Label(
            label=_("Telegram Cloud • 0 videos • 0 offline"),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._hero_stats_lbl.add_css_class("krypton-hero-overview")
        stats_row.append(stats_icon)
        stats_row.append(self._hero_stats_lbl)
        title_col.append(stats_row)
        id_row.append(title_col)
        fg.append(id_row)

        # CTA Pills Row
        cta_row = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=10,
            valign=Gtk.Align.CENTER,
        )

        self._hero_play_btn = Gtk.Button(sensitive=False)
        self._hero_play_btn.add_css_class("pill")
        self._hero_play_btn.add_css_class("krypton-hero-cta")
        play_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        play_inner.append(Gtk.Image.new_from_icon_name("krypton-playback-start-symbolic"))
        play_inner.append(Gtk.Label(label=_("Play")))
        self._hero_play_btn.set_child(play_inner)
        self._hero_play_btn.connect("clicked", lambda *_: self._on_hero_play())
        cta_row.append(self._hero_play_btn)

        self._hero_shuffle_btn = Gtk.Button(
            icon_name="krypton-playlist-shuffle-symbolic",
            tooltip_text=_("Shuffle Play"),
            sensitive=False,
        )
        self._hero_shuffle_btn.add_css_class("circular")
        self._hero_shuffle_btn.add_css_class("krypton-hero-secondary")
        self._hero_shuffle_btn.connect("clicked", lambda *_: self._on_hero_shuffle())
        cta_row.append(self._hero_shuffle_btn)

        refresh_btn = Gtk.Button(
            icon_name="krypton-refresh-symbolic",
            tooltip_text=_("Refresh Cloud"),
        )
        refresh_btn.add_css_class("circular")
        refresh_btn.add_css_class("krypton-hero-secondary")
        refresh_btn.connect("clicked", lambda *_: self._fetch_cloud_data(force=True))
        cta_row.append(refresh_btn)

        disconnect_btn = Gtk.Button(label=_("Disconnect"))
        disconnect_btn.add_css_class("pill")
        disconnect_btn.add_css_class("destructive-action")
        disconnect_btn.connect("clicked", lambda *_: self._disconnect_account())
        cta_row.append(disconnect_btn)

        fg.append(cta_row)
        hero.add_overlay(fg)
        return hero

    def _build_continue_card(self) -> Gtk.Widget:
        card = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=10,
            visible=False,
        )
        card.add_css_class("krypton-tg-continue-card")
        self._continue_card = card

        inner = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=8,
            margin_top=12,
            margin_bottom=12,
            margin_start=14,
            margin_end=14,
        )

        top_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        self._cont_eyebrow_lbl = Gtk.Label(label=_("Latest upload"), xalign=0, hexpand=True)
        self._cont_eyebrow_lbl.add_css_class("caption")
        self._cont_eyebrow_lbl.add_css_class("heading")
        self._cont_size_lbl = Gtk.Label(label="", xalign=1)
        self._cont_size_lbl.add_css_class("caption")
        self._cont_size_lbl.add_css_class("dim-label")
        top_row.append(self._cont_eyebrow_lbl)
        top_row.append(self._cont_size_lbl)
        inner.append(top_row)

        body_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12, valign=Gtk.Align.CENTER)

        t_frame = Gtk.Frame(
            width_request=64,
            height_request=44,
            hexpand=False,
            vexpand=False,
            valign=Gtk.Align.CENTER,
            overflow=Gtk.Overflow.HIDDEN,
        )
        t_frame.add_css_class("krypton-thumb-box")
        t_overlay = Gtk.Overlay(width_request=64, height_request=44)
        self._cont_ph_icon = Gtk.Image(
            icon_name="krypton-video-placeholder-symbolic",
            pixel_size=20,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        self._cont_ph_icon.set_opacity(0.55)
        t_overlay.set_child(self._cont_ph_icon)
        self._cont_pic = Gtk.Picture(
            can_shrink=True,
            content_fit=Gtk.ContentFit.COVER,
            width_request=64,
            height_request=44,
            visible=False,
        )
        t_overlay.add_overlay(self._cont_pic)
        t_frame.set_child(t_overlay)
        body_row.append(t_frame)

        text_col = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2, hexpand=True)
        self._cont_title_lbl = Gtk.Label(
            label="",
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._cont_title_lbl.add_css_class("heading")
        self._cont_sub_lbl = Gtk.Label(
            label="",
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._cont_sub_lbl.add_css_class("caption")
        self._cont_sub_lbl.add_css_class("dim-label")
        text_col.append(self._cont_title_lbl)
        text_col.append(self._cont_sub_lbl)
        body_row.append(text_col)

        # Make thumbnail + text clickable to play
        click_area = Gtk.GestureClick(button=1)
        click_area.connect("released", lambda _g, n, _x, _y: self._on_continue_play() if n >= 1 else None)
        text_col.add_controller(click_area)

        self._cont_play_btn = Gtk.Button(
            icon_name="krypton-playback-start-symbolic",
            tooltip_text=_("Play"),
            valign=Gtk.Align.CENTER,
        )
        self._cont_play_btn.add_css_class("circular")
        self._cont_play_btn.add_css_class("suggested-action")
        self._cont_play_btn.connect("clicked", lambda *_: self._on_continue_play())
        body_row.append(self._cont_play_btn)

        self._cont_dl_btn = Gtk.Button(
            icon_name="krypton-download-symbolic",
            tooltip_text=_("Download"),
            valign=Gtk.Align.CENTER,
        )
        self._cont_dl_btn.add_css_class("circular")
        self._cont_dl_btn.add_css_class("krypton-icon-pill")
        self._cont_dl_btn.connect("clicked", lambda *_: self._on_continue_download())
        body_row.append(self._cont_dl_btn)

        inner.append(body_row)
        card.append(inner)
        return card

    def _build_my_cloud_page(self) -> Gtk.Widget:
        scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        scroll_body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0, margin_bottom=64)
        scroll_body.append(self._build_hero_banner())

        clamp = Adw.Clamp(maximum_size=1240, tightening_threshold=720)
        clamp.set_margin_start(24)
        clamp.set_margin_end(24)
        clamp.set_margin_top(16)

        inner = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14)
        inner.append(self._build_continue_card())

        # Filter Chips + Sort + Grid/List Controls Bar
        controls_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10)

        chips_scroll = Gtk.ScrolledWindow(hexpand=True)
        chips_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
        chips_scroll.set_propagate_natural_height(True)
        chips_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)

        self._my_cloud_chip_btns: dict[str, Gtk.ToggleButton] = {}
        chip_defs = [
            ("all", _("All (0)")),
            ("videos", _("Videos (0)")),
            ("photos", _("Photos (0)")),
            ("downloaded", _("Downloaded (0)")),
        ]
        chip_head: Gtk.ToggleButton | None = None
        for mode, lbl in chip_defs:
            btn = Gtk.ToggleButton(label=lbl)
            btn.add_css_class("pill")
            btn.add_css_class("krypton-tg-chip")
            if chip_head is None:
                chip_head = btn
                btn.set_active(True)
            else:
                btn.set_group(chip_head)
            btn.connect("toggled", self._on_my_cloud_filter_toggled, mode)
            self._my_cloud_chip_btns[mode] = btn
            chips_box.append(btn)

        chips_scroll.set_child(chips_box)
        controls_row.append(chips_scroll)

        sort_model = Gtk.StringList.new([
            _("Newest"),
            _("Name A–Z"),
            _("Largest"),
            _("Longest"),
        ])
        self._sort_dropdown = Gtk.DropDown(model=sort_model, tooltip_text=_("Sort"))
        self._sort_dropdown.add_css_class("krypton-pill-dropdown")
        self._sort_dropdown.connect("notify::selected", self._on_sort_changed)
        controls_row.append(self._sort_dropdown)

        self._view_toggle_btn = Gtk.Button(
            icon_name="krypton-view-grid-symbolic",
            tooltip_text=_("Switch Grid / List View"),
        )
        self._view_toggle_btn.add_css_class("circular")
        self._view_toggle_btn.add_css_class("krypton-icon-pill")
        self._view_toggle_btn.connect("clicked", self._on_grid_list_toggled)
        controls_row.append(self._view_toggle_btn)

        inner.append(controls_row)

        # Content stack: loading | list | grid | empty
        self._my_cloud_stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._my_cloud_stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)

        c_loading = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            margin_top=48,
            margin_bottom=48,
        )
        c_sp = Adw.Spinner()
        c_sp.set_size_request(36, 36)
        c_loading.append(c_sp)
        c_loading.append(Gtk.Label(label=_("Loading from Telegram Cloud…")))
        self._my_cloud_stack.add_named(c_loading, "loading")

        self._list_box = Gtk.ListBox(selection_mode=Gtk.SelectionMode.NONE)
        self._list_box.add_css_class("krypton-song-list")
        self._list_box.connect("row-activated", self._on_row_activated)
        self._my_cloud_stack.add_named(self._list_box, "list")

        self._flow_box = Gtk.FlowBox(
            selection_mode=Gtk.SelectionMode.NONE,
            homogeneous=False,
            min_children_per_line=2,
            max_children_per_line=6,
            column_spacing=14,
            row_spacing=16,
            valign=Gtk.Align.START,
        )
        self._my_cloud_stack.add_named(self._flow_box, "grid")

        self._my_cloud_empty = Adw.StatusPage(
            icon_name="krypton-cloud-symbolic",
            title=_("Nothing Here Yet"),
            description=_("Forward or upload media to @kryptonplayerbot, then click Refresh."),
        )
        self._my_cloud_empty_btn = Gtk.Button(label=_("Refresh"), visible=False, halign=Gtk.Align.CENTER)
        self._my_cloud_empty_btn.add_css_class("pill")
        self._my_cloud_empty_btn.add_css_class("suggested-action")
        self._my_cloud_empty_btn.connect("clicked", lambda *_: self._on_my_cloud_empty_action())
        self._my_cloud_empty.set_child(self._my_cloud_empty_btn)
        self._my_cloud_stack.add_named(self._my_cloud_empty, "empty")

        inner.append(self._my_cloud_stack)
        clamp.set_child(inner)
        scroll_body.append(clamp)
        scroll.set_child(scroll_body)
        return scroll

    def _build_channels_hub_page(self) -> Gtk.Widget:
        scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        clamp = Adw.Clamp(maximum_size=1100, tightening_threshold=640)
        clamp.set_margin_start(24)
        clamp.set_margin_end(24)
        clamp.set_margin_top(6)
        clamp.set_margin_bottom(64)

        hub_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14)

        # Subscribed Channels Hero Header
        hdr_row = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=12,
            valign=Gtk.Align.CENTER,
        )
        hdr_text = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2, hexpand=True)
        hdr_title = Gtk.Label(label=_("Subscribed Channels"), xalign=0)
        hdr_title.add_css_class("krypton-shelf-title")
        self._channels_sub_lbl = Gtk.Label(
            label=_("Connect Telegram channels to browse videos, photos, and albums."),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._channels_sub_lbl.add_css_class("caption")
        self._channels_sub_lbl.add_css_class("dim-label")
        hdr_text.append(hdr_title)
        hdr_text.append(self._channels_sub_lbl)
        hdr_row.append(hdr_text)

        hub_refresh_btn = Gtk.Button(
            icon_name="krypton-refresh-symbolic",
            tooltip_text=_("Refresh Channels"),
        )
        hub_refresh_btn.add_css_class("circular")
        hub_refresh_btn.add_css_class("krypton-icon-pill")
        hub_refresh_btn.connect("clicked", lambda *_: self._fetch_cloud_data(force=True))
        hdr_row.append(hub_refresh_btn)

        hub_add_btn = Gtk.Button(label=_("+ Add Channel"))
        hub_add_btn.add_css_class("pill")
        hub_add_btn.add_css_class("suggested-action")
        hub_add_btn.connect("clicked", lambda *_: self._prompt_add_channel())
        hdr_row.append(hub_add_btn)

        hub_box.append(hdr_row)

        self._channels_stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._channels_stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)

        ch_loading = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            margin_top=48,
        )
        ch_sp = Adw.Spinner()
        ch_sp.set_size_request(36, 36)
        ch_loading.append(ch_sp)
        ch_loading.append(Gtk.Label(label=_("Loading subscribed channels…")))
        self._channels_stack.add_named(ch_loading, "loading")

        self._channels_list = Gtk.ListBox(selection_mode=Gtk.SelectionMode.NONE)
        self._channels_list.add_css_class("krypton-song-list")
        self._channels_list.connect("row-activated", self._on_row_activated)
        self._channels_stack.add_named(self._channels_list, "list")

        self._channels_empty = Adw.StatusPage(
            icon_name="krypton-cloud-symbolic",
            title=_("No Channels Connected"),
            description=_("Click + Add Channel to connect a Telegram channel."),
        )
        empty_add_btn = Gtk.Button(label=_("+ Add Channel"), halign=Gtk.Align.CENTER)
        empty_add_btn.add_css_class("pill")
        empty_add_btn.add_css_class("suggested-action")
        empty_add_btn.connect("clicked", lambda *_: self._prompt_add_channel())
        self._channels_empty.set_child(empty_add_btn)
        self._channels_stack.add_named(self._channels_empty, "empty")

        hub_box.append(self._channels_stack)
        clamp.set_child(hub_box)
        scroll.set_child(clamp)
        return scroll

    def _build_channel_feed_page(self) -> Gtk.Widget:
        feed_root = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)

        # Sticky Channel Banner
        banner_box = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=12,
            margin_start=24,
            margin_end=24,
            margin_bottom=10,
            valign=Gtk.Align.CENTER,
        )
        banner_box.add_css_class("krypton-tmdb-meta-card")

        back_btn = Gtk.Button(
            icon_name="krypton-back-symbolic",
            tooltip_text=_("All Channels"),
            valign=Gtk.Align.CENTER,
        )
        back_btn.add_css_class("circular")
        back_btn.add_css_class("krypton-icon-pill")
        back_btn.connect("clicked", lambda *_: self._exit_channel())
        banner_box.append(back_btn)

        av_frame, av_fallback, av_pic = _build_avatar_circle(46, "C")
        self._chan_banner_avatar_fallback = av_fallback
        self._chan_banner_avatar_pic = av_pic
        banner_box.append(av_frame)

        b_text = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2, hexpand=True)
        self._chan_banner_title_lbl = Gtk.Label(
            label=_("Channel"),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._chan_banner_title_lbl.add_css_class("heading")
        self._chan_banner_stats_lbl = Gtk.Label(
            label="",
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._chan_banner_stats_lbl.add_css_class("caption")
        self._chan_banner_stats_lbl.add_css_class("dim-label")
        b_text.append(self._chan_banner_title_lbl)
        b_text.append(self._chan_banner_stats_lbl)
        banner_box.append(b_text)

        chan_refresh_btn = Gtk.Button(
            icon_name="krypton-refresh-symbolic",
            tooltip_text=_("Refresh Channel"),
            valign=Gtk.Align.CENTER,
        )
        chan_refresh_btn.add_css_class("circular")
        chan_refresh_btn.add_css_class("krypton-icon-pill")
        chan_refresh_btn.connect("clicked", lambda *_: self._refresh_selected_channel())
        banner_box.append(chan_refresh_btn)

        feed_root.append(banner_box)

        # Sticky Post Type Filter Chips
        type_scroll = Gtk.ScrolledWindow(
            hexpand=True,
            margin_start=24,
            margin_end=24,
            margin_bottom=10,
        )
        type_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
        type_scroll.set_propagate_natural_height(True)

        type_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        self._chan_type_btns: dict[str | None, Gtk.ToggleButton] = {}
        type_defs: list[tuple[str | None, str]] = [
            (None, _("All")),
            ("video", _("Videos")),
            ("photo", _("Photos")),
            ("album", _("Albums")),
            ("document", _("Files")),
            ("audio", _("Audios")),
        ]
        type_head: Gtk.ToggleButton | None = None
        for ptype, lbl in type_defs:
            btn = Gtk.ToggleButton(label=lbl)
            btn.add_css_class("pill")
            btn.add_css_class("krypton-tg-chip")
            if type_head is None:
                type_head = btn
                btn.set_active(True)
            else:
                btn.set_group(type_head)
            btn.connect("toggled", self._on_channel_type_toggled, ptype)
            self._chan_type_btns[ptype] = btn
            type_box.append(btn)

        type_scroll.set_child(type_box)
        feed_root.append(type_scroll)

        # Scrollable Channel Posts Feed
        scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        clamp = Adw.Clamp(maximum_size=1100, tightening_threshold=640)
        clamp.set_margin_start(24)
        clamp.set_margin_end(24)
        clamp.set_margin_top(4)
        clamp.set_margin_bottom(64)

        self._channel_feed_stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._channel_feed_stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)

        f_loading = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            margin_top=48,
        )
        f_sp = Adw.Spinner()
        f_sp.set_size_request(36, 36)
        f_loading.append(f_sp)
        f_loading.append(Gtk.Label(label=_("Loading channel feed…")))
        self._channel_feed_stack.add_named(f_loading, "loading")

        posts_wrap = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12)
        self._channel_posts_list = Gtk.ListBox(selection_mode=Gtk.SelectionMode.NONE)
        self._channel_posts_list.add_css_class("krypton-song-list")
        self._channel_posts_list.connect("row-activated", self._on_row_activated)
        posts_wrap.append(self._channel_posts_list)

        self._load_more_btn = Gtk.Button(
            label=_("Load More Posts"),
            halign=Gtk.Align.CENTER,
            visible=False,
        )
        self._load_more_btn.add_css_class("pill")
        self._load_more_btn.add_css_class("krypton-pill-btn")
        self._load_more_btn.connect("clicked", lambda *_: self._load_more_channel_posts())
        posts_wrap.append(self._load_more_btn)
        self._channel_feed_stack.add_named(posts_wrap, "list")

        self._channel_feed_empty = Adw.StatusPage(
            icon_name="krypton-cloud-symbolic",
            title=_("No Channel Posts"),
            description=_("No media posts matched this filter."),
        )
        ch_empty_btn = Gtk.Button(label=_("Refresh Channel"), halign=Gtk.Align.CENTER)
        ch_empty_btn.add_css_class("pill")
        ch_empty_btn.connect("clicked", lambda *_: self._refresh_selected_channel())
        self._channel_feed_empty.set_child(ch_empty_btn)
        self._channel_feed_stack.add_named(self._channel_feed_empty, "empty")

        clamp.set_child(self._channel_feed_stack)
        scroll.set_child(clamp)
        feed_root.append(scroll)
        return feed_root

    # ── Auth & Profile Lifecycle ──────────────────────────────────────────────

    def sync_auth_state(self) -> None:
        """Keep Telegram strictly locked until a valid token verifies against built-in backend."""
        secrets = load_auth_secrets()
        token = secrets.get("telegram_token", "").strip()
        api_url = resolve_api_base_url()

        if not token or not api_url:
            was_auth = self._authenticated
            self._authenticated = False
            self._active_token = ""
            self._profile = None
            self._outer_stack.set_visible_child_name("connect")
            if self._on_profile_updated is not None:
                self._on_profile_updated(None)
            if was_auth and self._on_auth_changed is not None:
                self._on_auth_changed()
            return

        # Skip redundant verifying spinner if already authenticated with the same token
        if self._authenticated and token == self._active_token:
            self._outer_stack.set_visible_child_name("cloud")
            if self._profile is not None and not (self._profile.profile_photo or "").strip():
                self._refresh_profile_photo_async()
            elif not self._videos and not self._channels:
                self._fetch_cloud_data()
            return

        self._outer_stack.set_visible_child_name("verifying")
        client = TelegramApiClient(api_url, token, secrets.get("api_client_key", ""))

        def worker() -> None:
            try:
                profile = self._verify_and_enrich_profile(client)
                GLib.idle_add(self._on_session_verified, profile, token)
            except Exception as err:
                GLib.idle_add(self._on_session_failed, str(err))

        threading.Thread(target=worker, daemon=True, name="krypton-tg-verify").start()

    def _verify_and_enrich_profile(self, client: TelegramApiClient) -> TelegramProfile:
        profile = client.verify_token()
        if not (profile.profile_photo or "").strip():
            get_prof_fn = getattr(client, "get_user_profile", None)
            if callable(get_prof_fn):
                try:
                    extra = get_prof_fn()
                    photo = str(_attr_or_key(extra, "profile_photo", "") or "").strip()
                    fname = str(_attr_or_key(extra, "first_name", "") or "").strip()
                    uname = str(_attr_or_key(extra, "username", "") or "").strip()
                    if photo:
                        profile.profile_photo = photo
                    if not profile.first_name and fname:
                        profile.first_name = fname
                    if not profile.username and uname:
                        profile.username = uname
                except Exception:
                    pass
        return profile

    def _refresh_profile_photo_async(self) -> None:
        client = self._active_client()
        if not client:
            return
        get_prof_fn = getattr(client, "get_user_profile", None)
        if not callable(get_prof_fn):
            return

        def worker() -> None:
            try:
                extra = get_prof_fn()
                photo = str(_attr_or_key(extra, "profile_photo", "") or "").strip()
                fname = str(_attr_or_key(extra, "first_name", "") or "").strip()
                uname = str(_attr_or_key(extra, "username", "") or "").strip()
                if photo or fname or uname:
                    def apply() -> bool:
                        if not self._authenticated or self._profile is None:
                            return False
                        changed = False
                        if photo and photo != self._profile.profile_photo:
                            self._profile.profile_photo = photo
                            _safe_set_setting("telegram-profile-photo", photo)
                            changed = True
                        if fname and not self._profile.first_name:
                            self._profile.first_name = fname
                            _safe_set_setting("telegram-first-name", fname)
                            changed = True
                        if uname and not self._profile.username:
                            self._profile.username = uname
                            _safe_set_setting("telegram-username", uname)
                            changed = True
                        if changed:
                            self._update_hero_ui()
                            if self._on_profile_updated is not None:
                                self._on_profile_updated(self._profile)
                        return False

                    GLib.idle_add(apply)
            except Exception:
                pass

        threading.Thread(target=worker, daemon=True, name="krypton-tg-profile").start()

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
                profile = self._verify_and_enrich_profile(client)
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
        _safe_set_setting("telegram-username", profile.username)
        _safe_set_setting("telegram-first-name", profile.first_name)
        _safe_set_setting("telegram-profile-photo", profile.profile_photo)
        save_auth_secrets({"telegram_token": token})
        self._active_token = token
        self._token_row.set_text("")
        self._link_btn.set_sensitive(True)
        self._link_btn.set_label(_("Link Account"))
        self._on_session_verified(profile, token)
        if self._on_auth_changed is not None:
            self._on_auth_changed()
        self._on_toast(_("Telegram Cloud linked successfully"))
        return False

    def _fail_linking(self, err_msg: str) -> bool:
        self._link_btn.set_sensitive(True)
        self._link_btn.set_label(_("Link Account"))
        self._show_gate_error(err_msg)
        return False

    def _on_session_verified(self, profile: TelegramProfile, token: str = "") -> bool:
        self._authenticated = True
        self._active_token = token or load_auth_secrets().get("telegram_token", "").strip()
        if not (profile.profile_photo or "").strip():
            cached_photo = _safe_get_setting("telegram-profile-photo", "")
            if cached_photo:
                profile.profile_photo = cached_photo
        self._profile = profile

        _safe_set_setting("telegram-username", profile.username)
        _safe_set_setting("telegram-first-name", profile.first_name)
        if profile.profile_photo:
            _safe_set_setting("telegram-profile-photo", profile.profile_photo)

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

        self._update_hero_ui()
        if self._on_profile_updated is not None:
            self._on_profile_updated(profile)
        self._outer_stack.set_visible_child_name("cloud")
        self._fetch_cloud_data(force=True)
        return False

    def _on_session_failed(self, err_msg: str) -> bool:
        logger.warning("Telegram session check failed: %s", scrub_sensitive_text(err_msg))
        self._authenticated = False
        self._active_token = ""
        self._profile = None
        self._outer_stack.set_visible_child_name("connect")
        self._show_gate_error(err_msg)
        if self._on_profile_updated is not None:
            self._on_profile_updated(None)
        return False

    def _disconnect_account(self) -> None:
        clear_telegram_token()
        get_mtproto_proxy().reset()
        _safe_set_setting("telegram-username", "")
        _safe_set_setting("telegram-first-name", "")
        _safe_set_setting("telegram-profile-photo", "")
        self._clear_last_tg_video()

        self._authenticated = False
        self._active_token = ""
        self._profile = None
        self._videos.clear()
        self._channels.clear()
        self._channel_posts.clear()
        self._channel_stats.clear()
        self._selected_channel = None
        self._cloud_mode = "videos"
        self._cloud_vid_btn.set_active(True)
        self._gate_error_lbl.set_visible(False)
        self._outer_stack.set_visible_child_name("connect")
        if self._on_nav_changed is not None:
            self._on_nav_changed()
        if self._on_profile_updated is not None:
            self._on_profile_updated(None)
        if self._on_auth_changed is not None:
            self._on_auth_changed()
        self._on_toast(_("Disconnected from Telegram Cloud"))

    def _active_client(self) -> TelegramApiClient | None:
        secrets = load_auth_secrets()
        api_url = resolve_api_base_url()
        token = secrets.get("telegram_token", "").strip()
        if not api_url or not token:
            return None
        return TelegramApiClient(api_url, token, secrets.get("api_client_key", ""))

    @staticmethod
    def _client_headers(client: TelegramApiClient | None) -> dict[str, str] | None:
        if client and client.client_key:
            return {"X-Arch-Client-Key": client.client_key}
        return None

    # ── Last Played & Downloads Helpers ───────────────────────────────────────

    @staticmethod
    def _last_tg_video_path() -> str:
        return os.path.join(CONFIG_DIR, "last_tg_video.json")

    def _save_last_tg_video(self, video: TelegramVideoItem) -> None:
        path = self._last_tg_video_path()
        try:
            os.makedirs(CONFIG_DIR, exist_ok=True)
            payload = {
                "file_id": video.file_id,
                "db_id": str(getattr(video, "db_id", "") or ""),
                "title": video.title,
                "message_id": int(video.message_id or 0),
                "chat_id": int(video.chat_id or 0),
                "played_at": time.time(),
            }
            tmp = f"{path}.tmp"
            with open(tmp, "w", encoding="utf-8") as fh:
                json.dump(payload, fh)
            os.replace(tmp, path)
        except Exception:
            pass

    def _load_last_tg_video(self) -> dict[str, Any] | None:
        path = self._last_tg_video_path()
        if not os.path.isfile(path):
            return None
        try:
            with open(path, "r", encoding="utf-8") as fh:
                parsed = json.load(fh)
            return parsed if isinstance(parsed, dict) else None
        except Exception:
            return None

    def _clear_last_tg_video(self) -> None:
        path = self._last_tg_video_path()
        try:
            if os.path.exists(path):
                os.remove(path)
        except OSError:
            pass

    @staticmethod
    def _get_download_dest(video: TelegramVideoItem) -> str:
        dl_dir = (
            GLib.get_user_special_dir(GLib.UserDirectory.DIRECTORY_DOWNLOAD)
            or os.path.expanduser("~/Downloads")
        )
        base_name = os.path.basename((video.title or "").strip()) or (
            f"{video.file_id}.jpg" if video.is_image else f"{video.file_id}.mp4"
        )
        return os.path.join(dl_dir, "Krypton Player", base_name)

    def _get_downloaded_local_path(self, video: TelegramVideoItem) -> str | None:
        primary = self._get_download_dest(video)
        if os.path.isfile(primary) and os.path.getsize(primary) > 0:
            return primary
        base_name = os.path.basename(primary)
        alt = os.path.join(os.path.expanduser("~/Downloads"), "Krypton Player", base_name)
        if alt != primary and os.path.isfile(alt) and os.path.getsize(alt) > 0:
            return alt
        return None

    def _is_video_downloaded(self, video: TelegramVideoItem) -> bool:
        return self._get_downloaded_local_path(video) is not None

    def _resolve_continue_video(self) -> tuple[TelegramVideoItem | None, bool]:
        if not self._videos:
            return None, False
        last = self._load_last_tg_video()
        if last:
            fid = str(last.get("file_id") or "")
            db_id = str(last.get("db_id") or "")
            mid = int(last.get("message_id") or 0)
            cid = int(last.get("chat_id") or 0)
            title = str(last.get("title") or "")
            for v in self._videos:
                if fid and v.file_id == fid:
                    return v, True
                v_db = str(getattr(v, "db_id", "") or "")
                if db_id and v_db and v_db == db_id:
                    return v, True
                if mid > 0 and cid != 0 and v.message_id == mid and v.chat_id == cid:
                    return v, True
                if title and v.title == title:
                    return v, True
        return self._videos[0], False

    # ── Data Fetching ─────────────────────────────────────────────────────────

    def _fetch_cloud_data(self, force: bool = False) -> None:
        client = self._active_client()
        if not client:
            self._disconnect_account()
            return

        if self._selected_channel is not None:
            self._fetch_channel_feed(self._selected_channel, reset_posts=True)
            return

        self._fetch_gen += 1
        gen = self._fetch_gen
        mode = self._cloud_mode

        if mode == "channels":
            if force or not self._channels:
                self._channels_stack.set_visible_child_name("loading")
        else:
            if force or not self._videos:
                self._my_cloud_stack.set_visible_child_name("loading")

        def worker() -> None:
            try:
                if mode == "channels":
                    chans = client.get_channels()
                    logger.info("Telegram Cloud loaded %d channels", len(chans))
                    GLib.idle_add(self._apply_channels, gen, chans)
                else:
                    vids = client.get_videos()
                    logger.info("Telegram Cloud loaded %d items", len(vids))
                    # Refresh profile photo lazily if missing
                    if self._profile is not None and not (self._profile.profile_photo or "").strip():
                        get_prof_fn = getattr(client, "get_user_profile", None)
                        if callable(get_prof_fn):
                            try:
                                extra = get_prof_fn()
                                photo = str(_attr_or_key(extra, "profile_photo", "") or "").strip()
                                if photo:
                                    GLib.idle_add(self._update_profile_photo, photo)
                            except Exception:
                                pass
                    GLib.idle_add(self._apply_videos, gen, vids)
            except Exception as err:
                logger.warning("Telegram Cloud fetch failed: %s", scrub_sensitive_text(str(err)))
                GLib.idle_add(
                    self._apply_fetch_error,
                    gen,
                    str(err),
                    "channels_hub" if mode == "channels" else "my_cloud",
                )

        threading.Thread(target=worker, daemon=True, name="krypton-tg-fetch").start()

    def _update_profile_photo(self, photo: str) -> bool:
        if not self._authenticated or self._profile is None or not photo:
            return False
        self._profile.profile_photo = photo
        _safe_set_setting("telegram-profile-photo", photo)
        self._update_hero_ui()
        if self._on_profile_updated is not None:
            self._on_profile_updated(self._profile)
        return False

    def _fetch_channel_feed(self, channel: TelegramChannelItem, *, reset_posts: bool = True) -> None:
        client = self._active_client()
        if not client:
            self._disconnect_account()
            return

        self._channel_gen += 1
        gen = self._channel_gen
        skip = 0 if reset_posts else len(self._channel_posts)
        post_type = self._channel_post_type
        query = self._search_query.strip() or None

        if reset_posts:
            self._channel_feed_stack.set_visible_child_name("loading")

        def worker() -> None:
            try:
                stats_dict: dict[str, int] = {}
                if reset_posts:
                    stats_fn = getattr(client, "get_channel_stats", None)
                    if callable(stats_fn):
                        try:
                            raw_stats = stats_fn(channel.channel_id)
                            stats_dict = {
                                "total": int(_attr_or_key(raw_stats, "total", 0) or 0),
                                "video": int(_attr_or_key(raw_stats, "video", 0) or 0),
                                "photo": int(_attr_or_key(raw_stats, "photo", 0) or 0),
                                "album": int(_attr_or_key(raw_stats, "album", 0) or 0),
                                "text": int(_attr_or_key(raw_stats, "text", 0) or 0),
                                "document": int(_attr_or_key(raw_stats, "document", 0) or 0),
                                "audio": int(_attr_or_key(raw_stats, "audio", 0) or 0),
                            }
                        except Exception:
                            stats_dict = {}

                posts: list[_ChannelPostEntry] = []
                used_posts_api = False
                get_posts_fn = getattr(client, "get_channel_posts", None)
                if callable(get_posts_fn):
                    try:
                        sig = inspect.signature(get_posts_fn)
                        kwargs: dict[str, Any] = {}
                        if "skip" in sig.parameters:
                            kwargs["skip"] = skip
                        if "limit" in sig.parameters:
                            kwargs["limit"] = self._POSTS_PAGE_SIZE
                        if query:
                            for q_param in ("query", "search_query", "q"):
                                if q_param in sig.parameters:
                                    kwargs[q_param] = query
                                    break
                        if post_type:
                            for t_param in ("post_type", "media_type", "ptype"):
                                if t_param in sig.parameters:
                                    kwargs[t_param] = post_type
                                    break
                        if "channel_username" in sig.parameters:
                            kwargs["channel_username"] = channel.username

                        raw_posts = get_posts_fn(channel.channel_id, **kwargs)
                        if isinstance(raw_posts, dict):
                            raw_posts = raw_posts.get("posts", [])
                        posts = [
                            self._normalize_channel_post(rp, client, channel)
                            for rp in (raw_posts or [])
                        ]
                        used_posts_api = True
                    except Exception as post_err:
                        logger.warning(
                            "get_channel_posts failed (%s); falling back to get_channel_videos",
                            scrub_sensitive_text(str(post_err)),
                        )

                if not used_posts_api:
                    vids = client.get_channel_videos(
                        channel.channel_id,
                        skip=skip,
                        limit=50,
                        query=query,
                        channel_username=channel.username,
                    )
                    posts = [self._video_to_post_entry(v, channel) for v in vids]
                    if not stats_dict and reset_posts:
                        v_cnt = sum(1 for p in posts if p.post_type == "video")
                        ph_cnt = sum(1 for p in posts if p.post_type == "photo")
                        stats_dict = {
                            "total": len(posts),
                            "video": v_cnt,
                            "photo": ph_cnt,
                            "album": 0,
                            "text": 0,
                            "document": 0,
                            "audio": 0,
                        }

                logger.info(
                    "Telegram channel %s loaded %d posts (skip=%d type=%s)",
                    channel.username or channel.channel_id,
                    len(posts),
                    skip,
                    post_type or "all",
                )
                GLib.idle_add(
                    self._apply_channel_feed,
                    gen,
                    channel,
                    posts,
                    stats_dict,
                    not reset_posts,
                )
            except Exception as err:
                logger.warning("Telegram channel feed failed: %s", scrub_sensitive_text(str(err)))
                GLib.idle_add(self._apply_fetch_error, gen, str(err), "channel_feed")

        threading.Thread(target=worker, daemon=True, name="krypton-tg-chan-fetch").start()

    def _normalize_channel_post(
        self,
        raw: Any,
        client: TelegramApiClient,
        channel: TelegramChannelItem,
    ) -> _ChannelPostEntry:
        post_id = str(_attr_or_key(raw, "post_id", "") or _attr_or_key(raw, "id", "") or "")
        chan_id = int(_attr_or_key(raw, "channel_id", 0) or channel.channel_id or 0)
        msg_id = int(_attr_or_key(raw, "message_id", 0) or 0)
        ptype = str(_attr_or_key(raw, "post_type", "") or "video").lower()
        caption = str(_attr_or_key(raw, "caption", "") or "")
        date_str = str(_attr_or_key(raw, "date", "") or _attr_or_key(raw, "added_at", "") or "")
        views = int(_attr_or_key(raw, "views", 0) or 0)

        raw_media = _attr_or_key(raw, "media_items", None) or []
        album_items: list[TelegramVideoItem] = []
        if isinstance(raw_media, list) and raw_media:
            for idx, m in enumerate(raw_media):
                album_items.append(self._media_dict_to_video(m, client, channel, msg_id, date_str, idx))

        primary_item: TelegramVideoItem | None = None
        if ptype != "text":
            fid = str(_attr_or_key(raw, "file_id", "") or "")
            if fid:
                primary_item = self._media_dict_to_video(raw, client, channel, msg_id, date_str, 0)
            elif album_items:
                primary_item = album_items[0]

        if not post_id:
            post_id = f"{chan_id}_{msg_id}"

        return _ChannelPostEntry(
            post_id=post_id,
            channel_id=chan_id,
            message_id=msg_id,
            post_type=ptype,
            caption=caption,
            date=date_str,
            views=views,
            primary_item=primary_item,
            album_items=album_items,
        )

    def _media_dict_to_video(
        self,
        raw: Any,
        client: TelegramApiClient,
        channel: TelegramChannelItem,
        post_msg_id: int,
        date_str: str,
        idx: int,
    ) -> TelegramVideoItem:
        fid = str(_attr_or_key(raw, "file_id", "") or "")
        mtype_tag = str(_attr_or_key(raw, "type", "") or _attr_or_key(raw, "post_type", "") or "").lower()
        mime = str(_attr_or_key(raw, "mime_type", "") or "")
        fname = str(_attr_or_key(raw, "file_name", "") or _attr_or_key(raw, "title", "") or "")
        caption = str(_attr_or_key(raw, "caption", "") or "")
        is_image = (
            bool(_attr_or_key(raw, "is_image", False))
            or mtype_tag == "photo"
            or mime.lower().startswith("image/")
            or fname.lower().endswith((".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".heic", ".heif"))
        )
        msg_id = int(_attr_or_key(raw, "message_id", 0) or post_msg_id or 0)
        if not fname:
            first_line = caption.strip().splitlines()[0][:64] if caption.strip() else ""
            if first_line:
                fname = first_line
            elif is_image:
                fname = f"photo_{msg_id or idx}.jpg"
            elif mtype_tag == "audio" or mime.lower().startswith("audio/"):
                fname = f"audio_{msg_id or idx}.mp3"
            else:
                fname = f"video_{msg_id or idx}.mp4"

        stream_url = str(_attr_or_key(raw, "stream_url", "") or "") or (
            client.stream_url(fid) if fid else ""
        )
        raw_thumb = str(
            _attr_or_key(raw, "thumb_url", "")
            or _attr_or_key(raw, "thumb_file_id", "")
            or ""
        )
        thumb_url = _resolve_image_src(
            raw_thumb,
            client.api_base_url,
            is_image=is_image,
            stream_url=stream_url,
        )
        dur = float(_attr_or_key(raw, "duration_sec", None) or _attr_or_key(raw, "duration", 0) or 0.0)

        return TelegramVideoItem(
            file_id=fid,
            title=fname,
            file_size=int(_attr_or_key(raw, "file_size", 0) or 0),
            duration_sec=dur,
            mime_type=mime,
            width=int(_attr_or_key(raw, "width", 0) or 0),
            height=int(_attr_or_key(raw, "height", 0) or 0),
            chat_id=channel.channel_id,
            message_id=msg_id,
            stream_url=stream_url,
            thumb_url=thumb_url,
            added_at=date_str,
            is_image=is_image,
            channel_username=channel.username,
        )

    @staticmethod
    def _video_to_post_entry(v: TelegramVideoItem, channel: TelegramChannelItem) -> _ChannelPostEntry:
        ptype = "photo" if v.is_image else (
            "audio" if (v.mime_type or "").lower().startswith("audio/") else "video"
        )
        return _ChannelPostEntry(
            post_id=f"{channel.channel_id}_{v.message_id or v.file_id}",
            channel_id=channel.channel_id,
            message_id=v.message_id,
            post_type=ptype,
            caption="",
            date=v.added_at,
            views=0,
            primary_item=v,
        )

    def _apply_fetch_error(self, gen: int, err_msg: str, target: str) -> bool:
        if target == "channel_feed":
            if gen != self._channel_gen:
                return False
            self._clear_listbox(self._channel_posts_list)
            self._channel_feed_empty.set_title(_("API Error"))
            self._channel_feed_empty.set_description(err_msg)
            self._channel_feed_stack.set_visible_child_name("empty")
            return False

        if gen != self._fetch_gen:
            return False
        if target == "channels_hub":
            self._clear_listbox(self._channels_list)
            self._channels_empty.set_title(_("API Error"))
            self._channels_empty.set_description(err_msg)
            self._channels_stack.set_visible_child_name("empty")
        else:
            self._clear_listbox(self._list_box)
            self._clear_flowbox(self._flow_box)
            self._my_cloud_empty.set_title(_("API Error"))
            self._my_cloud_empty.set_description(err_msg)
            self._my_cloud_empty_btn.set_label(_("Retry"))
            self._my_cloud_empty_btn.set_visible(True)
            self._my_cloud_stack.set_visible_child_name("empty")
        return False

    def _apply_videos(self, gen: int, vids: list[TelegramVideoItem]) -> bool:
        if gen != self._fetch_gen:
            return False
        self._videos = vids
        self._render_cloud_list()
        return False

    def _apply_channels(self, gen: int, chans: list[TelegramChannelItem]) -> bool:
        if gen != self._fetch_gen:
            return False
        self._channels = chans
        self._render_cloud_list()
        return False

    def _apply_channel_feed(
        self,
        gen: int,
        channel: TelegramChannelItem,
        posts: list[_ChannelPostEntry],
        stats: dict[str, int],
        append: bool,
    ) -> bool:
        if gen != self._channel_gen or self._selected_channel is None:
            return False
        if self._selected_channel.channel_id != channel.channel_id:
            return False

        if append:
            existing_ids = {p.post_id for p in self._channel_posts}
            for p in posts:
                if p.post_id not in existing_ids:
                    self._channel_posts.append(p)
        else:
            self._channel_posts = posts
            if stats:
                self._channel_stats = stats

        self._channel_posts_can_load_more = len(posts) >= self._POSTS_PAGE_SIZE
        self._render_cloud_list()
        return False

    # ── Rendering & UI Sync ───────────────────────────────────────────────────

    def _update_hero_ui(self) -> None:
        prof = self._profile
        display_name = (
            prof.first_name.strip()
            if prof and (prof.first_name or "").strip()
            else (f"@{prof.username}" if prof and (prof.username or "").strip() else _("Telegram Cloud"))
        )
        self._hero_title_lbl.set_text(display_name)
        if isinstance(self._hero_avatar_fallback, Gtk.Label):
            self._hero_avatar_fallback.set_text(display_name[:1].upper() or "T")

        total_items = len(self._videos)
        total_bytes = sum(int(v.file_size or 0) for v in self._videos)
        downloaded_cnt = sum(1 for v in self._videos if self._is_video_downloaded(v))

        stats_parts = [
            _("Telegram Cloud"),
            _("{n} video").format(n=total_items) if total_items == 1 else _("{n} videos").format(n=total_items),
        ]
        if total_bytes > 0:
            stats_parts.append(format_size(total_bytes))
        stats_parts.append(_("{n} offline").format(n=downloaded_cnt))
        self._hero_stats_lbl.set_text(" • ".join(stats_parts))

        has_items = total_items > 0
        self._hero_play_btn.set_sensitive(has_items)
        self._hero_shuffle_btn.set_sensitive(has_items)

        raw_photo = (prof.profile_photo or "").strip() if prof else ""
        if not raw_photo:
            raw_photo = _safe_get_setting("telegram-profile-photo", "").strip()

        client = self._active_client()
        api_url = client.api_base_url if client else ""
        headers = self._client_headers(client)
        photo_src = _resolve_image_src(raw_photo, api_url)

        if photo_src:
            def _on_bg_tex(tex: Gdk.Texture) -> None:
                if self._hero_avatar_pic.get_parent() is not None:
                    self._hero_avatar_pic.set_paintable(tex)
                    self._hero_avatar_pic.set_visible(True)
                    self._hero_avatar_fallback.set_visible(False)

            load_texture_from_file_or_cache(
                self._hero_bg_pic,
                photo_src,
                self._img_pool,
                headers=headers,
                fallback_widget=self._hero_fallback_box,
                show_widget=self._hero_bg_pic,
                on_loaded=_on_bg_tex,
            )
        else:
            self._hero_bg_pic.set_paintable(None)
            self._hero_bg_pic.set_visible(False)
            self._hero_fallback_box.set_visible(True)
            self._hero_avatar_pic.set_paintable(None)
            self._hero_avatar_pic.set_visible(False)
            self._hero_avatar_fallback.set_visible(True)

    def _update_continue_card(self, client: TelegramApiClient | None, headers: dict[str, str] | None) -> None:
        featured, is_continue = self._resolve_continue_video()
        if featured is None:
            self._continue_card.set_visible(False)
            return

        self._continue_card.set_visible(True)
        self._cont_eyebrow_lbl.set_text(_("Continue watching") if is_continue else _("Latest upload"))
        self._cont_size_lbl.set_text(format_size(featured.file_size) if featured.file_size > 0 else "")
        self._cont_title_lbl.set_text(featured.title or _("Untitled"))

        ext = os.path.splitext(featured.title or "")[1].lstrip(".").upper()
        dur = format_duration(featured.duration_sec) if not featured.is_image else ""
        is_dl = self._is_video_downloaded(featured)
        parts = [p for p in (ext, dur, _("Offline") if is_dl else _("Stream")) if p]
        self._cont_sub_lbl.set_text(" • ".join(parts))

        if featured.is_image:
            self._cont_play_btn.set_icon_name("krypton-image-x-generic-symbolic")
            self._cont_play_btn.set_tooltip_text(_("View Photo"))
        else:
            self._cont_play_btn.set_icon_name("krypton-playback-start-symbolic")
            self._cont_play_btn.set_tooltip_text(_("Play"))

        if is_dl:
            self._cont_dl_btn.set_icon_name("object-select-symbolic")
            self._cont_dl_btn.set_tooltip_text(_("Downloaded · Open folder"))
        else:
            self._cont_dl_btn.set_icon_name("krypton-download-symbolic")
            self._cont_dl_btn.set_tooltip_text(_("Download"))

        self._cont_ph_icon.set_from_icon_name(
            "krypton-image-x-generic-symbolic" if featured.is_image else "krypton-video-placeholder-symbolic"
        )
        self._cont_pic.set_paintable(None)
        self._cont_pic.set_visible(False)
        self._cont_ph_icon.set_visible(True)

        api_url = client.api_base_url if client else ""
        thumb_src = _resolve_image_src(
            featured.thumb_url,
            api_url,
            is_image=featured.is_image,
            stream_url=featured.stream_url,
        )
        if thumb_src:
            load_texture_from_file_or_cache(
                self._cont_pic,
                thumb_src,
                self._img_pool,
                headers=headers,
                fallback_widget=self._cont_ph_icon,
                show_widget=self._cont_pic,
            )

    def _update_filter_chip_counts(self) -> None:
        all_cnt = len(self._videos)
        vid_cnt = sum(1 for v in self._videos if not v.is_image)
        photo_cnt = sum(1 for v in self._videos if v.is_image)
        dl_cnt = sum(1 for v in self._videos if self._is_video_downloaded(v))

        self._my_cloud_chip_btns["all"].set_label(_("All ({n})").format(n=all_cnt))
        self._my_cloud_chip_btns["videos"].set_label(_("Videos ({n})").format(n=vid_cnt))
        self._my_cloud_chip_btns["photos"].set_label(_("Photos ({n})").format(n=photo_cnt))
        self._my_cloud_chip_btns["downloaded"].set_label(_("Downloaded ({n})").format(n=dl_cnt))

    def _update_channel_banner(
        self,
        ch: TelegramChannelItem,
        client: TelegramApiClient | None,
        headers: dict[str, str] | None,
    ) -> None:
        title = ch.title or (f"@{ch.username}" if ch.username else _("Channel"))
        self._chan_banner_title_lbl.set_text(title)
        if isinstance(self._chan_banner_avatar_fallback, Gtk.Label):
            self._chan_banner_avatar_fallback.set_text(title[:1].upper() or "C")

        stats = self._channel_stats
        parts: list[str] = []
        if ch.member_count > 0:
            parts.append(_("{n} members").format(n=_format_compact_count(ch.member_count)))
        total_p = stats.get("total") or ch.post_count
        vid_p = stats.get("video") or ch.video_count
        photo_p = stats.get("photo", 0)
        if vid_p > 0:
            parts.append(_("{n} videos").format(n=vid_p))
        if photo_p > 0:
            parts.append(_("{n} photos").format(n=photo_p))
        if total_p > 0:
            parts.append(_("{n} posts").format(n=total_p))
        if not parts and ch.username:
            parts.append(f"@{ch.username}")
        self._chan_banner_stats_lbl.set_text(" • ".join(parts) or _("Telegram Channel"))

        self._chan_banner_avatar_pic.set_paintable(None)
        self._chan_banner_avatar_pic.set_visible(False)
        self._chan_banner_avatar_fallback.set_visible(True)

        api_url = client.api_base_url if client else ""
        photo_src = _resolve_image_src(ch.photo, api_url)
        if photo_src:
            load_texture_from_file_or_cache(
                self._chan_banner_avatar_pic,
                photo_src,
                self._img_pool,
                headers=headers,
                fallback_widget=self._chan_banner_avatar_fallback,
                show_widget=self._chan_banner_avatar_pic,
            )

    def _update_channel_type_chips(self) -> None:
        stats = self._channel_stats
        labels: dict[str | None, tuple[str, int]] = {
            None: (_("All"), stats.get("total", 0)),
            "video": (_("Videos"), stats.get("video", 0)),
            "photo": (_("Photos"), stats.get("photo", 0)),
            "album": (_("Albums"), stats.get("album", 0)),
            "document": (_("Files"), stats.get("document", 0)),
            "audio": (_("Audios"), stats.get("audio", 0)),
        }
        for ptype, btn in self._chan_type_btns.items():
            base_lbl, cnt = labels[ptype]
            btn.set_label(f"{base_lbl} ({cnt})" if cnt > 0 else base_lbl)

    @staticmethod
    def _clear_listbox(lb: Gtk.ListBox) -> None:
        while True:
            row = lb.get_row_at_index(0)
            if row is None:
                break
            lb.remove(row)

    @staticmethod
    def _clear_flowbox(fb: Gtk.FlowBox) -> None:
        while True:
            child = fb.get_child_at_index(0)
            if child is None:
                break
            fb.remove(child)

    def _render_cloud_list(self) -> None:
        client = self._active_client()
        headers = self._client_headers(client)

        if self._selected_channel is not None:
            self._chan_back_btn.set_visible(True)
            self._add_channel_btn.set_visible(False)
            self._search_entry.set_placeholder_text(_("Search channel posts…"))
            self._cloud_view_stack.set_visible_child_name("channel_feed")
            self._render_channel_feed(client, headers)
            return

        self._chan_back_btn.set_visible(False)
        if self._cloud_mode == "channels":
            self._add_channel_btn.set_visible(True)
            self._search_entry.set_placeholder_text(_("Search channels…"))
            self._cloud_view_stack.set_visible_child_name("channels_hub")
            self._render_channels_hub(client, headers)
            return

        self._add_channel_btn.set_visible(False)
        self._search_entry.set_placeholder_text(_("Search Telegram…"))
        self._cloud_view_stack.set_visible_child_name("my_cloud")
        self._render_my_cloud(client, headers)

    def _filtered_my_cloud_videos(self) -> list[TelegramVideoItem]:
        q = self._search_query
        fmode = self._my_cloud_filter
        vids: list[TelegramVideoItem] = []
        for v in self._videos:
            if q and q not in (v.title or "").lower():
                continue
            if fmode == "videos" and v.is_image:
                continue
            if fmode == "photos" and not v.is_image:
                continue
            if fmode == "downloaded" and not self._is_video_downloaded(v):
                continue
            vids.append(v)

        if self._sort_mode == 1:
            vids.sort(key=lambda v: (v.title or "").lower())
        elif self._sort_mode == 2:
            vids.sort(key=lambda v: int(v.file_size or 0), reverse=True)
        elif self._sort_mode == 3:
            vids.sort(key=lambda v: float(v.duration_sec or 0.0), reverse=True)
        return vids

    def _render_my_cloud(self, client: TelegramApiClient | None, headers: dict[str, str] | None) -> None:
        self._update_hero_ui()
        self._update_continue_card(client, headers)
        self._update_filter_chip_counts()

        self._clear_listbox(self._list_box)
        self._clear_flowbox(self._flow_box)

        vids = self._filtered_my_cloud_videos()
        if not vids:
            if self._videos and (self._search_query or self._my_cloud_filter != "all"):
                self._my_cloud_empty.set_title(_("No Matching Items"))
                self._my_cloud_empty.set_description(_("No items match your active filter or search query."))
                self._my_cloud_empty_btn.set_label(_("Clear Filters"))
                self._my_cloud_empty_btn.set_visible(True)
            else:
                self._my_cloud_empty.set_title(_("No Telegram Videos"))
                self._my_cloud_empty.set_description(_("Forward or upload media to @kryptonplayerbot, then click Refresh."))
                self._my_cloud_empty_btn.set_label(_("Refresh"))
                self._my_cloud_empty_btn.set_visible(True)
            self._my_cloud_stack.set_visible_child_name("empty")
            return

        if self._grid_mode:
            for v in vids:
                self._flow_box.append(self._make_video_grid_card(v, client, headers))
            self._my_cloud_stack.set_visible_child_name("grid")
        else:
            for v in vids:
                self._list_box.append(self._make_video_row(v, client, headers))
            self._my_cloud_stack.set_visible_child_name("list")

    def _render_channels_hub(self, client: TelegramApiClient | None, headers: dict[str, str] | None) -> None:
        self._clear_listbox(self._channels_list)
        total_chans = len(self._channels)
        self._channels_sub_lbl.set_text(
            _("{n} channels & groups connected").format(n=total_chans)
            if total_chans > 0
            else _("Connect Telegram channels to browse videos, photos, and albums.")
        )

        q = self._search_query
        chans = [
            c
            for c in self._channels
            if not q or q in (c.title or "").lower() or q in (c.username or "").lower()
        ]
        if not chans:
            if self._channels and q:
                self._channels_empty.set_title(_("No Matching Channels"))
                self._channels_empty.set_description(_("No subscribed channels match your search."))
            else:
                self._channels_empty.set_title(_("No Channels Connected"))
                self._channels_empty.set_description(_("Click + Add Channel to connect a Telegram channel."))
            self._channels_stack.set_visible_child_name("empty")
            return

        for ch in chans:
            self._channels_list.append(self._make_channel_row(ch, client, headers))
        self._channels_stack.set_visible_child_name("list")

    def _render_channel_feed(self, client: TelegramApiClient | None, headers: dict[str, str] | None) -> None:
        ch = self._selected_channel
        if ch is None:
            return
        self._update_channel_banner(ch, client, headers)
        self._update_channel_type_chips()
        self._clear_listbox(self._channel_posts_list)

        q = self._search_query
        ptype = self._channel_post_type
        posts: list[_ChannelPostEntry] = []
        for p in self._channel_posts:
            if ptype and p.post_type != ptype:
                continue
            if q:
                haystack = " ".join(
                    [
                        p.caption or "",
                        p.primary_item.title if p.primary_item else "",
                        " ".join(it.title for it in p.album_items),
                    ]
                ).lower()
                if q not in haystack:
                    continue
            posts.append(p)

        if not posts:
            self._channel_feed_empty.set_title(_("No Channel Posts"))
            self._channel_feed_empty.set_description(
                _("No posts matched this filter.") if (q or ptype) else _("No posts indexed yet. Try refreshing this channel.")
            )
            self._load_more_btn.set_visible(False)
            self._channel_feed_stack.set_visible_child_name("empty")
            return

        for p in posts:
            if p.post_type == "album" and p.album_items:
                self._channel_posts_list.append(self._make_album_post_row(p, client, headers))
            elif p.post_type == "text" or p.primary_item is None:
                self._channel_posts_list.append(self._make_text_post_row(p))
            else:
                self._channel_posts_list.append(
                    self._make_video_row(p.primary_item, client, headers, post=p)
                )

        self._load_more_btn.set_visible(self._channel_posts_can_load_more)
        self._channel_feed_stack.set_visible_child_name("list")

    # ── Row & Card Builders ───────────────────────────────────────────────────

    def _make_video_menu_actions(
        self,
        v: TelegramVideoItem,
        client: TelegramApiClient | None,
    ) -> list[tuple[str, Callable[[], None]]]:
        actions: list[tuple[str, Callable[[], None]]] = [
            (
                _("View Photo") if v.is_image else _("Play / Stream"),
                lambda vid=v: self._open_photo_or_video(vid),
            ),
        ]
        local_path = self._get_downloaded_local_path(v)
        if local_path:
            actions.append(
                (
                    _("Show in Folder"),
                    lambda p=local_path: reveal_in_file_manager(self._get_window(), p),
                )
            )
        else:
            actions.append(
                (
                    _("Download"),
                    lambda vid=v: self._download_video(vid),
                )
            )

        if client is not None and v.file_id:
            actions.append(
                (
                    _("Share Link"),
                    lambda vid=v: self._share_video_link(vid),
                )
            )

        db_id = str(getattr(v, "db_id", "") or "").strip()
        if self._selected_channel is None and db_id:
            actions.append(
                (
                    _("Delete from Cloud"),
                    lambda vid=v: self._confirm_delete_video(vid),
                )
            )
        return actions

    def _make_more_menu_button(self, actions: list[tuple[str, Callable[[], None]]]) -> Gtk.MenuButton:
        pop = Gtk.Popover()
        menu_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
        for act_label, act_cb in actions:
            item_btn = Gtk.Button(label=act_label, has_frame=False)
            item_btn.add_css_class("krypton-menu-item")

            def _clicked(_b: Gtk.Button, cb: Callable[[], None] = act_cb, p: Gtk.Popover = pop) -> None:
                p.popdown()
                cb()

            item_btn.connect("clicked", _clicked)
            menu_box.append(item_btn)
        pop.set_child(menu_box)

        more_btn = Gtk.MenuButton(
            icon_name="krypton-more-symbolic",
            popover=pop,
            tooltip_text=_("More options"),
            valign=Gtk.Align.CENTER,
        )
        more_btn.add_css_class("flat")
        more_btn.add_css_class("circular")
        more_btn.add_css_class("krypton-more-btn")
        return more_btn

    def _make_video_row(
        self,
        v: TelegramVideoItem,
        client: TelegramApiClient | None,
        headers: dict[str, str] | None,
        post: _ChannelPostEntry | None = None,
    ) -> Gtk.ListBoxRow:
        row = Gtk.ListBoxRow()
        row.add_css_class("krypton-tg-row")
        row._tg_video = v  # type: ignore[attr-defined]

        box = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=12,
            margin_start=12,
            margin_end=12,
            margin_top=10,
            margin_bottom=10,
        )

        # 128x72 clipped thumbnail with bottom-right duration/PHOTO pill
        t_frame = Gtk.Frame(
            width_request=128,
            height_request=72,
            hexpand=False,
            vexpand=False,
            valign=Gtk.Align.CENTER,
            overflow=Gtk.Overflow.HIDDEN,
        )
        t_frame.add_css_class("krypton-thumb-box")

        t_overlay = Gtk.Overlay(width_request=128, height_request=72)
        is_audio = (v.mime_type or "").lower().startswith("audio/")
        ph_icon_name = (
            "krypton-image-x-generic-symbolic"
            if v.is_image
            else ("krypton-audio-x-generic-symbolic" if is_audio else "krypton-video-placeholder-symbolic")
        )
        t_ph = Gtk.Image(
            icon_name=ph_icon_name,
            pixel_size=26,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        t_ph.set_opacity(0.5)
        t_overlay.set_child(t_ph)

        pic = Gtk.Picture(
            can_shrink=True,
            hexpand=True,
            vexpand=True,
            content_fit=Gtk.ContentFit.COVER,
            width_request=128,
            height_request=72,
            visible=False,
        )
        t_overlay.add_overlay(pic)

        badge_txt = _("PHOTO") if v.is_image else (format_duration(v.duration_sec) or "")
        if badge_txt:
            dur_lbl = Gtk.Label(
                label=badge_txt,
                halign=Gtk.Align.END,
                valign=Gtk.Align.END,
                margin_end=5,
                margin_bottom=5,
            )
            dur_lbl.add_css_class("krypton-dur-pill")
            t_overlay.add_overlay(dur_lbl)

        t_frame.set_child(t_overlay)
        box.append(t_frame)

        # Metadata text column
        text_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=4,
            hexpand=True,
            valign=Gtk.Align.CENTER,
        )
        title_lbl = Gtk.Label(
            label=v.title or _("Untitled"),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
            tooltip_text=v.title or "",
        )
        title_lbl.add_css_class("heading")
        text_box.append(title_lbl)

        if post is not None and post.caption and post.caption.strip() != (v.title or "").strip():
            cap_lbl = Gtk.Label(
                label=post.caption.strip(),
                xalign=0,
                lines=2,
                wrap=True,
                wrap_mode=Pango.WrapMode.WORD_CHAR,
                ellipsize=Pango.EllipsizeMode.END,
            )
            cap_lbl.add_css_class("caption")
            cap_lbl.add_css_class("dim-label")
            text_box.append(cap_lbl)

        meta_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, valign=Gtk.Align.CENTER)
        parts: list[str] = []
        if v.width > 0 and v.height > 0:
            parts.append(f"{v.width}×{v.height}")
        if not v.is_image:
            dur = format_duration(v.duration_sec)
            if dur:
                parts.append(dur)
        if v.file_size > 0:
            parts.append(format_size(v.file_size))
        ext = os.path.splitext(v.title or "")[1].lstrip(".").upper()
        if ext:
            parts.append(ext)
        elif v.mime_type:
            parts.append(v.mime_type)
        if post is not None and post.views > 0:
            parts.append(_("{n} views").format(n=_format_compact_count(post.views)))

        sub_lbl = Gtk.Label(
            label=" • ".join(parts) or _("Cloud Media"),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        sub_lbl.add_css_class("caption")
        sub_lbl.add_css_class("dim-label")
        meta_row.append(sub_lbl)

        is_downloaded = self._is_video_downloaded(v)
        if is_downloaded:
            dl_badge = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=4, valign=Gtk.Align.CENTER)
            dl_badge.add_css_class("krypton-tg-chip")
            dl_badge.append(Gtk.Image(icon_name="object-select-symbolic", pixel_size=12))
            dl_badge.append(Gtk.Label(label=_("Downloaded")))
            meta_row.append(dl_badge)

        text_box.append(meta_row)
        box.append(text_box)

        # Action Buttons
        local_path = self._get_downloaded_local_path(v)
        if local_path:
            dl_btn = Gtk.Button(
                icon_name="object-select-symbolic",
                tooltip_text=_("Downloaded · Click to show in folder"),
                valign=Gtk.Align.CENTER,
            )
            dl_btn.add_css_class("circular")
            dl_btn.add_css_class("krypton-icon-pill")
            dl_btn.connect("clicked", lambda *_, p=local_path: reveal_in_file_manager(self._get_window(), p))
        elif v.file_id in self._downloading_ids:
            dl_btn = Gtk.Button(
                icon_name="krypton-download-symbolic",
                tooltip_text=_("Downloading…"),
                sensitive=False,
                valign=Gtk.Align.CENTER,
            )
            dl_btn.add_css_class("circular")
            dl_btn.add_css_class("krypton-icon-pill")
        else:
            dl_btn = Gtk.Button(
                icon_name="krypton-download-symbolic",
                tooltip_text=_("Download"),
                valign=Gtk.Align.CENTER,
            )
            dl_btn.add_css_class("circular")
            dl_btn.add_css_class("krypton-icon-pill")
            dl_btn.connect("clicked", lambda *_, vid=v: self._download_video(vid))
        box.append(dl_btn)

        if v.is_image:
            play_btn = Gtk.Button(
                icon_name="krypton-image-x-generic-symbolic",
                tooltip_text=_("View Photo"),
                valign=Gtk.Align.CENTER,
            )
        else:
            play_btn = Gtk.Button(
                icon_name="krypton-playback-start-symbolic",
                tooltip_text=_("Play"),
                valign=Gtk.Align.CENTER,
            )
        play_btn.add_css_class("circular")
        play_btn.add_css_class("suggested-action")
        play_btn.connect("clicked", lambda *_, vid=v: self._open_photo_or_video(vid))
        box.append(play_btn)

        actions = self._make_video_menu_actions(v, client)
        box.append(self._make_more_menu_button(actions))

        row.set_child(box)

        api_url = client.api_base_url if client else ""
        thumb_src = _resolve_image_src(
            v.thumb_url,
            api_url,
            is_image=v.is_image,
            stream_url=v.stream_url,
        )
        if thumb_src:
            load_texture_from_file_or_cache(
                pic,
                thumb_src,
                self._img_pool,
                headers=headers,
                fallback_widget=t_ph,
                show_widget=pic,
            )

        return row

    def _make_video_grid_card(
        self,
        v: TelegramVideoItem,
        client: TelegramApiClient | None,
        headers: dict[str, str] | None,
    ) -> Gtk.Widget:
        is_dl = self._is_video_downloaded(v)
        parts = []
        if not v.is_image:
            dur = format_duration(v.duration_sec)
            if dur:
                parts.append(dur)
        if v.file_size > 0:
            parts.append(format_size(v.file_size))
        sub = " • ".join(parts) or (_("Photo") if v.is_image else _("Cloud Video"))

        card, pic = make_screenbox_card(
            title=v.title or _("Untitled"),
            subtitle=sub,
            placeholder_icon="krypton-image-x-generic-symbolic" if v.is_image else "krypton-video-placeholder-symbolic",
            badge_text=_("PHOTO") if v.is_image else (format_duration(v.duration_sec) or ""),
            top_badge_text=_("Offline") if is_dl else "",
            top_badge_icon="object-select-symbolic" if is_dl else "",
            card_width=236,
            thumb_height=132,
            on_activate=lambda vid=v: self._open_photo_or_video(vid),
            on_play=lambda vid=v: self._open_photo_or_video(vid),
            menu_actions=self._make_video_menu_actions(v, client),
        )

        api_url = client.api_base_url if client else ""
        thumb_src = _resolve_image_src(
            v.thumb_url,
            api_url,
            is_image=v.is_image,
            stream_url=v.stream_url,
        )
        if thumb_src:
            load_texture_from_file_or_cache(
                pic,
                thumb_src,
                self._img_pool,
                headers=headers,
                fallback_widget=getattr(pic, "_ph_icon", None),
                show_widget=pic,
            )
        return card

    def _make_channel_row(
        self,
        ch: TelegramChannelItem,
        client: TelegramApiClient | None,
        headers: dict[str, str] | None,
    ) -> Gtk.ListBoxRow:
        row = Gtk.ListBoxRow()
        row.add_css_class("krypton-tg-row")
        row._channel = ch  # type: ignore[attr-defined]

        box = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=12,
            margin_start=12,
            margin_end=12,
            margin_top=10,
            margin_bottom=10,
        )

        title_text = ch.title or (f"@{ch.username}" if ch.username else _("Channel"))
        av_frame, av_fallback, av_pic = _build_avatar_circle(50, title_text)
        box.append(av_frame)

        text_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=3,
            hexpand=True,
            valign=Gtk.Align.CENTER,
        )
        title_lbl = Gtk.Label(label=title_text, xalign=0, ellipsize=Pango.EllipsizeMode.END)
        title_lbl.add_css_class("heading")

        stats_parts: list[str] = []
        if ch.member_count > 0:
            stats_parts.append(_("{n} members").format(n=_format_compact_count(ch.member_count)))
        if ch.video_count > 0 or ch.post_count == 0:
            stats_parts.append(_("{n} videos").format(n=ch.video_count))
        if ch.post_count > 0:
            stats_parts.append(_("{n} posts").format(n=ch.post_count))
        if ch.username:
            stats_parts.append(f"@{ch.username}")
        sub_lbl = Gtk.Label(
            label=" • ".join(stats_parts),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        sub_lbl.add_css_class("caption")
        sub_lbl.add_css_class("dim-label")
        text_box.append(title_lbl)
        text_box.append(sub_lbl)
        box.append(text_box)

        ref_btn = Gtk.Button(
            icon_name="krypton-refresh-symbolic",
            tooltip_text=_("Refresh Channel"),
            valign=Gtk.Align.CENTER,
        )
        ref_btn.add_css_class("flat")
        ref_btn.add_css_class("circular")
        ref_btn.connect("clicked", lambda *_, c=ch: self._refresh_channel(c))
        box.append(ref_btn)

        rm_btn = Gtk.Button(
            icon_name="krypton-delete-symbolic",
            tooltip_text=_("Remove Channel"),
            valign=Gtk.Align.CENTER,
        )
        rm_btn.add_css_class("flat")
        rm_btn.add_css_class("circular")
        rm_btn.connect("clicked", lambda *_, c=ch: self._confirm_remove_channel(c))
        box.append(rm_btn)

        chev = Gtk.Image(icon_name="krypton-forward-symbolic", valign=Gtk.Align.CENTER)
        chev.set_opacity(0.6)
        box.append(chev)

        row.set_child(box)

        api_url = client.api_base_url if client else ""
        photo_src = _resolve_image_src(ch.photo, api_url)
        if photo_src:
            load_texture_from_file_or_cache(
                av_pic,
                photo_src,
                self._img_pool,
                headers=headers,
                fallback_widget=av_fallback,
                show_widget=av_pic,
            )
        return row

    def _make_album_post_row(
        self,
        post: _ChannelPostEntry,
        client: TelegramApiClient | None,
        headers: dict[str, str] | None,
    ) -> Gtk.ListBoxRow:
        row = Gtk.ListBoxRow(activatable=False)
        row.add_css_class("krypton-tg-row")

        col = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=10,
            margin_start=14,
            margin_end=14,
            margin_top=12,
            margin_bottom=12,
        )

        hdr = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, valign=Gtk.Align.CENTER)
        badge = Gtk.Label(label=_("Album · {n} items").format(n=len(post.album_items)))
        badge.add_css_class("krypton-tg-chip")
        hdr.append(badge)
        if post.views > 0:
            v_lbl = Gtk.Label(label=_("{n} views").format(n=_format_compact_count(post.views)))
            v_lbl.add_css_class("caption")
            v_lbl.add_css_class("dim-label")
            hdr.append(v_lbl)
        hdr.append(Gtk.Box(hexpand=True))

        dl_all_btn = Gtk.Button(
            icon_name="krypton-download-symbolic",
            tooltip_text=_("Download Album"),
        )
        dl_all_btn.add_css_class("circular")
        dl_all_btn.add_css_class("krypton-icon-pill")
        dl_all_btn.connect("clicked", lambda *_, items=post.album_items: self._download_album(items))
        hdr.append(dl_all_btn)
        col.append(hdr)

        if post.caption:
            cap_lbl = Gtk.Label(
                label=post.caption.strip(),
                xalign=0,
                wrap=True,
                wrap_mode=Pango.WrapMode.WORD_CHAR,
                lines=3,
                ellipsize=Pango.EllipsizeMode.END,
            )
            col.append(cap_lbl)

        strip_scroll = Gtk.ScrolledWindow(hexpand=True)
        strip_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
        strip_scroll.set_propagate_natural_height(True)
        strip = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10)

        api_url = client.api_base_url if client else ""
        for item in post.album_items:
            tile_frame = Gtk.Frame(
                width_request=126,
                height_request=84,
                hexpand=False,
                vexpand=False,
                overflow=Gtk.Overflow.HIDDEN,
            )
            tile_frame.add_css_class("krypton-thumb-box")

            tile_ov = Gtk.Overlay(width_request=126, height_request=84)
            ph = Gtk.Image(
                icon_name="krypton-image-x-generic-symbolic" if item.is_image else "krypton-video-placeholder-symbolic",
                pixel_size=24,
                halign=Gtk.Align.CENTER,
                valign=Gtk.Align.CENTER,
            )
            ph.set_opacity(0.5)
            tile_ov.set_child(ph)

            pic = Gtk.Picture(
                can_shrink=True,
                content_fit=Gtk.ContentFit.COVER,
                width_request=126,
                height_request=84,
                visible=False,
            )
            tile_ov.add_overlay(pic)

            badge_lbl = Gtk.Label(
                label=_("PHOTO") if item.is_image else (format_duration(item.duration_sec) or _("VIDEO")),
                halign=Gtk.Align.END,
                valign=Gtk.Align.END,
                margin_end=4,
                margin_bottom=4,
            )
            badge_lbl.add_css_class("krypton-dur-pill")
            tile_ov.add_overlay(badge_lbl)

            tile_frame.set_child(tile_ov)
            tap = Gtk.GestureClick(button=1)
            tap.connect("released", lambda _g, n, _x, _y, it=item: self._open_photo_or_video(it) if n >= 1 else None)
            tile_frame.add_controller(tap)
            strip.append(tile_frame)

            tsrc = _resolve_image_src(
                item.thumb_url,
                api_url,
                is_image=item.is_image,
                stream_url=item.stream_url,
            )
            if tsrc:
                load_texture_from_file_or_cache(
                    pic,
                    tsrc,
                    self._img_pool,
                    headers=headers,
                    fallback_widget=ph,
                    show_widget=pic,
                )

        strip_scroll.set_child(strip)
        col.append(strip_scroll)
        row.set_child(col)
        return row

    def _make_text_post_row(self, post: _ChannelPostEntry) -> Gtk.ListBoxRow:
        row = Gtk.ListBoxRow(activatable=False)
        row.add_css_class("krypton-tg-row")

        col = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=6,
            margin_start=14,
            margin_end=14,
            margin_top=12,
            margin_bottom=12,
        )
        txt = Gtk.Label(
            label=(post.caption or "").strip() or _("Text post"),
            xalign=0,
            wrap=True,
            wrap_mode=Pango.WrapMode.WORD_CHAR,
            selectable=True,
        )
        col.append(txt)

        meta_parts: list[str] = []
        if post.date:
            meta_parts.append(post.date[:10])
        if post.views > 0:
            meta_parts.append(_("{n} views").format(n=_format_compact_count(post.views)))
        if meta_parts:
            m_lbl = Gtk.Label(label=" • ".join(meta_parts), xalign=0)
            m_lbl.add_css_class("caption")
            m_lbl.add_css_class("dim-label")
            col.append(m_lbl)

        row.set_child(col)
        return row

    # ── User Actions & Interactions ───────────────────────────────────────────

    def _on_cloud_sub_toggled(self, btn: Gtk.ToggleButton) -> None:
        if not btn.get_active():
            return
        new_mode = "videos" if btn is self._cloud_vid_btn else "channels"
        if new_mode == self._cloud_mode and self._selected_channel is None:
            return
        self._cloud_mode = new_mode
        self._selected_channel = None
        if self._on_nav_changed is not None:
            self._on_nav_changed()

        if (new_mode == "videos" and self._videos) or (new_mode == "channels" and self._channels):
            self._render_cloud_list()
        else:
            self._fetch_cloud_data()

    def _on_my_cloud_filter_toggled(self, btn: Gtk.ToggleButton, mode: str) -> None:
        if not btn.get_active():
            return
        self._my_cloud_filter = mode
        self._render_cloud_list()

    def _on_channel_type_toggled(self, btn: Gtk.ToggleButton, post_type: str | None) -> None:
        if not btn.get_active():
            return
        if self._channel_post_type == post_type:
            return
        self._channel_post_type = post_type
        if self._selected_channel is not None:
            self._fetch_channel_feed(self._selected_channel, reset_posts=True)

    def _on_grid_list_toggled(self, _btn: Gtk.Button) -> None:
        self._grid_mode = not self._grid_mode
        self._view_toggle_btn.set_icon_name(
            "krypton-view-list-symbolic" if self._grid_mode else "krypton-view-grid-symbolic"
        )
        self._render_cloud_list()

    def _on_my_cloud_empty_action(self) -> None:
        if self._videos and (self._search_query or self._my_cloud_filter != "all"):
            self._my_cloud_filter = "all"
            self._my_cloud_chip_btns["all"].set_active(True)
            self._search_entry.set_text("")
        else:
            self._fetch_cloud_data(force=True)

    def _on_search_changed(self, entry: Gtk.SearchEntry) -> None:
        self._search_query = entry.get_text().strip().lower()
        self._render_cloud_list()

    def _on_sort_changed(self, dd: Gtk.DropDown, _gp: Any) -> None:
        self._sort_mode = dd.get_selected()
        self._render_cloud_list()

    def _on_hero_play(self) -> None:
        featured, _is_cont = self._resolve_continue_video()
        if featured is not None:
            self._open_photo_or_video(featured)

    def _on_hero_shuffle(self) -> None:
        if not self._videos:
            return
        playable = [v for v in self._videos if not v.is_image] or self._videos
        self._open_photo_or_video(random.choice(playable))

    def _on_continue_play(self) -> None:
        featured, _is_cont = self._resolve_continue_video()
        if featured is not None:
            self._open_photo_or_video(featured)

    def _on_continue_download(self) -> None:
        featured, _is_cont = self._resolve_continue_video()
        if featured is None:
            return
        local_path = self._get_downloaded_local_path(featured)
        if local_path:
            reveal_in_file_manager(self._get_window(), local_path)
        else:
            self._download_video(featured)

    def _enter_channel(self, ch: TelegramChannelItem) -> None:
        self._selected_channel = ch
        self._channel_posts.clear()
        self._channel_stats.clear()
        self._channel_post_type = None
        self._chan_type_btns[None].set_active(True)
        self._cloud_view_stack.set_visible_child_name("channel_feed")
        self._chan_back_btn.set_visible(True)
        self._add_channel_btn.set_visible(False)
        if self._on_nav_changed is not None:
            self._on_nav_changed()
        self._fetch_channel_feed(ch, reset_posts=True)

    def _exit_channel(self) -> None:
        self._selected_channel = None
        self._channel_posts.clear()
        self._channel_stats.clear()
        if self._on_nav_changed is not None:
            self._on_nav_changed()
        if self._channels:
            self._render_cloud_list()
        else:
            self._fetch_cloud_data(force=True)

    def _refresh_selected_channel(self) -> None:
        if self._selected_channel is not None:
            self._refresh_channel(self._selected_channel)

    def _refresh_channel(self, ch: TelegramChannelItem) -> None:
        client = self._active_client()
        if not client:
            return
        ref_fn = getattr(client, "refresh_channel", None)
        if not callable(ref_fn):
            if self._selected_channel and self._selected_channel.channel_id == ch.channel_id:
                self._fetch_channel_feed(ch, reset_posts=True)
            else:
                self._fetch_cloud_data(force=True)
            return

        self._on_toast(_("Refreshing {name}…").format(name=ch.title or ch.username or _("channel")))

        def work() -> None:
            try:
                ref_fn(ch.channel_id)
            except Exception as err:
                GLib.idle_add(self._on_toast, str(err))
                return

            def after() -> bool:
                if self._selected_channel and self._selected_channel.channel_id == ch.channel_id:
                    self._fetch_channel_feed(ch, reset_posts=True)
                else:
                    self._fetch_cloud_data(force=True)
                return False

            GLib.idle_add(after)

        threading.Thread(target=work, daemon=True, name="krypton-tg-chan-refresh").start()

    def _load_more_channel_posts(self) -> None:
        if self._selected_channel is not None:
            self._fetch_channel_feed(self._selected_channel, reset_posts=False)

    def _on_row_activated(self, _lb: Gtk.ListBox, row: Gtk.ListBoxRow) -> None:
        ch = getattr(row, "_channel", None)
        if ch is not None:
            self._enter_channel(ch)
            return
        v = getattr(row, "_tg_video", None)
        if v is not None:
            self._open_photo_or_video(v)

    def _resolve_playable_url(self, video: TelegramVideoItem) -> str:
        client = self._active_client()
        headers = self._client_headers(client)
        return get_mtproto_proxy().resolve_stream_url(video, headers=headers)

    def _open_photo_or_video(self, video: TelegramVideoItem) -> None:
        if video.is_image:
            self._open_photo_viewer(video)
        else:
            self._play_video(video)

    def _play_video(self, video: TelegramVideoItem) -> None:
        self._save_last_tg_video(video)
        local_path = self._get_downloaded_local_path(video)
        url = local_path or self._resolve_playable_url(video)
        logger.info(
            "Telegram play title=%r msg_id=%d size=%d url=%s",
            video.title,
            video.message_id,
            video.file_size,
            scrub_sensitive_text(url),
        )
        if self._cloud_mode == "videos" and self._selected_channel is None:
            self._update_continue_card(self._active_client(), self._client_headers(self._active_client()))
        client = self._active_client()
        api_url = client.api_base_url if client else ""
        art = _resolve_image_src(
            getattr(video, "thumb_file_id", "") or video.thumb_url,
            api_url,
            is_image=video.is_image,
            stream_url=video.stream_url,
        )
        try:
            sig = inspect.signature(self._on_play_stream)
            params = list(sig.parameters.values())
            accepts_art = len(params) >= 3 or any(
                p.kind == inspect.Parameter.VAR_POSITIONAL for p in params
            )
        except (TypeError, ValueError):
            accepts_art = False
        if accepts_art:
            self._on_play_stream(url, video.title, art)  # type: ignore[call-arg]
        else:
            self._on_play_stream(url, video.title)

    def _open_photo_viewer(self, video: TelegramVideoItem) -> None:
        client = self._active_client()
        headers = self._client_headers(client)
        api_url = client.api_base_url if client else ""
        local_path = self._get_downloaded_local_path(video)
        src = local_path or _resolve_image_src(
            video.stream_url or video.thumb_url,
            api_url,
            is_image=True,
            stream_url=video.stream_url,
        )

        dlg = Adw.Dialog(
            title=video.title or _("Telegram Photo"),
            content_width=860,
            content_height=620,
        )
        toolbar = Adw.ToolbarView()
        header = Adw.HeaderBar()

        dl_btn = Gtk.Button(
            icon_name="object-select-symbolic" if local_path else "krypton-download-symbolic",
            tooltip_text=_("Show in Folder") if local_path else _("Download Photo"),
        )
        dl_btn.connect(
            "clicked",
            lambda *_: (
                reveal_in_file_manager(self._get_window(), local_path)
                if local_path
                else self._download_video(video)
            ),
        )
        header.pack_start(dl_btn)

        if client is not None and video.file_id:
            share_btn = Gtk.Button(label=_("Share Link"))
            share_btn.add_css_class("pill")
            share_btn.connect("clicked", lambda *_: self._share_video_link(video))
            header.pack_end(share_btn)

        toolbar.add_top_bar(header)

        ov = Gtk.Overlay(hexpand=True, vexpand=True)
        spinner = Adw.Spinner(halign=Gtk.Align.CENTER, valign=Gtk.Align.CENTER)
        spinner.set_size_request(36, 36)
        ov.set_child(spinner)

        pic = Gtk.Picture(
            can_shrink=True,
            content_fit=Gtk.ContentFit.CONTAIN,
            hexpand=True,
            vexpand=True,
            visible=False,
        )
        ov.add_overlay(pic)
        toolbar.set_content(ov)
        dlg.set_child(toolbar)
        dlg.present(self._get_window())

        if src:
            load_texture_from_file_or_cache(
                pic,
                src,
                self._img_pool,
                headers=headers,
                fallback_widget=spinner,
                show_widget=pic,
            )

    def _download_video(self, video: TelegramVideoItem) -> None:
        client = self._active_client()
        if not client:
            return
        dest = self._get_download_dest(video)
        source_url = video.stream_url if video.is_image else self._resolve_playable_url(video)
        if not source_url:
            self._on_toast(_("Download unavailable for this item"))
            return

        if video.file_id:
            self._downloading_ids.add(video.file_id)
            self._render_cloud_list()
        self._on_toast(_("Downloading {name}…").format(name=video.title))

        def work() -> None:
            try:
                download_to_file(source_url, dest, client_key=client.client_key)

                def ok() -> bool:
                    self._downloading_ids.discard(video.file_id)
                    self._render_cloud_list()
                    self._on_toast(_("Saved to {path}").format(path=dest))
                    return False

                GLib.idle_add(ok)
            except Exception as err:
                def fail() -> bool:
                    self._downloading_ids.discard(video.file_id)
                    self._render_cloud_list()
                    self._on_toast(_("Download failed: {err}").format(err=err))
                    return False

                GLib.idle_add(fail)

        threading.Thread(target=work, daemon=True, name="krypton-tg-dl").start()

    def _download_album(self, items: list[TelegramVideoItem]) -> None:
        for item in items:
            if not self._is_video_downloaded(item):
                self._download_video(item)

    def _share_video_link(self, video: TelegramVideoItem) -> None:
        client = self._active_client()
        if not client or not video.file_id:
            return
        share_fn = getattr(client, "create_share_link", None)
        if not callable(share_fn):
            self._on_toast(_("Share link requires an updated API client"))
            return

        self._on_toast(_("Creating share link…"))

        def work() -> None:
            try:
                res = share_fn(video.file_id)
                if isinstance(res, str):
                    url = res.strip()
                elif isinstance(res, dict):
                    url = str(res.get("share_url") or res.get("url") or "").strip()
                else:
                    url = str(getattr(res, "share_url", "") or getattr(res, "url", "") or "").strip()

                if not url:
                    raise ApiError(_("Empty share URL returned."))

                def apply() -> bool:
                    disp = Gdk.Display.get_default()
                    if disp is not None:
                        disp.get_clipboard().set(url)
                    self._on_toast(_("Share link copied to clipboard"))
                    return False

                GLib.idle_add(apply)
            except Exception as err:
                GLib.idle_add(self._on_toast, _("Share failed: {err}").format(err=err))

        threading.Thread(target=work, daemon=True, name="krypton-tg-share").start()

    def _confirm_delete_video(self, video: TelegramVideoItem) -> None:
        db_id = str(getattr(video, "db_id", "") or "").strip()
        if not db_id:
            self._on_toast(_("Cannot delete item without a cloud ID"))
            return
        dialog = Adw.AlertDialog(
            heading=_("Delete from Cloud?"),
            body=_("This permanently removes “{name}” from your Telegram Cloud library.").format(
                name=video.title or _("this file")
            ),
        )
        dialog.add_response("cancel", _("Cancel"))
        dialog.add_response("delete", _("Delete"))
        dialog.set_response_appearance("delete", Adw.ResponseAppearance.DESTRUCTIVE)
        dialog.set_default_response("cancel")

        def on_resp(_d: Adw.AlertDialog, resp: str) -> None:
            if resp == "delete":
                self._delete_video(video, db_id)

        dialog.connect("response", on_resp)
        dialog.present(self._get_window())

    def _delete_video(self, video: TelegramVideoItem, db_id: str) -> None:
        client = self._active_client()
        if not client:
            return
        del_fn = getattr(client, "delete_video", None)
        if not callable(del_fn):
            self._on_toast(_("Cloud deletion requires an updated API client"))
            return

        def work() -> None:
            try:
                res = del_fn(db_id)
                if res is False:
                    raise ApiError(_("Server rejected deletion"))

                def ok() -> bool:
                    self._videos = [
                        v
                        for v in self._videos
                        if str(getattr(v, "db_id", "") or "") != db_id and v.file_id != video.file_id
                    ]
                    self._render_cloud_list()
                    self._on_toast(_("Deleted from Telegram Cloud"))
                    return False

                GLib.idle_add(ok)
            except Exception as err:
                GLib.idle_add(self._on_toast, _("Delete failed: {err}").format(err=err))

        threading.Thread(target=work, daemon=True, name="krypton-tg-del").start()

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

            def work() -> None:
                try:
                    client.add_channel(username)

                    def ok() -> bool:
                        self._on_toast(_("Channel added"))
                        self._fetch_cloud_data(force=True)
                        return False

                    GLib.idle_add(ok)
                except ApiError as err:
                    GLib.idle_add(self._on_toast, str(err))

            threading.Thread(target=work, daemon=True, name="krypton-tg-add-ch").start()

        dialog.connect("response", on_resp)
        dialog.present(self._get_window())

    def _confirm_remove_channel(self, ch: TelegramChannelItem) -> None:
        dialog = Adw.AlertDialog(
            heading=_("Remove Channel?"),
            body=_("Unsubscribe from “{name}” in Krypton Player?").format(
                name=ch.title or ch.username or _("channel")
            ),
        )
        dialog.add_response("cancel", _("Cancel"))
        dialog.add_response("remove", _("Remove"))
        dialog.set_response_appearance("remove", Adw.ResponseAppearance.DESTRUCTIVE)

        def on_resp(_d: Adw.AlertDialog, resp: str) -> None:
            if resp == "remove":
                self._remove_channel(ch.channel_id)

        dialog.connect("response", on_resp)
        dialog.present(self._get_window())

    def _remove_channel(self, channel_id: int) -> None:
        client = self._active_client()
        if not client:
            return

        def work() -> None:
            try:
                client.remove_channel(channel_id)

                def ok() -> bool:
                    self._channels = [c for c in self._channels if c.channel_id != channel_id]
                    if self._selected_channel and self._selected_channel.channel_id == channel_id:
                        self._selected_channel = None
                    self._on_toast(_("Channel removed"))
                    self._fetch_cloud_data(force=True)
                    return False

                GLib.idle_add(ok)
            except ApiError as err:
                GLib.idle_add(self._on_toast, str(err))

        threading.Thread(target=work, daemon=True, name="krypton-tg-rm-ch").start()

    # ── Public Navigation & Search API ────────────────────────────────────────

    def can_go_back(self) -> bool:
        return self._selected_channel is not None

    def navigate_up(self) -> None:
        self._exit_channel()

    def set_search_query(self, query: str) -> None:
        if hasattr(self, "_search_entry") and self._search_entry.get_text() != query:
            self._search_entry.set_text(query)
