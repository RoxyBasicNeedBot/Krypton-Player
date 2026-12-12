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

from krypton_player.api_client import ApiError, ExploreApiClient, TelegramApiClient  # noqa: E402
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


if __name__ == "__main__":
    unittest.main()
