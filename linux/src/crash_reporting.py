# crash_reporting.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

"""Sentry crash reporting, native faulthandler capture, and PII scrubbing."""

import faulthandler
import logging
import logging.handlers
import os
import re
import threading
from collections import deque
from typing import Any, Callable
from urllib.parse import urlparse

logger = logging.getLogger(__name__)

_PLACEHOLDER_HOSTS = (
    "your-worker.domain.workers.dev",
    "your-backup.onrender.com",
    "your-sentry",
    "example.com",
)
_FAULT_LOG_NAME = "native_fault.log"
_APP_LOG_NAME = "krypton.log"
_MAX_FAULT_CHARS = 8192
_MAX_RING_LINES = 500

_RE_TELEGRAM_BOT_TOKEN = re.compile(r"\b\d{8,10}:[A-Za-z0-9_-]{35}\b")
_RE_BEARER = re.compile(r"(?i)\b(authorization\s*[:=]\s*bearer|bearer)\s+([^\s&\"',;}\n]+)")
_RE_SECRET_KV = re.compile(
    r"(?i)\b(token|tg_token|api[_-]?key|api[_-]?hash|client[_-]?key|x-arch-client-key|x-client-key|authorization|secret|password)['\"]?\s*([:=])\s*['\"]?(?!bearer\b)([^\s&\"',;}\n]+)"
)
_RE_HOME_USER = re.compile(r"/home/([^/\s'\"`]+)/")

try:
    import sentry_sdk  # type: ignore[import-not-found]
    from sentry_sdk.integrations.excepthook import ExcepthookIntegration  # type: ignore[import-not-found]
    from sentry_sdk.integrations.logging import LoggingIntegration  # type: ignore[import-not-found]
except ImportError:
    sentry_sdk = None
    ExcepthookIntegration = None
    LoggingIntegration = None

_fault_file_handle: Any = None
_enabled_check: Callable[[], bool] | None = None
_initialized = False
_log_lock = threading.Lock()
_ring_handler: logging.Handler | None = None
_file_handler: logging.Handler | None = None
_active_log_path: str = ""


def normalize_sentry_dsn(raw: str) -> str:
    """Validate and normalize a Sentry DSN, returning '' if empty or placeholder."""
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
    if any(b in host for b in _PLACEHOLDER_HOSTS):
        return ""
    return val


def resolve_sentry_dsn() -> str:
    """Resolve runtime override DSN first, then CI-baked build_config.SENTRY_DSN."""
    env_dsn = os.environ.get("KRYPTON_SENTRY_DSN") or os.environ.get("SENTRY_DSN") or ""
    if norm := normalize_sentry_dsn(env_dsn):
        return norm
    try:
        from . import build_config  # type: ignore[import-not-found]

        return normalize_sentry_dsn(getattr(build_config, "SENTRY_DSN", ""))
    except Exception:
        return ""


def detect_packaging_runtime() -> str:
    """Return runtime packaging channel ('snap', 'flatpak', or 'linux')."""
    if os.environ.get("SNAP"):
        snap_name = (os.environ.get("SNAP_NAME") or "").strip().lower()
        # Only report 'snap' when actually inside Krypton's own snap (not an IDE/editor snap host)
        if not snap_name or "krypton" in snap_name:
            return "snap"
    if os.environ.get("container") == "flatpak" or os.path.exists("/.flatpak-info"):
        return "flatpak"
    return "linux"


def _resolve_crash_dir(state_dir: str | None = None) -> str:
    """Resolve writable directory for native faulthandler crash dumps."""
    if state_dir:
        return os.path.join(state_dir, "crashes")
    base = os.environ.get("XDG_STATE_HOME") or ""
    if not base:
        try:
            from gi.repository import GLib  # type: ignore[import-not-found]

            base = GLib.get_user_state_dir() or ""
        except Exception:
            base = ""
    if not base:
        base = os.environ.get("SNAP_USER_DATA") or os.path.expanduser("~/.local/state")
    return os.path.join(base, "krypton-player", "crashes")


def scrub_sensitive_text(text: str) -> str:
    """Redact API keys, tokens, URL credentials, and home usernames from text."""
    if not text:
        return text
    cleaned = _RE_TELEGRAM_BOT_TOKEN.sub("[REDACTED_BOT_TOKEN]", text)
    cleaned = _RE_BEARER.sub(r"\1 [REDACTED]", cleaned)
    cleaned = _RE_SECRET_KV.sub(r"\1\2[REDACTED]", cleaned)
    cleaned = _RE_HOME_USER.sub("/home/[user]/", cleaned)
    return cleaned


class _ScrubbingFormatter(logging.Formatter):
    def format(self, record: logging.LogRecord) -> str:
        return scrub_sensitive_text(super().format(record))


class _WrappedScrubbingFormatter(logging.Formatter):
    def __init__(self, inner: logging.Formatter) -> None:
        super().__init__()
        self._inner = inner

    def format(self, record: logging.LogRecord) -> str:
        return scrub_sensitive_text(self._inner.format(record))


class _RingBufferHandler(logging.Handler):
    def __init__(self, maxlen: int = _MAX_RING_LINES) -> None:
        super().__init__(level=logging.INFO)
        self._buf: deque[str] = deque(maxlen=maxlen)
        self._buf_lock = threading.Lock()

    def emit(self, record: logging.LogRecord) -> None:
        try:
            line = self.format(record)
            with self._buf_lock:
                self._buf.append(line)
        except Exception:
            pass

    def lines(self, max_lines: int = 400) -> list[str]:
        with self._buf_lock:
            items = list(self._buf)
        if max_lines > 0 and len(items) > max_lines:
            return items[-max_lines:]
        return items

    def clear(self) -> None:
        with self._buf_lock:
            self._buf.clear()


def get_app_log_path(state_dir: str | None = None) -> str:
    """Return persistent rotating log file path inside Krypton's state directory."""
    state_root = os.path.dirname(_resolve_crash_dir(state_dir))
    return os.path.join(state_root, _APP_LOG_NAME)


def configure_app_logging(
    state_dir: str | None = None,
    level: int = logging.INFO,
) -> str:
    """Enable redacted INFO-level ring buffer and rotating file logging."""
    global _ring_handler, _file_handler, _active_log_path
    log_path = get_app_log_path(state_dir)
    os.makedirs(os.path.dirname(log_path), exist_ok=True)
    formatter = _ScrubbingFormatter(
        "%(asctime)s %(levelname)s [%(name)s:%(lineno)d] %(message)s",
        "%H:%M:%S",
    )

    with _log_lock:
        root = logging.getLogger()
        if root.level == logging.NOTSET or root.level > level:
            root.setLevel(level)
        for existing_h in root.handlers:
            if not isinstance(
                existing_h.formatter, (_ScrubbingFormatter, _WrappedScrubbingFormatter)
            ):
                base_fmt = existing_h.formatter or formatter
                existing_h.setFormatter(_WrappedScrubbingFormatter(base_fmt))

        if _ring_handler is None:
            rh = _RingBufferHandler()
            rh.setFormatter(formatter)
            root.addHandler(rh)
            _ring_handler = rh

        if _file_handler is None or _active_log_path != log_path:
            if _file_handler is not None:
                root.removeHandler(_file_handler)
                try:
                    _file_handler.close()
                except Exception:
                    pass
                _file_handler = None
            try:
                fh = logging.handlers.RotatingFileHandler(
                    log_path,
                    maxBytes=1_048_576,
                    backupCount=2,
                    encoding="utf-8",
                )
                fh.setLevel(level)
                fh.setFormatter(formatter)
                root.addHandler(fh)
                _file_handler = fh
                _active_log_path = log_path
            except OSError as exc:
                logger.warning("Could not open log file %s: %s", log_path, exc)

    return log_path


def get_recent_logs(max_lines: int = 400, state_dir: str | None = None) -> str:
    """Return scrubbed recent application & API logs from memory or rotating file."""
    with _log_lock:
        rh = _ring_handler
    if isinstance(rh, _RingBufferHandler):
        mem_lines = rh.lines(max_lines)
        if mem_lines:
            return "\n".join(mem_lines)

    log_path = get_app_log_path(state_dir)
    if not os.path.isfile(log_path):
        return ""
    try:
        with open(log_path, "r", encoding="utf-8", errors="replace") as fh:
            lines = fh.read().splitlines()
        if max_lines > 0 and len(lines) > max_lines:
            lines = lines[-max_lines:]
        return scrub_sensitive_text("\n".join(lines))
    except OSError:
        return ""


def clear_recent_logs(state_dir: str | None = None) -> None:
    """Clear in-memory diagnostic log buffer and truncate rotating log file."""
    with _log_lock:
        rh = _ring_handler
        fh = _file_handler
    if isinstance(rh, _RingBufferHandler):
        rh.clear()
    log_path = get_app_log_path(state_dir)
    try:
        if fh is not None:
            fh.acquire()
            try:
                if os.path.exists(log_path):
                    with open(log_path, "w", encoding="utf-8"):
                        pass
            finally:
                fh.release()
        elif os.path.exists(log_path):
            with open(log_path, "w", encoding="utf-8"):
                pass
    except OSError:
        pass


def _scrub_value(value: Any) -> Any:
    """Recursively sanitize strings inside Sentry event or breadcrumb dicts."""
    if isinstance(value, str):
        return scrub_sensitive_text(value)
    if isinstance(value, list):
        return [_scrub_value(item) for item in value]
    if isinstance(value, tuple):
        return tuple(_scrub_value(item) for item in value)
    if isinstance(value, dict):
        return {k: _scrub_value(v) for k, v in value.items()}
    return value


def _is_reporting_enabled() -> bool:
    if _enabled_check is None:
        return True
    try:
        return bool(_enabled_check())
    except Exception:
        return True


def _before_send(event: dict[str, Any], _hint: dict[str, Any]) -> dict[str, Any] | None:
    if not _is_reporting_enabled():
        return None
    return _scrub_value(event)


def _before_breadcrumb(crumb: dict[str, Any], _hint: dict[str, Any]) -> dict[str, Any] | None:
    if not _is_reporting_enabled():
        return None
    return _scrub_value(crumb)


def _before_send_log(log_record: dict[str, Any], _hint: dict[str, Any]) -> dict[str, Any] | None:
    if not _is_reporting_enabled():
        return None
    return _scrub_value(log_record)


def _resolve_environment_and_rates() -> tuple[str, float]:
    """Select environment name and tracing/profiling sample rate (1.0 dev, 0.1 prod)."""
    runtime = detect_packaging_runtime()
    env_override = (os.environ.get("SENTRY_ENVIRONMENT") or os.environ.get("KRYPTON_ENV") or "").strip().lower()
    if env_override:
        environment = env_override
    elif runtime in ("snap", "flatpak") or os.environ.get("KRYPTON_PRODUCTION") == "1":
        environment = runtime if runtime != "linux" else "production"
    else:
        environment = "development"
    sample_rate = 1.0 if environment == "development" else 0.1
    return environment, sample_rate


def _supported_sdk_options(sdk: Any) -> set[str] | None:
    consts = getattr(sdk, "consts", None)
    opts = getattr(consts, "DEFAULT_OPTIONS", None)
    return set(opts.keys()) if isinstance(opts, dict) else None


def _pop_previous_native_fault(fault_path: str) -> str:
    """Read and clear any non-empty fault traceback left by a crashed prior run."""
    if not os.path.isfile(fault_path):
        return ""
    try:
        with open(fault_path, "r", encoding="utf-8", errors="replace") as fh:
            content = fh.read().strip()
    except OSError:
        return ""
    if len(content) < 20:
        return ""
    try:
        with open(fault_path, "w", encoding="utf-8"):
            pass
    except OSError:
        pass
    if len(content) > _MAX_FAULT_CHARS:
        content = content[-_MAX_FAULT_CHARS:]
    return scrub_sensitive_text(content)


def _enable_native_faulthandler(state_dir: str | None) -> str:
    """Enable Python faulthandler on a persistent file; return prior fault tail."""
    global _fault_file_handle
    crash_dir = _resolve_crash_dir(state_dir)
    os.makedirs(crash_dir, exist_ok=True)
    fault_path = os.path.join(crash_dir, _FAULT_LOG_NAME)
    previous_fault = _pop_previous_native_fault(fault_path)
    try:
        if _fault_file_handle is not None:
            try:
                faulthandler.disable()
                _fault_file_handle.close()
            except Exception:
                pass
        _fault_file_handle = open(fault_path, "w", encoding="utf-8", buffering=1)
        faulthandler.enable(file=_fault_file_handle, all_threads=True)
    except Exception as exc:
        logger.debug("Could not enable file faulthandler: %s", exc)
    return previous_fault


def _apply_runtime_tags(sdk: Any) -> None:
    tags = {
        "runtime.packaging": detect_packaging_runtime(),
        "runtime.snap_revision": os.environ.get("SNAP_REVISION", ""),
        "runtime.session_type": os.environ.get("XDG_SESSION_TYPE", ""),
        "runtime.desktop": os.environ.get("XDG_CURRENT_DESKTOP", ""),
        "runtime.gsk_renderer": os.environ.get("GSK_RENDERER", ""),
    }
    for key, val in tags.items():
        if val:
            sdk.set_tag(key, val)


def init_crash_reporting(
    version: str,
    *,
    is_enabled_fn: Callable[[], bool] | None = None,
    state_dir: str | None = None,
) -> bool:
    """Initialize native fault logging and Sentry SDK when DSN & SDK are available."""
    global _enabled_check, _initialized
    _enabled_check = is_enabled_fn

    configure_app_logging(state_dir)
    previous_fault = _enable_native_faulthandler(state_dir)
    if not _is_reporting_enabled():
        return False

    dsn = resolve_sentry_dsn()
    if not dsn or sentry_sdk is None:
        return False

    integrations = []
    if ExcepthookIntegration is not None:
        integrations.append(ExcepthookIntegration(always_run=True))
    if LoggingIntegration is not None:
        integrations.append(LoggingIntegration(level=logging.INFO, event_level=logging.ERROR))

    environment, sample_rate = _resolve_environment_and_rates()
    supported_opts = _supported_sdk_options(sentry_sdk)
    init_kwargs: dict[str, Any] = {
        "dsn": dsn,
        "release": f"krypton-player@{version}",
        "environment": environment,
        "attach_stacktrace": True,
        "traces_sample_rate": sample_rate,
        "integrations": integrations,
        "before_send": _before_send,
        "before_breadcrumb": _before_breadcrumb,
    }
    if supported_opts is None or "in_app_include" in supported_opts:
        init_kwargs["in_app_include"] = ["krypton_player"]
    if supported_opts is None or "send_default_pii" in supported_opts:
        init_kwargs["send_default_pii"] = False
    if supported_opts is not None and "data_collection" in supported_opts:
        init_kwargs["data_collection"] = {"user_info": False}
    if supported_opts is None or "profile_session_sample_rate" in supported_opts:
        init_kwargs["profile_session_sample_rate"] = sample_rate
    if supported_opts is None or "profile_lifecycle" in supported_opts:
        init_kwargs["profile_lifecycle"] = "trace"
    if supported_opts is not None and "before_send_log" in supported_opts:
        init_kwargs["before_send_log"] = _before_send_log
    if supported_opts is not None:
        init_kwargs = {k: v for k, v in init_kwargs.items() if k in supported_opts}

    sentry_sdk.init(**init_kwargs)
    _apply_runtime_tags(sentry_sdk)
    _initialized = True

    if previous_fault:
        first_line = previous_fault.splitlines()[0][:120]
        with sentry_sdk.new_scope() as scope:
            scope.set_level("fatal")
            scope.set_extra("native_fault_traceback", previous_fault)
            scope.fingerprint = ["native-fault", first_line]
            sentry_sdk.capture_message("Native crash detected in previous session", level="fatal")

    return True


def add_crash_breadcrumb(
    category: str,
    message: str,
    level: str = "info",
    data: dict[str, Any] | None = None,
) -> None:
    """Record a scrubbed Sentry breadcrumb when Sentry reporting is active."""
    if not _initialized or sentry_sdk is None or not _is_reporting_enabled():
        return
    sentry_sdk.add_breadcrumb(
        category=category,
        message=scrub_sensitive_text(message),
        level=level,
        data=_scrub_value(data or {}),
    )


def capture_exception(exc: BaseException) -> None:
    """Manually capture an exception to Sentry when active and opted in."""
    if not _initialized or sentry_sdk is None or not _is_reporting_enabled():
        return
    sentry_sdk.capture_exception(exc)


def flush_crash_reporting(timeout: float = 2.0) -> None:
    """Flush pending Sentry events and disable faulthandler cleanly on app exit."""
    global _fault_file_handle
    if _initialized and sentry_sdk is not None:
        try:
            sentry_sdk.flush(timeout=timeout)
        except Exception:
            pass
    if _fault_file_handle is not None:
        try:
            faulthandler.disable()
            _fault_file_handle.close()
        except Exception:
            pass
        _fault_file_handle = None
