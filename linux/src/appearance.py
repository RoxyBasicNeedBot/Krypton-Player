# appearance.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.
#
# SPDX-License-Identifier: GPL-3.0-or-later

"""Appearance theme, contrast, font, preset, and live CSS manager."""

import logging
import re
import weakref
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, Gdk, Gio, Gtk

logger = logging.getLogger(__name__)

DARK_THEME_PRESETS: dict[str, dict[str, str]] = {
    "default": {
        "label": _("Default Dark"),
        "bg": "#070708",
        "surface": "#111116",
        "card": "#18181f",
    },
    "oled": {
        "label": _("OLED Pitch Black"),
        "bg": "#000000",
        "surface": "#060608",
        "card": "#101014",
    },
    "obsidian": {
        "label": _("Netflix Obsidian"),
        "bg": "#0a0a0d",
        "surface": "#141418",
        "card": "#1c1c22",
    },
    "midnight": {
        "label": _("Midnight Indigo"),
        "bg": "#0b0f1a",
        "surface": "#111827",
        "card": "#1b2336",
    },
    "graphite": {
        "label": _("Graphite Slate"),
        "bg": "#12141a",
        "surface": "#1a1d26",
        "card": "#232734",
    },
    "custom": {
        "label": _("Custom"),
        "bg": "#070708",
        "surface": "#111116",
        "card": "#18181f",
    },
}

ACCENT_PRESETS: list[tuple[str, str]] = [
    ("Crimson", "#e5484d"),
    ("Electric Blue", "#3584e4"),
    ("Netflix Red", "#e50914"),
    ("Royal Violet", "#8e54e9"),
    ("Emerald", "#2ec27e"),
    ("Monochrome", "#f4f4f6"),
]

FONT_CHOICES: list[tuple[str, str]] = [
    ("system", "System Default"),
    ("Sans", "Sans"),
    ("Inter", "Inter"),
    ("Cantarell", "Cantarell"),
    ("Ubuntu Sans", "Ubuntu Sans"),
    ("Noto Sans", "Noto Sans"),
    ("Serif", "Serif"),
    ("Monospace", "Monospace"),
]

FONT_SIZES: list[int] = [13, 14, 15, 16, 18]

APPEARANCE_SETTING_KEYS: tuple[str, ...] = (
    "ui-theme",
    "ui-contrast",
    "ui-font",
    "ui-font-size",
    "dark-theme-preset",
    "dark-bg-color",
    "accent-color",
    "player-pill-controls",
)

_HEX_COLOR_RE = re.compile(r"^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")

_appearance_provider: Gtk.CssProvider | None = None
_registered_display: Gdk.Display | None = None
_connected_settings_ids: set[int] = set()
_connected_app_ids: set[int] = set()
_style_manager_handler_id: int = 0
_active_settings = None
_active_get_windows_fn: Callable | None = None
_applying_guard: bool = False


def normalize_hex_color(raw: str, fallback: str = "#070708") -> str:
    """Validate and normalize `#RGB` or `#RRGGBB` into lowercase `#rrggbb`."""
    safe_fb = "#070708"
    if isinstance(fallback, str):
        fb_match = _HEX_COLOR_RE.match(fallback.strip())
        if fb_match:
            fb_hex = fb_match.group(1).lower()
            if len(fb_hex) == 3:
                fb_hex = "".join(ch * 2 for ch in fb_hex)
            safe_fb = f"#{fb_hex}"

    if not isinstance(raw, str):
        return safe_fb
    match = _HEX_COLOR_RE.match(raw.strip())
    if not match:
        return safe_fb
    hex_digits = match.group(1).lower()
    if len(hex_digits) == 3:
        hex_digits = "".join(ch * 2 for ch in hex_digits)
    return f"#{hex_digits}"


def rgba_to_hex(rgba: Gdk.RGBA) -> str:
    """Convert a Gdk.RGBA instance into a normalized `#rrggbb` hex string."""
    if rgba is None:
        return "#070708"
    r = round(max(0.0, min(1.0, float(rgba.red))) * 255)
    g = round(max(0.0, min(1.0, float(rgba.green))) * 255)
    b = round(max(0.0, min(1.0, float(rgba.blue))) * 255)
    return f"#{r:02x}{g:02x}{b:02x}"


def hex_to_rgba(raw: str, fallback: str = "#070708") -> Gdk.RGBA:
    """Parse a hex color safely into a Gdk.RGBA instance."""
    norm = normalize_hex_color(raw, fallback)
    rgba = Gdk.RGBA()
    if not rgba.parse(norm):
        rgba.parse(normalize_hex_color(fallback, "#070708"))
    return rgba


def _has_setting_key(settings_obj, key: str) -> bool:
    """Safely check if a GSettings schema defines `key` without crashing on stale schemas."""
    if settings_obj is None:
        return False
    try:
        get_prop = getattr(settings_obj, "get_property", None)
        if callable(get_prop):
            schema = get_prop("settings-schema")
            if schema is not None:
                return bool(schema.has_key(key))
    except Exception:
        pass
    return not isinstance(settings_obj, Gio.Settings)


def _get_str_safe(settings_obj, key: str, default: str = "") -> str:
    if not _has_setting_key(settings_obj, key):
        return default
    try:
        val = settings_obj.get_string(key)
        return str(val) if val is not None else default
    except Exception:
        return default


def _get_int_safe(settings_obj, key: str, default: int = 15) -> int:
    if not _has_setting_key(settings_obj, key):
        return default
    try:
        return int(settings_obj.get_int(key))
    except Exception:
        return default


def _get_bool_safe(settings_obj, key: str, default: bool = False) -> bool:
    if not _has_setting_key(settings_obj, key):
        return default
    try:
        return bool(settings_obj.get_boolean(key))
    except Exception:
        return default


def _hex_to_rgb(hex_color: str) -> tuple[int, int, int]:
    norm = normalize_hex_color(hex_color, "#070708")
    return (
        int(norm[1:3], 16),
        int(norm[3:5], 16),
        int(norm[5:7], 16),
    )


def _mix_hex(hex_a: str, hex_b: str, weight_b: float) -> str:
    t = max(0.0, min(1.0, float(weight_b)))
    ra, ga, ba = _hex_to_rgb(hex_a)
    rb, gb, bb = _hex_to_rgb(hex_b)
    r = round(ra + (rb - ra) * t)
    g = round(ga + (gb - ga) * t)
    b = round(ba + (bb - ba) * t)
    return f"#{r:02x}{g:02x}{b:02x}"


def _hex_rgba(hex_color: str, alpha: float) -> str:
    r, g, b = _hex_to_rgb(hex_color)
    a = max(0.0, min(1.0, float(alpha)))
    return f"rgba({r}, {g}, {b}, {a:.3f})"


def _relative_luminance(hex_color: str) -> float:
    def _linear(ch: int) -> float:
        srgb = ch / 255.0
        return srgb / 12.92 if srgb <= 0.03928 else ((srgb + 0.055) / 1.055) ** 2.4

    r, g, b = _hex_to_rgb(hex_color)
    return 0.2126 * _linear(r) + 0.7152 * _linear(g) + 0.0722 * _linear(b)


def _contrast_fg_for_hex(hex_color: str) -> str:
    return "#09090b" if _relative_luminance(hex_color) > 0.38 else "#ffffff"


def _sanitize_font_family(raw: str) -> str:
    cleaned = re.sub(r"[^A-Za-z0-9 -]", "", str(raw or ""))
    cleaned = re.sub(r"\s+", " ", cleaned).strip()
    if not cleaned or cleaned.lower() == "system":
        return ""
    return cleaned


def resolve_effective_dark(settings, style_manager=None) -> bool:
    """Resolve whether the UI should currently render in dark mode."""
    ui_theme = _get_str_safe(settings, "ui-theme", "dark").strip().lower()
    if ui_theme == "dark":
        return True
    if ui_theme == "light":
        return False
    if ui_theme == "system":
        mgr = style_manager if style_manager is not None else Adw.StyleManager.get_default()
        if mgr is not None:
            return bool(mgr.get_dark())
    return True


def _resolve_dark_palette(settings, strong: bool) -> dict[str, str]:
    preset_id = _get_str_safe(settings, "dark-theme-preset", "default").strip().lower()
    if preset_id not in DARK_THEME_PRESETS:
        preset_id = "default"

    if preset_id == "custom":
        bg = normalize_hex_color(_get_str_safe(settings, "dark-bg-color", "#070708"), "#070708")
        if _relative_luminance(bg) > 0.45:
            surface = _mix_hex(bg, "#000000", 0.05)
            card = _mix_hex(bg, "#000000", 0.095)
        else:
            surface = _mix_hex(bg, "#ffffff", 0.045)
            card = _mix_hex(bg, "#ffffff", 0.085)
    else:
        preset = DARK_THEME_PRESETS[preset_id]
        bg = normalize_hex_color(preset["bg"], "#070708")
        surface = normalize_hex_color(preset["surface"], "#111116")
        card = normalize_hex_color(preset["card"], "#18181f")

    if strong:
        card = _mix_hex(card, "#ffffff", 0.035)

    return {
        "bg": bg,
        "surface": surface,
        "card": card,
        "card_hover": _mix_hex(card, "#ffffff", 0.075 if strong else 0.055),
        "border_subtle": "rgba(255, 255, 255, 0.24)" if strong else "rgba(255, 255, 255, 0.085)",
        "border_card": "rgba(255, 255, 255, 0.28)" if strong else "rgba(255, 255, 255, 0.095)",
        "border_hover": "rgba(255, 255, 255, 0.48)" if strong else "rgba(255, 255, 255, 0.18)",
        "border_width": "1.5px" if strong else "1px",
        "text_primary": "#ffffff" if strong else "#f4f4f6",
        "text_secondary": "rgba(244, 244, 246, 0.86)" if strong else "rgba(229, 229, 229, 0.58)",
        "text_muted": "rgba(244, 244, 246, 0.72)" if strong else "rgba(229, 229, 229, 0.42)",
        "popover_bg": _hex_rgba(_mix_hex(surface, "#ffffff", 0.04), 0.98),
        "pill_bg": "rgba(255, 255, 255, 0.13)" if strong else "rgba(255, 255, 255, 0.085)",
        "pill_hover": "rgba(255, 255, 255, 0.22)" if strong else "rgba(255, 255, 255, 0.16)",
        "trough_bg": "rgba(255, 255, 255, 0.28)" if strong else "rgba(255, 255, 255, 0.18)",
        "mini_bg": _hex_rgba(_mix_hex(surface, "#ffffff", 0.04), 0.95),
        "mini_shadow": "0 12px 32px rgba(0, 0, 0, 0.62)",
        "keycap_bg": _mix_hex(card, "#ffffff", 0.08),
    }


def _resolve_light_palette(strong: bool) -> dict[str, str]:
    bg = "#e8ebf0" if strong else "#eef0f4"
    surface = "#ffffff"
    card = "#f8f9fc" if strong else "#f5f6f9"
    return {
        "bg": bg,
        "surface": surface,
        "card": card,
        "card_hover": "#e4e7ee" if strong else "#ebedf2",
        "border_subtle": "rgba(17, 24, 39, 0.26)" if strong else "rgba(17, 24, 39, 0.10)",
        "border_card": "rgba(17, 24, 39, 0.30)" if strong else "rgba(17, 24, 39, 0.12)",
        "border_hover": "rgba(17, 24, 39, 0.48)" if strong else "rgba(17, 24, 39, 0.24)",
        "border_width": "1.5px" if strong else "1px",
        "text_primary": "#09090b" if strong else "#111827",
        "text_secondary": "rgba(9, 9, 11, 0.84)" if strong else "rgba(17, 24, 39, 0.66)",
        "text_muted": "rgba(9, 9, 11, 0.72)" if strong else "rgba(17, 24, 39, 0.52)",
        "popover_bg": "rgba(255, 255, 255, 0.98)",
        "pill_bg": "rgba(17, 24, 39, 0.10)" if strong else "rgba(17, 24, 39, 0.065)",
        "pill_hover": "rgba(17, 24, 39, 0.17)" if strong else "rgba(17, 24, 39, 0.12)",
        "trough_bg": "rgba(17, 24, 39, 0.28)" if strong else "rgba(17, 24, 39, 0.18)",
        "mini_bg": "rgba(255, 255, 255, 0.95)",
        "mini_shadow": "0 10px 28px rgba(15, 23, 42, 0.16)",
        "keycap_bg": "#ffffff",
    }


def _build_font_css(safe_font: str, font_size: int) -> str:
    parts: list[str] = []
    if safe_font:
        lower = safe_font.lower()
        if lower == "monospace":
            generic = "monospace"
        elif lower == "serif":
            generic = "serif"
        else:
            generic = "sans-serif"
        parts.append(
            f""".start-page,
.krypton-hub-page,
preferencespage,
dialog:not(.shortcuts) {{
  font-family: "{safe_font}", {generic};
}}"""
        )

    scale = font_size / 15.0
    if font_size != 15:
        parts.append(
            f""".start-page label:not(.krypton-page-title):not(.krypton-hero-title):not(.krypton-shelf-title):not(.krypton-nav-section-lbl):not(.krypton-mini-time):not(.krypton-top-pill):not(.krypton-dur-pill):not(.krypton-score-badge):not(.krypton-kind-badge):not(.title-1):not(.title-2):not(.title-3):not(.title-4):not(.caption) {{
  font-size: {font_size}px;
}}
.start-page .title-1 {{ font-size: {round(26.0 * scale, 1)}px; }}
.start-page .title-2 {{ font-size: {round(21.0 * scale, 1)}px; }}
.start-page .title-3 {{ font-size: {round(18.0 * scale, 1)}px; }}
.start-page .title-4 {{ font-size: {round(15.0 * scale, 1)}px; }}
.start-page .caption {{ font-size: {round(11.5 * scale, 1)}px; }}"""
        )

    parts.append(
        f""".start-page .krypton-page-title {{ font-size: {round(25.0 * scale, 1)}px; }}
.start-page .krypton-page-subtitle {{ font-size: {round(13.0 * scale, 1)}px; }}
.start-page .krypton-nav-label {{ font-size: {round(13.5 * scale, 1)}px; }}
.start-page .krypton-nav-section-lbl {{ font-size: {round(10.5 * scale, 1)}px; }}
.start-page .krypton-shelf-title {{ font-size: {round(17.0 * scale, 1)}px; }}
.start-page .krypton-sb-title {{ font-size: {round(13.0 * scale, 1)}px; }}
.start-page .krypton-sb-sub {{ font-size: {round(11.5 * scale, 1)}px; }}
.start-page .krypton-layout-card-title {{ font-size: {round(14.0 * scale, 1)}px; }}
.start-page .krypton-layout-card-sub {{ font-size: {round(12.0 * scale, 1)}px; }}
.start-page .krypton-subnav-tab {{ font-size: {round(13.0 * scale, 1)}px; }}
.start-page .krypton-mini-time {{ font-size: {round(11.0 * scale, 1)}px; }}"""
    )
    return "\n".join(parts)


def build_appearance_css(settings, effective_dark: bool | None = None) -> str:
    """Build validated GTK4 CSS matching the active theme, contrast, font, and accent settings."""
    is_dark = resolve_effective_dark(settings) if effective_dark is None else bool(effective_dark)
    is_strong = _get_str_safe(settings, "ui-contrast", "default").strip().lower() == "strong"
    pill_controls = _get_bool_safe(settings, "player-pill-controls", True)

    accent_hex = normalize_hex_color(_get_str_safe(settings, "accent-color", "#e5484d"), "#e5484d")
    if not is_dark and _relative_luminance(accent_hex) > 0.72:
        effective_accent = "#1b1d24"
    else:
        effective_accent = accent_hex
    effective_accent_fg = _contrast_fg_for_hex(effective_accent)
    accent_hover = _mix_hex(effective_accent, effective_accent_fg, 0.12)
    accent_soft_bg = _hex_rgba(effective_accent, 0.20 if is_strong else 0.14)
    accent_soft_hover = _hex_rgba(effective_accent, 0.26 if is_strong else 0.20)
    accent_soft_border = _hex_rgba(effective_accent, 0.72 if is_strong else 0.45)

    pal = _resolve_dark_palette(settings, is_strong) if is_dark else _resolve_light_palette(is_strong)
    bw = pal["border_width"]

    safe_font = _sanitize_font_family(_get_str_safe(settings, "ui-font", "system"))
    raw_size = _get_int_safe(settings, "ui-font-size", 15)
    font_size = max(11, min(22, raw_size)) if raw_size > 0 else 15

    sections: list[str] = [
        f"""window {{
  --krypton-grey: {pal["text_primary"]};
  --window-bg-color: {pal["bg"]};
  --window-fg-color: {pal["text_primary"]};
  --headerbar-bg-color: {pal["bg"]};
  --dialog-bg-color: {pal["surface"]};
  --card-bg-color: {pal["card"]};
  --card-fg-color: {pal["text_primary"]};
  --popover-bg-color: {pal["popover_bg"]};
  --popover-fg-color: {pal["text_primary"]};
  --krypton-accent: {accent_hex};
  --accent-color: {effective_accent};
  --accent-bg-color: {effective_accent};
  --accent-fg-color: {effective_accent_fg};
}}
dialog:not(#playlist),
#playlist headerbar,
#playlist searchbar,
krypton-list-view,
preferencespage {{
  --accent-color: {effective_accent};
  --accent-bg-color: {effective_accent};
}}
*:focus-visible {{
  outline-color: {effective_accent};
}}
.start-page {{
  background: {pal["bg"]};
  background-color: {pal["bg"]};
  color: {pal["text_primary"]};
}}
.krypton-shell-root,
.krypton-outer-headerbar,
.krypton-sidebar {{
  background-color: {pal["bg"]};
  color: {pal["text_primary"]};
}}
.krypton-sidebar-brand {{
  color: {pal["text_primary"]};
}}
.krypton-sidebar-search {{
  background-color: {pal["pill_bg"]};
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
}}
.krypton-sidebar-search:focus-within {{
  background-color: {pal["card"]};
  border-color: {effective_accent};
}}
.krypton-content-surface {{
  background-color: {pal["surface"]};
  border-left: {bw} solid {pal["border_subtle"]};
  border-top: {bw} solid {pal["border_subtle"]};
}}
.krypton-explore-artist,
.krypton-explore-detail {{
  background-color: {pal["surface"]};
  color: {pal["text_primary"]};
}}
.krypton-page-title {{
  color: {pal["text_primary"]};
}}
.krypton-page-subtitle {{
  color: {pal["text_secondary"]};
}}
.krypton-nav-section-lbl {{
  color: {pal["text_muted"]};
}}
.krypton-nav-list row:not(.krypton-nav-section-row):hover {{
  background-color: {pal["pill_bg"]};
}}
.krypton-nav-icon {{
  color: {pal["text_secondary"]};
}}
.krypton-nav-label {{
  color: {pal["text_secondary"]};
}}
.krypton-nav-row-active {{
  background-color: {accent_soft_bg};
  border-color: {accent_soft_border};
}}
.krypton-nav-row-active:hover {{
  background-color: {accent_soft_hover};
}}
.krypton-nav-row-active .krypton-nav-indicator {{
  background-color: {effective_accent};
}}
.krypton-nav-row-active .krypton-nav-icon {{
  color: {effective_accent};
}}
.krypton-nav-row-active .krypton-nav-label {{
  color: {pal["text_primary"]};
  font-weight: 600;
}}
.krypton-auth-card,
.krypton-layout-card,
.krypton-empty-panel,
.krypton-tmdb-meta-card,
.krypton-tg-row,
row.krypton-tg-row,
.krypton-shortcut-row {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
}}
.krypton-layout-card:hover,
.krypton-tg-row:hover,
row.krypton-tg-row:hover,
.krypton-shortcut-row:hover {{
  background-color: {pal["card_hover"]};
  border-color: {pal["border_hover"]};
}}
.krypton-layout-card-active {{
  background-color: {accent_soft_bg};
  border-color: {effective_accent};
}}
.krypton-layout-card-active:hover {{
  background-color: {accent_soft_hover};
  border-color: {effective_accent};
}}
.krypton-layout-card-icon {{
  color: {pal["text_secondary"]};
}}
.krypton-layout-card-active .krypton-layout-card-icon {{
  color: {effective_accent};
}}
.krypton-layout-card-title {{
  color: {pal["text_primary"]};
}}
.krypton-layout-card-sub {{
  color: {pal["text_secondary"]};
}}
.krypton-sb-frame,
.krypton-sb-placeholder {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
}}
.krypton-sb-card:hover {{
  background-color: {pal["pill_bg"]};
  border-color: {pal["border_card"]};
}}
.krypton-sb-title {{
  color: {pal["text_primary"]};
}}
.krypton-sb-sub {{
  color: {pal["text_secondary"]};
}}
.krypton-segmented-box {{
  background-color: {pal["pill_bg"]};
  border: {bw} solid {pal["border_card"]};
}}
.krypton-subnav-tab {{
  color: {pal["text_secondary"]};
}}
.krypton-subnav-tab:hover {{
  color: {pal["text_primary"]};
  background-color: {pal["pill_hover"]};
}}
.krypton-subnav-tab:checked,
.start-page button.toggle.pill:checked {{
  background-color: {effective_accent};
  border-color: {effective_accent};
  color: {effective_accent_fg};
}}
.krypton-subnav-tab:checked:hover,
.start-page button.toggle.pill:checked:hover {{
  background-color: {accent_hover};
  border-color: {accent_hover};
}}
.krypton-keycap-pill {{
  background-color: {pal["keycap_bg"]};
  border: {bw} solid {pal["border_hover"]};
  color: {pal["text_primary"]};
  border-radius: 8px;
  padding: 2px 8px;
}}
.krypton-shortcut-icon-circle {{
  background-color: {accent_soft_bg};
  border: 1px solid {accent_soft_border};
  color: {effective_accent};
  border-radius: 999px;
}}
.start-page switch:checked,
preferencespage switch:checked,
switch:checked {{
  background-color: {effective_accent};
}}
.start-page switch:checked > slider,
preferencespage switch:checked > slider,
switch:checked > slider {{
  background-color: {effective_accent_fg};
}}
.krypton-mini-card {{
  background-color: {pal["mini_bg"]};
  border: {bw} solid {pal["border_card"]};
  box-shadow: {pal["mini_shadow"]};
  color: {pal["text_primary"]};
}}
.krypton-mini-thumb-wrap {{
  background-color: {pal["pill_bg"]};
  border: {bw} solid {pal["border_card"]};
}}
.krypton-mini-time {{
  color: {pal["text_secondary"]};
}}
.krypton-mini-scale trough {{
  background-color: {pal["trough_bg"]};
}}
.krypton-mini-scale highlight {{
  background-color: {effective_accent};
}}
.krypton-mini-progress-bar trough,
progressbar.krypton-mini-progress-bar > trough {{
  background-color: {pal["trough_bg"]};
}}
.krypton-mini-progress-bar progress,
progressbar.krypton-mini-progress-bar > trough > progress {{
  background-image: none;
  background-color: {effective_accent};
}}
.krypton-settings-page list.boxed-list {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
}}
.krypton-song-list row {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
}}
.krypton-song-list row:hover {{
  background-color: {pal["card_hover"]};
  border-color: {pal["border_hover"]};
}}
.krypton-song-list row.krypton-queue-active {{
  background-color: {accent_soft_bg};
  border-color: {accent_soft_border};
  box-shadow: inset 3px 0 0 {effective_accent};
}}
.start-page krypton-list-view row > box {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
}}
.start-page krypton-list-view row > box:hover {{
  background-color: {pal["card_hover"]};
  border-color: {pal["border_hover"]};
}}
.start-page button.krypton-pill-btn,
.start-page menubutton.krypton-pill-dropdown > button,
.start-page button.krypton-icon-pill,
.start-page menubutton.krypton-icon-pill > button,
.start-page button.pill:not(.suggested-action):not(.destructive-action):not(.flat):not(.krypton-mini-play-btn):not(.krypton-card-play),
.start-page button.circular:not(.suggested-action):not(.destructive-action):not(.flat):not(.krypton-mini-play-btn):not(.krypton-card-play) {{
  background-color: {pal["pill_bg"]};
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
}}
.start-page button.krypton-pill-btn:hover,
.start-page menubutton.krypton-pill-dropdown > button:hover,
.start-page button.krypton-icon-pill:hover,
.start-page menubutton.krypton-icon-pill > button:hover,
.start-page button.pill:not(.suggested-action):not(.destructive-action):not(.flat):not(.krypton-mini-play-btn):not(.krypton-card-play):hover,
.start-page button.circular:not(.suggested-action):not(.destructive-action):not(.flat):not(.krypton-mini-play-btn):not(.krypton-card-play):hover {{
  background-color: {pal["pill_hover"]};
  border-color: {pal["border_hover"]};
}}
.start-page button.krypton-ghost-btn,
.start-page button.flat,
.start-page menubutton.flat > button {{
  color: {pal["text_secondary"]};
}}
.start-page button.krypton-ghost-btn:hover,
.start-page button.flat:hover,
.start-page menubutton.flat > button:hover {{
  background-color: {pal["pill_hover"]};
  color: {pal["text_primary"]};
}}
.start-page button.suggested-action {{
  background: {effective_accent};
  background-color: {effective_accent};
  color: {effective_accent_fg};
}}
.start-page button.suggested-action:hover {{
  background: {accent_hover};
  background-color: {accent_hover};
  color: {effective_accent_fg};
}}
popover:not(.chapter-popover) > contents,
popover > arrow {{
  border: {bw} solid {pal["border_card"]};
  background: {pal["popover_bg"]};
  color: {pal["text_primary"]};
}}"""
    ]

    if is_dark:
        sections.append(
            f""".krypton-onboarding {{
  background: radial-gradient(circle at top, {pal["surface"]} 0%, {pal["bg"]} 72%);
}}
.krypton-onboard-card {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
}}
.krypton-hero-detail-scrim {{
  background-image:
    linear-gradient(90deg, rgba(10, 10, 13, 0.92) 0%, rgba(10, 10, 13, 0.55) 50%, rgba(10, 10, 13, 0.16) 100%),
    linear-gradient(180deg, rgba(10, 10, 13, 0.25) 0%, rgba(10, 10, 13, 0.15) 40%, {pal["surface"]} 100%);
}}"""
        )
    else:
        sections.append(
            f""".start-page statuspage,
statuspage,
.krypton-empty-status {{
  color: {pal["text_primary"]};
}}
.start-page statuspage .description,
statuspage .description,
.krypton-empty-status .description,
.start-page .dim-label {{
  color: {pal["text_secondary"]};
}}
.start-page label.link,
.start-page button.link,
.start-page button.link label {{
  color: {effective_accent};
  --accent-color: {effective_accent};
}}
.krypton-sidebar-profile {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
}}
.krypton-sidebar-profile:hover {{
  background-color: {pal["card_hover"]};
  border-color: {pal["border_hover"]};
}}
.krypton-sidebar-profile-title {{
  color: {pal["text_primary"]};
}}
.krypton-sidebar-profile-sub {{
  color: {pal["text_secondary"]};
}}
.krypton-header-avatar:not(menubutton),
.krypton-outer-headerbar button.krypton-header-avatar,
.krypton-outer-headerbar menubutton.krypton-header-avatar > button,
.start-page button.krypton-header-avatar {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
}}
.krypton-header-avatar:not(menubutton):hover,
.krypton-outer-headerbar button.krypton-header-avatar:hover,
.krypton-outer-headerbar menubutton.krypton-header-avatar > button:hover,
.start-page button.krypton-header-avatar:hover {{
  background-color: {pal["card_hover"]};
  border-color: {pal["border_hover"]};
}}
.krypton-avatar-circle,
.krypton-header-avatar-frame {{
  background-color: {pal["pill_bg"]};
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
}}
.krypton-breadcrumb-btn {{
  color: {pal["text_secondary"]};
}}
.krypton-breadcrumb-btn:hover {{
  background-color: {pal["pill_hover"]};
  color: {pal["text_primary"]};
}}
.krypton-mini-play-btn,
.start-page button.krypton-mini-play-btn {{
  background-color: {pal["text_primary"]};
  color: #ffffff;
}}
.krypton-mini-play-btn:hover,
.start-page button.krypton-mini-play-btn:hover {{
  background-color: #27272a;
  color: #ffffff;
}}
.krypton-mini-scale slider,
.krypton-mini-scale > trough > slider {{
  background-color: #ffffff;
  border: 1px solid rgba(17, 24, 39, 0.28);
}}
.krypton-shelf-title {{
  color: {pal["text_primary"]};
}}
.krypton-netflix-card,
.krypton-actor-card {{
  background-color: {pal["card"]};
  border: {bw} solid {pal["border_card"]};
}}
.krypton-netflix-card:hover,
flowboxchild:hover .krypton-netflix-card,
.krypton-actor-card:hover,
flowboxchild:hover .krypton-actor-card {{
  background-color: {pal["card_hover"]};
  border-color: {pal["border_hover"]};
}}
.krypton-poster-well,
.krypton-thumb-box {{
  background-color: {pal["pill_bg"]};
  border: {bw} solid {pal["border_card"]};
}}
.krypton-tg-continue-card,
.krypton-tg-chip,
.krypton-chip,
.krypton-tmdb-chip {{
  background-color: {pal["pill_bg"]};
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
}}
.krypton-tg-continue-card:hover {{
  background-color: {pal["pill_hover"]};
  border-color: {pal["border_hover"]};
}}
.krypton-onboarding {{
  background: radial-gradient(circle at top, #ffffff 0%, {pal["bg"]} 72%);
  color: {pal["text_primary"]};
}}
.krypton-onboard-card {{
  background-color: #ffffff;
  border: {bw} solid {pal["border_card"]};
  color: {pal["text_primary"]};
  box-shadow: 0 16px 40px rgba(15, 23, 42, 0.14);
}}
.krypton-onboard-dot {{
  background-color: rgba(17, 24, 39, 0.22);
}}
.krypton-onboard-dot-active {{
  background-color: {effective_accent};
}}
scale trough {{
  background-color: {pal["trough_bg"]};
}}
scale highlight {{
  background-color: {effective_accent};
}}
scale > trough > slider {{
  background-color: #ffffff;
  border: 1px solid rgba(17, 24, 39, 0.28);
}}"""
        )

    if is_strong:
        sections.append(
            f""".krypton-sidebar-profile-sub,
.krypton-onboard-card .dim-label,
.start-page .dim-label {{
  color: {pal["text_secondary"]};
}}
.start-page switch:not(:checked),
preferencespage switch:not(:checked) {{
  border: 1px solid {pal["border_hover"]};
}}
.header-and-controls {{
  background-image: linear-gradient(
    180deg,
    rgba(0, 0, 0, 0.56) 0%,
    rgba(0, 0, 0, 0.28) 6%,
    rgba(0, 0, 0, 0) 18%,
    rgba(0, 0, 0, 0) 65%,
    rgba(0, 0, 0, 0.44) 90%,
    rgba(0, 0, 0, 0.78) 100%
  );
}}"""
        )

    # Always keep video playback OSD dark, sharp, and readable regardless of light/dark shell
    sections.append(
        f""".osd,
.osd.controls,
.osd.header-bar,
.header-and-controls .osd {{
  color: #ffffff;
}}
.osd.controls button.circular:not(.time-elapsed),
.osd.controls menubutton.circular > button,
.osd.header-bar button.circular {{
  color: #ffffff;
}}
.osd.controls .time-separator {{
  background-color: #dddddd;
}}
.osd.controls scale trough {{
  background-color: rgba(255, 255, 255, 0.30);
}}
.osd.controls scale highlight {{
  background-color: {accent_hex};
}}
.osd.controls scale > trough > slider {{
  background-color: #ffffff;
  border: none;
}}"""
    )

    if pill_controls:
        osd_toggle_bg = _hex_rgba(accent_hex, 0.28)
        sections.append(
            f""".krypton-osd-pills .osd.controls button.circular:not(.time-elapsed),
.krypton-osd-pills .osd.controls menubutton.circular > button,
.krypton-osd-pills .osd.header-bar button.circular {{
  background-color: rgba(16, 16, 20, 0.56);
  border: 1px solid rgba(255, 255, 255, 0.18);
  color: #ffffff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.35);
  transition: background-color 140ms ease, border-color 140ms ease;
}}
.krypton-osd-pills .osd.controls button.circular:not(.time-elapsed):hover,
.krypton-osd-pills .osd.controls menubutton.circular > button:hover,
.krypton-osd-pills .osd.header-bar button.circular:hover {{
  background-color: rgba(255, 255, 255, 0.22);
  border-color: rgba(255, 255, 255, 0.30);
}}
.krypton-osd-pills .osd.controls button.circular.toggle:checked {{
  background-color: {osd_toggle_bg};
  border-color: {accent_hex};
}}"""
        )

    sections.append(_build_font_css(safe_font, font_size))
    return "\n".join(sections)


def _on_css_parsing_error(provider, section, error) -> None:
    loc = section.get_start_location()
    logger.warning(
        "Appearance CSS parse error at line %d:%d: %s",
        loc.lines + 1,
        loc.line_chars + 1,
        error.message,
    )


def _ensure_provider() -> Gtk.CssProvider:
    global _appearance_provider
    if _appearance_provider is None:
        _appearance_provider = Gtk.CssProvider()
        _appearance_provider.connect("parsing-error", _on_css_parsing_error)
    return _appearance_provider


def _set_css_class(widget, class_name: str, enabled: bool) -> None:
    if widget is None:
        return
    if enabled:
        widget.add_css_class(class_name)
    else:
        widget.remove_css_class(class_name)


def _apply_window_classes(
    window,
    *,
    effective_dark: bool,
    is_strong: bool,
    pill_controls: bool,
) -> None:
    if window is None:
        return
    _set_css_class(window, "krypton-osd-pills", pill_controls)
    _set_css_class(window, "krypton-theme-light", not effective_dark)
    _set_css_class(window, "krypton-contrast-strong", is_strong)


def apply_appearance_settings(settings, window=None) -> str:
    """Apply Adw.StyleManager color scheme, display CSS provider, and window classes."""
    global _registered_display

    style_manager = Adw.StyleManager.get_default()
    ui_theme = _get_str_safe(settings, "ui-theme", "dark").strip().lower()
    if style_manager is not None:
        if ui_theme == "system":
            style_manager.set_color_scheme(Adw.ColorScheme.DEFAULT)
        elif ui_theme == "light":
            style_manager.set_color_scheme(Adw.ColorScheme.FORCE_LIGHT)
        else:
            style_manager.set_color_scheme(Adw.ColorScheme.FORCE_DARK)

    effective_dark = resolve_effective_dark(settings, style_manager=style_manager)
    is_strong = _get_str_safe(settings, "ui-contrast", "default").strip().lower() == "strong"
    pill_controls = _get_bool_safe(settings, "player-pill-controls", True)

    css = build_appearance_css(settings, effective_dark=effective_dark)
    provider = _ensure_provider()
    provider.load_from_string(css)

    display = Gdk.Display.get_default()
    if display is not None and _registered_display is not display:
        if _registered_display is not None:
            try:
                Gtk.StyleContext.remove_provider_for_display(_registered_display, provider)
            except Exception:
                pass
        Gtk.StyleContext.add_provider_for_display(
            display,
            provider,
            Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 20,
        )
        _registered_display = display

    if window is not None:
        _apply_window_classes(
            window,
            effective_dark=effective_dark,
            is_strong=is_strong,
            pill_controls=pill_controls,
        )

    return css


def _reapply_all_windows() -> None:
    global _applying_guard
    if _applying_guard or _active_settings is None:
        return
    _applying_guard = True
    try:
        windows = []
        if callable(_active_get_windows_fn):
            try:
                windows = list(_active_get_windows_fn() or [])
            except Exception:
                windows = []

        first_win = windows[0] if windows else None
        apply_appearance_settings(_active_settings, window=first_win)

        if len(windows) > 1:
            style_manager = Adw.StyleManager.get_default()
            effective_dark = resolve_effective_dark(_active_settings, style_manager=style_manager)
            is_strong = _get_str_safe(_active_settings, "ui-contrast", "default").strip().lower() == "strong"
            pill_controls = _get_bool_safe(_active_settings, "player-pill-controls", True)
            for extra_win in windows[1:]:
                _apply_window_classes(
                    extra_win,
                    effective_dark=effective_dark,
                    is_strong=is_strong,
                    pill_controls=pill_controls,
                )
    finally:
        _applying_guard = False


def _on_window_added(_app, window) -> None:
    if _active_settings is None or window is None:
        return
    style_manager = Adw.StyleManager.get_default()
    effective_dark = resolve_effective_dark(_active_settings, style_manager=style_manager)
    is_strong = _get_str_safe(_active_settings, "ui-contrast", "default").strip().lower() == "strong"
    pill_controls = _get_bool_safe(_active_settings, "player-pill-controls", True)
    _apply_window_classes(
        window,
        effective_dark=effective_dark,
        is_strong=is_strong,
        pill_controls=pill_controls,
    )


def install_appearance_manager(settings, get_windows_fn=None) -> None:
    """Connect GSettings appearance keys and Adw.StyleManager updates without duplicate handlers."""
    global _active_settings, _active_get_windows_fn, _style_manager_handler_id

    _active_settings = settings
    _active_get_windows_fn = get_windows_fn

    settings_id = id(settings)
    if settings is not None and settings_id not in _connected_settings_ids:
        connect_fn = getattr(settings, "connect", None)
        if callable(connect_fn):
            for key in APPEARANCE_SETTING_KEYS:
                if _has_setting_key(settings, key):
                    connect_fn(f"changed::{key}", lambda *_a: _reapply_all_windows())
            _connected_settings_ids.add(settings_id)
            try:
                weakref.finalize(settings, _connected_settings_ids.discard, settings_id)
            except TypeError:
                pass

    style_manager = Adw.StyleManager.get_default()
    if style_manager is not None and not _style_manager_handler_id:
        _style_manager_handler_id = style_manager.connect(
            "notify::dark",
            lambda *_a: _reapply_all_windows(),
        )

    app_obj = getattr(get_windows_fn, "__self__", None)
    if isinstance(app_obj, Gtk.Application):
        app_id = id(app_obj)
        if app_id not in _connected_app_ids:
            app_obj.connect("window-added", _on_window_added)
            _connected_app_ids.add(app_id)
            try:
                weakref.finalize(app_obj, _connected_app_ids.discard, app_id)
            except TypeError:
                pass

    _reapply_all_windows()
