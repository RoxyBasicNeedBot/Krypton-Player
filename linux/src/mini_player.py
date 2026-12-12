# mini_player.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

import os
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, Gtk, Pango

from .media_scanner import format_duration, thumbnail_cache_path
from .ui_helpers import set_picture_from_path


class MiniPlayerBar(Gtk.Box):
    """Screenbox-style persistent bottom Mini-Player bar in Krypton monochrome palette."""

    def __init__(
        self,
        *,
        on_expand: Callable[[], None],
        on_play_pause: Callable[[], None],
        on_prev: Callable[[], None],
        on_next: Callable[[], None],
        on_seek: Callable[[float], None],
        on_volume_change: Callable[[float], None],
        on_toggle_mute: Callable[[], None],
        on_open_queue: Callable[[], None],
        on_stop: Callable[[], None],
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0, visible=False)
        self.add_css_class("krypton-mini-shell")

        self._on_expand = on_expand
        self._on_seek = on_seek
        self._on_volume_change = on_volume_change
        self._seeking = False
        self._syncing_vol = False
        self._duration = 0.0
        self._last_path = ""

        # Outer monochrome glass card matching Cine/Krypton obsidian aesthetic
        card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        card.add_css_class("krypton-mini-card")

        # Top slim interactive seek row
        seek_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        self._elapsed_lbl = Gtk.Label(label="0:00", width_chars=5, xalign=1)
        self._elapsed_lbl.add_css_class("numeric")
        self._elapsed_lbl.add_css_class("krypton-mini-time")

        self._seek_adj = Gtk.Adjustment(value=0, lower=0, upper=100, step_increment=2, page_increment=10)
        self._seek_scale = Gtk.Scale(
            orientation=Gtk.Orientation.HORIZONTAL,
            adjustment=self._seek_adj,
            hexpand=True,
            draw_value=False,
        )
        self._seek_scale.add_css_class("krypton-mini-scale")
        self._seek_handler = self._seek_scale.connect("value-changed", self._handle_seek_changed)

        self._total_lbl = Gtk.Label(label="0:00", width_chars=5, xalign=0)
        self._total_lbl.add_css_class("numeric")
        self._total_lbl.add_css_class("krypton-mini-time")

        seek_row.append(self._elapsed_lbl)
        seek_row.append(self._seek_scale)
        seek_row.append(self._total_lbl)
        card.append(seek_row)

        # Bottom main controls row: [Expand+Thumb+Info] [Prev Play/Pause Next] [Volume Queue Stop]
        main_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10)

        # Left info + artwork + expand button
        left_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, hexpand=True)
        expand_btn = Gtk.Button(
            icon_name="krypton-chevron-up-symbolic",
            tooltip_text=_("Expand Full Player"),
            valign=Gtk.Align.CENTER,
        )
        expand_btn.add_css_class("flat")
        expand_btn.add_css_class("circular")
        expand_btn.connect("clicked", lambda *_: self._on_expand())
        left_box.append(expand_btn)

        thumb_overlay = Gtk.Overlay(width_request=48, height_request=48)
        thumb_overlay.add_css_class("krypton-mini-thumb-wrap")
        self._thumb_icon = Gtk.Image(
            icon_name="krypton-audio-x-generic-symbolic",
            pixel_size=22,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        self._thumb_icon.set_opacity(0.6)
        thumb_overlay.set_child(self._thumb_icon)

        self._thumb_pic = Gtk.Picture(
            can_shrink=True,
            content_fit=Gtk.ContentFit.COVER,
            width_request=48,
            height_request=48,
        )
        thumb_overlay.add_overlay(self._thumb_pic)

        art_frame = Gtk.Frame(child=Adw.Clamp(maximum_size=48, child=thumb_overlay))
        art_frame.add_css_class("krypton-sb-frame")
        tap_expand = Gtk.GestureClick(button=1)
        tap_expand.connect("released", lambda g, n, x, y: self._on_expand() if n >= 1 else None)
        art_frame.add_controller(tap_expand)
        left_box.append(art_frame)

        info_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=1, valign=Gtk.Align.CENTER, hexpand=True)
        self._title_lbl = Gtk.Label(label=_("Not Playing"), xalign=0, ellipsize=Pango.EllipsizeMode.END)
        self._title_lbl.add_css_class("heading")
        self._sub_lbl = Gtk.Label(label="", xalign=0, ellipsize=Pango.EllipsizeMode.END)
        self._sub_lbl.add_css_class("krypton-sb-sub")
        info_box.append(self._title_lbl)
        info_box.append(self._sub_lbl)
        left_box.append(info_box)
        main_row.append(left_box)

        # Center transport buttons
        transport = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6, valign=Gtk.Align.CENTER)
        self._prev_btn = Gtk.Button(icon_name="krypton-skip-backward-symbolic", tooltip_text=_("Previous"))
        self._prev_btn.add_css_class("flat")
        self._prev_btn.add_css_class("circular")
        self._prev_btn.connect("clicked", lambda *_: on_prev())

        self._play_btn = Gtk.Button(icon_name="krypton-playback-start-symbolic", tooltip_text=_("Play / Pause"))
        self._play_btn.add_css_class("circular")
        self._play_btn.add_css_class("suggested-action")
        self._play_btn.connect("clicked", lambda *_: on_play_pause())

        self._next_btn = Gtk.Button(icon_name="krypton-skip-forward-symbolic", tooltip_text=_("Next"))
        self._next_btn.add_css_class("flat")
        self._next_btn.add_css_class("circular")
        self._next_btn.connect("clicked", lambda *_: on_next())

        transport.append(self._prev_btn)
        transport.append(self._play_btn)
        transport.append(self._next_btn)
        main_row.append(transport)

        # Right utility controls (Mute + Vol slider + Queue + Stop)
        right_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6, valign=Gtk.Align.CENTER)
        self._mute_btn = Gtk.Button(icon_name="krypton-volume-max-symbolic", tooltip_text=_("Mute"))
        self._mute_btn.add_css_class("flat")
        self._mute_btn.add_css_class("circular")
        self._mute_btn.connect("clicked", lambda *_: on_toggle_mute())
        right_box.append(self._mute_btn)

        self._vol_adj = Gtk.Adjustment(value=100, lower=0, upper=100, step_increment=5, page_increment=10)
        self._vol_scale = Gtk.Scale(
            orientation=Gtk.Orientation.HORIZONTAL,
            adjustment=self._vol_adj,
            width_request=84,
            draw_value=False,
        )
        self._vol_scale.add_css_class("krypton-mini-scale")
        self._vol_scale.connect("value-changed", self._handle_vol_changed)
        right_box.append(self._vol_scale)

        queue_btn = Gtk.Button(icon_name="krypton-queue-symbolic", tooltip_text=_("Play Queue"))
        queue_btn.add_css_class("flat")
        queue_btn.add_css_class("circular")
        queue_btn.connect("clicked", lambda *_: on_open_queue())
        right_box.append(queue_btn)

        stop_btn = Gtk.Button(icon_name="krypton-close-symbolic", tooltip_text=_("Stop and Close Mini-Player"))
        stop_btn.add_css_class("flat")
        stop_btn.add_css_class("circular")
        stop_btn.connect("clicked", lambda *_: on_stop())
        right_box.append(stop_btn)

        main_row.append(right_box)
        card.append(main_row)
        self.append(card)

    def _handle_seek_changed(self, scale: Gtk.Scale) -> None:
        if not self._seeking:
            self._on_seek(scale.get_value())

    def _handle_vol_changed(self, scale: Gtk.Scale) -> None:
        if not self._syncing_vol:
            self._on_volume_change(scale.get_value())

    def update_media_info(self, path: str, title: str, subtitle: str, is_video: bool) -> None:
        self._title_lbl.set_label(title or os.path.splitext(os.path.basename(path or ""))[0] or _("Playing"))
        self._sub_lbl.set_label(subtitle)
        self._thumb_icon.set_from_icon_name(
            "krypton-video-x-generic-symbolic" if is_video else "krypton-audio-x-generic-symbolic"
        )
        if path and path != self._last_path:
            self._last_path = path
            loaded = False
            if os.path.exists(path):
                try:
                    st = os.stat(path)
                    thumb = thumbnail_cache_path(path, st.st_size, st.st_mtime)
                    loaded = set_picture_from_path(self._thumb_pic, thumb, 96, 96)
                except OSError:
                    pass
            if not loaded:
                self._thumb_pic.set_paintable(None)
            self._thumb_icon.set_visible(not loaded)

    def update_playback(self, paused: bool) -> None:
        self._play_btn.set_icon_name(
            "krypton-playback-start-symbolic" if paused else "krypton-playback-pause-symbolic"
        )

    def update_position(self, pos: float, duration: float) -> None:
        if duration > 0:
            self._duration = duration
            self._seek_adj.set_upper(duration)
            self._total_lbl.set_label(format_duration(duration) or "0:00")
        if pos >= 0:
            self._elapsed_lbl.set_label(format_duration(pos) or "0:00")
            self._seeking = True
            self._seek_scale.handler_block(self._seek_handler)
            self._seek_adj.set_value(min(pos, max(self._duration, pos)))
            self._seek_scale.handler_unblock(self._seek_handler)
            self._seeking = False

    def update_volume(self, vol: float, muted: bool) -> None:
        self._syncing_vol = True
        self._vol_adj.set_value(max(0.0, min(100.0, vol)))
        self._syncing_vol = False
        icon = "krypton-volume-mute-symbolic" if (muted or vol <= 0) else (
            "krypton-volume-low-symbolic" if vol < 35 else (
                "krypton-volume-mid-symbolic" if vol < 70 else "krypton-volume-max-symbolic"
            )
        )
        self._mute_btn.set_icon_name(icon)
