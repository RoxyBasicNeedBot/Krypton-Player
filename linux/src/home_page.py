# home_page.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

import json
import os
from concurrent.futures import ThreadPoolExecutor
from gettext import gettext as _
from typing import Callable

from gi.repository import GLib, Gtk

from .media_scanner import (
    AUDIO_EXTENSIONS,
    LocalAudioItem,
    LocalVideoItem,
    format_duration,
    format_quality_badge,
    format_size,
    probe_and_cover_art,
    probe_and_thumbnail,
    thumbnail_cache_path,
)
from .preferences import settings
from .ui_helpers import (
    make_layout_option_card,
    make_page_header,
    make_screenbox_card,
    reveal_in_file_manager,
    set_picture_from_path,
    update_screenbox_card,
)
from .utils import WATCH_HISTORY_JSONL


class HomePage(Gtk.Box):
    """Screenbox-inspired Home hub with Recent history cards and Open split menu."""

    def __init__(
        self,
        *,
        on_play_path: Callable[[str, bool], None],
        on_open_files: Callable[[], None],
        on_open_folder: Callable[[], None],
        on_open_url: Callable[[], None],
        on_navigate_page: Callable[[str], None],
        get_parent_window: Callable[[], Gtk.Window],
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)
        self.add_css_class("krypton-hub-page")

        self._on_play_path = on_play_path
        self._on_open_files = on_open_files
        self._on_open_folder = on_open_folder
        self._on_open_url = on_open_url
        self._on_navigate_page = on_navigate_page
        self._get_window = get_parent_window
        self._search_query = ""
        self._entries: list[dict] = []
        self._thumb_pool = ThreadPoolExecutor(max_workers=2, thread_name_prefix="krypton-home-thumb")
        self._pending_thumbs: set[str] = set()
        self._recent_meta: dict[str, dict] = {}
        self._recent_targets: dict[str, tuple[Gtk.Picture, float]] = {}

        self._build_ui()
        self.refresh_recent()

    def _build_ui(self) -> None:
        split_btn = self._build_open_split_button(suggested=False)
        header_bar, _lbl = make_page_header(
            _("Home"),
            subtitle=_("Resume recent playback, browse local folders, or stream from cloud."),
            actions=[split_btn],
        )
        self.append(header_bar)

        scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=18)
        body.set_margin_start(28)
        body.set_margin_end(28)
        body.set_margin_top(6)
        body.set_margin_bottom(56)

        # Quick Access Bento Cards (Videos, Music, Explore, Telegram)
        quick_row = Gtk.FlowBox(
            selection_mode=Gtk.SelectionMode.NONE,
            homogeneous=True,
            min_children_per_line=2,
            max_children_per_line=4,
            column_spacing=10,
            row_spacing=10,
            valign=Gtk.Align.START,
        )
        for pid, icon, title, desc in (
            ("videos", "krypton-video-x-generic-symbolic", _("Videos"), _("Local folders & 4K")),
            ("music", "krypton-audio-x-generic-symbolic", _("Music"), _("Songs & albums")),
            ("explore", "krypton-explore-symbolic", _("Explore Live"), _("IMDb & trending")),
            ("telegram", "krypton-telegram-symbolic", _("Telegram Cloud"), _("Cloud bot streams")),
        ):
            card = make_layout_option_card(
                icon_name=icon,
                title=title,
                subtitle=desc,
                active=False,
                on_click=lambda name=pid: self._on_navigate_page(name),
            )
            quick_row.append(card)
            if (fc := card.get_parent()) is not None:
                fc.set_focusable(False)
        body.append(quick_row)

        self._recent_heading = Gtk.Label(label=_("Recent"), xalign=0)
        self._recent_heading.add_css_class("title-3")
        body.append(self._recent_heading)

        self._flow = Gtk.FlowBox(
            selection_mode=Gtk.SelectionMode.NONE,
            homogeneous=False,
            min_children_per_line=1,
            max_children_per_line=6,
            column_spacing=14,
            row_spacing=18,
            valign=Gtk.Align.START,
        )
        body.append(self._flow)

        # Empty welcome card matching Screenbox WelcomePanel
        self._empty_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            visible=False,
        )
        self._empty_box.set_margin_top(48)
        self._empty_box.add_css_class("krypton-empty-panel")
        empty_icon = Gtk.Image(icon_name="krypton-applications-multimedia-symbolic", pixel_size=56)
        empty_icon.set_opacity(0.6)
        empty_title = Gtk.Label(label=_("Welcome to Krypton Player"))
        empty_title.add_css_class("title-2")
        empty_sub = Gtk.Label(
            label=_("Your recently played videos and music will appear here."),
            wrap=True,
            justify=Gtk.Justification.CENTER,
        )
        empty_sub.add_css_class("krypton-sb-sub")
        cta_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10, halign=Gtk.Align.CENTER)
        cta_row.append(self._build_open_split_button(suggested=True))
        browse_btn = Gtk.Button(label=_("Open Video Folders"))
        browse_btn.add_css_class("pill")
        browse_btn.connect("clicked", lambda *_: self._on_navigate_page("videos"))
        cta_row.append(browse_btn)
        self._empty_box.append(empty_icon)
        self._empty_box.append(empty_title)
        self._empty_box.append(empty_sub)
        self._empty_box.append(cta_row)
        body.append(self._empty_box)

        scroll.set_child(body)
        self.append(scroll)

    def _build_open_split_button(self, suggested: bool) -> Gtk.Widget:
        wrap = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=0)
        wrap.add_css_class("linked")
        wrap.add_css_class("krypton-split-pill")

        primary = Gtk.Button()
        if suggested:
            primary.add_css_class("suggested-action")
        inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        inner.append(Gtk.Image(icon_name="krypton-folder-symbolic", pixel_size=16))
        inner.append(Gtk.Label(label=_("Open file(s)")))
        primary.set_child(inner)
        primary.connect("clicked", lambda *_: self._on_open_files())

        pop = Gtk.Popover()
        pop_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
        for lbl_txt, cb in (
            (_("Open Files"), self._on_open_files),
            (_("Open Folder"), self._on_open_folder),
            (_("Open URL"), self._on_open_url),
        ):
            b = Gtk.Button(label=lbl_txt, has_frame=False)
            b.add_css_class("krypton-menu-item")
            b.connect("clicked", lambda _btn, fn=cb, p=pop: (p.popdown(), fn()))
            pop_box.append(b)
        pop.set_child(pop_box)

        drop = Gtk.MenuButton(popover=pop, icon_name="krypton-chevron-down-symbolic", tooltip_text=_("More open options"))
        if suggested:
            drop.add_css_class("suggested-action")

        wrap.append(primary)
        wrap.append(drop)
        return wrap

    def set_search_query(self, query: str) -> None:
        self._search_query = query.strip().lower()
        self._render()

    @staticmethod
    def _is_valid_recent_path(path: str) -> bool:
        if not path:
            return False
        low = path.lower()
        if "$recycle.bin" in low or "/$" in low:
            return False
        if low.startswith(("http://127.0.0.1:", "https://127.0.0.1:", "http://[::1]:", "https://[::1]:")):
            return False
        if low.startswith(("http://", "https://")):
            return True
        return os.path.isfile(path) and os.path.getsize(path) > 0

    def refresh_recent(self) -> None:
        entries_by_path: dict[str, dict] = {}
        if settings.get_boolean("show-recent") and os.path.exists(WATCH_HISTORY_JSONL):
            try:
                with open(WATCH_HISTORY_JSONL, "r", encoding="utf-8") as fh:
                    for line in fh:
                        try:
                            rec = json.loads(line)
                            path = str(rec.get("path") or "").strip()
                            if not self._is_valid_recent_path(path):
                                continue
                            entries_by_path.pop(path, None)
                            entries_by_path[path] = rec
                        except json.JSONDecodeError:
                            pass
            except OSError:
                pass
        self._entries = list(reversed(entries_by_path.values()))[:30]
        self._render()

    def _remove_recent_entry(self, path: str) -> None:
        if os.path.exists(WATCH_HISTORY_JSONL):
            try:
                kept = []
                with open(WATCH_HISTORY_JSONL, "r", encoding="utf-8") as fh:
                    for line in fh:
                        try:
                            rec = json.loads(line)
                            if rec.get("path") != path:
                                kept.append(line)
                        except json.JSONDecodeError:
                            pass
                with open(WATCH_HISTORY_JSONL, "w", encoding="utf-8") as fh:
                    fh.writelines(kept)
            except OSError:
                pass
        self.refresh_recent()

    @staticmethod
    def _build_recent_subtitle(
        path: str,
        is_audio: bool,
        seek_pos: float,
        meta: dict | None = None,
    ) -> str:
        pos_txt = format_duration(seek_pos) if seek_pos and seek_pos > 0 else ""
        if meta:
            if is_audio:
                artist = meta.get("artist") or ""
                if artist == "Unknown Artist":
                    artist = ""
                parts = [
                    pos_txt,
                    artist,
                    meta.get("album") or "",
                    format_size(meta["size"]) if meta.get("size") else "",
                ]
            else:
                parent = os.path.basename(os.path.dirname(path))
                parts = [
                    pos_txt,
                    meta.get("qual") or "",
                    meta.get("ext") or "",
                    format_size(meta["size"]) if meta.get("size") else "",
                    parent,
                ]
            joined = " · ".join(p for p in parts if p)
            if joined:
                return joined

        parts = [pos_txt]
        parent = os.path.basename(os.path.dirname(path))
        if parent and not path.startswith(("http://", "https://")):
            parts.append(parent)
        return " · ".join(p for p in parts if p) or (_("Audio") if is_audio else _("Video"))

    def _schedule_recent_thumb(
        self,
        path: str,
        is_audio: bool,
        pic: Gtk.Picture,
        seek_pos: float = 0.0,
    ) -> None:
        if not path or not os.path.isfile(path):
            return
        self._recent_targets[path] = (pic, seek_pos)
        if path in self._pending_thumbs:
            return
        self._pending_thumbs.add(path)

        def job() -> None:
            try:
                st = os.stat(path)
                ext = os.path.splitext(path)[1].lstrip(".").upper()
                thumb = ""
                dur = 0.0
                qual = ""
                artist = ""
                album = ""
                if is_audio:
                    item = LocalAudioItem(
                        path=path,
                        title=os.path.basename(path),
                        artist="Unknown Artist",
                        album=os.path.basename(os.path.dirname(path)),
                        track_num=0,
                        filename=os.path.basename(path),
                        folder_path=os.path.dirname(path),
                        ext=ext,
                        size=st.st_size,
                        mtime=st.st_mtime,
                    )
                    dur, _t, artist, album, _tr, thumb = probe_and_cover_art(item)
                else:
                    vid = LocalVideoItem(
                        path=path,
                        title=os.path.basename(path),
                        filename=os.path.basename(path),
                        folder_path=os.path.dirname(path),
                        folder_name=os.path.basename(os.path.dirname(path)),
                        ext=ext,
                        size=st.st_size,
                        mtime=st.st_mtime,
                    )
                    dur, _w, h, thumb = probe_and_thumbnail(vid)
                    qual = format_quality_badge(h)

                meta = {
                    "thumb": thumb,
                    "dur": dur,
                    "qual": qual,
                    "ext": ext,
                    "size": st.st_size,
                    "artist": artist,
                    "album": album,
                }

                def _apply() -> bool:
                    self._recent_meta[path] = meta
                    t_pic, t_seek = self._recent_targets.pop(path, (pic, seek_pos))
                    badge = format_duration(dur) if dur > 0 else ""
                    sub_txt = self._build_recent_subtitle(path, is_audio, t_seek, meta)
                    need_pic = bool(thumb and t_pic.get_parent() is not None and t_pic.get_paintable() is None)
                    update_screenbox_card(
                        t_pic,
                        thumb if need_pic else "",
                        440,
                        260,
                        badge_text=badge,
                        subtitle=sub_txt,
                    )
                    return False

                GLib.idle_add(_apply)
            except Exception:
                pass
            finally:
                self._pending_thumbs.discard(path)

        self._thumb_pool.submit(job)

    def _render(self) -> None:
        self._recent_targets.clear()
        while child := self._flow.get_first_child():
            self._flow.remove(child)

        items = [
            e
            for e in self._entries
            if not self._search_query
            or self._search_query in os.path.basename(e.get("path", "")).lower()
            or self._search_query in str(e.get("title", "")).lower()
        ]

        show_empty = not items
        self._empty_box.set_visible(show_empty)
        self._recent_heading.set_visible(not show_empty)

        for entry in items:
            path = str(entry.get("path") or "")
            raw_title = (str(entry.get("title") or "")).strip() or os.path.splitext(os.path.basename(path))[0] or path
            ext = os.path.splitext(path)[1].lower()
            is_audio = ext in AUDIO_EXTENSIONS
            seek_pos = float(entry.get("seek_pos") or 0.0)
            cached = self._recent_meta.get(path)

            thumb_path = (cached or {}).get("thumb", "")
            if not thumb_path and os.path.exists(path):
                try:
                    st = os.stat(path)
                    candidate = thumbnail_cache_path(path, st.st_size, st.st_mtime)
                    if os.path.exists(candidate):
                        thumb_path = candidate
                except OSError:
                    pass

            badge_text = format_duration(cached["dur"]) if cached and cached.get("dur", 0) > 0 else ""
            subtitle = self._build_recent_subtitle(path, is_audio, seek_pos, cached)

            actions = [
                (_("Play"), lambda p=path, a=is_audio: self._on_play_path(p, not a)),
                (_("Remove from Recent"), lambda p=path: self._remove_recent_entry(p)),
            ]
            if os.path.exists(path):
                actions.append((_("Show in Folder"), lambda p=path: reveal_in_file_manager(self._get_window(), p)))

            card, pic = make_screenbox_card(
                title=raw_title,
                subtitle=subtitle,
                thumb_path=thumb_path,
                placeholder_icon="krypton-audio-x-generic-symbolic" if is_audio else "krypton-video-placeholder-symbolic",
                badge_text=badge_text,
                card_width=232,
                thumb_height=130,
                on_activate=lambda p=path, a=is_audio: self._on_play_path(p, not a),
                on_play=lambda p=path, a=is_audio: self._on_play_path(p, not a),
                menu_actions=actions,
            )
            self._flow.append(card)
            if os.path.isfile(path) and (not cached or not thumb_path):
                self._schedule_recent_thumb(path, is_audio, pic, seek_pos)
