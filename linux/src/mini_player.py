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

import base64
import hashlib
import inspect
import os
import urllib.parse
from concurrent.futures import ThreadPoolExecutor
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, Gdk, GLib, Gtk, Pango

from .media_scanner import (
    AUDIO_EXTENSIONS,
    LocalAudioItem,
    LocalVideoItem,
    format_duration,
    probe_and_cover_art,
    probe_and_thumbnail,
    thumbnail_cache_path,
)
from .preferences import settings
from .storage import IMAGE_CACHE_DIR, load_auth_secrets, resolve_api_base_url
from .ui_helpers import load_scaled_texture, set_picture_from_path

_FALLBACK_CSS_LOADED = False

_FALLBACK_CSS = """
.start-page button.krypton-header-avatar {
  min-height: 34px;
  padding: 2px 12px 2px 3px;
  border-radius: 999px;
  background-color: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.12);
  color: #f4f4f6;
}
.start-page button.krypton-header-avatar:hover {
  background-color: rgba(255, 255, 255, 0.15);
  border-color: rgba(255, 255, 255, 0.22);
}
.krypton-header-avatar-frame {
  border-radius: 999px;
  background-color: rgba(255, 255, 255, 0.10);
  border: 1px solid rgba(255, 255, 255, 0.20);
}
.krypton-header-avatar-label {
  font-size: 12.5px;
  font-weight: 600;
}
.krypton-mini-play-btn {
  min-width: 36px;
  min-height: 36px;
  padding: 0;
}
progressbar.krypton-mini-progress-bar,
progressbar.krypton-mini-progress-bar trough,
progressbar.krypton-mini-progress-bar progress {
  min-height: 2px;
  border: none;
  box-shadow: none;
}
progressbar.krypton-mini-progress-bar trough {
  border-radius: 999px;
  background-color: rgba(255, 255, 255, 0.10);
}
progressbar.krypton-mini-progress-bar progress {
  border-radius: 999px;
  background-image: linear-gradient(90deg, #f59e0b 0%, #ffd54f 100%);
}
.krypton-mini-active toast {
  margin-bottom: 112px;
}
"""

_IMAGE_POOL = ThreadPoolExecutor(max_workers=2, thread_name_prefix="krypton-ui-img")


def ensure_krypton_fallback_css() -> None:
    """Install low-priority CSS rules once so new UI classes style cleanly across builds."""
    global _FALLBACK_CSS_LOADED
    if _FALLBACK_CSS_LOADED:
        return
    display = Gdk.Display.get_default()
    if display is None:
        return
    try:
        provider = Gtk.CssProvider()
        provider.load_from_string(_FALLBACK_CSS)
        Gtk.StyleContext.add_provider_for_display(
            display,
            provider,
            Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION - 1,
        )
        _FALLBACK_CSS_LOADED = True
    except Exception:
        pass


def has_setting_key(key: str) -> bool:
    """Return True if key exists in the active Gio.Settings schema."""
    try:
        schema = settings.props.settings_schema
        return bool(schema and schema.has_key(key))
    except Exception:
        return False


def get_setting_str_safe(key: str) -> str:
    """Safely read a string setting even if schema lacks the key during rolling edits."""
    if not has_setting_key(key):
        return ""
    try:
        return str(settings.get_string(key) or "")
    except Exception:
        return ""


def _resolve_image_src(raw_src: str) -> str:
    """Resolve HTTP, data-URI, base64, or Telegram image identifiers to a fetchable source."""
    raw = (raw_src or "").strip()
    if not raw:
        return ""

    api_base = resolve_api_base_url()
    secrets = load_auth_secrets()
    token = secrets.get("telegram_token", "").strip()

    try:
        from . import api_client

        resolver = getattr(api_client, "resolve_telegram_image_src", None)
        if callable(resolver):
            params = inspect.signature(resolver).parameters
            kwargs = {}
            if "api_base_url" in params:
                kwargs["api_base_url"] = api_base
            if "token" in params:
                kwargs["token"] = token
            resolved = str(resolver(raw, **kwargs) or "").strip()
            if resolved:
                return resolved
    except Exception:
        pass

    if raw.startswith(("http://", "https://", "data:image/", "file://")) or os.path.exists(raw):
        return raw
    if raw.startswith(("/9j/", "iVBOR", "R0lGOD", "UklGR")):
        return f"data:image/jpeg;base64,{raw}"
    if api_base:
        if raw.startswith("/"):
            return f"{api_base.rstrip('/')}{raw}"
        return f"{api_base}api/thumbnail/{urllib.parse.quote(raw)}"
    return raw


def _fetch_any_image_local_path(src: str) -> str | None:
    """Resolve local path, data URI/base64, or HTTP URL into a cached local image path."""
    if not src:
        return None
    if src.startswith("file://"):
        local = urllib.parse.unquote(urllib.parse.urlparse(src).path)
        return local if os.path.exists(local) else None
    if os.path.exists(src):
        return src

    secrets = load_auth_secrets()
    client_key = secrets.get("api_client_key", "").strip()
    api_base = resolve_api_base_url()
    headers = {"X-Arch-Client-Key": client_key} if (client_key and api_base and src.startswith(api_base)) else None

    try:
        from .api_client import fetch_cached_image

        cached = fetch_cached_image(src, headers=headers)
        if cached and os.path.exists(cached):
            return cached
    except Exception:
        pass

    if src.startswith("data:") or src.startswith(("/9j/", "iVBOR", "R0lGOD", "UklGR")):
        b64_payload = src.split(",", 1)[1] if (src.startswith("data:") and "," in src) else src
        try:
            raw_bytes = base64.b64decode(b64_payload.strip(), validate=False)
            if len(raw_bytes) < 32:
                return None
            digest = hashlib.sha256(raw_bytes).hexdigest()[:24]
            dest = os.path.join(IMAGE_CACHE_DIR, f"{digest}.img")
            if not (os.path.exists(dest) and os.path.getsize(dest) > 32):
                tmp = f"{dest}.tmp"
                with open(tmp, "wb") as fh:
                    fh.write(raw_bytes)
                os.replace(tmp, dest)
            return dest
        except Exception:
            return None

    return None


def load_image_source_async(
    raw_src: str,
    picture: Gtk.Picture,
    fallback_icon: Gtk.Widget | None,
    size: int,
    is_current: Callable[[], bool],
) -> None:
    """Asynchronously fetch/decode an image source and display it in a Gtk.Picture."""
    resolved = _resolve_image_src(raw_src)
    if not resolved:
        return

    def _worker() -> None:
        local_path = _fetch_any_image_local_path(resolved)
        if not local_path:
            return
        tex = load_scaled_texture(local_path, size, size)
        if tex is None:
            return

        def _apply() -> bool:
            if not is_current() or picture.get_parent() is None:
                return False
            picture.set_paintable(tex)
            picture.set_visible(True)
            if fallback_icon is not None:
                fallback_icon.set_visible(False)
            return False

        GLib.idle_add(_apply)

    _IMAGE_POOL.submit(_worker)


class MiniPlayerBar(Gtk.Box):
    """Floating glass capsule Mini-Player inspired by Android MiniPlayer & Screenbox."""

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
        ensure_krypton_fallback_css()
        self.add_css_class("krypton-mini-shell")

        self._on_expand = on_expand
        self._on_seek = on_seek
        self._on_volume_change = on_volume_change
        self._user_dragging = False
        self._syncing_vol = False
        self._duration = 0.0
        self._last_path = ""
        self._last_artwork_url = ""
        self._art_gen = 0
        self._pending_seek: float | None = None
        self._seek_timer_id = 0

        # Outer monochrome glass card matching Android/Krypton obsidian aesthetic
        card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        card.add_css_class("krypton-mini-card")

        # Top slim interactive seek row (explicit LTR for time/progress controls)
        seek_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        seek_row.set_direction(Gtk.TextDirection.LTR)

        self._elapsed_lbl = Gtk.Label(label="00:00", width_chars=5, xalign=1)
        self._elapsed_lbl.set_direction(Gtk.TextDirection.LTR)
        self._elapsed_lbl.add_css_class("numeric")
        self._elapsed_lbl.add_css_class("krypton-mini-time")

        self._seek_adj = Gtk.Adjustment(value=0, lower=0, upper=1, step_increment=2, page_increment=10)
        self._seek_scale = Gtk.Scale(
            orientation=Gtk.Orientation.HORIZONTAL,
            adjustment=self._seek_adj,
            hexpand=True,
            draw_value=False,
            sensitive=False,
        )
        self._seek_scale.set_direction(Gtk.TextDirection.LTR)
        self._seek_scale.add_css_class("krypton-mini-scale")
        self._seek_scale.connect("change-value", self._handle_seek_change_value)
        self._bind_seek_drag_controllers()

        self._total_lbl = Gtk.Label(label="00:00", width_chars=5, xalign=0)
        self._total_lbl.set_direction(Gtk.TextDirection.LTR)
        self._total_lbl.add_css_class("numeric")
        self._total_lbl.add_css_class("krypton-mini-time")

        seek_row.append(self._elapsed_lbl)
        seek_row.append(self._seek_scale)
        seek_row.append(self._total_lbl)
        card.append(seek_row)

        # Main controls row using CenterBox so transport remains dead-center
        main_row = Gtk.CenterBox(orientation=Gtk.Orientation.HORIZONTAL, hexpand=True)

        # Left: Expand button + clipped rounded artwork + clickable Track Info
        left_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, valign=Gtk.Align.CENTER)
        expand_btn = Gtk.Button(
            icon_name="krypton-chevron-up-symbolic",
            tooltip_text=_("Expand Full Player"),
            valign=Gtk.Align.CENTER,
        )
        expand_btn.add_css_class("flat")
        expand_btn.add_css_class("circular")
        expand_btn.connect("clicked", lambda *_: self._on_expand())
        left_box.append(expand_btn)

        thumb_overlay = Gtk.Overlay(width_request=48, height_request=48, hexpand=False, vexpand=False)
        self._thumb_icon = Gtk.Image(
            icon_name="krypton-audio-x-generic-symbolic",
            pixel_size=22,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        self._thumb_icon.set_opacity(0.65)
        thumb_overlay.set_child(self._thumb_icon)

        self._thumb_pic = Gtk.Picture(
            can_shrink=True,
            content_fit=Gtk.ContentFit.COVER,
            width_request=48,
            height_request=48,
            visible=False,
        )
        thumb_overlay.add_overlay(self._thumb_pic)

        art_frame = Gtk.Frame(
            child=thumb_overlay,
            width_request=48,
            height_request=48,
            hexpand=False,
            vexpand=False,
            valign=Gtk.Align.CENTER,
            overflow=Gtk.Overflow.HIDDEN,
        )
        art_frame.add_css_class("krypton-sb-frame")
        art_frame.add_css_class("krypton-mini-thumb-wrap")
        art_frame.set_cursor_from_name("pointer")
        art_tap = Gtk.GestureClick(button=1)
        art_tap.connect("released", lambda _g, n, _x, _y: self._on_expand() if n >= 1 else None)
        art_frame.add_controller(art_tap)
        left_box.append(art_frame)

        info_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=1, valign=Gtk.Align.CENTER)
        info_box.set_cursor_from_name("pointer")
        self._title_lbl = Gtk.Label(
            label=_("Not Playing"),
            xalign=0,
            max_width_chars=24,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._title_lbl.add_css_class("heading")
        self._sub_lbl = Gtk.Label(
            label="",
            xalign=0,
            max_width_chars=24,
            ellipsize=Pango.EllipsizeMode.END,
        )
        self._sub_lbl.add_css_class("krypton-sb-sub")
        info_box.append(self._title_lbl)
        info_box.append(self._sub_lbl)
        info_tap = Gtk.GestureClick(button=1)
        info_tap.connect("released", lambda _g, n, _x, _y: self._on_expand() if n >= 1 else None)
        info_box.add_controller(info_tap)
        left_box.append(info_box)
        main_row.set_start_widget(left_box)

        # Center: Dead-center Prev + circular Play/Pause CTA + Next
        transport = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=4, valign=Gtk.Align.CENTER)
        self._prev_btn = Gtk.Button(
            icon_name="krypton-skip-backward-symbolic",
            tooltip_text=_("Previous"),
            valign=Gtk.Align.CENTER,
        )
        self._prev_btn.add_css_class("flat")
        self._prev_btn.add_css_class("circular")
        self._prev_btn.connect("clicked", lambda *_: on_prev())

        self._play_btn = Gtk.Button(
            icon_name="krypton-playback-start-symbolic",
            tooltip_text=_("Play / Pause"),
            valign=Gtk.Align.CENTER,
        )
        self._play_btn.add_css_class("circular")
        self._play_btn.add_css_class("suggested-action")
        self._play_btn.add_css_class("krypton-mini-play-btn")
        self._play_btn.connect("clicked", lambda *_: on_play_pause())

        self._next_btn = Gtk.Button(
            icon_name="krypton-skip-forward-symbolic",
            tooltip_text=_("Next"),
            valign=Gtk.Align.CENTER,
        )
        self._next_btn.add_css_class("flat")
        self._next_btn.add_css_class("circular")
        self._next_btn.connect("clicked", lambda *_: on_next())

        transport.append(self._prev_btn)
        transport.append(self._play_btn)
        transport.append(self._next_btn)
        main_row.set_center_widget(transport)

        # Right: Mute + 0..150 Vol slider (with scroll wheel) + Queue + Stop
        right_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=4, valign=Gtk.Align.CENTER)

        vol_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=4, valign=Gtk.Align.CENTER)
        self._mute_btn = Gtk.Button(
            icon_name="krypton-volume-max-symbolic",
            tooltip_text=_("Mute"),
            valign=Gtk.Align.CENTER,
        )
        self._mute_btn.add_css_class("flat")
        self._mute_btn.add_css_class("circular")
        self._mute_btn.connect("clicked", lambda *_: on_toggle_mute())
        vol_box.append(self._mute_btn)

        self._vol_adj = Gtk.Adjustment(value=100, lower=0, upper=150, step_increment=5, page_increment=10)
        self._vol_scale = Gtk.Scale(
            orientation=Gtk.Orientation.HORIZONTAL,
            adjustment=self._vol_adj,
            width_request=72,
            draw_value=False,
        )
        self._vol_scale.set_direction(Gtk.TextDirection.LTR)
        self._vol_scale.add_css_class("krypton-mini-scale")
        self._vol_scale.connect("value-changed", self._handle_vol_changed)
        vol_box.append(self._vol_scale)

        vol_scroll = Gtk.EventControllerScroll.new(Gtk.EventControllerScrollFlags.VERTICAL)
        vol_scroll.connect("scroll", self._on_vol_scroll)
        vol_box.add_controller(vol_scroll)
        right_box.append(vol_box)

        queue_btn = Gtk.Button(
            icon_name="krypton-queue-symbolic",
            tooltip_text=_("Play Queue"),
            valign=Gtk.Align.CENTER,
        )
        queue_btn.add_css_class("flat")
        queue_btn.add_css_class("circular")
        queue_btn.connect("clicked", lambda *_: on_open_queue())
        right_box.append(queue_btn)

        stop_btn = Gtk.Button(
            icon_name="krypton-close-symbolic",
            tooltip_text=_("Stop and Close Mini-Player"),
            valign=Gtk.Align.CENTER,
        )
        stop_btn.add_css_class("flat")
        stop_btn.add_css_class("circular")
        stop_btn.connect("clicked", lambda *_: on_stop())
        right_box.append(stop_btn)

        main_row.set_end_widget(right_box)
        card.append(main_row)

        # Wrap glass card with bottom 2px gradient hairline progress strip (MiniPlayer.kt style)
        card_overlay = Gtk.Overlay(hexpand=True)
        card_overlay.set_child(card)

        self._progress_bar = Gtk.ProgressBar(
            fraction=0.0,
            valign=Gtk.Align.END,
            hexpand=True,
            can_target=False,
            can_focus=False,
        )
        self._progress_bar.set_direction(Gtk.TextDirection.LTR)
        self._progress_bar.set_margin_start(22)
        self._progress_bar.set_margin_end(22)
        self._progress_bar.set_margin_bottom(1)
        self._progress_bar.add_css_class("krypton-mini-progress-bar")
        card_overlay.add_overlay(self._progress_bar)

        clamp = Adw.Clamp(maximum_size=820, tightening_threshold=560, hexpand=True, child=card_overlay)
        self.append(clamp)
        self.connect("destroy", self._on_destroy)

    def _on_destroy(self, *_args) -> None:
        if self._seek_timer_id:
            GLib.source_remove(self._seek_timer_id)
            self._seek_timer_id = 0

    def _bind_seek_drag_controllers(self) -> None:
        for ctrl in self._seek_scale.observe_controllers():
            if isinstance(ctrl, Gtk.GestureDrag):
                ctrl.connect("drag-begin", self._on_seek_drag_begin)
                ctrl.connect("drag-end", self._on_seek_drag_end)
                ctrl.connect("cancel", self._on_seek_drag_cancel)
        click = Gtk.GestureClick(button=1)
        click.set_propagation_phase(Gtk.PropagationPhase.CAPTURE)
        click.connect("pressed", self._on_seek_drag_begin)
        click.connect("released", self._on_seek_drag_end)
        click.connect("cancel", self._on_seek_drag_cancel)
        self._seek_scale.add_controller(click)

    def _on_seek_drag_begin(self, *_args) -> None:
        if self._duration <= 0:
            return
        self._user_dragging = True
        self._pending_seek = None

    def _on_seek_drag_end(self, *_args) -> None:
        if not self._user_dragging:
            return
        self._user_dragging = False
        if self._seek_timer_id:
            GLib.source_remove(self._seek_timer_id)
            self._seek_timer_id = 0
        target = self._pending_seek if self._pending_seek is not None else self._seek_adj.get_value()
        self._pending_seek = None
        if self._duration > 0:
            self._on_seek(max(0.0, min(self._duration, float(target))))

    def _on_seek_drag_cancel(self, *_args) -> None:
        self._user_dragging = False
        self._pending_seek = None
        if self._seek_timer_id:
            GLib.source_remove(self._seek_timer_id)
            self._seek_timer_id = 0

    def _flush_throttled_seek(self) -> bool:
        self._seek_timer_id = 0
        target = self._pending_seek
        self._pending_seek = None
        if target is not None and self._duration > 0:
            self._on_seek(max(0.0, min(self._duration, float(target))))
        return GLib.SOURCE_REMOVE

    def _handle_seek_change_value(self, _scale: Gtk.Scale, _scroll_type: Gtk.ScrollType, value: float) -> bool:
        if self._duration <= 0:
            return True
        clamped = max(0.0, min(self._duration, float(value)))
        self._elapsed_lbl.set_label(format_duration(clamped) or "00:00")
        self._progress_bar.set_fraction(clamped / self._duration)
        self._pending_seek = clamped
        if not self._seek_timer_id:
            self._seek_timer_id = GLib.timeout_add(90, self._flush_throttled_seek)
        return False

    def _handle_vol_changed(self, scale: Gtk.Scale) -> None:
        if not self._syncing_vol:
            self._on_volume_change(scale.get_value())

    def _on_vol_scroll(self, controller: Gtk.EventControllerScroll, _dx: float, dy: float) -> bool:
        event = controller.get_current_event()
        step = dy * 5.0
        if event is not None:
            direction = event.get_direction()
            rel_dir = event.get_relative_direction()
            if direction == Gdk.ScrollDirection.SMOOTH:
                step = dy * 2.0
            if rel_dir == Gdk.ScrollRelativeDirection.INVERTED:
                step = -step
        new_vol = max(0.0, min(150.0, self._vol_adj.get_value() - step))
        self._vol_adj.set_value(new_vol)
        return True

    def _clear_artwork(self) -> None:
        self._thumb_pic.set_paintable(None)
        self._thumb_pic.set_visible(False)
        self._thumb_icon.set_visible(True)

    def _apply_artwork_path(self, img_path: str) -> bool:
        if not img_path:
            return False
        if set_picture_from_path(self._thumb_pic, img_path, 96, 96):
            self._thumb_pic.set_visible(True)
            self._thumb_icon.set_visible(False)
            return True
        return False

    def _load_local_artwork_async(self, path: str, title: str, is_video: bool, gen: int) -> None:
        ext = os.path.splitext(path)[1].lower()
        use_audio_probe = (ext in AUDIO_EXTENSIONS) or (not is_video)

        def _worker() -> None:
            art_path = ""
            try:
                st = os.stat(path)
                if use_audio_probe:
                    item = LocalAudioItem(
                        path=path,
                        title=title,
                        artist="Unknown Artist",
                        album="",
                        track_num=0,
                        filename=os.path.basename(path),
                        folder_path=os.path.dirname(path),
                        ext=ext,
                        size=st.st_size,
                        mtime=st.st_mtime,
                    )
                    _dur, _t, _a, _alb, _trk, art_path = probe_and_cover_art(item)
                else:
                    item_v = LocalVideoItem(
                        path=path,
                        title=title,
                        filename=os.path.basename(path),
                        folder_path=os.path.dirname(path),
                        folder_name=os.path.basename(os.path.dirname(path)),
                        ext=ext,
                        size=st.st_size,
                        mtime=st.st_mtime,
                    )
                    _dur, _w, _h, art_path = probe_and_thumbnail(item_v)
            except Exception:
                art_path = ""

            if not art_path:
                return

            def _apply() -> bool:
                if gen != self._art_gen or self.get_parent() is None:
                    return False
                self._apply_artwork_path(art_path)
                return False

            GLib.idle_add(_apply)

        _IMAGE_POOL.submit(_worker)

    def set_prev_next_sensitive(self, can_prev: bool, can_next: bool) -> None:
        self._prev_btn.set_sensitive(bool(can_prev))
        self._next_btn.set_sensitive(bool(can_next))

    def set_artwork_url(self, url: str) -> None:
        clean = (url or "").strip()
        if clean == self._last_artwork_url:
            return
        self._last_artwork_url = clean
        self._art_gen += 1
        gen = self._art_gen
        if not clean:
            if not self._last_path:
                self._clear_artwork()
            return
        self._clear_artwork()
        load_image_source_async(
            clean,
            self._thumb_pic,
            self._thumb_icon,
            96,
            lambda: gen == self._art_gen,
        )

    def reset(self) -> None:
        self._art_gen += 1
        self._last_path = ""
        self._last_artwork_url = ""
        self._user_dragging = False
        self._pending_seek = None
        if self._seek_timer_id:
            GLib.source_remove(self._seek_timer_id)
            self._seek_timer_id = 0
        self._title_lbl.set_label(_("Not Playing"))
        self._sub_lbl.set_label("")
        self._clear_artwork()
        self.update_position(0.0, 0.0)

    def update_media_info(
        self,
        path: str,
        title: str,
        subtitle: str,
        is_video: bool,
        artwork_url: str = "",
    ) -> None:
        clean_path = (path or "").strip()
        clean_art = (artwork_url or "").strip()

        self._title_lbl.set_label(title or os.path.splitext(os.path.basename(clean_path))[0] or _("Playing"))
        self._sub_lbl.set_label(subtitle)
        self._thumb_icon.set_from_icon_name(
            "krypton-video-x-generic-symbolic" if is_video else "krypton-audio-x-generic-symbolic"
        )

        if not clean_path and not clean_art:
            if self._last_path or self._last_artwork_url:
                self._art_gen += 1
                self._last_path = ""
                self._last_artwork_url = ""
                self._clear_artwork()
            return

        path_changed = clean_path != self._last_path
        art_changed = clean_art != self._last_artwork_url
        if not path_changed and not art_changed:
            return

        self._last_path = clean_path
        self._last_artwork_url = clean_art
        self._art_gen += 1
        gen = self._art_gen
        self._clear_artwork()

        if clean_art:
            load_image_source_async(
                clean_art,
                self._thumb_pic,
                self._thumb_icon,
                96,
                lambda: gen == self._art_gen,
            )
            return

        if clean_path and os.path.exists(clean_path):
            loaded = False
            try:
                st = os.stat(clean_path)
                thumb = thumbnail_cache_path(clean_path, st.st_size, st.st_mtime)
                loaded = self._apply_artwork_path(thumb)
            except OSError:
                loaded = False
            if not loaded:
                self._load_local_artwork_async(clean_path, title, is_video, gen)

    def update_playback(self, paused: bool) -> None:
        self._play_btn.set_icon_name(
            "krypton-playback-start-symbolic" if paused else "krypton-playback-pause-symbolic"
        )

    def update_position(self, pos: float, duration: float) -> None:
        if duration <= 0:
            self._duration = 0.0
            self._seek_scale.set_sensitive(False)
            if not self._user_dragging:
                self._seek_adj.set_upper(1.0)
                self._seek_adj.set_value(0.0)
                self._elapsed_lbl.set_label("00:00")
                self._total_lbl.set_label("00:00")
                self._progress_bar.set_fraction(0.0)
            return

        self._duration = float(duration)
        self._seek_scale.set_sensitive(True)
        self._seek_adj.set_upper(self._duration)
        self._total_lbl.set_label(format_duration(self._duration) or "00:00")
        if self._user_dragging:
            return

        clamped = max(0.0, min(self._duration, float(pos)))
        self._elapsed_lbl.set_label(format_duration(clamped) or "00:00")
        self._seek_adj.set_value(clamped)
        self._progress_bar.set_fraction(clamped / self._duration)

    def update_volume(self, vol: float, muted: bool) -> None:
        clamped_vol = max(0.0, min(150.0, float(vol)))
        self._syncing_vol = True
        self._vol_adj.set_value(clamped_vol)
        self._syncing_vol = False

        if muted or clamped_vol <= 0:
            icon = "krypton-volume-mute-symbolic"
        elif clamped_vol < 33:
            icon = "krypton-volume-low-symbolic"
        elif clamped_vol < 66:
            icon = "krypton-volume-mid-symbolic"
        elif clamped_vol <= 100.5:
            icon = "krypton-volume-max-symbolic"
        else:
            icon = "krypton-volume-overamp-symbolic"
        self._mute_btn.set_icon_name(icon)
