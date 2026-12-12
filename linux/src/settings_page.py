# settings_page.py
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

from gi.repository import Adw, Gio, Gtk

from .preferences import settings
from .storage import (
    clear_telegram_token,
    get_builtin_api_base_url,
    load_auth_secrets,
    normalize_api_base_url,
)
from .ui_helpers import make_layout_option_card, make_page_header, pick_folder_dialog
from .utils import WATCH_HISTORY_JSONL


class SettingsPage(Gtk.Box):
    """Screenbox-structured in-app Settings panel preserving Krypton's dark obsidian palette."""

    def __init__(
        self,
        *,
        on_libraries_changed: Callable[[], None],
        on_replay_onboarding: Callable[[], None],
        on_open_full_preferences: Callable[[], None],
        on_auth_changed: Callable[[], None],
        on_clear_history: Callable[[], None],
        on_toast: Callable[[str], None],
        get_parent_window: Callable[[], Gtk.Window],
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0, hexpand=True, vexpand=True)
        self.add_css_class("krypton-hub-page")

        self._on_libraries_changed = on_libraries_changed
        self._on_replay_onboarding = on_replay_onboarding
        self._on_open_full_preferences = on_open_full_preferences
        self._on_auth_changed = on_auth_changed
        self._on_clear_history = on_clear_history
        self._on_toast = on_toast
        self._get_window = get_parent_window
        self._folder_rows: dict[str, list[Adw.ActionRow]] = {"library-folders": [], "music-folders": []}

        self._build_ui()
        self.sync_state()

    def _build_ui(self) -> None:
        header_bar, _lbl = make_page_header(
            _("Settings"),
            subtitle=_("Configure startup workspace, media folders, libmpv playback, and cloud access."),
        )
        self.append(header_bar)

        prefs = Adw.PreferencesPage(vexpand=True, hexpand=True)
        prefs.add_css_class("krypton-settings-page")

        # 0. Startup Interface Layout (2-card selector matching modern workspace aesthetics)
        layout_group = Adw.PreferencesGroup(
            title=_("Startup Layout"),
            description=_("Choose which view opens when Krypton Player launches."),
        )
        layout_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12, homogeneous=True)
        self._startup_cards: dict[str, Gtk.Button] = {}
        curr_startup = settings.get_string("startup-page") or "home"
        for key, icon, title, desc in (
            ("home", "krypton-home-symbolic", _("Home Dashboard"), _("Recent media cards, quick shortcuts, and cloud overview.")),
            ("videos", "krypton-video-x-generic-symbolic", _("Videos Library"), _("Jump straight into local video folders and media grid.")),
        ):
            card = make_layout_option_card(
                icon_name=icon,
                title=title,
                subtitle=desc,
                active=(curr_startup == key),
                on_click=lambda k=key: self._set_startup_page(k),
            )
            self._startup_cards[key] = card
            layout_box.append(card)
        layout_group.add(layout_box)
        prefs.add(layout_group)

        # 1. Libraries Section (matching Screenbox SettingsCategoryLibraries)
        self._lib_group = Adw.PreferencesGroup(
            title=_("Libraries"),
            description=_("Manage folders scanned for Videos and Music."),
        )

        self._video_expander = Adw.ExpanderRow(
            title=_("Video library locations"),
            icon_name="krypton-video-x-generic-symbolic",
        )
        add_vid_btn = Gtk.Button(label=_("Add folder"), valign=Gtk.Align.CENTER)
        add_vid_btn.add_css_class("pill")
        add_vid_btn.add_css_class("krypton-pill-btn")
        add_vid_btn.connect(
            "clicked", lambda *_: self._add_folder("library-folders", _("Add Video Folder"))
        )
        self._video_expander.add_suffix(add_vid_btn)
        self._lib_group.add(self._video_expander)

        self._music_expander = Adw.ExpanderRow(
            title=_("Music library locations"),
            icon_name="krypton-audio-x-generic-symbolic",
        )
        add_mus_btn = Gtk.Button(label=_("Add folder"), valign=Gtk.Align.CENTER)
        add_mus_btn.add_css_class("pill")
        add_mus_btn.add_css_class("krypton-pill-btn")
        add_mus_btn.connect(
            "clicked", lambda *_: self._add_folder("music-folders", _("Add Music Folder"))
        )
        self._music_expander.add_suffix(add_mus_btn)
        self._lib_group.add(self._music_expander)

        self._scan_all_row = Adw.SwitchRow(
            title=_("Auto-scan standard user folders"),
            subtitle=_("Include ~/Videos, ~/Music and ~/Downloads automatically."),
        )
        settings.bind("scan-all-folders", self._scan_all_row, "active", Gio.SettingsBindFlags.DEFAULT)
        self._scan_all_row.connect("notify::active", lambda *_: self._on_libraries_changed())
        self._lib_group.add(self._scan_all_row)

        refresh_row = Adw.ActionRow(
            title=_("Refresh libraries"),
            subtitle=_("Rescan all configured folders and refresh metadata."),
        )
        ref_btn = Gtk.Button(label=_("Refresh"), valign=Gtk.Align.CENTER)
        ref_btn.add_css_class("pill")
        ref_btn.add_css_class("krypton-pill-btn")
        ref_btn.connect("clicked", lambda *_: (self._on_libraries_changed(), self._on_toast(_("Libraries refreshed"))))
        refresh_row.add_suffix(ref_btn)
        self._lib_group.add(refresh_row)
        prefs.add(self._lib_group)

        # 2. General & Interface (Screenbox General & Personalization)
        gen_group = Adw.PreferencesGroup(title=_("General &amp; Interface"))

        mini_row = Adw.SwitchRow(
            title=_("Show bottom Mini-Player bar"),
            subtitle=_("Keep playback accessible while browsing folders and music."),
        )
        settings.bind("show-mini-player", mini_row, "active", Gio.SettingsBindFlags.DEFAULT)
        gen_group.add(mini_row)

        recent_row = Adw.SwitchRow(
            title=_("Show Recent history on Home"),
            subtitle=_("Display recently played videos and music on the Home page."),
        )
        settings.bind("show-recent", recent_row, "active", Gio.SettingsBindFlags.DEFAULT)
        gen_group.add(recent_row)

        onboard_row = Adw.ActionRow(
            title=_("Welcome &amp; Setup Wizard"),
            subtitle=_("Re-open initial onboarding to configure folders or cloud linking."),
        )
        onb_btn = Gtk.Button(label=_("Open Wizard"), valign=Gtk.Align.CENTER)
        onb_btn.connect("clicked", lambda *_: self._on_replay_onboarding())
        onboard_row.add_suffix(onb_btn)
        gen_group.add(onboard_row)
        prefs.add(gen_group)

        # 3. Player & Hardware Engine (Screenbox Player section + Cine mpv engine)
        player_group = Adw.PreferencesGroup(title=_("Player &amp; Audio (libmpv)"))

        hw_row = Adw.SwitchRow(
            title=_("Hardware decoding"),
            subtitle=_("Use GPU hardware video decoding when supported."),
        )
        settings.bind("hwdec", hw_row, "active", Gio.SettingsBindFlags.DEFAULT)
        player_group.add(hw_row)

        norm_row = Adw.SwitchRow(
            title=_("Normalize audio volume"),
            subtitle=_("Smooth loud/quiet volume jumps across media files."),
        )
        settings.bind("normalize-volume", norm_row, "active", Gio.SettingsBindFlags.DEFAULT)
        player_group.add(norm_row)

        resize_row = Adw.SwitchRow(
            title=_("Auto window resize"),
            subtitle=_("Match player window proportions when opening a new video."),
        )
        settings.bind("auto-window-resize", resize_row, "active", Gio.SettingsBindFlags.DEFAULT)
        player_group.add(resize_row)

        adv_row = Adw.ActionRow(
            title=_("Advanced playback, subtitle &amp; gesture settings"),
            subtitle=_("Configure subtitle fonts, colors, click actions, and mpv options."),
        )
        adv_btn = Gtk.Button(label=_("All Preferences"), valign=Gtk.Align.CENTER)
        adv_btn.connect("clicked", lambda *_: self._on_open_full_preferences())
        adv_row.add_suffix(adv_btn)
        player_group.add(adv_row)
        prefs.add(player_group)

        # 4. Explore & Telegram Cloud
        cloud_group = Adw.PreferencesGroup(title=_("Explore API &amp; Telegram Cloud"))

        provider_row = Adw.ComboRow(
            title=_("Explore data provider"),
            subtitle=_("Source for live movies and series metadata."),
        )
        provider_row.set_model(Gtk.StringList.new([
            _("IMDb Live API"),
            _("Krypton Backend Gateway"),
            _("TMDB Direct API"),
        ]))
        p_map = ["imdb", "gateway", "tmdb"]
        builtin_url = get_builtin_api_base_url()
        user_prov = settings.get_user_value("explore-provider")
        curr_p = (user_prov.get_string() if user_prov is not None else None) or ("gateway" if builtin_url else (settings.get_string("explore-provider") or "imdb"))
        provider_row.set_selected(p_map.index(curr_p) if curr_p in p_map else 0)
        provider_row.connect(
            "notify::selected",
            lambda r, *_: settings.set_string("explore-provider", p_map[r.get_selected()]),
        )
        cloud_group.add(provider_row)

        override_exp = Adw.ExpanderRow(
            title=_("Custom Backend Override (Optional)"),
            subtitle=_("Using built-in Krypton backend automatically")
            if builtin_url
            else _("Only needed if pointing to a self-hosted gateway"),
        )
        self._worker_row = Adw.EntryRow(
            title=_("Custom Backend URL")
        )
        self._worker_row.set_text(settings.get_string("api-base-url"))
        self._worker_row.connect("apply", self._on_worker_apply)
        self._worker_row.set_show_apply_button(True)
        override_exp.add_row(self._worker_row)
        cloud_group.add(override_exp)

        self._tg_row = Adw.ActionRow(title=_("Telegram Cloud session"), subtitle=_("Checking..."))
        self._tg_clear_btn = Gtk.Button(label=_("Disconnect"), valign=Gtk.Align.CENTER)
        self._tg_clear_btn.connect("clicked", self._on_tg_disconnect)
        self._tg_row.add_suffix(self._tg_clear_btn)
        cloud_group.add(self._tg_row)
        prefs.add(cloud_group)

        # 5. Privacy & About (matching Screenbox Privacy & About section)
        priv_group = Adw.PreferencesGroup(title=_("Privacy &amp; About"))

        crash_row = Adw.SwitchRow(
            title=_("Automatic crash reporting"),
            subtitle=_("Send anonymized crash traces to Sentry (file paths and tokens are scrubbed)."),
        )
        settings.bind("crash-reporting-enabled", crash_row, "active", Gio.SettingsBindFlags.DEFAULT)
        priv_group.add(crash_row)

        clear_hist_row = Adw.ActionRow(
            title=_("Clear recent watch history"),
            subtitle=_("Remove saved local playback timestamps and Recent cards."),
        )
        clr_btn = Gtk.Button(label=_("Clear"), valign=Gtk.Align.CENTER)
        clr_btn.connect("clicked", self._handle_clear_history)
        clear_hist_row.add_suffix(clr_btn)
        priv_group.add(clear_hist_row)

        about_row = Adw.ActionRow(
            title=_("Krypton Player for Linux"),
            subtitle=_("Developed by RoxyBasicNeedBot · Powered by Cine GTK4/libmpv &amp; Screenbox-inspired layout"),
        )
        priv_group.add(about_row)
        prefs.add(priv_group)

        self.append(prefs)

    def _set_startup_page(self, page_id: str) -> None:
        settings.set_string("startup-page", page_id)
        for key, card in self._startup_cards.items():
            if key == page_id:
                card.add_css_class("krypton-layout-card-active")
            else:
                card.remove_css_class("krypton-layout-card-active")

    def sync_state(self) -> None:
        curr_startup = settings.get_string("startup-page") or "home"
        for key, card in self._startup_cards.items():
            if key == curr_startup:
                card.add_css_class("krypton-layout-card-active")
            else:
                card.remove_css_class("krypton-layout-card-active")
        self._worker_row.set_text(settings.get_string("api-base-url"))
        self._refresh_folder_list("library-folders", self._video_expander)
        self._refresh_folder_list("music-folders", self._music_expander)

        secrets = load_auth_secrets()
        if secrets.get("telegram_token"):
            uname = settings.get_string("telegram-username")
            fname = settings.get_string("telegram-first-name")
            who = f"@{uname}" if uname else (fname or _("Linked"))
            self._tg_row.set_subtitle(_("Connected: ") + who)
            self._tg_clear_btn.set_visible(True)
        else:
            self._tg_row.set_subtitle(_("Not signed in (connect inside Telegram tab)"))
            self._tg_clear_btn.set_visible(False)

    def _refresh_folder_list(self, key: str, expander: Adw.ExpanderRow) -> None:
        for old in self._folder_rows[key]:
            expander.remove(old)
        self._folder_rows[key].clear()

        paths = list(settings.get_strv(key))
        expander.set_subtitle(f"{len(paths)} {_('custom folder(s) added')}" if paths else _("Using default system directory"))
        for p in paths:
            row = Adw.ActionRow(title=os.path.basename(p) or p, subtitle=p)
            rm = Gtk.Button(icon_name="krypton-close-symbolic", tooltip_text=_("Remove folder"), valign=Gtk.Align.CENTER)
            rm.add_css_class("flat")
            rm.add_css_class("circular")
            rm.connect("clicked", lambda _b, k=key, path=p: self._remove_folder(k, path))
            row.add_suffix(rm)
            expander.add_row(row)
            self._folder_rows[key].append(row)

    def _add_folder(self, key: str, title: str) -> None:
        def _picked(path: str) -> None:
            curr = list(settings.get_strv(key))
            if path not in curr:
                curr.append(path)
                settings.set_strv(key, curr)
            self.sync_state()
            self._on_libraries_changed()

        pick_folder_dialog(self._get_window(), title, _picked)

    def _remove_folder(self, key: str, path: str) -> None:
        curr = [p for p in settings.get_strv(key) if p != path]
        settings.set_strv(key, curr)
        self.sync_state()
        self._on_libraries_changed()

    def _on_worker_apply(self, row: Adw.EntryRow) -> None:
        norm = normalize_api_base_url(row.get_text())
        settings.set_string("api-base-url", norm)
        row.set_text(norm)
        self._on_auth_changed()
        self._on_toast(_("Worker API URL updated"))

    def _on_tg_disconnect(self, _btn) -> None:
        clear_telegram_token()
        settings.set_string("telegram-username", "")
        settings.set_string("telegram-first-name", "")
        self.sync_state()
        self._on_auth_changed()
        self._on_toast(_("Telegram session cleared"))

    def _handle_clear_history(self, _btn) -> None:
        try:
            if os.path.exists(WATCH_HISTORY_JSONL):
                os.remove(WATCH_HISTORY_JSONL)
        except OSError:
            pass
        self._on_clear_history()
        self._on_toast(_("Recent history cleared"))
