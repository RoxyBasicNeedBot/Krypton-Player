package dev.roxy.kryptonplayer.core.data.discord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun `same presence moment ignores routine playback ticks but catches seeks and pauses`() {
        val base = sampleVideo.copy(positionMs = 10_000L, readAtMs = 1_000_000L, isPlaying = true, speed = 1.0f)
        val normalTick = base.copy(positionMs = 10_500L, readAtMs = 1_000_500L)
        assertTrue(base.isSamePresenceMoment(normalTick))

        val seeked = base.copy(positionMs = 45_000L, readAtMs = 1_000_500L)
        assertFalse(base.isSamePresenceMoment(seeked))

        val paused = base.copy(positionMs = 10_500L, readAtMs = 1_000_500L, isPlaying = false)
        assertFalse(base.isSamePresenceMoment(paused))

        val speedChanged = base.copy(positionMs = 10_500L, readAtMs = 1_000_500L, speed = 1.5f)
        assertFalse(base.isSamePresenceMoment(speedChanged))
    }

    @Test
    fun `diagnostics sanitizes secrets and masks client id`() {
        assertEquals("…1251", PresenceDiagnostics.maskClientId("1234567890123451251"))
        assertEquals("Not set", PresenceDiagnostics.maskClientId(""))

        val scrubbed = PresenceDiagnostics.sanitizeText(
            "Failed with Bearer supersecrettoken12345678901234567890 on https://discord.com/api?token=abc",
        )
        assertFalse(scrubbed.contains("supersecret"))
        assertFalse(scrubbed.contains("token=abc"))
        assertTrue(scrubbed.contains("[redacted]"))

        val warningDiag = PresenceDiagnostics(
            clientIdConfigured = true,
            clientIdMasked = "…1251",
            authMode = DiscordAuthMode.OAUTH_BEARER,
            grantedScopes = "openid identify",
            hasSocialPresenceScope = false,
            gatewayState = "READY",
        )
        assertTrue(warningDiag.hasMissingSocialScopeWarning)
        val report = warningDiag.toShareableReport()
        assertTrue(report.contains("MISSING sdk.social_layer_presence"))
        assertTrue(report.contains("…1251"))
    }

    @Test
    fun `gateway close reason helper explains standard discord codes`() {
        assertTrue(DiscordGatewayClient.humanReasonForClose(4004, "").contains("Authentication failed"))
        assertTrue(DiscordGatewayClient.humanReasonForClose(4013, "").contains("Invalid gateway intents"))
        assertTrue(DiscordGatewayClient.humanReasonForClose(4014, "").contains("Disallowed gateway intents"))
        assertEquals("Custom close", DiscordGatewayClient.humanReasonForClose(4000, "Custom close"))
    }
}
