# onboarding_view.py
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

from .preferences import settings
from .storage import (
    clean_telegram_token,
    load_auth_secrets,
    save_auth_secrets,
)
from .ui_helpers import pick_folder_dialog


class OnboardingView(Gtk.Box):
    """First-run 3-step obsidian onboarding wizard shown before entering Screenbox shell."""

    def __init__(
        self,
        *,
        get_parent_window: Callable[[], Gtk.Window],
        on_finished: Callable[[], None],
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)
        self.add_css_class("krypton-onboarding")

        self._get_window = get_parent_window
        self._on_finished = on_finished
        self._step = 0

        self._build_ui()
        self._refresh_folder_chips()

    def _build_ui(self) -> None:
        center = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=18,
            valign=Gtk.Align.CENTER,
            vexpand=True,
            hexpand=True,
        )
        center.set_margin_start(28)
        center.set_margin_end(28)
        center.set_margin_top(24)
        center.set_margin_bottom(24)

        card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=18, hexpand=True)
        card.add_css_class("krypton-onboard-card")

        # Top step indicator pills + Skip
        top_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        self._dots_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6, hexpand=True, valign=Gtk.Align.CENTER)
        self._dot_widgets: list[Gtk.Box] = []
        for idx in range(3):
            dot = Gtk.Box(width_request=24 if idx == 0 else 8, height_request=6)
            dot.add_css_class("krypton-onboard-dot-active" if idx == 0 else "krypton-onboard-dot")
            self._dot_widgets.append(dot)
            self._dots_box.append(dot)
        top_row.append(self._dots_box)

        skip_btn = Gtk.Button(label=_("Skip"), has_frame=False)
        skip_btn.add_css_class("flat")
        skip_btn.add_css_class("krypton-sb-sub")
        skip_btn.connect("clicked", lambda *_: self._finish())
        top_row.append(skip_btn)
        card.append(top_row)

        self._stack = Gtk.Stack(
            transition_type=Gtk.StackTransitionType.SLIDE_LEFT_RIGHT,
            transition_duration=240,
            hhomogeneous=True,
        )
        self._stack.add_named(self._build_step_welcome(), "step0")
        self._stack.add_named(self._build_step_libraries(), "step1")
        self._stack.add_named(self._build_step_cloud(), "step2")
        card.append(self._stack)

        # Footer Back / Continue controls
        nav_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10)
        self._back_btn = Gtk.Button(label=_("Back"), visible=False)
        self._back_btn.add_css_class("pill")
        self._back_btn.connect("clicked", lambda *_: self._go_step(self._step - 1))
        nav_row.append(self._back_btn)

        spacer = Gtk.Box(hexpand=True)
        nav_row.append(spacer)

        self._next_btn = Gtk.Button(label=_("Get Started"))
        self._next_btn.add_css_class("pill")
        self._next_btn.add_css_class("suggested-action")
        self._next_btn.connect("clicked", self._on_next_clicked)
        nav_row.append(self._next_btn)
        card.append(nav_row)

        clamp = Adw.Clamp(maximum_size=560, tightening_threshold=420, hexpand=True, child=card)
        center.append(clamp)
        self.append(center)

    def _build_step_welcome(self) -> Gtk.Widget:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14, halign=Gtk.Align.CENTER)
        box.set_margin_top(12)
        box.set_margin_bottom(12)

        logo = Gtk.Image(icon_name="io.github.roxybasicneedbot.Krypton-Player", pixel_size=84)
        box.append(logo)

        title = Gtk.Label(label=_("Welcome to Krypton Player"))
        title.add_css_class("title-1")
        box.append(title)

        desc = Gtk.Label(
            label=_(
                "A calm, obsidian desktop media hub powered by libmpv.\n"
                "Organize local Videos & Music with sidebar navigation, mini-player continuity, "
                "live IMDb Explore, and token-gated Telegram Cloud."
            ),
            wrap=True,
            justify=Gtk.Justification.CENTER,
            max_width_chars=52,
        )
        desc.add_css_class("krypton-sb-sub")
        box.append(desc)
        return box

    def _build_step_libraries(self) -> Gtk.Widget:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12)
        heading = Gtk.Label(label=_("Your Video & Music Libraries"), xalign=0)
        heading.add_css_class("title-2")
        sub = Gtk.Label(
            label=_("Pick folders now or auto-scan standard Linux Videos and Music directories."),
            xalign=0,
            wrap=True,
        )
        sub.add_css_class("krypton-sb-sub")
        box.append(heading)
        box.append(sub)

        btn_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10)
        add_vid_btn = Gtk.Button()
        add_vid_btn.add_css_class("pill")
        add_vid_btn.add_css_class("krypton-pill-btn")
        vid_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        vid_inner.append(Gtk.Image(icon_name="krypton-video-x-generic-symbolic", pixel_size=16))
        vid_inner.append(Gtk.Label(label=_("Add Video Folder")))
        add_vid_btn.set_child(vid_inner)
        add_vid_btn.connect("clicked", lambda *_: self._pick_library_folder("library-folders", _("Select Video Folder")))

        add_mus_btn = Gtk.Button()
        add_mus_btn.add_css_class("pill")
        add_mus_btn.add_css_class("krypton-pill-btn")
        mus_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        mus_inner.append(Gtk.Image(icon_name="krypton-audio-x-generic-symbolic", pixel_size=16))
        mus_inner.append(Gtk.Label(label=_("Add Music Folder")))
        add_mus_btn.set_child(mus_inner)
        add_mus_btn.connect("clicked", lambda *_: self._pick_library_folder("music-folders", _("Select Music Folder")))

        btn_row.append(add_vid_btn)
        btn_row.append(add_mus_btn)
        box.append(btn_row)

        self._folders_list = Gtk.FlowBox(
            selection_mode=Gtk.SelectionMode.NONE,
            column_spacing=6,
            row_spacing=6,
        )
        folders_scroll = Gtk.ScrolledWindow(
            max_content_height=96,
            propagate_natural_height=True,
        )
        folders_scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        folders_scroll.set_child(self._folders_list)
        box.append(folders_scroll)

        auto_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10)
        auto_lbl = Gtk.Label(label=_("Include ~/Videos, ~/Music and ~/Downloads automatically"), xalign=0, hexpand=True, wrap=True)
        self._auto_scan_sw = Gtk.Switch(
            active=settings.get_boolean("scan-all-folders"),
            valign=Gtk.Align.CENTER,
        )
        self._auto_scan_sw.connect("state-set", self._on_auto_scan_toggled)
        auto_row.append(auto_lbl)
        auto_row.append(self._auto_scan_sw)
        box.append(auto_row)
        return box

    def _build_step_cloud(self) -> Gtk.Widget:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12)
        hdr_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=14, valign=Gtk.Align.CENTER)
        tg_badge = Gtk.Box(
            width_request=52,
            height_request=52,
            halign=Gtk.Align.START,
            valign=Gtk.Align.CENTER,
        )
        tg_badge.add_css_class("krypton-tg-badge")
        tg_icon = Gtk.Image.new_from_icon_name("krypton-telegram-symbolic")
        tg_icon.set_pixel_size(24)
        tg_icon.set_halign(Gtk.Align.CENTER)
        tg_icon.set_valign(Gtk.Align.CENTER)
        tg_icon.set_hexpand(True)
        tg_icon.set_vexpand(True)
        tg_badge.append(tg_icon)
        hdr_row.append(tg_badge)

        hdr_col = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=3, hexpand=True, valign=Gtk.Align.CENTER)
        heading = Gtk.Label(label=_("Telegram Cloud (Optional)"), xalign=0)
        heading.add_css_class("title-2")
        sub = Gtk.Label(
            label=_("Backend services and Explore are pre-configured. Optionally paste your personal Telegram linking token to access cloud videos."),
            xalign=0,
            wrap=True,
        )
        sub.add_css_class("krypton-sb-sub")
        hdr_col.append(heading)
        hdr_col.append(sub)
        hdr_row.append(hdr_col)
        box.append(hdr_row)

        secrets = load_auth_secrets()

        self._token_entry = Gtk.PasswordEntry(
            placeholder_text=_("Paste /start token from @kryptonplayerbot (optional)"),
            show_peek_icon=True,
        )
        if secrets.get("telegram_token"):
            self._token_entry.set_text(secrets["telegram_token"])
        box.append(Gtk.Label(label=_("Telegram Linking Token"), xalign=0, css_classes=["heading"]))
        box.append(self._token_entry)

        note = Gtk.Label(
            label=_("Your session stays private inside ~/.config/krypton-player/auth.json (0600 permissions)."),
            xalign=0,
            wrap=True,
            ellipsize=Pango.EllipsizeMode.NONE,
        )
        note.add_css_class("krypton-sb-sub")
        box.append(note)
        return box

    def _on_auto_scan_toggled(self, _sw, state: bool) -> bool:
        settings.set_boolean("scan-all-folders", state)
        settings.set_boolean("scan-music-folders", state)
        return False

    def _pick_library_folder(self, key: str, title: str) -> None:
        def _picked(path: str) -> None:
            curr = list(settings.get_strv(key))
            if path not in curr:
                curr.append(path)
                settings.set_strv(key, curr)
            self._refresh_folder_chips()

        pick_folder_dialog(self._get_window(), title, _picked)

    def _refresh_folder_chips(self) -> None:
        while child := self._folders_list.get_first_child():
            self._folders_list.remove(child)

        for key, badge in (("library-folders", "Video"), ("music-folders", "Music")):
            for path in settings.get_strv(key):
                pill = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
                pill.add_css_class("krypton-chip")
                lbl = Gtk.Label(label=f"{badge}: {os.path.basename(path) or path}")
                rm_btn = Gtk.Button(icon_name="krypton-close-symbolic", has_frame=False)
                rm_btn.add_css_class("flat")
                rm_btn.add_css_class("circular")
                rm_btn.connect("clicked", lambda _b, k=key, p=path: self._remove_folder(k, p))
                pill.append(lbl)
                pill.append(rm_btn)
                self._folders_list.append(pill)

    def _remove_folder(self, key: str, path: str) -> None:
        curr = [p for p in settings.get_strv(key) if p != path]
        settings.set_strv(key, curr)
        self._refresh_folder_chips()

    def _go_step(self, step: int) -> None:
        self._step = max(0, min(2, step))
        self._stack.set_visible_child_name(f"step{self._step}")
        self._back_btn.set_visible(self._step > 0)
        self._next_btn.set_label(
            _("Get Started") if self._step == 0 else (_("Next") if self._step == 1 else _("Start Watching"))
        )
        for idx, dot in enumerate(self._dot_widgets):
            dot.set_size_request(24 if idx == self._step else 8, 6)
            dot.remove_css_class("krypton-onboard-dot-active")
            dot.remove_css_class("krypton-onboard-dot")
            dot.add_css_class("krypton-onboard-dot-active" if idx == self._step else "krypton-onboard-dot")

    def _on_next_clicked(self, _btn) -> None:
        if self._step < 2:
            self._go_step(self._step + 1)
            return
        self._finish()

    def _finish(self) -> None:
        token = clean_telegram_token(self._token_entry.get_text())
        if token:
            secrets = load_auth_secrets()
            secrets["telegram_token"] = token
            save_auth_secrets(secrets)
        settings.set_boolean("onboarding-complete", True)
        self._on_finished()
