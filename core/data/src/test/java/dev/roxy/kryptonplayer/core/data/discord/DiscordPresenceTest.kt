package dev.roxy.kryptonplayer.core.data.discord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordPresenceTest {

    private val sampleVideo = NowPlayingVideo.SamplePreview

    @Test
    fun `presence formatter fills placeholders and pads single character`() {
        val filled = PresenceFormatter.line(
            template = "{title} | {resolution} · {hdr}",
            video = sampleVideo,
        )
        assertEquals("Interstellar (2014) 2160p | 4K UHD · HDR10", filled)

        val singleChar = PresenceFormatter.line(template = "X", video = sampleVideo)
        assertEquals("X\u2800", singleChar)

        val empty = PresenceFormatter.line(template = "   ·  ", video = sampleVideo)
        assertNull(empty)
    }

    @Test
    fun `presence activity builds gateway payload with timestamps and buttons`() {
        val settings = PresenceSettings(
            enabled = true,
            kind = PresenceKind.WATCHING,
            details = "{title}",
            state = "{quality}",
            button1 = PresenceButtonConfig("Watch", PresenceButtonTarget.GITHUB),
            button2 = PresenceButtonConfig("Join Chat", PresenceButtonTarget.TELEGRAM),
        )
        val payload = PresenceActivityPayload.build(
            video = sampleVideo,
            settings = settings,
            nowMs = 1_700_000_000_000L,
        )
        assertEquals("Interstellar (2014) 2160p", payload.details)
        assertEquals("4K UHD · HEVC · HDR10", payload.state)
        assertNotNull(payload.startMs)
        assertNotNull(payload.endMs)

        val json = payload.toGatewayJson(
            applicationId = "1234567890",
            largeAsset = "mp:external/sample",
            smallAsset = "mp:external/status",
        )
        assertEquals(3, json.get("type").asInt)
        assertEquals("Krypton Player", json.get("name").asString)
        assertEquals(2, json.getAsJsonArray("buttons").size())
        assertTrue(json.getAsJsonObject("assets").get("large_image").asString.startsWith("mp:"))
    }

    @Test
    fun `presence settings round trip cleanly through json`() {
        val original = PresenceSettings(
            enabled = true,
            clearOnPause = false,
            refreshSeconds = 15,
            kind = PresenceKind.PLAYING,
            activityName = "Cinema 4K",
            largeImage = PresenceImage.CUSTOM,
            largeCustomImage = "https://example.com/poster.png",
            button1 = PresenceButtonConfig("Search TMDB", PresenceButtonTarget.TMDB_SEARCH),
        )
        val decoded = PresenceSettings.fromJsonString(original.toJsonString())
        assertEquals(original, decoded)
    }

    @Test
    fun `discord profile parses api response and round trips json`() {
        val apiJson = """
            {
              "id": "987654321098765432",
              "username": "roxy_cinema",
              "global_name": "Roxy",
              "avatar": "a_1234567890abcdef",
              "accent_color": 5793266
            }
        """.trimIndent()
        val parsed = DiscordProfile.fromApiResponses(apiJson)
        assertEquals("987654321098765432", parsed.id)
        assertEquals("Roxy", parsed.displayName)
        assertTrue(parsed.avatarUrl?.endsWith(".gif?size=256") == true)
        assertEquals(parsed, DiscordProfile.fromJsonString(parsed.toJsonString()))
    }

    @Test
    fun `public http url filter rejects local and loopback uris`() {
        assertTrue(NowPlayingVideo.isPublicHttpUrl("https://a.uguu.se/thumb.jpg"))
        assertTrue(NowPlayingVideo.isPublicHttpUrl("http://example.com/poster.png"))
        assertTrue(!NowPlayingVideo.isPublicHttpUrl("http://127.0.0.1:8080/thumb.jpg"))
        assertTrue(!NowPlayingVideo.isPublicHttpUrl("http://localhost/thumb.jpg"))
        assertTrue(!NowPlayingVideo.isPublicHttpUrl("http://192.168.1.5/thumb.jpg"))
        assertTrue(!NowPlayingVideo.isPublicHttpUrl("content://media/external/video/media/42"))
        assertTrue(!NowPlayingVideo.isPublicHttpUrl("file:///storage/emulated/0/thumb.jpg"))
        assertTrue(!NowPlayingVideo.isPublicHttpUrl("tdlib://stream?chatId=1&messageId=2"))
    }

    @Test
    fun `hosted thumbnail override applies and playing mode omits end timestamp`() {
        val settings = PresenceSettings(
            enabled = true,
            kind = PresenceKind.PLAYING,
            largeImage = PresenceImage.ARTWORK,
            smallImage = PresenceImage.PLAYBACK_STATUS,
        )
        val payload = PresenceActivityPayload.build(
            video = sampleVideo,
            settings = settings,
            nowMs = 1_700_000_000_000L,
            hostedLargeOverride = "https://a.uguu.se/sample.jpg",
        )
        assertEquals("https://a.uguu.se/sample.jpg", payload.largeImageUrl)
        assertEquals(PresenceFormatter.STATUS_PLAY_URL, payload.smallImageUrl)
        assertNotNull(payload.startMs)
        assertNull(payload.endMs)
    }
}
