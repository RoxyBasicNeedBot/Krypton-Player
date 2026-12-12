# explore_page.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

import threading
from concurrent.futures import ThreadPoolExecutor
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, Gdk, GLib, Gtk, Pango

from .api_client import (
    ApiError,
    ExploreApiClient,
    ExploreMediaDetail,
    ExploreMediaItem,
    fetch_cached_image,
)
from .preferences import settings
from .storage import (
    get_builtin_api_base_url,
    load_auth_secrets,
    normalize_api_base_url,
    resolve_api_base_url,
    save_auth_secrets,
)
from .ui_helpers import make_page_header


class ExplorePage(Gtk.Box):
    """100% live API-driven Explore catalog & detail dialog (no static/prefilled data)."""

    def __init__(
        self,
        on_open_url_in_player: Callable[[str], None],
        get_parent_window: Callable[[], Gtk.Window],
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0)
        self.add_css_class("krypton-hub-page")

        self._on_open_url_in_player = on_open_url_in_player
        self._get_window = get_parent_window

        self._active_category = "popular_movies"
        self._category_buttons: dict[str, Gtk.ToggleButton] = {}
        self._generation = 0
        self._img_pool = ThreadPoolExecutor(max_workers=4, thread_name_prefix="krypton-explore-img")

        self._build_ui()

    def _resolved_provider(self) -> str:
        user_val = settings.get_user_value("explore-provider")
        if user_val is not None:
            return user_val.get_string() or "imdb"
        return "gateway" if get_builtin_api_base_url() else (settings.get_string("explore-provider") or "imdb")

    def _build_client(self) -> ExploreApiClient:
        secrets = load_auth_secrets()
        return ExploreApiClient(
            provider=self._resolved_provider(),
            api_base_url=resolve_api_base_url(settings.get_string("api-base-url")),
            client_key=secrets.get("api_client_key", ""),
            tmdb_api_key=secrets.get("tmdb_api_key", ""),
        )

    def _build_ui(self) -> None:
        self._search_entry = Gtk.SearchEntry(placeholder_text=_("Search via live API…"))
        self._search_entry.set_width_chars(24)
        self._search_entry.connect("activate", lambda *_: self.load_explore())
        self._search_entry.connect("search-changed", self._on_search_cleared)

        # Inline API Source Config Popover
        self._api_btn = Gtk.MenuButton(tooltip_text=_("API Source Configuration"))
        self._api_btn.add_css_class("pill")
        self._api_label = Gtk.Label(label=self._provider_badge_text())
        api_btn_box = Gtk.Box(spacing=6)
        api_btn_box.append(Gtk.Image.new_from_icon_name("krypton-globe-symbolic"))
        api_btn_box.append(self._api_label)
        self._api_btn.set_child(api_btn_box)
        self._api_popover = Gtk.Popover()
        self._api_btn.set_popover(self._api_popover)
        self._rebuild_api_popover()

        refresh_btn = Gtk.Button(
            icon_name="krypton-refresh-symbolic",
            tooltip_text=_("Reload from API"),
        )
        refresh_btn.add_css_class("circular")
        refresh_btn.add_css_class("krypton-icon-pill")
        refresh_btn.connect("clicked", lambda *_: self.load_explore())

        top_bar, _hdr = make_page_header(
            _("Explore"),
            subtitle=_("Discover trending movies and shows via live IMDb & backend APIs."),
            actions=[self._search_entry, self._api_btn, refresh_btn],
        )
        self.append(top_bar)

        # Row 2: Full-width Category Filter Pills
        cat_scroll = Gtk.ScrolledWindow(hexpand=True)
        cat_scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
        cat_scroll.set_margin_start(28)
        cat_scroll.set_margin_end(28)
        cat_scroll.set_margin_bottom(10)
        cat_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)

        group_head: Gtk.ToggleButton | None = None
        for cat_id, cat_label in ExploreApiClient.CATEGORIES:
            btn = Gtk.ToggleButton(label=_(cat_label))
            btn.add_css_class("pill")
            if group_head is None:
                group_head = btn
                btn.set_active(True)
            else:
                btn.set_group(group_head)
            btn.connect("toggled", self._on_category_toggled, cat_id)
            self._category_buttons[cat_id] = btn
            cat_box.append(btn)

        cat_scroll.set_child(cat_box)
        self.append(cat_scroll)

        # Stack: loading | grid | error | empty
        self._stack = Gtk.Stack(vexpand=True, hexpand=True)
        self._stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)

        loading_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=12,
            halign=Gtk.Align.CENTER,
            valign=Gtk.Align.CENTER,
        )
        sp = Adw.Spinner()
        sp.set_size_request(40, 40)
        loading_box.append(sp)
        loading_box.append(Gtk.Label(label=_("Fetching catalog from live API…")))
        self._stack.add_named(loading_box, "loading")

        grid_scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        grid_scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)

        self._flow_box = Gtk.FlowBox(
            valign=Gtk.Align.START,
            selection_mode=Gtk.SelectionMode.NONE,
            homogeneous=True,
            min_children_per_line=2,
            max_children_per_line=7,
            column_spacing=12,
            row_spacing=14,
            margin_start=16,
            margin_end=16,
            margin_top=6,
            margin_bottom=56,
        )
        self._flow_box.connect("child-activated", self._on_card_activated)
        grid_scroll.set_child(self._flow_box)
        self._stack.add_named(grid_scroll, "grid")

        self._error_status = Adw.StatusPage(
            icon_name="krypton-warning-symbolic",
            title=_("API Request Failed"),
            description=_("Check your internet connection or configure your API Base URL."),
        )
        self._error_status.add_css_class("krypton-empty-status")
        err_actions = Gtk.Box(
            orientation=Gtk.Orientation.HORIZONTAL,
            spacing=10,
            halign=Gtk.Align.CENTER,
        )
        retry_btn = Gtk.Button(label=_("Retry"))
        retry_btn.add_css_class("suggested-action")
        retry_btn.add_css_class("pill")
        retry_btn.connect("clicked", lambda *_: self.load_explore())
        cfg_btn = Gtk.Button(label=_("API Settings"))
        cfg_btn.add_css_class("pill")
        cfg_btn.connect("clicked", lambda *_: self._api_popover.popup())
        err_actions.append(retry_btn)
        err_actions.append(cfg_btn)
        self._error_status.set_child(err_actions)
        self._stack.add_named(self._error_status, "error")

        empty_status = Adw.StatusPage(
            icon_name="krypton-explore-symbolic",
            title=_("No Titles Returned"),
            description=_("The API returned no results for this query."),
        )
        self._stack.add_named(empty_status, "empty")

        self.append(self._stack)

    def _provider_badge_text(self) -> str:
        p = self._resolved_provider()
        if p == "gateway":
            return _("Worker API")
        if p == "tmdb":
            return _("TMDB API")
        return _("IMDb API")

    def _rebuild_api_popover(self) -> None:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
        box.set_margin_top(12)
        box.set_margin_bottom(12)
        box.set_margin_start(12)
        box.set_margin_end(12)
        box.set_size_request(340, -1)

        title = Gtk.Label(label=_("Explore API Configuration"), xalign=0)
        title.add_css_class("heading")
        box.append(title)

        providers = ["imdb", "gateway", "tmdb"]
        prov_names = Gtk.StringList.new([
            _("IMDb Live API (No Key Required)"),
            _("Krypton Backend Gateway"),
            _("Direct TMDB API"),
        ])
        curr = self._resolved_provider()
        sel_idx = providers.index(curr) if curr in providers else 0
        prov_dd = Gtk.DropDown(model=prov_names, selected=sel_idx)
        box.append(prov_dd)

        override_exp = Gtk.Expander(label=_("Custom override (optional)"))
        override_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8)
        override_box.set_margin_top(6)

        url_entry = Gtk.Entry(
            text=settings.get_string("api-base-url"),
            placeholder_text=_("Uses built-in backend automatically"),
        )
        override_box.append(Gtk.Label(label=_("Custom Backend URL"), xalign=0, css_classes=["caption", "dim-label"]))
        override_box.append(url_entry)

        secrets = load_auth_secrets()
        tmdb_entry = Gtk.PasswordEntry(show_peek_icon=True)
        tmdb_entry.set_text(secrets.get("tmdb_api_key", ""))
        tmdb_entry.set_property("placeholder-text", _("TMDB API Key (optional)"))
        override_box.append(Gtk.Label(label=_("TMDB API Key"), xalign=0, css_classes=["caption", "dim-label"]))
        override_box.append(tmdb_entry)
        override_exp.set_child(override_box)
        box.append(override_exp)

        apply_btn = Gtk.Button(label=_("Save & Reload"))
        apply_btn.add_css_class("suggested-action")
        apply_btn.add_css_class("pill")

        def on_apply(*_) -> None:
            new_prov = providers[prov_dd.get_selected()]
            raw_url = url_entry.get_text().strip()
            norm_url = normalize_api_base_url(raw_url)
            settings.set_string("explore-provider", new_prov)
            settings.set_string("api-base-url", norm_url or raw_url)
            save_auth_secrets({"tmdb_api_key": tmdb_entry.get_text().strip()})
            self._api_label.set_text(self._provider_badge_text())
            self._api_popover.popdown()
            self.load_explore()

        apply_btn.connect("clicked", on_apply)
        box.append(apply_btn)

        self._api_popover.set_child(box)

    def _on_category_toggled(self, btn: Gtk.ToggleButton, cat_id: str) -> None:
        if not btn.get_active():
            return
        self._active_category = cat_id
        self._search_entry.set_text("")
        self.load_explore()

    def _on_search_cleared(self, entry: Gtk.SearchEntry) -> None:
        if entry.get_text().strip() == "":
            self.load_explore()

    def ensure_loaded(self) -> None:
        if self._flow_box.get_child_at_index(0) is None:
            self.load_explore()

    def load_explore(self) -> None:
        self._generation += 1
        gen = self._generation
        self._api_label.set_text(self._provider_badge_text())
        query = self._search_entry.get_text().strip()
        category = self._active_category
        client = self._build_client()
        self._stack.set_visible_child_name("loading")

        def worker() -> None:
            try:
                items = client.search(query) if query else client.fetch_category(category)
                GLib.idle_add(self._apply_items, gen, items, None)
            except ApiError as err:
                GLib.idle_add(self._apply_items, gen, [], str(err))
            except Exception as err:
                GLib.idle_add(self._apply_items, gen, [], str(err))

        threading.Thread(target=worker, daemon=True, name="krypton-explore-fetch").start()

    def _clear_grid(self) -> None:
        while True:
            child = self._flow_box.get_child_at_index(0)
            if child is None:
                break
            self._flow_box.remove(child)

    def _apply_items(self, gen: int, items: list[ExploreMediaItem], error_msg: str | None) -> bool:
        if gen != self._generation:
            return False
        self._clear_grid()
        if error_msg:
            self._error_status.set_description(error_msg)
            self._stack.set_visible_child_name("error")
            return False
        if not items:
            self._stack.set_visible_child_name("empty")
            return False

        client = self._build_client()
        headers = {"X-Arch-Client-Key": client.client_key} if client.client_key else None

        for item in items:
            card = self._build_card(item, headers)
            self._flow_box.append(card)

        self._stack.set_visible_child_name("grid")
        return False

    def _build_card(
        self,
        item: ExploreMediaItem,
        headers: dict[str, str] | None,
    ) -> Gtk.FlowBoxChild:
        child = Gtk.FlowBoxChild()
        child._item = item  # type: ignore[attr-defined]

        card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        card.add_css_class("krypton-explore-card")
        card.set_size_request(156, 260)

        poster_frame = Gtk.Frame()
        poster_frame.add_css_class("krypton-poster-frame")
        poster_frame.set_overflow(Gtk.Overflow.HIDDEN)
        poster_frame.set_size_request(156, 212)

        poster_stack = Gtk.Stack()
        ph = Gtk.Image.new_from_icon_name("krypton-video-x-generic-symbolic")
        ph.set_pixel_size(32)
        poster_stack.add_named(ph, "icon")

        pic = Gtk.Picture()
        pic.set_content_fit(Gtk.ContentFit.COVER)
        poster_stack.add_named(pic, "pic")
        poster_frame.set_child(poster_stack)
        card.append(poster_frame)

        title = Gtk.Label(
            label=item.title,
            xalign=0,
            max_width_chars=18,
            lines=2,
            wrap=True,
            ellipsize=Pango.EllipsizeMode.END,
        )
        title.add_css_class("heading")
        card.append(title)

        meta_parts = []
        if item.year:
            meta_parts.append(item.year)
        if item.rating > 0:
            meta_parts.append(f"★ {item.rating:.1f}")
        meta_parts.append(_("Series") if item.media_type == "tv" else _("Movie"))
        meta = Gtk.Label(
            label=" • ".join(meta_parts),
            xalign=0,
            ellipsize=Pango.EllipsizeMode.END,
        )
        meta.add_css_class("caption")
        meta.add_css_class("dim-label")
        card.append(meta)

        child.set_child(card)

        if item.poster_url:
            self._load_poster_async(item.poster_url, headers, pic, poster_stack)
        return child

    def _load_poster_async(
        self,
        url: str,
        headers: dict[str, str] | None,
        pic: Gtk.Picture,
        stack: Gtk.Stack,
    ) -> None:
        def job() -> None:
            path = fetch_cached_image(url, headers=headers)
            if path:
                GLib.idle_add(self._set_picture_file, pic, stack, path)

        self._img_pool.submit(job)

    @staticmethod
    def _set_picture_file(pic: Gtk.Picture, stack: Gtk.Stack, path: str) -> bool:
        try:
            pic.set_paintable(Gdk.Texture.new_from_filename(path))
            stack.set_visible_child_name("pic")
        except GLib.Error:
            pass
        return False

    def _on_card_activated(self, _flow: Gtk.FlowBox, child: Gtk.FlowBoxChild) -> None:
        item = getattr(child, "_item", None)
        if item is None:
            return
        self._open_detail_dialog(item)

    def _open_detail_dialog(self, item: ExploreMediaItem) -> None:
        dialog = Adw.Dialog(
            title=item.title,
            content_width=540,
            content_height=580,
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
        spinner_box.append(Gtk.Label(label=_("Loading details…")))
        stack.add_named(spinner_box, "loading")

        detail_scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        detail_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14)
        detail_box.set_margin_top(16)
        detail_box.set_margin_bottom(24)
        detail_box.set_margin_start(20)
        detail_box.set_margin_end(20)
        detail_scroll.set_child(detail_box)
        stack.add_named(detail_scroll, "content")

        toolbar_view.set_content(stack)
        dialog.set_child(toolbar_view)
        dialog.present(self._get_window())

        client = self._build_client()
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
                )
                err_lbl.add_css_class("error")
                detail_box.append(err_lbl)
                stack.set_visible_child_name("content")
                return False

            top = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=16)
            p_frame = Gtk.Frame()
            p_frame.add_css_class("krypton-poster-frame")
            p_frame.set_overflow(Gtk.Overflow.HIDDEN)
            p_frame.set_size_request(130, 190)
            p_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER)
            p_frame.set_child(p_pic)
            top.append(p_frame)
            if detail.poster_url:
                def load_d_img():
                    p = fetch_cached_image(detail.poster_url, headers=headers)
                    if p:
                        GLib.idle_add(lambda: p_pic.set_paintable(Gdk.Texture.new_from_filename(p)) or False)
                self._img_pool.submit(load_d_img)

            info = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6, hexpand=True)
            t_lbl = Gtk.Label(label=detail.title, xalign=0, wrap=True)
            t_lbl.add_css_class("title-2")
            info.append(t_lbl)
            if detail.tagline:
                tg = Gtk.Label(label=detail.tagline, xalign=0, wrap=True)
                tg.add_css_class("dim-label")
                info.append(tg)

            stats = []
            if detail.year:
                stats.append(detail.year)
            if detail.rating > 0:
                stats.append(f"★ {detail.rating:.1f}")
            if detail.runtime_min > 0:
                stats.append(f"{detail.runtime_min} min")
            if detail.seasons_count > 0:
                stats.append(f"{detail.seasons_count} seasons")
            if stats:
                s_lbl = Gtk.Label(label=" • ".join(stats), xalign=0)
                s_lbl.add_css_class("caption")
                info.append(s_lbl)

            if detail.genres:
                g_lbl = Gtk.Label(label=", ".join(detail.genres[:6]), xalign=0, wrap=True)
                g_lbl.add_css_class("dim-label")
                info.append(g_lbl)

            top.append(info)
            detail_box.append(top)

            if detail.overview:
                ov = Gtk.Label(label=detail.overview, xalign=0, wrap=True)
                detail_box.append(ov)

            if detail.credits:
                c_hdr = Gtk.Label(label=_("Cast & Crew"), xalign=0)
                c_hdr.add_css_class("heading")
                detail_box.append(c_hdr)
                group = Adw.PreferencesGroup()
                for c in detail.credits[:8]:
                    row = Adw.ActionRow(title=c.name, subtitle=c.role)
                    group.add(row)
                detail_box.append(group)

            stack.set_visible_child_name("content")
            return False

        threading.Thread(target=worker, daemon=True, name="krypton-explore-detail").start()

    def set_search_query(self, query: str) -> None:
        self._search_entry.set_text(query)
        self.load_explore()
