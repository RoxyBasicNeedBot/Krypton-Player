# telegram_mtproto.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

"""Local 127.0.0.1 HTTP Byte-Range proxy streaming Telegram media via MTProto 2.0.

Mirrors the Android APK's native MTProto proxy design so files larger than
Telegram Bot HTTP API's 20 MB limit stream and seek cleanly in libmpv without
loading backend relay servers.
"""

from __future__ import annotations

import asyncio
import base64
import hashlib
import http.server
import inspect
import logging
import mimetypes
import os
import queue
import re
import socketserver
import struct
import threading
import urllib.error
import urllib.parse
import urllib.request
import uuid
from dataclasses import dataclass, field
from typing import Any

from .storage import CACHE_ROOT

logger = logging.getLogger(__name__)

_SENTINEL = object()
_CHUNK_REQUEST_SIZE = 512 * 1024  # 512 KiB aligned for Telegram MTProto upload.getFile
_MTPROTO_ALIGN = 4096
# TDLib FileType enum members backed by Telegram Document locations.
_DOCUMENT_FILE_TYPES = frozenset({3, 4, 5, 8, 9, 10, 13, 17})

try:
    from telethon import TelegramClient  # type: ignore[import-not-found]
    from telethon import utils as tl_utils  # type: ignore[import-not-found]
    from telethon.tl import (  # type: ignore[import-not-found]
        functions as tl_functions,
        types as tl_types,
    )
except ImportError:
    TelegramClient = None  # type: ignore[assignment]
    tl_utils = None  # type: ignore[assignment]
    tl_functions = None  # type: ignore[assignment]
    tl_types = None  # type: ignore[assignment]


def is_available() -> bool:
    """Return True if pure-Python Telethon MTProto client is installed."""
    return TelegramClient is not None


def _default_user_agent() -> str:
    try:
        from .api_client import _user_agent

        return _user_agent()
    except Exception:
        return "KryptonPlayer/1.0 (Linux; Gtk4)"


def _redact_url(url: str) -> str:
    """Strip query parameters and credentials from URL before logging."""
    try:
        parsed = urllib.parse.urlsplit(url)
        host = parsed.hostname or ""
        port = f":{parsed.port}" if parsed.port else ""
        if parsed.scheme and host:
            return f"{parsed.scheme}://{host}{port}{parsed.path}"
        return parsed.path or url
    except Exception:
        return "<url>"


def _rle_decode(data: bytes) -> bytes:
    """Expand Bot API zero-byte run-length encoding (\\x00<count>)."""
    out = bytearray()
    i = 0
    total = len(data)
    while i < total:
        byte = data[i]
        if byte == 0:
            if i + 1 >= total:
                raise ValueError("Truncated RLE zero run")
            out.extend(b"\x00" * data[i + 1])
            i += 2
        else:
            out.append(byte)
            i += 1
    return bytes(out)


def _unpack_bot_file_id_v4(
    file_id: str,
) -> tuple[int, int, int, int, bytes] | None:
    """Decode a Bot API v4 document/video file_id into (type, dc_id, id, access_hash, file_ref)."""
    clean_id = (file_id or "").strip()
    if not clean_id:
        return None
    try:
        padded = clean_id + "=" * (-len(clean_id) % 4)
        compressed = base64.urlsafe_b64decode(padded.encode("ascii"))
        raw = _rle_decode(compressed)
    except Exception:
        return None

    if len(raw) < 26 or raw[-1] != 4:
        return None

    type_id, dc_id = struct.unpack_from("<ii", raw, 0)
    if dc_id <= 0 or dc_id > 100:
        return None

    has_web = bool(type_id & (1 << 24))
    has_ref = bool(type_id & (1 << 25))
    clean_type = type_id & 0x00FFFFFF
    if has_web or clean_type not in _DOCUMENT_FILE_TYPES:
        return None

    pos = 8
    file_ref = b""
    if has_ref:
        if pos >= len(raw):
            return None
        first = raw[pos]
        if first < 254:
            hdr = 1
            ref_len = first
        elif first == 254:
            if pos + 4 > len(raw):
                return None
            hdr = 4
            ref_len = int.from_bytes(raw[pos + 1 : pos + 4], "little")
        else:
            return None
        end = pos + hdr + ref_len
        if end > len(raw) - 18:
            return None
        file_ref = raw[pos + hdr : end]
        pad = (4 - ((hdr + ref_len) % 4)) % 4
        pos = end + pad

    if pos + 16 > len(raw) - 2:
        return None
    doc_id, access_hash = struct.unpack_from("<qq", raw, pos)
    return clean_type, dc_id, doc_id, access_hash, file_ref


def _decode_bot_file_id(file_id: str) -> tuple[Any, int | None] | None:
    """Resolve Bot API v4 or legacy file_id into (InputLocation, optional dc_id)."""
    unpacked = _unpack_bot_file_id_v4(file_id)
    if unpacked is not None and tl_types is not None and hasattr(tl_types, "InputDocumentFileLocation"):
        _ftype, dc_id, doc_id, access_hash, file_ref = unpacked
        return (
            tl_types.InputDocumentFileLocation(
                id=doc_id,
                access_hash=access_hash,
                file_reference=file_ref,
                thumb_size="",
            ),
            dc_id,
        )
    if tl_utils is not None and hasattr(tl_utils, "resolve_bot_file_id"):
        try:
            legacy = tl_utils.resolve_bot_file_id(file_id)
            if legacy is not None:
                return legacy, None
        except Exception:
            pass
    return None


def parse_range_header(range_header: str | None, total_size: int) -> tuple[int, int] | None:
    """Parse RFC 7233 single byte range header into inclusive (start, end) offsets."""
    if not range_header or total_size <= 0:
        return None
    raw = range_header.strip()
    if not raw.lower().startswith("bytes="):
        return None
    spec = raw[6:].split(",", 1)[0].strip()
    if "-" not in spec:
        return None
    left, right = spec.split("-", 1)
    left, right = left.strip(), right.strip()

    try:
        if not left and right:
            suffix_len = int(right)
            if suffix_len <= 0:
                return None
            start = max(0, total_size - suffix_len)
            end = total_size - 1
            return start, end
        if left and not right:
            start = int(left)
            if start < 0 or start >= total_size:
                return None
            return start, total_size - 1
        if left and right:
            start = int(left)
            end = int(right)
            if start < 0 or start >= total_size or end < start:
                return None
            return start, min(end, total_size - 1)
    except ValueError:
        return None
    return None


@dataclass
class _RegisteredMedia:
    entry_id: str
    file_id: str
    title: str
    chat_id: int
    message_id: int
    channel_username: str
    file_size: int
    mime_type: str
    fallback_url: str
    headers: dict[str, str] = field(default_factory=dict)
    resolved_media: Any = None
    resolved_size: int = 0
    resolved_mime: str = ""
    resolved_dc_id: int | None = None
    file_id_failed: bool = False
    resolve_lock: threading.Lock = field(default_factory=threading.Lock)


class _ThreadingHttpServer(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


class TelegramMtprotoProxy:
    """Thread-safe 127.0.0.1 HTTP Range bridge backed by Telegram MTProto."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._creds: tuple[str, int, str] | None = None
        self._loop: asyncio.AbstractEventLoop | None = None
        self._loop_thread: threading.Thread | None = None
        self._client: Any = None
        self._server: _ThreadingHttpServer | None = None
        self._port: int = 0
        self._entries_by_id: dict[str, _RegisteredMedia] = {}
        self._id_by_key: dict[str, str] = {}

    def has_credentials(self) -> bool:
        with self._lock:
            return self._creds is not None

    def configure(self, bot_token: str, api_id: int, api_hash: str) -> None:
        clean_tok = (bot_token or "").strip()
        clean_hash = (api_hash or "").strip()
        clean_id = int(api_id or 0)
        if not clean_tok or clean_id <= 0 or not clean_hash:
            return
        new_creds = (clean_tok, clean_id, clean_hash)
        with self._lock:
            if self._creds == new_creds:
                return
            self._creds = new_creds
            old_client = self._client
            self._client = None
        if old_client is not None and self._loop is not None:
            self._submit_coro(old_client.disconnect())

    def reset(self) -> None:
        with self._lock:
            self._creds = None
            old_client = self._client
            self._client = None
            self._entries_by_id.clear()
            self._id_by_key.clear()
        if old_client is not None and self._loop is not None:
            try:
                self._submit_coro(old_client.disconnect()).result(timeout=2.0)
            except Exception:
                pass

    def _ensure_loop(self) -> asyncio.AbstractEventLoop:
        with self._lock:
            if self._loop is not None and self._loop.is_running():
                return self._loop
            ready = threading.Event()

            def _runner() -> None:
                loop = asyncio.new_event_loop()
                asyncio.set_event_loop(loop)
                self._loop = loop
                ready.set()
                loop.run_forever()

            self._loop_thread = threading.Thread(
                target=_runner, daemon=True, name="krypton-tg-mtproto"
            )
            self._loop_thread.start()
        ready.wait(timeout=5.0)
        assert self._loop is not None
        return self._loop

    def _submit_coro(self, coro: Any):
        loop = self._ensure_loop()
        return asyncio.run_coroutine_threadsafe(coro, loop)

    def _ensure_server(self) -> int:
        with self._lock:
            if self._server is not None and self._port > 0:
                return self._port
            proxy = self

            class _Handler(http.server.BaseHTTPRequestHandler):
                protocol_version = "HTTP/1.1"

                def log_message(self, format: str, *args: Any) -> None:
                    return

                def do_HEAD(self) -> None:
                    proxy._handle_request(self, send_body=False)

                def do_GET(self) -> None:
                    proxy._handle_request(self, send_body=True)

            srv = _ThreadingHttpServer(("127.0.0.1", 0), _Handler)
            self._server = srv
            self._port = int(srv.server_address[1])
            threading.Thread(
                target=srv.serve_forever, daemon=True, name="krypton-tg-proxy"
            ).start()
            return self._port

    def register_video(
        self,
        video: Any,
        headers: dict[str, str] | None = None,
    ) -> str:
        """Return local loopback proxy URL when MTProto can handle `video`."""
        port = self._ensure_server()
        key = "|".join(
            [
                str(getattr(video, "file_id", "")),
                str(getattr(video, "chat_id", 0)),
                str(getattr(video, "message_id", 0)),
                str(getattr(video, "channel_username", "")),
            ]
        )
        raw_title = str(getattr(video, "title", "video.mp4") or "video.mp4")
        safe_name = re.sub(r"[^A-Za-z0-9._-]+", "_", raw_title).strip("_") or "stream.mp4"

        with self._lock:
            existing_id = self._id_by_key.get(key)
            if existing_id and existing_id in self._entries_by_id:
                return f"http://127.0.0.1:{port}/tg/{existing_id}/{urllib.parse.quote(safe_name)}"
            entry_id = uuid.uuid4().hex[:16]
            entry = _RegisteredMedia(
                entry_id=entry_id,
                file_id=str(getattr(video, "file_id", "")),
                title=raw_title,
                chat_id=int(getattr(video, "chat_id", 0) or 0),
                message_id=int(getattr(video, "message_id", 0) or 0),
                channel_username=str(getattr(video, "channel_username", "") or ""),
                file_size=int(getattr(video, "file_size", 0) or 0),
                mime_type=str(getattr(video, "mime_type", "") or ""),
                fallback_url=str(getattr(video, "stream_url", "") or ""),
                headers=dict(headers or {}),
            )
            self._entries_by_id[entry_id] = entry
            self._id_by_key[key] = entry_id

        return f"http://127.0.0.1:{port}/tg/{entry_id}/{urllib.parse.quote(safe_name)}"

    def resolve_stream_url(
        self,
        video: Any,
        headers: dict[str, str] | None = None,
    ) -> str:
        """Return local MTProto proxy URL when configured and resolvable, else fallback HTTP URL."""
        file_id = str(getattr(video, "file_id", "") or "").strip()
        has_msg = int(getattr(video, "message_id", 0) or 0) > 0 and (
            int(getattr(video, "chat_id", 0) or 0) != 0
            or bool(str(getattr(video, "channel_username", "") or "").strip())
        )
        has_v4_file_id = _unpack_bot_file_id_v4(file_id) is not None
        if is_available() and self.has_credentials() and (has_msg or has_v4_file_id):
            return self.register_video(video, headers=headers)
        return str(getattr(video, "stream_url", "") or "")

    async def _get_connected_client(self) -> Any:
        with self._lock:
            creds = self._creds
            client = self._client
        if creds is None or TelegramClient is None:
            raise RuntimeError("MTProto credentials or Telethon unavailable")
        if client is not None and client.is_connected():
            return client

        bot_token, api_id, api_hash = creds
        sess_dir = os.path.join(CACHE_ROOT, "tg_mtproto")
        os.makedirs(sess_dir, mode=0o700, exist_ok=True)
        digest = hashlib.sha256(f"{api_id}:{bot_token}".encode("utf-8")).hexdigest()[:16]
        sess_path = os.path.join(sess_dir, f"bot_{digest}.session")

        new_client = TelegramClient(sess_path, api_id, api_hash)
        await new_client.start(bot_token=bot_token)
        try:
            if os.path.exists(sess_path):
                os.chmod(sess_path, 0o600)
        except OSError:
            pass
        with self._lock:
            self._client = new_client
        return new_client

    async def _resolve_entry_media(
        self, entry: _RegisteredMedia, force_refresh: bool = False
    ) -> tuple[Any, int, str, int | None]:
        guessed, _enc = mimetypes.guess_type(entry.title)
        default_mime = str(entry.mime_type or guessed or "video/mp4")

        decoded = _decode_bot_file_id(entry.file_id)
        if not force_refresh and not entry.file_id_failed and decoded is not None and entry.file_size > 0:
            media_loc, dc_id = decoded
            logger.info(
                "MTProto resolved entry=%s via Bot v4 file_id (dc=%s, size=%d, title=%r)",
                entry.entry_id,
                dc_id,
                entry.file_size,
                entry.title,
            )
            return media_loc, int(entry.file_size), default_mime, dc_id

        client = await self._get_connected_client()
        targets: list[Any] = []
        if entry.channel_username:
            targets.append(entry.channel_username.lstrip("@"))
        if entry.chat_id:
            targets.append(int(entry.chat_id))

        msg = None
        for target in targets:
            try:
                candidate = await client.get_messages(target, ids=int(entry.message_id))
                if candidate is not None and getattr(candidate, "media", None) is not None:
                    msg = candidate
                    break
            except Exception as exc:
                logger.info("MTProto lookup for target=%s msg=%s skipped: %s", target, entry.message_id, exc)

        if (
            (msg is None or getattr(msg, "media", None) is None)
            and int(entry.message_id) > 0
            and tl_functions is not None
            and tl_types is not None
        ):
            try:
                res = await client(
                    tl_functions.messages.GetMessagesRequest(
                        id=[tl_types.InputMessageID(id=int(entry.message_id))]
                    )
                )
                for candidate in getattr(res, "messages", []) or []:
                    if candidate is not None and getattr(candidate, "media", None) is not None:
                        msg = candidate
                        break
            except Exception as exc:
                logger.info(
                    "MTProto GetMessagesRequest msg=%s failed: %s", entry.message_id, exc
                )

        if msg is None or getattr(msg, "media", None) is None:
            if decoded is not None and entry.file_size > 0:
                media_loc, dc_id = decoded
                logger.info(
                    "MTProto fell back to decoded file_id for entry=%s (dc=%s)",
                    entry.entry_id,
                    dc_id,
                )
                return media_loc, int(entry.file_size), default_mime, dc_id
            raise FileNotFoundError(
                f"Telegram message {entry.message_id} not accessible via MTProto"
            )

        media = getattr(msg, "document", None) or getattr(msg, "photo", None) or msg.media
        file_obj = getattr(msg, "file", None)
        size = int(getattr(media, "size", 0) or getattr(file_obj, "size", 0) or entry.file_size or 0)
        mime = (
            getattr(media, "mime_type", None)
            or getattr(file_obj, "mime_type", None)
            or default_mime
        )
        logger.info(
            "MTProto resolved entry=%s via message msg=%d (size=%d, mime=%s)",
            entry.entry_id,
            entry.message_id,
            size,
            mime,
        )
        return media, size, str(mime), None

    def _ensure_resolved(self, entry: _RegisteredMedia) -> tuple[Any, int, str, int | None]:
        with entry.resolve_lock:
            if entry.resolved_media is not None:
                return (
                    entry.resolved_media,
                    entry.resolved_size,
                    entry.resolved_mime,
                    entry.resolved_dc_id,
                )
            fut = self._submit_coro(self._resolve_entry_media(entry))
            media, size, mime, dc_id = fut.result(timeout=35.0)
            entry.resolved_media = media
            entry.resolved_size = size
            entry.resolved_mime = mime
            entry.resolved_dc_id = dc_id
            return media, size, mime, dc_id

    def _handle_request(self, handler: http.server.BaseHTTPRequestHandler, send_body: bool) -> None:
        parts = [p for p in urllib.parse.urlparse(handler.path).path.split("/") if p]
        if len(parts) < 2 or parts[0] != "tg":
            handler.send_error(404, "Not found")
            return
        entry_id = parts[1]
        with self._lock:
            entry = self._entries_by_id.get(entry_id)
        if entry is None:
            handler.send_error(404, "Unknown stream")
            return

        has_v4_file_id = _unpack_bot_file_id_v4(entry.file_id) is not None
        if not is_available() or not self.has_credentials() or (not entry.message_id and not has_v4_file_id):
            logger.info(
                "MTProto proxy serving entry=%s via HTTP fallback (telethon=%s creds=%s msg=%s)",
                entry.entry_id,
                is_available(),
                self.has_credentials(),
                entry.message_id,
            )
            self._serve_http_fallback(handler, entry, send_body)
            return

        try:
            media, total_size, mime_type, dc_id = self._ensure_resolved(entry)
        except Exception as exc:
            logger.warning("MTProto stream resolution failed (%s); trying HTTP fallback", exc)
            if entry.fallback_url:
                self._serve_http_fallback(handler, entry, send_body)
            else:
                handler.send_error(502, "MTProto resolution failed")
            return

        range_hdr = handler.headers.get("Range")
        byte_range = parse_range_header(range_hdr, total_size)
        if range_hdr and byte_range is None and total_size > 0:
            handler.send_response(416)
            handler.send_header("Content-Range", f"bytes */{total_size}")
            handler.send_header("Content-Length", "0")
            handler.end_headers()
            return

        if byte_range is not None:
            start, end = byte_range
            status = 206
            content_len = end - start + 1
        else:
            start = 0
            end = max(0, total_size - 1)
            status = 200
            content_len = total_size

        handler.send_response(status)
        handler.send_header("Content-Type", mime_type or "video/mp4")
        handler.send_header("Accept-Ranges", "bytes")
        if content_len > 0:
            handler.send_header("Content-Length", str(content_len))
        if status == 206 and total_size > 0:
            handler.send_header("Content-Range", f"bytes {start}-{end}/{total_size}")
        handler.send_header("Connection", "close")
        handler.end_headers()

        if not send_body:
            return

        self._stream_mtproto_range(
            handler,
            entry,
            media,
            dc_id,
            total_size,
            start,
            content_len if content_len > 0 else None,
        )

    def _stream_mtproto_range(
        self,
        handler: http.server.BaseHTTPRequestHandler,
        entry: _RegisteredMedia,
        media: Any,
        dc_id: int | None,
        total_size: int,
        start: int,
        remaining: int | None,
    ) -> None:
        chunk_q: queue.Queue[Any] = queue.Queue(maxsize=12)
        cancel_ev = threading.Event()

        aligned_start = start - (start % _MTPROTO_ALIGN)
        leading_skip = start - aligned_start

        async def _pump() -> None:
            skip_left = leading_skip
            bytes_left = remaining
            try:
                client = await self._get_connected_client()
                dl_kwargs: dict[str, Any] = {
                    "offset": aligned_start,
                    "request_size": _CHUNK_REQUEST_SIZE,
                }
                try:
                    sig = inspect.signature(client.iter_download)
                    has_varkw = any(
                        p.kind == inspect.Parameter.VAR_KEYWORD
                        for p in sig.parameters.values()
                    )
                    if dc_id is not None and (has_varkw or "dc_id" in sig.parameters):
                        dl_kwargs["dc_id"] = dc_id
                    if total_size > 0 and (has_varkw or "file_size" in sig.parameters):
                        dl_kwargs["file_size"] = total_size
                except (TypeError, ValueError):
                    pass

                async for chunk in client.iter_download(media, **dl_kwargs):
                    if cancel_ev.is_set():
                        break
                    data = bytes(chunk)
                    if skip_left > 0:
                        if len(data) <= skip_left:
                            skip_left -= len(data)
                            continue
                        data = data[skip_left:]
                        skip_left = 0
                    if bytes_left is not None:
                        if bytes_left <= 0:
                            break
                        if len(data) > bytes_left:
                            data = data[:bytes_left]
                        bytes_left -= len(data)
                    while not cancel_ev.is_set():
                        try:
                            chunk_q.put(data, timeout=0.25)
                            break
                        except queue.Full:
                            continue
                    if bytes_left is not None and bytes_left <= 0:
                        break
            except Exception as exc:
                if not cancel_ev.is_set():
                    logger.warning(
                        "MTProto download pump error (entry=%s msg=%s): %s",
                        entry.entry_id,
                        entry.message_id,
                        exc,
                    )
                    if "FILE_REFERENCE" in str(exc).upper():
                        with entry.resolve_lock:
                            entry.file_id_failed = True
                            entry.resolved_media = None
            finally:
                try:
                    chunk_q.put(_SENTINEL, timeout=1.0)
                except queue.Full:
                    pass

        fut = self._submit_coro(_pump())
        try:
            while True:
                item = chunk_q.get(timeout=45.0)
                if item is _SENTINEL:
                    break
                handler.wfile.write(item)
                handler.wfile.flush()
        except (BrokenPipeError, ConnectionResetError, TimeoutError, queue.Empty):
            pass
        finally:
            cancel_ev.set()
            try:
                fut.cancel()
            except Exception:
                pass

    def _serve_http_fallback(
        self,
        handler: http.server.BaseHTTPRequestHandler,
        entry: _RegisteredMedia,
        send_body: bool,
    ) -> None:
        if not entry.fallback_url:
            logger.warning("HTTP fallback skipped for entry=%s: no URL", entry.entry_id)
            handler.send_error(503, "No fallback URL")
            return
        headers = dict(entry.headers)
        headers.setdefault("User-Agent", _default_user_agent())
        if rng := handler.headers.get("Range"):
            headers["Range"] = rng
        logger.info(
            "HTTP fallback %s %s (range=%s)",
            "GET" if send_body else "HEAD",
            _redact_url(entry.fallback_url),
            headers.get("Range", "full"),
        )
        req = urllib.request.Request(
            entry.fallback_url,
            headers=headers,
            method="GET" if send_body else "HEAD",
        )
        try:
            with urllib.request.urlopen(req, timeout=45) as resp:
                logger.info(
                    "HTTP fallback status=%d for entry=%s",
                    resp.status,
                    entry.entry_id,
                )
                handler.send_response(resp.status)
                for h in ("Content-Type", "Content-Length", "Content-Range", "Accept-Ranges"):
                    if v := resp.headers.get(h):
                        handler.send_header(h, v)
                handler.send_header("Connection", "close")
                handler.end_headers()
                if send_body:
                    while True:
                        buf = resp.read(65536)
                        if not buf:
                            break
                        handler.wfile.write(buf)
        except urllib.error.HTTPError as err:
            logger.warning(
                "HTTP fallback failed status=%d (%s) for entry=%s",
                err.code,
                err.reason,
                entry.entry_id,
            )
            handler.send_error(err.code, err.reason or "Upstream Error")
        except Exception as exc:
            logger.warning("HTTP fallback error for entry=%s: %s", entry.entry_id, exc)
            handler.send_error(502, "HTTP fallback failed")


_proxy_singleton: TelegramMtprotoProxy | None = None
_proxy_lock = threading.Lock()


def get_mtproto_proxy() -> TelegramMtprotoProxy:
    global _proxy_singleton
    with _proxy_lock:
        if _proxy_singleton is None:
            _proxy_singleton = TelegramMtprotoProxy()
        return _proxy_singleton
