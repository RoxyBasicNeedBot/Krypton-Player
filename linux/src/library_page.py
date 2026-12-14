# library_page.py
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
import threading
from concurrent.futures import ThreadPoolExecutor
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, GLib, Gtk, Pango

from .media_scanner import (
    LocalVideoItem,
    MediaFolderGroup,
    format_duration,
    format_quality_badge,
    format_size,
    probe_and_thumbnail,
    scan_media_folders,
)
from .preferences import settings
from .ui_helpers import (
    make_page_header,
    make_screenbox_card,
    pick_folder_dialog,
    reveal_in_file_manager,
    set_picture_from_path,
    update_screenbox_card,
)


class LibraryPage(Gtk.Box):
    """Screenbox-inspired Videos library with Folders, All Videos, Breadcrumbs & Grid/List view."""

    def __init__(
        self,
        on_play_paths: Callable[[list[str], int], None],
        on_queue_add: Callable[[list[str], bool], None],
        on_open_file_action: Callable[[], None],
        on_open_url_action: Callable[[], None],
        get_parent_window: Callable[[], Gtk.Window],
        on_nav_changed: Callable[[], None] | None = None,
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)
        self.add_css_class("krypton-hub-page")

        self._on_play_paths = on_play_paths
        self._on_queue_add = on_queue_add
        self._on_open_file_action = on_open_file_action
        self._on_open_url_action = on_open_url_action
        self._get_window = get_parent_window
        self._on_nav_changed = on_nav_changed

        self._folders: list[MediaFolderGroup] = []
        self._selected_folder: MediaFolderGroup | None = None
        self._view_mode = "folders"  # "folders" | "videos"
        self._grid_mode = settings.get_boolean("library-grid-mode")
        self._search_query = ""
        self._sort_mode = 0  # 0: Name A-Z, 1: Name Z-A, 2: Size, 3: Recent, 4: Duration
        self._scan_generation = 0
        self._thumb_pool = ThreadPoolExecutor(max_workers=4, thread_name_prefix="krypton-thumb")
        self._thumb_futures: set[str] = set()
        self._probed_paths: set[str] = set()
        self._probe_targets: dict[str, tuple[Gtk.Picture, Gtk.Label | None, bool]] = {}

        self._build_ui()
        self.refresh_library()

    def _build_ui(self) -> None:
        self._back_btn = Gtk.Button(
            icon_name="krypton-back-symbolic",
            tooltip_text=_("Back to Folders"),
            visible=False,
        )
        self._back_btn.add_css_class("circular")
        self._back_btn.add_css_class("krypton-icon-pill")
        self._back_btn.connect("clicked", lambda *_: self.navigate_up())

        sort_model = Gtk.StringList.new([
            _("Name (A–Z)"),
            _("Name (Z–A)"),
            _("Largest First"),
            _("Newest First"),
            _("Duration"),
        ])
        self._sort_dropdown = Gtk.DropDown(model=sort_model, tooltip_text=_("Sort Order"))
        self._sort_dropdown.add_css_class("krypton-pill-dropdown")
        self._sort_dropdown.connect("notify::selected", self._on_sort_changed)

        self._view_toggle_btn = Gtk.Button(
            icon_name="krypton-view-list-symbolic" if self._grid_mode else "krypton-view-grid-symbolic",
            tooltip_text=_("Switch Grid / List View"),
        )
        self._view_toggle_btn.add_css_class("circular")
        self._view_toggle_btn.add_css_class("krypton-icon-pill")
        self._view_toggle_btn.connect("clicked", self._on_grid_list_toggled)

        self._folder_mgr_btn = Gtk.MenuButton(
            icon_name="krypton-settings-symbolic",
            tooltip_text=_("Manage Library Folders"),
        )
        self._folder_mgr_btn.add_css_class("circular")
        self._folder_mgr_btn.add_css_class("krypton-icon-pill")
        self._folder_mgr_popover = Gtk.Popover()
        self._folder_mgr_btn.set_popover(self._folder_mgr_popover)
        self._rebuild_folder_manager_popover()

        add_folder_btn = Gtk.Button(tooltip_text=_("Add Folder"))
        add_folder_btn.add_css_class("pill")
        add_folder_btn.add_css_class("krypton-pill-btn")
        add_btn_box = Gtk.Box(spacing=6)
        add_btn_box.append(Gtk.Image.new_from_icon_name("krypton-add-folder-symbolic"))
        add_btn_box.append(Gtk.Label(label=_("Add folder")))
        add_folder_btn.set_child(add_btn_box)
        add_folder_btn.connect("clicked", lambda *_: self._prompt_add_folder())

        refresh_btn = Gtk.Button(
            icon_name="krypton-refresh-symbolic",
            tooltip_text=_("Rescan Folders"),
        )
        refresh_btn.add_css_class("circular")
        refresh_btn.add_css_class("krypton-icon-pill")
        refresh_btn.connect("clicked", lambda *_: self.refresh_library())

        header_bar, self._heading_label = make_page_header(
            _("Videos"),
            subtitle=_("Local folders and video library"),
            leading=[self._back_btn],
            actions=[
                self._sort_dropdown,
                self._view_toggle_btn,
                self._folder_mgr_btn,
                refresh_btn,
                add_folder_btn,
            ],
        )
        self.append(header_bar)

        # Sub-navigation row (Folders | All Videos + Interactive Breadcrumbs)
        sub_bar = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        sub_bar.set_margin_start(28)
        sub_bar.set_margin_end(28)
        sub_bar.set_margin_bottom(12)

        mode_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=2)
        mode_box.add_css_class("krypton-segmented-box")
        self._folders_mode_btn = Gtk.ToggleButton(label=_("Folders"), active=True)
        self._folders_mode_btn.add_css_class("krypton-subnav-tab")
        self._videos_mode_btn = Gtk.ToggleButton(label=_("All videos"), group=self._folders_mode_btn)
        self._videos_mode_btn.add_css_class("krypton-subnav-tab")
        self._folders_mode_btn.connect("toggled", self._on_view_mode_toggled)
        mode_box.append(self._folders_mode_btn)
        mode_box.append(self._videos_mode_btn)
        self._mode_box = mode_box
        sub_bar.append(mode_box)

        self._breadcrumb_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=4, hexpand=True)
        sub_bar.append(self._breadcrumb_box)

        self._count_lbl = Gtk.Label(label="", xalign=1)
        self._count_lbl.add_css_class("krypton-sb-sub")
        sub_bar.append(self._count_lbl)
        self.append(sub_bar)

        # Stack: loading | content | empty
        self._stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)

        loading_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        spinner = Adw.Spinner()
        spinner.set_size_request(40, 40)
        loading_box.append(spinner)
        loading_lbl = Gtk.Label(label=_("Scanning media folders…"))
        loading_lbl.add_css_class("dim-label")
        loading_box.append(loading_lbl)
        self._stack.add_named(loading_box, "loading")

        # Main scroll hosting both Grid (FlowBox) and List (ListBox)
        scrolled = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        scrolled.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
        body.set_margin_start(24)
        body.set_margin_end(24)
        body.set_margin_top(4)
        body.set_margin_bottom(56)

        self._flow_box = Gtk.FlowBox(
            selection_mode=Gtk.SelectionMode.NONE,
            homogeneous=False,
            min_children_per_line=1,
            max_children_per_line=6,
            column_spacing=14,
            row_spacing=18,
            valign=Gtk.Align.START,
        )
        body.append(self._flow_box)

        self._list_box = Gtk.ListBox(
            selection_mode=Gtk.SelectionMode.NONE,
            css_name="krypton-list-view",
            visible=False,
        )
        self._list_box.connect("row-activated", self._on_row_activated)
        body.append(self._list_box)

        scrolled.set_child(body)
        self._stack.add_named(scrolled, "content")

        # Screenbox-style ContentUnavailable empty view
        empty_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        empty_box.add_css_class("krypton-empty-panel")
        empty_icon = Gtk.Image(icon_name="krypton-video-x-generic-symbolic", pixel_size=56)
        empty_icon.set_opacity(0.6)
        empty_title = Gtk.Label(label=_("No videos found"))
        empty_title.add_css_class("title-2")
        empty_desc = Gtk.Label(
            label=_("Add a folder containing videos, or open a file or stream URL directly."),
            wrap=True,
            justify=Gtk.Justification.CENTER,
        )
        empty_desc.add_css_class("krypton-sb-sub")

        cta_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10, halign=Gtk.Align.CENTER)
        add_empty_btn = Gtk.Button(label=_("+ Add folder"))
        add_empty_btn.add_css_class("suggested-action")
        add_empty_btn.add_css_class("pill")
        add_empty_btn.connect("clicked", lambda *_: self._prompt_add_folder())
        cta_row.append(add_empty_btn)

        open_file_btn = Gtk.Button(label=_("Open file(s)"))
        open_file_btn.add_css_class("pill")
        open_file_btn.connect("clicked", lambda *_: self._on_open_file_action())
        cta_row.append(open_file_btn)

        open_url_btn = Gtk.Button(label=_("Open URL"))
        open_url_btn.add_css_class("pill")
        open_url_btn.connect("clicked", lambda *_: self._on_open_url_action())
        cta_row.append(open_url_btn)

        empty_box.append(empty_icon)
        empty_box.append(empty_title)
        empty_box.append(empty_desc)
        empty_box.append(cta_row)
        self._stack.add_named(empty_box, "empty")

        self.append(self._stack)

    def can_go_back(self) -> bool:
        return self._selected_folder is not None

    def navigate_up(self) -> None:
        self._selected_folder = None
        self._render_current_view()
        if self._on_nav_changed:
            self._on_nav_changed()

    def set_search_query(self, query: str) -> None:
        self._search_query = query.strip().lower()
        self._render_current_view()

    def _rebuild_folder_manager_popover(self) -> None:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
        box.set_margin_top(12)
        box.set_margin_bottom(12)
        box.set_margin_start(12)
        box.set_margin_end(12)
        box.set_size_request(320, -1)

        scan_all = settings.get_boolean("scan-all-folders")
        switch_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
        lbl_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2, hexpand=True)
        lbl_title = Gtk.Label(label=_("Scan System Video Folders"), xalign=0)
        lbl_title.add_css_class("heading")
        lbl_sub = Gtk.Label(label=_("Turn off to browse only selected folders"), xalign=0)
        lbl_sub.add_css_class("krypton-sb-sub")
        lbl_box.append(lbl_title)
        lbl_box.append(lbl_sub)
        sw = Gtk.Switch(active=scan_all, valign=Gtk.Align.CENTER)
        sw.connect("notify::active", self._on_scan_all_toggled)
        switch_row.append(lbl_box)
        switch_row.append(sw)
        box.append(switch_row)

        box.append(Gtk.Separator())
        hdr = Gtk.Label(label=_("Library Folders"), xalign=0)
        hdr.add_css_class("krypton-sb-sub")
        box.append(hdr)

        saved = list(settings.get_strv("library-folders"))
        if not saved:
            empty_lbl = Gtk.Label(label=_("No custom folders pinned yet"), xalign=0)
            empty_lbl.add_css_class("dim-label")
            box.append(empty_lbl)
        else:
            for folder_path in saved:
                row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
                name_lbl = Gtk.Label(
                    label=os.path.basename(folder_path) or folder_path,
                    tooltip_text=folder_path,
                    xalign=0,
                    hexpand=True,
                    ellipsize=Pango.EllipsizeMode.MIDDLE,
                )
                rm_btn = Gtk.Button(icon_name="krypton-delete-symbolic", tooltip_text=_("Remove Folder"))
                rm_btn.add_css_class("flat")
                rm_btn.add_css_class("circular")
                rm_btn.connect("clicked", lambda *_, p=folder_path: self._remove_custom_folder(p))
                row.append(name_lbl)
                row.append(rm_btn)
                box.append(row)

        add_btn = Gtk.Button(label=_("+ Add Folder…"))
        add_btn.add_css_class("pill")
        add_btn.connect("clicked", lambda *_: (self._folder_mgr_popover.popdown(), self._prompt_add_folder()))
        box.append(add_btn)
        self._folder_mgr_popover.set_child(box)

    def _on_scan_all_toggled(self, sw: Gtk.Switch, _gparam) -> None:
        settings.set_boolean("scan-all-folders", sw.get_active())
        self.refresh_library()

    def _on_grid_list_toggled(self, _btn) -> None:
        self._grid_mode = not self._grid_mode
        settings.set_boolean("library-grid-mode", self._grid_mode)
        self._view_toggle_btn.set_icon_name(
            "krypton-view-list-symbolic" if self._grid_mode else "krypton-view-grid-symbolic"
        )
        self._render_current_view()

    def _remove_custom_folder(self, path: str) -> None:
        folders = [p for p in settings.get_strv("library-folders") if p != path]
        settings.set_strv("library-folders", folders)
        self._rebuild_folder_manager_popover()
        self.refresh_library()

    def _prompt_add_folder(self) -> None:
        def _picked(real: str) -> None:
            folders = list(settings.get_strv("library-folders"))
            if real not in folders:
                folders.append(real)
                settings.set_strv("library-folders", folders)
            self._rebuild_folder_manager_popover()
            self.refresh_library()

        pick_folder_dialog(self._get_window(), _("Select Video Folder"), _picked)

    def refresh_library(self) -> None:
        self._scan_generation += 1
        gen = self._scan_generation
        self._probed_paths.clear()
        self._probe_targets.clear()
        self._stack.set_visible_child_name("loading")
        custom = list(settings.get_strv("library-folders"))
        scan_all = settings.get_boolean("scan-all-folders")
        self._rebuild_folder_manager_popover()

        def worker() -> None:
            groups = scan_media_folders(custom_folders=custom, scan_all=scan_all)
            GLib.idle_add(self._apply_scan_results, gen, groups)

        threading.Thread(target=worker, daemon=True, name="krypton-scan").start()

    def _apply_scan_results(self, gen: int, groups: list[MediaFolderGroup]) -> bool:
        if gen != self._scan_generation:
            return False
        self._folders = groups
        if self._selected_folder:
            self._selected_folder = next((g for g in groups if g.path == self._selected_folder.path), None)
        self._render_current_view()
        return False

    def _on_view_mode_toggled(self, btn: Gtk.ToggleButton) -> None:
        self._view_mode = "folders" if btn.get_active() else "videos"
        self._selected_folder = None
        self._render_current_view()

    def _on_sort_changed(self, dropdown: Gtk.DropDown, _gparam) -> None:
        self._sort_mode = dropdown.get_selected()
        self._render_current_view()

    def _clear_views(self) -> None:
        while child := self._flow_box.get_first_child():
            self._flow_box.remove(child)
        while row := self._list_box.get_row_at_index(0):
            self._list_box.remove(row)

    def _update_breadcrumbs(self) -> None:
        while child := self._breadcrumb_box.get_first_child():
            self._breadcrumb_box.remove(child)

        if self._selected_folder is None:
            return

        root_btn = Gtk.Button(label=_("Video folders"), has_frame=False)
        root_btn.add_css_class("krypton-breadcrumb-btn")
        root_btn.connect("clicked", lambda *_: self.navigate_up())
        self._breadcrumb_box.append(root_btn)

        sep = Gtk.Label(label="›")
        sep.add_css_class("krypton-sb-sub")
        self._breadcrumb_box.append(sep)

        curr_lbl = Gtk.Label(label=self._selected_folder.name, ellipsize=Pango.EllipsizeMode.END)
        curr_lbl.add_css_class("heading")
        self._breadcrumb_box.append(curr_lbl)

    def _sort_videos(self, items: list[LocalVideoItem]) -> list[LocalVideoItem]:
        if self._sort_mode == 1:
            return sorted(items, key=lambda v: v.title.lower(), reverse=True)
        if self._sort_mode == 2:
            return sorted(items, key=lambda v: v.size, reverse=True)
        if self._sort_mode == 3:
            return sorted(items, key=lambda v: v.mtime, reverse=True)
        if self._sort_mode == 4:
            return sorted(items, key=lambda v: v.duration_sec, reverse=True)
        return sorted(items, key=lambda v: v.title.lower())

    def _render_current_view(self) -> None:
        self._clear_views()
        q = self._search_query
        self._flow_box.set_visible(self._grid_mode)
        self._list_box.set_visible(not self._grid_mode)
        self._update_breadcrumbs()

        if self._selected_folder is not None:
            self._back_btn.set_visible(True)
            self._mode_box.set_visible(False)
            videos = self._selected_folder.videos
            if q:
                videos = [v for v in videos if q in v.filename.lower()]
            videos = self._sort_videos(videos)
            self._heading_label.set_label(self._selected_folder.name)
            self._count_lbl.set_label(f"{len(videos)} {_('videos')}")
            if not videos:
                self._stack.set_visible_child_name("empty")
                return
            self._render_videos(videos)
            self._stack.set_visible_child_name("content")
            return

        self._back_btn.set_visible(False)
        self._mode_box.set_visible(True)
        self._heading_label.set_label(_("Videos"))

        if self._view_mode == "folders":
            folders = self._folders
            if q:
                folders = [
                    f
                    for f in folders
                    if q in f.name.lower() or any(q in v.filename.lower() for v in f.videos)
                ]
            if self._sort_mode == 1:
                folders = sorted(folders, key=lambda f: f.name.lower(), reverse=True)
            elif self._sort_mode == 2:
                folders = sorted(folders, key=lambda f: f.total_size, reverse=True)
            else:
                folders = sorted(folders, key=lambda f: f.name.lower())

            self._count_lbl.set_label(f"{len(folders)} {_('folders')}")
            if not folders:
                self._stack.set_visible_child_name("empty")
                return
            self._render_folders(folders)
            self._stack.set_visible_child_name("content")
        else:
            all_videos = [v for f in self._folders for v in f.videos]
            if q:
                all_videos = [
                    v
                    for v in all_videos
                    if q in v.filename.lower() or q in v.folder_name.lower()
                ]
            all_videos = self._sort_videos(all_videos)
            self._count_lbl.set_label(f"{len(all_videos)} {_('videos')}")
            if not all_videos:
                self._stack.set_visible_child_name("empty")
                return
            self._render_videos(all_videos)
            self._stack.set_visible_child_name("content")

    def _render_folders(self, folders: list[MediaFolderGroup]) -> None:
        home = os.path.expanduser("~")
        for folder in folders:
            short_path = folder.path.replace(home, "~", 1) if folder.path.startswith(home) else folder.path
            count_txt = f"{folder.video_count} {_('video' if folder.video_count == 1 else 'videos')}"
            folder_paths = [v.path for v in folder.videos]

            if self._grid_mode:
                card, pic = make_screenbox_card(
                    title=folder.name,
                    subtitle=f"{count_txt} · {format_size(folder.total_size)}",
                    thumb_path=folder.preview_thumb_path,
                    placeholder_icon="krypton-folder-symbolic",
                    top_badge_icon="krypton-folder-symbolic",
                    top_badge_text=str(folder.video_count),
                    card_width=232,
                    thumb_height=130,
                    on_activate=lambda f=folder: self._open_folder(f),
                    on_play=lambda p=folder_paths: self._on_play_paths(p, 0),
                    menu_actions=[
                        (_("Play All"), lambda p=folder_paths: self._on_play_paths(p, 0)),
                        (_("Add Folder to Queue"), lambda p=folder_paths: self._on_queue_add(p, False)),
                        (_("Show in File Manager"), lambda fp=folder.path: reveal_in_file_manager(self._get_window(), fp)),
                    ],
                )
                self._flow_box.append(card)
                if folder.videos and not folder.preview_thumb_path:
                    self._schedule_probe(folder.videos[0], pic, None, update_meta=False)
            else:
                row = Gtk.ListBoxRow()
                row._folder = folder  # type: ignore[attr-defined]
                outer = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL)
                box = Gtk.Box(
                    orientation=Gtk.Orientation.HORIZONTAL,
                    spacing=12,
                    hexpand=True,
                    margin_start=12,
                    margin_end=12,
                    margin_top=8,
                    margin_bottom=8,
                )
                box.append(Gtk.Image(icon_name="krypton-folder-symbolic", pixel_size=24))
                text_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2, hexpand=True)
                t_lbl = Gtk.Label(label=folder.name, xalign=0, ellipsize=Pango.EllipsizeMode.END)
                t_lbl.add_css_class("heading")
                s_lbl = Gtk.Label(label=short_path, xalign=0, ellipsize=Pango.EllipsizeMode.MIDDLE)
                s_lbl.add_css_class("krypton-sb-sub")
                text_box.append(t_lbl)
                text_box.append(s_lbl)
                box.append(text_box)
                meta = Gtk.Label(label=f"{count_txt} · {format_size(folder.total_size)}")
                meta.add_css_class("krypton-sb-sub")
                box.append(meta)
                box.append(Gtk.Image(icon_name="krypton-forward-symbolic"))
                outer.append(box)
                row.set_child(outer)
                self._list_box.append(row)

    def _open_folder(self, folder: MediaFolderGroup) -> None:
        self._selected_folder = folder
        self._render_current_view()
        if self._on_nav_changed:
            self._on_nav_changed()

    def _video_menu_actions(
        self,
        video: LocalVideoItem,
        paths: list[str],
        idx: int,
        *,
        include_play: bool = True,
    ) -> list[tuple[str, Callable[[], None]]]:
        actions: list[tuple[str, Callable[[], None]]] = []
        if include_play:
            actions.append((_("Play"), lambda p=paths, i=idx: self._on_play_paths(p, i)))
        actions.extend([
            (_("Play Next"), lambda vp=video.path: self._on_queue_add([vp], True)),
            (_("Add to Queue"), lambda vp=video.path: self._on_queue_add([vp], False)),
            (_("Show in Folder"), lambda vp=video.path: reveal_in_file_manager(self._get_window(), vp)),
            (_("Properties"), lambda v=video: self._show_properties_dialog(v)),
        ])
        return actions

    def _build_more_menu_button(
        self,
        actions: list[tuple[str, Callable[[], None]]],
    ) -> Gtk.MenuButton:
        pop = Gtk.Popover()
        pbox = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
        for label, cb in actions:
            btn = Gtk.Button(label=label, has_frame=False)
            btn.add_css_class("krypton-menu-item")
            btn.connect("clicked", lambda _b, fn=cb, p=pop: (p.popdown(), fn()))
            pbox.append(btn)
        pop.set_child(pbox)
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

    def _render_videos(self, videos: list[LocalVideoItem]) -> None:
        paths = [v.path for v in videos]
        for idx, video in enumerate(videos):
            dur = format_duration(video.duration_sec)
            qual = format_quality_badge(video.height)
            meta_parts = [p for p in (qual, video.ext, format_size(video.size)) if p]
            if self._selected_folder is None:
                meta_parts.append(video.folder_name)
            sub_text = " · ".join(meta_parts)
            needs_probe = video.path not in self._probed_paths and (
                not video.thumb_path or video.duration_sec <= 0
            )

            if self._grid_mode:
                card, pic = make_screenbox_card(
                    title=video.title,
                    subtitle=sub_text,
                    thumb_path=video.thumb_path,
                    placeholder_icon="krypton-video-placeholder-symbolic",
                    badge_text=dur,
                    card_width=232,
                    thumb_height=130,
                    on_activate=lambda p=paths, i=idx: self._on_play_paths(p, i),
                    on_play=lambda p=paths, i=idx: self._on_play_paths(p, i),
                    menu_actions=self._video_menu_actions(video, paths, idx, include_play=True),
                )
                self._flow_box.append(card)
                if needs_probe:
                    self._schedule_probe(video, pic, None, update_meta=True)
            else:
                row = Gtk.ListBoxRow()
                row._playlist_paths = paths  # type: ignore[attr-defined]
                row._start_index = idx  # type: ignore[attr-defined]
                outer = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL)
                box = Gtk.Box(
                    orientation=Gtk.Orientation.HORIZONTAL,
                    spacing=12,
                    hexpand=True,
                    margin_start=12,
                    margin_end=12,
                    margin_top=8,
                    margin_bottom=8,
                )

                thumb_overlay = Gtk.Overlay(width_request=112, height_request=64)
                thumb_overlay.add_css_class("krypton-sb-thumb-wrap")
                ph = Gtk.Image(icon_name="krypton-video-placeholder-symbolic", pixel_size=22)
                ph.set_opacity(0.5)
                thumb_overlay.set_child(ph)
                pic = Gtk.Picture(can_shrink=True, content_fit=Gtk.ContentFit.COVER, width_request=112, height_request=64)
                pic._ph_icon = ph  # type: ignore[attr-defined]
                set_picture_from_path(pic, video.thumb_path, 224, 128)
                thumb_overlay.add_overlay(pic)
                frame = Gtk.Frame(child=Adw.Clamp(maximum_size=112, child=thumb_overlay))
                frame.set_overflow(Gtk.Overflow.HIDDEN)
                frame.add_css_class("krypton-sb-frame")
                box.append(frame)

                info = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=3, hexpand=True, valign=Gtk.Align.CENTER)
                t_lbl = Gtk.Label(
                    label=video.title,
                    xalign=0,
                    wrap=True,
                    wrap_mode=Pango.WrapMode.WORD_CHAR,
                    lines=2,
                    ellipsize=Pango.EllipsizeMode.END,
                )
                t_lbl.add_css_class("heading")
                s_lbl = Gtk.Label(label=f"{dur} · {sub_text}" if dur else sub_text, xalign=0, ellipsize=Pango.EllipsizeMode.END)
                s_lbl.add_css_class("krypton-sb-sub")
                info.append(t_lbl)
                info.append(s_lbl)
                box.append(info)

                play_btn = Gtk.Button(icon_name="krypton-playback-start-symbolic", tooltip_text=_("Play"), valign=Gtk.Align.CENTER)
                play_btn.add_css_class("circular")
                play_btn.add_css_class("suggested-action")
                play_btn.connect("clicked", lambda _b, p=paths, i=idx: self._on_play_paths(p, i))
                box.append(play_btn)

                more_btn = self._build_more_menu_button(
                    self._video_menu_actions(video, paths, idx, include_play=False)
                )
                box.append(more_btn)

                outer.append(box)
                row.set_child(outer)
                self._list_box.append(row)
                if needs_probe:
                    self._schedule_probe(video, pic, s_lbl, update_meta=True)

    def _show_properties_dialog(self, v: LocalVideoItem) -> None:
        win = self._get_window()
        dlg = Adw.AlertDialog(
            heading=v.title,
            body=(
                f"Filename: {v.filename}\n"
                f"Folder: {v.folder_path}\n"
                f"Format: {v.ext}\n"
                f"Resolution: {v.width}×{v.height if v.height else 0}\n"
                f"Duration: {format_duration(v.duration_sec) or 'Unknown'}\n"
                f"Size: {format_size(v.size)}"
            ),
        )
        dlg.add_response("close", _("Close"))
        dlg.present(win)

    def _schedule_probe(
        self,
        video: LocalVideoItem,
        pic: Gtk.Picture,
        sub_lbl: Gtk.Label | None,
        *,
        update_meta: bool = True,
    ) -> None:
        self._probe_targets[video.path] = (pic, sub_lbl, update_meta)
        if video.path in self._thumb_futures:
            return
        self._thumb_futures.add(video.path)

        def job() -> None:
            try:
                dur, w, h, thumb = probe_and_thumbnail(video)
                video.duration_sec = dur
                video.width = w
                video.height = h
                video.thumb_path = thumb

                def _apply() -> bool:
                    self._probed_paths.add(video.path)
                    target = self._probe_targets.pop(video.path, (pic, sub_lbl, update_meta))
                    t_pic, t_sub_lbl, t_update_meta = target
                    if not t_update_meta:
                        if thumb and t_pic.get_parent() is not None:
                            set_picture_from_path(t_pic, thumb, 448, 256)
                        return False
                    qual = format_quality_badge(h)
                    d = format_duration(dur)
                    meta_parts = [p for p in (qual, video.ext, format_size(video.size)) if p]
                    if self._selected_folder is None:
                        meta_parts.append(video.folder_name)
                    sub_txt = " · ".join(meta_parts)
                    need_pic = thumb and t_pic.get_parent() is not None and t_pic.get_paintable() is None
                    if t_sub_lbl is not None and t_sub_lbl.get_parent() is not None:
                        if need_pic:
                            set_picture_from_path(t_pic, thumb, 448, 256)
                        t_sub_lbl.set_label(f"{d} · {sub_txt}" if d else sub_txt)
                    else:
                        update_screenbox_card(
                            t_pic,
                            thumb if need_pic else "",
                            448,
                            256,
                            badge_text=d,
                            subtitle=sub_txt,
                        )
                    return False

                GLib.idle_add(_apply)
            finally:
                self._thumb_futures.discard(video.path)

        self._thumb_pool.submit(job)

    def _on_row_activated(self, _listbox: Gtk.ListBox, row: Gtk.ListBoxRow) -> None:
        folder = getattr(row, "_folder", None)
        if folder is not None:
            self._open_folder(folder)
            return
        paths = getattr(row, "_playlist_paths", None)
        idx = getattr(row, "_start_index", 0)
        if paths:
            self._on_play_paths(paths, idx)
