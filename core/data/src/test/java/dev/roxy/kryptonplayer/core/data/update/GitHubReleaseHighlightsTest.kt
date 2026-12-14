package dev.roxy.kryptonplayer.core.data.update

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseHighlightsTest {

    @Test
    fun extractMarkdownImageUrls_supportsTitlesAngleBracketsParensRefsAndFiltersBadges() {
        val markdown = """
            [![Build](https://github.com/RoxyBasicNeedBot/Krypton-Player/actions/workflows/android.yml/badge.svg)](https://github.com/RoxyBasicNeedBot/Krypton-Player/actions)
            ![Release](https://img.shields.io/github/v/release/RoxyBasicNeedBot/Krypton-Player)
            ![Downloads](https://badgen.net/github/releases/RoxyBasicNeedBot/Krypton-Player)

            ![Player Controls](https://example.com/screens/player.png "Liquid Glass Controls")
            ![Angle Spaces](<https://example.com/screens/my shot (1).webp> "Preview")
            ![Balanced Parens](https://example.com/assets_(v2)/cloud_hub.jpg)
            ![Ref Demo][demo-shot]

            [demo-shot]: https://github.com/RoxyBasicNeedBot/Krypton-Player/blob/main/docs/demo.png?raw=true
        """.trimIndent()

        val images = GitHubReleaseHighlights.extractMarkdownImageUrls(markdown)

        assertEquals(
            listOf(
                "https://example.com/screens/player.png",
                "https://example.com/screens/my%20shot%20(1).webp",
                "https://example.com/assets_(v2)/cloud_hub.jpg",
                "https://raw.githubusercontent.com/RoxyBasicNeedBot/Krypton-Player/main/docs/demo.png",
            ),
            images,
        )
    }

    @Test
    fun extractHtmlImageUrls_supportsSingleDoubleMultilineAndFiltersBadgesOrTinyIcons() {
        val html = """
            <p align="center">
              <img src="https://img.shields.io/badge/Android-15-brightgreen" alt="Android badge" />
              <img src='https://komarev.com/ghpvc/?username=krypton' />
              <img src="https://badgen.net/badge/icon/kotlin?icon=kotlin&label" />
              <img src="https://example.com/tiny-emoji.png" width="20" height="20" />
              <img
                width="720"
                alt="Subtitle Delay Sheet"
                src="https://github.com/user-attachments/assets/12345678-abcd-ef00-1122-334455667788?token=a&amp;b=2"
              />
              <img alt='Cast Dialog' src='https://cdn.example.com/cast-preview.jpeg'>
            </p>
        """.trimIndent()

        val images = GitHubReleaseHighlights.extractHtmlImageUrls(html)

        assertEquals(
            listOf(
                "https://github.com/user-attachments/assets/12345678-abcd-ef00-1122-334455667788?token=a&b=2",
                "https://cdn.example.com/cast-preview.jpeg",
            ),
            images,
        )
    }

    @Test
    fun extractAssetImageUrls_matchesImageContentTypeAndExtensionsExcludesApks() {
        val assets = listOf(
            GitHubAssetDto(
                name = "Krypton-Player-arm64-v8a.apk",
                browserDownloadUrl = "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.5/Krypton-Player-arm64-v8a.apk",
                contentType = "application/vnd.android.package-archive",
            ),
            GitHubAssetDto(
                name = "checksums.sha256",
                browserDownloadUrl = "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.5/checksums.sha256",
                contentType = "text/plain",
            ),
            GitHubAssetDto(
                name = "feature-showcase",
                browserDownloadUrl = "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.5/feature-showcase",
                contentType = "image/webp",
            ),
            GitHubAssetDto(
                name = "player-screenshot.PNG",
                browserDownloadUrl = "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.5/player-screenshot.PNG",
                contentType = null,
            ),
            GitHubAssetDto(
                name = "preview-animation.gif",
                browserDownloadUrl = "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.5/preview-animation.gif",
                contentType = "application/octet-stream",
            ),
        )

        val images = GitHubReleaseHighlights.extractAssetImageUrls(assets)

        assertEquals(
            listOf(
                "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.5/feature-showcase",
                "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.5/player-screenshot.PNG",
                "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/v0.16.5/preview-animation.gif",
            ),
            images,
        )
    }

    @Test
    fun parseRelease_extractsSectionsPairsImagesAssignsCategoriesAndPalettes() {
        val markdown = """
            # Krypton Player v0.16.5
            [![CI](https://github.com/RoxyBasicNeedBot/Krypton-Player/actions/workflows/ci.yml/badge.svg)](https://github.com/RoxyBasicNeedBot/Krypton-Player/actions)

            ## 🎬 HDR Video Playback & Gesture Engine
            ![Playback Screen](https://example.com/playback.png)
            - Smoother **10-bit HDR** tone mapping on `arm64_v8a` builds
            - Added *2x speed* long-press gesture

            ### ☁️ Cloud & WebDAV Streaming
            <img src="https://example.com/cloud.jpg" alt="Cloud Hub" />
            - Faster **SMB** and **Google Drive** pre-buffering

            ### 📺 Chromecast & TV Casting
            - Wireless casting with live subtitle sync

            ### 📝 Subtitle & Lyrics Blur
            - Crisp ASS/SSA styling and translation improvements

            ### 🔒 Verified Update Security
            - SHA-256 checksum & APK signing verification

            **Full Changelog**: https://github.com/RoxyBasicNeedBot/Krypton-Player/compare/v0.16.4...v0.16.5
        """.trimIndent()

        val release = GitHubReleaseDto(
            tagName = "v0.16.5",
            name = "Krypton Player 0.16.5 (build 58)",
            body = markdown,
            publishedAt = "2026-12-01T10:00:00Z",
            htmlUrl = "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/tag/v0.16.5",
            assets = listOf(
                GitHubAssetDto(
                    name = "cast-overlay.webp",
                    browserDownloadUrl = "https://example.com/cast-overlay.webp",
                    contentType = "image/webp",
                ),
            ),
        )

        val payload = GitHubReleaseHighlights.parseRelease(release)

        assertTrue(payload.isFromRemote)
        assertEquals("0.16.5", payload.versionName)
        assertEquals(58, payload.versionCode)
        assertEquals("v0.16.5", payload.tagName)
        assertEquals(5, payload.highlights.size)

        assertEquals(
            listOf(
                "https://example.com/playback.png",
                "https://example.com/cloud.jpg",
                "https://example.com/cast-overlay.webp",
            ),
            payload.galleryImageUrls,
        )

        val first = payload.highlights[0]
        assertEquals("NEW IN 0.16.5 • PLAYBACK", first.eyebrow)
        assertEquals("HDR Video Playback & Gesture Engine", first.title)
        assertEquals("playback", first.iconKey)
        assertEquals("https://example.com/playback.png", first.imageUrl)
        assertTrue(first.description.contains("arm64_v8a"))
        assertFalse(first.description.contains("**"))
        assertFalse(first.description.contains("`"))

        val second = payload.highlights[1]
        assertEquals("cloud", second.iconKey)
        assertEquals("https://example.com/cloud.jpg", second.imageUrl)

        val third = payload.highlights[2]
        assertEquals("cast", third.iconKey)
        // Unused release asset image was paired cleanly onto card without an inline image
        assertEquals("https://example.com/cast-overlay.webp", third.imageUrl)

        val fourth = payload.highlights[3]
        assertEquals("subtitle", fourth.iconKey)

        val fifth = payload.highlights[4]
        assertEquals("security", fifth.iconKey)

        for (item in payload.highlights) {
            assertTrue("paletteIndex out of range: ${item.paletteIndex}", item.paletteIndex in 0..5)
            assertTrue("eyebrow not uppercase: ${item.eyebrow}", item.eyebrow == item.eyebrow.uppercase())
            assertFalse(item.description.contains("Full Changelog"))
        }
    }

    @Test
    fun parseHighlights_splitsBulletClustersAndCapsAtSevenCards() {
        val bulletRelease = """
            ## What's Changed
            - **Liquid Glass Theme**: Translucent panels and dynamic card palettes
            - **Faster Cold Launch**: Reduced startup latency by 40%
            * **Subtitle Font Fallback**: Better rendering for ASS/SSA captions
            * **Chromecast Queueing**: Next episode handoff on Android TV
            • **WebDAV Directory Cache**: Instant folder listing over slow Wi-Fi
            - **Pin Lock Security**: Biometric protection for private folders
            - **Audio Equalizer Presets**: Custom bass and dialogue boost
            - **Chapter Thumbnails**: Preview scrub frames along the seekbar
            - **General Bug Fixes**: Minor crash prevention by @roxy in https://github.com/RoxyBasicNeedBot/Krypton-Player/pull/99
        """.trimIndent()

        val items = GitHubReleaseHighlights.parseHighlights(bulletRelease, versionName = "v0.16.5")

        assertEquals(GitHubReleaseHighlights.MAX_HIGHLIGHTS, items.size)
        assertEquals("Liquid Glass Theme", items[0].title)
        assertEquals("palette", items[0].iconKey)
        assertEquals("Faster Cold Launch", items[1].title)
        assertEquals("speed", items[1].iconKey)
        assertEquals("Subtitle Font Fallback", items[2].title)
        assertEquals("subtitle", items[2].iconKey)
        assertEquals("More Improvements", items[6].title)
        assertFalse(items[6].description.contains("by @roxy"))
        assertFalse(items[6].description.contains("pull/99"))
    }

    @Test
    fun cleanMarkdownText_stripsHtmlMarkdownEmojisAndPreservesReadableBullets() {
        val dirty = """
            ### 🚀✨ **Liquid Glass** & *Smooth* _Playback_ 🔥
            [![badge](https://img.shields.io/badge/v-1.0-blue)](https://example.com)
            <p>Watch <a href="https://example.com/hdr">HDR10+</a> videos cleanly on <code>arm64_v8a</code>.<br/>
            <img src="https://example.com/ui.png" alt="UI" /></p>
            - ~~Removed old stutter~~ Improved **seek speed** by @dev in https://github.com/org/repo/pull/42
            **Full Changelog**: https://github.com/org/repo/compare/v1.0...v1.1
        """.trimIndent()

        val cleaned = GitHubReleaseHighlights.cleanMarkdownText(dirty)

        assertFalse(cleaned.contains("🚀"))
        assertFalse(cleaned.contains("✨"))
        assertFalse(cleaned.contains("🔥"))
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("~~"))
        assertFalse(cleaned.contains("<p>"))
        assertFalse(cleaned.contains("<img"))
        assertFalse(cleaned.contains("img.shields.io"))
        assertFalse(cleaned.contains("Full Changelog"))
        assertFalse(cleaned.contains("pull/42"))
        assertTrue(cleaned.contains("Liquid Glass & Smooth Playback"))
        assertTrue(cleaned.contains("Watch HDR10+ videos cleanly on arm64_v8a."))
        assertTrue(cleaned.contains("• Removed old stutter Improved seek speed"))
    }

    @Test
    fun emptyOrOfflineRelease_returnsCuratedFallbackHighlightsAndGsonRoundTrip() {
        val emptyRelease = GitHubReleaseDto(
            tagName = "v0.16.4",
            body = "   ",
            assets = emptyList(),
        )

        val payload = GitHubReleaseHighlights.parseRelease(emptyRelease)

        assertFalse(payload.isFromRemote)
        assertEquals("0.16.4", payload.versionName)
        assertTrue(payload.highlights.size >= 4)
        assertTrue(payload.galleryImageUrls.isEmpty())
        payload.highlights.forEach { card ->
            assertTrue(card.eyebrow.startsWith("NEW IN 0.16.4 • "))
            assertTrue(card.title.isNotBlank())
            assertTrue(card.description.isNotBlank())
            assertTrue(card.paletteIndex in 0..5)
        }

        // Verify JSON cache serialization/deserialization fidelity
        val gson = Gson()
        val json = gson.toJson(payload)
        val restored = gson.fromJson(json, WhatsNewPayload::class.java)
        assertEquals(payload, restored)
    }

    @Test
    fun sanitizeImageUrl_handlesBlobUrlsProtocolRelativeAndRejectsUnsafeSchemes() {
        assertEquals(
            "https://raw.githubusercontent.com/RoxyBasicNeedBot/Krypton-Player/main/art/banner.png",
            GitHubReleaseHighlights.sanitizeImageUrl(
                "http://github.com/RoxyBasicNeedBot/Krypton-Player/blob/main/art/banner.png?raw=true",
            ),
        )
        assertEquals(
            "https://cdn.example.com/shot.webp",
            GitHubReleaseHighlights.sanitizeImageUrl("//cdn.example.com/shot.webp"),
        )
        assertNull(GitHubReleaseHighlights.sanitizeImageUrl("javascript:alert(1)"))
        assertNull(GitHubReleaseHighlights.sanitizeImageUrl("data:image/png;base64,AAAA"))
        assertNull(GitHubReleaseHighlights.sanitizeImageUrl("./relative/path.png"))
        assertNull(GitHubReleaseHighlights.sanitizeImageUrl("   "))

        val info = AppUpdateInfo(
            versionName = "0.16.5",
            versionCode = 58,
            changelog = "### Subtitle Engine\n- Faster ASS rendering",
            downloadUrl = "",
            fileName = "Krypton-Player.apk",
            fileSize = 0L,
            isUpdateAvailable = true,
            imageUrls = listOf("https://example.com/subtitles.png"),
        )
        val fromInfo = GitHubReleaseHighlights.fromUpdateInfo(info)
        assertTrue(fromInfo.isFromRemote)
        assertEquals(listOf("https://example.com/subtitles.png"), fromInfo.galleryImageUrls)
        assertNotNull(fromInfo.highlights.firstOrNull()?.imageUrl)
        assertEquals("https://example.com/subtitles.png", fromInfo.highlights.first().imageUrl)
    }
}
