# shortcuts.py
#
# Copyright 2026 Diego Povliuk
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

import json
import logging
import os
import re
from dataclasses import dataclass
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

from gi.repository import Adw, Gdk, Gio, GLib, Gtk, Pango

from .utils import CONFIG_DIR, INPUT_CONF, KEY_REMAP, parse_bindings

logger = logging.getLogger(__name__)

INTERNAL_BINDINGS = f"""\
UP               no-osd add volume 5; show-text "{_("Volume")}: ${{volume}}%" #{_("Volume Increase")}
DOWN             no-osd add volume -5; show-text "{_("Volume")}: ${{volume}}%" #{_("Volume Decrease")}
WHEEL_UP         no-osd add volume 5; show-text "{_("Volume")}: ${{volume}}%"
WHEEL_DOWN       no-osd add volume -5; show-text "{_("Volume")}: ${{volume}}%"
k                nonrepeatable cycle pause; #{_("Play/Pause")}
p                nonrepeatable cycle pause; #{_("Play/Pause")}
SPACE            nonrepeatable cycle pause; #{_("Play/Pause")}
c                nonrepeatable no-osd cycle sub-visibility; no-osd set user-data/show-icon "yes" #{_("Show/Hide Subtitles")}
z                nonrepeatable cycle sub; show-text "{_("Subtitles")}: ${{sub}}" #{_("Next Subtitle Track")}
Z                nonrepeatable cycle sub down; show-text "{_("Subtitles")}: ${{sub}}" #{_("Previous Subtitle Track")}
alt+z            nonrepeatable cycle secondary-sid; show-text "{_("Secondary Subtitles")}: ${{secondary-sid}}"; #{_("Next Secondary Subtitle Track")}
ctrl+z           nonrepeatable cycle secondary-sid down; show-text "{_("Secondary Subtitles")}: ${{secondary-sid}}"; #{_("Previous Secondary Subtitle Track")}
a                nonrepeatable cycle audio; show-text "{_("Audio")}: ${{audio}}" #{_("Next Audio Track")}
A                nonrepeatable cycle audio down; show-text "{_("Audio")}: ${{audio}}" #{_("Previous Audio Track")}
j                seek -10; show-text "🞀🞀" #{_("Seek 10s Backward")}
l                seek 10; show-text "🞂🞂" #{_("Seek 10s Forward")}
LEFT             seek -5; show-text "🞀🞀" #{_("Seek 5s Backward")}
RIGHT            seek 5; show-text "🞂🞂" #{_("Seek 5s Forward")}
F11              nonrepeatable cycle fullscreen; #{_("Fullscreen")}
f                nonrepeatable cycle fullscreen; #{_("Fullscreen")}
ESC              set fullscreen no; #{_("Exit Fullscreen")}
MBTN_LEFT_DBL    nonrepeatable cycle fullscreen
MBTN_MID         nonrepeatable cycle fullscreen
MBTN_BACK        playlist-prev; 
MBTN_FORWARD     playlist-next; 
WHEEL_LEFT       seek -5 keyframes; show-text "🞀🞀"
WHEEL_RIGHT      seek 5 keyframes; show-text "🞂🞂"
shift+WHEEL_DOWN seek -5 keyframes; show-text "🞀🞀"
shift+WHEEL_UP   seek 5 keyframes; show-text "🞂🞂"
=                add video-zoom 0.05; show-text "{_("Zoom")}: ${{video-zoom}}" #{_("Zoom In")}
+                add video-zoom 0.05; show-text "{_("Zoom")}: ${{video-zoom}}" #{_("Zoom In")}
-                add video-zoom -0.05; show-text "{_("Zoom")}: ${{video-zoom}}" #{_("Zoom Out")}
Ctrl+WHEEL_UP    script-binding positioning/cursor-centric-zoom 0.05
Ctrl+WHEEL_DOWN  script-binding positioning/cursor-centric-zoom -0.05
,                add sub-delay -0.1; show-text "{_("Subtitle Delay")}: ${{sub-delay}}" #{_("Decrease Subtitle Delay")}
.                add sub-delay +0.1; show-text "{_("Subtitle Delay")}: ${{sub-delay}}" #{_("Increase Subtitle Delay")}
PGUP             add sub-pos -1; show-text "{_("Subtitle Position")}: ${{sub-pos}}" #{_("Move Subtitles Up")}
PGDWN            add sub-pos +1; show-text "{_("Subtitle Position")}: ${{sub-pos}}" #{_("Move Subtitles Down")}
G                add sub-scale +0.05; show-text "{_("Subtitle Scale")}: ${{sub-scale}}" #{_("Increase Subtitle Scale")}
F                add sub-scale -0.05; show-text "{_("Subtitle Scale")}: ${{sub-scale}}" #{_("Decrease Subtitle Scale")}
m                nonrepeatable no-osd cycle mute; no-osd set user-data/show-icon "yes" #{_("Mute/Unmute")}
ctrl+-           add audio-delay -0.1; show-text "{_("Audio Delay")}: ${{audio-delay}}" #{_("Decrease Audio Delay")}
ctrl+=           add audio-delay 0.1; show-text "{_("Audio Delay")}: ${{audio-delay}}" #{_("Increase Audio Delay")}
ctrl++           add audio-delay 0.1; show-text "{_("Audio Delay")}: ${{audio-delay}}" #{_("Increase Audio Delay")}
ctrl+[           frame-step -1 seek; show-text "🞀🞀" #{_("Go Back One Frame")}
ctrl+]           frame-step 1 seek; show-text "🞂🞂" #{_("Advance One Frame")}
Ctrl+LEFT        nonrepeatable add chapter -1 #{_("Seek to the Previous Chapter")}
Ctrl+RIGHT       nonrepeatable add chapter 1 #{_("Seek to the Next Chapter")}
s                nonrepeatable screenshot #{_("Take Screenshot With Subtitles")}
S                nonrepeatable screenshot video #{_("Take Screenshot Without Subtitles")}
i                nonrepeatable script-binding stats/display-stats #{_("Statistics")}
I                nonrepeatable script-binding stats/display-stats-toggle #{_("Statistics Overlay")}
ctrl+l           nonrepeatable ab-loop #{_("Set/Clear A-B Loop Points")}
L                nonrepeatable cycle-values loop-file "inf" "no"; show-text "{_("Loop")}: ${{loop-file}}" #{_("Loop File")}
1                add contrast -1; show-text "{_("Contrast")}: ${{contrast}}" #{_("Decrease Contrast")}
2                add contrast 1; show-text "{_("Contrast")}: ${{contrast}}" #{_("Increase Contrast")}
3                add brightness -1; show-text "{_("Brightness")}: ${{brightness}}" #{_("Decrease Brightness")}
4                add brightness 1; show-text "{_("Brightness")}: ${{brightness}}" #{_("Increase Brightness")}
5                add gamma -1; show-text "{_("Gamma")}: ${{gamma}}" #{_("Decrease Gamma")}
6                add gamma 1; show-text "{_("Gamma")}: ${{gamma}}" #{_("Increase Gamma")}
7                add saturation -1; show-text "{_("Saturation")}: ${{saturation}}" #{_("Decrease Saturation")}
8                add saturation 1; show-text "{_("Saturation")}: ${{saturation}}" #{_("Increase Saturation")}
[                nonrepeatable multiply speed 1/1.1; show-text "{_("Speed")}: ${{speed}}x" #{_("Decrease Playback Speed")}
]                nonrepeatable multiply speed 1.1; show-text "{_("Speed")}: ${{speed}}x" #{_("Increase Playback Speed")}
BS               set speed 1.0; show-text "{_("Speed")}: ${{speed}}x" #{_("Reset Playback Speed")}
"""

MPV_TO_GTK = {v: k for k, v in KEY_REMAP.items()}

_GTK_MOD_TO_MPV = {
    "shift": "Shift",
    "control": "Ctrl",
    "ctrl": "Ctrl",
    "primary": "Ctrl",
    "alt": "Alt",
    "mod1": "Alt",
    "meta": "Meta",
    "super": "Meta",
}

_MODIFIER_KEYVALS = {
    Gdk.KEY_Shift_L,
    Gdk.KEY_Shift_R,
    Gdk.KEY_Control_L,
    Gdk.KEY_Control_R,
    Gdk.KEY_Alt_L,
    Gdk.KEY_Alt_R,
    Gdk.KEY_Meta_L,
    Gdk.KEY_Meta_R,
    Gdk.KEY_Super_L,
    Gdk.KEY_Super_R,
    Gdk.KEY_Hyper_L,
    Gdk.KEY_Hyper_R,
    Gdk.KEY_ISO_Level3_Shift,
    Gdk.KEY_Caps_Lock,
    Gdk.KEY_Shift_Lock,
    Gdk.KEY_Num_Lock,
    Gdk.KEY_Scroll_Lock,
}

_FALLBACK_SHORTCUTS_PATH = os.path.join(CONFIG_DIR, "shortcuts.json")
_MEMORY_SHORTCUTS_STORE: dict[str, str] = {}
_SHORTCUTS_CSS_LOADED = False

_SHORTCUTS_CSS = """
.krypton-shortcuts-root {
  background: transparent;
}
.krypton-shortcuts-search {
  border-radius: 999px;
  min-height: 36px;
}
.krypton-shortcuts-banner {
  border-radius: 18px;
  padding: 14px 16px;
  background-image: linear-gradient(135deg, rgba(245, 158, 11, 0.14) 0%, rgba(59, 130, 246, 0.12) 100%);
  border: 1px solid rgba(255, 255, 255, 0.12);
}
.krypton-shortcuts-banner-title {
  font-size: 13.5px;
  font-weight: 700;
  color: #f4f4f6;
}
.krypton-shortcuts-banner-sub {
  font-size: 11.5px;
  color: rgba(229, 229, 229, 0.68);
}
.krypton-shortcut-group-pill {
  border-radius: 999px;
  padding: 2px 9px;
  font-size: 11px;
  font-weight: 700;
  border: 1px solid rgba(255, 255, 255, 0.12);
}
.krypton-shortcut-row {
  border-radius: 14px;
  padding: 10px 14px;
  margin-bottom: 6px;
  background-color: rgba(255, 255, 255, 0.045);
  border: 1px solid rgba(255, 255, 255, 0.085);
  transition: background-color 150ms ease, border-color 150ms ease;
}
.krypton-shortcut-row:hover {
  background-color: rgba(255, 255, 255, 0.085);
  border-color: rgba(255, 255, 255, 0.16);
}
.krypton-shortcut-icon-circle {
  min-width: 36px;
  min-height: 36px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.14);
}
.krypton-sc-cat-accent {
  background-image: linear-gradient(135deg, rgba(245, 158, 11, 0.28) 0%, rgba(251, 191, 36, 0.16) 100%);
  border-color: rgba(251, 191, 36, 0.42);
  color: #fbbf24;
}
.krypton-sc-cat-blue {
  background-image: linear-gradient(135deg, rgba(59, 130, 246, 0.28) 0%, rgba(96, 165, 250, 0.16) 100%);
  border-color: rgba(96, 165, 250, 0.42);
  color: #60a5fa;
}
.krypton-sc-cat-violet {
  background-image: linear-gradient(135deg, rgba(168, 85, 247, 0.28) 0%, rgba(192, 132, 252, 0.16) 100%);
  border-color: rgba(192, 132, 252, 0.42);
  color: #c084fc;
}
.krypton-sc-cat-amber {
  background-image: linear-gradient(135deg, rgba(249, 115, 22, 0.28) 0%, rgba(251, 146, 60, 0.16) 100%);
  border-color: rgba(251, 146, 60, 0.42);
  color: #fb923c;
}
.krypton-sc-cat-teal {
  background-image: linear-gradient(135deg, rgba(20, 184, 166, 0.28) 0%, rgba(45, 212, 191, 0.16) 100%);
  border-color: rgba(45, 212, 191, 0.42);
  color: #2dd4bf;
}
.krypton-shortcut-title {
  font-size: 13.5px;
  font-weight: 600;
  color: #f4f4f6;
}
.krypton-shortcut-sub {
  font-size: 11.5px;
  color: rgba(229, 229, 229, 0.60);
}
.krypton-shortcut-custom-pill {
  border-radius: 999px;
  padding: 2px 8px;
  font-size: 10.5px;
  font-weight: 700;
  background-color: rgba(245, 158, 11, 0.20);
  border: 1px solid rgba(251, 191, 36, 0.38);
  color: #fcd34d;
}
.krypton-shortcuts-root button.krypton-keycap-pill,
button.krypton-keycap-pill {
  border-radius: 999px;
  min-height: 32px;
  padding: 3px 12px;
  background-color: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.18);
  box-shadow: 0 2px 0 rgba(0, 0, 0, 0.35);
  color: #f4f4f6;
  transition: background-color 140ms ease, border-color 140ms ease, transform 100ms ease;
}
.krypton-shortcuts-root button.krypton-keycap-pill:hover,
button.krypton-keycap-pill:hover {
  background-color: rgba(255, 255, 255, 0.15);
  border-color: rgba(251, 191, 36, 0.55);
}
.krypton-shortcuts-root button.krypton-keycap-pill:active,
button.krypton-keycap-pill:active {
  transform: scale(0.97);
}
.krypton-shortcuts-root button.krypton-keycap-pill-custom,
button.krypton-keycap-pill-custom {
  border-color: rgba(251, 191, 36, 0.50);
  background-color: rgba(245, 158, 11, 0.14);
}
.krypton-shortcuts-root button.krypton-icon-pill {
  min-width: 34px;
  min-height: 34px;
  padding: 0;
  border-radius: 999px;
  background-color: rgba(255, 255, 255, 0.085);
  border: 1px solid rgba(255, 255, 255, 0.12);
  color: #f4f4f6;
}
.krypton-shortcuts-root button.krypton-icon-pill:hover {
  background-color: rgba(255, 255, 255, 0.16);
  border-color: rgba(255, 255, 255, 0.22);
}
.krypton-shortcuts-root button.krypton-pill-btn {
  border-radius: 999px;
  min-height: 36px;
  padding: 4px 14px;
  background-color: rgba(255, 255, 255, 0.085);
  border: 1px solid rgba(255, 255, 255, 0.12);
  color: #f4f4f6;
  font-weight: 600;
}
.krypton-shortcuts-root button.krypton-pill-btn:hover {
  background-color: rgba(255, 255, 255, 0.16);
  border-color: rgba(255, 255, 255, 0.22);
}
.krypton-banner-chip-lbl {
  font-size: 11px;
  font-weight: 700;
  color: rgba(229, 229, 229, 0.78);
}
.krypton-capture-box {
  padding: 20px;
  border-radius: 20px;
}
.krypton-capture-key-well {
  border-radius: 16px;
  padding: 16px 22px;
  background-color: rgba(255, 255, 255, 0.06);
  border: 1px dashed rgba(251, 191, 36, 0.55);
}
.krypton-shortcuts-empty {
  padding: 28px;
  border-radius: 18px;
  background-color: rgba(255, 255, 255, 0.035);
  border: 1px solid rgba(255, 255, 255, 0.08);
}
"""


def _ensure_shortcuts_css() -> None:
    """Register rounded colorful shortcuts CSS rules once for the default display."""
    global _SHORTCUTS_CSS_LOADED
    if _SHORTCUTS_CSS_LOADED:
        return
    display = Gdk.Display.get_default()
    if display is None:
        return
    try:
        provider = Gtk.CssProvider()
        provider.load_from_string(_SHORTCUTS_CSS)
        Gtk.StyleContext.add_provider_for_display(
            display,
            provider,
            Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 1,
        )
        _SHORTCUTS_CSS_LOADED = True
    except Exception:
        logger.exception("Failed to load shortcuts CSS")


def translate_mpv_to_gtk(key):
    """Converts mpv key strings to GTK accelerator format with symbol support."""
    # Handle single uppercase chars
    if len(key) == 1 and key.isupper():
        key = f"<Shift>{key.lower()}"

    # Replace mpv modifiers with GTK format
    key = re.sub(r"ctrl\+", "<Control>", key, flags=re.IGNORECASE)
    key = re.sub(r"alt\+", "<Alt>", key, flags=re.IGNORECASE)
    key = re.sub(r"shift\+", "<Shift>", key, flags=re.IGNORECASE)
    key = re.sub(r"meta\+", "<Meta>", key, flags=re.IGNORECASE)

    parts = key.split(">")
    base_key = parts[-1]

    # Map the base key if it exists in the reversed KEY_REMAP
    if base_key.upper() in MPV_TO_GTK:
        base_key = MPV_TO_GTK[base_key.upper()]
    elif base_key in MPV_TO_GTK:
        base_key = MPV_TO_GTK[base_key]
    elif base_key.upper() == "SHARP":
        base_key = "numbersign"

    # Dynamically resolve single characters/symbols using Gdk
    elif len(base_key) == 1:
        unicode_val = ord(base_key)
        keyval = Gdk.unicode_to_keyval(unicode_val)
        name = Gdk.keyval_name(keyval)

        if name:
            # If Gdk returns a single char (like "A"), GTK accelerators need it lowercase ("a")
            # If it returns a symbol name (like "period"), use it directly
            if len(name) == 1:
                base_key = name.lower()
            else:
                base_key = name
        else:
            # Fallback if Gdk fails to find a name
            base_key = base_key.lower()

    return ">".join(parts[:-1]) + (">" if len(parts) > 1 else "") + base_key


def _normalize_accel(accel: str) -> str:
    """Validate and normalize a GTK accelerator string; returns '' when invalid."""
    raw = (accel or "").strip()
    if not raw:
        return ""
    try:
        ok, keyval, mods = Gtk.accelerator_parse(raw)
        if not ok or not keyval:
            return ""
        norm = Gtk.accelerator_name(keyval, mods) or ""
        ok2, keyval2, _ = Gtk.accelerator_parse(norm)
        return norm if (ok2 and keyval2) else ""
    except Exception:
        return ""


def gtk_accel_to_mpv(gtk_accel: str) -> str:
    """Translate a GTK accelerator string (e.g. '<Shift>n', '<Control>Right') into mpv syntax."""
    raw = (gtk_accel or "").strip()
    if not raw:
        return ""

    try:
        ok, keyval, mods = Gtk.accelerator_parse(raw)
    except Exception:
        return ""
    if not ok or not keyval:
        return ""

    mpv_mods: list[str] = []
    for token in re.findall(r"<([^>]+)>", raw):
        mapped = _GTK_MOD_TO_MPV.get(token.strip().lower())
        if mapped and mapped not in mpv_mods:
            mpv_mods.append(mapped)

    mod_checks = (
        (Gdk.ModifierType.SHIFT_MASK, "Shift"),
        (Gdk.ModifierType.CONTROL_MASK, "Ctrl"),
        (Gdk.ModifierType.ALT_MASK, "Alt"),
        (Gdk.ModifierType.META_MASK, "Meta"),
        (Gdk.ModifierType.SUPER_MASK, "Meta"),
    )
    for mask, name in mod_checks:
        if (mods & mask) and name not in mpv_mods:
            mpv_mods.append(name)

    key_name = Gdk.keyval_name(keyval) or ""
    base_mpv = KEY_REMAP.get(key_name, "")

    if not base_mpv:
        unicode_val = Gdk.keyval_to_unicode(keyval)
        if unicode_val == ord("#") or key_name == "numbersign":
            base_mpv = "SHARP"
        elif unicode_val >= 32:
            base_mpv = chr(unicode_val)
        elif key_name:
            base_mpv = key_name

    if not base_mpv:
        return ""

    return "+".join(mpv_mods + [base_mpv])


def format_accel_pretty(gtk_accel: str) -> str:
    """Format a GTK accelerator string as a human-friendly badge label (e.g. 'Shift+N')."""
    raw = (gtk_accel or "").strip()
    if not raw:
        return ""
    try:
        ok, keyval, mods = Gtk.accelerator_parse(raw)
        if ok and keyval:
            label = Gtk.accelerator_get_label(keyval, mods)
            if label:
                return label
    except Exception:
        pass
    return raw


def get_section_name(cmd):
    """Categorizes an mpv command into a section title."""
    cmd = cmd.lower()

    def is_match(keyword, cmd):
        # matches the boundary between a word char and a non-word char
        return re.search(rf"\b{re.escape(keyword)}\b", cmd)

    mapping = [
        (
            _("Display & Video"),
            [
                "video",
                "fullscreen",
                "contrast",
                "brightness",
                "gamma",
                "saturation",
                "hue",
                "panscan",
                "zoom",
                "rotate",
                "aspect",
                "vf",
            ],
        ),
        (_("Subtitles"), ["sub", "sid"]),
        (_("Audio & Volume"), ["volume", "mute", "audio", "aid", "af", "ao"]),
        (_("Navigation"), ["seek", "chapter", "playlist", "frame", "revert-seek"]),
        (_("Playback"), ["pause", "stop", "quit", "speed", "loop"]),
    ]

    if "screenshot" in cmd:
        return _("Miscellaneous")

    for section, keywords in mapping:
        if any(is_match(k, cmd) for k in keywords):
            return section

    return _("Miscellaneous")


def populate_shortcuts_dialog_mpv(dialog, mpv_bindings):
    """
    Populates an Adw.ShortcutsDialog, joining multiple keys
    if they trigger the same command.
    """
    # Key: (label, section_title), Value: List of gtk_accelerators
    grouped_bindings = {}

    # First Pass: Resolve which keys are active (handling priority)
    resolved_keys = {}
    for b in mpv_bindings:
        key = b.get("key")
        if not key or "MBTN" in key or "WHEEL" in key or b.get("cmd") == "ignore":
            continue
        if b.get("is_weak", False):
            continue

        priority = b.get("priority", 0)
        if key not in resolved_keys or priority >= resolved_keys[key].get(
            "priority", 0
        ):
            resolved_keys[key] = b

    # Second Pass: Group keys by their command/label
    for key, b in resolved_keys.items():
        cmd = b.get("cmd", "")
        gtk_accel = translate_mpv_to_gtk(key)

        success, _key, _mods = Gtk.accelerator_parse(gtk_accel)
        if not success:
            continue

        # Determine the label (translatable)
        label = b.get("comment")
        if not label:
            clean_cmd = cmd.split(";")[0].strip()
            label = clean_cmd.replace("-", " ")
            label = label.capitalize()

        section_title = get_section_name(cmd)

        # Group by the unique combination of the label and its section
        group_key = (label, section_title)
        if group_key not in grouped_bindings:
            grouped_bindings[group_key] = []
        grouped_bindings[group_key].append(gtk_accel)

    sections = {
        _("Subtitles"): [],
        _("Audio & Volume"): [],
        _("Navigation"): [],
        _("Display & Video"): [],
        _("Playback"): [],
        _("Miscellaneous"): [],
    }

    for (label, title), accels in grouped_bindings.items():
        target = title if title in sections else _("Miscellaneous")
        # Allows space-separated accelerators
        # e.g. "<Control>q q" shows both shortcuts for the same item
        sections[target].append((label, " ".join(accels)))

    for title, items in sections.items():
        section_widget = Adw.ShortcutsSection(title=title)
        dialog.add(section_widget)
        for label, accels in items:
            section_widget.add(Adw.ShortcutsItem(title=label, accelerator=accels))


@dataclass(frozen=True)
class ShortcutDef:
    """Metadata describing a user-configurable Krypton Player keyboard shortcut."""

    id: str
    title: str
    subtitle: str
    category: str
    default_accel: str
    icon_name: str
    color_class: str = "accent"
    mpv_cmd: str = ""
    extra_accels: tuple[str, ...] = ()


_CAT_NAV = _("Navigation & Playlist")
_CAT_PLAYBACK = _("Playback & Controls")
_CAT_SUB_AUDIO = _("Subtitles & Audio")
_CAT_APP = _("App & Window")

_CATEGORY_STYLE: dict[str, tuple[str, str]] = {
    _CAT_NAV: ("accent", "krypton-skip-forward-symbolic"),
    _CAT_PLAYBACK: ("blue", "krypton-playback-start-symbolic"),
    _CAT_SUB_AUDIO: ("violet", "krypton-subtitles-symbolic"),
    _CAT_APP: ("teal", "krypton-folder-symbolic"),
}

SHORTCUT_DEFINITIONS: tuple[ShortcutDef, ...] = (
    # Navigation & Playlist
    ShortcutDef(
        id="win.previous",
        title=_("Previous Video / Track"),
        subtitle=_("Jump to previous file in playlist or folder"),
        category=_CAT_NAV,
        default_accel="<Shift>p",
        icon_name="krypton-skip-backward-symbolic",
        color_class="accent",
        extra_accels=("AudioPrev",),
    ),
    ShortcutDef(
        id="win.next",
        title=_("Next Video / Track"),
        subtitle=_("Jump to next file in playlist or folder"),
        category=_CAT_NAV,
        default_accel="<Shift>n",
        icon_name="krypton-skip-forward-symbolic",
        color_class="accent",
        extra_accels=("AudioNext",),
    ),
    ShortcutDef(
        id="win.open-playlist-dialog",
        title=_("Open Playlist"),
        subtitle=_("Browse and reorder items in the playback queue"),
        category=_CAT_NAV,
        default_accel="<Control>p",
        icon_name="krypton-playlist-symbolic",
        color_class="accent",
    ),
    ShortcutDef(
        id="mpv:seek_back",
        title=_("Seek Backward 10s"),
        subtitle=_("Jump 10 seconds backward in playback"),
        category=_CAT_NAV,
        default_accel="j",
        icon_name="krypton-back-symbolic",
        color_class="accent",
        mpv_cmd='seek -10; show-text "🞀🞀"',
    ),
    ShortcutDef(
        id="mpv:seek_fwd",
        title=_("Seek Forward 10s"),
        subtitle=_("Jump 10 seconds forward in playback"),
        category=_CAT_NAV,
        default_accel="l",
        icon_name="krypton-forward-symbolic",
        color_class="accent",
        mpv_cmd='seek 10; show-text "🞂🞂"',
    ),
    ShortcutDef(
        id="mpv:chapter_prev",
        title=_("Previous Chapter"),
        subtitle=_("Skip to the previous media chapter"),
        category=_CAT_NAV,
        default_accel="<Control>Left",
        icon_name="krypton-chapters-symbolic",
        color_class="accent",
        mpv_cmd="nonrepeatable add chapter -1",
    ),
    ShortcutDef(
        id="mpv:chapter_next",
        title=_("Next Chapter"),
        subtitle=_("Skip to the next media chapter"),
        category=_CAT_NAV,
        default_accel="<Control>Right",
        icon_name="krypton-chapters-symbolic",
        color_class="accent",
        mpv_cmd="nonrepeatable add chapter 1",
    ),
    # Playback & Controls
    ShortcutDef(
        id="mpv:play_pause",
        title=_("Play / Pause"),
        subtitle=_("Toggle playback between playing and paused"),
        category=_CAT_PLAYBACK,
        default_accel="space",
        icon_name="krypton-playback-start-symbolic",
        color_class="blue",
        mpv_cmd="nonrepeatable cycle pause;",
    ),
    ShortcutDef(
        id="mpv:fullscreen",
        title=_("Toggle Fullscreen"),
        subtitle=_("Enter or exit fullscreen playback mode"),
        category=_CAT_PLAYBACK,
        default_accel="f",
        icon_name="krypton-view-fullscreen-symbolic",
        color_class="blue",
        mpv_cmd="nonrepeatable cycle fullscreen;",
    ),
    ShortcutDef(
        id="mpv:mute",
        title=_("Mute / Unmute Sound"),
        subtitle=_("Silence or restore audio output"),
        category=_CAT_PLAYBACK,
        default_accel="m",
        icon_name="krypton-volume-mute-symbolic",
        color_class="blue",
        mpv_cmd='nonrepeatable no-osd cycle mute; no-osd set user-data/show-icon "yes"',
    ),
    ShortcutDef(
        id="mpv:vol_up",
        title=_("Increase Volume"),
        subtitle=_("Raise playback volume by 5%"),
        category=_CAT_PLAYBACK,
        default_accel="Up",
        icon_name="krypton-volume-max-symbolic",
        color_class="amber",
        mpv_cmd=f'no-osd add volume 5; show-text "{_("Volume")}: ${{volume}}%"',
    ),
    ShortcutDef(
        id="mpv:vol_down",
        title=_("Decrease Volume"),
        subtitle=_("Lower playback volume by 5%"),
        category=_CAT_PLAYBACK,
        default_accel="Down",
        icon_name="krypton-volume-low-symbolic",
        color_class="amber",
        mpv_cmd=f'no-osd add volume -5; show-text "{_("Volume")}: ${{volume}}%"',
    ),
    ShortcutDef(
        id="mpv:speed_up",
        title=_("Increase Speed"),
        subtitle=_("Speed up playback by 10%"),
        category=_CAT_PLAYBACK,
        default_accel="bracketright",
        icon_name="krypton-skip-forward-symbolic",
        color_class="blue",
        mpv_cmd=f'nonrepeatable multiply speed 1.1; show-text "{_("Speed")}: ${{speed}}x"',
    ),
    ShortcutDef(
        id="mpv:speed_down",
        title=_("Decrease Speed"),
        subtitle=_("Slow down playback by 10%"),
        category=_CAT_PLAYBACK,
        default_accel="bracketleft",
        icon_name="krypton-skip-backward-symbolic",
        color_class="blue",
        mpv_cmd=f'nonrepeatable multiply speed 1/1.1; show-text "{_("Speed")}: ${{speed}}x"',
    ),
    ShortcutDef(
        id="mpv:ab_loop",
        title=_("A-B Loop Points"),
        subtitle=_("Set or clear repeating A-B loop points"),
        category=_CAT_PLAYBACK,
        default_accel="<Control>l",
        icon_name="krypton-ab-loop-symbolic",
        color_class="amber",
        mpv_cmd="nonrepeatable ab-loop",
    ),
    # Subtitles & Audio
    ShortcutDef(
        id="win.open-sub-menu",
        title=_("Open Subtitles Menu"),
        subtitle=_("Choose or load subtitle tracks"),
        category=_CAT_SUB_AUDIO,
        default_accel="<Control>s",
        icon_name="krypton-subtitles-symbolic",
        color_class="violet",
    ),
    ShortcutDef(
        id="mpv:sub_toggle",
        title=_("Show / Hide Subtitles"),
        subtitle=_("Toggle on-screen subtitle visibility"),
        category=_CAT_SUB_AUDIO,
        default_accel="c",
        icon_name="krypton-subtitles-off-symbolic",
        color_class="violet",
        mpv_cmd='nonrepeatable no-osd cycle sub-visibility; no-osd set user-data/show-icon "yes"',
    ),
    ShortcutDef(
        id="mpv:sub_next",
        title=_("Next Subtitle Track"),
        subtitle=_("Cycle to the next available subtitle track"),
        category=_CAT_SUB_AUDIO,
        default_accel="z",
        icon_name="krypton-subtitles-symbolic",
        color_class="violet",
        mpv_cmd=f'nonrepeatable cycle sub; show-text "{_("Subtitles")}: ${{sub}}"',
    ),
    ShortcutDef(
        id="win.open-audio-menu",
        title=_("Open Audio Menu"),
        subtitle=_("Select audio language and output track"),
        category=_CAT_SUB_AUDIO,
        default_accel="<Control>a",
        icon_name="krypton-audio-symbolic",
        color_class="violet",
    ),
    ShortcutDef(
        id="mpv:audio_next",
        title=_("Next Audio Track"),
        subtitle=_("Cycle to the next available audio track"),
        category=_CAT_SUB_AUDIO,
        default_accel="a",
        icon_name="krypton-audio-symbolic",
        color_class="violet",
        mpv_cmd=f'nonrepeatable cycle audio; show-text "{_("Audio")}: ${{audio}}"',
    ),
    ShortcutDef(
        id="win.open-chapters-menu",
        title=_("Open Chapters Menu"),
        subtitle=_("Browse chapters and editions in the current media"),
        category=_CAT_SUB_AUDIO,
        default_accel="<Control>c",
        icon_name="krypton-chapters-symbolic",
        color_class="violet",
    ),
    # App & Window
    ShortcutDef(
        id="win.clear-and-add",
        title=_("Open Files"),
        subtitle=_("Pick local video or audio files to play"),
        category=_CAT_APP,
        default_accel="<Control>o",
        icon_name="krypton-video-x-generic-symbolic",
        color_class="amber",
    ),
    ShortcutDef(
        id="win.open-folder",
        title=_("Open Folder"),
        subtitle=_("Open a local media folder for playback"),
        category=_CAT_APP,
        default_accel="<Control>i",
        icon_name="krypton-folder-symbolic",
        color_class="amber",
    ),
    ShortcutDef(
        id="win.open-url",
        title=_("Open Network URL"),
        subtitle=_("Stream media directly from a network URL"),
        category=_CAT_APP,
        default_accel="<Control>u",
        icon_name="krypton-globe-symbolic",
        color_class="teal",
    ),
    ShortcutDef(
        id="win.open-history",
        title=_("Watch History"),
        subtitle=_("Open recently watched media history"),
        category=_CAT_APP,
        default_accel="<Control>h",
        icon_name="krypton-history-symbolic",
        color_class="amber",
    ),
    ShortcutDef(
        id="win.focus-search",
        title=_("Focus Search"),
        subtitle=_("Jump straight to the library search input"),
        category=_CAT_APP,
        default_accel="<Control>f",
        icon_name="krypton-search-symbolic",
        color_class="teal",
    ),
    ShortcutDef(
        id="app.preferences",
        title=_("Preferences"),
        subtitle=_("Configure playback, subtitles, and appearance"),
        category=_CAT_APP,
        default_accel="<Control>comma",
        icon_name="krypton-settings-symbolic",
        color_class="teal",
    ),
    ShortcutDef(
        id="win.custom-shortcuts",
        title=_("Keyboard Shortcuts"),
        subtitle=_("Open this interactive keyboard shortcuts view"),
        category=_CAT_APP,
        default_accel="<Control>question",
        icon_name="krypton-info-symbolic",
        color_class="teal",
    ),
    ShortcutDef(
        id="win.save-session",
        title=_("Save Session"),
        subtitle=_("Save current playlist and playback position"),
        category=_CAT_APP,
        default_accel="<Control><Shift>s",
        icon_name="krypton-save-symbolic",
        color_class="teal",
    ),
    ShortcutDef(
        id="win.save-session-close",
        title=_("Save Session & Close"),
        subtitle=_("Save playback session and close window"),
        category=_CAT_APP,
        default_accel="<Shift>q",
        icon_name="krypton-save-symbolic",
        color_class="teal",
    ),
    ShortcutDef(
        id="app.new-window",
        title=_("New Window"),
        subtitle=_("Launch an additional Krypton Player window"),
        category=_CAT_APP,
        default_accel="<Control>n",
        icon_name="krypton-list-add-symbolic",
        color_class="teal",
    ),
    ShortcutDef(
        id="win.quit",
        title=_("Close Window"),
        subtitle=_("Close the active window (or Q during playback)"),
        category=_CAT_APP,
        default_accel="<Control>w",
        icon_name="krypton-close-symbolic",
        color_class="teal",
    ),
)

_SHORTCUT_BY_ID: dict[str, ShortcutDef] = {d.id: d for d in SHORTCUT_DEFINITIONS}


def _has_custom_shortcuts_key(settings) -> bool:
    """Return True if settings exposes a compiled 'custom-shortcuts' schema key."""
    if settings is None:
        return False
    try:
        schema = settings.get_property("settings-schema")
        return bool(schema and schema.has_key("custom-shortcuts"))
    except Exception:
        return False


def _sanitize_shortcut_map(raw_map: dict) -> dict[str, str]:
    """Filter a shortcut mapping to valid normalized GTK accelerator strings."""
    cleaned: dict[str, str] = {}
    if not isinstance(raw_map, dict):
        return cleaned
    for shortcut_id, accel in raw_map.items():
        if not isinstance(shortcut_id, str) or not isinstance(accel, str):
            continue
        norm = _normalize_accel(accel)
        if not norm:
            continue
        defn = _SHORTCUT_BY_ID.get(shortcut_id)
        if defn is not None and norm == _normalize_accel(defn.default_accel):
            continue
        cleaned[shortcut_id] = norm
    return cleaned


def _read_fallback_json() -> dict[str, str]:
    try:
        if os.path.isfile(_FALLBACK_SHORTCUTS_PATH):
            with open(_FALLBACK_SHORTCUTS_PATH, "r", encoding="utf-8") as fh:
                data = json.load(fh)
            return _sanitize_shortcut_map(data)
    except Exception:
        logger.exception("Failed reading fallback shortcuts JSON")
    return {}


def _write_fallback_json(data: dict[str, str]) -> None:
    try:
        os.makedirs(os.path.dirname(_FALLBACK_SHORTCUTS_PATH), exist_ok=True)
        if not data:
            if os.path.exists(_FALLBACK_SHORTCUTS_PATH):
                os.remove(_FALLBACK_SHORTCUTS_PATH)
            return
        tmp_path = f"{_FALLBACK_SHORTCUTS_PATH}.tmp"
        with open(tmp_path, "w", encoding="utf-8") as fh:
            json.dump(data, fh, indent=2, sort_keys=True)
        os.replace(tmp_path, _FALLBACK_SHORTCUTS_PATH)
    except Exception:
        logger.exception("Failed writing fallback shortcuts JSON")


def _write_custom_shortcuts(settings, data: dict[str, str]) -> None:
    cleaned = _sanitize_shortcut_map(data)
    if _has_custom_shortcuts_key(settings):
        try:
            schema = settings.get_property("settings-schema")
            val_type = schema.get_key("custom-shortcuts").get_value_type().dup_string()
            if val_type == "a{ss}":
                settings.set_value("custom-shortcuts", GLib.Variant("a{ss}", cleaned))
            else:
                settings.set_string(
                    "custom-shortcuts", json.dumps(cleaned, sort_keys=True)
                )
            return
        except Exception:
            logger.exception("Failed writing custom-shortcuts to GSettings")
    if settings is None:
        _MEMORY_SHORTCUTS_STORE.clear()
        _MEMORY_SHORTCUTS_STORE.update(cleaned)
    else:
        _write_fallback_json(cleaned)


def load_custom_shortcuts(settings) -> dict[str, str]:
    """Load user-customized shortcut overrides safely from GSettings or fallback store."""
    if _has_custom_shortcuts_key(settings):
        try:
            schema = settings.get_property("settings-schema")
            val_type = schema.get_key("custom-shortcuts").get_value_type().dup_string()
            if val_type == "a{ss}":
                raw_val = settings.get_value("custom-shortcuts").unpack()
                return _sanitize_shortcut_map(dict(raw_val or {}))
            raw_str = (settings.get_string("custom-shortcuts") or "").strip()
            if not raw_str:
                return {}
            parsed = json.loads(raw_str)
            return _sanitize_shortcut_map(parsed)
        except Exception:
            logger.exception("Failed loading custom-shortcuts from GSettings")
            return {}
    if settings is None:
        return dict(_MEMORY_SHORTCUTS_STORE)
    return _read_fallback_json()


def get_shortcut_accel(settings, shortcut_id: str) -> str:
    """Return the active GTK accelerator string for a shortcut ID (custom or default)."""
    custom = load_custom_shortcuts(settings)
    if shortcut_id in custom:
        return custom[shortcut_id]
    defn = _SHORTCUT_BY_ID.get(shortcut_id)
    return defn.default_accel if defn is not None else ""


def save_custom_shortcut(settings, shortcut_id: str, new_accel: str) -> dict[str, str]:
    """Persist a custom shortcut override (empty resets to default; invalid inputs ignored)."""
    current = load_custom_shortcuts(settings)
    if not isinstance(shortcut_id, str) or not shortcut_id.strip():
        return current

    raw = (new_accel or "").strip()
    if not raw:
        current.pop(shortcut_id, None)
        _write_custom_shortcuts(settings, current)
        return load_custom_shortcuts(settings)

    norm = _normalize_accel(raw)
    if not norm:
        logger.warning("Ignoring invalid accelerator %r for %s", new_accel, shortcut_id)
        return current

    defn = _SHORTCUT_BY_ID.get(shortcut_id)
    if defn is not None and norm == _normalize_accel(defn.default_accel):
        current.pop(shortcut_id, None)
    else:
        current[shortcut_id] = norm

    _write_custom_shortcuts(settings, current)
    return load_custom_shortcuts(settings)


def reset_all_shortcuts(settings) -> None:
    """Clear all customized shortcuts and restore built-in defaults."""
    if _has_custom_shortcuts_key(settings):
        try:
            settings.reset("custom-shortcuts")
        except Exception:
            _write_custom_shortcuts(settings, {})
    _MEMORY_SHORTCUTS_STORE.clear()
    _write_fallback_json({})


def _mpv_key_norm(mpv_key: str) -> str:
    """Canonical key representation for mpv collision detection."""
    raw = (mpv_key or "").strip()
    if not raw:
        return ""
    if raw == "+":
        return "|+"
    if raw.endswith("++"):
        mods_raw = [m for m in raw[:-2].split("+") if m]
        base = "+"
    else:
        parts = raw.split("+")
        mods_raw = parts[:-1]
        base = parts[-1]
    mods = {m.strip().lower() for m in mods_raw if m.strip()}
    if len(base) == 1 and base.isalpha() and base.isupper():
        mods.add("shift")
        base = base.lower()
    elif len(base) > 1:
        base = base.upper()
    return f"{'+'.join(sorted(mods))}|{base}"


def build_mpv_override_conf(settings, default_bindings: dict | None = None) -> str:
    """Build mpv input.conf override lines for customized 'mpv:*' shortcuts."""
    custom = load_custom_shortcuts(settings)
    if not custom:
        return ""

    entries: list[tuple[str, str, str]] = []
    if default_bindings is None:
        for defn in SHORTCUT_DEFINITIONS:
            if not defn.id.startswith("mpv:") or not defn.mpv_cmd:
                continue
            default_mpv = gtk_accel_to_mpv(defn.default_accel)
            if default_mpv:
                entries.append((defn.id, default_mpv, defn.mpv_cmd))
    else:
        for sid, val in default_bindings.items():
            if isinstance(val, ShortcutDef):
                default_mpv = gtk_accel_to_mpv(val.default_accel)
                cmd = val.mpv_cmd
            elif isinstance(val, (tuple, list)) and len(val) >= 2:
                default_mpv = str(val[0] or "")
                cmd = str(val[1] or "")
            elif isinstance(val, dict):
                default_mpv = str(val.get("key") or val.get("default") or "")
                cmd = str(val.get("cmd") or "")
            else:
                continue
            if default_mpv and cmd:
                entries.append((sid, default_mpv, cmd))

    overrides: list[tuple[str, str, str]] = []
    for sid, old_mpv, cmd in entries:
        if sid not in custom:
            continue
        new_mpv = gtk_accel_to_mpv(custom[sid])
        if not new_mpv or _mpv_key_norm(new_mpv) == _mpv_key_norm(old_mpv):
            continue
        overrides.append((old_mpv, new_mpv, cmd))

    if not overrides:
        return ""

    reused_norm_keys = {_mpv_key_norm(new_mpv) for _old, new_mpv, _cmd in overrides}

    unbind_lines: list[str] = []
    bind_lines: list[str] = []
    seen_unbinds: set[str] = set()

    for old_mpv, new_mpv, cmd in overrides:
        old_norm = _mpv_key_norm(old_mpv)
        if old_norm not in reused_norm_keys and old_norm not in seen_unbinds:
            unbind_lines.append(f"{old_mpv} ignore")
            seen_unbinds.add(old_norm)
        bind_lines.append(f"{new_mpv} {cmd}")

    return "\n".join(unbind_lines + bind_lines)


def apply_shortcuts_to_window(app, win, settings) -> None:
    """Apply all customized & default accelerators to app actions, mpv, and window buttons."""
    app_obj = app
    if app_obj is None and win is not None:
        app_obj = getattr(win, "app", None)
        if app_obj is None and hasattr(win, "get_application"):
            app_obj = win.get_application()

    start_page = getattr(win, "start_page", None) if win is not None else None
    has_start_page = start_page is not None
    start_page_visible = bool(start_page.get_visible()) if has_start_page else False
    start_page_hidden = has_start_page and not start_page_visible

    if app_obj is not None and hasattr(app_obj, "set_accels_for_action"):
        for defn in SHORTCUT_DEFINITIONS:
            if not defn.id.startswith(("win.", "app.")):
                continue
            active = get_shortcut_accel(settings, defn.id)
            is_default = _normalize_accel(active) == _normalize_accel(defn.default_accel)

            if defn.id == "win.quit" and start_page_hidden and is_default:
                accels = ["q", active] if active else ["q"]
            elif (
                defn.id == "win.save-session-close"
                and has_start_page
                and start_page_visible
                and is_default
            ):
                accels = []
            else:
                accels = [active] if active else []

            seen_norm = {_normalize_accel(a) or a for a in accels}
            for extra in defn.extra_accels:
                norm_extra = _normalize_accel(extra) or extra
                if norm_extra and norm_extra not in seen_norm:
                    accels.append(extra)
                    seen_norm.add(norm_extra)

            try:
                app_obj.set_accels_for_action(defn.id, accels)
            except Exception:
                logger.exception("Failed setting accels %r for %s", accels, defn.id)

    mpv_obj = getattr(win, "mpv", None) if win is not None else None
    if mpv_obj is not None:
        custom_conf = build_mpv_override_conf(settings)
        try:
            mpv_obj.command(
                "load-input-conf", f"memory://{INTERNAL_BINDINGS}\n{custom_conf}"
            )
            if INPUT_CONF and os.path.exists(INPUT_CONF):
                mpv_obj.command("load-input-conf", INPUT_CONF)
        except Exception:
            logger.exception("load-input-conf failed in apply_shortcuts_to_window")

        try:
            bindings = mpv_obj.input_bindings
            win._input_bindings = bindings
            (
                win._nonrepeat_keys,
                win._has_enter_binding,
                win._has_kp_enter_binding,
            ) = parse_bindings(bindings)
        except Exception:
            logger.exception("Refreshing mpv input bindings failed")

    if win is not None:
        prev_pretty = format_accel_pretty(get_shortcut_accel(settings, "win.previous"))
        next_pretty = format_accel_pretty(get_shortcut_accel(settings, "win.next"))

        prev_btn = getattr(win, "previous_btn", None)
        if prev_btn is not None:
            prev_btn.set_tooltip_text(
                _("Previous ({k})").format(k=prev_pretty) if prev_pretty else _("Previous")
            )

        next_btn = getattr(win, "next_btn", None)
        if next_btn is not None:
            next_btn.set_tooltip_text(
                _("Next ({k})").format(k=next_pretty) if next_pretty else _("Next")
            )


def _is_shortcut_customized(settings, defn: ShortcutDef) -> bool:
    active = get_shortcut_accel(settings, defn.id)
    return _normalize_accel(active) != _normalize_accel(defn.default_accel)


def _open_key_capture_dialog(
    defn: ShortcutDef,
    settings,
    anchor: Gtk.Widget,
    on_updated: Callable[[], None],
    on_toast: Callable[[str], None] | None,
    get_parent_window: Callable[[], Gtk.Widget | None] | None,
) -> None:
    """Present a modal key-capture Adw.Dialog to rebind a shortcut interactively."""
    current_accel = get_shortcut_accel(settings, defn.id)
    is_custom = _is_shortcut_customized(settings, defn)

    capture_dialog = Adw.Dialog(
        title=_("Change Shortcut"),
        content_width=400,
        content_height=250,
    )

    toolbar = Adw.ToolbarView()
    header = Adw.HeaderBar(show_start_title_buttons=False, show_end_title_buttons=True)
    toolbar.add_top_bar(header)

    box = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=14,
        valign=Gtk.Align.CENTER,
        margin_top=8,
        margin_bottom=18,
        margin_start=20,
        margin_end=20,
        focusable=True,
    )
    box.add_css_class("krypton-capture-box")

    icon_circle = Gtk.Box(halign=Gtk.Align.CENTER, valign=Gtk.Align.CENTER)
    icon_circle.set_size_request(40, 40)
    icon_circle.add_css_class("krypton-shortcut-icon-circle")
    icon_circle.add_css_class(f"krypton-sc-cat-{defn.color_class}")
    icon_circle.append(
        Gtk.Image(
            icon_name=defn.icon_name,
            pixel_size=18,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            hexpand=True,
            vexpand=True,
        )
    )
    box.append(icon_circle)

    title_lbl = Gtk.Label(label=defn.title, wrap=True, justify=Gtk.Justification.CENTER)
    title_lbl.add_css_class("title-3")
    box.append(title_lbl)

    prompt_lbl = Gtk.Label(
        label=_("Press a new key combination (e.g. Shift+N, Ctrl+Right)…"),
        wrap=True,
        justify=Gtk.Justification.CENTER,
    )
    prompt_lbl.add_css_class("dim-label")
    box.append(prompt_lbl)

    well = Gtk.Box(
        orientation=Gtk.Orientation.HORIZONTAL,
        spacing=8,
        halign=Gtk.Align.CENTER,
    )
    well.add_css_class("krypton-capture-key-well")
    well.append(
        Gtk.ShortcutLabel(accelerator=current_accel, disabled_text=_("Unassigned"))
    )
    box.append(well)

    esc_hint = Gtk.Label(
        label=_("Press Esc to cancel"),
        css_classes=["caption", "dim-label"],
    )
    box.append(esc_hint)

    btn_row = Gtk.Box(
        orientation=Gtk.Orientation.HORIZONTAL,
        spacing=10,
        halign=Gtk.Align.CENTER,
    )
    if is_custom:
        reset_btn = Gtk.Button(label=_("Reset Default"))
        reset_btn.add_css_class("pill")

        def _on_reset(_btn):
            save_custom_shortcut(settings, defn.id, "")
            on_updated()
            if callable(on_toast):
                on_toast(
                    _("Reset {title} to {accel}").format(
                        title=defn.title,
                        accel=format_accel_pretty(defn.default_accel),
                    )
                )
            capture_dialog.close()

        reset_btn.connect("clicked", _on_reset)
        btn_row.append(reset_btn)

    cancel_btn = Gtk.Button(label=_("Cancel"))
    cancel_btn.add_css_class("pill")
    cancel_btn.connect("clicked", lambda *_: capture_dialog.close())
    btn_row.append(cancel_btn)
    box.append(btn_row)

    toolbar.set_content(box)
    capture_dialog.set_child(toolbar)

    key_ctrl = Gtk.EventControllerKey()
    key_ctrl.set_propagation_phase(Gtk.PropagationPhase.CAPTURE)

    def _on_key_pressed(ctrl, keyval, _keycode, state):
        clean_state = state & Gtk.accelerator_get_default_mod_mask()
        event = ctrl.get_current_event()
        if (event is not None and event.is_modifier()) or keyval in _MODIFIER_KEYVALS:
            return True

        if keyval == Gdk.KEY_Escape and clean_state == 0:
            capture_dialog.close()
            return True

        if keyval == Gdk.KEY_ISO_Left_Tab:
            keyval = Gdk.KEY_Tab
            clean_state |= Gdk.ModifierType.SHIFT_MASK

        accel = Gtk.accelerator_name(keyval, clean_state)
        ok, parsed_kv, _ = Gtk.accelerator_parse(accel)
        if not ok or not parsed_kv:
            return True

        save_custom_shortcut(settings, defn.id, accel)
        on_updated()
        if callable(on_toast):
            on_toast(
                _("Shortcut updated to {accel}").format(
                    accel=format_accel_pretty(accel)
                )
            )
        capture_dialog.close()
        return True

    key_ctrl.connect("key-pressed", _on_key_pressed)
    capture_dialog.add_controller(key_ctrl)
    capture_dialog.connect("map", lambda *_: box.grab_focus())

    parent = get_parent_window() if callable(get_parent_window) else None
    if parent is None:
        parent = anchor.get_root() or anchor
    capture_dialog.present(parent)


def _make_icon_badge(icon_name: str, color_class: str) -> Gtk.Box:
    circle = Gtk.Box(
        halign=Gtk.Align.CENTER,
        valign=Gtk.Align.CENTER,
        overflow=Gtk.Overflow.HIDDEN,
    )
    circle.set_size_request(36, 36)
    circle.add_css_class("krypton-shortcut-icon-circle")
    circle.add_css_class(f"krypton-sc-cat-{color_class}")
    circle.append(
        Gtk.Image(
            icon_name=icon_name,
            pixel_size=16,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
            hexpand=True,
            vexpand=True,
        )
    )
    return circle


def build_shortcuts_content(
    settings,
    on_changed: Callable[[], None] | None = None,
    on_toast: Callable[[str], None] | None = None,
    get_parent_window: Callable[[], Gtk.Widget | None] | None = None,
) -> Gtk.Widget:
    """Build the rounded, colorful, searchable and rebindable keyboard shortcuts UI."""
    _ensure_shortcuts_css()

    outer = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=16,
        margin_top=14,
        margin_bottom=24,
        margin_start=18,
        margin_end=18,
    )
    outer.add_css_class("krypton-shortcuts-root")

    # Top search bar + Reset All pill button
    top_bar = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10)
    search_entry = Gtk.SearchEntry(
        placeholder_text=_("Search shortcuts or keys…"),
        hexpand=True,
    )
    search_entry.add_css_class("krypton-shortcuts-search")
    top_bar.append(search_entry)

    reset_all_btn = Gtk.Button(
        tooltip_text=_("Reset all shortcuts to defaults"),
        valign=Gtk.Align.CENTER,
    )
    reset_all_btn.add_css_class("krypton-pill-btn")
    reset_all_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
    reset_all_inner.append(Gtk.Image(icon_name="edit-undo-symbolic", pixel_size=14))
    reset_all_inner.append(Gtk.Label(label=_("Reset All")))
    reset_all_btn.set_child(reset_all_inner)
    top_bar.append(reset_all_btn)
    outer.append(top_bar)

    row_updaters: list[Callable[[], None]] = []
    row_entries: list[tuple[ShortcutDef, Gtk.Widget]] = []
    group_entries: list[tuple[Adw.PreferencesGroup, list[tuple[ShortcutDef, Gtk.Widget]]]] = []

    def _notify_updated():
        for updater in row_updaters:
            updater()
        _apply_search_filter()
        if callable(on_changed):
            on_changed()

    # Highlight banner for live Previous / Next shortcuts
    banner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
    banner.add_css_class("krypton-shortcuts-banner")
    banner.append(_make_icon_badge("krypton-skip-forward-symbolic", "accent"))

    banner_text = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=2,
        hexpand=True,
        valign=Gtk.Align.CENTER,
    )
    banner_title = Gtk.Label(
        label=_("Quick Track Navigation"),
        xalign=0,
    )
    banner_title.add_css_class("krypton-shortcuts-banner-title")
    banner_sub = Gtk.Label(
        label=_("Previous and Next work across playlists & folders — click any pill to customize."),
        xalign=0,
        wrap=True,
    )
    banner_sub.add_css_class("krypton-shortcuts-banner-sub")
    banner_text.append(banner_title)
    banner_text.append(banner_sub)
    banner.append(banner_text)

    banner_pills = Gtk.Box(
        orientation=Gtk.Orientation.HORIZONTAL,
        spacing=8,
        valign=Gtk.Align.CENTER,
    )
    for sid, short_lbl in (("win.previous", _("Prev")), ("win.next", _("Next"))):
        defn = _SHORTCUT_BY_ID[sid]
        chip_btn = Gtk.Button(
            tooltip_text=_("Click to change shortcut"),
            valign=Gtk.Align.CENTER,
        )
        chip_btn.add_css_class("krypton-keycap-pill")

        chip_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        lbl_w = Gtk.Label(label=short_lbl)
        lbl_w.add_css_class("krypton-banner-chip-lbl")
        accel_holder = Gtk.Box()
        chip_box.append(lbl_w)
        chip_box.append(accel_holder)
        chip_btn.set_child(chip_box)

        def _make_banner_updater(sdef=defn, btn=chip_btn, holder=accel_holder):
            def _upd():
                active = get_shortcut_accel(settings, sdef.id)
                while child := holder.get_first_child():
                    holder.remove(child)
                holder.append(
                    Gtk.ShortcutLabel(accelerator=active, disabled_text=_("Unassigned"))
                )
                if _is_shortcut_customized(settings, sdef):
                    btn.add_css_class("krypton-keycap-pill-custom")
                else:
                    btn.remove_css_class("krypton-keycap-pill-custom")

            return _upd

        upd_fn = _make_banner_updater()
        upd_fn()
        row_updaters.append(upd_fn)

        chip_btn.connect(
            "clicked",
            lambda btn, sdef=defn: _open_key_capture_dialog(
                sdef,
                settings,
                btn,
                _notify_updated,
                on_toast,
                get_parent_window,
            ),
        )
        banner_pills.append(chip_btn)

    banner.append(banner_pills)
    outer.append(banner)

    # Categorized shortcut groups
    categories_order: list[str] = []
    by_category: dict[str, list[ShortcutDef]] = {}
    for defn in SHORTCUT_DEFINITIONS:
        if defn.category not in by_category:
            by_category[defn.category] = []
            categories_order.append(defn.category)
        by_category[defn.category].append(defn)

    for cat_name in categories_order:
        cat_defs = by_category[cat_name]
        cat_color, _cat_icon = _CATEGORY_STYLE.get(cat_name, ("accent", "krypton-info-symbolic"))

        group = Adw.PreferencesGroup(title=GLib.markup_escape_text(cat_name))
        count_pill = Gtk.Label(label=str(len(cat_defs)), valign=Gtk.Align.CENTER)
        count_pill.add_css_class("krypton-shortcut-group-pill")
        count_pill.add_css_class(f"krypton-sc-cat-{cat_color}")
        group.set_header_suffix(count_pill)

        cat_rows: list[tuple[ShortcutDef, Gtk.Widget]] = []
        for defn in cat_defs:
            row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
            row.add_css_class("krypton-shortcut-row")

            row.append(_make_icon_badge(defn.icon_name, defn.color_class))

            text_col = Gtk.Box(
                orientation=Gtk.Orientation.VERTICAL,
                spacing=2,
                hexpand=True,
                valign=Gtk.Align.CENTER,
            )
            title_line = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
            title_lbl = Gtk.Label(
                label=defn.title,
                xalign=0,
                ellipsize=Pango.EllipsizeMode.END,
            )
            title_lbl.add_css_class("krypton-shortcut-title")

            custom_badge = Gtk.Label(label=_("Custom"), valign=Gtk.Align.CENTER)
            custom_badge.add_css_class("krypton-shortcut-custom-pill")

            title_line.append(title_lbl)
            title_line.append(custom_badge)

            sub_lbl = Gtk.Label(label=defn.subtitle, xalign=0, wrap=True)
            sub_lbl.add_css_class("krypton-shortcut-sub")

            text_col.append(title_line)
            text_col.append(sub_lbl)
            row.append(text_col)

            controls = Gtk.Box(
                orientation=Gtk.Orientation.HORIZONTAL,
                spacing=6,
                valign=Gtk.Align.CENTER,
            )

            reset_btn = Gtk.Button(
                icon_name="edit-undo-symbolic",
                tooltip_text=_("Reset to default ({k})").format(
                    k=format_accel_pretty(defn.default_accel)
                ),
                valign=Gtk.Align.CENTER,
            )
            reset_btn.set_css_classes(["circular", "flat", "krypton-icon-pill"])

            key_btn = Gtk.Button(
                tooltip_text=_("Click to change shortcut"),
                valign=Gtk.Align.CENTER,
            )
            key_btn.add_css_class("krypton-keycap-pill")

            def _make_row_updater(
                sdef=defn,
                kbtn=key_btn,
                rbtn=reset_btn,
                cbadge=custom_badge,
            ):
                def _upd():
                    active = get_shortcut_accel(settings, sdef.id)
                    customized = _is_shortcut_customized(settings, sdef)
                    kbtn.set_child(
                        Gtk.ShortcutLabel(
                            accelerator=active,
                            disabled_text=_("Unassigned"),
                        )
                    )
                    cbadge.set_visible(customized)
                    rbtn.set_visible(customized)
                    if customized:
                        kbtn.add_css_class("krypton-keycap-pill-custom")
                    else:
                        kbtn.remove_css_class("krypton-keycap-pill-custom")

                return _upd

            upd_row = _make_row_updater()
            upd_row()
            row_updaters.append(upd_row)

            def _on_row_reset(_btn, sdef=defn):
                save_custom_shortcut(settings, sdef.id, "")
                _notify_updated()
                if callable(on_toast):
                    on_toast(
                        _("Reset to default: {k}").format(
                            k=format_accel_pretty(sdef.default_accel)
                        )
                    )

            reset_btn.connect("clicked", _on_row_reset)
            key_btn.connect(
                "clicked",
                lambda btn, sdef=defn: _open_key_capture_dialog(
                    sdef,
                    settings,
                    btn,
                    _notify_updated,
                    on_toast,
                    get_parent_window,
                ),
            )

            controls.append(reset_btn)
            controls.append(key_btn)
            row.append(controls)

            group.add(row)
            cat_rows.append((defn, row))
            row_entries.append((defn, row))

        group_entries.append((group, cat_rows))
        outer.append(group)

    empty_panel = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=8,
        halign=Gtk.Align.CENTER,
        valign=Gtk.Align.CENTER,
        visible=False,
    )
    empty_panel.add_css_class("krypton-shortcuts-empty")
    empty_panel.append(Gtk.Image(icon_name="krypton-search-symbolic", pixel_size=36))
    empty_title = Gtk.Label(label=_("No matching shortcuts"))
    empty_title.add_css_class("krypton-shortcut-title")
    empty_sub = Gtk.Label(
        label=_("Try another command name or key combination."),
    )
    empty_sub.add_css_class("krypton-shortcut-sub")
    empty_panel.append(empty_title)
    empty_panel.append(empty_sub)
    outer.append(empty_panel)

    def _matches_query(defn: ShortcutDef, query: str) -> bool:
        if not query:
            return True
        active = get_shortcut_accel(settings, defn.id)
        haystack = " ".join(
            [
                defn.title,
                defn.subtitle,
                defn.category,
                defn.id,
                active,
                format_accel_pretty(active),
            ]
        ).lower()
        return query in haystack

    def _apply_search_filter() -> None:
        query = (search_entry.get_text() or "").strip().lower()
        any_visible = False

        for group, cat_rows in group_entries:
            group_visible = False
            for defn, row_widget in cat_rows:
                matched = _matches_query(defn, query)
                row_widget.set_visible(matched)
                if matched:
                    group_visible = True
                    any_visible = True
            group.set_visible(group_visible)

        if not query:
            banner.set_visible(True)
        else:
            prev_match = _matches_query(_SHORTCUT_BY_ID["win.previous"], query)
            next_match = _matches_query(_SHORTCUT_BY_ID["win.next"], query)
            banner.set_visible(prev_match or next_match)

        empty_panel.set_visible(bool(query) and not any_visible)

    def _on_reset_all(_btn):
        reset_all_shortcuts(settings)
        _notify_updated()
        if callable(on_toast):
            on_toast(_("All shortcuts reset to defaults"))

    search_entry.connect("search-changed", lambda *_: _apply_search_filter())
    reset_all_btn.connect("clicked", _on_reset_all)

    clamp = Adw.Clamp(maximum_size=720, tightening_threshold=520)
    clamp.set_child(outer)
    return clamp


class KryptonShortcutsDialog(Adw.Dialog):
    """Interactive rounded keyboard shortcuts dialog with search and live rebinding."""

    def __init__(
        self,
        settings=None,
        on_changed: Callable[[], None] | None = None,
        on_toast: Callable[[str], None] | None = None,
        parent_window: Gtk.Widget | None = None,
    ):
        super().__init__()
        _ensure_shortcuts_css()

        if isinstance(settings, Gtk.Widget):
            parent_window = settings
            settings = None

        if settings is None:
            try:
                from .preferences import settings as app_settings

                settings = app_settings
            except Exception:
                settings = None

        self._settings = settings
        self._parent_window = parent_window

        self.set_title(_("Keyboard Shortcuts"))
        self.set_content_width(640)
        self.set_content_height(620)

        self._toast_overlay = Adw.ToastOverlay()

        def _emit_toast(msg: str) -> None:
            if callable(on_toast):
                on_toast(msg)
            else:
                self._toast_overlay.add_toast(Adw.Toast(title=msg, timeout=2))

        def _handle_changed() -> None:
            if callable(on_changed):
                on_changed()
                return
            win = self._resolve_parent_window()
            if win is not None:
                app = getattr(win, "app", None)
                if app is None and hasattr(win, "get_application"):
                    app = win.get_application()
                apply_shortcuts_to_window(app, win, self._settings)

        content = build_shortcuts_content(
            self._settings,
            on_changed=_handle_changed,
            on_toast=_emit_toast,
            get_parent_window=lambda: self,
        )

        scrolled = Gtk.ScrolledWindow(
            hscrollbar_policy=Gtk.PolicyType.NEVER,
            vscrollbar_policy=Gtk.PolicyType.AUTOMATIC,
            vexpand=True,
        )
        scrolled.set_child(content)
        self._toast_overlay.set_child(scrolled)

        toolbar = Adw.ToolbarView()
        toolbar.add_top_bar(Adw.HeaderBar())
        toolbar.set_content(self._toast_overlay)
        self.set_child(toolbar)

    def _resolve_parent_window(self):
        if self._parent_window is not None:
            return self._parent_window
        root = self.get_root()
        if isinstance(root, Gtk.Window):
            return root
        app = Gio.Application.get_default()
        if app is not None and hasattr(app, "get_active_window"):
            return app.get_active_window()
        return None
