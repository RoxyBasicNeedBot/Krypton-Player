#!/usr/bin/env python3
"""Unit tests for the Krypton Player GitHub Pages snapshot generator."""

import sys
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_store_snapshot as snap  # noqa: E402


class TestBuildStoreSnapshot(unittest.TestCase):
    def test_classify_asset_platform(self) -> None:
        self.assertEqual(snap.classify_asset_platform("app-arm64-v8a-release.apk"), "android")
        self.assertEqual(snap.classify_asset_platform("app-universal-release.apk"), "android")
        self.assertEqual(snap.classify_asset_platform("KryptonPlayer-linux-x86_64.flatpak"), "linux")
        self.assertEqual(snap.classify_asset_platform("krypton-player_0.16.88_amd64.snap"), "linux")
        self.assertEqual(snap.classify_asset_platform("KryptonPlayer-Setup-x64.exe"), "windows")
        self.assertEqual(snap.classify_asset_platform("KryptonPlayer-x64.msix"), "windows")
        self.assertEqual(snap.classify_asset_platform("KryptonPlayer-win-x64-portable.zip"), "windows")
        self.assertEqual(snap.classify_asset_platform("KryptonPlayer-darwin-arm64.zip"), "macos")
        self.assertEqual(snap.classify_asset_platform("KryptonPlayer.dmg"), "macos")
        self.assertEqual(snap.classify_asset_platform("KryptonPlayer.ipa"), "ios")
        self.assertEqual(snap.classify_asset_platform("KryptonPlayer-windows.sha256"), "other")

    def test_is_installable_asset(self) -> None:
        self.assertTrue(snap.is_installable_asset("app-universal-release.apk"))
        self.assertTrue(snap.is_installable_asset("KryptonPlayer-win-x64-portable.zip"))
        self.assertFalse(snap.is_installable_asset("KryptonPlayer-windows.sha256"))
        self.assertFalse(snap.is_installable_asset("krypton-v0.16.88-crossplatform-banner.png"))

    def test_parse_sha256_manifest(self) -> None:
        txt = (
            "c" * 64 + "  dist/app-arm64-v8a-release.apk\n"
            + "d" * 64 + " *KryptonPlayer-Setup-x64.exe\n"
        )
        parsed = snap.parse_sha256_manifest(txt)
        self.assertEqual(parsed["app-arm64-v8a-release.apk"], "c" * 64)
        self.assertEqual(parsed["KryptonPlayer-Setup-x64.exe"], "d" * 64)

    def test_build_snapshot_excludes_drafts_and_banners(self) -> None:
        repo_meta = {
            "stargazers_count": 17,
            "forks_count": 10,
            "subscribers_count": 5,
        }
        releases = [
            {
                "tag_name": "v0.16.99-draft",
                "draft": True,
                "prerelease": False,
                "assets": [{"name": "app-arm64-v8a-release.apk", "size": 60_000_000}],
            },
            {
                "tag_name": "v0.16.88",
                "name": "KryptonPlayer v0.16.88",
                "draft": False,
                "prerelease": False,
                "published_at": "2026-12-15T14:00:00Z",
                "html_url": "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/tag/v0.16.88",
                "body": "Release highlights",
                "assets": [
                    {
                        "name": "app-arm64-v8a-release.apk",
                        "size": 63_027_762,
                        "download_count": 42,
                        "browser_download_url": "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.88/app-arm64-v8a-release.apk",
                    },
                    {
                        "name": "krypton-v0.16.88-crossplatform-banner.png",
                        "size": 953_966,
                        "download_count": 1,
                        "browser_download_url": "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.88/banner.png",
                    },
                ],
            },
        ]

        def fake_get_json(url: str, _token: str = ""):
            if "/releases?" in url:
                return releases
            return repo_meta

        with mock.patch.object(snap, "github_get_json", side_effect=fake_get_json):
            out = snap.build_snapshot("RoxyBasicNeedBot/Krypton-Player")

        self.assertEqual(out["stats"]["stars"], 17)
        self.assertEqual(out["stats"]["latest_tag"], "v0.16.88")
        self.assertEqual(len(out["releases"]), 1)
        self.assertEqual([a["name"] for a in out["releases"][0]["assets"]], ["app-arm64-v8a-release.apk"])


if __name__ == "__main__":
    unittest.main()
