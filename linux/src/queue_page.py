# queue_page.py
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

from gi.repository import Gtk, Pango

from .ui_helpers import make_page_header


class PlayQueuePage(Gtk.Box):
    """Screenbox-style Play Queue view synced with live mpv playlist."""

    def __init__(
        self,
        *,
        get_playlist_items: Callable[[], list[dict]],
        on_jump_to_index: Callable[[int], None],
        on_remove_index: Callable[[int], None],
        on_clear_queue: Callable[[], None],
        on_toggle_shuffle: Callable[[], None],
        on_add_files: Callable[[], None],
        on_add_folder: Callable[[], None],
        on_add_url: Callable[[], None],
        on_expand_player: Callable[[], None],
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)
        self.add_css_class("krypton-hub-page")

        self._get_items = get_playlist_items
        self._on_jump = on_jump_to_index
        self._on_remove = on_remove_index
        self._on_clear = on_clear_queue
        self._on_shuffle = on_toggle_shuffle
        self._on_add_files = on_add_files
        self._on_add_folder = on_add_folder
        self._on_add_url = on_add_url
        self._on_expand_player = on_expand_player
        self._search_query = ""

        self._build_ui()

    def _build_ui(self) -> None:
        expand_btn = Gtk.Button(label=_("Now Playing"), tooltip_text=_("Open Full Player"))
        expand_btn.add_css_class("pill")
        expand_btn.add_css_class("krypton-pill-btn")
        expand_btn.connect("clicked", lambda *_: self._on_expand_player())

        shuffle_btn = Gtk.Button(icon_name="krypton-playlist-shuffle-symbolic", tooltip_text=_("Shuffle Queue"))
        shuffle_btn.add_css_class("circular")
        shuffle_btn.add_css_class("krypton-icon-pill")
        shuffle_btn.connect("clicked", lambda *_: self._on_shuffle())

        clear_btn = Gtk.Button(icon_name="krypton-delete-symbolic", tooltip_text=_("Clear Queue"))
        clear_btn.add_css_class("circular")
        clear_btn.add_css_class("krypton-icon-pill")
        clear_btn.connect("clicked", lambda *_: self._on_clear())

        add_wrap = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=0)
        add_wrap.add_css_class("linked")
        add_wrap.add_css_class("krypton-split-pill")
        add_primary = Gtk.Button()
        add_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        add_inner.append(Gtk.Image(icon_name="krypton-list-add-symbolic", pixel_size=16))
        add_inner.append(Gtk.Label(label=_("Add files")))
        add_primary.set_child(add_inner)
        add_primary.connect("clicked", lambda *_: self._on_add_files())

        pop = Gtk.Popover()
        pbox = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
        for lbl, fn in (
            (_("Add Files"), self._on_add_files),
            (_("Add Folder"), self._on_add_folder),
            (_("Add URL"), self._on_add_url),
        ):
            b = Gtk.Button(label=lbl, has_frame=False)
            b.add_css_class("krypton-menu-item")
            b.connect("clicked", lambda _b, cb=fn, pp=pop: (pp.popdown(), cb()))
            pbox.append(b)
        pop.set_child(pbox)
        add_drop = Gtk.MenuButton(popover=pop, icon_name="krypton-chevron-down-symbolic")
        add_wrap.append(add_primary)
        add_wrap.append(add_drop)

        self._expand_btn = expand_btn
        header_bar, _lbl = make_page_header(
            _("Play queue"),
            subtitle=_("Reorder, shuffle, and jump across active playback tracks."),
            actions=[expand_btn, shuffle_btn, clear_btn, add_wrap],
        )
        self.append(header_bar)

        scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12)
        body.set_margin_start(28)
        body.set_margin_end(28)
        body.set_margin_top(6)
        body.set_margin_bottom(56)

        self._list_box = Gtk.ListBox(selection_mode=Gtk.SelectionMode.NONE)
        self._list_box.add_css_class("krypton-song-list")
        body.append(self._list_box)

        self._empty_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=10,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            visible=False,
        )
        self._empty_box.set_margin_top(48)
        self._empty_box.add_css_class("krypton-empty-panel")
        empty_icon = Gtk.Image(icon_name="krypton-queue-symbolic", pixel_size=52)
        empty_icon.set_opacity(0.6)
        empty_title = Gtk.Label(label=_("Queue is empty"))
        empty_title.add_css_class("title-3")
        empty_sub = Gtk.Label(
            label=_("Play a video or song or use Add files to build your active playback queue."),
            wrap=True,
            justify=Gtk.Justification.CENTER,
        )
        empty_sub.add_css_class("krypton-sb-sub")
        self._empty_box.append(empty_icon)
        self._empty_box.append(empty_title)
        self._empty_box.append(empty_sub)
        body.append(self._empty_box)

        scroll.set_child(body)
        self.append(scroll)

    def set_search_query(self, query: str) -> None:
        self._search_query = query.strip().lower()
        self.refresh_queue()

    def refresh_queue(self) -> None:
        while child := self._list_box.get_first_child():
            self._list_box.remove(child)

        items = self._get_items()
        self._expand_btn.set_sensitive(bool(items))

        filtered = []
        for idx, item in enumerate(items):
            filename = item.get("filename", "") or ""
            title = item.get("title") or os.path.basename(filename) or f"Track {idx + 1}"
            if self._search_query and self._search_query not in title.lower():
                continue
            filtered.append((idx, title, filename, bool(item.get("current") or item.get("playing"))))

        self._empty_box.set_visible(not filtered)
        self._list_box.set_visible(bool(filtered))

        for idx, title, filename, is_current in filtered:
            row = Gtk.ListBoxRow()
            if is_current:
                row.add_css_class("krypton-queue-active")
            box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
            box.set_margin_start(12)
            box.set_margin_end(10)
            box.set_margin_top(8)
            box.set_margin_bottom(8)

            idx_icon = Gtk.Image(
                icon_name="krypton-playback-start-symbolic" if is_current else "krypton-queue-symbolic",
                pixel_size=16,
            )
            box.append(idx_icon)

            info = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2, hexpand=True)
            t_lbl = Gtk.Label(label=str(title), xalign=0, ellipsize=Pango.EllipsizeMode.END)
            t_lbl.add_css_class("heading")
            sub_lbl = Gtk.Label(
                label=os.path.dirname(filename) if os.path.dirname(filename) else filename,
                xalign=0,
                ellipsize=Pango.EllipsizeMode.MIDDLE,
            )
            sub_lbl.add_css_class("krypton-sb-sub")
            info.append(t_lbl)
            info.append(sub_lbl)
            box.append(info)

            rm_btn = Gtk.Button(icon_name="krypton-close-symbolic", tooltip_text=_("Remove"))
            rm_btn.add_css_class("flat")
            rm_btn.add_css_class("circular")
            rm_btn.add_css_class("circular")
            rm_btn.connect("clicked", lambda _b, i=idx: self._on_remove(i))
            box.append(rm_btn)

            tap = Gtk.GestureClick(button=1)
            tap.connect("released", lambda g, n, x, y, i=idx: self._on_jump(i) if n >= 1 else None)
            info.add_controller(tap)

            row.set_child(box)
            self._list_box.append(row)
