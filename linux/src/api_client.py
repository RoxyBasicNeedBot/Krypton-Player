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

import base64
import hashlib
import json
import logging
import os
import re
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field
from typing import Any, Callable

from .crash_reporting import scrub_sensitive_text
from .storage import IMAGE_CACHE_DIR, normalize_api_base_url, resolve_device_id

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
class ExploreCompany:
    company_id: str
    name: str
    logo_url: str = ""
    origin_country: str = ""
    kind: str = "company"  # "company" | "network"


@dataclass
class ExploreVideoAsset:
    key: str
    name: str
    site: str = "YouTube"
    video_type: str = "Trailer"
    official: bool = False
    thumb_url: str = ""


@dataclass
class ExploreWatchProvider:
    provider_id: str
    name: str
    logo_url: str = ""
    category: str = "stream"  # "stream" | "rent" | "buy"


@dataclass
class ExploreReview:
    author: str
    content: str
    rating: float = 0.0
    created_at: str = ""


@dataclass
class ExploreSeasonBrief:
    season_number: int
    name: str
    episode_count: int = 0
    air_date: str = ""
    poster_url: str = ""
    overview: str = ""


@dataclass
class ExploreEpisode:
    episode_number: int
    season_number: int
    name: str
    overview: str = ""
    still_url: str = ""
    runtime_min: int = 0
    air_date: str = ""
    rating: float = 0.0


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
    crew: list[ExploreCredit] = field(default_factory=list)
    certification: str = ""
    companies: list[ExploreCompany] = field(default_factory=list)
    networks: list[ExploreCompany] = field(default_factory=list)
    videos: list[ExploreVideoAsset] = field(default_factory=list)
    watch_providers: list[ExploreWatchProvider] = field(default_factory=list)
    similar: list[ExploreMediaItem] = field(default_factory=list)
    seasons: list[ExploreSeasonBrief] = field(default_factory=list)
    reviews: list[ExploreReview] = field(default_factory=list)
    collection_id: str = ""
    collection_name: str = ""
    collection_poster_url: str = ""
    collection_parts: list[ExploreMediaItem] = field(default_factory=list)
    original_language: str = ""
    original_title: str = ""
    budget: int = 0
    revenue: int = 0
    imdb_id: str = ""
    box_office_gross: str = ""
    parents_guide: list[tuple[str, str]] = field(default_factory=list)


@dataclass
class ExploreCompanyDetail:
    company_id: str
    name: str
    kind: str = "company"
    logo_url: str = ""
    headquarters: str = ""
    origin_country: str = ""
    homepage: str = ""
    description: str = ""
    parent_company: str = ""
    movies: list[ExploreMediaItem] = field(default_factory=list)
    shows: list[ExploreMediaItem] = field(default_factory=list)


@dataclass
class ExploreCollectionDetail:
    collection_id: str
    name: str
    overview: str = ""
    poster_url: str = ""
    backdrop_url: str = ""
    parts: list[ExploreMediaItem] = field(default_factory=list)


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
    db_id: str = ""
    thumb_file_id: str = ""


@dataclass
class TelegramChannelPostItem:
    post_id: str
    channel_id: int
    message_id: int = 0
    post_type: str = "text"
    caption: str = ""
    date: str = ""
    file_id: str = ""
    title: str = ""
    file_size: int = 0
    mime_type: str = ""
    duration_sec: float = 0.0
    width: int = 0
    height: int = 0
    thumb_url: str = ""
    stream_url: str = ""
    views: int = 0
    forwards: int = 0
    media_count: int = 0
    media_items: list[dict[str, Any]] = field(default_factory=list)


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


_MONGO_OBJECT_ID_RE = re.compile(r"^[0-9a-fA-F]{24}$")
_BASE64_CHARS_RE = re.compile(r"^[A-Za-z0-9+/=_-]+$")
_TG_IMAGE_EXTENSIONS = (".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".tiff", ".svg", ".heic", ".heif")


def _detect_image_mime(data: bytes) -> str:
    """Detect supported image MIME type by magic bytes, or '' if not a valid image."""
    if len(data) < 12:
        return ""
    if data.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if data.startswith(b"\x89PNG"):
        return "image/png"
    if data.startswith(b"GIF8"):
        return "image/gif"
    if data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "image/webp"
    head = data[:512].lstrip(b" \t\r\n\xef\xbb\xbf").lower()
    if head.startswith(b"<svg") or (head.startswith(b"<?xml") and b"<svg" in head):
        return "image/svg+xml"
    return ""


def _decode_base64_bytes(raw_b64: str) -> bytes | None:
    """Decode standard or URL-safe base64 payload cleanly, returning None on invalid input."""
    compact = "".join((raw_b64 or "").split())
    if not compact or not _BASE64_CHARS_RE.fullmatch(compact):
        return None
    has_std = "+" in compact or "/" in compact
    has_url = "-" in compact or "_" in compact
    if has_std and has_url:
        return None
    padded = compact + ("=" * ((-len(compact)) % 4))
    try:
        if has_url:
            return base64.urlsafe_b64decode(padded.encode("ascii"))
        return base64.b64decode(padded.encode("ascii"), validate=True)
    except Exception:
        return None


def resolve_telegram_image_src(
    raw_value: str,
    api_base_url: str = "",
    is_image: bool = False,
    stream_url: str = "",
) -> str:
    """Resolve raw Telegram thumbnail or avatar value to a fetchable URL or data:image URI."""
    raw = (raw_value or "").strip()
    base = normalize_api_base_url(api_base_url)
    fallback = (stream_url or "").strip() if is_image else ""

    if not raw:
        return fallback

    if raw.lower().startswith("data:image/"):
        return raw

    compact = "".join(raw.split())
    if _BASE64_CHARS_RE.fullmatch(compact):
        if len(compact) >= 64:
            if compact.startswith("/9j/"):
                return f"data:image/jpeg;base64,{compact}"
            if compact.startswith("iVBOR"):
                return f"data:image/png;base64,{compact}"
            if compact.startswith("R0lG"):
                return f"data:image/gif;base64,{compact}"
            if compact.startswith("UklGR"):
                return f"data:image/webp;base64,{compact}"
        if not compact.startswith("/"):
            decoded = _decode_base64_bytes(compact)
            if decoded is not None:
                mime = _detect_image_mime(decoded)
                if mime:
                    return f"data:{mime};base64,{compact}"
        elif compact.startswith("/9j/"):
            decoded = _decode_base64_bytes(compact)
            if decoded is not None and _detect_image_mime(decoded) == "image/jpeg":
                return f"data:image/jpeg;base64,{compact}"

    if raw.startswith(("http://", "https://")):
        return raw

    if raw.startswith("/api/") or raw.startswith("api/"):
        return f"{base}{raw.lstrip('/')}" if base else fallback

    clean_id = raw.lstrip("/")
    if not clean_id or _MONGO_OBJECT_ID_RE.fullmatch(clean_id):
        return fallback

    if base:
        return f"{base}api/thumbnail/{urllib.parse.quote(clean_id, safe='')}"
    return fallback


def _cached_image_is_valid(dest: str) -> bool:
    try:
        if not os.path.exists(dest) or os.path.getsize(dest) < 12:
            return False
        with open(dest, "rb") as fh:
            head = fh.read(512)
        return bool(_detect_image_mime(head))
    except OSError:
        return False


def _unlink_quiet(path: str) -> None:
    try:
        if os.path.exists(path):
            os.unlink(path)
    except OSError:
        pass


def _write_cached_image_bytes(dest: str, data: bytes) -> str:
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    tmp = f"{dest}.{os.getpid()}.{threading.get_ident()}.tmp"
    with open(tmp, "wb") as fh:
        fh.write(data)
    os.replace(tmp, dest)
    return dest


def _decode_data_image_uri(uri: str) -> bytes | None:
    header, sep, payload = uri.partition(",")
    if not sep or not header.lower().startswith("data:image/") or not payload:
        return None
    if ";base64" in header.lower():
        raw_b64 = urllib.parse.unquote(payload) if "%" in payload else payload
        return _decode_base64_bytes(raw_b64)
    return urllib.parse.unquote_to_bytes(payload)


def fetch_cached_image(
    url: str,
    headers: dict[str, str] | None = None,
    timeout: int = 12,
) -> str | None:
    """Fetch remote poster/thumbnail image or data:image URI into IMAGE_CACHE_DIR after magic-byte validation."""
    raw_url = (url or "").strip()
    if not raw_url:
        return None

    is_data_uri = raw_url.lower().startswith("data:image/")
    if not is_data_uri and not raw_url.startswith(("http://", "https://")):
        return None

    digest = hashlib.sha256(raw_url.encode("utf-8")).hexdigest()[:24]
    dest = os.path.join(IMAGE_CACHE_DIR, f"{digest}.img")
    if os.path.exists(dest):
        if _cached_image_is_valid(dest):
            return dest
        _unlink_quiet(dest)

    if is_data_uri:
        data = _decode_data_image_uri(raw_url)
        if not data or not _detect_image_mime(data):
            logger.warning("Ignoring invalid data:image payload (%s)", raw_url[:32])
            _unlink_quiet(dest)
            return None
        try:
            return _write_cached_image_bytes(dest, data)
        except OSError as err:
            logger.warning("Failed caching data:image payload: %s", scrub_sensitive_text(str(err)))
            return None

    req_headers = {"User-Agent": _user_agent()}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(raw_url, headers=req_headers)
    safe_url = scrub_sensitive_text(raw_url)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            data = resp.read()
    except urllib.error.HTTPError as err:
        logger.warning("Image fetch %s -> HTTP %d", safe_url, err.code)
        try:
            err.close()
        except Exception:
            pass
        return None
    except Exception as err:
        logger.warning("Image fetch %s failed: %s", safe_url, scrub_sensitive_text(str(err)))
        return None

    if not _detect_image_mime(data):
        logger.warning(
            "Image fetch %s returned non-image body (%d bytes); skipping cache",
            safe_url,
            len(data),
        )
        _unlink_quiet(dest)
        return None

    try:
        return _write_cached_image_bytes(dest, data)
    except OSError as err:
        logger.warning("Failed writing image cache for %s: %s", safe_url, scrub_sensitive_text(str(err)))
        return None


def _gateway_headers(client_key: str = "") -> dict[str, str]:
    headers = {
        "User-Agent": _user_agent(),
        "X-Device-Id": resolve_device_id(),
    }
    clean_key = (client_key or "").strip()
    if clean_key:
        headers["X-Arch-Client-Key"] = clean_key
    return headers


class ExploreApiClient:
    """Fetches Explore catalog and details purely from live IMDb or Gateway/TMDB APIs."""

    CATEGORIES = [
        ("all", "For You"),
        ("trending", "Trending Now"),
        ("kdrama", "K-Dramas"),
        ("popular_movies", "Popular Movies"),
        ("popular_tv", "TV Series"),
        ("upcoming", "Worth The Wait"),
        ("top_rated", "Top Rated"),
        ("top_rated_tv", "Top Rated Series"),
        ("action", "Action"),
        ("comedy", "Comedy"),
        ("scifi", "Sci-Fi"),
        ("popular_actors", "Artists & Cast"),
    ]

    FEED_SECTIONS = [
        ("trending", "Trending Now"),
        ("kdrama", "K-Dramas"),
        ("popular_movies", "Popular Movies"),
        ("popular_tv", "Trending Series"),
        ("upcoming", "Worth The Wait"),
        ("top_rated", "Critically Acclaimed Movies"),
        ("top_rated_tv", "Top Rated TV Series"),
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

        certification = ""
        try:
            certs = self._imdb_request(
                f"titles/{urllib.parse.quote(item_id)}/certificates?pageSize=20",
                use_gateway=use_gateway,
            ).get("certificates") or []
            for pref_cc in ("US", "IN", "GB"):
                hit = next(
                    (
                        str(c.get("rating") or "").strip()
                        for c in certs
                        if str((c.get("country") or {}).get("code") or "").upper() == pref_cc
                        and c.get("rating")
                    ),
                    "",
                )
                if hit:
                    certification = hit
                    break
            if not certification:
                certification = next(
                    (str(c.get("rating")).strip() for c in certs if c.get("rating")), ""
                )
        except ApiError:
            pass

        companies: list[ExploreCompany] = []
        try:
            comp_credits = self._imdb_request(
                f"titles/{urllib.parse.quote(item_id)}/companyCredits?pageSize=12",
                use_gateway=use_gateway,
            ).get("companyCredits") or []
            seen_comp: set[str] = set()
            for cc in comp_credits:
                comp = cc.get("company") or {}
                cname = str(comp.get("name") or "").strip()
                if not cname or cname.lower() in seen_comp:
                    continue
                seen_comp.add(cname.lower())
                companies.append(
                    ExploreCompany(
                        company_id=str(comp.get("id") or ""),
                        name=cname,
                        kind="company",
                    )
                )
        except ApiError:
            pass

        posters: list[ExploreImageAsset] = []
        try:
            imgs = self._imdb_request(
                f"titles/{urllib.parse.quote(item_id)}/images?pageSize=20",
                use_gateway=use_gateway,
            ).get("images") or []
            for img in imgs:
                raw_u = str(img.get("url") or "").strip()
                if not raw_u:
                    continue
                mapped_u = self._imdb_image(raw_u) if use_gateway else raw_u
                posters.append(
                    ExploreImageAsset(
                        url=mapped_u,
                        full_url=mapped_u,
                        width=int(img.get("width") or 0),
                        height=int(img.get("height") or 0),
                        kind=str(img.get("type") or "poster"),
                    )
                )
        except ApiError:
            pass

        box_office_gross = ""
        try:
            bo = self._imdb_request(
                f"titles/{urllib.parse.quote(item_id)}/boxOffice",
                use_gateway=use_gateway,
            )
            gross = (bo.get("worldwideGross") or bo.get("domesticGross") or {}).get("amount")
            if gross:
                box_office_gross = f"${int(gross):,}"
        except ApiError:
            pass

        parents_guide: list[tuple[str, str]] = []
        try:
            pg = self._imdb_request(
                f"titles/{urllib.parse.quote(item_id)}/parentsGuide",
                use_gateway=use_gateway,
            ).get("parentsGuide") or []
            for entry in pg:
                cat = str(entry.get("category") or "").replace("_", " ").title()
                sev = str((entry.get("severityBreakdowns") or [{}])[0].get("severityLevel") or "").title()
                if cat and sev:
                    parents_guide.append((cat, sev))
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
            posters=posters,
            certification=certification,
            companies=companies,
            network_names=[c.name for c in companies[:3]],
            box_office_gross=box_office_gross,
            parents_guide=parents_guide,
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

    def _map_tmdb_companies(
        self, raw_list: Any, kind: str, use_gateway: bool
    ) -> list[ExploreCompany]:
        out: list[ExploreCompany] = []
        seen: set[str] = set()
        if not isinstance(raw_list, list):
            return out
        for entry in raw_list:
            if not isinstance(entry, dict):
                continue
            cid = str(entry.get("id") or "").strip()
            name = str(entry.get("name") or "").strip()
            if not name or (cid and cid in seen):
                continue
            if cid:
                seen.add(cid)
            out.append(
                ExploreCompany(
                    company_id=cid,
                    name=name,
                    logo_url=self._tmdb_image(entry.get("logo_path"), use_gateway=use_gateway, size="w185"),
                    origin_country=str(entry.get("origin_country") or ""),
                    kind=kind,
                )
            )
        return out

    @staticmethod
    def _pick_tmdb_certification(d: dict[str, Any], kind: str) -> str:
        if kind == "tv":
            rows = (d.get("content_ratings") or {}).get("results") or []
            for cc in ("US", "IN", "GB"):
                hit = next(
                    (
                        str(r.get("rating") or "").strip()
                        for r in rows
                        if isinstance(r, dict)
                        and str(r.get("iso_3166_1") or "").upper() == cc
                        and r.get("rating")
                    ),
                    "",
                )
                if hit:
                    return hit
            return next(
                (str(r.get("rating")).strip() for r in rows if isinstance(r, dict) and r.get("rating")),
                "",
            )

        rows = (d.get("release_dates") or {}).get("results") or []
        for cc in ("US", "IN", "GB"):
            block = next(
                (r for r in rows if isinstance(r, dict) and str(r.get("iso_3166_1") or "").upper() == cc),
                None,
            )
            if block:
                hit = next(
                    (
                        str(rd.get("certification") or "").strip()
                        for rd in (block.get("release_dates") or [])
                        if isinstance(rd, dict) and str(rd.get("certification") or "").strip()
                    ),
                    "",
                )
                if hit:
                    return hit
        return ""

    def _pick_tmdb_watch_providers(
        self, d: dict[str, Any], use_gateway: bool
    ) -> list[ExploreWatchProvider]:
        results = (d.get("watch/providers") or {}).get("results") or {}
        if not isinstance(results, dict) or not results:
            return []
        region_data = results.get("IN") or results.get("US") or next(iter(results.values()), None)
        if not isinstance(region_data, dict):
            return []
        out: list[ExploreWatchProvider] = []
        seen: set[str] = set()
        for cat_key, cat_label in (("flatrate", "stream"), ("rent", "rent"), ("buy", "buy")):
            for p in (region_data.get(cat_key) or []):
                if not isinstance(p, dict):
                    continue
                pid = str(p.get("provider_id") or "")
                pname = str(p.get("provider_name") or "").strip()
                if not pname or (pid and pid in seen):
                    continue
                if pid:
                    seen.add(pid)
                out.append(
                    ExploreWatchProvider(
                        provider_id=pid,
                        name=pname,
                        logo_url=self._tmdb_image(p.get("logo_path"), use_gateway=use_gateway, size="w154"),
                        category=cat_label,
                    )
                )
        return out[:14]

    def _fetch_tmdb_detail(self, item_id: str, media_type: str, use_gateway: bool) -> ExploreMediaDetail:
        kind = "tv" if media_type == "tv" else "movie"
        d = self._tmdb_request(
            f"{kind}/{urllib.parse.quote(item_id)}?append_to_response=credits,videos,images,release_dates,content_ratings,similar,recommendations,reviews,watch/providers,alternative_titles,external_ids&include_image_language=en,ko,null&language=en-US",
            use_gateway=use_gateway,
        )
        credits_list = []
        for cast_item in ((d.get("credits") or {}).get("cast") or [])[:20]:
            credits_list.append(
                ExploreCredit(
                    name=str(cast_item.get("name") or ""),
                    role=str(cast_item.get("character") or "Cast"),
                    category="actor",
                    image_url=self._tmdb_image(cast_item.get("profile_path"), use_gateway=use_gateway, size="w342"),
                    person_id=str(cast_item.get("id") or ""),
                )
            )

        priority_jobs = {
            "director": 0,
            "creator": 1,
            "executive producer": 2,
            "screenplay": 3,
            "writer": 4,
            "director of photography": 5,
            "original music composer": 6,
        }
        raw_crew = [c for c in ((d.get("credits") or {}).get("crew") or []) if isinstance(c, dict)]
        raw_crew.sort(key=lambda c: priority_jobs.get(str(c.get("job") or "").lower(), 99))
        crew_list: list[ExploreCredit] = []
        seen_crew: set[str] = set()
        for cr in raw_crew:
            cid = str(cr.get("id") or "")
            cname = str(cr.get("name") or "").strip()
            if not cname or cid in seen_crew:
                continue
            seen_crew.add(cid)
            crew_list.append(
                ExploreCredit(
                    name=cname,
                    role=str(cr.get("job") or cr.get("department") or "Crew"),
                    category="crew",
                    image_url=self._tmdb_image(cr.get("profile_path"), use_gateway=use_gateway, size="w342"),
                    person_id=cid,
                )
            )
            if len(crew_list) >= 12:
                break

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
            limit=14,
        )

        recs: list[ExploreMediaItem] = []
        for raw in ((d.get("recommendations") or {}).get("results") or [])[:16]:
            if isinstance(raw, dict) and raw.get("id"):
                rec_kind = str(raw.get("media_type") or kind)
                if rec_kind in ("movie", "tv"):
                    recs.append(self._map_tmdb_entry(raw, rec_kind, use_gateway=use_gateway))

        similar_items: list[ExploreMediaItem] = []
        for raw in ((d.get("similar") or {}).get("results") or [])[:16]:
            if isinstance(raw, dict) and raw.get("id"):
                rec_kind = str(raw.get("media_type") or kind)
                if rec_kind in ("movie", "tv"):
                    similar_items.append(self._map_tmdb_entry(raw, rec_kind, use_gateway=use_gateway))

        video_order = {"trailer": 0, "teaser": 1, "featurette": 2, "clip": 3, "behind the scenes": 4}
        videos: list[ExploreVideoAsset] = []
        raw_vids = [
            v
            for v in ((d.get("videos") or {}).get("results") or [])
            if isinstance(v, dict)
            and str(v.get("site") or "").lower() == "youtube"
            and v.get("key")
        ]
        raw_vids.sort(
            key=lambda v: (
                video_order.get(str(v.get("type") or "").lower(), 9),
                0 if v.get("official") else 1,
            )
        )
        for vid in raw_vids[:12]:
            vkey = str(vid["key"])
            videos.append(
                ExploreVideoAsset(
                    key=vkey,
                    name=str(vid.get("name") or vid.get("type") or "Video"),
                    site="YouTube",
                    video_type=str(vid.get("type") or "Video"),
                    official=bool(vid.get("official")),
                    thumb_url=f"https://i.ytimg.com/vi/{vkey}/hqdefault.jpg",
                )
            )
        trailer_key = next(
            (v.key for v in videos if v.video_type.lower() in ("trailer", "teaser")),
            videos[0].key if videos else "",
        )

        runtime_val = d.get("runtime") or (d.get("episode_run_time") or [0])[0] or 0
        date_val = str(d.get("release_date") or d.get("first_air_date") or "")
        companies = self._map_tmdb_companies(d.get("production_companies"), "company", use_gateway)
        networks = self._map_tmdb_companies(d.get("networks"), "network", use_gateway)
        network_names = [n.name for n in networks] or [c.name for c in companies[:3]]

        seasons: list[ExploreSeasonBrief] = []
        for s in (d.get("seasons") or []):
            if not isinstance(s, dict):
                continue
            s_num = int(s.get("season_number") if s.get("season_number") is not None else -1)
            if s_num < 0:
                continue
            seasons.append(
                ExploreSeasonBrief(
                    season_number=s_num,
                    name=str(s.get("name") or f"Season {s_num}"),
                    episode_count=int(s.get("episode_count") or 0),
                    air_date=str(s.get("air_date") or ""),
                    poster_url=self._tmdb_image(s.get("poster_path"), use_gateway=use_gateway, size="w342"),
                    overview=str(s.get("overview") or ""),
                )
            )

        reviews: list[ExploreReview] = []
        for rv in ((d.get("reviews") or {}).get("results") or [])[:8]:
            if not isinstance(rv, dict) or not rv.get("content"):
                continue
            ad = rv.get("author_details") or {}
            reviews.append(
                ExploreReview(
                    author=str(rv.get("author") or ad.get("username") or "Viewer"),
                    content=str(rv.get("content") or ""),
                    rating=float(ad.get("rating") or 0.0),
                    created_at=str(rv.get("created_at") or "")[:10],
                )
            )

        coll = d.get("belongs_to_collection") if isinstance(d.get("belongs_to_collection"), dict) else None
        coll_id = str(coll.get("id") or "") if coll else ""
        coll_name = str(coll.get("name") or "") if coll else ""
        coll_poster = self._tmdb_image(coll.get("poster_path"), use_gateway=use_gateway, size="w342") if coll else ""
        coll_parts: list[ExploreMediaItem] = []
        if coll_id:
            try:
                cd = self._tmdb_request(f"collection/{urllib.parse.quote(coll_id)}?language=en-US", use_gateway=use_gateway)
                raw_parts = sorted(
                    [p for p in (cd.get("parts") or []) if isinstance(p, dict) and p.get("id")],
                    key=lambda p: str(p.get("release_date") or "9999"),
                )
                coll_parts = [self._map_tmdb_entry(p, "movie", use_gateway=use_gateway) for p in raw_parts]
            except ApiError:
                pass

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
            network_names=network_names,
            crew=crew_list,
            certification=self._pick_tmdb_certification(d, kind),
            companies=companies,
            networks=networks,
            videos=videos,
            watch_providers=self._pick_tmdb_watch_providers(d, use_gateway),
            similar=similar_items,
            seasons=seasons,
            reviews=reviews,
            collection_id=coll_id,
            collection_name=coll_name,
            collection_poster_url=coll_poster,
            collection_parts=coll_parts,
            original_language=str(d.get("original_language") or ""),
            original_title=str(d.get("original_title") or d.get("original_name") or ""),
            budget=int(d.get("budget") or 0),
            revenue=int(d.get("revenue") or 0),
            imdb_id=str((d.get("external_ids") or {}).get("imdb_id") or ""),
        )

    def fetch_company_detail(self, company_id: str, kind: str = "company") -> ExploreCompanyDetail:
        """Fetch full Production Company or TV Network profile, logo, movies, and series."""
        modes = [m for m in self._provider_chain() if m in ("gateway", "tmdb")]
        if not modes:
            raise ApiError("Production company lookup requires gateway or TMDB API key.")

        last_err: ApiError | None = None
        cid_q = urllib.parse.quote(str(company_id))
        is_net = kind == "network"
        for mode in modes:
            use_gw = mode == "gateway"
            try:
                if is_net:
                    meta = self._tmdb_request(f"network/{cid_q}", use_gateway=use_gw)
                    tv_raw = self._tmdb_request(
                        f"discover/tv?with_networks={cid_q}&sort_by=popularity.desc&language=en-US&page=1",
                        use_gateway=use_gw,
                    )
                    shows = [
                        self._map_tmdb_entry(r, "tv", use_gateway=use_gw)
                        for r in (tv_raw.get("results") or [])
                        if isinstance(r, dict) and r.get("id")
                    ]
                    return ExploreCompanyDetail(
                        company_id=str(meta.get("id") or company_id),
                        name=str(meta.get("name") or ""),
                        kind="network",
                        logo_url=self._tmdb_image(meta.get("logo_path"), use_gateway=use_gw, size="w300"),
                        headquarters=str(meta.get("headquarters") or ""),
                        origin_country=str(meta.get("origin_country") or ""),
                        homepage=str(meta.get("homepage") or ""),
                        shows=shows,
                    )

                with ThreadPoolExecutor(max_workers=3, thread_name_prefix="krypton-company") as cpool:
                    meta_fut = cpool.submit(self._tmdb_request, f"company/{cid_q}", use_gw)
                    mov_fut = cpool.submit(
                        self._tmdb_request,
                        f"discover/movie?with_companies={cid_q}&sort_by=popularity.desc&language=en-US&page=1",
                        use_gw,
                    )
                    tv_fut = cpool.submit(
                        self._tmdb_request,
                        f"discover/tv?with_companies={cid_q}&sort_by=popularity.desc&language=en-US&page=1",
                        use_gw,
                    )
                    meta = meta_fut.result()
                    mov_raw = mov_fut.result()
                    tv_raw = tv_fut.result()

                parent_obj = meta.get("parent_company")
                parent_name = str(parent_obj.get("name") or "") if isinstance(parent_obj, dict) else ""
                movies = [
                    self._map_tmdb_entry(r, "movie", use_gateway=use_gw)
                    for r in (mov_raw.get("results") or [])
                    if isinstance(r, dict) and r.get("id")
                ]
                shows = [
                    self._map_tmdb_entry(r, "tv", use_gateway=use_gw)
                    for r in (tv_raw.get("results") or [])
                    if isinstance(r, dict) and r.get("id")
                ]
                return ExploreCompanyDetail(
                    company_id=str(meta.get("id") or company_id),
                    name=str(meta.get("name") or ""),
                    kind="company",
                    logo_url=self._tmdb_image(meta.get("logo_path"), use_gateway=use_gw, size="w300"),
                    headquarters=str(meta.get("headquarters") or ""),
                    origin_country=str(meta.get("origin_country") or ""),
                    homepage=str(meta.get("homepage") or ""),
                    description=str(meta.get("description") or ""),
                    parent_company=parent_name,
                    movies=movies,
                    shows=shows,
                )
            except ApiError as err:
                last_err = err
        if last_err is not None:
            raise last_err
        raise ApiError("Failed loading production company profile.")

    def fetch_tv_season(self, tv_id: str, season_number: int) -> list[ExploreEpisode]:
        """Fetch full episode list with stills and runtimes for a TV show season."""
        modes = [m for m in self._provider_chain() if m in ("gateway", "tmdb")]
        for mode in modes:
            use_gw = mode == "gateway"
            try:
                d = self._tmdb_request(
                    f"tv/{urllib.parse.quote(str(tv_id))}/season/{int(season_number)}?language=en-US",
                    use_gateway=use_gw,
                )
                eps: list[ExploreEpisode] = []
                for ep in (d.get("episodes") or []):
                    if not isinstance(ep, dict):
                        continue
                    eps.append(
                        ExploreEpisode(
                            episode_number=int(ep.get("episode_number") or 0),
                            season_number=int(ep.get("season_number") or season_number),
                            name=str(ep.get("name") or f"Episode {ep.get('episode_number', '')}"),
                            overview=str(ep.get("overview") or ""),
                            still_url=self._tmdb_image(ep.get("still_path"), use_gateway=use_gw, size="w500"),
                            runtime_min=int(ep.get("runtime") or 0),
                            air_date=str(ep.get("air_date") or ""),
                            rating=float(ep.get("vote_average") or 0.0),
                        )
                    )
                return eps
            except ApiError:
                continue
        return []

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
        elif category_id == "top_rated_tv":
            params["types"] = "TV_SERIES"
            params["minAggregateRating"] = "7.5"
            params["minVoteCount"] = "10000"
            params["sortBy"] = "SORT_BY_USER_RATING"
        elif category_id == "upcoming":
            params["types"] = "MOVIE"
            params["sortBy"] = "SORT_BY_RELEASE_DATE"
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
            "upcoming": ("movie/upcoming?language=en-US&page=1", "movie"),
            "top_rated": ("movie/top_rated?language=en-US&page=1", "movie"),
            "top_rated_tv": ("tv/top_rated?language=en-US&page=1", "tv"),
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
        raw_photo = str(data.get("profile_photo") or "")
        return TelegramProfile(
            user_id=int(data.get("user_id") or 0),
            username=str(data.get("username") or ""),
            first_name=str(data.get("first_name") or ""),
            profile_photo=resolve_telegram_image_src(raw_photo, self.api_base_url),
            stream_config=stream_cfg,
        )

    def get_user_profile(self) -> TelegramProfile:
        self._require_config()
        data = _http_json(
            self._url("api/user/profile"),
            headers=_gateway_headers(self.client_key),
        )
        if not isinstance(data, dict):
            raise ApiError("Invalid user profile response.")
        raw_photo = str(data.get("profile_photo") or "")
        return TelegramProfile(
            user_id=int(data.get("user_id") or 0),
            username=str(data.get("username") or ""),
            first_name=str(data.get("first_name") or ""),
            profile_photo=resolve_telegram_image_src(raw_photo, self.api_base_url),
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

    def delete_video(self, db_id: str) -> bool:
        self._require_config()
        clean_id = (db_id or "").strip()
        if not clean_id:
            raise ApiError("Video database ID cannot be empty.")
        data = _http_json(
            self._url(f"api/videos/{urllib.parse.quote(clean_id, safe='')}"),
            method="DELETE",
            headers=_gateway_headers(self.client_key),
        )
        if isinstance(data, dict) and "success" in data:
            return bool(data["success"])
        return True

    def create_share_link(self, file_id: str, duration_hours: int = 24) -> str:
        self._require_config()
        clean_file_id = (file_id or "").strip()
        if not clean_file_id:
            raise ApiError("File ID cannot be empty.")
        data = _http_json(
            self._url("api/share/create"),
            method="POST",
            body={"file_id": clean_file_id, "duration_hours": int(duration_hours)},
            headers=_gateway_headers(self.client_key),
        )
        share_url = str(data.get("share_url") or "") if isinstance(data, dict) else ""
        if not share_url:
            raise ApiError("Server did not return a share URL.")
        return share_url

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

    def refresh_channel(self, channel_id: int) -> bool:
        self._require_config()
        data = _http_json(
            self._url(f"api/channels/{int(channel_id)}/refresh"),
            method="POST",
            headers=_gateway_headers(self.client_key),
        )
        if isinstance(data, dict) and "success" in data:
            return bool(data["success"])
        return True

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

    def get_channel_posts(
        self,
        channel_id: int,
        skip: int = 0,
        limit: int = 30,
        q: str = "",
        post_type: str = "",
    ) -> list[TelegramChannelPostItem]:
        self._require_config()
        data = _http_json(
            self._url(
                f"api/channels/{int(channel_id)}/posts",
                skip=int(skip),
                limit=int(limit),
                q=(q or "").strip() or None,
                type=(post_type or "").strip() or None,
            ),
            headers=_gateway_headers(self.client_key),
        )
        raw_list = data.get("posts", []) if isinstance(data, dict) else []
        return [
            self._map_channel_post(dto, int(channel_id))
            for dto in raw_list
            if isinstance(dto, dict) and dto.get("post_id") is not None
        ]

    def get_channel_stats(self, channel_id: int) -> dict[str, int]:
        self._require_config()
        data = _http_json(
            self._url(f"api/channels/{int(channel_id)}/stats"),
            headers=_gateway_headers(self.client_key),
        )
        base_keys = ("total", "video", "photo", "album", "text", "document", "audio")
        if not isinstance(data, dict):
            return {k: 0 for k in base_keys}
        stats = {k: int(data.get(k) or 0) for k in base_keys}
        for k, v in data.items():
            if k not in stats and isinstance(v, (int, float)) and not isinstance(v, bool):
                stats[str(k)] = int(v)
        return stats

    def stream_url(self, file_id: str) -> str:
        return f"{self.api_base_url}api/stream/{urllib.parse.quote(file_id)}?token={urllib.parse.quote(self.token)}"

    def thumbnail_url(self, thumb_id: str) -> str:
        return resolve_telegram_image_src(thumb_id, self.api_base_url)

    def _map_channel(self, c: dict[str, Any]) -> TelegramChannelItem:
        raw_photo = str(c.get("channel_photo") or "")
        return TelegramChannelItem(
            channel_id=int(c.get("channel_id") or 0),
            username=str(c.get("channel_username") or ""),
            title=str(c.get("channel_title") or c.get("channel_username") or "Channel"),
            photo=resolve_telegram_image_src(raw_photo, self.api_base_url),
            member_count=int(c.get("member_count") or 0),
            video_count=int(c.get("video_count") or 0),
            post_count=int(c.get("post_count") or 0),
        )

    def _map_video(self, dto: dict[str, Any], channel_username: str = "") -> TelegramVideoItem:
        file_id = str(dto.get("file_id") or "")
        file_name = str(dto.get("file_name") or "Video")
        mime_type = str(dto.get("mime_type") or "")
        lower_name = file_name.lower()
        is_image = mime_type.lower().startswith("image/") or lower_name.endswith(_TG_IMAGE_EXTENSIONS)
        thumb_file_id = str(dto.get("thumb_file_id") or "")
        raw_thumb = str(dto.get("thumb_file_id") or dto.get("thumb_url") or "")
        stream_resolved = self.stream_url(file_id)
        thumb_resolved = resolve_telegram_image_src(
            raw_thumb,
            self.api_base_url,
            is_image=is_image,
            stream_url=stream_resolved,
        )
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
            stream_url=stream_resolved,
            thumb_url=thumb_resolved,
            added_at=str(dto.get("added_at") or ""),
            is_image=is_image,
            channel_username=str(dto.get("channel_username") or channel_username or ""),
            db_id=str(dto.get("_id") or dto.get("id") or ""),
            thumb_file_id=thumb_file_id,
        )

    def _map_channel_post(self, dto: dict[str, Any], channel_id: int) -> TelegramChannelPostItem:
        media_items = dto.get("media_items") if isinstance(dto.get("media_items"), list) else []
        first_media = media_items[0] if media_items and isinstance(media_items[0], dict) else {}
        file_id = str(dto.get("file_id") or first_media.get("file_id") or "")
        title = str(dto.get("file_name") or first_media.get("file_name") or "")
        mime_type = str(dto.get("mime_type") or first_media.get("mime_type") or "")
        post_type = str(dto.get("post_type") or "text")
        is_image = (
            post_type == "photo"
            or mime_type.lower().startswith("image/")
            or title.lower().endswith(_TG_IMAGE_EXTENSIONS)
        )
        stream_resolved = self.stream_url(file_id) if file_id else ""
        raw_thumb = str(
            dto.get("thumb_file_id")
            or dto.get("thumb_url")
            or first_media.get("thumb_file_id")
            or first_media.get("thumb_url")
            or ""
        )
        thumb_resolved = resolve_telegram_image_src(
            raw_thumb,
            self.api_base_url,
            is_image=is_image,
            stream_url=stream_resolved,
        )
        resolved_channel_id = int(dto.get("channel_id") or 0) or int(channel_id)
        return TelegramChannelPostItem(
            post_id=str(dto.get("post_id") or ""),
            channel_id=resolved_channel_id,
            message_id=int(dto.get("message_id") or 0),
            post_type=post_type,
            caption=str(dto.get("caption") or ""),
            date=str(dto.get("date") or ""),
            file_id=file_id,
            title=title,
            file_size=int(dto.get("file_size") or first_media.get("file_size") or 0),
            mime_type=mime_type,
            duration_sec=float(dto.get("duration") or first_media.get("duration") or 0.0),
            width=int(dto.get("width") or first_media.get("width") or 0),
            height=int(dto.get("height") or first_media.get("height") or 0),
            thumb_url=thumb_resolved,
            stream_url=stream_resolved,
            views=int(dto.get("views") or 0),
            forwards=int(dto.get("forwards") or 0),
            media_count=len(media_items) if media_items else (1 if file_id else 0),
            media_items=[dict(m) for m in media_items if isinstance(m, dict)],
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
