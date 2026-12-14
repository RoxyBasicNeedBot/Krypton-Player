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

import logging
import os
import weakref
from gettext import gettext as _
from typing import Callable

import gi

for _ns, _ver in (
    ("Adw", "1"),
    ("Gdk", "4.0"),
    ("Gio", "2.0"),
    ("GLib", "2.0"),
    ("Gtk", "4.0"),
    ("Pango", "1.0"),
):
    try:
        gi.require_version(_ns, _ver)
    except ValueError:
        pass

from gi.repository import Adw, Gdk, Gio, GLib, Gtk

from .appearance import (
    ACCENT_PRESETS,
    APPEARANCE_SETTING_KEYS,
    DARK_THEME_PRESETS,
    FONT_CHOICES,
    FONT_SIZES,
    hex_to_rgba,
    normalize_hex_color,
    rgba_to_hex,
)
from .mini_player import (
    get_setting_str_safe,
    has_setting_key,
    load_image_source_async,
)
from .preferences import settings
from .shortcuts import apply_shortcuts_to_window, build_shortcuts_content
from .storage import (
    clear_telegram_token,
    load_auth_secrets,
)
from .ui_helpers import (
    make_layout_option_card,
    make_page_header,
    pick_folder_dialog,
    show_diagnostic_logs_dialog,
)
from .utils import WATCH_HISTORY_JSONL

logger = logging.getLogger(__name__)

APPEARANCE_DEFAULTS: dict[str, str | int | bool] = {
    "ui-theme": "dark",
    "ui-contrast": "default",
    "ui-font": "system",
    "ui-font-size": 15,
    "dark-theme-preset": "default",
    "dark-bg-color": "#070708",
    "accent-color": "#e5484d",
    "player-pill-controls": True,
}

_SETTINGS_SECTIONS: tuple[tuple[str, str], ...] = (
    ("general", _("General")),
    ("appearance", _("Appearance")),
    ("shortcuts", _("Shortcuts")),
    ("player", _("Player & Cloud")),
)

_THEME_OPTIONS: tuple[tuple[str, str, tuple[str, ...]], ...] = (
    ("system", _("System"), ("computer-symbolic", "preferences-system-symbolic")),
    ("light", _("Light"), ("weather-clear-symbolic", "display-brightness-symbolic")),
    ("dark", _("Dark"), ("weather-clear-night-symbolic", "night-light-symbolic")),
)

_CONTRAST_OPTIONS: tuple[tuple[str, str], ...] = (
    ("default", _("Default")),
    ("strong", _("Strong")),
)

_APPEARANCE_UI_CSS = """
.krypton-subnav-tab.krypton-seg-compact {
  padding: 5px 12px;
  min-height: 28px;
  min-width: 30px;
}
.krypton-mode-badge {
  font-size: 11.5px;
  font-weight: 700;
  border-radius: 999px;
  padding: 3px 10px;
  background-color: color-mix(in srgb, var(--accent-color, #e5484d) 16%, transparent);
  border: 1px solid color-mix(in srgb, var(--accent-color, #e5484d) 44%, transparent);
  color: var(--accent-color, #e5484d);
}
dropdown.krypton-pill-dropdown > button {
  border-radius: 999px;
  min-height: 34px;
  padding: 4px 14px;
  background-color: color-mix(in srgb, currentColor 7%, transparent);
  border: 1px solid color-mix(in srgb, currentColor 15%, transparent);
}
dropdown.krypton-pill-dropdown > button:hover {
  background-color: color-mix(in srgb, currentColor 13%, transparent);
  border-color: color-mix(in srgb, currentColor 25%, transparent);
}
.krypton-hex-pill {
  font-family: monospace;
  font-size: 12px;
  font-weight: 600;
  border-radius: 999px;
  padding: 4px 10px;
  background-color: color-mix(in srgb, currentColor 7%, transparent);
  border: 1px solid color-mix(in srgb, currentColor 15%, transparent);
}
colorbutton.krypton-color-pill > button {
  border-radius: 999px;
  min-height: 30px;
  min-width: 44px;
  padding: 3px 6px;
}
colorbutton.krypton-color-pill > button > colorswatch {
  border-radius: 999px;
}
button.krypton-swatch-btn {
  min-width: 24px;
  min-height: 24px;
  padding: 0;
  border-radius: 999px;
  border: 2px solid color-mix(in srgb, currentColor 24%, transparent);
  box-shadow: none;
  transition: transform 120ms ease, border-color 120ms ease;
}
button.krypton-swatch-btn:hover {
  transform: scale(1.08);
  border-color: color-mix(in srgb, currentColor 65%, transparent);
}
button.krypton-swatch-btn.krypton-swatch-active {
  border: 2px solid #ffffff;
  outline: 2px solid var(--accent-color, #e5484d);
  outline-offset: 1px;
  box-shadow: 0 0 0 1px rgba(0, 0, 0, 0.35);
}
"""

_registered_ui_displays: set[int] = set()
_registered_swatch_providers: dict[tuple[int, str], Gtk.CssProvider] = {}


def _on_css_parsing_error(_provider, section, error) -> None:
    loc = section.get_start_location()
    logger.warning(
        "Settings UI CSS parse error at line %d:%d: %s",
        loc.lines + 1,
        loc.line_chars + 1,
        error.message,
    )


def _ensure_appearance_ui_css() -> None:
    """Register rounded appearance controls CSS once per Gdk.Display."""
    display = Gdk.Display.get_default()
    if display is None:
        return
    disp_id = id(display)
    if disp_id in _registered_ui_displays:
        return
    try:
        provider = Gtk.CssProvider()
        provider.connect("parsing-error", _on_css_parsing_error)
        provider.load_from_string(_APPEARANCE_UI_CSS)
        Gtk.StyleContext.add_provider_for_display(
            display,
            provider,
            Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 25,
        )
        _registered_ui_displays.add(disp_id)
        try:
            weakref.finalize(display, _registered_ui_displays.discard, disp_id)
        except TypeError:
            pass
    except Exception:
        logger.exception("Failed loading settings appearance UI CSS")


def _contrast_fg_for_hex(hex_color: str) -> str:
    """Choose crisp dark or light foreground color against a swatch hex background."""
    norm = normalize_hex_color(hex_color, "#e5484d")

    def _linear(ch: int) -> float:
        srgb = ch / 255.0
        return srgb / 12.92 if srgb <= 0.03928 else ((srgb + 0.055) / 1.055) ** 2.4

    r = int(norm[1:3], 16)
    g = int(norm[3:5], 16)
    b = int(norm[5:7], 16)
    luminance = 0.2126 * _linear(r) + 0.7152 * _linear(g) + 0.0722 * _linear(b)
    return "#09090b" if luminance > 0.38 else "#ffffff"


def _register_swatch_css(swatch_cls: str, hex_color: str, fg_color: str) -> None:
    """Register a small per-swatch Gtk.CssProvider with validated hex colors."""
    safe_hex = normalize_hex_color(hex_color, "#e5484d")
    safe_fg = normalize_hex_color(fg_color, "#ffffff")
    display = Gdk.Display.get_default()
    if display is None:
        return
    cache_key = (id(display), swatch_cls)
    if cache_key in _registered_swatch_providers:
        return
    provider = Gtk.CssProvider()
    provider.connect("parsing-error", _on_css_parsing_error)
    provider.load_from_string(
        f"button.krypton-swatch-btn.{swatch_cls}, "
        f"button.krypton-swatch-btn.{swatch_cls}:hover, "
        f"button.krypton-swatch-btn.{swatch_cls}:active {{"
        f" background-image: none; background-color: {safe_hex}; color: {safe_fg}; }}"
    )
    Gtk.StyleContext.add_provider_for_display(
        display,
        provider,
        Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 30,
    )
    _registered_swatch_providers[cache_key] = provider
    try:
        weakref.finalize(display, _registered_swatch_providers.pop, cache_key, None)
    except TypeError:
        pass


def _resolve_icon_name(*candidates: str) -> str:
    """Return the first icon name present in the active display icon theme."""
    display = Gdk.Display.get_default()
    if display is not None:
        theme = Gtk.IconTheme.get_for_display(display)
        for name in candidates:
            if name and theme.has_icon(name):
                return name
    return candidates[-1] if candidates else "image-missing-symbolic"


def _obj_has_setting_key(settings_obj, key: str) -> bool:
    if settings_obj is None:
        return False
    if settings_obj is settings:
        return has_setting_key(key)
    try:
        schema = settings_obj.get_property("settings-schema")
        return bool(schema and schema.has_key(key))
    except Exception:
        return not isinstance(settings_obj, Gio.Settings)


def _get_str_safe(key: str, default: str) -> str:
    if not has_setting_key(key):
        return default
    try:
        val = settings.get_string(key)
        return str(val) if val else default
    except Exception:
        return default


def _set_str_safe(key: str, value: str) -> None:
    if not has_setting_key(key):
        return
    try:
        if settings.get_string(key) != value:
            settings.set_string(key, value)
    except Exception:
        pass


def _get_int_safe(key: str, default: int) -> int:
    if not has_setting_key(key):
        return default
    try:
        return int(settings.get_int(key))
    except Exception:
        return default


def _set_int_safe(key: str, value: int) -> None:
    if not has_setting_key(key):
        return
    try:
        if int(settings.get_int(key)) != int(value):
            settings.set_int(key, int(value))
    except Exception:
        pass


def _get_bool_safe(key: str, default: bool) -> bool:
    if not has_setting_key(key):
        return default
    try:
        return bool(settings.get_boolean(key))
    except Exception:
        return default


def reset_appearance(settings_obj=None) -> None:
    """Reset all 8 appearance GSettings keys back to schema defaults safely."""
    target = settings if settings_obj is None else settings_obj
    if target is None:
        return
    for key in APPEARANCE_SETTING_KEYS:
        if not _obj_has_setting_key(target, key):
            continue
        try:
            if hasattr(target, "reset"):
                target.reset(key)
            else:
                default = APPEARANCE_DEFAULTS[key]
                if isinstance(default, bool):
                    target.set_boolean(key, default)
                elif isinstance(default, int):
                    target.set_int(key, default)
                else:
                    target.set_string(key, str(default))
        except Exception:
            logger.exception("Failed resetting appearance setting %s", key)


def _bind_switch_row(row: Adw.SwitchRow, key: str, default: bool = False) -> None:
    if has_setting_key(key):
        settings.bind(key, row, "active", Gio.SettingsBindFlags.DEFAULT)
    else:
        row.set_active(default)


def _make_action_pill(label: str, on_click: Callable[[Gtk.Button], None]) -> Gtk.Button:
    btn = Gtk.Button(label=label, valign=Gtk.Align.CENTER)
    btn.add_css_class("pill")
    btn.add_css_class("krypton-pill-btn")
    btn.connect("clicked", on_click)
    return btn


def _make_segmented_pill(
    items: list[tuple[str, str, str | None]],
    *,
    active_key: str,
    on_selected: Callable[[str], None],
    icon_only: bool = False,
    compact: bool = False,
) -> tuple[Gtk.Box, dict[str, Gtk.ToggleButton]]:
    box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=2, valign=Gtk.Align.CENTER)
    box.add_css_class("krypton-segmented-box")
    buttons: dict[str, Gtk.ToggleButton] = {}
    first_btn: Gtk.ToggleButton | None = None
    for key, label, icon_name in items:
        btn = Gtk.ToggleButton(active=(key == active_key))
        if first_btn is not None:
            btn.set_group(first_btn)
        else:
            first_btn = btn
        btn.add_css_class("krypton-subnav-tab")
        if compact:
            btn.add_css_class("krypton-seg-compact")
        if icon_name:
            img = Gtk.Image(icon_name=icon_name, pixel_size=15)
            if icon_only:
                btn.set_child(img)
                btn.set_tooltip_text(label)
                btn.update_property([Gtk.AccessibleProperty.LABEL], [label])
            else:
                inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
                inner.append(img)
                inner.append(Gtk.Label(label=label))
                btn.set_child(inner)
        else:
            btn.set_label(label)
        btn.connect("toggled", lambda b, k=key: on_selected(k) if b.get_active() else None)
        buttons[key] = btn
        box.append(btn)
    return box, buttons


def _make_pill_dropdown(
    items: list[str],
    *,
    tooltip: str,
    on_selected: Callable[[int], None],
) -> Gtk.DropDown:
    model = Gtk.StringList.new(items)
    dropdown = Gtk.DropDown(model=model, tooltip_text=tooltip, valign=Gtk.Align.CENTER)
    dropdown.add_css_class("krypton-pill-dropdown")
    dropdown.connect("notify::selected", lambda dd, _ps: on_selected(int(dd.get_selected())))
    return dropdown


def _make_color_picker(
    *,
    tooltip: str,
    initial_hex: str,
    fallback_hex: str,
    on_changed: Callable[[str], None],
) -> tuple[Gtk.ColorDialogButton, Gtk.Label]:
    safe_hex = normalize_hex_color(initial_hex, fallback_hex)
    dialog = Gtk.ColorDialog(with_alpha=False)
    color_btn = Gtk.ColorDialogButton(
        dialog=dialog,
        tooltip_text=tooltip,
        valign=Gtk.Align.CENTER,
    )
    color_btn.add_css_class("krypton-color-pill")
    color_btn.set_rgba(hex_to_rgba(safe_hex, fallback_hex))

    hex_pill = Gtk.Label(label=safe_hex, valign=Gtk.Align.CENTER)
    hex_pill.add_css_class("krypton-hex-pill")

    color_btn.connect(
        "notify::rgba",
        lambda btn, _ps: on_changed(normalize_hex_color(rgba_to_hex(btn.get_rgba()), fallback_hex)),
    )
    return color_btn, hex_pill


def _find_widget_by_type(root: Gtk.Widget | None, widget_type: type) -> Gtk.Widget | None:
    if root is None:
        return None
    if isinstance(root, widget_type):
        return root
    child = root.get_first_child()
    while child is not None:
        match = _find_widget_by_type(child, widget_type)
        if match is not None:
            return match
        child = child.get_next_sibling()
    return None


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
        on_shortcuts_changed: Callable[[], None] | None = None,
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
        self._on_shortcuts_changed = on_shortcuts_changed
        self._folder_rows: dict[str, list[Adw.ActionRow]] = {"library-folders": [], "music-folders": []}
        self._tg_avatar_gen = 0
        self._tg_avatar_src = ""
        self._syncing_appearance = False
        self._rebuilding_shortcuts = False
        self._switching_section = False

        _ensure_appearance_ui_css()
        self._build_ui()
        self._connect_settings_signals()
        self.sync_state()

    def _build_ui(self) -> None:
        header_bar, _lbl = make_page_header(
            _("Settings"),
            subtitle=_("Configure startup workspace, appearance, shortcuts, playback, and cloud access."),
        )
        self.append(header_bar)

        sub_nav = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=8,
            margin_start=28,
            margin_end=28,
            margin_bottom=12,
        )
        tab_box, self._tab_btns = _make_segmented_pill(
            [(sid, label, None) for sid, label in _SETTINGS_SECTIONS],
            active_key="general",
            on_selected=self._on_section_tab_selected,
        )
        sub_nav.append(tab_box)
        self.append(sub_nav)

        self._section_stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._section_stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)
        self._section_stack.add_named(self._build_general_page(), "general")
        self._section_stack.add_named(self._build_appearance_page(), "appearance")
        self._section_stack.add_named(self._build_shortcuts_page(), "shortcuts")
        self._section_stack.add_named(self._build_player_page(), "player")
        self._section_stack.set_visible_child_name("general")
        self.append(self._section_stack)

    def _build_general_page(self) -> Adw.PreferencesPage:
        prefs = Adw.PreferencesPage(vexpand=True, hexpand=True)
        prefs.add_css_class("krypton-settings-page")

        # 0. Startup Interface Layout (3-card selector matching Home, Videos, and Music)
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
            ("music", "krypton-audio-x-generic-symbolic", _("Music Library"), _("Start directly inside songs, albums, and artists.")),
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
        add_vid_btn = _make_action_pill(
            _("Add folder"),
            lambda *_: self._add_folder("library-folders", _("Add Video Folder")),
        )
        self._video_expander.add_suffix(add_vid_btn)
        self._lib_group.add(self._video_expander)

        self._music_expander = Adw.ExpanderRow(
            title=_("Music library locations"),
            icon_name="krypton-audio-x-generic-symbolic",
        )
        add_mus_btn = _make_action_pill(
            _("Add folder"),
            lambda *_: self._add_folder("music-folders", _("Add Music Folder")),
        )
        self._music_expander.add_suffix(add_mus_btn)
        self._lib_group.add(self._music_expander)

        self._scan_all_row = Adw.SwitchRow(
            title=_("Auto-scan standard user folders"),
            subtitle=_("Include ~/Videos, ~/Music and ~/Downloads automatically."),
        )
        settings.bind("scan-all-folders", self._scan_all_row, "active", Gio.SettingsBindFlags.DEFAULT)
        self._scan_all_row.connect("notify::active", self._on_scan_all_toggled)
        self._lib_group.add(self._scan_all_row)

        refresh_row = Adw.ActionRow(
            title=_("Refresh libraries"),
            subtitle=_("Rescan all configured folders and refresh metadata."),
        )
        ref_btn = _make_action_pill(
            _("Refresh"),
            lambda *_: (self._on_libraries_changed(), self._on_toast(_("Libraries refreshed"))),
        )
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
        onb_btn = _make_action_pill(_("Open Wizard"), lambda *_: self._on_replay_onboarding())
        onboard_row.add_suffix(onb_btn)
        gen_group.add(onboard_row)
        prefs.add(gen_group)
        return prefs

    def _build_appearance_page(self) -> Adw.PreferencesPage:
        prefs = Adw.PreferencesPage(vexpand=True, hexpand=True)
        prefs.add_css_class("krypton-settings-page")

        # 1. Appearance Group
        app_group = Adw.PreferencesGroup(
            title=_("Appearance"),
            description=_("Personalize color mode, contrast, typography, and player HUD badges."),
        )

        # Theme row: 3-icon segmented pill + current-mode badge pill
        theme_row = Adw.ActionRow(
            title=_("Theme"),
            subtitle=_("Follow system style or lock to Light or Dark mode."),
        )
        curr_theme = self._normalized_theme()
        theme_items = [
            (key, label, _resolve_icon_name(*icons))
            for key, label, icons in _THEME_OPTIONS
        ]
        self._theme_mode_badge = Gtk.Label(
            label=self._theme_label(curr_theme),
            valign=Gtk.Align.CENTER,
        )
        self._theme_mode_badge.add_css_class("krypton-mode-badge")
        theme_seg, self._theme_btns = _make_segmented_pill(
            theme_items,
            active_key=curr_theme,
            on_selected=self._on_theme_selected,
            icon_only=True,
            compact=True,
        )
        theme_suffix = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10, valign=Gtk.Align.CENTER)
        theme_suffix.append(self._theme_mode_badge)
        theme_suffix.append(theme_seg)
        theme_row.add_suffix(theme_suffix)
        app_group.add(theme_row)

        # Contrast row
        contrast_row = Adw.ActionRow(
            title=_("Contrast"),
            subtitle=_("Increase border crispness and foreground legibility."),
        )
        curr_contrast = self._normalized_contrast()
        contrast_seg, self._contrast_btns = _make_segmented_pill(
            [(key, label, None) for key, label in _CONTRAST_OPTIONS],
            active_key=curr_contrast,
            on_selected=self._on_contrast_selected,
            compact=True,
        )
        contrast_row.add_suffix(contrast_seg)
        app_group.add(contrast_row)

        # Font dropdown row
        font_row = Adw.ActionRow(
            title=_("Font"),
            subtitle=_("Interface typeface applied across hub pages and controls."),
        )
        self._font_dropdown = _make_pill_dropdown(
            [label for _val, label in FONT_CHOICES],
            tooltip=_("Select interface font"),
            on_selected=self._on_font_selected,
        )
        font_row.add_suffix(self._font_dropdown)
        app_group.add(font_row)

        # Font Size dropdown row
        size_row = Adw.ActionRow(
            title=_("Font Size"),
            subtitle=_("Base UI text scale across headings, navigation, and cards."),
        )
        self._font_size_dropdown = _make_pill_dropdown(
            [f"{sz}px" for sz in FONT_SIZES],
            tooltip=_("Select interface font size"),
            on_selected=self._on_font_size_selected,
        )
        size_row.add_suffix(self._font_size_dropdown)
        app_group.add(size_row)

        # Player HUD Controls switch row
        self._pill_controls_row = Adw.SwitchRow(
            title=_("Rounded circular control pills"),
            subtitle=_("Add frosted circular badges around video player buttons"),
        )
        _bind_switch_row(self._pill_controls_row, "player-pill-controls", True)
        app_group.add(self._pill_controls_row)
        prefs.add(app_group)

        # 2. Dark Theme Group
        dark_group = Adw.PreferencesGroup(
            title=_("Dark Theme"),
            description=_("Choose a curated dark surface preset, custom background, and accent tint."),
        )

        # Preset dropdown row
        self._dark_preset_keys = list(DARK_THEME_PRESETS.keys())
        preset_row = Adw.ActionRow(
            title=_("Preset"),
            subtitle=_("Curated dark backdrop palettes or Custom color."),
        )
        self._dark_preset_dropdown = _make_pill_dropdown(
            [DARK_THEME_PRESETS[k]["label"] for k in self._dark_preset_keys],
            tooltip=_("Select dark theme preset"),
            on_selected=self._on_dark_preset_selected,
        )
        preset_row.add_suffix(self._dark_preset_dropdown)
        dark_group.add(preset_row)

        # Background color picker row
        bg_row = Adw.ActionRow(
            title=_("Background"),
            subtitle=_("Base canvas color used when Dark Theme is active."),
        )
        curr_bg = self._effective_dark_bg_hex()
        self._bg_color_btn, self._bg_hex_pill = _make_color_picker(
            tooltip=_("Pick custom dark background color"),
            initial_hex=curr_bg,
            fallback_hex="#070708",
            on_changed=self._on_bg_color_picked,
        )
        bg_suffix = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, valign=Gtk.Align.CENTER)
        bg_suffix.append(self._bg_hex_pill)
        bg_suffix.append(self._bg_color_btn)
        bg_row.add_suffix(bg_suffix)
        dark_group.add(bg_row)

        # Accent Color + Swatches + Custom Color + Hex Pill + Reset Pill row
        accent_row = Adw.PreferencesRow(activatable=False)
        accent_outer = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=10,
            margin_top=12,
            margin_bottom=12,
            margin_start=12,
            margin_end=12,
        )

        accent_top = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
        accent_title_col = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=2,
            hexpand=True,
            valign=Gtk.Align.CENTER,
        )
        accent_title_col.add_css_class("title")
        accent_title = Gtk.Label(label=_("Accent Color"), xalign=0)
        accent_title.add_css_class("title")
        accent_sub = Gtk.Label(
            label=_("Highlight color for active tabs, switches, and playback progress."),
            xalign=0,
            wrap=True,
        )
        accent_sub.add_css_class("subtitle")
        accent_title_col.append(accent_title)
        accent_title_col.append(accent_sub)
        accent_top.append(accent_title_col)

        self._reset_appearance_btn = _make_action_pill(
            _("Reset"),
            self._on_reset_appearance_clicked,
        )
        self._reset_appearance_btn.set_tooltip_text(_("Reset all appearance options to defaults"))
        accent_top.append(self._reset_appearance_btn)
        accent_outer.append(accent_top)

        accent_controls = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=8,
            valign=Gtk.Align.CENTER,
        )
        self._accent_swatches: dict[str, tuple[Gtk.Button, Gtk.Image]] = {}
        check_icon_name = _resolve_icon_name("object-select-symbolic", "emblem-ok-symbolic")
        for idx, (preset_name, raw_hex) in enumerate(ACCENT_PRESETS):
            norm_hex = normalize_hex_color(raw_hex, "#e5484d")
            fg_hex = _contrast_fg_for_hex(norm_hex)
            swatch_cls = f"krypton-swatch-{idx}-{norm_hex[1:]}"
            _register_swatch_css(swatch_cls, norm_hex, fg_hex)

            swatch_btn = Gtk.Button(
                tooltip_text=f"{_(preset_name)} ({norm_hex})",
                valign=Gtk.Align.CENTER,
                width_request=24,
                height_request=24,
            )
            swatch_btn.add_css_class("krypton-swatch-btn")
            swatch_btn.add_css_class(swatch_cls)
            swatch_btn.update_property([Gtk.AccessibleProperty.LABEL], [_(preset_name)])

            check_img = Gtk.Image(
                icon_name=check_icon_name,
                pixel_size=13,
                halign=Gtk.Align.CENTER,
                valign=Gtk.Align.CENTER,
                visible=False,
            )
            swatch_btn.set_child(check_img)
            swatch_btn.connect("clicked", lambda _b, h=norm_hex: self._on_accent_preset_clicked(h))
            self._accent_swatches[norm_hex] = (swatch_btn, check_img)
            accent_controls.append(swatch_btn)

        sep = Gtk.Separator(orientation=Gtk.Orientation.VERTICAL, valign=Gtk.Align.CENTER)
        sep.set_size_request(1, 20)
        accent_controls.append(sep)

        curr_accent = normalize_hex_color(_get_str_safe("accent-color", "#e5484d"), "#e5484d")
        self._accent_color_btn, self._accent_hex_pill = _make_color_picker(
            tooltip=_("Pick custom accent color"),
            initial_hex=curr_accent,
            fallback_hex="#e5484d",
            on_changed=self._on_accent_color_picked,
        )
        accent_controls.append(self._accent_color_btn)
        accent_controls.append(self._accent_hex_pill)
        accent_outer.append(accent_controls)

        accent_row.set_child(accent_outer)
        dark_group.add(accent_row)
        prefs.add(dark_group)

        self._sync_appearance_ui()
        return prefs

    def _build_shortcuts_page(self) -> Gtk.ScrolledWindow:
        self._shortcuts_scroll = Gtk.ScrolledWindow(
            hscrollbar_policy=Gtk.PolicyType.NEVER,
            vscrollbar_policy=Gtk.PolicyType.AUTOMATIC,
            vexpand=True,
            hexpand=True,
        )
        self._shortcuts_scroll.set_child(
            build_shortcuts_content(
                settings,
                on_changed=self._handle_shortcuts_changed,
                on_toast=self._on_toast,
                get_parent_window=self._get_window,
            )
        )
        return self._shortcuts_scroll

    def _build_player_page(self) -> Adw.PreferencesPage:
        prefs = Adw.PreferencesPage(vexpand=True, hexpand=True)
        prefs.add_css_class("krypton-settings-page")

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
        adv_btn = _make_action_pill(_("All Preferences"), lambda *_: self._on_open_full_preferences())
        adv_row.add_suffix(adv_btn)
        player_group.add(adv_row)
        prefs.add(player_group)

        # 4. Telegram Cloud Session
        cloud_group = Adw.PreferencesGroup(title=_("Telegram Cloud"))

        self._tg_row = Adw.ActionRow(title=_("Telegram Cloud session"), subtitle=_("Checking..."))
        tg_av_overlay = Gtk.Overlay(width_request=36, height_request=36, hexpand=False, vexpand=False)
        self._tg_avatar_icon = Gtk.Image(
            icon_name="krypton-person-symbolic",
            pixel_size=18,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        self._tg_avatar_icon.set_size_request(36, 36)
        tg_av_overlay.set_child(self._tg_avatar_icon)
        self._tg_avatar_pic = Gtk.Picture(
            can_shrink=True,
            content_fit=Gtk.ContentFit.COVER,
            width_request=36,
            height_request=36,
            visible=False,
        )
        tg_av_overlay.add_overlay(self._tg_avatar_pic)
        tg_av_frame = Gtk.Frame(
            child=tg_av_overlay,
            width_request=36,
            height_request=36,
            hexpand=False,
            vexpand=False,
            valign=Gtk.Align.CENTER,
            overflow=Gtk.Overflow.HIDDEN,
        )
        tg_av_frame.add_css_class("krypton-sb-frame")
        tg_av_frame.add_css_class("krypton-sb-thumb-round")
        self._tg_row.add_prefix(tg_av_frame)

        self._tg_clear_btn = _make_action_pill(_("Disconnect"), self._on_tg_disconnect)
        self._tg_row.add_suffix(self._tg_clear_btn)
        cloud_group.add(self._tg_row)
        prefs.add(cloud_group)

        # 5. Privacy & About (matching Screenbox Privacy & About section)
        priv_group = Adw.PreferencesGroup(title=_("Privacy &amp; About"))

        crash_row = Adw.SwitchRow(
            title=_("Automatic crash reporting"),
            subtitle=_("Send anonymized crash traces to Sentry (file paths and tokens are scrubbed)."),
        )
        _bind_switch_row(crash_row, "crash-reporting-enabled", True)
        priv_group.add(crash_row)

        clear_hist_row = Adw.ActionRow(
            title=_("Clear recent watch history"),
            subtitle=_("Remove saved local playback timestamps and Recent cards."),
        )
        clr_btn = _make_action_pill(_("Clear"), self._handle_clear_history)
        clear_hist_row.add_suffix(clr_btn)
        priv_group.add(clear_hist_row)

        logs_row = Adw.ActionRow(
            title=_("Diagnostic &amp; API logs"),
            subtitle=_("Inspect API calls, MTProto proxy status, and player errors (tokens scrubbed)."),
        )
        logs_btn = _make_action_pill(
            _("View Logs"),
            lambda *_: show_diagnostic_logs_dialog(self._get_window(), self._on_toast),
        )
        logs_row.add_suffix(logs_btn)
        priv_group.add(logs_row)

        about_row = Adw.ActionRow(
            title=_("Krypton Player for Linux"),
            subtitle=_("Developed by RoxyBasicNeedBot · Powered by Cine GTK4/libmpv &amp; Screenbox-inspired layout"),
        )
        priv_group.add(about_row)
        prefs.add(priv_group)
        return prefs

    def _connect_weak_setting(self, key: str, callback_name: str) -> None:
        self_ref = weakref.ref(self)
        handler_id = 0

        def _on_changed(*_args) -> None:
            inst = self_ref()
            if inst is None:
                if handler_id:
                    try:
                        settings.disconnect(handler_id)
                    except Exception:
                        pass
                return
            getattr(inst, callback_name)()

        handler_id = settings.connect(f"changed::{key}", _on_changed)

    def _connect_settings_signals(self) -> None:
        self._connect_weak_setting("scan-music-folders", "_on_scan_music_changed")
        self._connect_weak_setting("telegram-username", "_sync_tg_row")
        self._connect_weak_setting("telegram-first-name", "_sync_tg_row")
        if has_setting_key("telegram-profile-photo"):
            self._connect_weak_setting("telegram-profile-photo", "_sync_tg_row")
        for key in APPEARANCE_SETTING_KEYS:
            if has_setting_key(key):
                self._connect_weak_setting(key, "_on_appearance_setting_changed")
        if has_setting_key("custom-shortcuts"):
            self._connect_weak_setting("custom-shortcuts", "_on_custom_shortcuts_changed")

    def select_section(self, section_id: str) -> None:
        """Switch the active Settings section tab programmatically."""
        if not isinstance(section_id, str):
            return
        target = section_id.strip().lower()
        if target not in self._tab_btns:
            return
        self._switching_section = True
        try:
            self._section_stack.set_visible_child_name(target)
            btn = self._tab_btns[target]
            if not btn.get_active():
                btn.set_active(True)
        finally:
            self._switching_section = False

    def _on_section_tab_selected(self, section_id: str) -> None:
        if self._switching_section:
            return
        self._section_stack.set_visible_child_name(section_id)

    def _handle_shortcuts_changed(self) -> None:
        if callable(self._on_shortcuts_changed):
            self._on_shortcuts_changed()
            return
        win = self._get_window() if callable(self._get_window) else None
        if win is not None:
            app = getattr(win, "app", None)
            if app is None and hasattr(win, "get_application"):
                app = win.get_application()
            apply_shortcuts_to_window(app, win, settings)

    def _on_custom_shortcuts_changed(self) -> None:
        if self._rebuilding_shortcuts or not hasattr(self, "_shortcuts_scroll"):
            return
        self._rebuilding_shortcuts = True
        try:
            old_child = self._shortcuts_scroll.get_child()
            old_search = _find_widget_by_type(old_child, Gtk.SearchEntry)
            search_text = old_search.get_text() if isinstance(old_search, Gtk.SearchEntry) else ""
            vadj = self._shortcuts_scroll.get_vadjustment()
            scroll_val = float(vadj.get_value()) if vadj is not None else 0.0

            new_content = build_shortcuts_content(
                settings,
                on_changed=self._handle_shortcuts_changed,
                on_toast=self._on_toast,
                get_parent_window=self._get_window,
            )
            self._shortcuts_scroll.set_child(new_content)

            if search_text:
                new_search = _find_widget_by_type(new_content, Gtk.SearchEntry)
                if isinstance(new_search, Gtk.SearchEntry):
                    new_search.set_text(search_text)

            if scroll_val > 0.0:
                new_vadj = self._shortcuts_scroll.get_vadjustment()
                if new_vadj is not None:
                    new_vadj.set_value(scroll_val)
        finally:
            self._rebuilding_shortcuts = False

    def _normalized_theme(self) -> str:
        val = _get_str_safe("ui-theme", "dark").strip().lower()
        return val if val in {"system", "light", "dark"} else "dark"

    def _theme_label(self, theme_id: str) -> str:
        for key, label, _icons in _THEME_OPTIONS:
            if key == theme_id:
                return label
        return _("Dark")

    def _normalized_contrast(self) -> str:
        val = _get_str_safe("ui-contrast", "default").strip().lower()
        return val if val in {"default", "strong"} else "default"

    def _normalized_dark_preset(self) -> str:
        val = _get_str_safe("dark-theme-preset", "default").strip().lower()
        return val if val in DARK_THEME_PRESETS else "default"

    def _effective_dark_bg_hex(self) -> str:
        preset_id = self._normalized_dark_preset()
        if preset_id != "custom":
            return normalize_hex_color(DARK_THEME_PRESETS[preset_id]["bg"], "#070708")
        return normalize_hex_color(_get_str_safe("dark-bg-color", "#070708"), "#070708")

    def _on_theme_selected(self, theme_id: str) -> None:
        if self._syncing_appearance or theme_id not in {"system", "light", "dark"}:
            return
        self._syncing_appearance = True
        try:
            _set_str_safe("ui-theme", theme_id)
            self._theme_mode_badge.set_label(self._theme_label(theme_id))
        finally:
            self._syncing_appearance = False

    def _on_contrast_selected(self, contrast_id: str) -> None:
        if self._syncing_appearance or contrast_id not in {"default", "strong"}:
            return
        self._syncing_appearance = True
        try:
            _set_str_safe("ui-contrast", contrast_id)
        finally:
            self._syncing_appearance = False

    def _on_font_selected(self, idx: int) -> None:
        if self._syncing_appearance or idx < 0 or idx >= len(FONT_CHOICES):
            return
        self._syncing_appearance = True
        try:
            _set_str_safe("ui-font", FONT_CHOICES[idx][0])
        finally:
            self._syncing_appearance = False

    def _on_font_size_selected(self, idx: int) -> None:
        if self._syncing_appearance or idx < 0 or idx >= len(FONT_SIZES):
            return
        self._syncing_appearance = True
        try:
            _set_int_safe("ui-font-size", FONT_SIZES[idx])
        finally:
            self._syncing_appearance = False

    def _on_dark_preset_selected(self, idx: int) -> None:
        if self._syncing_appearance or idx < 0 or idx >= len(self._dark_preset_keys):
            return
        preset_key = self._dark_preset_keys[idx]
        self._syncing_appearance = True
        try:
            _set_str_safe("dark-theme-preset", preset_key)
            if preset_key != "custom":
                bg_hex = normalize_hex_color(DARK_THEME_PRESETS[preset_key]["bg"], "#070708")
                _set_str_safe("dark-bg-color", bg_hex)
                self._bg_color_btn.set_rgba(hex_to_rgba(bg_hex, "#070708"))
                self._bg_hex_pill.set_label(bg_hex)
        finally:
            self._syncing_appearance = False

    def _on_bg_color_picked(self, hex_val: str) -> None:
        if self._syncing_appearance:
            return
        safe_hex = normalize_hex_color(hex_val, "#070708")
        self._syncing_appearance = True
        try:
            _set_str_safe("dark-bg-color", safe_hex)
            _set_str_safe("dark-theme-preset", "custom")
            self._bg_hex_pill.set_label(safe_hex)
            if "custom" in self._dark_preset_keys:
                self._dark_preset_dropdown.set_selected(self._dark_preset_keys.index("custom"))
        finally:
            self._syncing_appearance = False

    def _on_accent_preset_clicked(self, hex_val: str) -> None:
        if self._syncing_appearance:
            return
        safe_hex = normalize_hex_color(hex_val, "#e5484d")
        self._syncing_appearance = True
        try:
            _set_str_safe("accent-color", safe_hex)
            self._sync_accent_widgets(safe_hex)
        finally:
            self._syncing_appearance = False

    def _on_accent_color_picked(self, hex_val: str) -> None:
        if self._syncing_appearance:
            return
        safe_hex = normalize_hex_color(hex_val, "#e5484d")
        self._syncing_appearance = True
        try:
            _set_str_safe("accent-color", safe_hex)
            self._sync_accent_widgets(safe_hex, update_picker=False)
        finally:
            self._syncing_appearance = False

    def _on_reset_appearance_clicked(self, _btn: Gtk.Button) -> None:
        self.reset_appearance()
        if callable(self._on_toast):
            self._on_toast(_("Appearance reset to defaults"))

    def reset_appearance(self) -> None:
        """Reset all appearance keys to schema defaults and refresh the UI."""
        self._syncing_appearance = True
        try:
            reset_appearance(settings)
        finally:
            self._syncing_appearance = False
        self._sync_appearance_ui()

    def _sync_accent_widgets(self, accent_hex: str, *, update_picker: bool = True) -> None:
        safe_hex = normalize_hex_color(accent_hex, "#e5484d")
        self._accent_hex_pill.set_label(safe_hex)
        if update_picker:
            self._accent_color_btn.set_rgba(hex_to_rgba(safe_hex, "#e5484d"))
        for swatch_hex, (swatch_btn, check_img) in self._accent_swatches.items():
            active = swatch_hex == safe_hex
            check_img.set_visible(active)
            if active:
                swatch_btn.add_css_class("krypton-swatch-active")
            else:
                swatch_btn.remove_css_class("krypton-swatch-active")

    def _on_appearance_setting_changed(self) -> None:
        if self._syncing_appearance:
            return
        self._sync_appearance_ui()

    def _sync_appearance_ui(self) -> None:
        if self._syncing_appearance or not hasattr(self, "_theme_btns"):
            return
        self._syncing_appearance = True
        try:
            theme_id = self._normalized_theme()
            for key, btn in self._theme_btns.items():
                want = key == theme_id
                if bool(btn.get_active()) != want:
                    btn.set_active(want)
            self._theme_mode_badge.set_label(self._theme_label(theme_id))

            contrast_id = self._normalized_contrast()
            for key, btn in self._contrast_btns.items():
                want = key == contrast_id
                if bool(btn.get_active()) != want:
                    btn.set_active(want)

            font_val = _get_str_safe("ui-font", "system").strip().lower()
            font_idx = 0
            for i, (choice_val, _lbl) in enumerate(FONT_CHOICES):
                if choice_val.lower() == font_val:
                    font_idx = i
                    break
            if int(self._font_dropdown.get_selected()) != font_idx:
                self._font_dropdown.set_selected(font_idx)

            raw_size = _get_int_safe("ui-font-size", 15)
            eff_size = raw_size if raw_size > 0 else 15
            size_idx = min(range(len(FONT_SIZES)), key=lambda i: abs(FONT_SIZES[i] - eff_size))
            if int(self._font_size_dropdown.get_selected()) != size_idx:
                self._font_size_dropdown.set_selected(size_idx)

            pill_active = _get_bool_safe("player-pill-controls", True)
            if bool(self._pill_controls_row.get_active()) != pill_active:
                self._pill_controls_row.set_active(pill_active)

            preset_id = self._normalized_dark_preset()
            preset_idx = (
                self._dark_preset_keys.index(preset_id)
                if preset_id in self._dark_preset_keys
                else 0
            )
            if int(self._dark_preset_dropdown.get_selected()) != preset_idx:
                self._dark_preset_dropdown.set_selected(preset_idx)

            bg_hex = self._effective_dark_bg_hex()
            self._bg_color_btn.set_rgba(hex_to_rgba(bg_hex, "#070708"))
            self._bg_hex_pill.set_label(bg_hex)

            accent_hex = normalize_hex_color(_get_str_safe("accent-color", "#e5484d"), "#e5484d")
            self._sync_accent_widgets(accent_hex)
        finally:
            self._syncing_appearance = False

    def _on_scan_all_toggled(self, row: Adw.SwitchRow, _pspec) -> None:
        active = bool(row.get_active())
        if settings.get_boolean("scan-music-folders") != active:
            settings.set_boolean("scan-music-folders", active)
        self._on_libraries_changed()

    def _on_scan_music_changed(self, *_args) -> None:
        val = settings.get_boolean("scan-music-folders")
        if bool(self._scan_all_row.get_active()) != val:
            self._scan_all_row.set_active(val)

    def _set_startup_page(self, page_id: str) -> None:
        settings.set_string("startup-page", page_id)
        for key, card in self._startup_cards.items():
            if key == page_id:
                card.add_css_class("krypton-layout-card-active")
            else:
                card.remove_css_class("krypton-layout-card-active")

    def _sync_tg_row(self) -> None:
        secrets = load_auth_secrets()
        if secrets.get("telegram_token"):
            uname = settings.get_string("telegram-username")
            fname = settings.get_string("telegram-first-name")
            who = f"@{uname}" if uname else (fname or _("Linked"))
            self._tg_row.set_subtitle(_("Connected: ") + who)
            self._tg_clear_btn.set_visible(True)
            raw_photo = get_setting_str_safe("telegram-profile-photo").strip()
            self._tg_avatar_icon.set_from_icon_name("krypton-telegram-symbolic")
            if raw_photo:
                if raw_photo != self._tg_avatar_src or self._tg_avatar_pic.get_paintable() is None:
                    self._tg_avatar_src = raw_photo
                    self._tg_avatar_gen += 1
                    gen = self._tg_avatar_gen
                    self._tg_avatar_pic.set_paintable(None)
                    self._tg_avatar_pic.set_visible(False)
                    self._tg_avatar_icon.set_visible(True)
                    load_image_source_async(
                        raw_photo,
                        self._tg_avatar_pic,
                        self._tg_avatar_icon,
                        72,
                        lambda: gen == self._tg_avatar_gen,
                    )
            else:
                self._tg_avatar_gen += 1
                self._tg_avatar_src = ""
                self._tg_avatar_pic.set_paintable(None)
                self._tg_avatar_pic.set_visible(False)
                self._tg_avatar_icon.set_visible(True)
        else:
            self._tg_avatar_gen += 1
            self._tg_avatar_src = ""
            self._tg_avatar_pic.set_paintable(None)
            self._tg_avatar_pic.set_visible(False)
            self._tg_avatar_icon.set_from_icon_name("krypton-person-symbolic")
            self._tg_avatar_icon.set_visible(True)
            self._tg_row.set_subtitle(_("Not signed in (connect inside Telegram tab)"))
            self._tg_clear_btn.set_visible(False)

    def sync_state(self) -> None:
        curr_startup = settings.get_string("startup-page") or "home"
        for key, card in self._startup_cards.items():
            if key == curr_startup:
                card.add_css_class("krypton-layout-card-active")
            else:
                card.remove_css_class("krypton-layout-card-active")
        self._refresh_folder_list("library-folders", self._video_expander)
        self._refresh_folder_list("music-folders", self._music_expander)
        self._sync_tg_row()
        self._sync_appearance_ui()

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

    def _on_tg_disconnect(self, _btn) -> None:
        clear_telegram_token()
        try:
            from .telegram_mtproto import get_mtproto_proxy

            get_mtproto_proxy().reset()
        except Exception:
            pass
        settings.set_string("telegram-username", "")
        settings.set_string("telegram-first-name", "")
        if has_setting_key("telegram-profile-photo"):
            settings.set_string("telegram-profile-photo", "")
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
