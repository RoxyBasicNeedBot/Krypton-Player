#!/usr/bin/env python3
"""Refreshes docs/modules-catalog.json from safe public HTTPS GitHub metadata.

Notes on Telegram topic https://t.me/KryptonPlayer/713:
- Telegram's Bot API does not provide a method to list historical topic messages,
  and embedding a BOT_TOKEN inside the Android APK would leak credentials.
- Keep curated / community-submitted entries (GitHub repos, release ZIPs, direct
  manifests, and Telegram topic post URLs) in docs/modules-catalog.json, and run
  this script in GitHub Actions to keep versions, icons, banners, sizes, and
  timestamps fresh via GitHub's public API.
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

TELEGRAM_TOPIC_URL = "https://t.me/KryptonPlayer/713"
ALLOWED_CATEGORIES = {"Looks", "Subtitles", "Sources", "Tools"}
GITHUB_REPO_RE = re.compile(
    r"^https://github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\.git)?/?$",
    re.IGNORECASE,
)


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
            if isinstance(manifest.get("description"), str) and manifest["description"].strip():
                out["description"] = manifest["description"].strip()[:360]
            if isinstance(manifest.get("category"), str) and manifest["category"].strip():
                out["category"] = map_category(manifest["category"])
            if isinstance(manifest.get("flairs"), list):
                flairs = [str(f).strip()[:24] for f in manifest["flairs"] if str(f).strip()]
                if flairs:
                    out["flairs"] = flairs[:4]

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
    token = os.environ.get("GITHUB_TOKEN", "").strip()

    modules = data.get("modules", [])
    refreshed = [refresh_module(m, token) for m in modules if isinstance(m, dict)]
    changed = (
        refreshed != modules
        or data.get("telegramTopicUrl") != TELEGRAM_TOPIC_URL
        or data.get("telegramTopicId") != 713
    )
    if not changed:
        print(f"Catalog unchanged ({len(refreshed)} modules) -> {path}")
        return 0
    data["modules"] = refreshed
    data["updatedAt"] = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    data["telegramTopicUrl"] = TELEGRAM_TOPIC_URL
    data["telegramTopicId"] = 713

    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Refreshed {len(refreshed)} catalog modules -> {path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
