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
    ExploreCompany,
    ExploreCompanyDetail,
    ExploreEpisode,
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

    pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER, can_shrink=True)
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

    pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER, can_shrink=True)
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


def _make_subpage_header(nav_view: Adw.NavigationView | None) -> Adw.HeaderBar:
    """Create a top bar for pushed NavigationPages without duplicate window controls."""
    if nav_view is not None:
        hdr = Adw.HeaderBar(show_start_title_buttons=False, show_end_title_buttons=False)
        hdr.add_css_class("krypton-detail-header-bar")
        return hdr
    return Adw.HeaderBar()


def _present_explore_page(
    nav_view: Adw.NavigationView | None,
    parent_win: Gtk.Window | None,
    page: Adw.NavigationPage,
    *,
    dialog_width: int = 1020,
    dialog_height: int = 760,
) -> None:
    """Push page cleanly inside NavigationView flow, falling back to Adw.Dialog standalone."""
    if nav_view is not None:
        nav_view.push(page)
        return
    dlg = Adw.Dialog(
        title=page.get_title() or _("Explore"),
        content_width=dialog_width,
        content_height=dialog_height,
    )
    child = page.get_child()
    page.set_child(None)
    dlg.set_child(child)
    dlg.present(parent_win)


def open_poster_lightbox(
    parent_win: Gtk.Window | None,
    asset: ExploreImageAsset,
    title: str,
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    *,
    nav_view: Adw.NavigationView | None = None,
    assets: list[ExploreImageAsset] | None = None,
    initial_index: int = 0,
) -> None:
    """Present full-screen in-flow Poster/Backdrop/Photo viewer with prev/next gallery controls."""
    gallery = list(assets) if assets else [asset]
    if not gallery:
        gallery = [asset]
    idx_state = [max(0, min(initial_index, len(gallery) - 1))]

    toolbar = Adw.ToolbarView()
    header = _make_subpage_header(nav_view)

    badge = Gtk.Label(label="")
    badge.add_css_class("krypton-tmdb-chip")
    header.pack_start(badge)

    counter_lbl = Gtk.Label(label="")
    counter_lbl.add_css_class("krypton-tmdb-chip")
    if len(gallery) > 1:
        header.pack_start(counter_lbl)

    open_orig_btn = Gtk.Button(label=_("Open Full Res"))
    open_orig_btn.add_css_class("pill")
    header.pack_end(open_orig_btn)
    toolbar.add_top_bar(header)

    stage = Gtk.Overlay(vexpand=True, hexpand=True)
    stage.add_css_class("krypton-asset-viewer-stage")
    pic = Gtk.Picture(
        content_fit=Gtk.ContentFit.CONTAIN,
        vexpand=True,
        hexpand=True,
        margin_top=14,
        margin_bottom=18,
        margin_start=24,
        margin_end=24,
    )
    stage.set_child(pic)

    prev_btn = Gtk.Button(
        icon_name="krypton-back-symbolic",
        tooltip_text=_("Previous Image"),
        halign=Gtk.Align.START,
        valign=Gtk.Align.CENTER,
        margin_start=18,
        visible=len(gallery) > 1,
    )
    prev_btn.add_css_class("krypton-hero-arrow")

    next_btn = Gtk.Button(
        icon_name="krypton-forward-symbolic",
        tooltip_text=_("Next Image"),
        halign=Gtk.Align.END,
        valign=Gtk.Align.CENTER,
        margin_end=18,
        visible=len(gallery) > 1,
    )
    next_btn.add_css_class("krypton-hero-arrow")

    stage.add_overlay(prev_btn)
    stage.add_overlay(next_btn)

    def render_index(new_idx: int) -> None:
        i = new_idx % len(gallery)
        idx_state[0] = i
        cur = gallery[i]
        meta_txt = []
        if cur.width and cur.height:
            meta_txt.append(f"{cur.width} × {cur.height}")
        if cur.lang:
            meta_txt.append(cur.lang.upper())
        badge.set_text(" • ".join(meta_txt) if meta_txt else _("Full Resolution"))
        badge.set_visible(bool(meta_txt))
        counter_lbl.set_text(f"{i + 1} / {len(gallery)}")
        load_picture_async(pool, cur.full_url or cur.url, headers, pic)

    open_orig_btn.connect(
        "clicked",
        lambda *_: _launch_external_url(
            parent_win, gallery[idx_state[0]].full_url or gallery[idx_state[0]].url
        ),
    )
    prev_btn.connect("clicked", lambda *_: render_index(idx_state[0] - 1))
    next_btn.connect("clicked", lambda *_: render_index(idx_state[0] + 1))

    key_ctrl = Gtk.EventControllerKey()

    def _on_key(_c, keyval: int, _kc: int, _state: Gdk.ModifierType) -> bool:
        if len(gallery) > 1 and keyval == Gdk.KEY_Left:
            render_index(idx_state[0] - 1)
            return True
        if len(gallery) > 1 and keyval == Gdk.KEY_Right:
            render_index(idx_state[0] + 1)
            return True
        return False

    key_ctrl.connect("key-pressed", _on_key)
    stage.add_controller(key_ctrl)

    toolbar.set_content(stage)
    render_index(idx_state[0])

    page_title = title or _("Asset Preview")
    page = Adw.NavigationPage(title=page_title, child=toolbar)
    is_backdrop = asset.kind == "backdrop"
    _present_explore_page(
        nav_view,
        parent_win,
        page,
        dialog_width=920 if is_backdrop else 640,
        dialog_height=600 if is_backdrop else 780,
    )


def _make_section_header(title: str, count: int | None = None) -> Gtk.Box:
    row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
    lbl = Gtk.Label(label=title, xalign=0)
    lbl.add_css_class("krypton-shelf-title")
    row.append(lbl)
    if count is not None and count > 0:
        cnt = Gtk.Label(label=str(count))
        cnt.add_css_class("krypton-tmdb-chip")
        row.append(cnt)
    row.append(Gtk.Box(hexpand=True))
    return row


def open_company_page(
    parent_win: Gtk.Window | None,
    company: ExploreCompany,
    build_client_fn: Callable[[], ExploreApiClient],
    pool: ThreadPoolExecutor,
    *,
    nav_view: Adw.NavigationView | None = None,
) -> None:
    """Open full-screen Production Company or TV Network hub with studio catalog."""
    toolbar = Adw.ToolbarView()
    header = _make_subpage_header(nav_view)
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
    sp_box.append(Gtk.Label(label=_("Loading studio & network catalog…")))
    stack.add_named(sp_box, "loading")

    scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
    scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
    root_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
    scroll.set_child(root_box)
    stack.add_named(scroll, "content")

    toolbar.set_content(stack)
    page = Adw.NavigationPage(title=company.name or _("Production Studio"), child=toolbar)
    _present_explore_page(nav_view, parent_win, page)

    client = build_client_fn()
    headers = {"X-Arch-Client-Key": client.client_key} if client.client_key else None

    def _worker() -> None:
        try:
            comp_detail = client.fetch_company_detail(company.company_id, company.kind)
            GLib.idle_add(_populate, comp_detail, None)
        except Exception as err:
            GLib.idle_add(_populate, None, str(err))

    def _populate(cd: ExploreCompanyDetail | None, err_msg: str | None) -> bool:
        if err_msg or cd is None:
            err = Gtk.Label(
                label=err_msg or _("Failed loading studio catalog"),
                wrap=True,
                margin_top=24,
                margin_start=28,
            )
            err.add_css_class("error")
            root_box.append(err)
            stack.set_visible_child_name("content")
            return False

        page.set_title(cd.name or company.name)

        banner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=22, valign=Gtk.Align.CENTER)
        banner.add_css_class("krypton-company-hero-banner")

        logo_stage = Gtk.Box(valign=Gtk.Align.CENTER, halign=Gtk.Align.CENTER)
        logo_stage.add_css_class("krypton-company-logo-stage")
        logo_stage.set_size_request(196, 84)
        if cd.logo_url or company.logo_url:
            lpic = Gtk.Picture(content_fit=Gtk.ContentFit.CONTAIN, hexpand=True, vexpand=True)
            lpic.set_size_request(160, 58)
            logo_stage.append(lpic)
            load_picture_async(pool, cd.logo_url or company.logo_url, headers, lpic)
        else:
            fallback_lbl = Gtk.Label(label=(cd.name or "S")[:18], wrap=True)
            fallback_lbl.add_css_class("heading")
            logo_stage.append(fallback_lbl)
        banner.append(logo_stage)

        meta_col = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8, hexpand=True)
        kind_badge = Gtk.Label(
            label=_("TV NETWORK") if cd.kind == "network" else _("PRODUCTION COMPANY"),
            halign=Gtk.Align.START,
        )
        kind_badge.add_css_class("krypton-detail-badge")
        meta_col.append(kind_badge)

        name_lbl = Gtk.Label(label=cd.name, xalign=0, wrap=True)
        name_lbl.add_css_class("krypton-detail-title")
        meta_col.append(name_lbl)

        chips = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        for txt in (cd.headquarters, cd.origin_country, f"{_('Parent')}: {cd.parent_company}" if cd.parent_company else ""):
            if txt:
                c_lbl = Gtk.Label(label=txt)
                c_lbl.add_css_class("krypton-tmdb-chip")
                chips.append(c_lbl)
        if chips.get_first_child() is not None:
            meta_col.append(chips)

        if cd.description:
            desc_lbl = Gtk.Label(label=cd.description, xalign=0, wrap=True, max_width_chars=82)
            desc_lbl.add_css_class("krypton-detail-synopsis")
            meta_col.append(desc_lbl)

        links_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10, margin_top=4)
        tmdb_sub = "network" if cd.kind == "network" else "company"
        tmdb_btn = Gtk.Button(label=_("Open on TMDb"))
        tmdb_btn.add_css_class("krypton-detail-cta-secondary")
        tmdb_btn.connect(
            "clicked",
            lambda *_: _launch_external_url(
                parent_win, f"https://www.themoviedb.org/{tmdb_sub}/{cd.company_id}"
            ),
        )
        links_row.append(tmdb_btn)
        if cd.homepage:
            web_btn = Gtk.Button(label=_("Official Website"))
            web_btn.add_css_class("krypton-detail-cta-primary")
            web_btn.connect("clicked", lambda *_: _launch_external_url(parent_win, cd.homepage))
            links_row.append(web_btn)
        meta_col.append(links_row)
        banner.append(meta_col)
        root_box.append(banner)

        catalog_body = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=22,
            margin_top=22,
            margin_bottom=64,
            margin_start=28,
            margin_end=28,
        )
        for sec_title, items in ((_("Movies"), cd.movies), (_("TV Series"), cd.shows)):
            if not items:
                continue
            catalog_body.append(_make_section_header(sec_title, len(items)))
            catalog_body.append(
                _build_media_grid_flowbox(
                    parent_win,
                    items,
                    build_client_fn,
                    headers,
                    pool,
                    nav_view,
                    width=144,
                    height=214,
                    max_columns=6,
                )
            )

        if not cd.movies and not cd.shows:
            catalog_body.append(Gtk.Label(label=_("No catalog titles returned for this studio."), xalign=0))

        root_box.append(catalog_body)
        stack.set_visible_child_name("content")
        scroll.get_vadjustment().set_value(0.0)
        return False

    threading.Thread(target=_worker, daemon=True, name="krypton-explore-company").start()


def open_artist_dialog(
    parent_win: Gtk.Window | None,
    person_id: str,
    name_hint: str,
    build_client_fn: Callable[[], ExploreApiClient],
    pool: ThreadPoolExecutor,
    *,
    nav_view: Adw.NavigationView | None = None,
) -> None:
    """Open full-screen TMDb Artist Profile showing portrait, bio, Known For, and gallery."""
    toolbar = Adw.ToolbarView()
    header = _make_subpage_header(nav_view)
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
        spacing=20,
        margin_top=22,
        margin_bottom=64,
        margin_start=28,
        margin_end=28,
    )
    scroll.set_child(content)
    stack.add_named(scroll, "content")

    toolbar.set_content(stack)
    page = Adw.NavigationPage(title=name_hint or _("Artist Profile"), child=toolbar)
    _present_explore_page(nav_view, parent_win, page)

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

        page.set_title(person.name)

        top = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=26)

        left = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12)
        left.set_size_request(226, -1)

        p_frame = Gtk.Frame()
        p_frame.add_css_class("krypton-poster-well")
        p_frame.set_overflow(Gtk.Overflow.HIDDEN)
        p_frame.set_size_request(226, 316)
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
            v_lbl = Gtk.Label(label=val_k, xalign=0, wrap=True, max_width_chars=26)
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

        right = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12, hexpand=True)
        name_lbl = Gtk.Label(label=person.name, xalign=0, wrap=True)
        name_lbl.add_css_class("title-1")
        right.append(name_lbl)

        if person.also_known_as:
            aka_wrap = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
            for alias in person.also_known_as[:4]:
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
            kf_scroll, kf_box = _make_horizontal_strip()
            for work in person.known_for:
                kf_box.append(
                    build_media_poster_card(
                        work,
                        headers,
                        pool,
                        on_activate=lambda it: open_title_detail_dialog(
                            parent_win, it, build_client_fn, pool, nav_view=nav_view
                        ),
                        width=136,
                        height=200,
                    )
                )
            right.append(kf_scroll)

        top.append(right)
        content.append(top)

        if person.images:
            content.append(_make_section_header(_("Artist Photos"), len(person.images)))
            img_scroll, img_box = _make_horizontal_strip(10)
            for idx, asset in enumerate(person.images):
                tile = Gtk.Frame()
                tile.add_css_class("krypton-poster-well")
                tile.set_overflow(Gtk.Overflow.HIDDEN)
                tile.set_size_request(120, 170)
                t_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
                tile.set_child(t_pic)
                _attach_primary_click(
                    tile,
                    lambda a=asset, i=idx: open_poster_lightbox(
                        parent_win,
                        a,
                        person.name,
                        headers,
                        pool,
                        nav_view=nav_view,
                        assets=person.images,
                        initial_index=i,
                    ),
                )
                load_picture_async(pool, asset.url, headers, t_pic)
                img_box.append(tile)
            content.append(img_scroll)

        stack.set_visible_child_name("content")
        scroll.get_vadjustment().set_value(0.0)
        return False

    threading.Thread(target=_worker, daemon=True, name="krypton-explore-artist").start()


def _make_horizontal_strip(spacing: int = 12) -> tuple[Gtk.ScrolledWindow, Gtk.Box]:
    """Create a horizontal scrolled strip and its inner row container."""
    scroll = Gtk.ScrolledWindow(hexpand=True)
    scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
    row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=spacing, margin_bottom=6)
    scroll.set_child(row)
    return scroll, row


def _format_duration_or_seasons(detail: ExploreMediaDetail) -> str:
    """Format TV season count or movie runtime concisely (e.g. '2h 21m')."""
    if detail.seasons_count > 0:
        unit = _("Season") if detail.seasons_count == 1 else _("Seasons")
        return f"{detail.seasons_count} {unit}"
    if detail.runtime_min >= 60:
        hours, mins = divmod(detail.runtime_min, 60)
        return f"{hours}h {mins}m" if mins else f"{hours}h"
    if detail.runtime_min > 0:
        return f"{detail.runtime_min}m"
    return ""


def _format_money_usd(amount: int) -> str:
    if amount >= 1_000_000_000:
        return f"${amount / 1_000_000_000:.2f}B"
    if amount >= 1_000_000:
        return f"${amount / 1_000_000:.1f}M"
    if amount >= 1_000:
        return f"${amount:,}"
    return ""


def _build_media_grid_flowbox(
    parent_win: Gtk.Window | None,
    items: list[ExploreMediaItem],
    build_client_fn: Callable[[], ExploreApiClient],
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    nav_view: Adw.NavigationView | None,
    *,
    width: int = 148,
    height: int = 218,
    max_columns: int = 5,
) -> Gtk.FlowBox:
    """Create an aligned multi-column poster grid locked cleanly to poster card proportions."""
    flow = Gtk.FlowBox(
        selection_mode=Gtk.SelectionMode.NONE,
        max_children_per_line=max_columns,
        min_children_per_line=1,
        column_spacing=14,
        row_spacing=16,
        homogeneous=False,
        halign=Gtk.Align.START,
    )
    for item in items:
        card = build_media_poster_card(
            item,
            headers,
            pool,
            on_activate=lambda it: open_title_detail_dialog(
                parent_win, it, build_client_fn, pool, nav_view=nav_view
            ),
            width=width,
            height=height,
        )
        card.set_halign(Gtk.Align.START)
        card.set_valign(Gtk.Align.START)
        clamp = Adw.Clamp(
            orientation=Gtk.Orientation.HORIZONTAL,
            maximum_size=width + 16,
            tightening_threshold=width + 16,
            halign=Gtk.Align.START,
            valign=Gtk.Align.START,
        )
        clamp.set_child(card)
        flow.append(clamp)
    return flow


def _build_studio_pill_button(
    comp: ExploreCompany,
    parent_win: Gtk.Window | None,
    build_client_fn: Callable[[], ExploreApiClient],
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    *,
    nav_view: Adw.NavigationView | None = None,
    hero_compact: bool = False,
) -> Gtk.Button:
    """Create a clickable studio/network badge that pushes the full-screen Studio hub."""
    btn = Gtk.Button()
    btn.add_css_class("krypton-studio-pill-hero" if hero_compact else "krypton-studio-pill")
    btn.set_valign(Gtk.Align.CENTER)
    inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=7, valign=Gtk.Align.CENTER)
    if comp.logo_url:
        max_w = 54 if hero_compact else 74
        max_h = 18 if hero_compact else 26
        pic = Gtk.Picture(
            content_fit=Gtk.ContentFit.CONTAIN,
            can_shrink=True,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        h_clamp = Adw.Clamp(
            orientation=Gtk.Orientation.HORIZONTAL,
            maximum_size=max_w,
            tightening_threshold=max_w,
            valign=Gtk.Align.CENTER,
        )
        h_clamp.set_child(pic)
        v_clamp = Adw.Clamp(
            orientation=Gtk.Orientation.VERTICAL,
            maximum_size=max_h,
            tightening_threshold=max_h,
            valign=Gtk.Align.CENTER,
        )
        v_clamp.set_child(h_clamp)
        inner.append(v_clamp)
        load_picture_async(pool, comp.logo_url, headers, pic)
    lbl = Gtk.Label(label=comp.name, ellipsize=Pango.EllipsizeMode.END, max_width_chars=26)
    inner.append(lbl)
    btn.set_child(inner)
    can_open = bool(comp.company_id and comp.company_id.isdigit())
    btn.set_sensitive(can_open)
    if can_open:
        btn.set_tooltip_text(_("Explore {}").format(comp.name))
        btn.connect(
            "clicked",
            lambda *_a, c=comp: open_company_page(
                parent_win, c, build_client_fn, pool, nav_view=nav_view
            ),
        )
    return btn


def _build_detail_hero(
    parent_win: Gtk.Window | None,
    detail: ExploreMediaDetail,
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    on_see_details: Callable[[], None],
    *,
    build_client_fn: Callable[[], ExploreApiClient] | None = None,
    nav_view: Adw.NavigationView | None = None,
) -> Gtk.Overlay:
    """Build Disney+-inspired full-bleed cinema hero stage for a title detail page."""
    hero_overlay = Gtk.Overlay()
    hero_overlay.add_css_class("krypton-detail-hero-stage")
    hero_overlay.set_size_request(-1, 412)
    hero_overlay.set_overflow(Gtk.Overflow.HIDDEN)

    hero_bg_box = Gtk.Box(hexpand=True, vexpand=True)
    hero_bg_box.set_size_request(-1, 412)
    hero_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER, hexpand=True, vexpand=True)
    hero_bg_box.append(hero_pic)
    hero_overlay.set_child(hero_bg_box)

    bg_url = detail.backdrop_url or detail.poster_url
    if bg_url:
        load_picture_async(pool, bg_url, headers, hero_pic)

    scrim = Gtk.Box(hexpand=True, vexpand=True)
    scrim.add_css_class("krypton-detail-scrim")
    hero_overlay.add_overlay(scrim)

    hero_fg = Gtk.Box(
        orientation=Gtk.Orientation.HORIZONTAL,
        valign=Gtk.Align.END,
        margin_top=24,
        margin_bottom=26,
        margin_start=32,
        margin_end=32,
    )

    left_col = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL,
        spacing=10,
        valign=Gtk.Align.END,
        halign=Gtk.Align.START,
    )

    # Top Eyebrow row: clickable primary Studio/Network branding pill (if available) + tagline
    all_studios = detail.networks + detail.companies
    primary_studio = next((s for s in all_studios if s.logo_url and s.company_id.isdigit()), None) or (
        all_studios[0] if all_studios and all_studios[0].company_id.isdigit() else None
    )
    eyebrow_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10, valign=Gtk.Align.CENTER)
    if primary_studio is not None and build_client_fn is not None:
        eyebrow_row.append(
            _build_studio_pill_button(
                primary_studio,
                parent_win,
                build_client_fn,
                headers,
                pool,
                nav_view=nav_view,
                hero_compact=True,
            )
        )

    eyebrow_text = detail.tagline.strip() or (
        " • ".join(detail.network_names[:2])
        if detail.network_names and primary_studio is None
        else (_("Series") if detail.media_type == "tv" else _("Featured Film"))
    )
    if eyebrow_text:
        eyebrow = Gtk.Label(
            label=eyebrow_text,
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
            max_width_chars=48,
        )
        eyebrow.add_css_class("krypton-detail-eyebrow")
        eyebrow_row.append(eyebrow)
    left_col.append(eyebrow_row)

    title_fallback = Gtk.Label(
        label=detail.title.upper(),
        xalign=0,
        wrap=True,
        wrap_mode=Pango.WrapMode.WORD_CHAR,
        max_width_chars=34,
    )
    title_fallback.add_css_class("krypton-detail-title")
    left_col.append(title_fallback)

    if detail.logo_url:
        logo_pic = Gtk.Picture(content_fit=Gtk.ContentFit.CONTAIN, halign=Gtk.Align.START)
        logo_pic.set_size_request(340, 92)
        logo_pic.set_visible(False)
        left_col.append(logo_pic)
        load_picture_async(
            pool,
            detail.logo_url,
            headers,
            logo_pic,
            show_widget=logo_pic,
            fallback_widget=title_fallback,
        )

    meta_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, valign=Gtk.Align.CENTER)
    if detail.certification:
        cert_lbl = Gtk.Label(label=detail.certification)
        cert_lbl.add_css_class("krypton-cert-badge")
        meta_row.append(cert_lbl)

    if detail.rating > 0:
        r_lbl = Gtk.Label(label=f"★ {detail.rating:.1f}")
        r_lbl.add_css_class("krypton-detail-badge-rating")
        meta_row.append(r_lbl)

    kind_badge = Gtk.Label(label=_("SERIES") if detail.media_type == "tv" else _("MOVIE"))
    kind_badge.add_css_class("krypton-detail-badge")
    meta_row.append(kind_badge)

    meta_parts = []
    if detail.year:
        meta_parts.append(detail.year)
    dur_str = _format_duration_or_seasons(detail)
    if dur_str:
        meta_parts.append(dur_str)
    if detail.genres:
        meta_parts.append(", ".join(detail.genres[:3]))
    if meta_parts:
        m_lbl = Gtk.Label(
            label=" • ".join(meta_parts),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
            max_width_chars=48,
        )
        m_lbl.add_css_class("krypton-detail-meta-inline")
        meta_row.append(m_lbl)
    left_col.append(meta_row)

    if detail.overview:
        hero_ov = Gtk.Label(
            label=detail.overview,
            xalign=0,
            wrap=True,
            wrap_mode=Pango.WrapMode.WORD_CHAR,
            lines=3,
            ellipsize=Pango.EllipsizeMode.END,
            max_width_chars=60,
        )
        hero_ov.add_css_class("krypton-detail-synopsis")
        left_col.append(hero_ov)

    cta_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10, margin_top=6)
    has_tmdb = not detail.item_id.startswith("tt")
    tmdb_kind = "tv" if detail.media_type == "tv" else "movie"
    tmdb_url = f"https://www.themoviedb.org/{tmdb_kind}/{detail.item_id}"

    if detail.trailer_key:
        primary_label = _("WATCH TRAILER")
        primary_action = lambda *_: _launch_external_url(
            parent_win, f"https://www.youtube.com/watch?v={detail.trailer_key}"
        )
        show_secondary_details = True
    elif has_tmdb:
        primary_label = _("OPEN ON TMDB")
        primary_action = lambda *_: _launch_external_url(parent_win, tmdb_url)
        show_secondary_details = True
    else:
        primary_label = _("SEE DETAILS")
        primary_action = lambda *_: on_see_details()
        show_secondary_details = False

    primary_btn = Gtk.Button()
    primary_btn.add_css_class("krypton-detail-cta-primary")
    p_inner = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, halign=Gtk.Align.CENTER)
    p_icon = Gtk.Image.new_from_icon_name("krypton-playback-start-symbolic")
    p_icon.set_pixel_size(15)
    p_inner.append(p_icon)
    p_inner.append(Gtk.Label(label=primary_label))
    primary_btn.set_child(p_inner)
    primary_btn.connect("clicked", primary_action)
    cta_row.append(primary_btn)

    if show_secondary_details:
        sec_btn = Gtk.Button(label=_("SEE DETAILS"))
        sec_btn.add_css_class("krypton-detail-cta-secondary")
        sec_btn.connect("clicked", lambda *_: on_see_details())
        cta_row.append(sec_btn)

    if detail.trailer_key and has_tmdb:
        tmdb_icon_btn = Gtk.Button(
            icon_name="krypton-globe-symbolic",
            tooltip_text=_("Open on TMDb"),
        )
        tmdb_icon_btn.add_css_class("krypton-detail-cta-icon")
        tmdb_icon_btn.connect("clicked", lambda *_: _launch_external_url(parent_win, tmdb_url))
        cta_row.append(tmdb_icon_btn)

    left_col.append(cta_row)

    left_clamp = Adw.Clamp(
        maximum_size=540,
        tightening_threshold=380,
        halign=Gtk.Align.START,
    )
    left_clamp.set_child(left_col)
    hero_fg.append(left_clamp)
    hero_fg.append(Gtk.Box(hexpand=True))

    hero_overlay.add_overlay(hero_fg)
    return hero_overlay


def _build_credits_strip(
    title: str,
    people: list[ExploreCredit],
    parent_win: Gtk.Window | None,
    build_client_fn: Callable[[], ExploreApiClient],
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    nav_view: Adw.NavigationView | None,
) -> Gtk.Box:
    sec = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
    sec.append(_make_section_header(title, len(people)))
    scroll, row = _make_horizontal_strip()
    for c in people:
        cb = (
            (lambda pid=c.person_id, nm=c.name: open_artist_dialog(
                parent_win, pid, nm, build_client_fn, pool, nav_view=nav_view
            ))
            if c.person_id and not c.person_id.startswith("nm")
            else None
        )
        row.append(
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
    sec.append(scroll)
    return sec


def _build_detail_assets_panel(
    parent_win: Gtk.Window | None,
    detail: ExploreMediaDetail,
    build_client_fn: Callable[[], ExploreApiClient],
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    *,
    nav_view: Adw.NavigationView | None = None,
) -> Gtk.Box:
    """Build Studios, Posters, Scene Backdrops, Trailers/Videos, and Cast & Crew strips."""
    panel = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=22)
    tmdb_kind = "tv" if detail.media_type == "tv" else "movie"

    # Production Companies & TV Networks strip
    combined_orgs: list[ExploreCompany] = []
    seen_org_keys: set[tuple[str, str]] = set()
    for org in detail.networks + detail.companies:
        k = (org.kind, org.company_id or org.name)
        if k not in seen_org_keys:
            seen_org_keys.add(k)
            combined_orgs.append(org)

    if combined_orgs:
        panel.append(_make_section_header(_("Studios & Networks"), len(combined_orgs)))
        org_scroll, org_row = _make_horizontal_strip(10)
        for org in combined_orgs:
            org_row.append(
                _build_studio_pill_button(
                    org,
                    parent_win,
                    build_client_fn,
                    headers,
                    pool,
                    nav_view=nav_view,
                )
            )
        panel.append(org_scroll)

    if detail.posters:
        hdr = _make_section_header(_("TMDb Posters"), len(detail.posters))
        if not detail.item_id.startswith("tt"):
            all_btn = Gtk.Button(label=_("All on TMDb"))
            all_btn.add_css_class("flat")
            all_btn.connect(
                "clicked",
                lambda *_: _launch_external_url(
                    parent_win, f"https://www.themoviedb.org/{tmdb_kind}/{detail.item_id}/images/posters"
                ),
            )
            hdr.append(all_btn)
        panel.append(hdr)

        p_scroll, p_box = _make_horizontal_strip()
        for idx, asset in enumerate(detail.posters):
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
                lambda a=asset, i=idx: open_poster_lightbox(
                    parent_win,
                    a,
                    detail.title,
                    headers,
                    pool,
                    nav_view=nav_view,
                    assets=detail.posters,
                    initial_index=i,
                ),
            )
            load_picture_async(pool, asset.url, headers, t_pic)
            p_box.append(tile)
        panel.append(p_scroll)

    if detail.backdrops:
        panel.append(_make_section_header(_("Scene Backdrops"), len(detail.backdrops)))
        b_scroll, b_box = _make_horizontal_strip()
        for idx, asset in enumerate(detail.backdrops):
            tile = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=4)
            tile.add_css_class("krypton-netflix-card")
            bf = Gtk.Frame()
            bf.add_css_class("krypton-poster-well")
            bf.set_overflow(Gtk.Overflow.HIDDEN)
            bf.set_size_request(260, 146)
            b_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
            bf.set_child(b_pic)
            tile.append(bf)
            _attach_primary_click(
                tile,
                lambda a=asset, i=idx: open_poster_lightbox(
                    parent_win,
                    a,
                    detail.title,
                    headers,
                    pool,
                    nav_view=nav_view,
                    assets=detail.backdrops,
                    initial_index=i,
                ),
            )
            load_picture_async(pool, asset.url, headers, b_pic)
            b_box.append(tile)
        panel.append(b_scroll)

    if detail.videos:
        panel.append(_make_section_header(_("Trailers & Featurettes"), len(detail.videos)))
        v_scroll, v_box = _make_horizontal_strip()
        for vid in detail.videos:
            vcard = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
            vcard.add_css_class("krypton-video-card")
            vcard.set_size_request(238, -1)

            ov = Gtk.Overlay()
            vf = Gtk.Frame()
            vf.add_css_class("krypton-poster-well")
            vf.set_overflow(Gtk.Overflow.HIDDEN)
            vf.set_size_request(224, 126)
            vpic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
            vf.set_child(vpic)
            ov.set_child(vf)
            if vid.thumb_url:
                load_picture_async(pool, vid.thumb_url, None, vpic)

            play_badge = Gtk.Box(halign=Gtk.Align.CENTER, valign=Gtk.Align.CENTER)
            play_badge.add_css_class("krypton-play-overlay-pill")
            pi = Gtk.Image(icon_name="krypton-playback-start-symbolic", pixel_size=18, halign=Gtk.Align.CENTER, valign=Gtk.Align.CENTER, hexpand=True, vexpand=True)
            play_badge.append(pi)
            ov.add_overlay(play_badge)

            type_lbl = Gtk.Label(
                label=vid.video_type.upper(),
                halign=Gtk.Align.START,
                valign=Gtk.Align.END,
                margin_start=8,
                margin_bottom=8,
            )
            type_lbl.add_css_class("krypton-kind-badge")
            ov.add_overlay(type_lbl)

            vcard.append(ov)
            vname = Gtk.Label(
                label=vid.name,
                xalign=0,
                ellipsize=Pango.EllipsizeMode.END,
                max_width_chars=26,
            )
            vname.add_css_class("heading")
            vcard.append(vname)
            _attach_primary_click(
                vcard,
                lambda k=vid.key: _launch_external_url(
                    parent_win, f"https://www.youtube.com/watch?v={k}"
                ),
            )
            v_box.append(vcard)
        panel.append(v_scroll)

    if detail.credits:
        panel.append(
            _build_credits_strip(_("Cast & Artists"), detail.credits, parent_win, build_client_fn, headers, pool, nav_view)
        )
    if detail.crew:
        panel.append(
            _build_credits_strip(_("Key Crew"), detail.crew, parent_win, build_client_fn, headers, pool, nav_view)
        )

    return panel


def _build_detail_episodes_panel(
    detail: ExploreMediaDetail,
    build_client_fn: Callable[[], ExploreApiClient],
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
) -> Gtk.Box:
    """Build interactive TV Season & Episode guide powered by /tmdb/tv/{id}/season/{n}."""
    panel = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=16)
    season_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
    season_scroll = Gtk.ScrolledWindow(hexpand=True)
    season_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
    season_scroll.set_child(season_row)
    panel.append(season_scroll)

    ep_list_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
    panel.append(ep_list_box)

    sorted_seasons = sorted(detail.seasons, key=lambda s: (s.season_number == 0, s.season_number))
    btn_group_head: Gtk.ToggleButton | None = None
    active_gen = [0]

    def load_season_num(s_num: int) -> None:
        active_gen[0] += 1
        gen = active_gen[0]
        while c := ep_list_box.get_first_child():
            ep_list_box.remove(c)
        sp = Adw.Spinner()
        sp.set_size_request(28, 28)
        ep_list_box.append(sp)

        def _worker() -> None:
            eps = build_client_fn().fetch_tv_season(detail.item_id, s_num)
            GLib.idle_add(_render_eps, gen, eps)

        def _render_eps(g: int, eps: list[ExploreEpisode]) -> bool:
            if g != active_gen[0]:
                return False
            while c := ep_list_box.get_first_child():
                ep_list_box.remove(c)
            if not eps:
                ep_list_box.append(Gtk.Label(label=_("No episode details returned."), xalign=0))
                return False
            for ep in eps:
                card = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=14)
                card.add_css_class("krypton-episode-card")
                sf = Gtk.Frame()
                sf.add_css_class("krypton-poster-well")
                sf.set_overflow(Gtk.Overflow.HIDDEN)
                sf.set_size_request(196, 110)
                spic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
                sf.set_child(spic)
                card.append(sf)
                if ep.still_url:
                    load_picture_async(pool, ep.still_url, headers, spic)

                info = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=5, hexpand=True, valign=Gtk.Align.CENTER)
                title_lbl = Gtk.Label(
                    label=f"E{ep.episode_number:02d} • {ep.name}",
                    xalign=0,
                    wrap=True,
                )
                title_lbl.add_css_class("heading")
                info.append(title_lbl)

                sub_bits = []
                if ep.air_date:
                    sub_bits.append(ep.air_date)
                if ep.runtime_min > 0:
                    sub_bits.append(f"{ep.runtime_min}m")
                if ep.rating > 0:
                    sub_bits.append(f"★ {ep.rating:.1f}")
                if sub_bits:
                    slbl = Gtk.Label(label=" • ".join(sub_bits), xalign=0)
                    slbl.add_css_class("caption")
                    slbl.add_css_class("dim-label")
                    info.append(slbl)
                if ep.overview:
                    ov = Gtk.Label(label=ep.overview, xalign=0, wrap=True, lines=3, ellipsize=Pango.EllipsizeMode.END)
                    info.append(ov)
                card.append(info)
                ep_list_box.append(card)
            return False

        threading.Thread(target=_worker, daemon=True, name="krypton-explore-season").start()

    for idx, sb in enumerate(sorted_seasons):
        btn = Gtk.ToggleButton(
            label=f"{sb.name}" + (f" ({sb.episode_count})" if sb.episode_count > 0 else "")
        )
        btn.add_css_class("pill")
        if btn_group_head is None:
            btn_group_head = btn
            btn.set_active(True)
        else:
            btn.set_group(btn_group_head)
        btn.connect(
            "toggled",
            lambda b, n=sb.season_number: load_season_num(n) if b.get_active() else None,
        )
        season_row.append(btn)
        if idx == 0:
            load_season_num(sb.season_number)

    return panel


def _build_detail_collection_panel(
    parent_win: Gtk.Window | None,
    detail: ExploreMediaDetail,
    build_client_fn: Callable[[], ExploreApiClient],
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    *,
    nav_view: Adw.NavigationView | None = None,
) -> Gtk.Box:
    """Build Franchise / Collection installments grid."""
    panel = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14)
    panel.append(
        _make_section_header(detail.collection_name or _("Collection"), len(detail.collection_parts))
    )
    panel.append(
        _build_media_grid_flowbox(
            parent_win,
            detail.collection_parts,
            build_client_fn,
            headers,
            pool,
            nav_view,
        )
    )
    return panel


def _build_detail_suggested_panel(
    parent_win: Gtk.Window | None,
    detail: ExploreMediaDetail,
    build_client_fn: Callable[[], ExploreApiClient],
    headers: dict[str, str] | None,
    pool: ThreadPoolExecutor,
    *,
    nav_view: Adw.NavigationView | None = None,
) -> Gtk.Box:
    """Build multi-column Suggested / More Like This & Similar poster grid."""
    panel = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14)
    seen: set[tuple[str, str]] = set()
    merged: list[ExploreMediaItem] = []
    for it in detail.recommendations + detail.similar:
        k = (it.media_type, it.item_id)
        if k in seen:
            continue
        seen.add(k)
        merged.append(it)

    panel.append(_make_section_header(_("More Like This"), len(merged)))
    panel.append(
        _build_media_grid_flowbox(
            parent_win,
            merged,
            build_client_fn,
            headers,
            pool,
            nav_view,
        )
    )
    return panel


def _build_detail_specs_panel(
    parent_win: Gtk.Window | None,
    detail: ExploreMediaDetail,
    *,
    build_client_fn: Callable[[], ExploreApiClient] | None = None,
    headers: dict[str, str] | None = None,
    pool: ThreadPoolExecutor | None = None,
    nav_view: Adw.NavigationView | None = None,
) -> Gtk.Box:
    """Build two-column Details overview, watch providers, reviews, links, and metadata."""
    panel = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=26)

    left = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14, hexpand=True)
    title_lbl = Gtk.Label(label=detail.title, xalign=0, wrap=True)
    title_lbl.add_css_class("krypton-shelf-title")
    left.append(title_lbl)

    if detail.tagline:
        tg = Gtk.Label(label=detail.tagline, xalign=0, wrap=True)
        tg.add_css_class("dim-label")
        left.append(tg)

    if detail.overview:
        ov = Gtk.Label(label=detail.overview, xalign=0, wrap=True, selectable=True)
        left.append(ov)

    if detail.watch_providers and pool is not None:
        left.append(_make_section_header(_("Where to Watch"), len(detail.watch_providers)))
        wp_scroll, wp_row = _make_horizontal_strip(10)
        for wp in detail.watch_providers:
            chip = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8, valign=Gtk.Align.CENTER)
            chip.add_css_class("krypton-provider-chip")
            if wp.logo_url:
                wframe = Gtk.Frame()
                wframe.set_overflow(Gtk.Overflow.HIDDEN)
                wframe.add_css_class("krypton-poster-well")
                wframe.set_size_request(28, 28)
                wpic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
                wframe.set_child(wpic)
                chip.append(wframe)
                load_picture_async(pool, wp.logo_url, headers, wpic)
            wcol = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=1)
            wn = Gtk.Label(label=wp.name, xalign=0)
            wn.add_css_class("caption-heading")
            wc = Gtk.Label(label=wp.category.title(), xalign=0)
            wc.add_css_class("caption")
            wc.add_css_class("dim-label")
            wcol.append(wn)
            wcol.append(wc)
            chip.append(wcol)
            wp_row.append(chip)
        left.append(wp_scroll)

    if detail.parents_guide:
        left.append(_make_section_header(_("Parents Guide"), len(detail.parents_guide)))
        pg_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        for cat, sev in detail.parents_guide:
            lbl = Gtk.Label(label=f"{cat}: {sev}")
            lbl.add_css_class("krypton-tmdb-chip")
            pg_row.append(lbl)
        left.append(pg_row)

    links_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=10, margin_top=4)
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
        links_row.append(tr_btn)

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
        links_row.append(tb_btn)

        posters_btn = Gtk.Button(label=_("Posters Gallery"))
        posters_btn.add_css_class("pill")
        posters_btn.connect(
            "clicked",
            lambda *_: _launch_external_url(
                parent_win, f"https://www.themoviedb.org/{tmdb_kind}/{detail.item_id}/images/posters"
            ),
        )
        links_row.append(posters_btn)

    if links_row.get_first_child() is not None:
        left.append(links_row)

    if detail.reviews:
        left.append(_make_section_header(_("Reviews"), len(detail.reviews)))
        for rv in detail.reviews[:4]:
            rcard = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
            rcard.add_css_class("krypton-review-card")
            rhdr = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
            r_auth = Gtk.Label(label=rv.author, xalign=0, hexpand=True)
            r_auth.add_css_class("heading")
            rhdr.append(r_auth)
            if rv.rating > 0:
                rr = Gtk.Label(label=f"★ {rv.rating:.1f}")
                rr.add_css_class("krypton-detail-badge-rating")
                rhdr.append(rr)
            if rv.created_at:
                rd = Gtk.Label(label=rv.created_at)
                rd.add_css_class("caption")
                rd.add_css_class("dim-label")
                rhdr.append(rd)
            rcard.append(rhdr)
            rtxt = Gtk.Label(
                label=rv.content,
                xalign=0,
                wrap=True,
                lines=4,
                ellipsize=Pango.EllipsizeMode.END,
                selectable=True,
            )
            rcard.append(rtxt)
            left.append(rcard)

    panel.append(left)

    right = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10, valign=Gtk.Align.START)
    right.add_css_class("krypton-tmdb-meta-card")
    right.set_size_request(280, -1)

    dur_str = _format_duration_or_seasons(detail)
    box_office_txt = _format_money_usd(detail.revenue) or detail.box_office_gross
    budget_txt = _format_money_usd(detail.budget)
    spec_rows = [
        (_("Release Year"), detail.year),
        (_("Duration"), dur_str),
        (
            _("Rating"),
            f"★ {detail.rating:.1f}" + (f" ({detail.vote_count:,})" if detail.vote_count > 0 else "")
            if detail.rating > 0
            else "",
        ),
        (_("Certification"), detail.certification),
        (_("Status"), detail.status),
        (_("Original Title"), detail.original_title if detail.original_title != detail.title else ""),
        (_("Language"), detail.original_language.upper() if detail.original_language else ""),
        (_("Budget"), budget_txt),
        (_("Box Office"), box_office_txt),
        (_("Genres"), ", ".join(detail.genres) if detail.genres else ""),
        (_("Networks"), ", ".join(detail.network_names) if detail.network_names and not detail.companies else ""),
    ]
    for k_txt, v_txt in spec_rows:
        if not v_txt:
            continue
        item_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
        k_lbl = Gtk.Label(label=k_txt, xalign=0)
        k_lbl.add_css_class("caption")
        k_lbl.add_css_class("dim-label")
        v_lbl = Gtk.Label(label=v_txt, xalign=0, wrap=True, selectable=True)
        v_lbl.add_css_class("heading")
        item_box.append(k_lbl)
        item_box.append(v_lbl)
        right.append(item_box)

    if detail.companies and build_client_fn is not None and pool is not None:
        comp_hdr = Gtk.Label(label=_("Production Companies"), xalign=0, margin_top=4)
        comp_hdr.add_css_class("caption")
        comp_hdr.add_css_class("dim-label")
        right.append(comp_hdr)
        for comp in detail.companies[:6]:
            right.append(
                _build_studio_pill_button(
                    comp, parent_win, build_client_fn, headers, pool, nav_view=nav_view
                )
            )

    if right.get_first_child() is not None:
        panel.append(right)
    return panel


def open_title_detail_dialog(
    parent_win: Gtk.Window | None,
    item: ExploreMediaItem,
    build_client_fn: Callable[[], ExploreApiClient],
    pool: ThreadPoolExecutor,
    *,
    nav_view: Adw.NavigationView | None = None,
) -> None:
    """Open full-screen Disney+-inspired cinema detail page inside Explore NavigationView."""
    toolbar_view = Adw.ToolbarView()
    toolbar_view.add_css_class("krypton-detail-canvas")
    toolbar_view.add_top_bar(_make_subpage_header(nav_view))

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
    spinner_box.append(Gtk.Label(label=_("Loading details, logos, studios & TMDb assets…")))
    stack.add_named(spinner_box, "loading")

    detail_scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
    detail_scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
    detail_root = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
    detail_scroll.set_child(detail_root)
    stack.add_named(detail_scroll, "content")

    toolbar_view.set_content(stack)
    page = Adw.NavigationPage(title=item.title, child=toolbar_view)
    _present_explore_page(nav_view, parent_win, page, dialog_width=1020, dialog_height=760)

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
                margin_start=28,
                margin_end=28,
            )
            err_lbl.add_css_class("error")
            detail_root.append(err_lbl)
            stack.set_visible_child_name("content")
            return False

        page.set_title(detail.title)

        tab_buttons: dict[str, Gtk.Button] = {}
        tab_bar = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=24)
        tab_bar.add_css_class("krypton-detail-tab-bar")

        body_stack = Gtk.Stack(
            hexpand=True,
            transition_type=Gtk.StackTransitionType.CROSSFADE,
            transition_duration=160,
            margin_top=18,
            margin_bottom=64,
            margin_start=28,
            margin_end=28,
        )
        body_stack.set_vhomogeneous(False)

        def select_tab(name: str, scroll_down: bool = False) -> None:
            if name not in tab_buttons:
                return
            body_stack.set_visible_child_name(name)
            for key, btn in tab_buttons.items():
                if key == name:
                    btn.add_css_class("krypton-detail-tab-active")
                else:
                    btn.remove_css_class("krypton-detail-tab-active")
            if scroll_down:
                vadj = detail_scroll.get_vadjustment()
                vadj.set_value(min(vadj.get_upper(), 300.0))

        hero_overlay = _build_detail_hero(
            parent_win,
            detail,
            headers,
            pool,
            on_see_details=lambda: select_tab("details", scroll_down=True),
            build_client_fn=build_client_fn,
            nav_view=nav_view,
        )
        detail_root.append(hero_overlay)

        def add_tab(name: str, label: str, widget: Gtk.Widget) -> None:
            btn = Gtk.Button(label=label)
            btn.add_css_class("krypton-detail-tab-btn")
            btn.connect("clicked", lambda *_a, k=name: select_tab(k))
            tab_buttons[name] = btn
            tab_bar.append(btn)
            body_stack.add_named(widget, name)

        if (
            detail.posters
            or detail.backdrops
            or detail.credits
            or detail.crew
            or detail.companies
            or detail.networks
            or detail.videos
        ):
            add_tab(
                "assets",
                _("ASSETS & CAST"),
                _build_detail_assets_panel(
                    parent_win,
                    detail,
                    build_client_fn,
                    headers,
                    pool,
                    nav_view=nav_view,
                ),
            )
        if detail.seasons:
            add_tab(
                "episodes",
                _("EPISODES"),
                _build_detail_episodes_panel(detail, build_client_fn, headers, pool),
            )
        if detail.collection_parts:
            add_tab(
                "collection",
                _("COLLECTION"),
                _build_detail_collection_panel(
                    parent_win,
                    detail,
                    build_client_fn,
                    headers,
                    pool,
                    nav_view=nav_view,
                ),
            )
        if detail.recommendations or detail.similar:
            add_tab(
                "suggested",
                _("SUGGESTED"),
                _build_detail_suggested_panel(
                    parent_win,
                    detail,
                    build_client_fn,
                    headers,
                    pool,
                    nav_view=nav_view,
                ),
            )
        add_tab(
            "details",
            _("DETAILS"),
            _build_detail_specs_panel(
                parent_win,
                detail,
                build_client_fn=build_client_fn,
                headers=headers,
                pool=pool,
                nav_view=nav_view,
            ),
        )

        detail_root.append(tab_bar)
        detail_root.append(body_stack)

        default_tab = (
            "assets"
            if "assets" in tab_buttons
            else ("suggested" if "suggested" in tab_buttons else "details")
        )
        select_tab(default_tab)
        stack.set_visible_child_name("content")
        detail_scroll.get_vadjustment().set_value(0.0)
        GLib.idle_add(lambda: (detail_scroll.get_vadjustment().set_value(0.0), False)[1])
        return False

    threading.Thread(target=worker, daemon=True, name="krypton-explore-detail").start()
