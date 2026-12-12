# music_page.py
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
import random
import threading
from concurrent.futures import ThreadPoolExecutor
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, GLib, Gtk, Pango

from .media_scanner import (
    LocalAudioItem,
    MusicAlbumGroup,
    MusicArtistGroup,
    format_duration,
    group_music_albums,
    group_music_artists,
    probe_and_cover_art,
    scan_music_library,
)
from .preferences import settings
from .ui_helpers import (
    make_page_header,
    make_screenbox_card,
    pick_folder_dialog,
    reveal_in_file_manager,
    set_picture_from_path,
)


class MusicPage(Gtk.Box):
    """Screenbox-style Music Library with Songs, Albums, and Artists views."""

    def __init__(
        self,
        *,
        on_play_audio: Callable[[list[str], int], None],
        on_queue_add: Callable[[list[str], bool], None],
        get_parent_window: Callable[[], Gtk.Window],
        on_nav_changed: Callable[[], None] | None = None,
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)
        self.add_css_class("krypton-hub-page")

        self._on_play_audio = on_play_audio
        self._on_queue_add = on_queue_add
        self._get_window = get_parent_window
        self._on_nav_changed = on_nav_changed

        self._tracks: list[LocalAudioItem] = []
        self._albums: list[MusicAlbumGroup] = []
        self._artists: list[MusicArtistGroup] = []
        self._tab = "songs"  # "songs" | "albums" | "artists"
        self._selected_group_title: str | None = None
        self._selected_tracks: list[LocalAudioItem] | None = None
        self._search_query = ""
        self._scan_gen = 0
        self._pool = ThreadPoolExecutor(max_workers=2, thread_name_prefix="krypton-art")
        self._queued_paths: set[str] = set()

        self._build_ui()
        self.refresh_music()

    def _build_ui(self) -> None:
        add_btn = Gtk.Button()
        add_btn.add_css_class("pill")
        add_btn.add_css_class("krypton-pill-btn")
        add_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        add_inner.append(Gtk.Image(icon_name="krypton-add-folder-symbolic", pixel_size=16))
        add_inner.append(Gtk.Label(label=_("Add Folder")))
        add_btn.set_child(add_inner)
        add_btn.connect("clicked", lambda *_: self._pick_music_folder())

        shuffle_btn = Gtk.Button()
        shuffle_btn.add_css_class("pill")
        shuffle_btn.add_css_class("suggested-action")
        shuf_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        shuf_inner.append(Gtk.Image(icon_name="krypton-playlist-shuffle-symbolic", pixel_size=16))
        shuf_inner.append(Gtk.Label(label=_("Shuffle & Play")))
        shuffle_btn.set_child(shuf_inner)
        shuffle_btn.connect("clicked", lambda *_: self._shuffle_play_all())

        self._back_btn = Gtk.Button(
            icon_name="krypton-back-symbolic",
            tooltip_text=_("Back"),
            visible=False,
        )
        self._back_btn.add_css_class("circular")
        self._back_btn.add_css_class("krypton-icon-pill")
        self._back_btn.connect("clicked", lambda *_: self.navigate_up())

        header_bar, self._header_lbl = make_page_header(
            _("Music"),
            subtitle=_("Listen to local songs, albums, and artists in high quality."),
            leading=[self._back_btn],
            actions=[shuffle_btn, add_btn],
        )
        self.append(header_bar)

        # Sub-navigation strip (Songs | Albums | Artists)
        sub_nav = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        sub_nav.set_margin_start(28)
        sub_nav.set_margin_end(28)
        sub_nav.set_margin_bottom(12)

        tab_group = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=2)
        tab_group.add_css_class("krypton-segmented-box")
        self._tab_btns: dict[str, Gtk.ToggleButton] = {}
        first_btn = None
        for key, label in (("songs", _("Songs")), ("albums", _("Albums")), ("artists", _("Artists"))):
            btn = Gtk.ToggleButton(label=label, active=(key == "songs"))
            if first_btn is not None:
                btn.set_group(first_btn)
            else:
                first_btn = btn
            btn.add_css_class("krypton-subnav-tab")
            btn.connect("toggled", self._on_tab_toggled, key)
            self._tab_btns[key] = btn
            tab_group.append(btn)
        sub_nav.append(tab_group)

        self._breadcrumb_lbl = Gtk.Label(label="", xalign=1, hexpand=True, ellipsize=Pango.EllipsizeMode.END)
        self._breadcrumb_lbl.add_css_class("krypton-sb-sub")
        sub_nav.append(self._breadcrumb_lbl)
        self.append(sub_nav)

        # Body scroll
        self._scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        self._scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        self._content_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12)
        self._content_box.set_margin_start(28)
        self._content_box.set_margin_end(28)
        self._content_box.set_margin_bottom(56)

        self._flow = Gtk.FlowBox(
            selection_mode=Gtk.SelectionMode.NONE,
            homogeneous=False,
            min_children_per_line=2,
            max_children_per_line=6,
            column_spacing=14,
            row_spacing=18,
            visible=False,
        )
        self._list_box = Gtk.ListBox(selection_mode=Gtk.SelectionMode.NONE)
        self._list_box.add_css_class("krypton-song-list")

        self._empty_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=10,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            visible=False,
        )
        self._empty_box.set_margin_top(48)
        self._empty_box.add_css_class("krypton-empty-panel")
        empty_icon = Gtk.Image(icon_name="krypton-audio-x-generic-symbolic", pixel_size=52)
        empty_icon.set_opacity(0.6)
        empty_title = Gtk.Label(label=_("No music found"))
        empty_title.add_css_class("title-3")
        empty_sub = Gtk.Label(
            label=_("Add a folder with MP3, FLAC, M4A, or Opus tracks to browse Songs, Albums, and Artists."),
            wrap=True,
            justify=Gtk.Justification.CENTER,
        )
        empty_sub.add_css_class("krypton-sb-sub")
        empty_btn = Gtk.Button(label=_("+ Add Music Folder"))
        empty_btn.add_css_class("pill")
        empty_btn.add_css_class("suggested-action")
        empty_btn.connect("clicked", lambda *_: self._pick_music_folder())
        self._empty_box.append(empty_icon)
        self._empty_box.append(empty_title)
        self._empty_box.append(empty_sub)
        self._empty_box.append(empty_btn)

        self._content_box.append(self._list_box)
        self._content_box.append(self._flow)
        self._content_box.append(self._empty_box)
        self._scroll.set_child(self._content_box)
        self.append(self._scroll)

    def can_go_back(self) -> bool:
        return self._selected_tracks is not None

    def navigate_up(self) -> None:
        self._selected_tracks = None
        self._selected_group_title = None
        self._back_btn.set_visible(False)
        self._render()
        if self._on_nav_changed:
            self._on_nav_changed()

    def set_search_query(self, query: str) -> None:
        self._search_query = query.strip().lower()
        self._render()

    def _on_tab_toggled(self, btn: Gtk.ToggleButton, key: str) -> None:
        if not btn.get_active():
            return
        self._tab = key
        self._selected_tracks = None
        self._selected_group_title = None
        self._back_btn.set_visible(False)
        self._render()

    def _pick_music_folder(self) -> None:
        def _picked(path: str) -> None:
            curr = list(settings.get_strv("music-folders"))
            if path not in curr:
                curr.append(path)
                settings.set_strv("music-folders", curr)
            self.refresh_music()

        pick_folder_dialog(self._get_window(), _("Add Music Folder"), _picked)

    def refresh_music(self) -> None:
        self._scan_gen += 1
        gen = self._scan_gen
        custom = list(settings.get_strv("music-folders"))
        scan_all = settings.get_boolean("scan-music-folders")

        def _worker() -> None:
            tracks = scan_music_library(custom_folders=custom, scan_all=scan_all)
            GLib.idle_add(self._apply_scan, gen, tracks)

        threading.Thread(target=_worker, daemon=True).start()

    def _apply_scan(self, gen: int, tracks: list[LocalAudioItem]) -> bool:
        if gen != self._scan_gen:
            return False
        self._tracks = tracks
        self._albums = group_music_albums(tracks)
        self._artists = group_music_artists(tracks)
        self._render()
        return False

    def _shuffle_play_all(self) -> None:
        pool = list(self._selected_tracks or self._tracks)
        if not pool:
            return
        random.shuffle(pool)
        self._on_play_audio([t.path for t in pool], 0)

    def _queue_cover_probe(self, track: LocalAudioItem, pic: Gtk.Picture | None) -> None:
        if track.cover_path or track.path in self._queued_paths:
            return
        self._queued_paths.add(track.path)

        def _job() -> None:
            dur, title, artist, album, track_num, cover = probe_and_cover_art(track)

            def _apply() -> bool:
                self._queued_paths.discard(track.path)
                changed = False
                if dur > 0 and track.duration_sec <= 0:
                    track.duration_sec = dur
                    changed = True
                if title and title != track.title:
                    track.title = title
                if artist and artist != track.artist:
                    track.artist = artist
                if album and album != track.album:
                    track.album = album
                if track_num:
                    track.track_num = track_num
                if cover and not track.cover_path:
                    track.cover_path = cover
                    if pic is not None and pic.get_parent() is not None:
                        set_picture_from_path(pic, cover, 320, 320)
                if changed:
                    self._albums = group_music_albums(self._tracks)
                    self._artists = group_music_artists(self._tracks)
                return False

            GLib.idle_add(_apply)

        self._pool.submit(_job)

    def _render(self) -> None:
        while child := self._list_box.get_first_child():
            self._list_box.remove(child)
        while child := self._flow.get_first_child():
            self._flow.remove(child)

        if self._selected_tracks is not None:
            self._breadcrumb_lbl.set_label(f"{_('Music')}  ›  {self._selected_group_title or ''}")
            self._header_lbl.set_label(self._selected_group_title or _("Music"))
            self._render_song_rows(self._selected_tracks)
            return

        self._header_lbl.set_label(_("Music"))
        self._breadcrumb_lbl.set_label(
            f"{len(self._tracks)} {_('songs')} · {len(self._albums)} {_('albums')}" if self._tracks else ""
        )

        if not self._tracks:
            self._list_box.set_visible(False)
            self._flow.set_visible(False)
            self._empty_box.set_visible(True)
            return

        self._empty_box.set_visible(False)
        if self._tab == "songs":
            filtered = [
                t
                for t in self._tracks
                if not self._search_query
                or self._search_query in t.title.lower()
                or self._search_query in t.artist.lower()
                or self._search_query in t.album.lower()
            ]
            self._render_song_rows(filtered)
        elif self._tab == "albums":
            self._list_box.set_visible(False)
            self._flow.set_visible(True)
            filtered = [
                a
                for a in self._albums
                if not self._search_query
                or self._search_query in a.name.lower()
                or self._search_query in a.artist.lower()
            ]
            for alb in filtered:
                sub = f"{alb.artist} · {len(alb.tracks)} {_('tracks')}"
                paths = [t.path for t in alb.tracks]
                card, pic = make_screenbox_card(
                    title=alb.name,
                    subtitle=sub,
                    thumb_path=alb.cover_path,
                    placeholder_icon="krypton-audio-x-generic-symbolic",
                    card_width=172,
                    thumb_height=160,
                    on_activate=lambda grp=alb: self._open_group(grp.name, grp.tracks),
                    on_play=lambda p=paths: self._on_play_audio(p, 0),
                    menu_actions=[
                        (_("Play Album"), lambda p=paths: self._on_play_audio(p, 0)),
                        (_("Play Next"), lambda p=paths: self._on_queue_add(p, True)),
                        (_("Add to Queue"), lambda p=paths: self._on_queue_add(p, False)),
                    ],
                )
                self._flow.append(card)
                if alb.tracks and not alb.cover_path:
                    self._queue_cover_probe(alb.tracks[0], pic)
        else:
            self._list_box.set_visible(False)
            self._flow.set_visible(True)
            filtered = [
                a for a in self._artists if not self._search_query or self._search_query in a.name.lower()
            ]
            for art in filtered:
                paths = [t.path for t in art.tracks]
                card, pic = make_screenbox_card(
                    title=art.name,
                    subtitle=f"{len(art.tracks)} {_('songs')}",
                    thumb_path=art.cover_path,
                    placeholder_icon="krypton-person-symbolic",
                    card_width=172,
                    thumb_height=160,
                    circular_thumb=True,
                    on_activate=lambda grp=art: self._open_group(grp.name, grp.tracks),
                    on_play=lambda p=paths: self._on_play_audio(p, 0),
                    menu_actions=[
                        (_("Play Artist"), lambda p=paths: self._on_play_audio(p, 0)),
                        (_("Add to Queue"), lambda p=paths: self._on_queue_add(p, False)),
                    ],
                )
                self._flow.append(card)
                if art.tracks and not art.cover_path:
                    self._queue_cover_probe(art.tracks[0], pic)

    def _open_group(self, title: str, tracks: list[LocalAudioItem]) -> None:
        self._selected_group_title = title
        self._selected_tracks = tracks
        self._back_btn.set_visible(True)
        self._render()
        if self._on_nav_changed:
            self._on_nav_changed()

    def _render_song_rows(self, tracks: list[LocalAudioItem]) -> None:
        self._flow.set_visible(False)
        self._list_box.set_visible(True)
        self._empty_box.set_visible(not tracks)
        all_paths = [t.path for t in tracks]

        for idx, track in enumerate(tracks):
            row = Gtk.ListBoxRow()
            box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
            box.set_margin_start(10)
            box.set_margin_end(10)
            box.set_margin_top(6)
            box.set_margin_bottom(6)

            art_overlay = Gtk.Overlay(width_request=44, height_request=44)
            art_icon = Gtk.Image(icon_name="krypton-audio-x-generic-symbolic", pixel_size=20)
            art_icon.set_opacity(0.5)
            art_overlay.set_child(art_icon)
            pic = Gtk.Picture(can_shrink=True, content_fit=Gtk.ContentFit.COVER, width_request=44, height_request=44)
            if set_picture_from_path(pic, track.cover_path, 96, 96):
                art_icon.set_visible(False)
            art_overlay.add_overlay(pic)
            art_frame = Gtk.Frame(child=Adw.Clamp(maximum_size=44, child=art_overlay))
            art_frame.add_css_class("krypton-sb-frame")
            box.append(art_frame)

            info = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2, hexpand=True, valign=Gtk.Align.CENTER)
            t_lbl = Gtk.Label(label=track.title, xalign=0, ellipsize=Pango.EllipsizeMode.END)
            t_lbl.add_css_class("heading")
            s_lbl = Gtk.Label(
                label=f"{track.artist} · {track.album}",
                xalign=0,
                ellipsize=Pango.EllipsizeMode.END,
            )
            s_lbl.add_css_class("krypton-sb-sub")
            info.append(t_lbl)
            info.append(s_lbl)
            box.append(info)

            dur_lbl = Gtk.Label(label=format_duration(track.duration_sec) or track.ext, xalign=1)
            dur_lbl.add_css_class("numeric")
            dur_lbl.add_css_class("krypton-sb-sub")
            box.append(dur_lbl)

            play_btn = Gtk.Button(icon_name="krypton-playback-start-symbolic", tooltip_text=_("Play"))
            play_btn.add_css_class("circular")
            play_btn.add_css_class("krypton-icon-pill")
            play_btn.connect("clicked", lambda _b, p=all_paths, i=idx: self._on_play_audio(p, i))
            box.append(play_btn)

            pop = Gtk.Popover()
            pbox = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
            for lbl, fn in (
                (_("Play Next"), lambda tp=track.path: self._on_queue_add([tp], True)),
                (_("Add to Queue"), lambda tp=track.path: self._on_queue_add([tp], False)),
                (_("Show in Folder"), lambda tp=track.path: reveal_in_file_manager(self._get_window(), tp)),
            ):
                b = Gtk.Button(label=lbl, has_frame=False)
                b.add_css_class("krypton-menu-item")
                b.connect("clicked", lambda _b, cb=fn, pp=pop: (pp.popdown(), cb()))
                pbox.append(b)
            pop.set_child(pbox)
            more = Gtk.MenuButton(icon_name="krypton-more-symbolic", popover=pop)
            more.add_css_class("flat")
            more.add_css_class("circular")
            box.append(more)

            tap = Gtk.GestureClick(button=1)
            tap.connect("released", lambda g, n, x, y, p=all_paths, i=idx: self._on_play_audio(p, i) if n >= 1 else None)
            info.add_controller(tap)

            row.set_child(box)
            self._list_box.append(row)
            if idx < 24:
                self._queue_cover_probe(track, pic)
