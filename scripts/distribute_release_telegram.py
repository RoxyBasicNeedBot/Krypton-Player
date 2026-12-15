#!/usr/bin/env python3
"""Distribute GitHub Release artifacts directly into mapped Telegram Forum Topics.

Supports:
- Reading release metadata from a GitHub Actions `release` event or REST API (`latest` / tag).
- Pattern-based routing to separate Telegram Forum Topics (Android APKs, Linux packages, Updates, etc.).
- Automatic SHA-256 checksum pairing from `.sha256` release assets into Telegram file captions.
- Dual upload transport: HTTP Bot API (<= 48 MiB) and MTProto 2.0 via Pyrogram/Kurigram (<= 2 GiB).
- Redacted logging and safe fallback to direct GitHub CDN download cards if MTProto is unavailable.
"""

from __future__ import annotations

import argparse
import asyncio
import fnmatch
import html
import inspect
import json
import os
import re
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Mapping
import uuid

MAX_HTTP_UPLOAD_BYTES = 45 * 1024 * 1024
MAX_CAPTION_LEN = 1024
MAX_MESSAGE_LEN = 4096
AUXILIARY_SUFFIXES = (".sha256", ".sha256sum", ".sig", ".asc", ".idsig", ".blockmap")


@dataclass(frozen=True)
class TopicRoute:
    """Target routing rule mapping filename globs to a Telegram Forum Topic."""

    key: str
    label: str
    patterns: tuple[str, ...]
    topic_id: int | None
    chat_id: str | None = None
    emoji: str = "📦"


def sanitize_log_text(text: str, bot_token: str = "") -> str:
    """Strip any accidental bot token occurrence from HTTP/SDK exception strings."""
    cleaned = str(text or "")
    if bot_token:
        cleaned = cleaned.replace(bot_token, "***")
    return re.sub(r"bot[0-9]{6,12}:[A-Za-z0-9_-]{20,}", "bot***", cleaned)


def parse_chat_ids(raw_value: str | None) -> list[str]:
    """Parse comma/whitespace separated chat IDs, supergroup IDs (-100...), or @handles."""
    if not raw_value:
        return []
    result: list[str] = []
    for token in re.split(r"[\s,]+", raw_value.strip()):
        cleaned = token.strip().strip('"').strip("'")
        if not cleaned:
            continue
        if not re.fullmatch(r"-?\d+", cleaned) and not cleaned.startswith("@"):
            cleaned = f"@{cleaned}"
        if cleaned not in result:
            result.append(cleaned)
    return result


def parse_topic_id(raw_value: str | int | None) -> int | None:
    """Parse a positive integer Telegram Forum Topic ID from raw IDs or t.me topic URLs.

    Accepts forms like ``"42"``, ``42``, ``"https://t.me/c/123456789/42"``,
    or ``"https://t.me/c/123456789/42/109"`` (extracting the topic segment ``42``).
    """
    if raw_value is None:
        return None
    if isinstance(raw_value, bool):
        return None
    if isinstance(raw_value, int):
        return raw_value if raw_value > 0 else None

    text = str(raw_value).strip()
    if not text:
        return None
    if text.isdigit():
        val = int(text)
        return val if val > 0 else None

    # Handle t.me/c/<internal_group_id>/<topic_id>[/<msg_id>] or t.me/<slug>/<topic_id>[/<msg_id>]
    match = re.search(r"https?://(?:t\.me|telegram\.me)/(?:c/\d+|[^/?#]+)/(\d+)", text)
    if match:
        val = int(match.group(1))
        return val if val > 0 else None
    return None


def format_size(num_bytes: int) -> str:
    """Format byte size cleanly for captions."""
    if num_bytes < 1024:
        return f"{num_bytes} B"
    units = ("KB", "MB", "GB", "TB")
    val = float(num_bytes)
    for unit in units:
        val /= 1024.0
        if val < 1024.0 or unit == units[-1]:
            return f"{val:.1f} {unit}"
    return f"{num_bytes} B"


def _is_auxiliary_file(name: str) -> bool:
    low = name.lower()
    return low.endswith(AUXILIARY_SUFFIXES)


def _is_checksum_file(name: str) -> bool:
    low = name.lower()
    return low.endswith((".sha256", ".sha256sum"))


def parse_topic_slug(raw_value: str | int | None) -> str | None:
    """Extract a public `@username` handle if a t.me/<slug>/<topic_id> link was supplied."""
    if not raw_value or not isinstance(raw_value, str):
        return None
    match = re.search(r"https?://(?:t\.me|telegram\.me)/(?!c/)([A-Za-z0-9_]{3,})/\d+", raw_value.strip())
    if match:
        return f"@{match.group(1)}"
    return None


def build_topic_routes(env: Mapping[str, str]) -> list[TopicRoute]:
    """Build ordered topic routing rules from custom JSON plus standard platform variables."""
    routes: list[TopicRoute] = []

    raw_json = (env.get("TG_TOPIC_ROUTES_JSON") or "").strip()
    if raw_json:
        try:
            parsed = json.loads(raw_json)
            if isinstance(parsed, list):
                for idx, entry in enumerate(parsed):
                    if not isinstance(entry, dict):
                        continue
                    tid = parse_topic_id(entry.get("topic_id"))
                    pats_raw = entry.get("patterns") or (
                        [entry["pattern"]] if entry.get("pattern") else []
                    )
                    pats = tuple(str(p).strip().lower() for p in pats_raw if str(p).strip())
                    if not pats or tid is None:
                        continue
                    chat = (entry.get("chat_id") or "").strip() or None
                    routes.append(
                        TopicRoute(
                            key=str(entry.get("key") or f"custom_{idx}"),
                            label=str(entry.get("label") or f"Custom ({tid})"),
                            patterns=pats,
                            topic_id=tid,
                            chat_id=chat,
                            emoji=str(entry.get("emoji") or "📦"),
                        )
                    )
        except json.JSONDecodeError as exc:
            print(f"Warning: Ignoring malformed TG_TOPIC_ROUTES_JSON: {exc}")

    built_in_specs = (
        (
            "android",
            "Android APK",
            "🤖",
            ("TG_TOPIC_ANDROID",),
            ("*.apk", "*.aab"),
        ),
        (
            "ios",
            "iOS App",
            "📱",
            ("TG_TOPIC_IOS",),
            ("*.ipa", "*ios*.zip", "*iphone*.zip"),
        ),
        (
            "linux",
            "Linux Package",
            "🐧",
            ("TG_TOPIC_LINUX",),
            ("*.flatpak", "*.snap", "*.deb", "*.rpm", "*.appimage", "*linux*.tar.*", "*linux*.zip"),
        ),
        (
            "macos",
            "macOS Package",
            "🍎",
            ("TG_TOPIC_MACOS", "TG_TOPIC_MAC"),
            ("*.dmg", "*.pkg", "*macos*.zip", "*macos*.tar.*", "*darwin*.zip", "*darwin*.tar.*", "*-mac-*.zip", "*-mac-*.tar.*"),
        ),
        (
            "windows",
            "Windows Package",
            "🪟",
            ("TG_TOPIC_WINDOWS",),
            (
                "*.exe",
                "*.msi",
                "*.msix",
                "*.msixbundle",
                "*.appx",
                "*.appxbundle",
                "*-win-*.zip",
                "*-win32-*.zip",
                "*-win64-*.zip",
                "*windows*.zip",
                "*windows*.tar.*",
            ),
        ),
        (
            "default",
            "Release Asset",
            "📦",
            ("TG_TOPIC_DEFAULT",),
            ("*",),
        ),
    )

    for key, label, emoji, env_keys, patterns in built_in_specs:
        tid = None
        for env_key in env_keys:
            tid = parse_topic_id(env.get(env_key))
            if tid is not None:
                break
        if tid is not None:
            routes.append(
                TopicRoute(
                    key=key,
                    label=label,
                    patterns=patterns,
                    topic_id=tid,
                    emoji=emoji,
                )
            )
    return routes


def match_asset_route(asset_name: str, routes: list[TopicRoute]) -> TopicRoute | None:
    """Return the first matching TopicRoute for a given release asset filename."""
    low = asset_name.lower()
    for route in routes:
        if any(fnmatch.fnmatch(low, pat.lower()) for pat in route.patterns):
            return route
    return None


def filter_and_sort_assets(
    assets: list[dict[str, Any]],
    apk_filter: str = "all",
    upload_checksums: bool = False,
) -> list[dict[str, Any]]:
    """Filter checksum/aux files and order primary artifacts before uploading."""
    filtered: list[dict[str, Any]] = []
    apk_assets: list[dict[str, Any]] = []

    for asset in assets:
        name = str(asset.get("name") or "").strip()
        if not name:
            continue
        if _is_auxiliary_file(name) and not upload_checksums:
            continue
        if name.lower().endswith(".apk"):
            apk_assets.append(asset)
        else:
            filtered.append(asset)

    if apk_filter == "recommended" and apk_assets:
        preferred = [
            a for a in apk_assets
            if any(tag in a["name"].lower() for tag in ("universal", "arm64-v8a", "arm64"))
        ]
        if preferred:
            apk_assets = preferred

    def apk_sort_key(a: dict[str, Any]) -> tuple[int, str]:
        low = a["name"].lower()
        if "universal" in low:
            return (0, low)
        if "arm64" in low:
            return (1, low)
        if "armeabi-v7a" in low:
            return (2, low)
        return (3, low)

    def other_sort_key(a: dict[str, Any]) -> tuple[int, str]:
        low = a["name"].lower()
        order = (
            ".flatpak",
            ".snap",
            ".deb",
            ".rpm",
            ".appimage",
            ".exe",
            ".msix",
            ".msi",
            ".dmg",
            ".pkg",
            ".ipa",
            ".zip",
            ".tar.",
        )
        for idx, ext in enumerate(order):
            if ext in low:
                return (idx, low)
        return (len(order), low)

    return sorted(apk_assets, key=apk_sort_key) + sorted(filtered, key=other_sort_key)


def detect_variant_badge(filename: str) -> str:
    """Infer human-readable architecture / package label from release filename."""
    low = filename.lower()
    if low.endswith(".apk"):
        for abi in ("universal", "arm64-v8a", "armeabi-v7a", "x86_64", "x86"):
            if abi in low:
                return f"Android APK · {abi}"
        return "Android APK"
    if low.endswith(".aab"):
        return "Android App Bundle"
    if low.endswith(".ipa"):
        return "iOS App Package (.ipa)"
    if low.endswith(".flatpak"):
        return "Linux Flatpak Bundle"
    if low.endswith(".snap"):
        return "Ubuntu Snap Package"
    if low.endswith(".deb"):
        return "Debian / Ubuntu (.deb)"
    if low.endswith(".rpm"):
        return "Fedora / RHEL (.rpm)"
    if low.endswith(".appimage"):
        return "Linux AppImage"
    if "source" in low and ".tar." in low:
        return "Linux Source Archive"
    if low.endswith(".exe"):
        if "setup" in low or "installer" in low:
            return "Windows Installer (.exe)"
        return "Windows Executable (.exe)"
    if low.endswith((".msix", ".msixbundle")):
        return "Microsoft Store (.msix)"
    if low.endswith(".msi"):
        return "Windows Installer (.msi)"
    if low.endswith(".dmg"):
        return "macOS Disk Image (.dmg)"
    if low.endswith(".pkg"):
        return "macOS Installer (.pkg)"
    if low.endswith(".zip"):
        if any(k in low for k in ("-win-", "-win32", "-win64", "windows")):
            return "Windows Portable (.zip)" if "portable" in low else "Windows Archive (.zip)"
        if any(k in low for k in ("macos", "darwin", "-mac-")):
            return "macOS Archive (.zip)"
        if "ios" in low or "iphone" in low:
            return "iOS Archive (.zip)"
    return Path(filename).suffix.lstrip(".").upper() or "Release File"


def parse_sha256_text(content: str) -> dict[str, str]:
    """Parse standard `<64-hex> [* ]<filename>` checksum lines into basename->digest map."""
    mapping: dict[str, str] = {}
    for line in content.splitlines():
        m = re.match(r"^\s*([a-fA-F0-9]{64})\s+\*?(.+?)\s*$", line)
        if not m:
            continue
        digest = m.group(1).lower()
        fname = os.path.basename(m.group(2).strip())
        if fname:
            mapping[fname] = digest
    return mapping


def markdown_to_telegram_html(md_text: str, max_len: int = 420) -> str:
    """Convert short GitHub release markdown highlights into safe Telegram HTML."""
    lines: list[str] = []
    for raw in (md_text or "").splitlines():
        s = raw.strip()
        if not s:
            continue
        # Drop HTML wrapper blocks/images (e.g. <div align="center">, <img ... />)
        if re.fullmatch(r"<[^>]+>", s):
            continue
        s = re.sub(r"</?(?:div|p|span|img|br|hr|details|summary)\b[^>]*>", "", s, flags=re.IGNORECASE).strip()
        if not s:
            continue
        # Drop markdown images, horizontal rules, and raw markdown tables
        if re.fullmatch(r"!\[[^\]]*\]\([^)]+\)", s):
            continue
        if re.fullmatch(r"[-*_]{3,}", s):
            continue
        if s.startswith("|") and s.endswith("|"):
            continue
        # Normalize blockquote prefix since Telegram wraps the section in <blockquote>
        if s.startswith(">"):
            s = s.lstrip(">").strip()
            if not s:
                continue

        is_heading = bool(re.match(r"^#{1,6}\s+", s))
        s = re.sub(r"^#{1,6}\s+", "", s).strip()
        s = re.sub(r"^[-*]\s+", "• ", s)
        if not s:
            continue

        # Convert markdown links after escaping text safely
        link_tokens: list[tuple[str, str]] = []

        def _stash_link(match: re.Match[str]) -> str:
            label = match.group(1).strip()
            href = match.group(2).strip()
            if href.startswith(("https://", "http://")):
                token = f"__TGLINK_{len(link_tokens)}__"
                link_tokens.append((token, f'<a href="{html.escape(href, quote=True)}">{html.escape(label)}</a>'))
                return token
            return label

        s = re.sub(r"\[([^\]]+)\]\((https?://[^)\s]+)\)", _stash_link, s)
        escaped = html.escape(s)
        escaped = re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", escaped)
        escaped = re.sub(r"`([^`]+)`", r"<code>\1</code>", escaped)
        for token, anchor in link_tokens:
            escaped = escaped.replace(token, anchor)
        if is_heading and not escaped.startswith("<b>"):
            escaped = f"<b>{escaped}</b>"
        lines.append(escaped)

    joined = "\n".join(lines)
    if len(joined) <= max_len:
        return joined

    clipped = joined[: max_len - 1].rstrip()
    # Avoid cutting mid HTML tag/entity
    if "<" in clipped and clipped.rfind("<") > clipped.rfind(">"):
        clipped = clipped[: clipped.rfind("<")].rstrip()
    if "&" in clipped and clipped.rfind("&") > clipped.rfind(";"):
        clipped = clipped[: clipped.rfind("&")].rstrip()
    # Close any unclosed inline tags so Telegram HTML parser never rejects truncation
    for tag in ("code", "b", "a"):
        opens = len(re.findall(rf"<{tag}(?:\s|>)", clipped))
        closes = len(re.findall(rf"</{tag}>", clipped))
        if opens > closes:
            clipped += f"</{tag}>" * (opens - closes)
    return clipped + "…"


def build_asset_caption(
    release: dict[str, Any],
    asset: dict[str, Any],
    route: TopicRoute,
    sha256: str | None = None,
    include_notes: bool = False,
) -> str:
    """Build a concise Telegram HTML caption respecting Telegram's 1024-char limit."""
    tag_name = html.escape(str(release.get("tag_name") or "latest"))
    rel_name = html.escape(str(release.get("name") or tag_name))
    asset_name = html.escape(str(asset.get("name") or "artifact"))
    size_str = format_size(int(asset.get("size") or 0))
    badge = html.escape(detect_variant_badge(str(asset.get("name") or "")))

    parts = [
        f"{route.emoji} <b>{rel_name}</b>",
        f"📄 <code>{asset_name}</code>",
        f"🏷 {badge}  •  📦 {size_str}  •  🔖 <code>{tag_name}</code>",
    ]
    if sha256:
        parts.append(f"🔐 SHA-256: <code>{sha256}</code>")

    if include_notes and release.get("body"):
        notes = markdown_to_telegram_html(str(release["body"]), max_len=360)
        if notes:
            parts.append(f"\n<blockquote>{notes}</blockquote>")

    caption = "\n".join(parts)
    if len(caption) > MAX_CAPTION_LEN:
        caption = "\n".join(parts[:4] if sha256 else parts[:3])[:MAX_CAPTION_LEN]
    return caption


def build_updates_message(
    repo: str,
    release: dict[str, Any],
    routed_items: list[tuple[dict[str, Any], TopicRoute]],
) -> str:
    """Build an announcement summary message for the optional changelog/updates topic."""
    tag = html.escape(str(release.get("tag_name") or "latest"))
    name = html.escape(str(release.get("name") or tag))
    rel_url = html.escape(str(release.get("html_url") or f"https://github.com/{repo}/releases/latest"))

    lines = [f"🚀 <b>{name} Released</b>  (<code>{tag}</code>)"]
    body = markdown_to_telegram_html(str(release.get("body") or ""), max_len=1400)
    if body:
        lines.append(f"\n<blockquote>{body}</blockquote>")

    if routed_items:
        lines.append("\n<b>📦 Release Packages:</b>")
        for asset, route in routed_items[:15]:
            aname = html.escape(str(asset.get("name") or ""))
            url = html.escape(str(asset.get("browser_download_url") or rel_url))
            sz = format_size(int(asset.get("size") or 0))
            lines.append(f"{route.emoji} <a href=\"{url}\">{aname}</a> ({sz})")

    lines.append(f"\n🔗 <a href=\"{rel_url}\">Open Release on GitHub</a>")
    msg = "\n".join(lines)
    return msg[:MAX_MESSAGE_LEN]


def github_api_get(url: str, token: str = "") -> Any:
    """Perform authenticated GitHub REST API GET request."""
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "KryptonPlayer-ReleaseBot/1.0",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download_asset(url: str, dest: Path, token: str = "") -> Path:
    """Stream-download a release asset cleanly to disk (supports https GitHub URLs)."""
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https":
        raise ValueError(f"Refusing non-HTTPS download URL: {url}")

    headers = {
        "Accept": "application/octet-stream",
        "User-Agent": "KryptonPlayer-ReleaseBot/1.0",
    }
    if token and parsed.netloc.endswith("api.github.com"):
        headers["Authorization"] = f"Bearer {token}"

    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=300) as resp, open(dest, "wb") as out:
        while True:
            chunk = resp.read(1024 * 1024)
            if not chunk:
                break
            out.write(chunk)
    return dest


def fetch_checksums(assets: list[dict[str, Any]], token: str = "") -> dict[str, str]:
    """Download small `.sha256` assets and collect filename -> sha256 digest mapping."""
    digests: dict[str, str] = {}
    for asset in assets:
        name = str(asset.get("name") or "")
        size = int(asset.get("size") or 0)
        url = str(asset.get("browser_download_url") or "")
        if not _is_checksum_file(name) or not url or size > 512 * 1024:
            continue
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "KryptonPlayer-ReleaseBot/1.0"})
            with urllib.request.urlopen(req, timeout=20) as resp:
                digests.update(parse_sha256_text(resp.read().decode("utf-8", errors="replace")))
        except Exception as exc:
            print(f"Note: Could not fetch checksum file {name}: {exc}")
    return digests


def resolve_release(
    repo: str,
    event_path: str | None,
    event_name: str,
    tag_name: str,
    github_token: str,
    wait_assets_sec: int = 15,
) -> dict[str, Any] | None:
    """Resolve the target GitHub Release object from webhook payload or REST API."""
    release: dict[str, Any] | None = None

    if tag_name:
        api_url = f"https://api.github.com/repos/{repo}/releases/tags/{urllib.parse.quote(tag_name)}"
        release = github_api_get(api_url, github_token)
    elif event_name == "release" and event_path and os.path.isfile(event_path):
        with open(event_path, "r", encoding="utf-8") as fh:
            payload = json.load(fh)
        release = payload.get("release")
        if release and release.get("id"):
            # Re-fetch fresh asset list from API in case files attached concurrently
            try:
                release = github_api_get(
                    f"https://api.github.com/repos/{repo}/releases/{release['id']}",
                    github_token,
                )
            except Exception:
                pass
    else:
        api_url = f"https://api.github.com/repos/{repo}/releases/latest"
        release = github_api_get(api_url, github_token)

    if release and wait_assets_sec > 0 and not release.get("assets") and release.get("id"):
        deadline = time.monotonic() + min(wait_assets_sec, 60)
        while time.monotonic() < deadline:
            time.sleep(5)
            try:
                refreshed = github_api_get(
                    f"https://api.github.com/repos/{repo}/releases/{release['id']}",
                    github_token,
                )
                release = refreshed
                if release.get("assets"):
                    break
            except Exception:
                break

    return release


def _http_bot_post_json(bot_token: str, method: str, payload: dict[str, Any]) -> dict[str, Any]:
    url = f"https://api.telegram.org/bot{bot_token}/{method}"
    body = json.dumps(payload).encode("utf-8")
    for attempt in range(1, 4):
        req = urllib.request.Request(
            url,
            data=body,
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            err_body = exc.read().decode("utf-8", errors="replace")
            if exc.code == 429 and attempt < 3:
                try:
                    retry_after = int(json.loads(err_body).get("parameters", {}).get("retry_after", 5))
                except Exception:
                    retry_after = 5
                time.sleep(min(retry_after + 1, 30))
                continue
            if "thread" in err_body.lower() and "message_thread_id" in payload:
                stripped = dict(payload)
                stripped.pop("message_thread_id", None)
                return _http_bot_post_json(bot_token, method, stripped)
            raise RuntimeError(f"Telegram HTTP {exc.code}: {sanitize_log_text(err_body, bot_token)}") from exc
    return {"ok": False}


def get_chat_info(bot_token: str, chat_id: str) -> dict[str, Any]:
    """Query Telegram Bot API `getChat` to inspect chat username/forum status safely."""
    try:
        res = _http_bot_post_json(bot_token, "getChat", {"chat_id": chat_id})
        if res.get("ok") and isinstance(res.get("result"), dict):
            return res["result"]
    except Exception as exc:
        print(f"Note: getChat({chat_id}) lookup failed: {sanitize_log_text(str(exc), bot_token)}")
    return {}


def send_http_message(
    bot_token: str,
    chat_id: str,
    text: str,
    topic_id: int | None = None,
    release_url: str = "",
) -> bool:
    """Send a formatted HTML message into a Telegram chat or forum topic via Bot API."""
    payload: dict[str, Any] = {
        "chat_id": chat_id,
        "text": text[:MAX_MESSAGE_LEN],
        "parse_mode": "HTML",
        "disable_web_page_preview": True,
    }
    if topic_id:
        payload["message_thread_id"] = topic_id
    if release_url:
        payload["reply_markup"] = {
            "inline_keyboard": [[{"text": "🔗 Open GitHub Release", "url": release_url}]]
        }
    res = _http_bot_post_json(bot_token, "sendMessage", payload)
    return bool(res.get("ok"))


def send_http_document(
    bot_token: str,
    chat_id: str,
    file_path: Path,
    caption: str,
    topic_id: int | None = None,
    release_url: str = "",
) -> bool:
    """Upload a document (<= 48 MiB) via Telegram HTTP Bot API directly to a forum topic."""

    def build_multipart(include_thread: bool, include_markup: bool) -> tuple[bytes, str]:
        boundary = uuid.uuid4().hex
        parts: list[bytes] = []

        def add_field(k: str, v: str) -> None:
            parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode("utf-8"))

        add_field("chat_id", chat_id)
        add_field("caption", caption[:MAX_CAPTION_LEN])
        add_field("parse_mode", "HTML")
        if include_thread and topic_id:
            add_field("message_thread_id", str(topic_id))
        if include_markup and release_url:
            add_field(
                "reply_markup",
                json.dumps({"inline_keyboard": [[{"text": "🔗 GitHub Release", "url": release_url}]]}),
            )

        parts.append(
            (
                f'--{boundary}\r\nContent-Disposition: form-data; name="document"; '
                f'filename="{file_path.name}"\r\nContent-Type: application/octet-stream\r\n\r\n'
            ).encode("utf-8")
        )
        parts.append(file_path.read_bytes())
        parts.append(f"\r\n--{boundary}--\r\n".encode("utf-8"))
        return b"".join(parts), boundary

    include_thread = bool(topic_id)
    include_markup = bool(release_url)
    url = f"https://api.telegram.org/bot{bot_token}/sendDocument"
    for attempt in range(1, 5):
        raw_body, boundary = build_multipart(include_thread, include_markup)
        req = urllib.request.Request(
            url,
            data=raw_body,
            headers={"Content-Type": f"multipart/form-data; boundary={boundary}"},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=240) as resp:
                data = json.loads(resp.read().decode("utf-8"))
                return bool(data.get("ok"))
        except urllib.error.HTTPError as exc:
            err_body = exc.read().decode("utf-8", errors="replace")
            low_err = err_body.lower()
            if exc.code == 429 and attempt < 4:
                try:
                    wait = int(json.loads(err_body).get("parameters", {}).get("retry_after", 5))
                except Exception:
                    wait = 5
                time.sleep(min(wait + 1, 30))
                continue
            if include_thread and "thread" in low_err:
                include_thread = False
                continue
            if include_markup and ("reply_markup" in low_err or "button" in low_err):
                include_markup = False
                continue
            raise RuntimeError(f"Telegram sendDocument HTTP {exc.code}: {sanitize_log_text(err_body, bot_token)}") from exc
    return False


def _topic_kwargs_for_client(func: Any, topic_id: int | None) -> dict[str, Any]:
    """Adapt forum topic argument cleanly across Kurigram (`message_thread_id`) and Pyrogram (`reply_to_message_id`)."""
    if not topic_id:
        return {}
    params = inspect.signature(func).parameters
    if "message_thread_id" in params:
        return {"message_thread_id": topic_id}
    if "reply_to_message_id" in params:
        return {"reply_to_message_id": topic_id}
    return {}


def _html_parse_mode_kwargs(func: Any) -> dict[str, Any]:
    """Return `parse_mode=ParseMode.HTML` if supported by the active Pyrogram/Kurigram client."""
    params = inspect.signature(func).parameters
    if "parse_mode" not in params:
        return {}
    try:
        from pyrogram.enums import ParseMode

        return {"parse_mode": ParseMode.HTML}
    except Exception:
        return {"parse_mode": "html"}


async def upload_batch_mtproto(
    api_id: str,
    api_hash: str,
    bot_token: str,
    tasks: list[tuple[str, int | None, Path, str, str]],
    peer_aliases: Mapping[str, str] | None = None,
) -> dict[int, bool]:
    """Upload multiple artifacts up to 2 GiB using a single MTProto Client session."""
    from pyrogram import Client  # Works for both `kurigram` and `pyrogram` packages
    from pyrogram.errors import FloodWait
    from pyrogram.types import InlineKeyboardButton, InlineKeyboardMarkup

    results: dict[int, bool] = {}
    aliases = dict(peer_aliases or {})
    app = Client(
        "krypton_release_distributor",
        api_id=int(api_id),
        api_hash=api_hash,
        bot_token=bot_token,
        in_memory=True,
    )

    async with app:
        me = await app.get_me()
        print(f"Connected MTProto Bot: @{me.username} ({me.id})")

        # Warm peer cache for supergroups (-100...) so fresh in_memory sessions know the access_hash
        warmed_aliases: set[str] = set()
        for chat_id_raw, _tid, _fp, _cap, _url in tasks:
            alias = aliases.get(chat_id_raw)
            if alias and alias not in warmed_aliases:
                warmed_aliases.add(alias)
                try:
                    resolved = await app.get_chat(alias)
                    print(f"Warmed MTProto peer cache for {chat_id_raw} via {alias} (id={resolved.id})")
                except Exception as exc:
                    print(f"Note: Peer warm for {alias} returned: {sanitize_log_text(str(exc), bot_token)}")

        parse_kwargs = _html_parse_mode_kwargs(app.send_document)

        for idx, (chat_id_raw, topic_id, file_path, caption, release_url) in enumerate(tasks):
            target_chat: int | str = int(chat_id_raw) if re.fullmatch(r"-?\d+", chat_id_raw) else chat_id_raw
            fallback_alias = aliases.get(chat_id_raw)
            markup = (
                InlineKeyboardMarkup([[InlineKeyboardButton("🔗 GitHub Release", url=release_url)]])
                if release_url
                else None
            )
            extra = _topic_kwargs_for_client(app.send_document, topic_id)
            send_chat = target_chat
            use_markup = markup

            for attempt in range(1, 5):
                try:
                    sent = await app.send_document(
                        chat_id=send_chat,
                        document=str(file_path),
                        caption=caption[:MAX_CAPTION_LEN],
                        file_name=file_path.name,
                        reply_markup=use_markup,
                        **parse_kwargs,
                        **extra,
                    )
                    print(
                        f"Uploaded via MTProto: {file_path.name} -> chat={send_chat} "
                        f"topic={topic_id} msg_id={getattr(sent, 'id', '?')}"
                    )
                    results[idx] = True
                    break
                except FloodWait as fw:
                    wait_s = int(getattr(fw, "value", getattr(fw, "x", 5)) or 5)
                    await asyncio.sleep(min(wait_s + 1, 45))
                except Exception as exc:
                    err_str = sanitize_log_text(str(exc), bot_token)
                    low = err_str.lower()
                    if fallback_alias and send_chat != fallback_alias and any(
                        tok in low for tok in ("peer", "channel_invalid", "chat_id_invalid", "keyerror")
                    ):
                        send_chat = fallback_alias
                        continue
                    if use_markup is not None and any(
                        tok in low for tok in ("reply_markup", "button", "right_forbidden")
                    ):
                        use_markup = None
                        continue
                    if extra and "thread" in low:
                        extra = {}
                        continue
                    if attempt == 4:
                        print(f"MTProto upload error for {file_path.name}: {err_str}")
                        results[idx] = False
                    else:
                        await asyncio.sleep(2 * attempt)
            await asyncio.sleep(0.5)
    return results


def distribute_release(env: Mapping[str, str], args: argparse.Namespace) -> int:
    """Execute end-to-end release routing and delivery."""
    repo = env.get("GITHUB_REPOSITORY") or "RoxyBasicNeedBot/Krypton-Player"
    gh_token = (env.get("GITHUB_TOKEN") or "").strip()
    bot_token = (env.get("BOT_TOKEN") or "").strip()
    api_id = (env.get("API_ID") or "").strip()
    api_hash = (env.get("API_HASH") or "").strip()

    raw_chat = (env.get("TG_RELEASE_CHAT_ID") or env.get("CHAT_ID") or env.get("OWNER_CHAT_ID") or "").strip()
    chat_ids = parse_chat_ids(raw_chat)
    routes = build_topic_routes(env)
    updates_topic_id = parse_topic_id(env.get("TG_TOPIC_UPDATES"))

    release = resolve_release(
        repo=repo,
        event_path=env.get("GITHUB_EVENT_PATH"),
        event_name=env.get("GITHUB_EVENT_NAME") or "",
        tag_name=args.tag_name.strip(),
        github_token=gh_token,
        wait_assets_sec=args.wait_assets_sec,
    )
    if not release:
        print("Notice: No published release found to distribute.")
        return 0

    if release.get("draft"):
        print(f"Skipping draft release {release.get('tag_name')} (only public releases are shared).")
        return 0
    if release.get("prerelease") and not args.include_prerelease:
        print(f"Skipping prerelease {release.get('tag_name')} (include_prerelease is false).")
        return 0

    assets = list(release.get("assets") or [])
    candidates = filter_and_sort_assets(
        assets,
        apk_filter=args.apk_filter,
        upload_checksums=args.upload_checksums,
    )

    plan: list[tuple[dict[str, Any], TopicRoute, str]] = []
    default_chat = chat_ids[0] if chat_ids else ""
    inferred_slugs = [
        slug
        for k in ("TG_TOPIC_ANDROID", "TG_TOPIC_LINUX", "TG_TOPIC_WINDOWS", "TG_TOPIC_MACOS", "TG_TOPIC_MAC", "TG_TOPIC_IOS")
        if (slug := parse_topic_slug(env.get(k))) is not None
    ]
    fallback_slug = inferred_slugs[0] if inferred_slugs else ""
    if not default_chat and fallback_slug:
        default_chat = fallback_slug

    for asset in candidates:
        route = match_asset_route(str(asset.get("name") or ""), routes)
        if not route:
            continue
        target_chat = route.chat_id or default_chat
        if target_chat and route.topic_id:
            plan.append((asset, route, target_chat))

    print(
        f"Release {release.get('tag_name')} ({len(assets)} total assets): "
        f"matched {len(plan)} artifact deliveries across {len(routes)} topic rules."
    )
    for asset, route, target_chat in plan:
        print(f"  -> {asset['name']} ({format_size(int(asset.get('size') or 0))}) => chat={target_chat} topic={route.topic_id} [{route.key}]")

    if args.dry_run:
        print("Dry run complete; no Telegram messages sent.")
        return 0

    if not bot_token or not chat_ids:
        print("Notice: BOT_TOKEN or target chat ID (TG_RELEASE_CHAT_ID / CHAT_ID) is not configured. Skipping.")
        return 0

    if not plan and updates_topic_id is None:
        print("Notice: No assets matched configured TG_TOPIC_* routes and TG_TOPIC_UPDATES is unset.")
        return 0

    sha_map = fetch_checksums(assets, gh_token)
    release_url = str(release.get("html_url") or f"https://github.com/{repo}/releases/latest")
    seen_topics: set[tuple[str, int]] = set()
    failures = 0

    peer_aliases: dict[str, str] = {}
    unique_chats = {tc for _a, _r, tc in plan} | ({default_chat} if default_chat else set())
    for cid in sorted(c for c in unique_chats if c):
        info = get_chat_info(bot_token, cid)
        if info:
            uname = str(info.get("username") or "").strip().lstrip("@")
            if uname:
                peer_aliases[cid] = f"@{uname}"
            print(
                f"Target Telegram Chat {cid}: title={info.get('title', '?')!r}, "
                f"type={info.get('type', '?')}, is_forum={info.get('is_forum', False)}, "
                f"username={peer_aliases.get(cid, 'private')}"
            )
    if fallback_slug and default_chat and default_chat not in peer_aliases:
        peer_aliases[default_chat] = fallback_slug

    with tempfile.TemporaryDirectory(prefix="krypton-tg-rel-") as tmpdir:
        tmp = Path(tmpdir)
        downloaded: list[tuple[dict[str, Any], TopicRoute, str, Path, str]] = []
        mtproto_needed: list[tuple[str, int | None, Path, str, str]] = []
        mtproto_meta: list[tuple[dict[str, Any], str, int]] = []

        for asset, route, target_chat in plan:
            name = str(asset["name"])
            dl_url = str(asset.get("browser_download_url") or "")
            if not dl_url:
                continue
            dest = tmp / Path(name).name
            print(f"Downloading {name}...")
            download_asset(dl_url, dest, gh_token)

            first_in_topic = (target_chat, route.topic_id or 0) not in seen_topics
            seen_topics.add((target_chat, route.topic_id or 0))
            caption = build_asset_caption(
                release,
                asset,
                route,
                sha256=sha_map.get(name),
                include_notes=first_in_topic,
            )
            downloaded.append((asset, route, target_chat, dest, caption))

        has_mtproto = bool(api_id and api_hash)
        try:
            import pyrogram  # noqa: F401
        except ImportError:
            has_mtproto = False

        http_items: list[tuple[dict[str, Any], TopicRoute, str, Path, str]] = []
        for asset, route, target_chat, dest, caption in downloaded:
            fsize = dest.stat().st_size
            # Use Pyrogram MTProto when > 48 MiB (HTTP limit is 50 MB) or when HTTP isn't suitable
            if fsize > MAX_HTTP_UPLOAD_BYTES:
                if has_mtproto:
                    mtproto_needed.append((target_chat, route.topic_id, dest, caption, release_url))
                    mtproto_meta.append((asset, target_chat, route.topic_id or 0))
                else:
                    # Fallback gracefully with a clickable direct download card so release is never lost
                    print(f"Notice: {dest.name} exceeds 48 MiB and Pyrogram/API credentials unavailable; sending download link card.")
                    dl = str(asset.get("browser_download_url") or release_url)
                    ok = send_http_message(
                        bot_token,
                        target_chat,
                        f"{caption}\n\n⬇️ <a href=\"{html.escape(dl)}\">Direct Download ({format_size(fsize)})</a>",
                        topic_id=route.topic_id,
                        release_url=dl,
                    )
                    if not ok:
                        failures += 1
            else:
                http_items.append((asset, route, target_chat, dest, caption))

        if mtproto_needed:
            mt_results = asyncio.run(
                upload_batch_mtproto(
                    api_id,
                    api_hash,
                    bot_token,
                    mtproto_needed,
                    peer_aliases=peer_aliases,
                )
            )
            for idx, ok in mt_results.items():
                if not ok:
                    failures += 1
                    asset, t_chat, t_tid = mtproto_meta[idx]
                    dl = str(asset.get("browser_download_url") or release_url)
                    # Fallback link notification if MTProto upload errored
                    send_http_message(
                        bot_token,
                        t_chat,
                        f"📦 <b>{html.escape(asset['name'])}</b> ({format_size(int(asset.get('size') or 0))})\n⬇️ <a href=\"{html.escape(dl)}\">Direct GitHub Download</a>",
                        topic_id=t_tid or None,
                        release_url=dl,
                    )
            for _c, _tid, dest, _cap, _url in mtproto_needed:
                dest.unlink(missing_ok=True)

        for _asset, route, target_chat, dest, caption in http_items:
            try:
                ok = send_http_document(
                    bot_token,
                    target_chat,
                    dest,
                    caption,
                    topic_id=route.topic_id,
                    release_url=release_url,
                )
                if ok:
                    print(f"Uploaded via Bot API: {dest.name} -> chat={target_chat} topic={route.topic_id}")
                else:
                    failures += 1
            except Exception as exc:
                print(f"Bot API upload error for {dest.name}: {sanitize_log_text(str(exc), bot_token)}")
                failures += 1
            finally:
                dest.unlink(missing_ok=True)
            time.sleep(0.5)

        if updates_topic_id is not None and default_chat:
            summary_msg = build_updates_message(repo, release, [(a, r) for a, r, _c in plan])
            try:
                send_http_message(
                    bot_token,
                    default_chat,
                    summary_msg,
                    topic_id=updates_topic_id,
                    release_url=release_url,
                )
                print(f"Posted release summary to announcements topic {updates_topic_id}.")
            except Exception as exc:
                print(f"Announcement post warning: {sanitize_log_text(str(exc), bot_token)}")
                failures += 1

    return 1 if failures else 0


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Distribute GitHub Release assets to Telegram topics.")
    parser.add_argument("--tag-name", default=os.environ.get("RELEASE_TAG_NAME", ""), help="Specific release tag (blank = event or latest)")
    parser.add_argument("--apk-filter", default=os.environ.get("TG_APK_FILTER", "all"), choices=("all", "recommended"), help="APK ABI filter")
    parser.add_argument("--include-prerelease", action="store_true", default=(os.environ.get("INCLUDE_PRERELEASE", "").lower() == "true"))
    parser.add_argument("--upload-checksums", action="store_true", default=(os.environ.get("UPLOAD_CHECKSUMS", "").lower() == "true"))
    parser.add_argument("--wait-assets-sec", type=int, default=int(os.environ.get("WAIT_ASSETS_SEC", "15") or "15"))
    parser.add_argument("--dry-run", action="store_true", default=(os.environ.get("DRY_RUN", "").lower() == "true"))
    return parser.parse_args(argv)


def main() -> int:
    return distribute_release(os.environ, parse_args())


if __name__ == "__main__":
    sys.exit(main())
