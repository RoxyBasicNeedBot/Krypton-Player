#!/usr/bin/env python3
"""Build a rate-limit-safe GitHub Releases snapshot JSON for the Krypton Player Pages site.

Fetches public non-draft releases, assets (APK, Linux Flatpak/Snap, Windows Setup/MSIX/Zip,
macOS/iOS), download counts, repo stats, and SHA-256 checksums for `RoxyBasicNeedBot/Krypton-Player`
into `docs/releases-snapshot.json`.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

INSTALLER_EXTENSIONS = (
    ".apk",
    ".aab",
    ".ipa",
    ".flatpak",
    ".snap",
    ".deb",
    ".rpm",
    ".appimage",
    ".exe",
    ".msi",
    ".msix",
    ".msixbundle",
    ".dmg",
    ".pkg",
    ".zip",
    ".tar.xz",
    ".tar.gz",
)


def parse_sha256_manifest(text: str) -> dict[str, str]:
    """Parse standard `<64-hex> [* ]<filename>` checksum manifests into a basename map."""
    mapping: dict[str, str] = {}
    for line in (text or "").splitlines():
        match = re.match(r"^\s*([a-fA-F0-9]{64})\s+\*?(.+?)\s*$", line)
        if not match:
            continue
        digest = match.group(1).lower()
        name = os.path.basename(match.group(2).strip())
        if name:
            mapping[name] = digest
    return mapping


def classify_asset_platform(name: str) -> str:
    """Classify a release asset filename into `android`, `linux`, `windows`, `macos`, `ios`, or `other`."""
    low = (name or "").strip().lower()
    if low.endswith((".apk", ".aab")):
        return "android"
    if low.endswith(".ipa") or (low.endswith(".zip") and any(k in low for k in ("ios", "iphone"))):
        return "ios"
    if low.endswith((".flatpak", ".snap", ".deb", ".rpm", ".appimage")) or (
        "linux" in low and (low.endswith(".tar.xz") or low.endswith(".tar.gz") or low.endswith(".zip"))
    ):
        return "linux"
    if low.endswith((".dmg", ".pkg")) or (
        any(k in low for k in ("macos", "darwin", "-mac-")) and low.endswith((".zip", ".tar.gz", ".tar.xz"))
    ):
        return "macos"
    if low.endswith((".exe", ".msi", ".msix", ".msixbundle")) or (
        any(k in low for k in ("-win-", "-win32", "-win64", "windows")) and low.endswith((".zip", ".tar.gz"))
    ):
        return "windows"
    return "other"


def is_installable_asset(name: str) -> bool:
    """Return True when a filename is an installable Krypton Player package."""
    low = (name or "").strip().lower()
    if not low or low.endswith((".sha256", ".sha256sum", ".sig", ".asc", ".idsig", ".blockmap", ".txt")):
        return False
    if low.endswith((".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg")):
        return False
    if low.endswith(".zip") and not any(
        hint in low for hint in ("win", "mac", "darwin", "ios", "linux", "portable", "setup")
    ):
        return False
    return low.endswith(INSTALLER_EXTENSIONS)


def github_get_json(url: str, token: str = "") -> Any:
    """Perform an authenticated or unauthenticated GitHub REST API GET request."""
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "KryptonPlayer-PagesSite/1.0",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=25) as resp:
        return json.loads(resp.read().decode("utf-8"))


def fetch_text(url: str) -> str:
    """Download small plain-text checksum manifests over HTTPS."""
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https":
        raise ValueError(f"Refusing non-HTTPS URL: {url}")
    req = urllib.request.Request(url, headers={"User-Agent": "KryptonPlayer-PagesSite/1.0"})
    with urllib.request.urlopen(req, timeout=20) as resp:
        return resp.read().decode("utf-8", errors="replace")


def collect_checksums(assets: list[dict[str, Any]]) -> dict[str, str]:
    """Download `.sha256` / `SHA256SUMS` assets cleanly into filename->digest map."""
    digests: dict[str, str] = {}
    for asset in assets:
        name = str(asset.get("name") or "")
        low = name.lower()
        size = int(asset.get("size") or 0)
        url = str(asset.get("browser_download_url") or "")
        if not url or size > 256 * 1024:
            continue
        if low.endswith((".sha256", ".sha256sum")) or "sha256" in low or "checksum" in low:
            try:
                digests.update(parse_sha256_manifest(fetch_text(url)))
            except Exception as exc:
                print(f"Note: Skipped checksum asset {name}: {exc}")
    return digests


def format_release_entry(release: dict[str, Any], fetch_sha256: bool = True) -> dict[str, Any]:
    """Normalize a GitHub Release payload for the Krypton Player Pages frontend."""
    raw_assets = list(release.get("assets") or [])
    checksums = collect_checksums(raw_assets) if fetch_sha256 else {}

    normalized_assets: list[dict[str, Any]] = []
    for asset in raw_assets:
        name = str(asset.get("name") or "").strip()
        if not name or not is_installable_asset(name):
            continue
        raw_digest = str(asset.get("digest") or "").strip()
        native_sha = raw_digest[7:].lower() if raw_digest.lower().startswith("sha256:") else ""
        normalized_assets.append(
            {
                "name": name,
                "size": int(asset.get("size") or 0),
                "download_count": int(asset.get("download_count") or 0),
                "browser_download_url": str(asset.get("browser_download_url") or ""),
                "platform": classify_asset_platform(name),
                "sha256": checksums.get(name) or native_sha,
            }
        )

    return {
        "tag_name": str(release.get("tag_name") or ""),
        "name": str(release.get("name") or release.get("tag_name") or ""),
        "published_at": str(release.get("published_at") or ""),
        "prerelease": bool(release.get("prerelease")),
        "html_url": str(release.get("html_url") or ""),
        "body": str(release.get("body") or ""),
        "assets": normalized_assets,
    }


def build_snapshot(repo_slug: str = "RoxyBasicNeedBot/Krypton-Player", token: str = "", max_releases: int = 8) -> dict[str, Any]:
    """Fetch repo metadata and published releases for Krypton Player."""
    repo_meta = github_get_json(f"https://api.github.com/repos/{repo_slug}", token)
    raw_releases = github_get_json(f"https://api.github.com/repos/{repo_slug}/releases?per_page={max_releases}", token)

    published = [r for r in raw_releases if not r.get("draft")]
    latest_raw = next((r for r in published if not r.get("prerelease")), published[0] if published else None)

    releases_out: list[dict[str, Any]] = []
    total_downloads = 0
    for idx, rel in enumerate(published[:max_releases]):
        entry = format_release_entry(rel, fetch_sha256=(idx == 0))
        releases_out.append(entry)
        for asset in rel.get("assets") or []:
            total_downloads += int(asset.get("download_count") or 0)

    latest_tag = str(latest_raw.get("tag_name") or "") if latest_raw else ""

    return {
        "schema_version": 2,
        "repo": repo_slug,
        "generated_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "stats": {
            "stars": int(repo_meta.get("stargazers_count") or 0),
            "forks": int(repo_meta.get("forks_count") or 0),
            "watchers": int(repo_meta.get("subscribers_count") or 0),
            "total_downloads": total_downloads,
            "latest_tag": latest_tag,
        },
        "releases": releases_out,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Generate releases-snapshot.json for Krypton Player GitHub Pages.")
    parser.add_argument("--repo", default="RoxyBasicNeedBot/Krypton-Player", help="GitHub repo owner/name")
    parser.add_argument("--output", default="docs/releases-snapshot.json", help="Output JSON file path")
    args = parser.parse_args(argv)

    token = (os.environ.get("GITHUB_TOKEN") or "").strip()
    snapshot = build_snapshot(args.repo, token=token)
    out_path = Path(args.output)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps(snapshot, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {len(snapshot['releases'])} release(s) for {args.repo} into {out_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
