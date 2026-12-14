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

import logging
import threading
from concurrent.futures import ThreadPoolExecutor
from gettext import gettext as _
from typing import Callable

from gi.repository import Adw, GLib, Gtk, Pango

from .api_client import (
    ApiError,
    ExploreApiClient,
    ExploreFeed,
    ExploreMediaItem,
)
from .explore_detail_view import (
    build_artist_card,
    build_media_poster_card,
    load_picture_async,
    open_artist_dialog,
    open_title_detail_dialog,
)
from .storage import (
    load_auth_secrets,
    resolve_api_base_url,
)
from .ui_helpers import make_page_header

logger = logging.getLogger(__name__)


class ExplorePage(Gtk.Box):
    """100% live API-driven Netflix + TMDb blended Explore catalog, posters & artists."""

    def __init__(
        self,
        on_open_url_in_player: Callable[[str], None],
        get_parent_window: Callable[[], Gtk.Window],
        on_nav_changed: Callable[[], None] | None = None,
    ):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=0)
        self.add_css_class("krypton-hub-page")

        self._on_open_url_in_player = on_open_url_in_player
        self._get_window = get_parent_window
        self._on_nav_changed = on_nav_changed

        self._active_category = "all"
        self._category_buttons: dict[str, Gtk.ToggleButton] = {}
        self._generation = 0
        self._img_pool = ThreadPoolExecutor(max_workers=6, thread_name_prefix="krypton-explore-img")

        self._hero_items: list[ExploreMediaItem] = []
        self._hero_index = 0
        self._hero_hovered = False
        self._hero_timer_id: int = 0
        self._hero_headers: dict[str, str] | None = None

        self._build_ui()
        self.connect("unmap", lambda *_: self._stop_hero_timer())

    def _build_client(self) -> ExploreApiClient:
        secrets = load_auth_secrets()
        api_url = resolve_api_base_url()
        provider = "gateway" if api_url else ("tmdb" if secrets.get("tmdb_api_key") else "imdb")
        return ExploreApiClient(
            provider=provider,
            api_base_url=api_url,
            client_key=secrets.get("api_client_key", ""),
            tmdb_api_key=secrets.get("tmdb_api_key", ""),
        )

    def _build_ui(self) -> None:
        self._search_entry = Gtk.SearchEntry(placeholder_text=_("Search titles, K-dramas, artists…"))
        self._search_entry.set_width_chars(26)
        self._search_entry.connect("activate", lambda *_: self.load_explore())
        self._search_entry.connect("search-changed", self._on_search_cleared)

        refresh_btn = Gtk.Button(
            icon_name="krypton-refresh-symbolic",
            tooltip_text=_("Reload Catalog"),
        )
        refresh_btn.add_css_class("circular")
        refresh_btn.add_css_class("krypton-icon-pill")
        refresh_btn.connect("clicked", lambda *_: self.load_explore())

        top_bar, _hdr = make_page_header(
            _("Explore"),
            subtitle=_("Trending shows, K-Dramas, TMDb posters & cast profiles powered by live APIs."),
            actions=[self._search_entry, refresh_btn],
        )
        root_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0, vexpand=True, hexpand=True)
        root_box.append(top_bar)

        # Category Filter Pills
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
        root_box.append(cat_scroll)

        # Stack: loading | feed | grid | error | empty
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
        loading_box.append(Gtk.Label(label=_("Fetching Netflix & TMDb showcase from live API…")))
        self._stack.add_named(loading_box, "loading")

        # Curated Netflix + TMDb Multi-Shelf Feed
        feed_scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        feed_scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        self._feed_box = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=20,
            margin_start=24,
            margin_end=24,
            margin_top=6,
            margin_bottom=64,
        )
        feed_scroll.set_child(self._feed_box)
        self._stack.add_named(feed_scroll, "feed")

        # Vertical Grid for Specific Category / See All / Search
        grid_scroll = Gtk.ScrolledWindow(vexpand=True, hexpand=True)
        grid_scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        self._flow_box = Gtk.FlowBox(
            valign=Gtk.Align.START,
            selection_mode=Gtk.SelectionMode.NONE,
            homogeneous=False,
            min_children_per_line=2,
            max_children_per_line=7,
            column_spacing=12,
            row_spacing=14,
            margin_start=20,
            margin_end=20,
            margin_top=6,
            margin_bottom=56,
        )
        self._flow_box.connect("child-activated", self._on_card_activated)
        grid_scroll.set_child(self._flow_box)
        self._stack.add_named(grid_scroll, "grid")

        self._error_status = Adw.StatusPage(
            icon_name="krypton-warning-symbolic",
            title=_("API Request Failed"),
            description=_("Unable to reach Krypton Explore right now. Check your internet connection and try again."),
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
        err_actions.append(retry_btn)
        self._error_status.set_child(err_actions)
        self._stack.add_named(self._error_status, "error")

        empty_status = Adw.StatusPage(
            icon_name="krypton-explore-symbolic",
            title=_("No Titles Returned"),
            description=_("The API returned no results for this query."),
        )
        self._stack.add_named(empty_status, "empty")

        root_box.append(self._stack)

        self._nav_view = Adw.NavigationView(vexpand=True, hexpand=True)
        self._nav_view.set_pop_on_escape(True)
        self._root_page = Adw.NavigationPage(tag="explore-root", title=_("Explore"), child=root_box)
        self._nav_view.add(self._root_page)
        self._nav_view.connect("pushed", lambda *_: self._notify_nav_changed())
        self._nav_view.connect("popped", lambda *_: self._notify_nav_changed())
        self.append(self._nav_view)

    def _notify_nav_changed(self) -> None:
        if self._on_nav_changed is not None:
            try:
                self._on_nav_changed()
            except Exception:
                pass

    def can_go_back(self) -> bool:
        return self._nav_view.get_navigation_stack().get_n_items() > 1

    def navigate_up(self) -> bool:
        if self.can_go_back():
            return bool(self._nav_view.pop())
        return False

    def pop_to_root(self) -> None:
        if self.can_go_back():
            self._nav_view.pop_to_tag("explore-root")

    def _on_category_toggled(self, btn: Gtk.ToggleButton, cat_id: str) -> None:
        if not btn.get_active():
            return
        self._active_category = cat_id
        self._search_entry.set_text("")
        self.pop_to_root()
        self.load_explore()

    def _on_search_cleared(self, entry: Gtk.SearchEntry) -> None:
        if entry.get_text().strip() == "":
            self.load_explore()

    def _select_category(self, cat_id: str) -> None:
        btn = self._category_buttons.get(cat_id)
        if btn is not None and not btn.get_active():
            btn.set_active(True)
        elif btn is not None:
            self._active_category = cat_id
            self._search_entry.set_text("")
            self.load_explore()

    def ensure_loaded(self) -> None:
        if (
            self._feed_box.get_first_child() is None
            and self._flow_box.get_child_at_index(0) is None
        ):
            self.load_explore()

    def load_explore(self) -> None:
        self._generation += 1
        gen = self._generation
        self._stop_hero_timer()

        query = self._search_entry.get_text().strip()
        category = self._active_category
        client = self._build_client()
        self._stack.set_visible_child_name("loading")

        def worker() -> None:
            try:
                if not query and category == "all":
                    feed = client.fetch_feed()
                    logger.info(
                        "Explore feed loaded %d hero items, %d shelves",
                        len(feed.hero_items),
                        len(feed.rows),
                    )
                    GLib.idle_add(self._apply_feed, gen, feed, None)
                else:
                    items = client.search(query) if query else client.fetch_category(category)
                    logger.info(
                        "Explore loaded %d items (category=%s query=%r)",
                        len(items),
                        category,
                        query,
                    )
                    GLib.idle_add(self._apply_items, gen, items, None)
            except ApiError as err:
                logger.warning("Explore API error: %s", err)
                GLib.idle_add(self._apply_error, gen, str(err))
            except Exception as err:
                logger.warning("Explore error: %s", err)
                GLib.idle_add(self._apply_error, gen, str(err))

        threading.Thread(target=worker, daemon=True, name="krypton-explore-fetch").start()

    def _clear_feed(self) -> None:
        while child := self._feed_box.get_first_child():
            self._feed_box.remove(child)

    def _clear_grid(self) -> None:
        while child := self._flow_box.get_child_at_index(0):
            self._flow_box.remove(child)

    def _apply_error(self, gen: int, error_msg: str) -> bool:
        if gen != self._generation:
            return False
        self._clear_feed()
        self._clear_grid()
        self._error_status.set_description(error_msg)
        self._stack.set_visible_child_name("error")
        return False

    def _apply_feed(self, gen: int, feed: ExploreFeed, error_msg: str | None) -> bool:
        if gen != self._generation:
            return False
        self._clear_feed()
        self._clear_grid()
        if error_msg:
            return self._apply_error(gen, error_msg)
        if not feed.rows and not feed.hero_items:
            self._stack.set_visible_child_name("empty")
            return False

        client = self._build_client()
        headers = {"X-Arch-Client-Key": client.client_key} if client.client_key else None
        self._hero_headers = headers

        if feed.hero_items:
            hero_widget = self._build_hero_billboard(feed.hero_items, headers)
            self._feed_box.append(hero_widget)

        for sec_id, sec_title, sec_items in feed.rows:
            self._feed_box.append(
                self._build_shelf_row(sec_id, sec_title, sec_items, headers)
            )

        self._stack.set_visible_child_name("feed")
        return False

    def _build_hero_billboard(
        self,
        items: list[ExploreMediaItem],
        headers: dict[str, str] | None,
    ) -> Gtk.Widget:
        self._hero_items = items
        self._hero_index = 0

        hero = Gtk.Overlay()
        hero.add_css_class("krypton-explore-hero")
        hero.set_size_request(-1, 360)
        hero.set_overflow(Gtk.Overflow.HIDDEN)

        motion = Gtk.EventControllerMotion()
        motion.connect("enter", lambda *_: setattr(self, "_hero_hovered", True))
        motion.connect("leave", lambda *_: setattr(self, "_hero_hovered", False))
        hero.add_controller(motion)

        bg_pic = Gtk.Picture(content_fit=Gtk.ContentFit.COVER, hexpand=True, vexpand=True)
        bg_box = Gtk.Box(hexpand=True, vexpand=True)
        bg_box.set_size_request(-1, 360)
        bg_box.append(bg_pic)
        hero.set_child(bg_box)

        scrim = Gtk.Box(hexpand=True, vexpand=True)
        scrim.add_css_class("krypton-explore-hero-scrim")
        hero.add_overlay(scrim)

        fg = Gtk.Box(
            orientation=Gtk.Orientation.VERTICAL,
            spacing=10,
            margin_top=20,
            margin_bottom=20,
            margin_start=24,
            margin_end=24,
        )

        # Top Bar: Trending Pill + Rating Pill
        top_badges = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        trend_pill = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        trend_pill.add_css_class("krypton-hero-trending-pill")
        dot = Gtk.Box()
        dot.add_css_class("krypton-netflix-dot")
        dot.set_valign(Gtk.Align.CENTER)
        eyebrow_lbl = Gtk.Label(label="#1 TRENDING")
        eyebrow_lbl.add_css_class("krypton-hero-eyebrow")
        trend_pill.append(dot)
        trend_pill.append(eyebrow_lbl)
        top_badges.append(trend_pill)

        rating_lbl = Gtk.Label(label="")
        rating_lbl.add_css_class("krypton-tmdb-rating-pill")
        top_badges.append(rating_lbl)

        spacer = Gtk.Box(hexpand=True)
        top_badges.append(spacer)

        prev_btn = Gtk.Button(icon_name="krypton-back-symbolic", tooltip_text=_("Previous spotlight"))
        prev_btn.add_css_class("krypton-hero-secondary")
        next_btn = Gtk.Button(icon_name="krypton-forward-symbolic", tooltip_text=_("Next spotlight"))
        next_btn.add_css_class("krypton-hero-secondary")
        top_badges.append(prev_btn)
        top_badges.append(next_btn)
        fg.append(top_badges)

        mid_spacer = Gtk.Box(vexpand=True)
        fg.append(mid_spacer)

        # Bottom Title Artwork (Official API ClearLogo PNG -> typography fallback)
        logo_pic = Gtk.Picture(content_fit=Gtk.ContentFit.CONTAIN, halign=Gtk.Align.START)
        logo_pic.set_size_request(310, 92)
        logo_pic.set_visible(False)
        fg.append(logo_pic)

        title_lbl = Gtk.Label(xalign=0, wrap=True, max_width_chars=28)
        title_lbl.add_css_class("krypton-hero-title")
        fg.append(title_lbl)

        overview_lbl = Gtk.Label(
            xalign=0,
            wrap=True,
            lines=2,
            max_width_chars=66,
            ellipsize=Pango.EllipsizeMode.END,
        )
        overview_lbl.add_css_class("krypton-hero-overview")
        fg.append(overview_lbl)

        # Bottom CTA Row + Indicator Dots
        bottom_bar = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12)
        cta_btn = Gtk.Button(label=_("Explore & Posters"))
        cta_btn.add_css_class("krypton-hero-cta")
        bottom_bar.append(cta_btn)

        info_lbl = Gtk.Label(label="", xalign=0)
        info_lbl.add_css_class("krypton-tmdb-chip")
        bottom_bar.append(info_lbl)

        dot_spacer = Gtk.Box(hexpand=True)
        bottom_bar.append(dot_spacer)

        dots_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6, valign=Gtk.Align.CENTER)
        dot_widgets: list[Gtk.Box] = []
        for _i in items:
            d = Gtk.Box(valign=Gtk.Align.CENTER)
            d.add_css_class("krypton-hero-dot")
            dots_box.append(d)
            dot_widgets.append(d)
        bottom_bar.append(dots_box)
        fg.append(bottom_bar)

        hero.add_overlay(fg)

        self._hero_widgets = {
            "bg_pic": bg_pic,
            "logo_pic": logo_pic,
            "title_lbl": title_lbl,
            "eyebrow_lbl": eyebrow_lbl,
            "rating_lbl": rating_lbl,
            "overview_lbl": overview_lbl,
            "info_lbl": info_lbl,
            "dots": dot_widgets,
            "headers": headers,
        }

        cta_btn.connect("clicked", lambda *_: self._open_current_hero())
        prev_btn.connect("clicked", lambda *_: self._step_hero(-1))
        next_btn.connect("clicked", lambda *_: self._step_hero(1))

        self._render_hero_slide(0)
        if len(items) > 1:
            self._hero_timer_id = GLib.timeout_add_seconds(5, self._on_hero_tick)
        return hero

    def _render_hero_slide(self, idx: int) -> None:
        if not self._hero_items:
            return
        idx = idx % len(self._hero_items)
        self._hero_index = idx
        item = self._hero_items[idx]
        w = self._hero_widgets

        kind_txt = _("SERIES") if item.media_type == "tv" else _("MOVIE")
        w["eyebrow_lbl"].set_text(f"#{idx + 1} TRENDING • {kind_txt}")
        if item.rating > 0:
            w["rating_lbl"].set_text(f"★ {item.rating:.1f} TMDb")
            w["rating_lbl"].set_visible(True)
        else:
            w["rating_lbl"].set_visible(False)

        w["title_lbl"].set_text(item.title)
        w["title_lbl"].set_visible(True)
        w["logo_pic"].set_visible(False)
        w["overview_lbl"].set_text(item.overview or "")
        w["overview_lbl"].set_visible(bool(item.overview))
        w["info_lbl"].set_text(item.year or kind_txt)

        for di, dot in enumerate(w["dots"]):
            if di == idx:
                dot.add_css_class("krypton-hero-dot-active")
            else:
                dot.remove_css_class("krypton-hero-dot-active")

        headers = w["headers"]
        bg_url = item.backdrop_url or item.poster_url
        if bg_url:
            load_picture_async(self._img_pool, bg_url, headers, w["bg_pic"])
        if item.logo_url:
            load_picture_async(
                self._img_pool,
                item.logo_url,
                headers,
                w["logo_pic"],
                show_widget=w["logo_pic"],
                fallback_widget=w["title_lbl"],
            )

    def _step_hero(self, delta: int) -> None:
        if not self._hero_items:
            return
        self._render_hero_slide(self._hero_index + delta)

    def _on_hero_tick(self) -> bool:
        if not self._hero_items or self._active_category != "all":
            self._hero_timer_id = 0
            return False
        if not self._hero_hovered and self.get_mapped():
            self._step_hero(1)
        return True

    def _stop_hero_timer(self) -> None:
        if self._hero_timer_id:
            GLib.source_remove(self._hero_timer_id)
            self._hero_timer_id = 0

    def _open_current_hero(self) -> None:
        if not self._hero_items:
            return
        item = self._hero_items[self._hero_index % len(self._hero_items)]
        self._activate_item(item)

    def _build_shelf_row(
        self,
        sec_id: str,
        sec_title: str,
        items: list[ExploreMediaItem],
        headers: dict[str, str] | None,
    ) -> Gtk.Box:
        sec = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)

        hdr_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        t_lbl = Gtk.Label(label=_(sec_title), xalign=0, hexpand=True)
        t_lbl.add_css_class("krypton-shelf-title")
        hdr_row.append(t_lbl)

        see_all = Gtk.Button(label=_("See All"))
        see_all.add_css_class("pill")
        see_all.add_css_class("flat")
        see_all.connect("clicked", lambda *_, cid=sec_id: self._select_category(cid))
        hdr_row.append(see_all)
        sec.append(hdr_row)

        scroller = Gtk.ScrolledWindow(hexpand=True)
        scroller.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
        row_box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=12, margin_bottom=4)

        for item in items[:20]:
            if item.media_type == "person":
                row_box.append(
                    build_artist_card(
                        name=item.title,
                        subtitle=item.department or item.overview or _("Artist"),
                        image_url=item.poster_url,
                        headers=headers,
                        pool=self._img_pool,
                        on_activate=lambda it=item: self._activate_item(it),
                    )
                )
            else:
                row_box.append(
                    build_media_poster_card(
                        item,
                        headers,
                        self._img_pool,
                        on_activate=self._activate_item,
                    )
                )

        scroller.set_child(row_box)
        sec.append(scroller)
        return sec

    def _apply_items(self, gen: int, items: list[ExploreMediaItem], error_msg: str | None) -> bool:
        if gen != self._generation:
            return False
        self._clear_feed()
        self._clear_grid()
        if error_msg:
            return self._apply_error(gen, error_msg)
        if not items:
            self._stack.set_visible_child_name("empty")
            return False

        client = self._build_client()
        headers = {"X-Arch-Client-Key": client.client_key} if client.client_key else None

        for item in items:
            fb_child = Gtk.FlowBoxChild()
            fb_child._item = item  # type: ignore[attr-defined]
            if item.media_type == "person":
                card = build_artist_card(
                    name=item.title,
                    subtitle=item.department or item.overview or _("Artist"),
                    image_url=item.poster_url,
                    headers=headers,
                    pool=self._img_pool,
                    on_activate=lambda it=item: self._activate_item(it),
                )
            else:
                card = build_media_poster_card(
                    item,
                    headers,
                    self._img_pool,
                    on_activate=self._activate_item,
                )
            fb_child.set_child(card)
            self._flow_box.append(fb_child)

        self._stack.set_visible_child_name("grid")
        return False

    def _on_card_activated(self, _flow: Gtk.FlowBox, child: Gtk.FlowBoxChild) -> None:
        item = getattr(child, "_item", None)
        if item is not None:
            self._activate_item(item)

    def _activate_item(self, item: ExploreMediaItem) -> None:
        if item.media_type == "person":
            open_artist_dialog(
                self._get_window(),
                item.item_id,
                item.title,
                self._build_client,
                self._img_pool,
                nav_view=self._nav_view,
            )
            return
        open_title_detail_dialog(
            self._get_window(),
            item,
            self._build_client,
            self._img_pool,
            nav_view=self._nav_view,
        )

    def set_search_query(self, query: str) -> None:
        self.pop_to_root()
        self._search_entry.set_text(query)
        self.load_explore()
