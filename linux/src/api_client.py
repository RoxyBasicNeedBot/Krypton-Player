# api_client.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

import hashlib
import json
import logging
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field
from typing import Any, Callable

from .crash_reporting import scrub_sensitive_text
from .storage import IMAGE_CACHE_DIR, normalize_api_base_url

logger = logging.getLogger(__name__)

IMDB_API_BASE = "https://api.imdbapi.dev"
TMDB_DIRECT_BASE = "https://api.themoviedb.org/3"
TMDB_DIRECT_IMG_BASE = "https://image.tmdb.org/t/p"
def _resolve_app_version() -> str:
    main_mod = sys.modules.get("__main__")
    ver = str(getattr(main_mod, "VERSION", "") or "").strip()
    if ver and ver != "@VERSION@":
        return ver
    return "0.16.4"


def _user_agent() -> str:
    return f"KryptonPlayer/{_resolve_app_version()} (Linux)"


USER_AGENT = _user_agent()
REQUEST_TIMEOUT = 15


class ApiError(Exception):
    """Structured error raised on HTTP, TLS, DNS, or gateway failures."""


@dataclass
class ExploreMediaItem:
    item_id: str
    title: str
    media_type: str  # "movie" | "tv" | "person"
    poster_url: str = ""
    backdrop_url: str = ""
    rating: float = 0.0
    year: str = ""
    overview: str = ""
    provider: str = "imdb"  # "imdb" | "tmdb"
    logo_url: str = ""
    department: str = ""


@dataclass
class ExploreCredit:
    name: str
    role: str
    category: str
    image_url: str = ""
    person_id: str = ""


@dataclass
class ExploreImageAsset:
    url: str
    full_url: str = ""
    width: int = 0
    height: int = 0
    lang: str = ""
    kind: str = "poster"


@dataclass
class ExploreMediaDetail:
    item_id: str
    title: str
    media_type: str
    poster_url: str = ""
    backdrop_url: str = ""
    logo_url: str = ""
    rating: float = 0.0
    vote_count: int = 0
    year: str = ""
    runtime_min: int = 0
    genres: list[str] = field(default_factory=list)
    overview: str = ""
    tagline: str = ""
    credits: list[ExploreCredit] = field(default_factory=list)
    seasons_count: int = 0
    provider: str = "imdb"
    posters: list[ExploreImageAsset] = field(default_factory=list)
    backdrops: list[ExploreImageAsset] = field(default_factory=list)
    recommendations: list[ExploreMediaItem] = field(default_factory=list)
    trailer_key: str = ""
    status: str = ""
    network_names: list[str] = field(default_factory=list)


@dataclass
class ExplorePersonDetail:
    person_id: str
    name: str
    profile_url: str = ""
    department: str = ""
    birthday: str = ""
    place_of_birth: str = ""
    biography: str = ""
    credits_count: int = 0
    also_known_as: list[str] = field(default_factory=list)
    known_for: list[ExploreMediaItem] = field(default_factory=list)
    images: list[ExploreImageAsset] = field(default_factory=list)
    provider: str = "tmdb"


@dataclass
class ExploreFeed:
    hero_items: list[ExploreMediaItem] = field(default_factory=list)
    rows: list[tuple[str, str, list[ExploreMediaItem]]] = field(default_factory=list)


@dataclass
class StreamConfig:
    bot_token: str = ""
    api_id: int = 0
    api_hash: str = ""


@dataclass
class TelegramProfile:
    user_id: int
    username: str = ""
    first_name: str = ""
    profile_photo: str = ""
    stream_config: StreamConfig | None = None


@dataclass
class TelegramChannelItem:
    channel_id: int
    username: str = ""
    title: str = ""
    photo: str = ""
    member_count: int = 0
    video_count: int = 0
    post_count: int = 0


@dataclass
class TelegramVideoItem:
    file_id: str
    title: str
    file_size: int = 0
    duration_sec: float = 0.0
    mime_type: str = ""
    width: int = 0
    height: int = 0
    chat_id: int = 0
    message_id: int = 0
    stream_url: str = ""
    thumb_url: str = ""
    added_at: str = ""
    is_image: bool = False
    channel_username: str = ""


def _http_json(
    url: str,
    method: str = "GET",
    body: dict[str, Any] | None = None,
    headers: dict[str, str] | None = None,
    timeout: int = REQUEST_TIMEOUT,
) -> Any:
    req_headers = {
        "User-Agent": _user_agent(),
        "Accept": "application/json",
    }
    if headers:
        req_headers.update(headers)

    payload: bytes | None = None
    if body is not None:
        payload = json.dumps(body).encode("utf-8")
        req_headers["Content-Type"] = "application/json"

    safe_url = scrub_sensitive_text(url)
    t0 = time.monotonic()
    req = urllib.request.Request(url, data=payload, headers=req_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8")
            elapsed_ms = int((time.monotonic() - t0) * 1000)
            logger.info(
                "API %s %s -> %d (%d ms, %d bytes)",
                method,
                safe_url,
                resp.status,
                elapsed_ms,
                len(raw),
            )
            return json.loads(raw) if raw.strip() else {}
    except urllib.error.HTTPError as err:
        detail = ""
        try:
            err_body = err.read().decode("utf-8", errors="replace").strip()
            parsed = json.loads(err_body)
            if isinstance(parsed, dict):
                detail = str(parsed.get("detail") or parsed.get("message") or parsed.get("error") or err_body[:180])
            else:
                detail = err_body[:180]
        except Exception:
            detail = err.reason or str(err.code)
        finally:
            try:
                err.close()
            except Exception:
                pass
        elapsed_ms = int((time.monotonic() - t0) * 1000)
        logger.warning(
            "API %s %s -> HTTP %d (%d ms): %s",
            method,
            safe_url,
            err.code,
            elapsed_ms,
            scrub_sensitive_text(detail),
        )
        raise ApiError(f"HTTP {err.code}: {detail}") from err
    except urllib.error.URLError as err:
        elapsed_ms = int((time.monotonic() - t0) * 1000)
        logger.warning(
            "API %s %s -> network error (%d ms): %s",
            method,
            safe_url,
            elapsed_ms,
            err.reason,
        )
        raise ApiError(f"Network unreachable: {err.reason}") from err
    except Exception as err:
        elapsed_ms = int((time.monotonic() - t0) * 1000)
        logger.warning(
            "API %s %s -> error (%d ms): %s",
            method,
            safe_url,
            elapsed_ms,
            scrub_sensitive_text(str(err)),
        )
        raise ApiError(str(err)) from err


def fetch_cached_image(
    url: str,
    headers: dict[str, str] | None = None,
    timeout: int = 12,
) -> str | None:
    """Fetch remote poster/thumbnail image into IMAGE_CACHE_DIR and return local path."""
    if not url or not url.startswith(("http://", "https://")):
        return None
    digest = hashlib.sha256(url.encode("utf-8")).hexdigest()[:24]
    dest = os.path.join(IMAGE_CACHE_DIR, f"{digest}.img")
    if os.path.exists(dest) and os.path.getsize(dest) > 128:
        return dest

    req_headers = {"User-Agent": _user_agent()}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(url, headers=req_headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            data = resp.read()
        if len(data) < 64:
            return None
        tmp = f"{dest}.tmp"
        with open(tmp, "wb") as fh:
            fh.write(data)
        os.replace(tmp, dest)
        return dest
    except Exception:
        return None


def _gateway_headers(client_key: str = "") -> dict[str, str]:
    headers = {"User-Agent": _user_agent()}
    if client_key.strip():
        headers["X-Arch-Client-Key"] = client_key.strip()
    return headers


class ExploreApiClient:
    """Fetches Explore catalog and details purely from live IMDb or Gateway/TMDB APIs."""

    CATEGORIES = [
        ("all", "For You"),
        ("trending", "Trending Now"),
        ("kdrama", "K-Dramas"),
        ("popular_movies", "Popular Movies"),
        ("popular_tv", "TV Series"),
        ("top_rated", "Top Rated"),
        ("action", "Action"),
        ("comedy", "Comedy"),
        ("scifi", "Sci-Fi"),
        ("popular_actors", "Artists & Cast"),
    ]

    FEED_SECTIONS = [
        ("trending", "Trending Now"),
        ("kdrama", "K-Dramas"),
        ("popular_movies", "Popular Movies"),
        ("popular_tv", "Top Rated Series"),
        ("popular_actors", "Popular Artists & Cast"),
        ("action", "Action & Adventure"),
        ("scifi", "Sci-Fi & Thriller"),
    ]

    def __init__(
        self,
        provider: str = "imdb",
        api_base_url: str = "",
        client_key: str = "",
        tmdb_api_key: str = "",
    ):
        self.provider = provider if provider in ("imdb", "gateway", "tmdb", "auto") else "auto"
        self.api_base_url = normalize_api_base_url(api_base_url)
        self.client_key = client_key.strip()
        self.tmdb_api_key = tmdb_api_key.strip()

    def _effective_provider(self) -> str:
        if self.provider == "gateway":
            if self.api_base_url:
                return "gateway"
            if self.tmdb_api_key:
                return "tmdb"
            raise ApiError("Backend gateway URL is not configured in this build.")
        if self.provider == "tmdb":
            if self.tmdb_api_key:
                return "tmdb"
            if self.api_base_url:
                return "gateway"
            raise ApiError("TMDB API key is not configured.")
        if self.provider == "auto":
            if self.api_base_url:
                return "gateway"
            if self.tmdb_api_key:
                return "tmdb"
        return "imdb"

    def _provider_chain(self) -> list[str]:
        """Build ordered non-duplicate fallback chain starting from resolved provider."""
        primary = self._effective_provider()
        candidates = [primary]
        if self.api_base_url:
            candidates.extend(["gateway", "gateway_imdb"])
        if self.tmdb_api_key:
            candidates.append("tmdb")
        # Only fall back to direct imdbapi.dev when no explicit missing-gateway error case
        candidates.append("imdb")
        seen: list[str] = []
        for mode in candidates:
            if mode not in seen:
                seen.append(mode)
        return seen

    def _run_with_fallback(self, fn: Callable[[str], Any]) -> Any:
        last_err: ApiError | None = None
        for mode in self._provider_chain():
            try:
                return fn(mode)
            except ApiError as err:
                last_err = err
                logger.warning("Explore mode %s failed (%s); trying next source", mode, err)
        if last_err is not None:
            raise last_err
        raise ApiError("No Explore API provider available.")

    def _imdb_request(self, path_and_query: str, use_gateway: bool = False) -> Any:
        clean = path_and_query.lstrip("/")
        if use_gateway and self.api_base_url:
            return _http_json(
                f"{self.api_base_url}imdb/{clean}",
                headers=_gateway_headers(self.client_key),
            )
        return _http_json(f"{IMDB_API_BASE}/{clean}")

    def _imdb_image(self, url: str) -> str:
        raw = str(url or "").strip()
        if not raw:
            return ""
        prefix = "https://m.media-amazon.com/images/"
        if self.api_base_url and raw.startswith(prefix):
            return f"{self.api_base_url}imdb/image/{raw[len(prefix):]}"
        return raw

    def fetch_category(self, category_id: str) -> list[ExploreMediaItem]:
        if category_id == "all":
            category_id = "trending"

        def _run(mode: str) -> list[ExploreMediaItem]:
            if mode == "imdb":
                return self._fetch_imdb_category(category_id, use_gateway=False)
            if mode == "gateway_imdb":
                return self._fetch_imdb_category(category_id, use_gateway=True)
            return self._fetch_tmdb_category(category_id, use_gateway=(mode == "gateway"))

        return self._run_with_fallback(_run)

    def fetch_title_logo(self, item_id: str, media_type: str) -> str:
        """Resolve an official transparent title logo (clearlogo PNG) when available."""
        if not item_id or item_id.startswith("tt") or media_type == "person":
            return ""
        kind = "tv" if media_type == "tv" else "movie"
        modes = [m for m in self._provider_chain() if m in ("gateway", "tmdb")]
        for mode in modes:
            try:
                use_gw = mode == "gateway"
                data = self._tmdb_request(
                    f"{kind}/{urllib.parse.quote(item_id)}/images?include_image_language=en,ko,null",
                    use_gateway=use_gw,
                )
                return self._pick_tmdb_logo(data.get("logos"), use_gateway=use_gw)
            except ApiError:
                continue
        return ""

    def fetch_feed(self) -> ExploreFeed:
        """Fetch Netflix-style curated horizontal shelves + hero titles with official logos."""
        section_results: dict[str, list[ExploreMediaItem]] = {}
        first_err: ApiError | None = None

        def _load_section(sec_id: str) -> tuple[str, list[ExploreMediaItem]]:
            return sec_id, self.fetch_category(sec_id)

        with ThreadPoolExecutor(max_workers=6, thread_name_prefix="krypton-feed") as pool:
            futs = [pool.submit(_load_section, sec_id) for sec_id, _ in self.FEED_SECTIONS]
            for fut in futs:
                try:
                    sid, items = fut.result()
                    section_results[sid] = items
                except ApiError as err:
                    if first_err is None:
                        first_err = err

        rows: list[tuple[str, str, list[ExploreMediaItem]]] = []
        for sec_id, sec_title in self.FEED_SECTIONS:
            items = section_results.get(sec_id) or []
            if items:
                rows.append((sec_id, sec_title, items))

        if not rows and first_err is not None:
            raise first_err

        hero_pool: list[ExploreMediaItem] = []
        seen_ids: set[tuple[str, str]] = set()
        for src in (
            section_results.get("trending") or [],
            section_results.get("kdrama") or [],
            section_results.get("popular_movies") or [],
        ):
            for it in src:
                if it.media_type == "person" or not (it.backdrop_url or it.poster_url):
                    continue
                k = (it.media_type, it.item_id)
                if k in seen_ids:
                    continue
                seen_ids.add(k)
                hero_pool.append(it)
                if len(hero_pool) >= 6:
                    break
            if len(hero_pool) >= 6:
                break

        if hero_pool:
            with ThreadPoolExecutor(max_workers=4, thread_name_prefix="krypton-hero-logo") as lpool:
                logo_futs = [
                    (it, lpool.submit(self.fetch_title_logo, it.item_id, it.media_type))
                    for it in hero_pool
                ]
                for it, lfut in logo_futs:
                    try:
                        logo = lfut.result()
                        if logo:
                            it.logo_url = logo
                    except Exception:
                        pass

        return ExploreFeed(hero_items=hero_pool, rows=rows)

    def search(self, query: str) -> list[ExploreMediaItem]:
        clean_q = (query or "").strip()
        if not clean_q:
            return []
        q = urllib.parse.quote(clean_q)

        def _run(mode: str) -> list[ExploreMediaItem]:
            if mode in ("imdb", "gateway_imdb"):
                data = self._imdb_request(
                    f"search/titles?query={q}&limit=24",
                    use_gateway=(mode == "gateway_imdb"),
                )
                return [
                    self._map_imdb_title(t, use_gateway=(mode == "gateway_imdb"))
                    for t in data.get("titles", [])
                    if t.get("id")
                ]

            data = self._tmdb_request(
                f"search/multi?query={q}&language=en-US&page=1",
                use_gateway=(mode == "gateway"),
            )
            items: list[ExploreMediaItem] = []
            for raw in data.get("results", []):
                mtype = raw.get("media_type", "movie")
                if mtype == "person":
                    img = self._tmdb_image(raw.get("profile_path"), use_gateway=(mode == "gateway"), size="w342")
                    items.append(
                        ExploreMediaItem(
                            item_id=str(raw.get("id", "")),
                            title=str(raw.get("name") or ""),
                            media_type="person",
                            poster_url=img,
                            overview=str(raw.get("known_for_department") or ""),
                            department=str(raw.get("known_for_department") or ""),
                            provider=mode,
                        )
                    )
                elif mtype in ("movie", "tv"):
                    items.append(self._map_tmdb_entry(raw, mtype, use_gateway=(mode == "gateway")))
            return [it for it in items if it.item_id and it.title]

        return self._run_with_fallback(_run)

    def fetch_detail(self, item_id: str, media_type: str) -> ExploreMediaDetail:
        if item_id.startswith("tt"):
            modes = ["gateway_imdb", "imdb"] if self.api_base_url else ["imdb"]
        else:
            modes = [m for m in self._provider_chain() if m in ("gateway", "tmdb")]
            if not modes:
                modes = ["imdb"]

        last_err: ApiError | None = None
        for mode in modes:
            try:
                if mode in ("imdb", "gateway_imdb") or item_id.startswith("tt"):
                    return self._fetch_imdb_detail(item_id, use_gateway=(mode == "gateway_imdb"))
                return self._fetch_tmdb_detail(item_id, media_type, use_gateway=(mode == "gateway"))
            except ApiError as err:
                last_err = err
        if last_err is not None:
            raise last_err
        raise ApiError("Failed loading title details.")

    def _fetch_imdb_detail(self, item_id: str, use_gateway: bool = False) -> ExploreMediaDetail:
        t = self._imdb_request(f"titles/{urllib.parse.quote(item_id)}", use_gateway=use_gateway)
        credits_list: list[ExploreCredit] = []
        try:
            cred_data = self._imdb_request(
                f"titles/{urllib.parse.quote(item_id)}/credits?pageSize=12",
                use_gateway=use_gateway,
            )
            for c in cred_data.get("credits", []):
                person = c.get("name") or {}
                chars = c.get("characters") or []
                role = ", ".join(chars) if chars else str(c.get("category") or "").title()
                p_img = self._imdb_image((person.get("primaryImage") or {}).get("url") or "")
                if person.get("displayName"):
                    credits_list.append(
                        ExploreCredit(
                            name=str(person["displayName"]),
                            role=role,
                            category=str(c.get("category") or ""),
                            image_url=p_img,
                            person_id=str(person.get("id") or ""),
                        )
                    )
        except ApiError:
            pass

        seasons_count = 0
        if str(t.get("type", "")).startswith("TV"):
            try:
                seasons_data = self._imdb_request(
                    f"titles/{urllib.parse.quote(item_id)}/seasons",
                    use_gateway=use_gateway,
                )
                seasons_count = len(seasons_data.get("seasons", []))
            except ApiError:
                pass

        rating_obj = t.get("rating") or {}
        img_obj = t.get("primaryImage") or {}
        runtime_sec = int(t.get("runtimeSeconds") or 0)
        return ExploreMediaDetail(
            item_id=str(t.get("id") or item_id),
            title=str(t.get("primaryTitle") or t.get("originalTitle") or ""),
            media_type="tv" if str(t.get("type", "")).startswith("TV") else "movie",
            poster_url=self._imdb_image(img_obj.get("url") or ""),
            rating=float(rating_obj.get("aggregateRating") or 0.0),
            vote_count=int(rating_obj.get("voteCount") or 0),
            year=str(t.get("startYear") or ""),
            runtime_min=runtime_sec // 60 if runtime_sec > 0 else 0,
            genres=[str(g) for g in (t.get("genres") or [])],
            overview=str(t.get("plot") or ""),
            credits=credits_list,
            seasons_count=seasons_count,
            provider="gateway" if use_gateway else "imdb",
        )

    def _pick_tmdb_logo(self, logos: Any, use_gateway: bool) -> str:
        if not isinstance(logos, list) or not logos:
            return ""
        chosen = None
        for lang in ("en", "", None):
            for entry in logos:
                if not isinstance(entry, dict) or not entry.get("file_path"):
                    continue
                if entry.get("iso_639_1") == lang:
                    chosen = entry.get("file_path")
                    break
            if chosen:
                break
        if not chosen:
            chosen = next(
                (e.get("file_path") for e in logos if isinstance(e, dict) and e.get("file_path")),
                None,
            )
        return self._tmdb_image(chosen, use_gateway=use_gateway, size="w500") if chosen else ""

    def _map_tmdb_images(
        self,
        raw_list: Any,
        use_gateway: bool,
        thumb_size: str,
        full_size: str,
        kind: str,
        limit: int = 24,
    ) -> list[ExploreImageAsset]:
        out: list[ExploreImageAsset] = []
        if not isinstance(raw_list, list):
            return out
        for entry in raw_list[:limit]:
            if not isinstance(entry, dict) or not entry.get("file_path"):
                continue
            fpath = entry["file_path"]
            thumb = self._tmdb_image(fpath, use_gateway=use_gateway, size=thumb_size)
            full = self._tmdb_image(fpath, use_gateway=use_gateway, size=full_size)
            if not thumb:
                continue
            out.append(
                ExploreImageAsset(
                    url=thumb,
                    full_url=full or thumb,
                    width=int(entry.get("width") or 0),
                    height=int(entry.get("height") or 0),
                    lang=str(entry.get("iso_639_1") or ""),
                    kind=kind,
                )
            )
        return out

    def _fetch_tmdb_detail(self, item_id: str, media_type: str, use_gateway: bool) -> ExploreMediaDetail:
        kind = "tv" if media_type == "tv" else "movie"
        d = self._tmdb_request(
            f"{kind}/{urllib.parse.quote(item_id)}?append_to_response=credits,images,videos,recommendations&include_image_language=en,ko,null&language=en-US",
            use_gateway=use_gateway,
        )
        credits_list = []
        for cast_item in ((d.get("credits") or {}).get("cast") or [])[:16]:
            credits_list.append(
                ExploreCredit(
                    name=str(cast_item.get("name") or ""),
                    role=str(cast_item.get("character") or "Cast"),
                    category="actor",
                    image_url=self._tmdb_image(cast_item.get("profile_path"), use_gateway=use_gateway, size="w342"),
                    person_id=str(cast_item.get("id") or ""),
                )
            )
        images_obj = d.get("images") or {}
        logo_url = self._pick_tmdb_logo(images_obj.get("logos"), use_gateway=use_gateway)
        posters = self._map_tmdb_images(
            images_obj.get("posters"),
            use_gateway=use_gateway,
            thumb_size="w342",
            full_size="w780",
            kind="poster",
            limit=24,
        )
        backdrops = self._map_tmdb_images(
            images_obj.get("backdrops"),
            use_gateway=use_gateway,
            thumb_size="w780",
            full_size="w1280",
            kind="backdrop",
            limit=12,
        )
        recs: list[ExploreMediaItem] = []
        for raw in ((d.get("recommendations") or {}).get("results") or [])[:14]:
            if isinstance(raw, dict) and raw.get("id"):
                rec_kind = str(raw.get("media_type") or kind)
                if rec_kind in ("movie", "tv"):
                    recs.append(self._map_tmdb_entry(raw, rec_kind, use_gateway=use_gateway))

        trailer_key = ""
        for vid in ((d.get("videos") or {}).get("results") or []):
            if (
                isinstance(vid, dict)
                and str(vid.get("site") or "").lower() == "youtube"
                and str(vid.get("type") or "").lower() in ("trailer", "teaser")
                and vid.get("key")
            ):
                trailer_key = str(vid["key"])
                if str(vid.get("type") or "").lower() == "trailer":
                    break

        runtime_val = d.get("runtime") or (d.get("episode_run_time") or [0])[0] or 0
        date_val = str(d.get("release_date") or d.get("first_air_date") or "")
        networks = [
            str(n.get("name"))
            for n in (d.get("networks") or [])
            if isinstance(n, dict) and n.get("name")
        ]
        return ExploreMediaDetail(
            item_id=str(d.get("id") or item_id),
            title=str(d.get("title") or d.get("name") or ""),
            media_type=kind,
            poster_url=self._tmdb_image(d.get("poster_path"), use_gateway=use_gateway, size="w500"),
            backdrop_url=self._tmdb_image(d.get("backdrop_path"), use_gateway=use_gateway, size="w1280"),
            logo_url=logo_url,
            rating=float(d.get("vote_average") or 0.0),
            vote_count=int(d.get("vote_count") or 0),
            year=date_val[:4],
            runtime_min=int(runtime_val or 0),
            genres=[str(g.get("name")) for g in (d.get("genres") or []) if g.get("name")],
            overview=str(d.get("overview") or ""),
            tagline=str(d.get("tagline") or ""),
            credits=credits_list,
            seasons_count=int(d.get("number_of_seasons") or 0),
            provider="gateway" if use_gateway else "tmdb",
            posters=posters,
            backdrops=backdrops,
            recommendations=recs,
            trailer_key=trailer_key,
            status=str(d.get("status") or ""),
            network_names=networks,
        )

    def fetch_person_detail(self, person_id: str) -> ExplorePersonDetail:
        """Fetch full TMDb Artist / Cast profile, Known For filmography, and portrait images."""
        modes = [m for m in self._provider_chain() if m in ("gateway", "tmdb")]
        if not modes:
            raise ApiError("TMDB artist lookup requires gateway or TMDB API key.")

        last_err: ApiError | None = None
        for mode in modes:
            use_gw = mode == "gateway"
            try:
                d = self._tmdb_request(
                    f"person/{urllib.parse.quote(str(person_id))}?append_to_response=combined_credits,images&language=en-US",
                    use_gateway=use_gw,
                )
                cast_raw = (d.get("combined_credits") or {}).get("cast") or []
                seen_work: set[tuple[str, str]] = set()
                known_for: list[ExploreMediaItem] = []
                sorted_cast = sorted(
                    [c for c in cast_raw if isinstance(c, dict) and c.get("id")],
                    key=lambda x: (float(x.get("vote_count") or 0) * 0.01 + float(x.get("popularity") or 0)),
                    reverse=True,
                )
                for work in sorted_cast:
                    mtype = str(work.get("media_type") or "movie")
                    if mtype not in ("movie", "tv"):
                        continue
                    key = (mtype, str(work.get("id")))
                    if key in seen_work:
                        continue
                    seen_work.add(key)
                    mapped = self._map_tmdb_entry(work, mtype, use_gateway=use_gw)
                    if mapped.poster_url:
                        known_for.append(mapped)
                    if len(known_for) >= 18:
                        break

                profiles = self._map_tmdb_images(
                    (d.get("images") or {}).get("profiles"),
                    use_gateway=use_gw,
                    thumb_size="w342",
                    full_size="h632",
                    kind="profile",
                    limit=12,
                )
                return ExplorePersonDetail(
                    person_id=str(d.get("id") or person_id),
                    name=str(d.get("name") or ""),
                    profile_url=self._tmdb_image(d.get("profile_path"), use_gateway=use_gw, size="h632"),
                    department=str(d.get("known_for_department") or "Acting"),
                    birthday=str(d.get("birthday") or ""),
                    place_of_birth=str(d.get("place_of_birth") or ""),
                    biography=str(d.get("biography") or ""),
                    credits_count=len(cast_raw),
                    also_known_as=[str(a) for a in (d.get("also_known_as") or []) if a][:4],
                    known_for=known_for,
                    images=profiles,
                    provider=mode,
                )
            except ApiError as err:
                last_err = err
        if last_err is not None:
            raise last_err
        raise ApiError("Failed loading artist profile.")

    def _fetch_imdb_category(self, category_id: str, use_gateway: bool = False) -> list[ExploreMediaItem]:
        if category_id == "popular_actors":
            return []
        params: dict[str, str] = {
            "sortBy": "SORT_BY_POPULARITY",
            "sortOrder": "DESC",
            "pageSize": "24",
        }
        if category_id == "popular_tv":
            params["types"] = "TV_SERIES"
        elif category_id == "kdrama":
            params["types"] = "TV_SERIES"
            params["countryCodes"] = "KR"
        elif category_id == "top_rated":
            params["types"] = "MOVIE"
            params["minAggregateRating"] = "7.8"
            params["minVoteCount"] = "50000"
            params["sortBy"] = "SORT_BY_USER_RATING"
        elif category_id == "action":
            params["types"] = "MOVIE"
            params["genres"] = "Action"
        elif category_id == "comedy":
            params["types"] = "MOVIE"
            params["genres"] = "Comedy"
        elif category_id == "scifi":
            params["types"] = "MOVIE"
            params["genres"] = "Sci-Fi"
        else:
            params["types"] = "MOVIE"

        qs = urllib.parse.urlencode(params)
        data = self._imdb_request(f"titles?{qs}", use_gateway=use_gateway)
        return [self._map_imdb_title(t, use_gateway=use_gateway) for t in data.get("titles", []) if t.get("id")]

    def _map_imdb_title(self, t: dict[str, Any], use_gateway: bool = False) -> ExploreMediaItem:
        rating_obj = t.get("rating") or {}
        img_obj = t.get("primaryImage") or {}
        t_type = str(t.get("type") or "")
        raw_img = str(img_obj.get("url") or "")
        return ExploreMediaItem(
            item_id=str(t.get("id") or ""),
            title=str(t.get("primaryTitle") or t.get("originalTitle") or ""),
            media_type="tv" if t_type.startswith("TV") else "movie",
            poster_url=self._imdb_image(raw_img) if use_gateway else raw_img,
            rating=float(rating_obj.get("aggregateRating") or 0.0),
            year=str(t.get("startYear") or ""),
            overview=str(t.get("plot") or ""),
            provider="gateway" if use_gateway else "imdb",
        )

    def _tmdb_image(self, path: Any, use_gateway: bool, size: str = "w500") -> str:
        p = str(path or "").strip()
        if not p:
            return ""
        if p.startswith(("http://", "https://")):
            return p
        clean = p if p.startswith("/") else f"/{p}"
        if use_gateway and self.api_base_url:
            return f"{self.api_base_url}tmdb/image/{size}{clean}"
        return f"{TMDB_DIRECT_IMG_BASE}/{size}{clean}"

    def _tmdb_request(self, path_and_query: str, use_gateway: bool) -> Any:
        if use_gateway and self.api_base_url:
            url = f"{self.api_base_url}tmdb/{path_and_query}"
            return _http_json(url, headers=_gateway_headers(self.client_key))
        sep = "&" if "?" in path_and_query else "?"
        url = f"{TMDB_DIRECT_BASE}/{path_and_query}{sep}api_key={urllib.parse.quote(self.tmdb_api_key)}"
        return _http_json(url)

    def _fetch_tmdb_category(self, category_id: str, use_gateway: bool) -> list[ExploreMediaItem]:
        if category_id == "popular_actors":
            data = self._tmdb_request("person/popular?language=en-US&page=1", use_gateway=use_gateway)
            people: list[ExploreMediaItem] = []
            for raw in data.get("results", []):
                if not raw.get("id") or not raw.get("name"):
                    continue
                img = self._tmdb_image(raw.get("profile_path"), use_gateway=use_gateway, size="w342")
                people.append(
                    ExploreMediaItem(
                        item_id=str(raw["id"]),
                        title=str(raw["name"]),
                        media_type="person",
                        poster_url=img,
                        overview=str(raw.get("known_for_department") or "Acting"),
                        department=str(raw.get("known_for_department") or "Acting"),
                        provider="gateway" if use_gateway else "tmdb",
                    )
                )
            return people

        route_map = {
            "trending": ("trending/all/week?language=en-US", "mixed"),
            "kdrama": ("discover/tv?with_origin_country=KR&sort_by=popularity.desc&language=en-US&page=1", "tv"),
            "popular_movies": ("trending/movie/week?language=en-US", "movie"),
            "popular_tv": ("trending/tv/week?language=en-US", "tv"),
            "top_rated": ("movie/top_rated?language=en-US&page=1", "movie"),
            "action": ("discover/movie?with_genres=28&sort_by=popularity.desc&language=en-US", "movie"),
            "comedy": ("discover/movie?with_genres=35&sort_by=popularity.desc&language=en-US", "movie"),
            "scifi": ("discover/movie?with_genres=878&sort_by=popularity.desc&language=en-US", "movie"),
        }
        endpoint, kind = route_map.get(category_id, route_map["popular_movies"])
        data = self._tmdb_request(endpoint, use_gateway=use_gateway)
        out: list[ExploreMediaItem] = []
        for r in data.get("results", []):
            if not r.get("id"):
                continue
            item_kind = str(r.get("media_type") or kind) if kind == "mixed" else kind
            if item_kind == "person":
                continue
            out.append(self._map_tmdb_entry(r, item_kind, use_gateway=use_gateway))
        return out

    def _map_tmdb_entry(self, raw: dict[str, Any], media_type: str, use_gateway: bool) -> ExploreMediaItem:
        date_str = str(raw.get("release_date") or raw.get("first_air_date") or "")
        return ExploreMediaItem(
            item_id=str(raw.get("id") or ""),
            title=str(raw.get("title") or raw.get("name") or ""),
            media_type=media_type,
            poster_url=self._tmdb_image(raw.get("poster_path"), use_gateway=use_gateway),
            backdrop_url=self._tmdb_image(raw.get("backdrop_path"), use_gateway=use_gateway, size="w1280"),
            rating=float(raw.get("vote_average") or 0.0),
            year=date_str[:4],
            overview=str(raw.get("overview") or ""),
            provider="gateway" if use_gateway else "tmdb",
        )


class TelegramApiClient:
    """Token-authenticated API client mirroring Android TelegramApi + NetworkConfig."""

    def __init__(self, api_base_url: str, token: str, client_key: str = ""):
        self.api_base_url = normalize_api_base_url(api_base_url)
        self.token = (token or "").strip()
        self.client_key = (client_key or "").strip()

    def _require_config(self) -> None:
        if not self.api_base_url:
            raise ApiError("Enter a valid Telegram API URL first (for example https://your-worker.example.com/).")
        if not self.token:
            raise ApiError("Enter your Telegram linking token to continue.")

    def _url(self, path: str, **params: Any) -> str:
        clean_path = path.lstrip("/")
        q: dict[str, Any] = {"token": self.token}
        for k, v in params.items():
            if v is not None and v != "":
                q[k] = v
        return f"{self.api_base_url}{clean_path}?{urllib.parse.urlencode(q)}"

    def verify_token(self) -> TelegramProfile:
        self._require_config()
        data = _http_json(
            self._url("api/auth/verify"),
            headers=_gateway_headers(self.client_key),
        )
        if not isinstance(data, dict) or not data.get("success"):
            msg = data.get("message") if isinstance(data, dict) else None
            raise ApiError(str(msg or "Invalid or expired Telegram linking token."))
        sc_raw = data.get("stream_config") if isinstance(data, dict) else None
        stream_cfg = None
        if isinstance(sc_raw, dict) and sc_raw.get("bot_token") and sc_raw.get("api_id") and sc_raw.get("api_hash"):
            stream_cfg = StreamConfig(
                bot_token=str(sc_raw["bot_token"]).strip(),
                api_id=int(sc_raw["api_id"]),
                api_hash=str(sc_raw["api_hash"]).strip(),
            )
        return TelegramProfile(
            user_id=int(data.get("user_id") or 0),
            username=str(data.get("username") or ""),
            first_name=str(data.get("first_name") or ""),
            profile_photo=str(data.get("profile_photo") or ""),
            stream_config=stream_cfg,
        )

    def get_videos(self) -> list[TelegramVideoItem]:
        self._require_config()
        data = _http_json(
            self._url("api/videos"),
            headers=_gateway_headers(self.client_key),
        )
        raw_list = data.get("videos", []) if isinstance(data, dict) else []
        out: list[TelegramVideoItem] = []
        for dto in raw_list:
            file_id = dto.get("file_id")
            if not file_id:
                continue
            chat_id = dto.get("chat_id")
            channel_id = dto.get("channel_id")
            user_id = dto.get("user_id")
            # Keep channel-originated posts separate from Personal Cloud (matches Android).
            if (channel_id and int(channel_id) != 0) or (
                chat_id is not None and int(chat_id) < 0 and int(chat_id) != int(user_id or 0)
            ):
                continue
            out.append(self._map_video(dto))
        return out

    def get_channels(self) -> list[TelegramChannelItem]:
        self._require_config()
        data = _http_json(
            self._url("api/channels"),
            headers=_gateway_headers(self.client_key),
        )
        raw_list = data.get("channels", []) if isinstance(data, dict) else []
        return [self._map_channel(c) for c in raw_list if c.get("channel_id") is not None]

    def add_channel(self, username: str) -> TelegramChannelItem:
        self._require_config()
        clean_user = (username or "").strip()
        if not clean_user:
            raise ApiError("Channel username or link cannot be empty.")
        data = _http_json(
            self._url("api/channels/add"),
            method="POST",
            body={"username": clean_user},
            headers=_gateway_headers(self.client_key),
        )
        return self._map_channel(data if isinstance(data, dict) else {})

    def remove_channel(self, channel_id: int) -> None:
        self._require_config()
        _http_json(
            self._url(f"api/channels/{int(channel_id)}"),
            method="DELETE",
            headers=_gateway_headers(self.client_key),
        )

    def get_channel_videos(
        self,
        channel_id: int,
        skip: int = 0,
        limit: int = 50,
        query: str | None = None,
        channel_username: str = "",
    ) -> list[TelegramVideoItem]:
        self._require_config()
        data = _http_json(
            self._url(
                f"api/channels/{int(channel_id)}/videos",
                skip=skip,
                limit=limit,
                q=query or None,
            ),
            headers=_gateway_headers(self.client_key),
        )
        raw_list = data.get("videos", []) if isinstance(data, dict) else []
        return [
            self._map_video(dto, channel_username=channel_username)
            for dto in raw_list
            if dto.get("file_id")
        ]

    def stream_url(self, file_id: str) -> str:
        return f"{self.api_base_url}api/stream/{urllib.parse.quote(file_id)}?token={urllib.parse.quote(self.token)}"

    def thumbnail_url(self, thumb_id: str) -> str:
        if not thumb_id:
            return ""
        if thumb_id.startswith(("http://", "https://", "data:image")):
            return thumb_id
        return f"{self.api_base_url}api/thumbnail/{urllib.parse.quote(thumb_id)}"

    def _map_channel(self, c: dict[str, Any]) -> TelegramChannelItem:
        return TelegramChannelItem(
            channel_id=int(c.get("channel_id") or 0),
            username=str(c.get("channel_username") or ""),
            title=str(c.get("channel_title") or c.get("channel_username") or "Channel"),
            photo=str(c.get("channel_photo") or ""),
            member_count=int(c.get("member_count") or 0),
            video_count=int(c.get("video_count") or 0),
            post_count=int(c.get("post_count") or 0),
        )

    def _map_video(self, dto: dict[str, Any], channel_username: str = "") -> TelegramVideoItem:
        file_id = str(dto.get("file_id") or "")
        file_name = str(dto.get("file_name") or "Video")
        mime_type = str(dto.get("mime_type") or "")
        lower_name = file_name.lower()
        is_image = mime_type.lower().startswith("image/") or lower_name.endswith(
            (".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".heic", ".heif")
        )
        thumb_raw = str(dto.get("thumb_file_id") or dto.get("thumb_url") or "")
        thumb_resolved = self.thumbnail_url(thumb_raw) if thumb_raw else (self.stream_url(file_id) if is_image else "")
        return TelegramVideoItem(
            file_id=file_id,
            title=file_name,
            file_size=int(dto.get("file_size") or 0),
            duration_sec=float(dto.get("duration") or 0.0),
            mime_type=mime_type,
            width=int(dto.get("width") or 0),
            height=int(dto.get("height") or 0),
            chat_id=int(dto.get("chat_id") or dto.get("channel_id") or 0),
            message_id=int(dto.get("message_id") or 0),
            stream_url=self.stream_url(file_id),
            thumb_url=thumb_resolved,
            added_at=str(dto.get("added_at") or ""),
            is_image=is_image,
            channel_username=str(dto.get("channel_username") or channel_username or ""),
        )


def download_to_file(
    url: str,
    dest_path: str,
    client_key: str = "",
    progress_cb: Callable[[int, int], None] | None = None,
) -> str:
    """Download a remote stream URL to dest_path atomically."""
    os.makedirs(os.path.dirname(dest_path), exist_ok=True)
    safe_url = scrub_sensitive_text(url)
    logger.info("Download start %s -> %s", safe_url, os.path.basename(dest_path))
    req = urllib.request.Request(url, headers=_gateway_headers(client_key))
    tmp = f"{dest_path}.part"
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            total = int(resp.headers.get("Content-Length") or 0)
            done = 0
            with open(tmp, "wb") as fh:
                while True:
                    chunk = resp.read(65536)
                    if not chunk:
                        break
                    fh.write(chunk)
                    done += len(chunk)
                    if progress_cb:
                        progress_cb(done, total)
        os.replace(tmp, dest_path)
        logger.info("Download complete %s (%d bytes)", os.path.basename(dest_path), done)
        return dest_path
    except Exception as err:
        logger.warning("Download failed %s: %s", safe_url, scrub_sensitive_text(str(err)))
        raise
