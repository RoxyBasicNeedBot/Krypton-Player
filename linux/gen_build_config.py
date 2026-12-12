#!/usr/bin/env python3
"""Generate untracked build_config.py inside Meson build dir from CI env or local.properties.

Mirrors core/data/build.gradle.kts so Linux builds inherit backend API configuration
from GitHub Actions secrets during CI releases or local.properties on developer builds,
without storing secrets in tracked source files.
"""

import os
import sys
from urllib.parse import urlparse

_BLOCKED_HOSTS = ("your-worker.domain.workers.dev", "your-backup.onrender.com", "example.com")


def _parse_kv_file(path: str) -> dict[str, str]:
    props: dict[str, str] = {}
    if not os.path.isfile(path):
        return props
    try:
        with open(path, "r", encoding="utf-8", errors="ignore") as fh:
            for line in fh:
                s = line.strip()
                if not s or s.startswith("#") or "=" not in s:
                    continue
                k, v = s.split("=", 1)
                props[k.strip()] = v.strip().strip('"').strip("'")
    except OSError:
        pass
    return props


def _normalize_url(raw: str) -> str:
    val = (raw or "").strip()
    if not val:
        return ""
    if "://" not in val:
        val = f"https://{val}"
    parsed = urlparse(val)
    host = (parsed.hostname or "").lower()
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        return ""
    if any(b in host for b in _BLOCKED_HOSTS) or "streamlit.app" in host:
        return ""
    return val if val.endswith("/") else f"{val}/"


def _normalize_sentry_dsn(raw: str) -> str:
    val = (raw or "").replace("\r", "").replace("\n", "").strip()
    if not val:
        return ""
    lowered = val.lower()
    if "your_sentry_dsn" in lowered or "your-sentry" in lowered:
        return ""
    parsed = urlparse(val)
    host = (parsed.hostname or "").lower()
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        return ""
    if any(b in host for b in _BLOCKED_HOSTS) or "streamlit.app" in host:
        return ""
    return val


def main() -> int:
    if len(sys.argv) < 3:
        sys.stderr.write("Usage: gen_build_config.py <repo_root> <out_py>\n")
        return 1

    repo_root = os.path.abspath(sys.argv[1])
    out_py = os.path.abspath(sys.argv[2])
    linux_dir = os.path.dirname(os.path.abspath(__file__))

    merged_props: dict[str, str] = {}
    for cfg_path in (
        os.path.join(repo_root, ".env"),
        os.path.join(repo_root, "local.properties"),
        os.path.join(linux_dir, "_ci_build_config.env"),
    ):
        for k, v in _parse_kv_file(cfg_path).items():
            if v:
                merged_props[k] = v

    def get_secret(key: str) -> str:
        val = os.environ.get(key) or merged_props.get(key) or ""
        return val.replace("\r", "").replace("\n", "").strip()

    arch_api_url = _normalize_url(get_secret("ARCH_API_URL"))
    keys = {
        "ARCH_API_URL": arch_api_url,
        "ARCH_CLIENT_KEY": get_secret("ARCH_CLIENT_KEY"),
        "TMDB_API_KEY": get_secret("TMDB_API_KEY"),
        "FANART_API_KEY": get_secret("FANART_API_KEY"),
        "OPENSUBTITLES_API_KEY": get_secret("OPENSUBTITLES_API_KEY"),
        "SENTRY_DSN": _normalize_sentry_dsn(get_secret("SENTRY_DSN")),
    }

    os.makedirs(os.path.dirname(out_py), exist_ok=True)
    with open(out_py, "w", encoding="utf-8") as fh:
        fh.write("# Auto-generated during Meson build from CI env or local.properties\n")
        for k, v in keys.items():
            fh.write(f"{k} = {v!r}\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
