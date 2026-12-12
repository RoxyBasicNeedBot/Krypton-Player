import http.server
import json
import os
import shutil
import socketserver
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


if __name__ == "__main__":
    unittest.main()
