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

import os
from gettext import gettext as _
from typing import Callable

from gi.repository import Gdk, GdkPixbuf, Gio, Gtk, Pango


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
