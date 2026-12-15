#!/usr/bin/env python3
"""Unit tests for GitHub Release -> Telegram Forum Topic distributor."""

import argparse
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import distribute_release_telegram as dist  # noqa: E402


class TestDistributeReleaseTelegram(unittest.TestCase):
    def test_parse_topic_id_numeric_and_tme_links(self) -> None:
        self.assertEqual(dist.parse_topic_id("42"), 42)
        self.assertEqual(dist.parse_topic_id(105), 105)
        self.assertEqual(dist.parse_topic_id("https://t.me/c/2199999999/18"), 18)
        self.assertEqual(dist.parse_topic_id("https://t.me/c/2199999999/18/502"), 18)
        self.assertEqual(dist.parse_topic_id("https://t.me/KryptonForum/77/9"), 77)
        self.assertIsNone(dist.parse_topic_id(""))
        self.assertIsNone(dist.parse_topic_id("0"))
        self.assertIsNone(dist.parse_topic_id(None))
        self.assertIsNone(dist.parse_topic_id("not_a_topic"))

    def test_route_matching_android_linux_windows_macos_ios_and_custom_json(self) -> None:
        env = {
            "TG_TOPIC_ANDROID": "17",
            "TG_TOPIC_LINUX": "https://t.me/KryptonPlayer/497",
            "TG_TOPIC_WINDOWS": "https://t.me/KryptonPlayer/496",
            "TG_TOPIC_MACOS": "https://t.me/KryptonPlayer/504",
            "TG_TOPIC_IOS": "https://t.me/KryptonPlayer/500",
            "TG_TOPIC_DEFAULT": "99",
            "TG_TOPIC_ROUTES_JSON": json.dumps([
                {"pattern": "*.snap", "topic_id": 55, "label": "Snap Store", "emoji": "🌀"},
            ]),
        }
        routes = dist.build_topic_routes(env)

        snap_route = dist.match_asset_route("krypton-player_1.9.3_amd64.snap", routes)
        self.assertIsNotNone(snap_route)
        self.assertEqual(snap_route.topic_id, 55)

        apk_route = dist.match_asset_route("kryptonplayer-v0.16.73-arm64-v8a.apk", routes)
        self.assertIsNotNone(apk_route)
        self.assertEqual(apk_route.key, "android")
        self.assertEqual(apk_route.topic_id, 17)

        flatpak_route = dist.match_asset_route("KryptonPlayer-linux-x86_64.flatpak", routes)
        self.assertIsNotNone(flatpak_route)
        self.assertEqual(flatpak_route.key, "linux")
        self.assertEqual(flatpak_route.topic_id, 497)

        src_route = dist.match_asset_route("KryptonPlayer-linux-source.tar.xz", routes)
        self.assertIsNotNone(src_route)
        self.assertEqual(src_route.topic_id, 497)

        win_exe = dist.match_asset_route("KryptonPlayer-Setup-x64.exe", routes)
        self.assertIsNotNone(win_exe)
        self.assertEqual(win_exe.key, "windows")
        self.assertEqual(win_exe.topic_id, 496)

        win_msix = dist.match_asset_route("KryptonPlayer-x64.msix", routes)
        self.assertIsNotNone(win_msix)
        self.assertEqual(win_msix.topic_id, 496)

        win_zip = dist.match_asset_route("KryptonPlayer-win-x64-portable.zip", routes)
        self.assertIsNotNone(win_zip)
        self.assertEqual(win_zip.key, "windows")
        self.assertEqual(win_zip.topic_id, 496)

        mac_dmg = dist.match_asset_route("KryptonPlayer-arm64.dmg", routes)
        self.assertIsNotNone(mac_dmg)
        self.assertEqual(mac_dmg.key, "macos")
        self.assertEqual(mac_dmg.topic_id, 504)

        mac_darwin = dist.match_asset_route("KryptonPlayer-darwin-universal.zip", routes)
        self.assertIsNotNone(mac_darwin)
        self.assertEqual(mac_darwin.key, "macos")
        self.assertEqual(mac_darwin.topic_id, 504)

        ios_ipa = dist.match_asset_route("KryptonPlayer-iOS.ipa", routes)
        self.assertIsNotNone(ios_ipa)
        self.assertEqual(ios_ipa.key, "ios")
        self.assertEqual(ios_ipa.topic_id, 500)

        misc_route = dist.match_asset_route("extra-bundle.zip", routes)
        self.assertIsNotNone(misc_route)
        self.assertEqual(misc_route.topic_id, 99)

    def test_filter_and_sort_assets(self) -> None:
        assets = [
            {"name": "app-x86-release.apk", "size": 55_000_000},
            {"name": "KryptonPlayer-linux.sha256", "size": 256},
            {"name": "KryptonPlayer-linux-source.tar.xz", "size": 1_200_000},
            {"name": "app-arm64-v8a-release.apk", "size": 62_000_000},
            {"name": "KryptonPlayer-linux-x86_64.flatpak", "size": 85_000_000},
            {"name": "app-universal-release.apk", "size": 110_000_000},
        ]

        all_res = dist.filter_and_sort_assets(assets, apk_filter="all")
        names_all = [a["name"] for a in all_res]
        self.assertNotIn("KryptonPlayer-linux.sha256", names_all)
        self.assertEqual(
            names_all[:3],
            ["app-universal-release.apk", "app-arm64-v8a-release.apk", "app-x86-release.apk"],
        )
        self.assertEqual(
            names_all[3:],
            ["KryptonPlayer-linux-x86_64.flatpak", "KryptonPlayer-linux-source.tar.xz"],
        )

        rec_res = dist.filter_and_sort_assets(assets, apk_filter="recommended")
        rec_apks = [a["name"] for a in rec_res if a["name"].endswith(".apk")]
        self.assertEqual(rec_apks, ["app-universal-release.apk", "app-arm64-v8a-release.apk"])

    def test_sha256_parsing_and_caption_formatting(self) -> None:
        raw = (
            "a" * 64 + "  KryptonPlayer-linux-x86_64.flatpak\n"
            + "b" * 64 + " *dist-linux/KryptonPlayer-linux-source.tar.xz\n"
        )
        parsed = dist.parse_sha256_text(raw)
        self.assertEqual(parsed["KryptonPlayer-linux-x86_64.flatpak"], "a" * 64)
        self.assertEqual(parsed["KryptonPlayer-linux-source.tar.xz"], "b" * 64)

        route = dist.TopicRoute(
            key="linux",
            label="Linux Package",
            patterns=("*.flatpak",),
            topic_id=22,
            emoji="🐧",
        )
        rel = {
            "tag_name": "v0.16.73",
            "name": "KryptonPlayer v0.16.73 <Stable>",
            "body": "### What's New\n- Fixed **M3 icons** & `libmpv` playback",
        }
        asset = {"name": "KryptonPlayer-linux-x86_64.flatpak", "size": 84_000_000}
        caption = dist.build_asset_caption(
            rel, asset, route, sha256=parsed["KryptonPlayer-linux-x86_64.flatpak"], include_notes=True
        )
        self.assertLessEqual(len(caption), dist.MAX_CAPTION_LEN)
        self.assertIn("&lt;Stable&gt;", caption)
        self.assertIn("<b>M3 icons</b>", caption)
        self.assertIn("<code>" + "a" * 64 + "</code>", caption)

    def test_markdown_to_telegram_html_strips_raw_html_banners_and_tables(self) -> None:
        raw_body = (
            '<div align="center">\n'
            '  <img src="https://example.com/banner.png" alt="Banner" width="100%" />\n'
            "</div>\n\n"
            "# Krypton Player v0.16.88\n"
            "---\n"
            "### Windows x64\n"
            "- **Installer**: Frameless setup + `libmpv-2.dll`\n\n"
            "![Showcase](https://example.com/showcase.png)\n\n"
            "| Platform | File |\n"
            "| --- | --- |\n"
            "| Windows | `KryptonPlayer-Setup-x64.exe` |\n\n"
            "**Changelog**: https://github.com/RoxyBasicNeedBot/Krypton-Player\n"
        )
        cleaned = dist.markdown_to_telegram_html(raw_body, max_len=500)
        self.assertNotIn("<img", cleaned)
        self.assertNotIn("<div", cleaned)
        self.assertNotIn("Showcase", cleaned)
        self.assertNotIn("| --- |", cleaned)
        self.assertIn("<b>Windows x64</b>", cleaned)
        self.assertIn("• <b>Installer</b>: Frameless setup + <code>libmpv-2.dll</code>", cleaned)

    def test_parse_topic_slug(self) -> None:
        self.assertEqual(dist.parse_topic_slug("https://t.me/KryptonPlayer/17"), "@KryptonPlayer")
        self.assertIsNone(dist.parse_topic_slug("https://t.me/c/123456789/17"))
        self.assertIsNone(dist.parse_topic_slug("17"))

    def test_sanitize_log_text_redacts_bot_token(self) -> None:
        fake_tok = "123456789:" + ("A" * 35)
        msg = f"POST https://api.telegram.org/bot{fake_tok}/sendDocument failed"
        redacted = dist.sanitize_log_text(msg, fake_tok)
        self.assertNotIn(fake_tok, redacted)
        self.assertIn("bot***", redacted)

    def test_distribute_skips_draft_and_handles_dry_run(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            ev_path = Path(tmp) / "event.json"
            ev_path.write_text(
                json.dumps(
                    {
                        "release": {
                            "id": 999,
                            "tag_name": "v0.16.99-draft",
                            "draft": True,
                            "prerelease": False,
                            "assets": [{"name": "app-arm64-v8a-release.apk", "size": 60_000_000}],
                        }
                    }
                ),
                encoding="utf-8",
            )
            env = {
                "GITHUB_EVENT_NAME": "release",
                "GITHUB_EVENT_PATH": str(ev_path),
                "TG_RELEASE_CHAT_ID": "-1001234567890",
                "TG_TOPIC_ANDROID": "11",
            }
            args = argparse.Namespace(
                tag_name="",
                apk_filter="all",
                include_prerelease=False,
                upload_checksums=False,
                wait_assets_sec=0,
                dry_run=False,
            )
            buf = io.StringIO()
            with mock.patch("sys.stdout", buf), mock.patch.object(dist, "github_api_get", side_effect=RuntimeError("offline")):
                rc = dist.distribute_release(env, args)
            self.assertEqual(rc, 0)
            self.assertIn("Skipping draft release", buf.getvalue())

            # Now test published dry_run
            ev_path.write_text(
                json.dumps(
                    {
                        "release": {
                            "id": 1000,
                            "tag_name": "v0.16.99",
                            "name": "v0.16.99",
                            "draft": False,
                            "prerelease": False,
                            "assets": [
                                {"name": "app-arm64-v8a-release.apk", "size": 60_000_000},
                                {"name": "KryptonPlayer-linux-x86_64.flatpak", "size": 80_000_000},
                            ],
                        }
                    }
                ),
                encoding="utf-8",
            )
            args.dry_run = True
            buf2 = io.StringIO()
            with mock.patch("sys.stdout", buf2), mock.patch.object(dist, "github_api_get", side_effect=RuntimeError("offline")):
                rc2 = dist.distribute_release(env | {"TG_TOPIC_LINUX": "22"}, args)
            self.assertEqual(rc2, 0)
            out = buf2.getvalue()
            self.assertIn("matched 2 artifact deliveries", out)
            self.assertIn("topic=11 [android]", out)
            self.assertIn("topic=22 [linux]", out)


if __name__ == "__main__":
    unittest.main()
