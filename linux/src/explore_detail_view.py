# explore_detail_view.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

"""Netflix + TMDb blended cards, full-bleed detail dialog, poster gallery, and artist view."""

from __future__ import annotations

import threading
from concurrent.futures import ThreadPoolExecutor
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, Gdk, GLib, Gtk, Pango

from .api_client import (
    ExploreApiClient,
    ExploreImageAsset,
    ExploreMediaDetail,
    ExploreMediaItem,
    ExplorePersonDetail,
    fetch_cached_image,
)


def _launch_external_url(parent: Gtk.Window | None, url: str) -> None:
    if not url:
        return
    try:
        launcher = Gtk.UriLauncher.new(url)
        launcher.launch(parent, None, None, None)
    except Exception:
        pass


def load_picture_async(
    pool: ThreadPoolExecutor,
    url: str,
    headers: dict[str, str] | None,
    pic: Gtk.Picture,
    stack: Gtk.Stack | None = None,
    show_widget: Gtk.Widget | None = None,
    fallback_widget: Gtk.Widget | None = None,
) -> None:
    """Fetch remote image on pool thread and assign texture safely on main loop."""
    if not url:
        return

    def _job() -> None:
        path = fetch_cached_image(url, headers=headers)
        if not path:
            return

        def _apply() -> bool:
            try:
                if pic.get_parent() is None and stack is None:
                    return False
                tex = Gdk.Texture.new_from_filename(path)
                pic.set_paintable(tex)
                if stack is not None:
                    stack.set_visible_child_name("pic")
                if show_widget is not None:
                    show_widget.set_visible(True)
                if fallback_widget is not None:
                    fallback_widget.set_visible(False)
            except GLib.Error:
                pass
            return False

        GLib.idle_add(_apply)

    pool.submit(_job)


def _attach_primary_click(widget: Gtk.Widget, callback: Callable[[], None]) -> None:
    tap = Gtk.GestureClick(button=1)
    tap.connect("released", lambda _g, n, _x, _y: callback() if n >= 1 else None)
    widget.add_controller(tap)


def build_media_poster_card(
    item: ExploreMediaItem,
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    on_activate: Callable[[ExploreMediaItem], None],
    width: int = 152,
    height: int = 224,
) -> Gtk.Box:
    """Build Netflix + TMDb 2:3 poster tile with corner rating pill and hover highlight."""
    card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
    card.add_css_class("krypton-netflix-card")
    card.set_size_request(width + 12, -1)

    overlay = Gtk.Overlay()
    frame = Gtk.Frame()
    frame.add_css_class("krypton-poster-well")
    frame.set_overflow(Gtk.Overflow.HIDDEN)
    frame.set_size_request(width, height)

    poster_stack = Gtk.Stack()
    ph = Gtk.Image.new_from_icon_name("krypton-video-x-generic-symbolic")
    ph.set_pixel_size(34)
    poster_stack.add_named(ph, "icon")

    pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
    poster_stack.add_named(pic, "pic")
    frame.set_child(poster_stack)
    overlay.set_child(frame)

    kind_badge = Gtk.Label(label=_("SERIES") if item.media_type == "tv" else _("MOVIE"))
    kind_badge.add_css_class("krypton-kind-badge")
    kind_badge.set_halign(Gtk.Align.START)
    kind_badge.set_valign(Gtk.Align.START)
    kind_badge.set_margin_top(8)
    kind_badge.set_margin_start(8)
    overlay.add_overlay(kind_badge)

    if item.rating > 0:
        score = Gtk.Label(label=f"★ {item.rating:.1f}")
        score.add_css_class("krypton-score-badge")
        score.set_halign(Gtk.Align.END)
        score.set_valign(Gtk.Align.END)
        score.set_margin_bottom(8)
        score.set_margin_end(8)
        overlay.add_overlay(score)

    card.append(overlay)

    title_lbl = Gtk.Label(
        label=item.title,
        xalign=0,
        max_width_chars=17,
        lines=2,
        wrap=True,
        ellipsize=Pango.EllipsizeMode.END,
    )
    title_lbl.add_css_class("heading")
    card.append(title_lbl)

    meta_parts = []
    if item.year:
        meta_parts.append(item.year)
    meta_parts.append(_("TV") if item.media_type == "tv" else _("Movie"))
    meta_lbl = Gtk.Label(
        label=" • ".join(meta_parts),
        xalign=0,
        ellipsize=Pango.EllipsizeMode.END,
    )
    meta_lbl.add_css_class("caption")
    meta_lbl.add_css_class("dim-label")
    card.append(meta_lbl)

    _attach_primary_click(card, lambda: on_activate(item))

    if item.poster_url:
        load_picture_async(pool, item.poster_url, headers, pic, stack=poster_stack)
    return card


def build_artist_card(
    name: str,
    subtitle: str,
    image_url: str,
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    on_activate: Callable[[], None] | None = None,
    width: int = 136,
    height: int = 176,
) -> Gtk.Box:
    """Build clickable TMDb-style portrait card for cast members and popular artists."""
    card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
    card.add_css_class("krypton-actor-card")
    card.set_size_request(width + 14, -1)

    frame = Gtk.Frame()
    frame.add_css_class("krypton-poster-well")
    frame.set_overflow(Gtk.Overflow.HIDDEN)
    frame.set_size_request(width, height)

    stack = Gtk.Stack()
    ph = Gtk.Image.new_from_icon_name("krypton-person-symbolic")
    ph.set_pixel_size(38)
    stack.add_named(ph, "icon")

    pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
    stack.add_named(pic, "pic")
    frame.set_child(stack)
    card.append(frame)

    name_lbl = Gtk.Label(
        label=name,
        xalign=0,
        max_width_chars=15,
        lines=1,
        ellipsize=Pango.EllipsizeMode.END,
    )
    name_lbl.add_css_class("heading")
    card.append(name_lbl)

    if subtitle:
        sub_lbl = Gtk.Label(
            label=subtitle,
            xalign=0,
            max_width_chars=16,
            lines=1,
            ellipsize=Pango.EllipsizeMode.END,
        )
        sub_lbl.add_css_class("caption")
        sub_lbl.add_css_class("dim-label")
        card.append(sub_lbl)

    if on_activate is not None:
        _attach_primary_click(card, on_activate)
    if image_url:
        load_picture_async(pool, image_url, headers, pic, stack=stack)
    return card


def open_poster_lightbox(
    parent_win: Gtk.Window | None,
    asset: ExploreImageAsset,
    title: str,
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
) -> None:
    """Present high-resolution TMDb poster/backdrop/portrait lightbox preview."""
    is_backdrop = asset.kind == "backdrop"
    dlg = Adw.Dialog(
        title=title or _("Poster Preview"),
        content_width=860 if is_backdrop else 560,
        content_height=560 if is_backdrop else 760,
    )
    toolbar = Adw.ToolbarView()
    header = Adw.HeaderBar()
    meta_txt = []
    if asset.width and asset.height:
        meta_txt.append(f"{asset.width} × {asset.height}")
    if asset.lang:
        meta_txt.append(asset.lang.upper())
    if meta_txt:
        badge = Gtk.Label(label=" • ".join(meta_txt))
        badge.add_css_class("krypton-tmdb-chip")
        header.pack_start(badge)

    toolbar.add_top_bar(header)
    box = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        vexpand=True,
        hexpand=True,
        margin_top=8,
        margin_bottom=14,
        margin_start=14,
        margin_end=14,
    )
    pic = Gtk.Picture(content_fit=Gtk.ContentFit.CONTAIN, vexpand=True, hexpand=True)
    box.append(pic)
    toolbar.set_content(box)
    dlg.set_child(toolbar)
    dlg.present(parent_win)

    load_picture_async(pool, asset.full_url or asset.url, headers, pic)


def _make_section_header(title: str, count: int | None = None) -> Gtk.Box:
    row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
    lbl = Gtk.Label(label=title, xalign=0, hexpand=True)
    lbl.add_css_class("krypton-shelf-title")
    row.append(lbl)
    if count is not None and count > 0:
        cnt = Gtk.Label(label=str(count))
        cnt.add_css_class("krypton-tmdb-chip")
        row.append(cnt)
    return row


def open_artist_dialog(
    parent_win: Gtk.Window | None,
    person_id: str,
    name_hint: str,
    build_client_fn: Callable[[], ExploreApiClient],
    pool: ThreadPoolExecutor,
) -> None:
    """Open TMDb Artist Profile page showing portrait, bio, Known For posters, and gallery."""
    dlg = Adw.Dialog(
        title=name_hint or _("Artist Profile"),
        content_width=820,
        content_height=640,
    )
    toolbar = Adw.ToolbarView()
    header = Adw.HeaderBar()
    toolbar.add_top_bar(header)

    stack = Gtk.Stack(vexpand=True, hexpand=True)
    sp_box = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=12,
        halign=Gtk.Align.CENTER,
        valign=Gtk.Align.CENTER,
    )
    sp = Adw.Spinner()
    sp.set_size_request(36, 36)
    sp_box.append(sp)
    sp_box.append(Gtk.Label(label=_("Loading artist profile from TMDb…")))
    stack.add_named(sp_box, "loading")

    scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
    scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
    content = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=18,
        margin_top=18,
        margin_bottom=26,
        margin_start=22,
        margin_end=22,
    )
    scroll.set_child(content)
    stack.add_named(scroll, "content")

    toolbar.set_content(stack)
    dlg.set_child(toolbar)
    dlg.present(parent_win)

    client = build_client_fn()
    headers = {"X-Arch-Client-Key": client.client_key} if client.client_key else None

    def _worker() -> None:
        try:
            person = client.fetch_person_detail(person_id)
            GLib.idle_add(_populate, person, None)
        except Exception as err:
            GLib.idle_add(_populate, None, str(err))

    def _populate(person: ExplorePersonDetail | None, err_msg: str | None) -> bool:
        if err_msg or person is None:
            err = Gtk.Label(label=err_msg or _("Failed to load artist details"), wrap=True)
            err.add_css_class("error")
            content.append(err)
            stack.set_visible_child_name("content")
            return False

        dlg.set_title(person.name)

        top = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=22)

        # Left column: Portrait + Personal Info card
        left = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12)
        left.set_size_request(210, -1)

        p_frame = Gtk.Frame()
        p_frame.add_css_class("krypton-poster-well")
        p_frame.set_overflow(Gtk.Overflow.HIDDEN)
        p_frame.set_size_request(210, 290)
        p_stack = Gtk.Stack()
        ph = Gtk.Image.new_from_icon_name("krypton-person-symbolic")
        ph.set_pixel_size(56)
        p_stack.add_named(ph, "icon")
        p_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
        p_stack.add_named(p_pic, "pic")
        p_frame.set_child(p_stack)
        left.append(p_frame)
        if person.profile_url:
            load_picture_async(pool, person.profile_url, headers, p_pic, stack=p_stack)

        info_card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8)
        info_card.add_css_class("krypton-tmdb-meta-card")
        pi_hdr = Gtk.Label(label=_("Personal Info"), xalign=0)
        pi_hdr.add_css_class("heading")
        info_card.append(pi_hdr)

        for label_k, val_k in (
            (_("Known For"), person.department),
            (_("Known Credits"), str(person.credits_count) if person.credits_count else ""),
            (_("Birthday"), person.birthday),
            (_("Place of Birth"), person.place_of_birth),
        ):
            if not val_k:
                continue
            row_b = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
            k_lbl = Gtk.Label(label=label_k, xalign=0)
            k_lbl.add_css_class("caption")
            k_lbl.add_css_class("dim-label")
            v_lbl = Gtk.Label(label=val_k, xalign=0, wrap=True, max_width_chars=24)
            v_lbl.add_css_class("caption-heading")
            row_b.append(k_lbl)
            row_b.append(v_lbl)
            info_card.append(row_b)

        tmdb_btn = Gtk.Button(label=_("Open on TMDb"))
        tmdb_btn.add_css_class("pill")
        tmdb_btn.connect(
            "clicked",
            lambda *_: _launch_external_url(
                parent_win,
                f"https://www.themoviedb.org/person/{person.person_id}",
            ),
        )
        left.append(info_card)
        left.append(tmdb_btn)
        top.append(left)

        # Right column: Name + Bio + Known For
        right = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12, hexpand=True)
        name_lbl = Gtk.Label(label=person.name, xalign=0, wrap=True)
        name_lbl.add_css_class("title-1")
        right.append(name_lbl)

        if person.also_known_as:
            aka_wrap = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
            for alias in person.also_known_as[:3]:
                chip = Gtk.Label(label=alias)
                chip.add_css_class("krypton-tmdb-chip")
                aka_wrap.append(chip)
            right.append(aka_wrap)

        bio_hdr = Gtk.Label(label=_("Biography"), xalign=0)
        bio_hdr.add_css_class("heading")
        right.append(bio_hdr)

        bio_lbl = Gtk.Label(
            label=person.biography or _("No biography available on TMDb."),
            xalign=0,
            wrap=True,
            selectable=True,
        )
        right.append(bio_lbl)

        if person.known_for:
            right.append(_make_section_header(_("Known For"), len(person.known_for)))
            kf_scroll = Gtk.ScrolledWindow(hexpand=True)
            kf_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
            kf_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12, margin_bottom=6)
            for work in person.known_for:
                kf_box.append(
                    build_media_poster_card(
                        work,
                        headers,
                        pool,
                        on_activate=lambda it: open_title_detail_dialog(
                            parent_win, it, build_client_fn, pool
                        ),
                        width=132,
                        height=194,
                    )
                )
            kf_scroll.set_child(kf_box)
            right.append(kf_scroll)

        top.append(right)
        content.append(top)

        if person.images:
            content.append(_make_section_header(_("Artist Photos"), len(person.images)))
            img_scroll = Gtk.ScrolledWindow(hexpand=True)
            img_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
            img_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10, margin_bottom=6)
            for asset in person.images:
                tile = Gtk.Frame()
                tile.add_css_class("krypton-poster-well")
                tile.set_overflow(Gtk.Overflow.HIDDEN)
                tile.set_size_request(112, 160)
                t_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
                tile.set_child(t_pic)
                _attach_primary_click(
                    tile,
                    lambda a=asset: open_poster_lightbox(parent_win, a, person.name, headers, pool),
                )
                load_picture_async(pool, asset.url, headers, t_pic)
                img_box.append(tile)
            img_scroll.set_child(img_box)
            content.append(img_scroll)

        stack.set_visible_child_name("content")
        return False

    threading.Thread(target=_worker, daemon=True, name="krypton-explore-artist").start()


def open_title_detail_dialog(
    parent_win: Gtk.Window | None,
    item: ExploreMediaItem,
    build_client_fn: Callable[[], ExploreApiClient],
    pool: ThreadPoolExecutor,
) -> None:
    """Open Netflix + TMDb blended cinema detail dialog with ClearLogo, Cast, and Posters."""
    dialog = Adw.Dialog(
        title=item.title,
        content_width=880,
        content_height=680,
    )
    toolbar_view = Adw.ToolbarView()
    toolbar_view.add_top_bar(Adw.HeaderBar())

    stack = Gtk.Stack(vexpand=True, hexpand=True)
    spinner_box = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=12,
        halign=Gtk.Align.CENTER,
        valign=Gtk.Align.CENTER,
    )
    sp = Adw.Spinner()
    sp.set_size_request(36, 36)
    spinner_box.append(sp)
    spinner_box.append(Gtk.Label(label=_("Loading details, logos & TMDb posters…")))
    stack.add_named(spinner_box, "loading")

    detail_scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
    detail_scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
    detail_root = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
    detail_scroll.set_child(detail_root)
    stack.add_named(detail_scroll, "content")

    toolbar_view.set_content(stack)
    dialog.set_child(toolbar_view)
    dialog.present(parent_win)

    client = build_client_fn()
    headers = {"X-Arch-Client-Key": client.client_key} if client.client_key else None

    def worker() -> None:
        try:
            detail = client.fetch_detail(item.item_id, item.media_type)
            GLib.idle_add(populate_detail, detail, None)
        except Exception as err:
            GLib.idle_add(populate_detail, None, str(err))

    def populate_detail(detail: ExploreMediaDetail | None, err_msg: str | None) -> bool:
        if err_msg or detail is None:
            err_lbl = Gtk.Label(
                label=err_msg or _("Failed loading details"),
                wrap=True,
                margin_top=24,
                margin_start=24,
                margin_end=24,
            )
            err_lbl.add_css_class("error")
            detail_root.append(err_lbl)
            stack.set_visible_child_name("content")
            return False

        # 1. Full-Bleed Netflix Cinema Hero Banner + Official API ClearLogo PNG
        hero_overlay = Gtk.Overlay()
        hero_overlay.set_size_request(-1, 310)
        hero_overlay.set_overflow(Gtk.Overflow.HIDDEN)

        hero_bg_box = Gtk.Box(hexpand=True, vexpand=True)
        hero_bg_box.set_size_request(-1, 310)
        hero_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER, hexpand=True, vexpand=True)
        hero_bg_box.append(hero_pic)
        hero_overlay.set_child(hero_bg_box)

        bg_url = detail.backdrop_url or detail.poster_url
        if bg_url:
            load_picture_async(pool, bg_url, headers, hero_pic)

        scrim = Gtk.Box(hexpand=True, vexpand=True)
        scrim.add_css_class("krypton-hero-detail-scrim")
        hero_overlay.add_overlay(scrim)

        hero_fg = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=18,
            valign=Gtk.Align.END,
            margin_top=18,
            margin_bottom=18,
            margin_start=22,
            margin_end=22,
        )

        # Mini Poster well beside logo
        p_frame = Gtk.Frame()
        p_frame.add_css_class("krypton-poster-well")
        p_frame.set_overflow(Gtk.Overflow.HIDDEN)
        p_frame.set_size_request(116, 172)
        p_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
        p_frame.set_child(p_pic)
        if detail.poster_url:
            load_picture_async(pool, detail.poster_url, headers, p_pic)
        hero_fg.append(p_frame)

        title_col = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8, valign=Gtk.Align.END, hexpand=True)

        # Prefer API ClearLogo PNG, keeping clean typography fallback until/unless logo loads
        title_fallback = Gtk.Label(label=detail.title, xalign=0, wrap=True)
        title_fallback.add_css_class("krypton-hero-title")
        title_col.append(title_fallback)

        if detail.logo_url:
            logo_pic = Gtk.Picture(content_fit=Gtk.ContentFit.CONTAIN, halign=Gtk.Align.START)
            logo_pic.set_size_request(280, 86)
            logo_pic.set_visible(False)
            title_col.append(logo_pic)
            load_picture_async(
                pool,
                detail.logo_url,
                headers,
                logo_pic,
                show_widget=logo_pic,
                fallback_widget=title_fallback,
            )

        if detail.tagline:
            tg = Gtk.Label(label=detail.tagline, xalign=0, wrap=True)
            tg.add_css_class("krypton-hero-overview")
            title_col.append(tg)

        stats_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        if detail.rating > 0:
            r_lbl = Gtk.Label(label=f"★ {detail.rating:.1f}")
            r_lbl.add_css_class("krypton-tmdb-rating-pill")
            stats_row.append(r_lbl)
        meta_bits = []
        if detail.year:
            meta_bits.append(detail.year)
        if detail.seasons_count > 0:
            meta_bits.append(f"{detail.seasons_count} " + _("Seasons"))
        elif detail.runtime_min > 0:
            meta_bits.append(f"{detail.runtime_min} min")
        if detail.status:
            meta_bits.append(detail.status)
        if meta_bits:
            m_lbl = Gtk.Label(label=" • ".join(meta_bits))
            m_lbl.add_css_class("krypton-tmdb-chip")
            stats_row.append(m_lbl)
        for net_name in detail.network_names[:2]:
            n_lbl = Gtk.Label(label=net_name)
            n_lbl.add_css_class("krypton-tmdb-chip")
            stats_row.append(n_lbl)
        title_col.append(stats_row)

        hero_fg.append(title_col)
        hero_overlay.add_overlay(hero_fg)
        detail_root.append(hero_overlay)

        # 2. Body Sections
        body = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=18,
            margin_top=14,
            margin_bottom=28,
            margin_start=22,
            margin_end=22,
        )

        # Action Pills + Genre Chips
        act_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10)
        if detail.trailer_key:
            tr_btn = Gtk.Button(label=_("Watch Trailer"))
            tr_btn.add_css_class("pill")
            tr_btn.add_css_class("suggested-action")
            tr_btn.connect(
                "clicked",
                lambda *_: _launch_external_url(
                    parent_win, f"https://www.youtube.com/watch?v={detail.trailer_key}"
                ),
            )
            act_row.append(tr_btn)

        if not detail.item_id.startswith("tt"):
            tmdb_kind = "tv" if detail.media_type == "tv" else "movie"
            tb_btn = Gtk.Button(label=_("Open on TMDb"))
            tb_btn.add_css_class("pill")
            tb_btn.connect(
                "clicked",
                lambda *_: _launch_external_url(
                    parent_win, f"https://www.themoviedb.org/{tmdb_kind}/{detail.item_id}"
                ),
            )
            act_row.append(tb_btn)

            posters_btn = Gtk.Button(label=_("Posters Gallery"))
            posters_btn.add_css_class("pill")
            posters_btn.connect(
                "clicked",
                lambda *_: _launch_external_url(
                    parent_win, f"https://www.themoviedb.org/{tmdb_kind}/{detail.item_id}/images/posters"
                ),
            )
            act_row.append(posters_btn)

        for g in detail.genres[:4]:
            gc = Gtk.Label(label=g)
            gc.add_css_class("krypton-tmdb-chip")
            act_row.append(gc)
        body.append(act_row)

        if detail.overview:
            ov = Gtk.Label(label=detail.overview, xalign=0, wrap=True, selectable=True)
            body.append(ov)

        # 3. Clickable Top Billed Cast & Artists Strip -> opens Artist Page!
        if detail.credits:
            body.append(_make_section_header(_("Cast & Artists"), len(detail.credits)))
            cast_scroll = Gtk.ScrolledWindow(hexpand=True)
            cast_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
            cast_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12, margin_bottom=6)
            for c in detail.credits:
                cb = (
                    (lambda pid=c.person_id, nm=c.name: open_artist_dialog(
                        parent_win, pid, nm, build_client_fn, pool
                    ))
                    if c.person_id and not c.person_id.startswith("nm")
                    else None
                )
                cast_box.append(
                    build_artist_card(
                        name=c.name,
                        subtitle=c.role,
                        image_url=c.image_url,
                        headers=headers,
                        pool=pool,
                        on_activate=cb,
                        width=126,
                        height=162,
                    )
                )
            cast_scroll.set_child(cast_box)
            body.append(cast_scroll)

        # 4. TMDb Official Posters Gallery Strip -> click to open full-res Lightbox
        if detail.posters:
            body.append(_make_section_header(_("TMDb Posters"), len(detail.posters)))
            p_scroll = Gtk.ScrolledWindow(hexpand=True)
            p_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
            p_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12, margin_bottom=6)
            for asset in detail.posters:
                tile = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=4)
                tile.add_css_class("krypton-netflix-card")
                tf = Gtk.Frame()
                tf.add_css_class("krypton-poster-well")
                tf.set_overflow(Gtk.Overflow.HIDDEN)
                tf.set_size_request(134, 200)
                t_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
                tf.set_child(t_pic)
                tile.append(tf)

                dim_lbl = Gtk.Label(
                    label=f"{asset.width}×{asset.height}" + (f" · {asset.lang.upper()}" if asset.lang else ""),
                    xalign=0,
                )
                dim_lbl.add_css_class("caption")
                dim_lbl.add_css_class("dim-label")
                tile.append(dim_lbl)

                _attach_primary_click(
                    tile,
                    lambda a=asset: open_poster_lightbox(parent_win, a, detail.title, headers, pool),
                )
                load_picture_async(pool, asset.url, headers, t_pic)
                p_box.append(tile)
            p_scroll.set_child(p_box)
            body.append(p_scroll)

        # 5. Backdrops Strip
        if detail.backdrops:
            body.append(_make_section_header(_("Scene Backdrops"), len(detail.backdrops)))
            b_scroll = Gtk.ScrolledWindow(hexpand=True)
            b_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
            b_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12, margin_bottom=6)
            for asset in detail.backdrops:
                bf = Gtk.Frame()
                bf.add_css_class("krypton-poster-well")
                bf.set_overflow(Gtk.Overflow.HIDDEN)
                bf.set_size_request(248, 140)
                b_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
                bf.set_child(b_pic)
                _attach_primary_click(
                    bf,
                    lambda a=asset: open_poster_lightbox(parent_win, a, detail.title, headers, pool),
                )
                load_picture_async(pool, asset.url, headers, b_pic)
                b_box.append(bf)
            b_scroll.set_child(b_box)
            body.append(b_scroll)

        # 6. More Like This Recommendations Row
        if detail.recommendations:
            body.append(_make_section_header(_("More Like This"), len(detail.recommendations)))
            r_scroll = Gtk.ScrolledWindow(hexpand=True)
            r_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
            r_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12, margin_bottom=6)
            for rec in detail.recommendations:
                r_box.append(
                    build_media_poster_card(
                        rec,
                        headers,
                        pool,
                        on_activate=lambda it: open_title_detail_dialog(
                            parent_win, it, build_client_fn, pool
                        ),
                        width=136,
                        height=202,
                    )
                )
            r_scroll.set_child(r_box)
            body.append(r_scroll)

        detail_root.append(body)
        stack.set_visible_child_name("content")
        return False

    threading.Thread(target=worker, daemon=True, name="krypton-explore-detail").start()
