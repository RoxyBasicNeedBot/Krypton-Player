#!/usr/bin/env python3
"""Unified dynamic version resolver and synchronizer for Android and Linux builds.

Mirrors the CI dynamic versioning convention (`0.16.<run_number>`, or explicit tag
version on `v*` / `linux-v*` tags) and keeps Meson, AppStream/Snap metadata,
Gradle, and GitHub Actions outputs in sync from a single implementation.
"""

from __future__ import annotations

import argparse
import datetime
import os
import re
import sys
from pathlib import Path

BASE_VERSION = "0.16"
DEFAULT_ANDROID_VERSION = "0.16.4"
_VALID_VERSION_RE = re.compile(r"^[0-9][0-9A-Za-z._~+-]*$")
_RELEASE_BLOCK_RE = re.compile(
    r'([ \t]*<release\s+version="([^"]+)"[^>]*>.*?</release>|[ \t]*<release\s+version="([^"]+)"[^>]*/\s*>)',
    re.DOTALL,
)


def validate_version(raw: str) -> str:
    """Normalize and validate a release version string (stripping any leading 'v')."""
    cleaned = str(raw or "").strip().lstrip("v").strip()
    if not cleaned or not _VALID_VERSION_RE.fullmatch(cleaned):
        raise ValueError(f"Invalid release version: {raw!r}")
    return cleaned


def version_sort_key(version: str) -> tuple[int, ...]:
    """Convert dotted numeric version segments into a comparable tuple."""
    core = re.split(r"[+~-]", version, maxsplit=1)[0]
    parts: list[int] = []
    for seg in core.split("."):
        m = re.match(r"(\d+)", seg)
        parts.append(int(m.group(1)) if m else 0)
    return tuple(parts)


def resolve_version(
    run_number: int | str,
    ref: str = "",
    override: str = "",
    base_version: str = BASE_VERSION,
) -> dict[str, str]:
    """Compute dynamic version metadata matching Android's release scheme."""
    run_str = str(run_number or "").strip()
    if not run_str.isdigit():
        raise ValueError(f"Invalid GitHub run_number: {run_number!r}")
    run_int = int(run_str)

    clean_ref = (ref or "").strip()
    raw_override = (override or "").strip()

    if raw_override:
        version_name = validate_version(raw_override)
    elif clean_ref.startswith("refs/tags/linux-v"):
        version_name = validate_version(clean_ref[len("refs/tags/linux-v") :])
    elif clean_ref.startswith("refs/tags/v"):
        version_name = validate_version(clean_ref[len("refs/tags/v") :])
    else:
        version_name = validate_version(f"{base_version}.{run_int}")

    tag_prefix = "linux-v" if clean_ref.startswith("refs/tags/linux-v") else "v"
    return {
        "version": version_name,
        "version_code": str(100 + run_int),
        "tag_name": f"{tag_prefix}{version_name}",
    }


def _update_meson_version(meson_path: Path, version_name: str) -> None:
    text = meson_path.read_text(encoding="utf-8")
    updated, count = re.subn(
        r"(^\s*version:\s*)'[^']*'(,?)",
        rf"\g<1>'{version_name}'\g<2>",
        text,
        count=1,
        flags=re.MULTILINE,
    )
    if count != 1:
        raise RuntimeError(f"Could not find project version field in {meson_path}")
    meson_path.write_text(updated, encoding="utf-8")


def _update_metainfo_releases(
    metainfo_path: Path, version_name: str, release_date: str
) -> None:
    text = metainfo_path.read_text(encoding="utf-8")
    m = re.search(r"([ \t]*)<releases>(.*?)</releases>", text, flags=re.DOTALL)
    if not m:
        raise RuntimeError(f"Could not find <releases> section in {metainfo_path}")

    indent = m.group(1)
    inner = m.group(2)
    target_key = version_sort_key(version_name)

    preserved_blocks: list[str] = []
    existing_same_block: str | None = None

    for block_match in _RELEASE_BLOCK_RE.finditer(inner):
        full_block = block_match.group(1)
        rel_ver = block_match.group(2) or block_match.group(3) or ""
        if rel_ver == version_name:
            existing_same_block = re.sub(
                r'date="[^"]*"', f'date="{release_date}"', full_block, count=1
            )
            continue
        if version_sort_key(rel_ver) < target_key:
            preserved_blocks.append(full_block.strip("\r\n"))

    if existing_same_block is not None:
        top_block = existing_same_block.strip("\r\n")
    else:
        item_indent = indent + "  "
        top_block = (
            f'{item_indent}<release version="{version_name}" date="{release_date}">\n'
            f'{item_indent}  <description translate="no">\n'
            f'{item_indent}    <ul>\n'
            f'{item_indent}      <li>Krypton Player release v{version_name}</li>\n'
            f'{item_indent}    </ul>\n'
            f'{item_indent}  </description>\n'
            f'{item_indent}</release>'
        )

    blocks_xml = "\n".join([top_block, *preserved_blocks])
    replacement = f"{indent}<releases>\n{blocks_xml}\n{indent}</releases>"
    updated = text[: m.start()] + replacement + text[m.end() :]
    metainfo_path.write_text(updated, encoding="utf-8")


def apply_linux_version(
    version_name: str,
    repo_root: str | Path,
    release_date: str | None = None,
) -> list[Path]:
    """Update Meson and AppStream/Snap metadata files to `version_name`."""
    clean_ver = validate_version(version_name)
    root = Path(repo_root)
    date_str = (release_date or datetime.date.today().isoformat()).strip()

    meson_path = root / "linux" / "meson.build"
    metainfo_path = (
        root / "linux" / "data" / "io.github.roxybasicneedbot.Krypton-Player.metainfo.xml.in"
    )
    _update_meson_version(meson_path, clean_ver)
    _update_metainfo_releases(metainfo_path, clean_ver, date_str)
    return [meson_path, metainfo_path]


def apply_android_version(
    version_name: str,
    version_code: int | str,
    repo_root: str | Path,
) -> Path:
    """Update fallback versionCode/versionName inside app/build.gradle.kts."""
    clean_ver = validate_version(version_name)
    code_int = int(str(version_code).strip())
    gradle_path = Path(repo_root) / "app" / "build.gradle.kts"
    text = gradle_path.read_text(encoding="utf-8")
    updated = re.sub(
        r"(versionCode\s*=\s*envVersionCode\s*\?:\s*)[0-9]+",
        rf"\g<1>{code_int}",
        text,
        count=1,
    )
    updated = re.sub(
        r'(versionName\s*=\s*envVersionName\s*\?:\s*)"[^"]*"',
        rf'\g<1>"{clean_ver}"',
        updated,
        count=1,
    )
    gradle_path.write_text(updated, encoding="utf-8")
    return gradle_path


def _append_kv_file(path_str: str | None, items: dict[str, str]) -> None:
    if not path_str:
        return
    with open(path_str, "a", encoding="utf-8") as fh:
        for k, v in items.items():
            fh.write(f"{k}={v}\n")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Resolve and sync unified app versions.")
    parser.add_argument("--run-number", default=os.environ.get("GITHUB_RUN_NUMBER", "0"))
    parser.add_argument("--ref", default=os.environ.get("GITHUB_REF", ""))
    parser.add_argument("--override", default="")
    parser.add_argument("--version", default="", help="Explicit version bypassing calculation")
    parser.add_argument("--base-version", default=BASE_VERSION)
    parser.add_argument("--version-code", default="")
    parser.add_argument("--date", default="")
    parser.add_argument("--repo-root", default=".")
    parser.add_argument("--apply-linux", action="store_true")
    parser.add_argument("--apply-android", action="store_true")
    parser.add_argument("--github-env", action="store_true")
    parser.add_argument("--github-output", action="store_true")
    args = parser.parse_args(argv)

    if args.version:
        ver = validate_version(args.version)
        run_int = int(args.run_number) if str(args.run_number).isdigit() else 0
        resolved = {
            "version": ver,
            "version_code": str(args.version_code or (100 + run_int)),
            "tag_name": f"v{ver}",
        }
    else:
        resolved = resolve_version(
            run_number=args.run_number,
            ref=args.ref,
            override=args.override,
            base_version=args.base_version,
        )

    if args.apply_linux:
        apply_linux_version(
            resolved["version"],
            args.repo_root,
            release_date=args.date or None,
        )
    if args.apply_android:
        apply_android_version(
            resolved["version"],
            resolved["version_code"],
            args.repo_root,
        )
    if args.github_env:
        _append_kv_file(
            os.environ.get("GITHUB_ENV"),
            {
                "APP_VERSION_NAME": resolved["version"],
                "APP_VERSION_CODE": resolved["version_code"],
            },
        )
    if args.github_output:
        _append_kv_file(os.environ.get("GITHUB_OUTPUT"), resolved)

    print(
        f"Unified Version: {resolved['version']} "
        f"(Code: {resolved['version_code']}, Tag: {resolved['tag_name']})"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
