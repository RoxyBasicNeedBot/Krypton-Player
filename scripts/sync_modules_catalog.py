#!/usr/bin/env python3
"""Syncs docs/modules-catalog.json from GitHub metadata and new Telegram Topic #713 updates.

- Never embeds or prints BOT_TOKEN.
- Only polls Telegram getUpdates when BOT_TOKEN is explicitly provided in CI env
  (gracefully skips on HTTP 409 when a webhook is active).
- Note: Telegram Bot API only delivers recent/new updates; historical topic messages
  posted before syncing can be added directly to docs/modules-catalog.json.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import re
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any

TELEGRAM_GROUP_USERNAME = "kryptonplayer"
TELEGRAM_TOPIC_ID = 713
TELEGRAM_TOPIC_URL = f"https://t.me/KryptonPlayer/{TELEGRAM_TOPIC_ID}"
ALLOWED_CATEGORIES = {"Looks", "Subtitles", "Sources", "Tools"}
GITHUB_REPO_RE = re.compile(
    r"^https://github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\.git)?/?$",
    re.IGNORECASE,
)
URL_EXTRACT_RE = re.compile(r"https://[^\s<>\"')\]]+", re.IGNORECASE)


def is_safe_https_url(raw: str) -> bool:
    if not raw or not isinstance(raw, str):
        return False
    cleaned = raw.strip()
    if not cleaned.lower().startswith("https://"):
        return False
    parsed = urllib.parse.urlparse(cleaned)
    return bool(parsed.netloc) and parsed.username is None and parsed.password is None


def http_get_json(url: str, token: str = "") -> Any | None:
    if not is_safe_https_url(url):
        return None
    headers = {
        "User-Agent": "KryptonPlayer-ModuleCatalogBot/1.0",
        "Accept": "application/vnd.github+json",
    }
    req = urllib.request.Request(url, headers=headers)
    if token:
        req.add_unredirected_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            if not is_safe_https_url(resp.geturl()):
                return None
            raw = resp.read(512 * 1024)
            return json.loads(raw.decode("utf-8"))
    except (urllib.error.URLError, TimeoutError, json.JSONDecodeError, UnicodeDecodeError):
        return None


def map_category(raw: str) -> str:
    lower = (raw or "").strip().lower()
    if lower in {"subtitle", "subtitles", "lyrics", "karaoke"}:
        return "Subtitles"
    if lower in {"source", "sources", "provider", "providers", "catalog"}:
        return "Sources"
    if lower in {"tool", "tools", "utility", "utilities"}:
        return "Tools"
    return "Looks"


def extract_module_urls_from_text(text: str) -> list[str]:
    found: list[str] = []
    for match in URL_EXTRACT_RE.findall(text or ""):
        cleaned = match.rstrip(".,;:!?")
        if not is_safe_https_url(cleaned):
            continue
        parsed = urllib.parse.urlparse(cleaned)
        host = parsed.netloc.lower().removeprefix("www.")
        path = parsed.path.lower()
        is_repo = host in {"github.com", "gitlab.com", "codeberg.org"} and len(path.strip("/").split("/")) >= 2
        is_asset = path.endswith(".zip") or path.endswith("manifest.json")
        if is_repo or is_asset:
            found.append(cleaned)
    return found


def poll_telegram_topic_urls(bot_token: str) -> list[dict[str, str]]:
    """Safely checks recent Bot API updates for new links posted in @KryptonPlayer Topic #713."""
    if not bot_token:
        return []
    api_url = f"https://api.telegram.org/bot{bot_token}/getUpdates?timeout=0&limit=100"
    req = urllib.request.Request(api_url, headers={"User-Agent": "KryptonPlayer-ModuleCatalogBot/1.0"})
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            payload = json.loads(resp.read(512 * 1024).decode("utf-8"))
    except urllib.error.HTTPError as exc:
        # 409 Conflict simply means a webhook is active on the bot token.
        print(f"Telegram topic poll skipped (HTTP {exc.code}).")
        return []
    except Exception as exc:
        print(f"Telegram topic poll skipped ({exc.__class__.__name__}).")
        return []

    if not isinstance(payload, dict) or not payload.get("ok"):
        return []

    discovered: list[dict[str, str]] = []
    for upd in payload.get("result", []):
        if not isinstance(upd, dict):
            continue
        msg = upd.get("message") or upd.get("channel_post") or upd.get("edited_message")
        if not isinstance(msg, dict):
            continue
        chat = msg.get("chat") or {}
        if str(chat.get("username", "")).strip().lower() != TELEGRAM_GROUP_USERNAME:
            continue
        if int(msg.get("message_thread_id") or 0) != TELEGRAM_TOPIC_ID:
            continue
        text = str(msg.get("text") or msg.get("caption") or "")
        msg_id = msg.get("message_id")
        post_url = f"https://t.me/KryptonPlayer/{msg_id}" if isinstance(msg_id, int) else TELEGRAM_TOPIC_URL
        for url in extract_module_urls_from_text(text):
            discovered.append({"url": url, "postUrl": post_url})
    return discovered


def slugify(raw: str) -> str:
    slug = re.sub(r"[^a-z0-9]+", "-", (raw or "").lower()).strip("-")
    return slug[:64] or "community-module"


def upsert_discovered_urls(modules: list[dict[str, Any]], discovered: list[dict[str, str]]) -> list[dict[str, Any]]:
    result = [dict(m) for m in modules]
    known_urls = {
        str(m.get(k) or "").strip().rstrip("/").removesuffix(".git").lower()
        for m in result
        for k in ("githubUrl", "zipUrl", "manifestUrl")
        if m.get(k)
    }
    for item in discovered:
        url = item["url"]
        norm = url.rstrip("/").removesuffix(".git").lower()
        if norm in known_urls:
            continue
        gh_match = GITHUB_REPO_RE.match(url)
        if gh_match:
            owner, repo = gh_match.group(1), gh_match.group(2)
            result.append({
                "id": slugify(f"{owner}-{repo}"),
                "name": repo.replace("-", " ").replace("_", " ").title(),
                "version": "1.0.0",
                "author": owner,
                "category": "Looks",
                "description": "",
                "flairs": [],
                "tags": [],
                "icon": "",
                "banner": "",
                "previews": [],
                "installType": "github",
                "githubUrl": f"https://github.com/{owner}/{repo}",
                "zipUrl": "",
                "manifestUrl": "",
                "telegramPostUrl": item["postUrl"],
                "sizeBytes": 0,
                "updatedAt": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
                "official": False,
            })
            known_urls.add(norm)
    return result


def refresh_module(entry: dict[str, Any], token: str) -> dict[str, Any]:
    out = dict(entry)
    manifest_url = str(out.get("manifestUrl") or "").strip()
    github_url = str(out.get("githubUrl") or "").strip()

    if manifest_url and is_safe_https_url(manifest_url):
        manifest = http_get_json(manifest_url, token="")
        if isinstance(manifest, dict) and not manifest.get("code"):
            if isinstance(manifest.get("name"), str) and manifest["name"].strip():
                out["name"] = manifest["name"].strip()[:80]
            if isinstance(manifest.get("version"), str) and manifest["version"].strip():
                out["version"] = manifest["version"].strip()[:32]
            if isinstance(manifest.get("author"), str) and manifest["author"].strip():
                out["author"] = manifest["author"].strip()[:60]
            if isinstance(manifest.get("category"), str) and manifest["category"].strip():
                out["category"] = map_category(manifest["category"])
            if isinstance(manifest.get("flairs"), list):
                flairs = [str(f).strip()[:24] for f in manifest["flairs"] if str(f).strip()]
                if flairs:
                    out["flairs"] = flairs[:3]

    match = GITHUB_REPO_RE.match(github_url)
    if match:
        owner, repo = match.group(1), match.group(2)
        repo_meta = http_get_json(f"https://api.github.com/repos/{owner}/{repo}", token=token)
        if isinstance(repo_meta, dict):
            pushed = repo_meta.get("pushed_at") or repo_meta.get("updated_at")
            if isinstance(pushed, str) and pushed:
                out["updatedAt"] = pushed
        release = http_get_json(f"https://api.github.com/repos/{owner}/{repo}/releases/latest", token=token)
        if isinstance(release, dict) and isinstance(release.get("assets"), list):
            zip_assets = [
                a for a in release["assets"]
                if isinstance(a, dict) and str(a.get("name", "")).lower().endswith(".zip")
            ]
            preferred = next(
                (
                    a for a in zip_assets
                    if "kryptonmodule" in str(a.get("name", "")).lower()
                    or "mochyymodule" in str(a.get("name", "")).lower()
                ),
                zip_assets[0] if zip_assets else None,
            )
            if preferred and is_safe_https_url(str(preferred.get("browser_download_url", ""))):
                out["zipUrl"] = preferred["browser_download_url"]
                out["installType"] = "zip"
                size = preferred.get("size")
                if isinstance(size, int) and size > 0:
                    out["sizeBytes"] = size

    if out.get("category") not in ALLOWED_CATEGORIES:
        out["category"] = "Looks"
    if not is_safe_https_url(str(out.get("telegramPostUrl") or "")):
        out["telegramPostUrl"] = TELEGRAM_TOPIC_URL
    return out


def main() -> int:
    parser = argparse.ArgumentParser(description="Refresh Krypton Player module catalog JSON.")
    parser.add_argument("--catalog", default="docs/modules-catalog.json")
    args = parser.parse_args()

    path = Path(args.catalog)
    data = json.loads(path.read_text(encoding="utf-8"))
    gh_token = os.environ.get("GITHUB_TOKEN", "").strip()
    bot_token = os.environ.get("BOT_TOKEN", "").strip()

    modules = data.get("modules", [])
    discovered = poll_telegram_topic_urls(bot_token)
    merged = upsert_discovered_urls(modules, discovered)
    refreshed = [refresh_module(m, gh_token) for m in merged if isinstance(m, dict)]

    changed = (
        refreshed != modules
        or data.get("telegramTopicUrl") != TELEGRAM_TOPIC_URL
        or data.get("telegramTopicId") != TELEGRAM_TOPIC_ID
    )
    if not changed:
        print(f"Catalog unchanged ({len(refreshed)} modules) -> {path}")
        return 0

    data["modules"] = refreshed
    data["updatedAt"] = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    data["telegramTopicUrl"] = TELEGRAM_TOPIC_URL
    data["telegramTopicId"] = TELEGRAM_TOPIC_ID
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Refreshed {len(refreshed)} catalog modules -> {path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
