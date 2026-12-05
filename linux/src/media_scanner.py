# media_scanner.py
#
# Copyright 2026 RoxyBasicNeedBot
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# SPDX-License-Identifier: GPL-3.0-or-later

import hashlib
import json
import logging
import os
import shutil
import subprocess
import threading
from dataclasses import dataclass, field

from gi.repository import GLib

from .storage import META_CACHE_FILE, THUMB_CACHE_DIR

logger = logging.getLogger(__name__)

VIDEO_EXTENSIONS = {
    ".mp4",
    ".mkv",
    ".webm",
    ".avi",
    ".mov",
    ".m4v",
    ".flv",
    ".ts",
    ".m2ts",
    ".mts",
    ".wmv",
    ".asf",
    ".mpg",
    ".mpeg",
    ".m2v",
    ".3gp",
    ".3g2",
    ".ogv",
    ".vob",
    ".rm",
    ".rmvb",
    ".divx",
}

AUDIO_EXTENSIONS = {
    ".mp3",
    ".flac",
    ".m4a",
    ".aac",
    ".ogg",
    ".opus",
    ".wav",
    ".wma",
    ".alac",
    ".ape",
    ".aiff",
    ".wv",
}

PRUNE_DIR_NAMES = {
    "$recycle.bin",
    "system volume information",
    "recovery",
    "$sysreset",
    "lost+found",
    "node_modules",
    "__pycache__",
    "_build",
    "build",
    "build-dir",
    "dist",
    "out",
    "target",
    ".git",
    ".gradle",
    ".idea",
    ".next",
    ".nuxt",
    ".cache",
    "venv",
    ".venv",
    "snap",
    "flatpak",
}

_FFMPEG = shutil.which("ffmpeg")
_FFPROBE = shutil.which("ffprobe")
_META_LOCK = threading.Lock()
_META_CACHE: dict[str, dict] | None = None


@dataclass
class LocalVideoItem:
    path: str
    title: str
    filename: str
    folder_path: str
    folder_name: str
    ext: str
    size: int
    mtime: float
    duration_sec: float = 0.0
    width: int = 0
    height: int = 0
    thumb_path: str = ""


@dataclass
class MediaFolderGroup:
    path: str
    name: str
    videos: list[LocalVideoItem] = field(default_factory=list)

    @property
    def video_count(self) -> int:
        return len(self.videos)

    @property
    def total_size(self) -> int:
        return sum(v.size for v in self.videos)

    @property
    def total_duration_sec(self) -> float:
        return sum(v.duration_sec for v in self.videos)

    @property
    def preview_thumb_path(self) -> str:
        return next((v.thumb_path for v in self.videos if v.thumb_path), "")


@dataclass
class LocalAudioItem:
    path: str
    title: str
    artist: str
    album: str
    track_num: int
    filename: str
    folder_path: str
    ext: str
    size: int
    mtime: float
    duration_sec: float = 0.0
    cover_path: str = ""


@dataclass
class MusicAlbumGroup:
    name: str
    artist: str
    tracks: list[LocalAudioItem] = field(default_factory=list)

    @property
    def cover_path(self) -> str:
        return next((t.cover_path for t in self.tracks if t.cover_path), "")


@dataclass
class MusicArtistGroup:
    name: str
    tracks: list[LocalAudioItem] = field(default_factory=list)

    @property
    def cover_path(self) -> str:
        return next((t.cover_path for t in self.tracks if t.cover_path), "")


def format_size(size_bytes: int) -> str:
    if size_bytes <= 0:
        return "0 B"
    units = ("B", "KB", "MB", "GB", "TB")
    val = float(size_bytes)
    for unit in units:
        if val < 1024.0 or unit == units[-1]:
            return f"{val:.1f} {unit}" if unit != "B" else f"{int(val)} B"
        val /= 1024.0
    return f"{size_bytes} B"


def format_duration(seconds: float) -> str:
    total = max(0, int(round(seconds)))
    if total <= 0:
        return ""
    h, rem = divmod(total, 3600)
    m, s = divmod(rem, 60)
    return f"{h}:{m:02d}:{s:02d}" if h > 0 else f"{m:02d}:{s:02d}"


def format_quality_badge(height: int) -> str:
    if height >= 2100:
        return "4K"
    if height >= 1050:
        return "FHD"
    if height >= 700:
        return "HD"
    if height > 0:
        return "SD"
    return ""


def _is_valid_ts_video(path: str, file_size: int) -> bool:
    """Distinguish real MPEG-TS transport streams (0x47 sync every 188B) from TypeScript (.ts) code."""
    if file_size < 564:
        return False
    try:
        with open(path, "rb") as fh:
            buf = fh.read(565)
    except OSError:
        return False
    return len(buf) >= 377 and buf[0] == 0x47 and buf[188] == 0x47 and buf[376] == 0x47


def default_video_roots() -> list[str]:
    """Return existing standard XDG media directories."""
    candidates: list[str] = []
    home = os.path.expanduser("~")
    for user_dir in (
        GLib.UserDirectory.DIRECTORY_VIDEOS,
        GLib.UserDirectory.DIRECTORY_DOWNLOAD,
    ):
        d = GLib.get_user_special_dir(user_dir)
        if d:
            candidates.append(d)
    candidates.append(os.path.join(home, "Movies"))
    candidates.append(os.path.join(home, "Videos"))

    seen: set[str] = set()
    roots: list[str] = []
    for p in candidates:
        real = os.path.realpath(p)
        if os.path.isdir(real) and real not in seen:
            seen.add(real)
            roots.append(real)
    return roots


def _load_meta_cache() -> dict[str, dict]:
    global _META_CACHE
    with _META_LOCK:
        if _META_CACHE is not None:
            return _META_CACHE
        if os.path.exists(META_CACHE_FILE):
            try:
                with open(META_CACHE_FILE, "r", encoding="utf-8") as fh:
                    raw = json.load(fh)
                if isinstance(raw, dict):
                    _META_CACHE = raw
                    return _META_CACHE
            except Exception:
                pass
        _META_CACHE = {}
        return _META_CACHE


def _save_meta_cache(cache: dict[str, dict]) -> None:
    with _META_LOCK:
        try:
            tmp = f"{META_CACHE_FILE}.tmp"
            with open(tmp, "w", encoding="utf-8") as fh:
                json.dump(cache, fh)
            os.replace(tmp, META_CACHE_FILE)
        except Exception:
            pass


def thumbnail_cache_path(video_path: str, size: int, mtime: float) -> str:
    key = f"{video_path}|{size}|{int(mtime)}"
    digest = hashlib.sha256(key.encode("utf-8")).hexdigest()[:24]
    return os.path.join(THUMB_CACHE_DIR, f"{digest}.jpg")


def _resolve_roots(
    custom_folders: list[str] | None,
    std_roots: list[str],
    scan_all: bool,
) -> list[str]:
    roots: list[str] = []
    seen_roots: set[str] = set()

    def add_root(path: str) -> None:
        if not path:
            return
        real = os.path.realpath(os.path.expanduser(path))
        if os.path.isdir(real) and real not in seen_roots:
            seen_roots.add(real)
            roots.append(real)

    for folder in custom_folders or []:
        add_root(folder)

    if scan_all:
        for std in std_roots:
            add_root(std)
        home = os.path.realpath(os.path.expanduser("~"))
        if os.path.isdir(home):
            try:
                with os.scandir(home) as it:
                    for entry in it:
                        if entry.is_dir(follow_symlinks=False):
                            if entry.name.startswith((".", "$")) or entry.name.lower() in PRUNE_DIR_NAMES:
                                continue
                            add_root(entry.path)
            except OSError:
                pass
    return roots


def _walk_media_files(
    roots: list[str],
    extensions: set[str],
    max_depth: int,
    max_items: int,
    is_video: bool,
):
    seen_files: set[str] = set()
    total_found = 0
    for root in roots:
        if total_found >= max_items:
            return
        root_depth = root.rstrip(os.sep).count(os.sep)
        for dirpath, dirnames, filenames in os.walk(root, followlinks=False):
            depth = dirpath.rstrip(os.sep).count(os.sep) - root_depth
            if depth >= max_depth:
                dirnames[:] = []
            else:
                dirnames[:] = sorted(
                    d
                    for d in dirnames
                    if not d.startswith((".", "$")) and d.lower() not in PRUNE_DIR_NAMES
                )
            folder_real = os.path.realpath(dirpath)
            folder_name = os.path.basename(folder_real) or folder_real
            for fn in sorted(filenames):
                if total_found >= max_items:
                    return
                if fn.startswith((".", "$")):
                    continue
                stem, ext = os.path.splitext(fn)
                ext_lower = ext.lower()
                if ext_lower not in extensions:
                    continue
                full_path = os.path.join(dirpath, fn)
                real_file = os.path.realpath(full_path)
                if real_file in seen_files:
                    continue
                try:
                    st = os.stat(real_file)
                except OSError:
                    continue
                if st.st_size <= 0:
                    continue
                if is_video:
                    if ext_lower == ".webm" and len(stem) >= 36 and stem.startswith(("CAAC", "AQAD")):
                        continue
                    if ext_lower == ".ts" and not _is_valid_ts_video(real_file, st.st_size):
                        continue
                seen_files.add(real_file)
                total_found += 1
                yield real_file, fn, stem, ext, folder_real, folder_name, st


def default_music_roots() -> list[str]:
    """Return existing standard XDG music/downloads directories."""
    candidates: list[str] = []
    home = os.path.expanduser("~")
    for user_dir in (
        GLib.UserDirectory.DIRECTORY_MUSIC,
        GLib.UserDirectory.DIRECTORY_DOWNLOAD,
    ):
        d = GLib.get_user_special_dir(user_dir)
        if d:
            candidates.append(d)
    candidates.append(os.path.join(home, "Music"))
    roots: list[str] = []
    seen: set[str] = set()
    for p in candidates:
        real = os.path.realpath(p)
        if os.path.isdir(real) and real not in seen:
            seen.add(real)
            roots.append(real)
    return roots


def scan_media_folders(
    custom_folders: list[str] | None = None,
    scan_all: bool = True,
    max_depth: int = 5,
    max_videos: int = 4000,
) -> list[MediaFolderGroup]:
    """Scan local folders for non-empty video files grouped by parent directory."""
    roots = _resolve_roots(custom_folders, default_video_roots(), scan_all)
    meta_cache = _load_meta_cache()
    by_folder: dict[str, list[LocalVideoItem]] = {}

    for real_file, fn, stem, ext, folder_real, folder_name, st in _walk_media_files(
        roots, VIDEO_EXTENSIONS, max_depth, max_videos, is_video=True
    ):
        cached = meta_cache.get(real_file)
        duration_sec = 0.0
        width = 0
        height = 0
        if cached and cached.get("size") == st.st_size and abs(cached.get("mtime", 0) - st.st_mtime) < 1:
            duration_sec = float(cached.get("duration") or 0.0)
            width = int(cached.get("width") or 0)
            height = int(cached.get("height") or 0)

        thumb = thumbnail_cache_path(real_file, st.st_size, st.st_mtime)
        item = LocalVideoItem(
            path=real_file,
            title=stem,
            filename=fn,
            folder_path=folder_real,
            folder_name=folder_name,
            ext=ext.lstrip(".").upper(),
            size=st.st_size,
            mtime=st.st_mtime,
            duration_sec=duration_sec,
            width=width,
            height=height,
            thumb_path=thumb if os.path.exists(thumb) else "",
        )
        by_folder.setdefault(folder_real, []).append(item)

    groups = [
        MediaFolderGroup(
            path=fpath,
            name=os.path.basename(fpath) or fpath,
            videos=items,
        )
        for fpath, items in by_folder.items()
    ]
    groups.sort(key=lambda g: g.name.lower())
    return groups


def scan_music_library(
    custom_folders: list[str] | None = None,
    scan_all: bool = True,
    max_depth: int = 5,
    max_tracks: int = 4000,
) -> list[LocalAudioItem]:
    """Scan local music/audio files and enrich from metadata cache."""
    roots = _resolve_roots(custom_folders, default_music_roots(), scan_all)
    meta_cache = _load_meta_cache()
    tracks: list[LocalAudioItem] = []

    for real_file, fn, stem, ext, folder_real, _folder_name, st in _walk_media_files(
        roots, AUDIO_EXTENSIONS, max_depth, max_tracks, is_video=False
    ):
        cached = meta_cache.get(real_file)
        duration_sec = 0.0
        title = stem
        artist = "Unknown Artist"
        album = os.path.basename(folder_real) or "Unknown Album"
        track_num = 0
        if cached and cached.get("size") == st.st_size and abs(cached.get("mtime", 0) - st.st_mtime) < 1:
            duration_sec = float(cached.get("duration") or 0.0)
            title = str(cached.get("title") or stem)
            artist = str(cached.get("artist") or "Unknown Artist")
            album = str(cached.get("album") or album)
            track_num = int(cached.get("track") or 0)

        cover = thumbnail_cache_path(real_file, st.st_size, st.st_mtime)
        tracks.append(
            LocalAudioItem(
                path=real_file,
                title=title,
                artist=artist,
                album=album,
                track_num=track_num,
                filename=fn,
                folder_path=folder_real,
                ext=ext.lstrip(".").upper(),
                size=st.st_size,
                mtime=st.st_mtime,
                duration_sec=duration_sec,
                cover_path=cover if os.path.exists(cover) else "",
            )
        )

    tracks.sort(key=lambda t: t.title.lower())
    return tracks


def group_music_albums(tracks: list[LocalAudioItem]) -> list[MusicAlbumGroup]:
    by_album: dict[tuple[str, str], list[LocalAudioItem]] = {}
    for t in tracks:
        by_album.setdefault((t.album, t.artist), []).append(t)
    albums = [
        MusicAlbumGroup(
            name=alb,
            artist=art,
            tracks=sorted(lst, key=lambda x: (x.track_num or 9999, x.title.lower())),
        )
        for (alb, art), lst in by_album.items()
    ]
    albums.sort(key=lambda a: a.name.lower())
    return albums


def group_music_artists(tracks: list[LocalAudioItem]) -> list[MusicArtistGroup]:
    by_artist: dict[str, list[LocalAudioItem]] = {}
    for t in tracks:
        by_artist.setdefault(t.artist, []).append(t)
    artists = [
        MusicArtistGroup(name=art, tracks=sorted(lst, key=lambda x: (x.album.lower(), x.track_num or 9999, x.title.lower())))
        for art, lst in by_artist.items()
    ]
    artists.sort(key=lambda a: a.name.lower())
    return artists


def probe_and_thumbnail(item: LocalVideoItem) -> tuple[float, int, int, str]:
    """Extract duration/resolution with ffprobe and generate cached JPEG thumbnail via ffmpeg."""
    cache = _load_meta_cache()
    duration = item.duration_sec
    width = item.width
    height = item.height

    if _FFPROBE and (duration <= 0 or width <= 0):
        try:
            out = subprocess.check_output(
                [
                    _FFPROBE,
                    "-v",
                    "error",
                    "-select_streams",
                    "v:0",
                    "-show_entries",
                    "stream=width,height:format=duration",
                    "-of",
                    "json",
                    item.path,
                ],
                stderr=subprocess.DEVNULL,
                timeout=8,
            )
            parsed = json.loads(out.decode("utf-8", errors="replace"))
            streams = parsed.get("streams") or []
            if streams:
                width = int(streams[0].get("width") or 0)
                height = int(streams[0].get("height") or 0)
            fmt = parsed.get("format") or {}
            if fmt.get("duration"):
                duration = float(fmt["duration"])
            with _META_LOCK:
                cache[item.path] = {
                    "size": item.size,
                    "mtime": item.mtime,
                    "duration": duration,
                    "width": width,
                    "height": height,
                }
            _save_meta_cache(cache)
        except Exception:
            pass

    thumb_dest = thumbnail_cache_path(item.path, item.size, item.mtime)
    if _FFMPEG and not (os.path.exists(thumb_dest) and os.path.getsize(thumb_dest) > 128):
        seek_pos = max(1.0, min(15.0, duration * 0.12)) if duration > 8 else 0.5
        tmp_thumb = f"{thumb_dest}.tmp.jpg"
        try:
            subprocess.run(
                [
                    _FFMPEG,
                    "-nostdin",
                    "-y",
                    "-ss",
                    f"{seek_pos:.2f}",
                    "-i",
                    item.path,
                    "-frames:v",
                    "1",
                    "-vf",
                    "scale=320:-2",
                    "-q:v",
                    "4",
                    tmp_thumb,
                ],
                stdin=subprocess.DEVNULL,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                timeout=12,
                check=False,
            )
            if os.path.exists(tmp_thumb) and os.path.getsize(tmp_thumb) > 128:
                os.replace(tmp_thumb, thumb_dest)
            elif os.path.exists(tmp_thumb):
                os.remove(tmp_thumb)
        except Exception:
            if os.path.exists(tmp_thumb):
                try:
                    os.remove(tmp_thumb)
                except OSError:
                    pass

    thumb = thumb_dest if os.path.exists(thumb_dest) else ""
    return duration, width, height, thumb


def _parse_track_int(raw: object) -> int:
    s = str(raw or "").strip().split("/", 1)[0]
    try:
        return max(0, int(s))
    except ValueError:
        return 0


def probe_and_cover_art(item: LocalAudioItem) -> tuple[float, str, str, str, int, str]:
    """Extract duration/ID3 tags via ffprobe and embedded album art JPEG via ffmpeg."""
    cache = _load_meta_cache()
    duration = item.duration_sec
    title = item.title
    artist = item.artist
    album = item.album
    track_num = item.track_num

    if _FFPROBE and (duration <= 0 or artist == "Unknown Artist"):
        try:
            out = subprocess.check_output(
                [
                    _FFPROBE,
                    "-v",
                    "error",
                    "-show_entries",
                    "format=duration:format_tags=title,artist,album,track,album_artist",
                    "-of",
                    "json",
                    item.path,
                ],
                stderr=subprocess.DEVNULL,
                timeout=8,
            )
            parsed = json.loads(out.decode("utf-8", errors="replace"))
            fmt = parsed.get("format") or {}
            tags = {str(k).lower(): v for k, v in (fmt.get("tags") or {}).items()}
            if fmt.get("duration"):
                duration = float(fmt["duration"])
            if tags.get("title"):
                title = str(tags["title"]).strip() or title
            if tags.get("artist") or tags.get("album_artist"):
                artist = str(tags.get("artist") or tags.get("album_artist")).strip() or artist
            if tags.get("album"):
                album = str(tags["album"]).strip() or album
            if tags.get("track"):
                track_num = _parse_track_int(tags["track"])

            with _META_LOCK:
                cache[item.path] = {
                    "size": item.size,
                    "mtime": item.mtime,
                    "duration": duration,
                    "title": title,
                    "artist": artist,
                    "album": album,
                    "track": track_num,
                }
            _save_meta_cache(cache)
        except Exception:
            pass

    cover_dest = thumbnail_cache_path(item.path, item.size, item.mtime)
    if _FFMPEG and not (os.path.exists(cover_dest) and os.path.getsize(cover_dest) > 128):
        tmp_cover = f"{cover_dest}.tmp.jpg"
        try:
            subprocess.run(
                [
                    _FFMPEG,
                    "-nostdin",
                    "-y",
                    "-i",
                    item.path,
                    "-an",
                    "-vcodec",
                    "mjpeg",
                    "-vf",
                    "scale=240:-2",
                    "-q:v",
                    "4",
                    tmp_cover,
                ],
                stdin=subprocess.DEVNULL,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                timeout=8,
                check=False,
            )
            if os.path.exists(tmp_cover) and os.path.getsize(tmp_cover) > 128:
                os.replace(tmp_cover, cover_dest)
            elif os.path.exists(tmp_cover):
                os.remove(tmp_cover)
        except Exception:
            if os.path.exists(tmp_cover):
                try:
                    os.remove(tmp_cover)
                except OSError:
                    pass

    cover = cover_dest if os.path.exists(cover_dest) else ""
    return duration, title, artist, album, track_num, cover
