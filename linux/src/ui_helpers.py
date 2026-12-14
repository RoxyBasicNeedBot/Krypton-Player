# ui_helpers.py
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
import os
import threading
from gettext import gettext as _
from typing import Any, Callable

from gi.repository import Adw, Gdk, GdkPixbuf, Gio, GLib, Gtk, Pango

from .api_client import fetch_cached_image
from .crash_reporting import (
    clear_recent_logs,
    get_app_log_path,
    get_recent_logs,
    scrub_sensitive_text,
)
from .storage import IMAGE_CACHE_DIR


def load_scaled_texture(path: str, width: int, height: int) -> Gdk.Texture | None:
    if not path or not os.path.exists(path):
        return None
    try:
        pixbuf = GdkPixbuf.Pixbuf.new_from_file_at_scale(path, width, height, True)
        if pixbuf is not None:
            return Gdk.Texture.new_for_pixbuf(pixbuf)
    except Exception:
        pass
    return None


def set_picture_from_path(picture: Gtk.Picture, path: str, width: int, height: int) -> bool:
    tex = load_scaled_texture(path, width, height)
    if tex is not None:
        picture.set_paintable(tex)
        ph_icon = getattr(picture, "_ph_icon", None)
        if ph_icon is not None:
            ph_icon.set_visible(False)
        return True
    return False


def pick_folder_dialog(
    parent_win: Gtk.Window | None,
    title: str,
    on_selected: Callable[[str], None],
) -> None:
    """Open native folder chooser and pass resolved filesystem path to callback."""
    dialog = Gtk.FileDialog(title=title, modal=True)

    def _done(dlg: Gtk.FileDialog, res: Gio.AsyncResult) -> None:
        try:
            gfile = dlg.select_folder_finish(res)
            path = gfile.get_path() if gfile else None
            if path and os.path.isdir(path):
                on_selected(os.path.realpath(path))
        except Exception:
            pass

    dialog.select_folder(parent_win, None, _done)


def reveal_in_file_manager(parent_win: Gtk.Window | None, path: str) -> None:
    if not path:
        return
    try:
        launcher = Gtk.FileLauncher.new(Gio.File.new_for_path(path))
        if os.path.isfile(path):
            launcher.open_containing_folder(parent_win, None, None)
        else:
            launcher.launch(parent_win, None, None)
    except Exception:
        pass


def make_page_header(
    title: str,
    actions: list[Gtk.Widget] | None = None,
    leading: list[Gtk.Widget] | None = None,
    subtitle: str = "",
) -> tuple[Gtk.Box, Gtk.Label]:
    """Screenbox & Antigravity-inspired page header strip: bold title + subtitle on left, actions on right."""
    bar = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
    bar.add_css_class("krypton-page-header")

    for w in leading or []:
        w.set_valign(Gtk.Align.CENTER)
        bar.append(w)

    title_col = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=2,
        hexpand=True,
        valign=Gtk.Align.CENTER,
    )
    title_lbl = Gtk.Label(
        label=title,
        xalign=0,
        hexpand=True,
        ellipsize=Pango.EllipsizeMode.END,
    )
    title_lbl.add_css_class("krypton-page-title")
    title_col.append(title_lbl)

    if subtitle:
        sub_lbl = Gtk.Label(
            label=subtitle,
            xalign=0,
            hexpand=True,
            ellipsize=Pango.EllipsizeMode.END,
        )
        sub_lbl.add_css_class("krypton-page-subtitle")
        title_col.append(sub_lbl)

    bar.append(title_col)

    if actions:
        act_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, valign=Gtk.Align.CENTER)
        for w in actions:
            act_box.append(w)
        bar.append(act_box)

    return bar, title_lbl


def make_layout_option_card(
    *,
    icon_name: str,
    title: str,
    subtitle: str,
    active: bool = False,
    on_click: Callable[[], None] | None = None,
) -> Gtk.Button:
    """Interactive hairline bento/selector card inspired by modern dark workspace layouts."""
    btn = Gtk.Button(hexpand=True)
    btn.add_css_class("krypton-layout-card")
    if active:
        btn.add_css_class("krypton-layout-card-active")

    inner = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6, hexpand=True)
    icon = Gtk.Image(icon_name=icon_name, pixel_size=18, halign=Gtk.Align.START)
    icon.add_css_class("krypton-layout-card-icon")
    inner.append(icon)

    t_lbl = Gtk.Label(label=title, xalign=0, ellipsize=Pango.EllipsizeMode.END)
    t_lbl.add_css_class("krypton-layout-card-title")
    inner.append(t_lbl)

    s_lbl = Gtk.Label(
        label=subtitle,
        xalign=0,
        wrap=True,
        wrap_mode=Pango.WrapMode.WORD_CHAR,
        lines=2,
        ellipsize=Pango.EllipsizeMode.END,
    )
    s_lbl.add_css_class("krypton-layout-card-sub")
    inner.append(s_lbl)

    btn.set_child(inner)
    if on_click is not None:
        btn.connect("clicked", lambda *_: on_click())
    return btn


def make_screenbox_card(
    *,
    title: str,
    subtitle: str = "",
    thumb_path: str = "",
    placeholder_icon: str = "krypton-video-placeholder-symbolic",
    badge_text: str = "",
    top_badge_text: str = "",
    top_badge_icon: str = "",
    card_width: int = 232,
    thumb_height: int = 130,
    on_activate: Callable[[], None] | None = None,
    on_play: Callable[[], None] | None = None,
    menu_actions: list[tuple[str, Callable[[], None]]] | None = None,
    circular_thumb: bool = False,
) -> tuple[Gtk.Box, Gtk.Picture]:
    """Reusable fixed-width Screenbox-style CommonGridViewItem card in Krypton monochrome palette."""
    thumb_w = max(120, card_width - 12)
    card = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=6,
        width_request=card_width,
        hexpand=False,
        vexpand=False,
        halign=Gtk.Align.START,
        valign=Gtk.Align.START,
    )
    card.add_css_class("krypton-sb-card")

    # Bounded fixed-size media preview frame (never stretches wider than thumb_w)
    thumb_overlay = Gtk.Overlay(
        width_request=thumb_w,
        height_request=thumb_height,
        hexpand=False,
        vexpand=False,
    )
    thumb_overlay.add_css_class("krypton-sb-thumb-wrap")
    if circular_thumb:
        thumb_overlay.add_css_class("krypton-sb-thumb-round")

    ph_box = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        width_request=thumb_w,
        height_request=thumb_height,
    )
    ph_box.add_css_class("krypton-sb-placeholder")
    ph_icon = Gtk.Image(
        icon_name=placeholder_icon,
        pixel_size=34,
        halign=Gtk.Align.CENTER,
        valign=Gtk.Align.CENTER,
        vexpand=True,
    )
    ph_icon.set_opacity(0.45)
    ph_box.append(ph_icon)
    thumb_overlay.set_child(ph_box)

    pic = Gtk.Picture(
        can_shrink=True,
        content_fit=Gtk.ContentFit.COVER,
        width_request=thumb_w,
        height_request=thumb_height,
    )
    pic._ph_icon = ph_icon  # type: ignore[attr-defined]
    set_picture_from_path(pic, thumb_path, thumb_w * 2, thumb_height * 2)
    thumb_overlay.add_overlay(pic)

    if top_badge_text or top_badge_icon:
        top_pill = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=5,
            halign=Gtk.Align.START,
            valign=Gtk.Align.START,
            margin_start=8,
            margin_top=8,
        )
        top_pill.add_css_class("krypton-top-pill")
        if top_badge_icon:
            top_pill.append(Gtk.Image(icon_name=top_badge_icon, pixel_size=12))
        if top_badge_text:
            top_pill.append(Gtk.Label(label=top_badge_text))
        thumb_overlay.add_overlay(top_pill)

    dur_pill = Gtk.Label(
        label=badge_text or "",
        halign=Gtk.Align.START,
        valign=Gtk.Align.END,
        margin_start=8,
        margin_bottom=8,
        visible=bool(badge_text),
    )
    dur_pill.add_css_class("krypton-dur-pill")
    thumb_overlay.add_overlay(dur_pill)

    if on_play is not None:
        play_btn = Gtk.Button(
            icon_name="krypton-playback-start-symbolic",
            tooltip_text=_("Play"),
            halign=Gtk.Align.END,
            valign=Gtk.Align.END,
            margin_end=8,
            margin_bottom=8,
        )
        play_btn.add_css_class("circular")
        play_btn.add_css_class("krypton-card-play")
        play_btn.connect("clicked", lambda *_: on_play())
        thumb_overlay.add_overlay(play_btn)

    frame = Gtk.Frame(
        child=thumb_overlay,
        width_request=thumb_w,
        height_request=thumb_height,
        hexpand=False,
        vexpand=False,
        halign=Gtk.Align.CENTER,
        overflow=Gtk.Overflow.HIDDEN,
    )
    frame.add_css_class("krypton-sb-frame")
    if circular_thumb:
        frame.add_css_class("krypton-sb-thumb-round")

    # Fixed max character width so long filenames wrap to 2 clean lines inside card_width
    safe_title = (title or "").strip() or _("Untitled")
    char_limit = max(14, (thumb_w - 30) // 8)

    title_row = Gtk.Box(
        orientation=Gtk.Orientation.HORIZONTAL,
        spacing=4,
        width_request=thumb_w,
        hexpand=False,
    )
    title_lbl = Gtk.Label(
        label=safe_title,
        xalign=0,
        yalign=0,
        hexpand=True,
        wrap=True,
        wrap_mode=Pango.WrapMode.WORD_CHAR,
        max_width_chars=char_limit,
        lines=2,
        ellipsize=Pango.EllipsizeMode.END,
        tooltip_text=safe_title,
    )
    title_lbl.add_css_class("krypton-sb-title")
    title_row.append(title_lbl)

    if menu_actions:
        menu_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
        pop = Gtk.Popover()
        for act_label, act_cb in menu_actions:
            item_btn = Gtk.Button(label=act_label, has_frame=False)
            item_btn.add_css_class("krypton-menu-item")

            def _clicked(_b, cb=act_cb, p=pop):
                p.popdown()
                cb()

            item_btn.connect("clicked", _clicked)
            menu_box.append(item_btn)
        pop.set_child(menu_box)

        more_btn = Gtk.MenuButton(
            icon_name="krypton-more-symbolic",
            popover=pop,
            tooltip_text=_("More options"),
            valign=Gtk.Align.START,
        )
        more_btn.add_css_class("flat")
        more_btn.add_css_class("circular")
        more_btn.add_css_class("krypton-more-btn")
        title_row.append(more_btn)

    text_box = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=2,
        width_request=thumb_w,
        hexpand=False,
    )
    text_box.add_css_class("krypton-sb-meta")
    text_box.append(title_row)

    if subtitle:
        sub_lbl = Gtk.Label(
            label=subtitle,
            xalign=0,
            max_width_chars=char_limit + 4,
            ellipsize=Pango.EllipsizeMode.END,
        )
        sub_lbl.add_css_class("krypton-sb-sub")
        text_box.append(sub_lbl)
        pic._sub_lbl = sub_lbl  # type: ignore[attr-defined]
    else:
        pic._sub_lbl = None  # type: ignore[attr-defined]
    pic._dur_pill = dur_pill  # type: ignore[attr-defined]

    card.append(frame)
    card.append(text_box)

    if on_activate is not None:
        tap = Gtk.GestureClick(button=1)
        tap.connect("released", lambda g, n, x, y: on_activate() if n >= 1 else None)
        frame.add_controller(tap)
        lbl_tap = Gtk.GestureClick(button=1)
        lbl_tap.connect("released", lambda g, n, x, y: on_activate() if n >= 1 else None)
        title_lbl.add_controller(lbl_tap)

    return card, pic


def update_screenbox_card(
    pic: Gtk.Picture,
    thumb_path: str,
    width: int,
    height: int,
    badge_text: str = "",
    subtitle: str = "",
) -> None:
    """Update async-loaded thumbnail, duration badge, and subtitle on a card."""
    if thumb_path and pic.get_parent() is not None:
        set_picture_from_path(pic, thumb_path, width, height)
    dur_pill = getattr(pic, "_dur_pill", None)
    if dur_pill is not None and dur_pill.get_parent() is not None and badge_text:
        dur_pill.set_label(badge_text)
        dur_pill.set_visible(True)
    sub_lbl = getattr(pic, "_sub_lbl", None)
    if sub_lbl is not None and sub_lbl.get_parent() is not None and subtitle:
        sub_lbl.set_label(subtitle)


def show_diagnostic_logs_dialog(
    parent_widget: Gtk.Widget | None,
    on_toast: Callable[[str], None] | None = None,
) -> None:
    """Present redacted in-app diagnostic, API, and playback logs dialog."""
    dlg = Adw.Dialog(
        title=_("Diagnostic & API Logs"),
        content_width=760,
        content_height=520,
    )
    toolbar = Adw.ToolbarView()
    header = Adw.HeaderBar()

    refresh_btn = Gtk.Button(label=_("Refresh"))
    clear_btn = Gtk.Button(label=_("Clear"))
    copy_btn = Gtk.Button(label=_("Copy Logs"))
    copy_btn.add_css_class("suggested-action")

    header.pack_start(refresh_btn)
    header.pack_start(clear_btn)
    header.pack_end(copy_btn)
    toolbar.add_top_bar(header)

    body = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=8,
        margin_top=10,
        margin_bottom=12,
        margin_start=12,
        margin_end=12,
    )
    path_lbl = Gtk.Label(
        label=_("Log file: {path}").format(path=scrub_sensitive_text(get_app_log_path())),
        xalign=0,
        ellipsize=Pango.EllipsizeMode.MIDDLE,
    )
    path_lbl.add_css_class("dim-label")
    path_lbl.add_css_class("caption")
    body.append(path_lbl)

    scrolled = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
    text_view = Gtk.TextView(
        editable=False,
        cursor_visible=False,
        monospace=True,
        wrap_mode=Gtk.WrapMode.WORD_CHAR,
        top_margin=8,
        bottom_margin=8,
        left_margin=10,
        right_margin=10,
    )
    buf = text_view.get_buffer()
    scrolled.set_child(text_view)
    frame = Gtk.Frame(vexpand=True, hexpand=True)
    frame.set_child(scrolled)
    body.append(frame)

    def _populate() -> None:
        content = get_recent_logs(400) or _(
            "No diagnostic or API logs recorded yet. Open Explore or Telegram Cloud to record requests."
        )
        buf.set_text(content)
        end_iter = buf.get_end_iter()
        text_view.scroll_to_iter(end_iter, 0.0, False, 0.0, 1.0)

    def _on_copy(_btn: Gtk.Button) -> None:
        start_it, end_it = buf.get_bounds()
        txt = buf.get_text(start_it, end_it, False)
        disp = Gdk.Display.get_default()
        if disp is not None:
            disp.get_clipboard().set(txt)
        copy_btn.set_label(_("Copied"))
        GLib.timeout_add_seconds(
            2,
            lambda: (copy_btn.set_label(_("Copy Logs")), False)[1]
            if copy_btn.get_parent() is not None
            else False,
        )
        if on_toast is not None:
            on_toast(_("Diagnostic logs copied"))

    def _on_clear(_btn: Gtk.Button) -> None:
        clear_recent_logs()
        _populate()
        if on_toast is not None:
            on_toast(_("Diagnostic logs cleared"))

    refresh_btn.connect("clicked", lambda *_: _populate())
    clear_btn.connect("clicked", _on_clear)
    copy_btn.connect("clicked", _on_copy)

    _populate()
    toolbar.set_content(body)
    dlg.set_child(toolbar)
    dlg.present(parent_widget)


def _decode_base64_to_cache(raw: str) -> str | None:
    """Decode a data:image URI or raw base64 string into IMAGE_CACHE_DIR and return its path."""
    if not raw:
        return None
    payload = raw
    if raw.startswith("data:image"):
        if "," not in raw:
            return None
        payload = raw.split(",", 1)[1].strip()
    elif raw.startswith(("http://", "https://", "/")):
        if not (raw.startswith("/9j/") or raw.startswith("iVBOR")):
            return None
    if len(payload) < 32:
        return None

    digest = hashlib.sha256(raw.encode("utf-8", errors="ignore")).hexdigest()[:24]
    dest = os.path.join(IMAGE_CACHE_DIR, f"{digest}.img")
    if os.path.isfile(dest) and os.path.getsize(dest) > 32:
        return dest

    try:
        padded = payload.strip()
        rem = len(padded) % 4
        if rem:
            padded += "=" * (4 - rem)
        data = base64.b64decode(padded, validate=False)
    except Exception:
        return None
    if len(data) < 32:
        return None

    try:
        os.makedirs(IMAGE_CACHE_DIR, exist_ok=True)
        tmp = f"{dest}.{threading.get_ident()}.tmp"
        with open(tmp, "wb") as fh:
            fh.write(data)
        os.replace(tmp, dest)
        return dest
    except OSError:
        return None


def load_texture_from_file_or_cache(
    pic: Gtk.Picture,
    url_or_b64: str,
    pool: Any,
    headers: dict[str, str] | None = None,
    fallback_widget: Gtk.Widget | None = None,
    show_widget: Gtk.Widget | None = None,
    on_loaded: Callable[[Gdk.Texture], None] | None = None,
) -> None:
    """Asynchronously fetch an HTTP URL, base64 image, or local path and apply Gdk.Texture to pic."""
    src = (url_or_b64 or "").strip()
    req_token = object()
    pic._img_req_token = req_token  # type: ignore[attr-defined]
    if not src:
        return

    def _apply(path: str) -> bool:
        if getattr(pic, "_img_req_token", None) is not req_token:
            return False
        if pic.get_parent() is None:
            return False
        tex: Gdk.Texture | None = None
        try:
            tex = Gdk.Texture.new_from_filename(path)
        except GLib.Error:
            try:
                pb = GdkPixbuf.Pixbuf.new_from_file(path)
                if pb is not None:
                    tex = Gdk.Texture.new_for_pixbuf(pb)
            except Exception:
                tex = None
        except Exception:
            tex = None

        if tex is None:
            return False

        pic.set_paintable(tex)
        if show_widget is not None:
            show_widget.set_visible(True)
        if fallback_widget is not None:
            fallback_widget.set_visible(False)
        if on_loaded is not None:
            try:
                on_loaded(tex)
            except Exception:
                pass
        return False

    def _job() -> None:
        path: str | None = None
        try:
            if not src.startswith(("http://", "https://", "data:image")) and os.path.isfile(src):
                path = src
            else:
                path = fetch_cached_image(src, headers=headers)
                if not path:
                    path = _decode_base64_to_cache(src)
        except Exception:
            path = None
        if path and os.path.isfile(path):
            GLib.idle_add(_apply, path)

    if pool is not None:
        try:
            pool.submit(_job)
            return
        except Exception:
            pass
    threading.Thread(target=_job, daemon=True, name="krypton-img-load").start()
