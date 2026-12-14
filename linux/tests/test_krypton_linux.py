import base64
import http.server
import json
import logging
import os
import shutil
import socketserver
import struct
import subprocess
import sys
import tempfile
import threading
import unittest

_TEST_XDG_DIR = tempfile.mkdtemp(prefix="krypton_test_xdg_")
os.environ["XDG_CONFIG_HOME"] = os.path.join(_TEST_XDG_DIR, "config")
os.environ["XDG_CACHE_HOME"] = os.path.join(_TEST_XDG_DIR, "cache")

import gi
gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
gi.require_version("Gdk", "4.0")
gi.require_version("GdkWayland", "4.0")
gi.require_version("GdkX11", "4.0")

from gi.repository import Gio, GLib

SRC_PARENT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG_DIR = os.path.join(SRC_PARENT, "src")

# Allow importing krypton-player modules cleanly as `krypton_player`
import importlib.util
import types

pkg = types.ModuleType("krypton_player")
pkg.__path__ = [PKG_DIR]
sys.modules["krypton_player"] = pkg

from krypton_player.api_client import (  # noqa: E402
    ApiError,
    ExploreApiClient,
    TelegramApiClient,
    TelegramChannelPostItem,
    fetch_cached_image,
    resolve_telegram_image_src,
)
from krypton_player import crash_reporting  # noqa: E402
from krypton_player.media_scanner import (  # noqa: E402
    format_quality_badge,
    group_music_albums,
    group_music_artists,
    probe_and_cover_art,
    probe_and_thumbnail,
    scan_media_folders,
    scan_music_library,
)
from krypton_player.storage import (  # noqa: E402
    clean_telegram_token,
    clear_telegram_token,
    load_auth_secrets,
    normalize_api_base_url,
    resolve_api_base_url,
    resolve_device_id,
    save_auth_secrets,
)


class _MockApiHandler(http.server.BaseHTTPRequestHandler):
    def log_message(self, format, *args):
        return

    def _send_json(self, code: int, payload: dict):
        body = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.startswith("/api/auth/verify"):
            if "token=VALID-TOKEN-123" in self.path:
                self._send_json(
                    200,
                    {
                        "success": True,
                        "user_id": 4242,
                        "username": "roxy_tester",
                        "first_name": "Roxy",
                        "stream_config": {
                            "bot_token": "999999:TEST_BOT_TOKEN_PLACEHOLDER",
                            "api_id": 123456,
                            "api_hash": "0123456789abcdef0123456789abcdef",
                        },
                    },
                )
            else:
                self._send_json(401, {"success": False, "message": "Invalid linking token"})
            return

        if self.path.startswith("/api/videos"):
            self._send_json(
                200,
                {
                    "videos": [
                        {
                            "file_id": "file_abc",
                            "file_name": "Demo Clip.mp4",
                            "file_size": 10485760,
                            "duration": 125.0,
                            "mime_type": "video/mp4",
                            "chat_id": 4242,
                            "user_id": 4242,
                            "channel_id": 0,
                        },
                        {
                            "file_id": "file_chan_leak",
                            "file_name": "Should Filter.mp4",
                            "file_size": 1000,
                            "channel_id": 999,
                            "chat_id": -100999,
                            "user_id": 4242,
                        },
                    ]
                },
            )
            return

        if self.path.startswith("/api/channels"):
            if "/videos" in self.path:
                self._send_json(
                    200,
                    {
                        "videos": [
                            {
                                "file_id": "chan_v1",
                                "file_name": "Channel Episode 1.mkv",
                                "file_size": 20971520,
                                "duration": 600.0,
                                "mime_type": "video/x-matroska",
                                "channel_id": 777,
                            }
                        ]
                    },
                )
                return
            self._send_json(
                200,
                {
                    "channels": [
                        {
                            "channel_id": 777,
                            "channel_username": "krypton_demo",
                            "channel_title": "Krypton Demo",
                            "member_count": 500,
                            "video_count": 1,
                        }
                    ]
                },
            )
            return

        if self.path.startswith("/imdb/titles"):
            self._send_json(
                200,
                {
                    "titles": [
                        {
                            "id": "tt0133093",
                            "type": "MOVIE",
                            "primaryTitle": "Gateway IMDb Movie",
                            "startYear": 1999,
                            "rating": {"aggregateRating": 8.7},
                            "primaryImage": {"url": "https://m.media-amazon.com/images/M/demo.jpg"},
                        }
                    ]
                },
            )
            return

        if self.path.startswith("/tmdb/trending/movie/week"):
            self._send_json(
                200,
                {
                    "page": 1,
                    "results": [
                        {
                            "id": 101,
                            "title": "Live Gateway Film",
                            "vote_average": 8.6,
                            "release_date": "2026-05-01",
                            "poster_path": "/demo.jpg",
                            "overview": "Fetched live from gateway API.",
                        }
                    ],
                },
            )
            return

        self._send_json(404, {"error": "Not found"})


class KryptonLinuxTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = socketserver.TCPServer(("127.0.0.1", 0), _MockApiHandler)
        cls.port = cls.server.server_address[1]
        cls.base_url = f"http://127.0.0.1:{cls.port}/"
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def test_clean_telegram_token_variants(self):
        self.assertEqual(clean_telegram_token("/start KRYPTON-9988"), "KRYPTON-9988")
        self.assertEqual(clean_telegram_token("https://t.me/bot?start=ABC123&foo=bar"), "ABC123")
        self.assertEqual(clean_telegram_token('/token "XYZ-77"'), "XYZ-77")
        self.assertEqual(clean_telegram_token("  plain_tok  "), "plain_tok")

    def test_normalize_api_base_url(self):
        self.assertEqual(normalize_api_base_url(""), "")
        self.assertEqual(normalize_api_base_url("https://your-worker.domain.workers.dev/"), "")
        self.assertEqual(normalize_api_base_url("https://api.example.org"), "https://api.example.org/")
        self.assertEqual(normalize_api_base_url("http://127.0.0.1:8080/gw"), "http://127.0.0.1:8080/gw/")

    def test_auth_secret_persistence_and_clear(self):
        save_auth_secrets({"telegram_token": "UNIT-TOK", "api_client_key": "K1"})
        loaded = load_auth_secrets()
        self.assertEqual(loaded.get("telegram_token"), "UNIT-TOK")
        self.assertEqual(loaded.get("api_client_key"), "K1")
        clear_telegram_token()
        self.assertNotIn("telegram_token", load_auth_secrets())

    def test_telegram_api_requires_token_and_verifies(self):
        bad = TelegramApiClient(self.base_url, "WRONG")
        with self.assertRaises(ApiError):
            bad.verify_token()

        no_url = TelegramApiClient("", "VALID-TOKEN-123")
        with self.assertRaises(ApiError):
            no_url.verify_token()

        good = TelegramApiClient(self.base_url, "VALID-TOKEN-123")
        prof = good.verify_token()
        self.assertEqual(prof.username, "roxy_tester")
        self.assertEqual(prof.first_name, "Roxy")

        vids = good.get_videos()
        self.assertEqual(len(vids), 1)
        self.assertEqual(vids[0].title, "Demo Clip.mp4")
        self.assertIn("api/stream/file_abc?token=VALID-TOKEN-123", vids[0].stream_url)

        chans = good.get_channels()
        self.assertEqual(len(chans), 1)
        ch_vids = good.get_channel_videos(chans[0].channel_id)
        self.assertEqual(ch_vids[0].title, "Channel Episode 1.mkv")

    def test_explore_api_gateway_and_error_without_hardcoded_fallback(self):
        gw = ExploreApiClient(provider="gateway", api_base_url=self.base_url)
        items = gw.fetch_category("popular_movies")
        self.assertEqual(len(items), 1)
        self.assertEqual(items[0].title, "Live Gateway Film")
        self.assertIn(f"{self.base_url}tmdb/image/w500/demo.jpg", items[0].poster_url)

        missing_gw = ExploreApiClient(provider="gateway", api_base_url="")
        with self.assertRaises(ApiError):
            missing_gw.fetch_category("popular_movies")

    def test_media_scanner_and_ffmpeg_thumbnail(self):
        ffmpeg = shutil.which("ffmpeg")
        with tempfile.TemporaryDirectory() as tmp:
            movies_dir = os.path.join(tmp, "Movies")
            hidden_dir = os.path.join(tmp, ".hidden")
            os.makedirs(movies_dir)
            os.makedirs(hidden_dir)

            # Empty 0-byte placeholder should be ignored
            open(os.path.join(movies_dir, "empty.mp4"), "wb").close()
            # Hidden file should be ignored
            with open(os.path.join(hidden_dir, "secret.mkv"), "wb") as fh:
                fh.write(b"0" * 1024)

            clip_path = os.path.join(movies_dir, "Test Sample.mp4")
            if ffmpeg:
                subprocess.run(
                    [
                        ffmpeg,
                        "-y",
                        "-f",
                        "lavfi",
                        "-i",
                        "color=c=gray:s=320x180:d=2",
                        "-c:v",
                        "libx264",
                        "-pix_fmt",
                        "yuv420p",
                        clip_path,
                    ],
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                    check=True,
                )
            else:
                with open(clip_path, "wb") as fh:
                    fh.write(b"1" * 2048)

            # TypeScript (.ts) files and Windows $RECYCLE.BIN stubs must be skipped
            code_dir = os.path.join(tmp, "web", "src")
            recycle_dir = os.path.join(tmp, "$RECYCLE.BIN", "S-1-5-21")
            os.makedirs(code_dir)
            os.makedirs(recycle_dir)
            with open(os.path.join(code_dir, "_seo.ts"), "w", encoding="utf-8") as fh:
                fh.write("export const seoTitle = 'demo';\n" * 60)
            with open(os.path.join(recycle_dir, "deleted.mp4"), "wb") as fh:
                fh.write(b"1" * 2048)
            with open(os.path.join(movies_dir, "$I024RU2.mp4"), "wb") as fh:
                fh.write(b"1" * 2048)
            with open(os.path.join(movies_dir, "CAACAgIAAxUAAWrm4O07g0Dbcp5-7ZyKr_H7jeiS.webm"), "wb") as fh:
                fh.write(b"1" * 2048)

            # Valid MPEG-TS stream (.ts with 0x47 sync byte every 188 bytes) should be kept
            ts_path = os.path.join(movies_dir, "stream.ts")
            pkt = b"\x47" + (b"\x00" * 187)
            with open(ts_path, "wb") as fh:
                fh.write(pkt * 4)

            groups = scan_media_folders(custom_folders=[tmp], scan_all=False)
            self.assertEqual(len(groups), 1)
            self.assertEqual(groups[0].name, "Movies")
            filenames = sorted(v.filename for v in groups[0].videos)
            self.assertEqual(filenames, ["Test Sample.mp4", "stream.ts"])
            vid = next(v for v in groups[0].videos if v.filename == "Test Sample.mp4")

            if ffmpeg:
                dur, w, h, thumb = probe_and_thumbnail(vid)
                self.assertGreater(dur, 1.0)
                self.assertEqual(w, 320)
                self.assertEqual(h, 180)
                self.assertTrue(os.path.exists(thumb))
            self.assertEqual(format_quality_badge(2160), "4K")
            self.assertEqual(format_quality_badge(1080), "FHD")
            self.assertEqual(format_quality_badge(720), "HD")
            self.assertEqual(format_quality_badge(480), "SD")

    def test_music_scanner_and_metadata(self):
        ffmpeg = shutil.which("ffmpeg")
        with tempfile.TemporaryDirectory() as tmp:
            album_dir = os.path.join(tmp, "Night Drive")
            os.makedirs(album_dir)
            song_path = os.path.join(album_dir, "Track 01.mp3")
            if ffmpeg:
                subprocess.run(
                    [
                        ffmpeg,
                        "-y",
                        "-f",
                        "lavfi",
                        "-i",
                        "anullsrc=r=44100:cl=stereo:d=1.5",
                        "-metadata",
                        "title=Midnight City",
                        "-metadata",
                        "artist=Krypton Band",
                        "-metadata",
                        "album=Night Drive",
                        "-metadata",
                        "track=1",
                        song_path,
                    ],
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                    check=True,
                )
            else:
                with open(song_path, "wb") as fh:
                    fh.write(b"ID3" + b"\x00" * 512)

            tracks = scan_music_library(custom_folders=[tmp], scan_all=False)
            self.assertEqual(len(tracks), 1)
            if ffmpeg:
                dur, title, artist, album, trk, _cover = probe_and_cover_art(tracks[0])
                tracks[0].duration_sec = dur
                tracks[0].title = title
                tracks[0].artist = artist
                tracks[0].album = album
                tracks[0].track_num = trk
                self.assertEqual(title, "Midnight City")
                self.assertEqual(artist, "Krypton Band")
                self.assertEqual(album, "Night Drive")
                self.assertEqual(trk, 1)

            albums = group_music_albums(tracks)
            artists = group_music_artists(tracks)
            self.assertEqual(len(albums), 1)
            self.assertEqual(len(artists), 1)

    def test_build_config_and_env_backend_resolution(self):
        with tempfile.TemporaryDirectory() as tmp:
            lp = os.path.join(tmp, "local.properties")
            out_py = os.path.join(tmp, "gen", "build_config.py")
            with open(lp, "w", encoding="utf-8") as fh:
                fh.write("ARCH_API_URL=https://worker.test.example\n")
                fh.write("ARCH_CLIENT_KEY=sample-client-key\n")
            gen_script = os.path.join(SRC_PARENT, "gen_build_config.py")
            env = dict(os.environ)
            env.pop("ARCH_API_URL", None)
            env.pop("ARCH_CLIENT_KEY", None)
            subprocess.run([sys.executable, gen_script, tmp, out_py], env=env, check=True)
            ns = {}
            with open(out_py, "r", encoding="utf-8") as fh:
                exec(fh.read(), ns)
            self.assertEqual(ns["ARCH_API_URL"], "https://worker.test.example/")
            self.assertEqual(ns["ARCH_CLIENT_KEY"], "sample-client-key")

        # Verify CI-injected _ci_build_config.env inside Flatpak sandbox overrides placeholder .env
        with tempfile.TemporaryDirectory() as tmp2:
            repo_dir = os.path.join(tmp2, "repo")
            linux_dir = os.path.join(repo_dir, "linux")
            os.makedirs(linux_dir, exist_ok=True)
            shutil.copy2(os.path.join(SRC_PARENT, "gen_build_config.py"), os.path.join(linux_dir, "gen_build_config.py"))
            with open(os.path.join(repo_dir, ".env"), "w", encoding="utf-8") as fh:
                fh.write("ARCH_API_URL=https://your-worker.domain.workers.dev/\n")
                fh.write("SENTRY_DSN=https://example.com/99\n")
            with open(os.path.join(linux_dir, "_ci_build_config.env"), "w", encoding="utf-8") as fh:
                fh.write("ARCH_API_URL=https://ci-gateway.test.example\n")
                fh.write("ARCH_CLIENT_KEY=ci-client-key\n")
                fh.write("SENTRY_DSN=https://publickey@o42.ingest.sentry.io/777\n")
            out_ci = os.path.join(tmp2, "out", "build_config.py")
            env = dict(os.environ)
            env.pop("ARCH_API_URL", None)
            env.pop("ARCH_CLIENT_KEY", None)
            env.pop("SENTRY_DSN", None)
            subprocess.run([sys.executable, os.path.join(linux_dir, "gen_build_config.py"), repo_dir, out_ci], env=env, check=True)
            ns_ci = {}
            with open(out_ci, "r", encoding="utf-8") as fh:
                exec(fh.read(), ns_ci)
            self.assertEqual(ns_ci["ARCH_API_URL"], "https://ci-gateway.test.example/")
            self.assertEqual(ns_ci["ARCH_CLIENT_KEY"], "ci-client-key")
            self.assertEqual(ns_ci["SENTRY_DSN"], "https://publickey@o42.ingest.sentry.io/777")

        self.assertEqual(crash_reporting.normalize_sentry_dsn("https://example.com/1"), "")
        self.assertEqual(crash_reporting.normalize_sentry_dsn("not-a-dsn"), "")

        prev_env = os.environ.get("ARCH_API_URL")
        try:
            os.environ["ARCH_API_URL"] = "https://env.worker.example"
            self.assertEqual(resolve_api_base_url(""), "https://env.worker.example/")
            self.assertEqual(resolve_api_base_url("https://override.example"), "https://override.example/")
        finally:
            if prev_env is None:
                os.environ.pop("ARCH_API_URL", None)
            else:
                os.environ["ARCH_API_URL"] = prev_env

    def test_crash_reporting_scrubbing_and_native_fault_replay(self):
        fake_bot_token = "123456789:" + ("A" * 35)
        raw = (
            "GET https://stream.test/play?token=secret-jwt-999&api_key=k123 "
            f"bot={fake_bot_token} "
            "X-Client-Key: supersecret "
            "file=/home/vipxx/Videos/movie.mkv"
        )
        scrubbed = crash_reporting.scrub_sensitive_text(raw)
        self.assertNotIn("secret-jwt-999", scrubbed)
        self.assertNotIn("k123", scrubbed)
        self.assertNotIn("A" * 10, scrubbed)
        self.assertNotIn("supersecret", scrubbed)
        self.assertNotIn("/home/vipxx/", scrubbed)
        self.assertIn("/home/[user]/Videos/movie.mkv", scrubbed)

        captured_init = {}
        captured_messages = []
        captured_tags = {}

        class _FakeScope:
            def __init__(self):
                self.extra = {}
                self.fingerprint = []

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def set_level(self, level):
                self.level = level

            def set_extra(self, key, val):
                self.extra[key] = val

        fake_scope = _FakeScope()

        class _FakeSentry:
            def init(self, **kwargs):
                captured_init.update(kwargs)

            def set_tag(self, k, v):
                captured_tags[k] = v

            def new_scope(self):
                return fake_scope

            def capture_message(self, msg, level="error"):
                captured_messages.append((msg, level, dict(fake_scope.extra)))

            def add_breadcrumb(self, **kwargs):
                captured_init["last_crumb"] = kwargs

            def flush(self, timeout=2.0):
                captured_init["flushed"] = timeout

        with tempfile.TemporaryDirectory() as tmp:
            crash_dir = os.path.join(tmp, "crashes")
            os.makedirs(crash_dir, exist_ok=True)
            fault_path = os.path.join(crash_dir, "native_fault.log")
            with open(fault_path, "w", encoding="utf-8") as fh:
                fh.write("Fatal Python error: Segmentation fault at /home/vipxx/libmpv.so\n")

            prev_sdk = crash_reporting.sentry_sdk
            prev_dsn = os.environ.get("KRYPTON_SENTRY_DSN")
            prev_init = crash_reporting._initialized
            prev_enabled = crash_reporting._enabled_check
            try:
                crash_reporting.sentry_sdk = _FakeSentry()
                os.environ["KRYPTON_SENTRY_DSN"] = "https://abc123@o99.ingest.sentry.io/42"
                ok = crash_reporting.init_crash_reporting(
                    "1.9.3",
                    is_enabled_fn=lambda: True,
                    state_dir=tmp,
                )
                self.assertTrue(ok)
                self.assertEqual(captured_init["release"], "krypton-player@1.9.3")
                self.assertFalse(captured_init["send_default_pii"])
                self.assertEqual(captured_init["in_app_include"], ["krypton_player"])
                self.assertIn("runtime.packaging", captured_tags)
                self.assertEqual(len(captured_messages), 1)
                self.assertIn("/home/[user]/libmpv.so", captured_messages[0][2]["native_fault_traceback"])

                # Verify SDK v3 options (data_collection instead of send_default_pii) & prod sample rate
                class _FakeConsts:
                    DEFAULT_OPTIONS = {
                        "dsn": None,
                        "release": None,
                        "environment": None,
                        "data_collection": {},
                        "attach_stacktrace": True,
                        "traces_sample_rate": None,
                        "profile_session_sample_rate": None,
                        "profile_lifecycle": "manual",
                        "in_app_include": [],
                        "integrations": [],
                        "before_send": None,
                        "before_breadcrumb": None,
                        "before_send_log": None,
                    }

                class _FakeSentryV3(_FakeSentry):
                    consts = _FakeConsts

                captured_init.clear()
                crash_reporting.sentry_sdk = _FakeSentryV3()
                os.environ["KRYPTON_PRODUCTION"] = "1"
                try:
                    ok_v3 = crash_reporting.init_crash_reporting(
                        "1.9.3",
                        is_enabled_fn=lambda: True,
                        state_dir=tmp,
                    )
                    self.assertTrue(ok_v3)
                    self.assertNotIn("send_default_pii", captured_init)
                    self.assertEqual(captured_init["data_collection"], {"user_info": False})
                    self.assertEqual(captured_init["environment"], "production")
                    self.assertEqual(captured_init["traces_sample_rate"], 0.1)
                finally:
                    os.environ.pop("KRYPTON_PRODUCTION", None)

                # Opt-out filter must drop outgoing events dynamically
                ev = {"message": "Crash in /home/vipxx/file?token=secret99"}
                sanitized_ev = crash_reporting._before_send(ev, {})
                self.assertNotIn("/home/vipxx/", sanitized_ev["message"])
                self.assertNotIn("secret99", sanitized_ev["message"])

                crash_reporting._enabled_check = lambda: False
                self.assertIsNone(crash_reporting._before_send(ev, {}))
            finally:
                crash_reporting.flush_crash_reporting(timeout=0.5)
                crash_reporting.sentry_sdk = prev_sdk
                crash_reporting._initialized = prev_init
                crash_reporting._enabled_check = prev_enabled
                if prev_dsn is None:
                    os.environ.pop("KRYPTON_SENTRY_DSN", None)
                else:
                    os.environ["KRYPTON_SENTRY_DSN"] = prev_dsn

    def test_snap_non_unique_flags_and_dbus_fallback(self):
        import unittest.mock as mock

        class _FakeAdwApp(Gio.Application):
            def do_startup(self):
                Gio.Application.do_startup(self)

            def set_accels_for_action(self, detailed_action_name, accels):
                return None

        adw_stub = types.ModuleType("Adw")
        adw_stub.Application = _FakeAdwApp
        adw_stub.ColorScheme = types.SimpleNamespace(FORCE_DARK=1)
        adw_stub.StyleManager = types.SimpleNamespace(
            get_default=lambda: types.SimpleNamespace(
                props=types.SimpleNamespace(color_scheme=0)
            )
        )
        gi_repo = sys.modules["gi.repository"]

        class _DummyMPRIS:
            def __init__(self, app):
                self.app = app

        stubs = {
            "krypton_player.mpris": types.SimpleNamespace(MPRIS=_DummyMPRIS),
            "krypton_player.preferences": types.SimpleNamespace(
                Preferences=object, settings=object()
            ),
            "krypton_player.save_session": types.SimpleNamespace(
                is_same_playlist=lambda *a, **k: False
            ),
            "krypton_player.window": types.SimpleNamespace(KryptonWindow=object),
        }

        main_path = os.path.join(PKG_DIR, "main.py")
        spec = importlib.util.spec_from_file_location("krypton_player._test_main", main_path)
        self.assertIsNotNone(spec)
        self.assertIsNotNone(spec.loader)
        mod = importlib.util.module_from_spec(spec)

        saved_env = {
            k: os.environ.get(k)
            for k in ("SNAP", "SNAP_NAME", "GSK_RENDERER", "PIPEWIRE_PROPS")
        }
        try:
            with (
                mock.patch.object(sys.modules["gi"], "require_version", return_value=None),
                mock.patch.object(gi_repo, "Adw", adw_stub, create=True),
                mock.patch.dict(sys.modules, stubs),
            ):
                mod.__package__ = "krypton_player"
                spec.loader.exec_module(mod)

            # Snap runtime -> NON_UNIQUE must be added while preserving HANDLES_OPEN
            os.environ["SNAP"] = "/snap/krypton-player/3"
            os.environ["SNAP_NAME"] = "krypton-player"
            snap_app = mod.KryptonApplication()
            self.assertTrue(snap_app.get_flags() & Gio.ApplicationFlags.HANDLES_OPEN)
            self.assertTrue(snap_app.get_flags() & Gio.ApplicationFlags.NON_UNIQUE)

            # Host linux (or unrelated editor snap) -> stays unique for --new-window IPC
            os.environ.pop("SNAP", None)
            os.environ.pop("SNAP_NAME", None)
            desktop_app = mod.KryptonApplication()
            self.assertTrue(desktop_app.get_flags() & Gio.ApplicationFlags.HANDLES_OPEN)
            self.assertFalse(desktop_app.get_flags() & Gio.ApplicationFlags.NON_UNIQUE)

            # Fallback when strict confinement denies unique D-Bus name ownership
            opts = GLib.VariantDict.new(None)
            calls = []
            orig_register = Gio.Application.register

            def _fake_register():
                calls.append(bool(desktop_app.get_flags() & Gio.ApplicationFlags.NON_UNIQUE))
                if len(calls) == 1:
                    raise GLib.Error("AccessDenied due to AppArmor policy")
                return orig_register(desktop_app)

            with (
                mock.patch.object(desktop_app, "register", side_effect=_fake_register),
                self.assertLogs(mod.logger, level="WARNING") as logs,
            ):
                rc = desktop_app.do_handle_local_options(opts)
            self.assertEqual(rc, -1)
            self.assertEqual(calls, [False, True])
            self.assertTrue(desktop_app.get_flags() & Gio.ApplicationFlags.NON_UNIQUE)
            self.assertFalse(desktop_app.props.is_remote)
            self.assertTrue(any("non-unique" in line for line in logs.output))

            # Must not mask unrelated GLib.Error once NON_UNIQUE is already enabled
            with mock.patch.object(
                snap_app, "register", side_effect=GLib.Error("Other registration failure")
            ):
                with self.assertRaises(GLib.Error):
                    snap_app.do_handle_local_options(opts)
        finally:
            for k, val in saved_env.items():
                if val is None:
                    os.environ.pop(k, None)
                else:
                    os.environ[k] = val

    def test_api_client_dynamic_user_agent_and_version_sync(self):
        from krypton_player import api_client

        main_mod = sys.modules["__main__"]
        has_prev = hasattr(main_mod, "VERSION")
        prev_ver = getattr(main_mod, "VERSION", None)
        try:
            setattr(main_mod, "VERSION", "0.16.78")
            self.assertEqual(api_client._user_agent(), "KryptonPlayer/0.16.78 (Linux)")
            setattr(main_mod, "VERSION", "@VERSION@")
            self.assertEqual(api_client._user_agent(), "KryptonPlayer/0.16.4 (Linux)")
        finally:
            if has_prev:
                setattr(main_mod, "VERSION", prev_ver)
            elif hasattr(main_mod, "VERSION"):
                delattr(main_mod, "VERSION")

        repo_root = os.path.dirname(SRC_PARENT)
        vs_path = os.path.join(repo_root, "scripts", "version_sync.py")
        if not os.path.isfile(vs_path):
            self.skipTest("scripts/version_sync.py not present outside repo checkout")

        spec = importlib.util.spec_from_file_location("krypton_version_sync", vs_path)
        self.assertIsNotNone(spec)
        self.assertIsNotNone(spec.loader)
        vs = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(vs)

        # Push on main/dev generates 0.16.<run_number> matching Android
        self.assertEqual(
            vs.resolve_version(78, "refs/heads/main"),
            {"version": "0.16.78", "version_code": "178", "tag_name": "v0.16.78"},
        )
        # Explicit v-tag and linux-v tag preserve tag versions
        self.assertEqual(
            vs.resolve_version(78, "refs/tags/v0.17.0"),
            {"version": "0.17.0", "version_code": "178", "tag_name": "v0.17.0"},
        )
        self.assertEqual(
            vs.resolve_version(78, "refs/tags/linux-v0.17.1"),
            {"version": "0.17.1", "version_code": "178", "tag_name": "linux-v0.17.1"},
        )

        # Verify apply_linux_version + apply_android_version cleanly in isolated temp copy
        with tempfile.TemporaryDirectory() as tmp:
            os.makedirs(os.path.join(tmp, "linux", "data"), exist_ok=True)
            os.makedirs(os.path.join(tmp, "app"), exist_ok=True)
            shutil.copy2(
                os.path.join(SRC_PARENT, "meson.build"),
                os.path.join(tmp, "linux", "meson.build"),
            )
            shutil.copy2(
                os.path.join(
                    SRC_PARENT, "data", "io.github.roxybasicneedbot.Krypton-Player.metainfo.xml.in"
                ),
                os.path.join(
                    tmp, "linux", "data", "io.github.roxybasicneedbot.Krypton-Player.metainfo.xml.in"
                ),
            )
            gradle_dst = os.path.join(tmp, "app", "build.gradle.kts")
            with open(gradle_dst, "w", encoding="utf-8") as fh:
                fh.write('versionCode = envVersionCode ?: 57\nversionName = envVersionName ?: "0.16.4"\n')

            vs.apply_linux_version("0.16.78", tmp, release_date="2026-12-12")
            vs.apply_android_version("0.16.78", 178, tmp)

            with open(os.path.join(tmp, "linux", "meson.build"), encoding="utf-8") as fh:
                self.assertIn("version: '0.16.78',", fh.read())
            with open(gradle_dst, encoding="utf-8") as fh:
                gradle_out = fh.read()
                self.assertIn("versionCode = envVersionCode ?: 178", gradle_out)
                self.assertIn('versionName = envVersionName ?: "0.16.78"', gradle_out)

            metainfo_out = os.path.join(
                tmp, "linux", "data", "io.github.roxybasicneedbot.Krypton-Player.metainfo.xml.in"
            )
            with open(metainfo_out, encoding="utf-8") as fh:
                xml_out = fh.read()
            self.assertIn('<release version="0.16.78" date="2026-12-12">', xml_out)
            self.assertIn('<release version="0.16.4" date="2026-12-12">', xml_out)
            if shutil.which("appstreamcli"):
                res = subprocess.run(
                    ["appstreamcli", "validate", "--no-net", "--explain", metainfo_out],
                    capture_output=True,
                    text=True,
                )
                self.assertEqual(res.returncode, 0, msg=res.stdout + res.stderr)

    def test_explore_gateway_imdb_fallback_and_mtproto_range_proxy(self):
        import unittest.mock as mock
        import urllib.request
        from krypton_player import telegram_mtproto

        # 1. Verify stream_config parsed on verify_token
        good = TelegramApiClient(self.base_url, "VALID-TOKEN-123")
        prof = good.verify_token()
        self.assertIsNotNone(prof.stream_config)
        self.assertEqual(prof.stream_config.api_id, 123456)

        # 2. Verify Explore gateway falls back from broken /tmdb/ -> /imdb/ cleanly
        with mock.patch.object(
            ExploreApiClient,
            "_fetch_tmdb_category",
            side_effect=ApiError("HTTP 502"),
        ):
            gw_fallback = ExploreApiClient(provider="gateway", api_base_url=self.base_url)
            items = gw_fallback.fetch_category("popular_movies")
            self.assertEqual(len(items), 1)
            self.assertEqual(items[0].title, "Gateway IMDb Movie")
            self.assertIn(f"{self.base_url}imdb/image/M/demo.jpg", items[0].poster_url)

        # 3. Verify Range parser and local MTProto HTTP Byte-Range proxy
        self.assertEqual(telegram_mtproto.parse_range_header("bytes=0-", 100), (0, 99))
        self.assertEqual(telegram_mtproto.parse_range_header("bytes=10-19", 100), (10, 19))
        self.assertEqual(telegram_mtproto.parse_range_header("bytes=-5", 100), (95, 99))
        self.assertIsNone(telegram_mtproto.parse_range_header("bytes=500-600", 100))

        payload = bytes((i % 251) for i in range(12000))

        class _FakeClient:
            def is_connected(self):
                return True

            async def get_messages(self, entity, ids):
                return types.SimpleNamespace(
                    document=types.SimpleNamespace(size=len(payload), mime_type="video/mp4"),
                    photo=None,
                    media=True,
                )

            async def iter_download(self, media, offset=0, request_size=524288):
                # Emulate MTProto 4KB aligned offset chunking
                self.last_offset = offset
                pos = offset
                while pos < len(payload):
                    nxt = min(len(payload), pos + 4096)
                    yield payload[pos:nxt]
                    pos = nxt

            async def disconnect(self):
                return None

        fake_client = _FakeClient()
        proxy = telegram_mtproto.TelegramMtprotoProxy()
        proxy._creds = ("fake-bot", 12345, "fakehash")
        proxy._client = fake_client

        from krypton_player.api_client import TelegramVideoItem

        vid = TelegramVideoItem(
            file_id="mt_1",
            title="Large Movie 2GB.mp4",
            file_size=len(payload),
            mime_type="video/mp4",
            chat_id=-100123456,
            message_id=77,
            stream_url="https://example.invalid/api/stream/mt_1",
        )
        with (
            mock.patch.object(telegram_mtproto, "TelegramClient", object),
            mock.patch.object(proxy, "_get_connected_client", new=mock.AsyncMock(return_value=fake_client)),
        ):
            local_url = proxy.resolve_stream_url(vid)
            self.assertTrue(local_url.startswith("http://127.0.0.1:"))

            # Request an unaligned mid-stream Byte-Range across 4KB boundary (5000..9005)
            req = urllib.request.Request(local_url, headers={"Range": "bytes=5000-9005"})
            with urllib.request.urlopen(req, timeout=5) as resp:
                self.assertEqual(resp.status, 206)
                self.assertEqual(resp.headers.get("Content-Range"), f"bytes 5000-9005/{len(payload)}")
                body = resp.read()
                self.assertEqual(body, payload[5000:9006])
                self.assertEqual(fake_client.last_offset, 4096)
        proxy.reset()

    def test_mtproto_bot_file_id_v4_unpack_and_http_fallback_ua(self):
        from unittest import mock
        import urllib.request
        from krypton_player import telegram_mtproto
        from krypton_player.api_client import TelegramVideoItem

        # Build synthetic Bot API v4 video file_id with zero-byte run (RLE-encoded)
        file_ref = b"\x01\x00\x00\x00\xaa\xbb\xcc\xdd"
        header = struct.pack("<ii", 4 | (1 << 25), 4)
        ref_blk = bytes([len(file_ref)]) + file_ref
        pad_len = (4 - (len(ref_blk) % 4)) % 4
        doc_id = 5961669259753950008
        access_hash = -123456789012345678
        raw = header + ref_blk + (b"\x00" * pad_len) + struct.pack("<qqBB", doc_id, access_hash, 30, 4)

        rle = bytearray()
        i = 0
        while i < len(raw):
            if raw[i] == 0:
                cnt = 0
                while i + cnt < len(raw) and raw[i + cnt] == 0 and cnt < 255:
                    cnt += 1
                rle.extend((0, cnt))
                i += cnt
            else:
                rle.append(raw[i])
                i += 1
        encoded = base64.urlsafe_b64encode(bytes(rle)).decode("ascii").rstrip("=")

        unpacked = telegram_mtproto._unpack_bot_file_id_v4(encoded)
        self.assertEqual(unpacked, (4, 4, doc_id, access_hash, file_ref))

        seen_uas: list[str] = []

        class _UaEnforcingHandler(http.server.BaseHTTPRequestHandler):
            def log_message(self, format, *args):
                return

            def do_GET(self):
                ua = self.headers.get("User-Agent", "")
                seen_uas.append(ua)
                if not ua.startswith("KryptonPlayer/"):
                    self.send_error(403, "Bot UA blocked")
                    return
                body = b"FTYP_OK_PAYLOAD"
                self.send_response(200)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

        srv = socketserver.ThreadingTCPServer(("127.0.0.1", 0), _UaEnforcingHandler)
        t = threading.Thread(target=srv.serve_forever, daemon=True)
        t.start()
        proxy = telegram_mtproto.TelegramMtprotoProxy()
        proxy.configure("123456:fake", 99999, "fakehash")
        vid = TelegramVideoItem(
            file_id=encoded,
            title="Switzerland.mp4",
            file_size=15,
            mime_type="video/mp4",
            chat_id=1234,
            message_id=508,
            stream_url=f"http://127.0.0.1:{srv.server_address[1]}/stream?token=secret123",
        )
        try:
            with (
                mock.patch.object(telegram_mtproto, "TelegramClient", object),
                mock.patch.object(proxy, "_ensure_resolved", side_effect=RuntimeError("no session")),
            ):
                local_url = proxy.resolve_stream_url(vid)
                with urllib.request.urlopen(local_url, timeout=5) as resp:
                    self.assertEqual(resp.status, 200)
                    self.assertEqual(resp.read(), b"FTYP_OK_PAYLOAD")
            self.assertTrue(any(ua.startswith("KryptonPlayer/") for ua in seen_uas))
        finally:
            proxy.reset()
            srv.shutdown()
            srv.server_close()

    def test_redacted_api_and_diagnostic_logging(self):
        tmpdir = tempfile.mkdtemp(prefix="krypton_log_test_")
        try:
            log_path = crash_reporting.configure_app_logging(state_dir=tmpdir, level=logging.INFO)
            logging.getLogger("krypton_player.api_client").info(
                "API GET https://arch-core.invalid/stream?token=supersecret123 Authorization: Bearer bearer999 /home/vipxx/video.mp4"
            )
            recent = crash_reporting.get_recent_logs(200, state_dir=tmpdir)
            self.assertIn("API GET https://arch-core.invalid/stream?token=[REDACTED]", recent)
            self.assertIn("Bearer [REDACTED]", recent)
            self.assertIn("/home/[user]/video.mp4", recent)
            self.assertNotIn("supersecret123", recent)
            self.assertNotIn("bearer999", recent)
            self.assertNotIn("/home/vipxx/", recent)
            self.assertTrue(os.path.isfile(log_path))

            crash_reporting.clear_recent_logs(state_dir=tmpdir)
            self.assertEqual(crash_reporting.get_recent_logs(200, state_dir=tmpdir), "")
        finally:
            shutil.rmtree(tmpdir, ignore_errors=True)

    def test_explore_netflix_tmdb_feed_logos_posters_and_artist(self):
        class _Handler(http.server.BaseHTTPRequestHandler):
            def log_message(self, format, *args):
                return

            def do_GET(self):
                if self.path.startswith("/tmdb/trending/all/week"):
                    payload = {
                        "results": [
                            {
                                "id": 93405,
                                "media_type": "tv",
                                "name": "Squid Game",
                                "poster_path": "/sg.jpg",
                                "backdrop_path": "/sg_bg.jpg",
                                "vote_average": 7.9,
                                "first_air_date": "2021-09-17",
                                "overview": "Survival drama.",
                            }
                        ]
                    }
                elif "with_origin_country=KR" in self.path:
                    payload = {
                        "results": [
                            {
                                "id": 93405,
                                "name": "Squid Game",
                                "poster_path": "/sg.jpg",
                                "backdrop_path": "/sg_bg.jpg",
                                "vote_average": 7.9,
                                "first_air_date": "2021-09-17",
                            }
                        ]
                    }
                elif self.path.startswith("/tmdb/person/popular"):
                    payload = {
                        "results": [
                            {
                                "id": 73249,
                                "name": "Lee Jung-jae",
                                "profile_path": "/ljj.jpg",
                                "known_for_department": "Acting",
                            }
                        ]
                    }
                elif "/tmdb/tv/93405/images" in self.path:
                    payload = {
                        "logos": [{"file_path": "/sg_logo.png", "iso_639_1": "en"}]
                    }
                elif self.path.startswith("/tmdb/tv/93405?"):
                    payload = {
                        "id": 93405,
                        "name": "Squid Game",
                        "poster_path": "/sg.jpg",
                        "backdrop_path": "/sg_bg.jpg",
                        "vote_average": 7.9,
                        "vote_count": 14000,
                        "first_air_date": "2021-09-17",
                        "number_of_seasons": 3,
                        "genres": [{"name": "Mystery"}, {"name": "Drama"}],
                        "networks": [{"name": "Netflix"}],
                        "credits": {
                            "cast": [
                                {
                                    "id": 73249,
                                    "name": "Lee Jung-jae",
                                    "character": "Seong Gi-hun",
                                    "profile_path": "/ljj.jpg",
                                }
                            ]
                        },
                        "images": {
                            "logos": [{"file_path": "/sg_logo.png", "iso_639_1": "en"}],
                            "posters": [
                                {"file_path": "/sg_p1.jpg", "width": 2000, "height": 3000, "iso_639_1": "en"}
                            ],
                            "backdrops": [
                                {"file_path": "/sg_b1.jpg", "width": 1920, "height": 1080, "iso_639_1": None}
                            ],
                        },
                        "recommendations": {
                            "results": [
                                {"id": 99966, "media_type": "tv", "name": "All of Us Are Dead", "poster_path": "/aouad.jpg"}
                            ]
                        },
                        "videos": {"results": [{"site": "YouTube", "type": "Trailer", "key": "oqxAJKy0ii4"}]},
                    }
                elif self.path.startswith("/tmdb/person/73249?"):
                    payload = {
                        "id": 73249,
                        "name": "Lee Jung-jae",
                        "profile_path": "/ljj.jpg",
                        "known_for_department": "Acting",
                        "birthday": "1972-12-15",
                        "place_of_birth": "Seoul, South Korea",
                        "biography": "South Korean actor.",
                        "combined_credits": {
                            "cast": [
                                {
                                    "id": 93405,
                                    "media_type": "tv",
                                    "name": "Squid Game",
                                    "poster_path": "/sg.jpg",
                                    "vote_average": 7.9,
                                    "popularity": 95.0,
                                    "vote_count": 14000,
                                }
                            ]
                        },
                        "images": {"profiles": [{"file_path": "/ljj2.jpg", "width": 600, "height": 900}]},
                    }
                else:
                    payload = {"results": []}
                raw = json.dumps(payload).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)

        srv = socketserver.ThreadingTCPServer(("127.0.0.1", 0), _Handler)
        t = threading.Thread(target=srv.serve_forever, daemon=True)
        t.start()
        try:
            gw = ExploreApiClient(
                provider="gateway",
                api_base_url=f"http://127.0.0.1:{srv.server_address[1]}/",
                client_key="testkey",
            )
            feed = gw.fetch_feed()
            self.assertEqual(feed.hero_items[0].title, "Squid Game")
            self.assertTrue(feed.hero_items[0].logo_url.endswith("/tmdb/image/w500/sg_logo.png"))
            row_ids = [rid for rid, _title, _items in feed.rows]
            self.assertIn("kdrama", row_ids)
            self.assertIn("popular_actors", row_ids)

            detail = gw.fetch_detail("93405", "tv")
            self.assertTrue(detail.logo_url.endswith("/tmdb/image/w500/sg_logo.png"))
            self.assertEqual(detail.posters[0].width, 2000)
            self.assertEqual(detail.credits[0].person_id, "73249")
            self.assertEqual(detail.recommendations[0].title, "All of Us Are Dead")
            self.assertEqual(detail.trailer_key, "oqxAJKy0ii4")

            person = gw.fetch_person_detail("73249")
            self.assertEqual(person.name, "Lee Jung-jae")
            self.assertEqual(person.birthday, "1972-12-15")
            self.assertEqual(person.known_for[0].title, "Squid Game")
            self.assertEqual(len(person.images), 1)
        finally:
            srv.shutdown()
            srv.server_close()

    def test_no_manual_api_override_inputs_in_ui_sources(self):
        forbidden = (
            "Custom Backend URL",
            "Custom Backend Override",
            "Custom Client Key",
            "API Settings",
            "Connect a Worker URL",
            "tmdb_api_key_row",
            "api_base_url_row",
        )
        for fname in (
            "explore_detail_view.py",
            "explore_page.py",
            "telegram_page.py",
            "settings_page.py",
            "preferences.py",
            "preferences.blp",
            "onboarding_view.py",
        ):
            with open(os.path.join(PKG_DIR, fname), encoding="utf-8") as fh:
                txt = fh.read()
            for marker in forbidden:
                self.assertNotIn(marker, txt, msg=f"Manual API UI '{marker}' found in {fname}")

    def test_resolve_device_id_persistence_and_permissions(self):
        import stat
        import uuid
        from unittest import mock
        from krypton_player import storage

        with tempfile.TemporaryDirectory() as tmp:
            with mock.patch.object(storage, "CONFIG_DIR", tmp):
                first_id = resolve_device_id()
                parsed = uuid.UUID(first_id)
                self.assertEqual(str(parsed), first_id)

                id_file = os.path.join(tmp, "device_id")
                self.assertTrue(os.path.isfile(id_file))
                mode = stat.S_IMODE(os.stat(id_file).st_mode)
                self.assertEqual(mode, 0o600)

                second_id = resolve_device_id()
                self.assertEqual(second_id, first_id)

    def test_resolve_telegram_image_src_variants(self):
        base = "https://gw.example.org"
        raw_jpeg_b64 = "/9j/" + ("A" * 64)
        raw_png_b64 = "iVBOR" + ("B" * 64)
        raw_webp_b64 = "UklGR" + ("C" * 64)
        raw_gif_b64 = "R0lG" + ("D" * 64)

        self.assertEqual(
            resolve_telegram_image_src(raw_jpeg_b64, base),
            f"data:image/jpeg;base64,{raw_jpeg_b64}",
        )
        self.assertEqual(
            resolve_telegram_image_src(raw_png_b64, base),
            f"data:image/png;base64,{raw_png_b64}",
        )
        self.assertEqual(
            resolve_telegram_image_src(raw_webp_b64, base),
            f"data:image/webp;base64,{raw_webp_b64}",
        )
        self.assertEqual(
            resolve_telegram_image_src(raw_gif_b64, base),
            f"data:image/gif;base64,{raw_gif_b64}",
        )

        data_png = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        self.assertEqual(resolve_telegram_image_src(data_png, base), data_png)
        self.assertEqual(
            resolve_telegram_image_src("https://cdn.example.org/poster.jpg", base),
            "https://cdn.example.org/poster.jpg",
        )
        self.assertEqual(
            resolve_telegram_image_src("/api/thumbnail/AQAD123", base),
            "https://gw.example.org/api/thumbnail/AQAD123",
        )
        self.assertEqual(
            resolve_telegram_image_src("AAMCAgADGQEAAQABAgMEBQYHCAkKCwwNDg8", base),
            "https://gw.example.org/api/thumbnail/AAMCAgADGQEAAQABAgMEBQYHCAkKCwwNDg8",
        )
        # Leading slash on a thumb_file_id must normalize cleanly without double slash
        self.assertEqual(
            resolve_telegram_image_src("/AQAD456", base),
            "https://gw.example.org/api/thumbnail/AQAD456",
        )
        # Bare 24-char MongoDB hex IDs are skipped (falling back to stream_url if is_image)
        mongo_id = "507f1f77bcf86cd799439011"
        self.assertEqual(resolve_telegram_image_src(mongo_id, base), "")
        self.assertEqual(
            resolve_telegram_image_src(mongo_id, base, is_image=True, stream_url="https://gw.example.org/api/stream/f1"),
            "https://gw.example.org/api/stream/f1",
        )
        self.assertEqual(
            resolve_telegram_image_src("", base, is_image=True, stream_url="https://gw.example.org/api/stream/f1"),
            "https://gw.example.org/api/stream/f1",
        )
        self.assertEqual(
            resolve_telegram_image_src("", base, is_image=False, stream_url="https://gw.example.org/api/stream/f1"),
            "",
        )

    def test_fetch_cached_image_magic_bytes_base64_and_error_rejection(self):
        import hashlib
        from unittest import mock
        from krypton_player import api_client

        jpeg_bytes = b"\xff\xd8\xff\xe0" + (b"\x01" * 72)
        png_bytes = base64.b64decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        )
        webp_bytes = b"RIFF\x24\x00\x00\x00WEBP" + (b"\x00" * 64)
        html_error = b"<!DOCTYPE html><html><body><h1>502 Bad Gateway</h1></body></html>" + (b" " * 32)
        json_error = b'{"error":"rate limit exceeded","detail":"retry later","code":429}' + (b" " * 16)

        class _ImageHandler(http.server.BaseHTTPRequestHandler):
            def log_message(self, format, *args):
                return

            def do_GET(self):
                if self.path.startswith("/good.jpg"):
                    self.send_response(200)
                    self.send_header("Content-Type", "image/jpeg")
                    self.send_header("Content-Length", str(len(jpeg_bytes)))
                    self.end_headers()
                    self.wfile.write(jpeg_bytes)
                elif self.path.startswith("/good.webp"):
                    self.send_response(200)
                    self.send_header("Content-Type", "image/webp")
                    self.send_header("Content-Length", str(len(webp_bytes)))
                    self.end_headers()
                    self.wfile.write(webp_bytes)
                elif self.path.startswith("/bad.html"):
                    self.send_response(200)
                    self.send_header("Content-Type", "text/html")
                    self.send_header("Content-Length", str(len(html_error)))
                    self.end_headers()
                    self.wfile.write(html_error)
                elif self.path.startswith("/bad.json"):
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Content-Length", str(len(json_error)))
                    self.end_headers()
                    self.wfile.write(json_error)
                else:
                    self.send_response(404)
                    self.end_headers()

        srv = socketserver.ThreadingTCPServer(("127.0.0.1", 0), _ImageHandler)
        t = threading.Thread(target=srv.serve_forever, daemon=True)
        t.start()
        try:
            with tempfile.TemporaryDirectory() as cache_dir:
                with mock.patch.object(api_client, "IMAGE_CACHE_DIR", cache_dir):
                    # 1. Valid JPEG data:image URI
                    jpeg_uri = "data:image/jpeg;base64," + base64.b64encode(jpeg_bytes).decode("ascii")
                    p_jpeg = fetch_cached_image(jpeg_uri)
                    self.assertIsNotNone(p_jpeg)
                    with open(p_jpeg, "rb") as fh:
                        self.assertEqual(fh.read(), jpeg_bytes)

                    # 2. Valid PNG data:image URI
                    png_uri = "data:image/png;base64," + base64.b64encode(png_bytes).decode("ascii")
                    p_png = fetch_cached_image(png_uri)
                    self.assertIsNotNone(p_png)
                    with open(p_png, "rb") as fh:
                        self.assertEqual(fh.read(), png_bytes)

                    # 3. Invalid HTML masquerading as data:image URI must not cache
                    bad_data_uri = "data:image/jpeg;base64," + base64.b64encode(html_error).decode("ascii")
                    with self.assertLogs(api_client.logger, level="WARNING"):
                        self.assertIsNone(fetch_cached_image(bad_data_uri))

                    # 4. HTTP JPEG + WebP cache properly
                    base_http = f"http://127.0.0.1:{srv.server_address[1]}"
                    p_http_jpg = fetch_cached_image(f"{base_http}/good.jpg")
                    self.assertIsNotNone(p_http_jpg)
                    self.assertTrue(os.path.isfile(p_http_jpg))

                    p_http_webp = fetch_cached_image(f"{base_http}/good.webp")
                    self.assertIsNotNone(p_http_webp)

                    # 5. HTTP 200 HTML/JSON >= 64 bytes must be rejected and poison file unlinked
                    html_url = f"{base_http}/bad.html?token=supersecret123"
                    poison_digest = hashlib.sha256(html_url.encode("utf-8")).hexdigest()[:24]
                    poison_path = os.path.join(cache_dir, f"{poison_digest}.img")
                    with open(poison_path, "wb") as fh:
                        fh.write(html_error)
                    with self.assertLogs(api_client.logger, level="WARNING") as logs:
                        res_html = fetch_cached_image(html_url)
                    self.assertIsNone(res_html)
                    self.assertFalse(os.path.exists(poison_path))
                    self.assertFalse(any("supersecret123" in line for line in logs.output))

                    json_url = f"{base_http}/bad.json"
                    with self.assertLogs(api_client.logger, level="WARNING"):
                        self.assertIsNone(fetch_cached_image(json_url))

                    # 6. HTTP 404 logs warning with scrubbed token and returns None
                    with self.assertLogs(api_client.logger, level="WARNING") as logs_404:
                        self.assertIsNone(fetch_cached_image(f"{base_http}/missing?token=tok_secret_99"))
                    self.assertFalse(any("tok_secret_99" in line for line in logs_404.output))
        finally:
            srv.shutdown()
            srv.server_close()

    def test_telegram_api_full_kotlin_parity_and_explore_categories(self):
        import urllib.parse

        seen_requests: list[tuple[str, str, dict[str, str], str]] = []
        raw_jpeg_b64 = "/9j/" + ("A" * 64)
        raw_png_b64 = "iVBOR" + ("B" * 64)

        class _ParityHandler(http.server.BaseHTTPRequestHandler):
            def log_message(self, format, *args):
                return

            def _record(self, method: str) -> str:
                length = int(self.headers.get("Content-Length") or 0)
                body = self.rfile.read(length).decode("utf-8") if length > 0 else ""
                hdrs = {k.lower(): v for k, v in self.headers.items()}
                seen_requests.append((method, self.path, hdrs, body))
                return body

            def _send_json(self, code: int, payload: dict):
                raw = json.dumps(payload).encode("utf-8")
                self.send_response(code)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)

            def do_GET(self):
                self._record("GET")
                if self.path.startswith("/api/auth/verify"):
                    self._send_json(
                        200,
                        {
                            "success": True,
                            "user_id": 77,
                            "username": "parity_user",
                            "first_name": "Parity",
                            "profile_photo": raw_jpeg_b64,
                        },
                    )
                elif self.path.startswith("/api/user/profile"):
                    self._send_json(
                        200,
                        {
                            "first_name": "Parity",
                            "username": "parity_user",
                            "profile_photo": raw_png_b64,
                        },
                    )
                elif self.path.startswith("/api/videos"):
                    self._send_json(
                        200,
                        {
                            "videos": [
                                {
                                    "_id": "65a1b2c3d4e5f60718293041",
                                    "file_id": "vid_file_1",
                                    "file_name": "Clip.mp4",
                                    "file_size": 4096,
                                    "thumb_file_id": "AAMC_THUMB_1",
                                    "chat_id": 77,
                                    "user_id": 77,
                                },
                                {
                                    "id": "alt_id_2",
                                    "file_id": "img_file_2",
                                    "file_name": "Poster.png",
                                    "mime_type": "image/png",
                                    "thumb_url": "507f1f77bcf86cd799439011",
                                    "chat_id": 77,
                                    "user_id": 77,
                                },
                            ]
                        },
                    )
                elif self.path.startswith("/api/channels/555/posts"):
                    self._send_json(
                        200,
                        {
                            "posts": [
                                {
                                    "post_id": "555_10",
                                    "channel_id": 0,
                                    "message_id": 10,
                                    "post_type": "album",
                                    "caption": "Season Pack",
                                    "date": "2026-12-10T10:00:00Z",
                                    "media_items": [
                                        {
                                            "type": "video",
                                            "file_id": "alb_v1",
                                            "file_name": "Ep01.mkv",
                                            "file_size": 1024,
                                            "duration": 1800,
                                            "width": 1920,
                                            "height": 1080,
                                            "thumb_file_id": "AQAD_ALB_1",
                                        },
                                        {"type": "photo", "file_id": "alb_p2"},
                                    ],
                                    "views": 1200,
                                    "forwards": 45,
                                }
                            ]
                        },
                    )
                elif self.path.startswith("/api/channels/555/stats"):
                    self._send_json(
                        200,
                        {
                            "total": 42,
                            "video": 20,
                            "photo": 10,
                            "album": 5,
                            "text": 4,
                            "document": 2,
                            "audio": 1,
                        },
                    )
                elif self.path.startswith("/api/channels"):
                    self._send_json(
                        200,
                        {
                            "channels": [
                                {
                                    "channel_id": 555,
                                    "channel_username": "demo_chan",
                                    "channel_title": "Demo Channel",
                                    "channel_photo": raw_jpeg_b64,
                                    "member_count": 100,
                                    "video_count": 20,
                                    "post_count": 42,
                                }
                            ]
                        },
                    )
                elif self.path.startswith("/tmdb/movie/upcoming"):
                    self._send_json(200, {"results": [{"id": 301, "title": "Upcoming Film", "release_date": "2027-01-01"}]})
                elif self.path.startswith("/tmdb/tv/top_rated"):
                    self._send_json(200, {"results": [{"id": 401, "name": "Top Series", "first_air_date": "2024-02-02"}]})
                else:
                    self._send_json(404, {"detail": "Not found"})

            def do_POST(self):
                body = self._record("POST")
                if self.path.startswith("/api/share/create"):
                    parsed_body = json.loads(body or "{}")
                    self._send_json(
                        200,
                        {
                            "share_url": f"https://share.example.org/{parsed_body.get('file_id')}",
                            "expires_at": "2026-12-13T18:00:00Z",
                        },
                    )
                elif self.path.startswith("/api/channels/555/refresh"):
                    self._send_json(200, {"success": True})
                else:
                    self._send_json(404, {"detail": "Not found"})

            def do_DELETE(self):
                self._record("DELETE")
                if self.path.startswith("/api/videos/"):
                    self._send_json(200, {"success": True})
                else:
                    self._send_json(404, {"detail": "Not found"})

        srv = socketserver.ThreadingTCPServer(("127.0.0.1", 0), _ParityHandler)
        t = threading.Thread(target=srv.serve_forever, daemon=True)
        t.start()
        try:
            base = f"http://127.0.0.1:{srv.server_address[1]}/"
            client = TelegramApiClient(base, "TOK-PARITY", client_key="CLIENT-KEY-42")
            expected_dev_id = resolve_device_id()

            prof = client.verify_token()
            self.assertEqual(prof.profile_photo, f"data:image/jpeg;base64,{raw_jpeg_b64}")

            user_prof = client.get_user_profile()
            self.assertEqual(user_prof.username, "parity_user")
            self.assertEqual(user_prof.profile_photo, f"data:image/png;base64,{raw_png_b64}")

            vids = client.get_videos()
            self.assertEqual(len(vids), 2)
            self.assertEqual(vids[0].db_id, "65a1b2c3d4e5f60718293041")
            self.assertEqual(vids[0].thumb_file_id, "AAMC_THUMB_1")
            self.assertEqual(vids[0].thumb_url, f"{base}api/thumbnail/AAMC_THUMB_1")
            self.assertEqual(vids[1].db_id, "alt_id_2")
            self.assertEqual(vids[1].thumb_url, vids[1].stream_url)

            chans = client.get_channels()
            self.assertEqual(chans[0].photo, f"data:image/jpeg;base64,{raw_jpeg_b64}")

            self.assertTrue(client.delete_video("65a1b2c3d4e5f60718293041"))
            self.assertEqual(
                client.create_share_link("vid_file_1", duration_hours=48),
                "https://share.example.org/vid_file_1",
            )
            self.assertTrue(client.refresh_channel(555))

            posts = client.get_channel_posts(555, skip=10, limit=25, q="season", post_type="album")
            self.assertEqual(len(posts), 1)
            self.assertIsInstance(posts[0], TelegramChannelPostItem)
            self.assertEqual(posts[0].channel_id, 555)
            self.assertEqual(posts[0].media_count, 2)
            self.assertEqual(len(posts[0].media_items), 2)
            self.assertEqual(posts[0].title, "Ep01.mkv")
            self.assertEqual(posts[0].thumb_url, f"{base}api/thumbnail/AQAD_ALB_1")
            self.assertEqual(posts[0].views, 1200)
            self.assertEqual(posts[0].forwards, 45)

            stats = client.get_channel_stats(555)
            self.assertEqual(stats["total"], 42)
            self.assertEqual(stats["album"], 5)

            # Verify X-Device-Id, X-Arch-Client-Key, and query parameters sent on wire
            for _method, _path, hdrs, _body in seen_requests:
                self.assertEqual(hdrs.get("x-device-id"), expected_dev_id)
                self.assertEqual(hdrs.get("x-arch-client-key"), "CLIENT-KEY-42")
                self.assertTrue(hdrs.get("user-agent", "").startswith("KryptonPlayer/"))

            posts_req = [p for m, p, _, _ in seen_requests if m == "GET" and "/posts" in p][0]
            qs = urllib.parse.parse_qs(urllib.parse.urlparse(posts_req).query)
            self.assertEqual(qs.get("skip"), ["10"])
            self.assertEqual(qs.get("limit"), ["25"])
            self.assertEqual(qs.get("q"), ["season"])
            self.assertEqual(qs.get("type"), ["album"])

            share_req_body = json.loads([b for m, p, _, b in seen_requests if m == "POST" and "/share/create" in p][0])
            self.assertEqual(share_req_body, {"file_id": "vid_file_1", "duration_hours": 48})

            # ExploreApiClient upcoming & top_rated_tv
            gw = ExploreApiClient(provider="gateway", api_base_url=base, client_key="CLIENT-KEY-42")
            self.assertIn("upcoming", [cid for cid, _ in ExploreApiClient.CATEGORIES])
            self.assertIn("top_rated_tv", [cid for cid, _ in ExploreApiClient.CATEGORIES])
            self.assertIn("upcoming", [cid for cid, _ in ExploreApiClient.FEED_SECTIONS])
            self.assertIn("top_rated_tv", [cid for cid, _ in ExploreApiClient.FEED_SECTIONS])
            self.assertEqual(gw.fetch_category("upcoming")[0].title, "Upcoming Film")
            self.assertEqual(gw.fetch_category("top_rated_tv")[0].title, "Top Series")

            # Verify GSettings schema contains telegram-profile-photo cleanly
            schema_path = os.path.join(SRC_PARENT, "data", "io.github.roxybasicneedbot.Krypton-Player.gschema.xml")
            with open(schema_path, encoding="utf-8") as fh:
                schema_xml = fh.read()
            self.assertIn('<key name="telegram-profile-photo" type="s">', schema_xml)
        finally:
            srv.shutdown()
            srv.server_close()

    def test_window_click_gesture_hub_transition_no_left_clk_crash(self):
        """Regression test for Sentry KRYPTON-PLAYER-LINUX-2 (_left_clk AttributeError)."""
        import ast
        from krypton_player.utils import PrimaryClick, SecondaryClick

        win_path = os.path.join(PKG_DIR, "window.py")
        with open(win_path, encoding="utf-8") as fh:
            win_src = fh.read()
        tree = ast.parse(win_src)

        cls_node = next(
            n for n in tree.body if isinstance(n, ast.ClassDef) and n.name == "KryptonWindow"
        )
        methods = {
            n.name: n
            for n in cls_node.body
            if isinstance(n, ast.FunctionDef)
            and n.name in ("__init__", "_on_click_pressed", "_on_click_released")
        }
        init_src = ast.get_source_segment(win_src, methods["__init__"]) or ""
        self.assertIn("self._left_clk", init_src)
        self.assertIn("self._right_clk", init_src)
        self.assertIn("self._player_pressed_buttons", init_src)

        # Compile and execute real _on_click_pressed / _on_click_released against a mock window
        class _FakeSettings:
            @staticmethod
            def get_int(key: str) -> int:
                return 0

        ns = {
            "settings": _FakeSettings(),
            "PrimaryClick": PrimaryClick,
            "SecondaryClick": SecondaryClick,
            "GLib": GLib,
            "timeout_add_once": lambda ms, fn: 99,
        }
        mod_ast = ast.Module(
            body=[methods["_on_click_pressed"], methods["_on_click_released"]],
            type_ignores=[],
        )
        ast.fix_missing_locations(mod_ast)
        exec(compile(mod_ast, win_path, "exec"), ns)

        class _MockWindow:
            def __init__(self):
                self.start_page = type("StartPage", (), {"props": type("Props", (), {"visible": True})()})()
                self._left_clk = 0
                self._right_clk = 0
                self._player_pressed_buttons = set()
                self.skip_pause_obs_count = 0
                self._is_inactive = False
                self._click_delay_id = 0
                self._click_holding = False
                self._double_click_time = 250
                self.paused_calls = 0
                self.ui_shown = 0
                self.mpv = type("Mpv", (), {"commands": [], "command_async": lambda m, *a: m.commands.append(a)})()

            def _is_hovering_ui(self):
                return False

            def _cycle_pause(self):
                self.paused_calls += 1

            def _click_cycle_pause(self):
                self._cycle_pause()

            def _show_ui(self):
                self.ui_shown += 1

            def hide_ui_timeout(self):
                pass

        w = _MockWindow()
        # 1. Press happens while Hub/Telegram start_page is visible; opening video hides start_page before release
        ns["_on_click_pressed"](w, None, 1, 100.0, 200.0, "MBTN_LEFT")
        w.start_page.props.visible = False
        ns["_on_click_released"](w, None, 1, 100.0, 200.0, "MBTN_LEFT")
        self.assertEqual(w._click_delay_id, 0)
        self.assertEqual(w.paused_calls, 0)
        self.assertEqual(w.mpv.commands, [])

        # 2. Normal press + release inside player arms single-click pause timer
        ns["_on_click_pressed"](w, None, 1, 100.0, 200.0, "MBTN_LEFT")
        ns["_on_click_released"](w, None, 1, 100.0, 200.0, "MBTN_LEFT")
        self.assertEqual(w._click_delay_id, 99)

    def test_appearance_css_presets_fonts_and_schema(self):
        from gi.repository import Gtk
        from krypton_player.appearance import (
            DARK_THEME_PRESETS,
            build_appearance_css,
            normalize_hex_color,
        )

        self.assertEqual(normalize_hex_color("#ABC"), "#aabbcc")
        self.assertEqual(normalize_hex_color("not-a-color", "#070708"), "#070708")

        class _MockSettings:
            def __init__(self, vals):
                self._vals = dict(vals)

            def get_string(self, k):
                return str(self._vals.get(k, ""))

            def get_int(self, k):
                return int(self._vals.get(k, 15))

            def get_boolean(self, k):
                return bool(self._vals.get(k, True))

        for dark_flag, vals in (
            (
                True,
                {
                    "ui-theme": "dark",
                    "ui-contrast": "strong",
                    "ui-font": "Inter; color: red",
                    "ui-font-size": 16,
                    "dark-theme-preset": "custom",
                    "dark-bg-color": "#090b12",
                    "accent-color": "#e5484d",
                    "player-pill-controls": True,
                },
            ),
            (
                False,
                {
                    "ui-theme": "light",
                    "ui-contrast": "default",
                    "ui-font": "system",
                    "ui-font-size": 14,
                    "dark-theme-preset": "oled",
                    "dark-bg-color": "#000000",
                    "accent-color": "#3584e4",
                    "player-pill-controls": False,
                },
            ),
        ):
            css = build_appearance_css(_MockSettings(vals), effective_dark=dark_flag)
            self.assertNotIn("; color: red", css)
            errs = []
            prov = Gtk.CssProvider()
            prov.connect("parsing-error", lambda _p, _s, e: errs.append(e.message))
            prov.load_from_string(css)
            self.assertEqual(errs, [], f"CSS errors for dark={dark_flag}: {errs}")

        self.assertIn("oled", DARK_THEME_PRESETS)
        schema_path = os.path.join(SRC_PARENT, "data", "io.github.roxybasicneedbot.Krypton-Player.gschema.xml")
        with open(schema_path, encoding="utf-8") as fh:
            schema_xml = fh.read()
        for key_name in (
            "ui-theme",
            "ui-contrast",
            "ui-font",
            "ui-font-size",
            "dark-theme-preset",
            "dark-bg-color",
            "accent-color",
            "player-pill-controls",
            "custom-shortcuts",
        ):
            self.assertIn(f'<key name="{key_name}"', schema_xml)

    def test_shortcuts_prev_next_defaults_custom_persistence_and_mpv_map(self):
        from krypton_player.shortcuts import (
            SHORTCUT_DEFINITIONS,
            build_mpv_override_conf,
            get_shortcut_accel,
            gtk_accel_to_mpv,
            load_custom_shortcuts,
            reset_all_shortcuts,
            save_custom_shortcut,
            translate_mpv_to_gtk,
        )

        by_id = {d.id: d for d in SHORTCUT_DEFINITIONS}
        self.assertEqual(by_id["win.previous"].default_accel, "<Shift>p")
        self.assertEqual(by_id["win.next"].default_accel, "<Shift>n")
        self.assertEqual(gtk_accel_to_mpv("<Shift>n"), "Shift+n")
        self.assertEqual(gtk_accel_to_mpv("<Control>Right"), "Ctrl+RIGHT")
        self.assertEqual(gtk_accel_to_mpv("space"), "SPACE")
        self.assertEqual(translate_mpv_to_gtk("PGUP"), "Page_Up")

        class _Key:
            @staticmethod
            def get_value_type():
                return type("T", (), {"dup_string": staticmethod(lambda: "s")})()

        class _Schema:
            @staticmethod
            def has_key(k):
                return k == "custom-shortcuts"

            @staticmethod
            def get_key(k):
                return _Key()

        class _FakeSettings:
            def __init__(self):
                self._v = "{}"

            def get_property(self, name):
                return _Schema() if name == "settings-schema" else None

            def get_string(self, _k):
                return self._v

            def set_string(self, _k, v):
                self._v = v

        st = _FakeSettings()
        self.assertEqual(get_shortcut_accel(st, "win.next"), "<Shift>n")
        save_custom_shortcut(st, "win.next", "<Control>Right")
        self.assertEqual(get_shortcut_accel(st, "win.next"), "<Control>Right")
        save_custom_shortcut(st, "mpv:fullscreen", "<Control>f")
        conf = build_mpv_override_conf(st)
        self.assertIn("f ignore", conf)
        self.assertIn("Ctrl+f", conf)
        self.assertIn("cycle fullscreen", conf)
        reset_all_shortcuts(st)
        self.assertEqual(load_custom_shortcuts(st), {})

    def test_explore_detail_disney_layout_and_css_valid(self):
        from concurrent.futures import ThreadPoolExecutor
        from gi.repository import Gtk
        from krypton_player.api_client import (
            ExploreCredit,
            ExploreImageAsset,
            ExploreMediaDetail,
            ExploreMediaItem,
        )
        from krypton_player.explore_detail_view import (
            _build_detail_assets_panel,
            _build_detail_hero,
            _build_detail_specs_panel,
            _build_detail_suggested_panel,
            _format_duration_or_seasons,
            open_title_detail_dialog,
        )

        # 1. Verify entire style.css parses with zero GTK4 CSS errors
        css_path = os.path.join(PKG_DIR, "style.css")
        with open(css_path, encoding="utf-8") as fh:
            css_text = fh.read()
        for cls_name in (
            ".krypton-detail-hero-stage",
            ".krypton-detail-scrim",
            ".krypton-detail-cta-primary",
            ".krypton-detail-cta-secondary",
            ".krypton-detail-tab-bar",
            ".krypton-studio-pill",
            ".krypton-cert-badge",
            ".krypton-video-card",
            ".krypton-episode-card",
            ".krypton-company-hero-banner",
            ".krypton-asset-viewer-stage",
        ):
            self.assertIn(cls_name, css_text)

        errs = []
        prov = Gtk.CssProvider()
        prov.connect("parsing-error", lambda _p, _s, e: errs.append(e.message))
        prov.load_from_string(css_text)
        self.assertEqual(errs, [], f"style.css parsing errors: {errs}")

        # 2. Verify duration/seasons formatter
        self.assertEqual(
            _format_duration_or_seasons(
                ExploreMediaDetail(item_id="1", title="Movie", media_type="movie", runtime_min=141)
            ),
            "2h 21m",
        )
        self.assertEqual(
            _format_duration_or_seasons(
                ExploreMediaDetail(item_id="2", title="Show", media_type="tv", seasons_count=3)
            ),
            "3 Seasons",
        )

        # 3. Verify GTK widget tree assembly + NavigationView in-flow pushing when display available
        from gi.repository import Adw

        if not Gtk.init_check():
            return
        Adw.init()

        from krypton_player.api_client import (
            ExploreCompany,
            ExploreReview,
            ExploreSeasonBrief,
            ExploreVideoAsset,
            ExploreWatchProvider,
        )
        from krypton_player.explore_detail_view import (
            open_artist_dialog,
            open_company_page,
            open_poster_lightbox,
        )
        from krypton_player.explore_page import ExplorePage

        comp = ExploreCompany(
            company_id="25",
            name="20th Century Fox",
            origin_country="US",
            kind="company",
        )
        detail = ExploreMediaDetail(
            item_id="281338",
            title="War for the Planet of the Apes",
            media_type="movie",
            rating=7.3,
            vote_count=8900,
            year="2017",
            runtime_min=141,
            genres=["Science Fiction", "Action-Adventure"],
            overview="Caesar and his apes are forced into a deadly conflict with an army of humans.",
            tagline="For freedom. For family. For the planet.",
            credits=[ExploreCredit(name="Andy Serkis", role="Caesar", category="actor", person_id="1333")],
            crew=[ExploreCredit(name="Matt Reeves", role="Director", category="crew", person_id="32278")],
            posters=[
                ExploreImageAsset(url="https://example.com/p.jpg", full_url="https://example.com/p.jpg", width=1000, height=1500, lang="en", kind="poster"),
                ExploreImageAsset(url="https://example.com/p2.jpg", full_url="https://example.com/p2.jpg", width=2000, height=3000, lang="en", kind="poster"),
            ],
            backdrops=[ExploreImageAsset(url="https://example.com/b.jpg", full_url="https://example.com/b.jpg", width=1920, height=1080, lang="en", kind="backdrop")],
            recommendations=[ExploreMediaItem(item_id="119450", title="Dawn of the Planet of the Apes", media_type="movie")],
            trailer_key="abc123",
            status="Released",
            certification="PG-13",
            network_names=["20th Century Fox"],
            companies=[comp],
            videos=[ExploreVideoAsset(key="abc123", name="Official Trailer", video_type="Trailer", official=True)],
            watch_providers=[ExploreWatchProvider(provider_id="337", name="Disney Plus", category="stream")],
            reviews=[ExploreReview(author="FilmCritic", content="A stunning conclusion.", rating=9.0, created_at="2017-07-14")],
            seasons=[ExploreSeasonBrief(season_number=1, name="Season 1", episode_count=8)],
            collection_id="173710",
            collection_name="Planet of the Apes (Reboot) Collection",
            collection_parts=[ExploreMediaItem(item_id="281338", title="War for the Planet of the Apes", media_type="movie")],
            budget=150000000,
            revenue=490700000,
        )

        def collect_labels(widget):
            labels = []
            if isinstance(widget, Gtk.Label):
                labels.append(widget.get_text())
            child = widget.get_first_child()
            while child is not None:
                labels.extend(collect_labels(child))
                child = child.get_next_sibling()
            return labels

        with ThreadPoolExecutor(max_workers=1) as pool:
            seen_details = []
            hero = _build_detail_hero(
                None,
                detail,
                None,
                pool,
                on_see_details=lambda: seen_details.append(True),
                build_client_fn=lambda: None,
            )
            self.assertIn("krypton-detail-hero-stage", hero.get_css_classes())
            hero_texts = collect_labels(hero)
            self.assertIn("PG-13", hero_texts)
            self.assertIn("WAR FOR THE PLANET OF THE APES", hero_texts)
            self.assertIn("WATCH TRAILER", hero_texts)
            self.assertIn("SEE DETAILS", hero_texts)
            self.assertTrue(any("2017 • 2h 21m" in t for t in hero_texts))

            assets = _build_detail_assets_panel(None, detail, lambda: None, None, pool)
            assets_texts = collect_labels(assets)
            self.assertIn("Studios & Networks", assets_texts)
            self.assertIn("TMDb Posters", assets_texts)
            self.assertIn("Scene Backdrops", assets_texts)
            self.assertIn("Trailers & Featurettes", assets_texts)
            self.assertIn("Cast & Artists", assets_texts)
            self.assertIn("Key Crew", assets_texts)

            sugg = _build_detail_suggested_panel(None, detail, lambda: None, None, pool)
            self.assertIn("More Like This", collect_labels(sugg))

            specs = _build_detail_specs_panel(None, detail, build_client_fn=lambda: None, pool=pool)
            specs_texts = collect_labels(specs)
            self.assertIn("Release Year", specs_texts)
            self.assertIn("2h 21m", specs_texts)
            self.assertIn("$150.0M", specs_texts)
            self.assertIn("$490.7M", specs_texts)
            self.assertIn("Disney Plus", specs_texts)
            self.assertIn("Reviews", specs_texts)

            # Verify unified Adw.NavigationView pushing & Back navigation (zero modal dialogs)
            ep_page = ExplorePage(
                on_open_url_in_player=lambda _u: None,
                get_parent_window=lambda: None,
            )
            self.assertFalse(ep_page.can_go_back())
            nv = ep_page._nav_view

            class _DeadClient:
                client_key = ""
                def fetch_detail(self, *_a):
                    raise RuntimeError("offline test")
                def fetch_company_detail(self, *_a):
                    raise RuntimeError("offline test")
                def fetch_person_detail(self, *_a):
                    raise RuntimeError("offline test")

            open_title_detail_dialog(None, ExploreMediaItem(item_id="281338", title=detail.title, media_type="movie"), lambda: _DeadClient(), pool, nav_view=nv)
            self.assertTrue(ep_page.can_go_back())
            open_company_page(None, comp, lambda: _DeadClient(), pool, nav_view=nv)
            open_artist_dialog(None, "1333", "Andy Serkis", lambda: _DeadClient(), pool, nav_view=nv)
            open_poster_lightbox(None, detail.posters[0], detail.title, None, pool, nav_view=nv, assets=detail.posters, initial_index=1)
            self.assertEqual(nv.get_navigation_stack().get_n_items(), 5)
            ep_page.pop_to_root()
            self.assertEqual(nv.get_navigation_stack().get_n_items(), 1)
            self.assertFalse(ep_page.can_go_back())

    def test_explore_api_company_season_collection_and_watch_providers(self):
        class _ParityHandler(http.server.BaseHTTPRequestHandler):
            def log_message(self, *args):
                return

            def do_GET(self):
                if self.path.startswith("/tmdb/movie/281338"):
                    payload = {
                        "id": 281338,
                        "title": "War for the Planet of the Apes",
                        "overview": "Caesar fights back.",
                        "tagline": "For freedom.",
                        "runtime": 141,
                        "release_date": "2017-07-14",
                        "vote_average": 7.3,
                        "vote_count": 8900,
                        "budget": 150000000,
                        "revenue": 490700000,
                        "original_language": "en",
                        "status": "Released",
                        "genres": [{"name": "Science Fiction"}],
                        "production_companies": [{"id": 25, "name": "20th Century Fox", "logo_path": "/fox.png", "origin_country": "US"}],
                        "belongs_to_collection": {"id": 173710, "name": "Planet of the Apes Collection", "poster_path": "/coll.jpg"},
                        "release_dates": {"results": [{"iso_3166_1": "US", "release_dates": [{"certification": "PG-13"}]}]},
                        "credits": {
                            "cast": [{"id": 1333, "name": "Andy Serkis", "character": "Caesar", "profile_path": "/as.jpg"}],
                            "crew": [{"id": 32278, "name": "Matt Reeves", "job": "Director", "profile_path": "/mr.jpg"}],
                        },
                        "videos": {"results": [{"key": "xyz999", "name": "Main Trailer", "site": "YouTube", "type": "Trailer", "official": True}]},
                        "images": {
                            "logos": [{"file_path": "/logo.png", "iso_639_1": "en"}],
                            "posters": [{"file_path": "/pos.jpg", "width": 1000, "height": 1500, "iso_639_1": "en"}],
                            "backdrops": [{"file_path": "/bg.jpg", "width": 1920, "height": 1080}],
                        },
                        "watch/providers": {"results": {"US": {"flatrate": [{"provider_id": 8, "provider_name": "Netflix", "logo_path": "/nf.png"}]}}},
                        "reviews": {"results": [{"author": "Alice", "content": "Masterpiece", "created_at": "2020-01-01", "author_details": {"rating": 9.0}}]},
                        "recommendations": {"results": [{"id": 119450, "title": "Dawn of the Planet of the Apes", "poster_path": "/d.jpg"}]},
                        "similar": {"results": [{"id": 61791, "title": "Rise of the Planet of the Apes", "poster_path": "/r.jpg"}]},
                    }
                elif self.path.startswith("/tmdb/collection/173710"):
                    payload = {"id": 173710, "name": "Planet of the Apes Collection", "parts": [{"id": 61791, "title": "Rise", "release_date": "2011-08-05", "poster_path": "/r.jpg"}]}
                elif self.path.startswith("/tmdb/company/25"):
                    payload = {"id": 25, "name": "20th Century Fox", "logo_path": "/fox.png", "origin_country": "US", "headquarters": "Los Angeles", "homepage": "https://fox.example"}
                elif self.path.startswith("/tmdb/discover/movie"):
                    payload = {"results": [{"id": 281338, "title": "War for the Planet of the Apes", "poster_path": "/w.jpg"}]}
                elif self.path.startswith("/tmdb/discover/tv"):
                    payload = {"results": [{"id": 999, "name": "Fox Series", "poster_path": "/s.jpg"}]}
                elif self.path.startswith("/tmdb/network/49"):
                    payload = {"id": 49, "name": "HBO", "logo_path": "/hbo.png", "origin_country": "US", "headquarters": "New York"}
                elif self.path.startswith("/tmdb/tv/999/season/1"):
                    payload = {"episodes": [{"episode_number": 1, "season_number": 1, "name": "Pilot", "runtime": 58, "still_path": "/ep1.jpg", "vote_average": 8.4}]}
                else:
                    payload = {"results": []}
                raw = json.dumps(payload).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)

        httpd = socketserver.TCPServer(("127.0.0.1", 0), _ParityHandler)
        t = threading.Thread(target=httpd.serve_forever, daemon=True)
        t.start()
        try:
            base = f"http://127.0.0.1:{httpd.server_address[1]}/"
            c = ExploreApiClient(provider="gateway", api_base_url=base)
            d = c.fetch_detail("281338", "movie")
            self.assertEqual(d.certification, "PG-13")
            self.assertEqual(d.companies[0].company_id, "25")
            self.assertEqual(d.crew[0].name, "Matt Reeves")
            self.assertEqual(d.videos[0].key, "xyz999")
            self.assertEqual(d.watch_providers[0].name, "Netflix")
            self.assertEqual(d.reviews[0].author, "Alice")
            self.assertEqual(d.collection_parts[0].item_id, "61791")
            self.assertEqual(d.similar[0].item_id, "61791")

            comp_d = c.fetch_company_detail("25", "company")
            self.assertEqual(comp_d.headquarters, "Los Angeles")
            self.assertEqual(comp_d.movies[0].item_id, "281338")
            self.assertEqual(comp_d.shows[0].item_id, "999")

            net_d = c.fetch_company_detail("49", "network")
            self.assertEqual(net_d.name, "HBO")
            self.assertEqual(net_d.shows[0].item_id, "999")

            eps = c.fetch_tv_season("999", 1)
            self.assertEqual(eps[0].name, "Pilot")
            self.assertEqual(eps[0].runtime_min, 58)
        finally:
            httpd.shutdown()
            httpd.server_close()


if __name__ == "__main__":
    unittest.main()
