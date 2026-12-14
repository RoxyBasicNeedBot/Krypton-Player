# storage.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

import json
import logging
import os
import threading
import uuid
from urllib.parse import urlparse

from gi.repository import GLib

from .utils import CONFIG_DIR

logger = logging.getLogger(__name__)
_DEVICE_ID_LOCK = threading.Lock()

AUTH_FILE = os.path.join(CONFIG_DIR, "auth.json")
CACHE_ROOT = os.path.join(
    GLib.get_user_cache_dir() or os.path.expanduser("~/.cache"),
    "krypton-player",
)
THUMB_CACHE_DIR = os.path.join(CACHE_ROOT, "thumbs")
IMAGE_CACHE_DIR = os.path.join(CACHE_ROOT, "images")
META_CACHE_FILE = os.path.join(CACHE_ROOT, "media_meta.json")

os.makedirs(CACHE_ROOT, exist_ok=True)
os.makedirs(THUMB_CACHE_DIR, exist_ok=True)
os.makedirs(IMAGE_CACHE_DIR, exist_ok=True)

_PLACEHOLDER_HOSTS = {
    "your-worker.domain.workers.dev",
    "your-backup.onrender.com",
    "example.com",
}


def clean_telegram_token(raw: str) -> str:
    """Normalize pasted Telegram linking tokens (matches Android cleanToken)."""
    t = (raw or "").strip()
    if "/start " in t:
        t = t.split("/start ", 1)[1].strip()
    if "/token " in t:
        t = t.split("/token ", 1)[1].strip()
    if "start=" in t:
        t = t.split("start=", 1)[1].split("&", 1)[0].split(" ", 1)[0].strip()
    if "token=" in t:
        t = t.split("token=", 1)[1].split("&", 1)[0].split(" ", 1)[0].strip()
    return t.replace('"', "").replace("'", "").strip()


def normalize_api_base_url(url: str) -> str:
    """Validate and normalize an API gateway base URL, returning '' if unset/invalid."""
    raw = (url or "").strip()
    if not raw:
        return ""
    if "://" not in raw:
        raw = f"https://{raw}"
    parsed = urlparse(raw)
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        return ""
    host = (parsed.hostname or "").lower()
    if host in _PLACEHOLDER_HOSTS or "streamlit.app" in host:
        return ""
    return raw if raw.endswith("/") else f"{raw}/"


def get_builtin_api_base_url() -> str:
    """Return build-time / environment backend URL (populated by CI or local.properties)."""
    env_url = os.environ.get("ARCH_API_URL") or os.environ.get("KRYPTON_API_BASE_URL") or ""
    if norm := normalize_api_base_url(env_url):
        return norm
    try:
        from . import build_config  # type: ignore[import-not-found]
        return normalize_api_base_url(getattr(build_config, "ARCH_API_URL", ""))
    except Exception:
        return ""


def resolve_api_base_url(configured_url: str = "") -> str:
    """Resolve user-overridden URL first, then build-time CI/local.properties backend URL."""
    return normalize_api_base_url(configured_url) or get_builtin_api_base_url()


def resolve_device_id() -> str:
    """Return a persistent random UUID stored under CONFIG_DIR/device_id (mode 0600)."""
    device_file = os.path.join(CONFIG_DIR, "device_id")
    with _DEVICE_ID_LOCK:
        try:
            if os.path.exists(device_file):
                with open(device_file, "r", encoding="utf-8") as fh:
                    existing = fh.read().strip()
                if existing:
                    return existing
        except OSError:
            logger.warning("Failed reading device_id file")

        new_id = str(uuid.uuid4())
        try:
            os.makedirs(CONFIG_DIR, exist_ok=True)
            tmp_path = f"{device_file}.{os.getpid()}.{threading.get_ident()}.tmp"
            fd = os.open(tmp_path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
            with os.fdopen(fd, "w", encoding="utf-8") as fh:
                fh.write(new_id)
            os.replace(tmp_path, device_file)
            try:
                os.chmod(device_file, 0o600)
            except OSError:
                pass
        except OSError:
            logger.warning("Failed persisting device_id file")
        return new_id


def _read_raw_auth_file() -> dict[str, str]:
    if not os.path.exists(AUTH_FILE):
        return {}
    try:
        with open(AUTH_FILE, "r", encoding="utf-8") as fh:
            parsed = json.load(fh)
        if isinstance(parsed, dict):
            return {str(k): str(v) for k, v in parsed.items() if v is not None}
    except Exception:
        logger.exception("Failed reading auth secrets")
    return {}


def load_auth_secrets(include_builtin: bool = True) -> dict[str, str]:
    """Read local user auth/API secrets with 0600 permissions, plus optional env/build-time defaults."""
    data = _read_raw_auth_file()
    if not include_builtin:
        return data

    try:
        from . import build_config  # type: ignore[import-not-found]
    except Exception:
        build_config = None  # type: ignore[assignment]

    fallbacks = {
        "api_client_key": ("KRYPTON_API_CLIENT_KEY", "ARCH_CLIENT_KEY"),
        "tmdb_api_key": ("TMDB_API_KEY",),
        "fanart_api_key": ("FANART_API_KEY",),
        "opensubtitles_api_key": ("OPENSUBTITLES_API_KEY",),
    }
    for key, names in fallbacks.items():
        if data.get(key):
            continue
        for env_name in names:
            val = (os.environ.get(env_name) or "").strip()
            if val:
                data[key] = val
                break
        if not data.get(key) and build_config is not None:
            for attr in names:
                val = str(getattr(build_config, attr, "") or "").strip()
                if val:
                    data[key] = val
                    break

    return data


def save_auth_secrets(updates: dict[str, str]) -> dict[str, str]:
    """Merge and save user secrets into auth.json with owner-only permissions."""
    current = _read_raw_auth_file()
    for k, v in updates.items():
        clean_val = (v or "").strip()
        if clean_val:
            current[k] = clean_val
        else:
            current.pop(k, None)

    os.makedirs(CONFIG_DIR, exist_ok=True)
    tmp_path = f"{AUTH_FILE}.tmp"
    fd = os.open(tmp_path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as fh:
        json.dump(current, fh, indent=2)
    os.replace(tmp_path, AUTH_FILE)
    try:
        os.chmod(AUTH_FILE, 0o600)
    except OSError:
        pass
    return load_auth_secrets()


def clear_telegram_token() -> None:
    """Clear stored Telegram linking token on disconnect."""
    save_auth_secrets({"telegram_token": ""})
