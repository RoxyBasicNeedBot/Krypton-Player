package dev.roxy.kryptonplayer.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDiagnosticsHubTest {

    @Test
    fun `tracks active windows, focus, PiP, and open overlays`() {
        AppDiagnosticsHub.recordWindowLifecycle(
            activityName = "MainActivity",
            lifecycleState = "Resumed",
            processName = "dev.roxy.kryptonplayer",
            windowSize = "1080x2400",
        )
        AppDiagnosticsHub.recordNav("TelegramCloudRoute")
        AppDiagnosticsHub.recordOverlay("MochyNetworkStreamSheet", true, "Main", "magnet:")
        AppDiagnosticsHub.recordWindowModeChange("PlayerActivity", inPictureInPicture = true, reason = "PiP")

        val snap = AppDiagnosticsHub.getSnapshot()
        assertEquals("TelegramCloudRoute", snap.activeRoute)
        assertTrue(snap.isInPictureInPicture)
        assertTrue(snap.openOverlays.any { it.name == "MochyNetworkStreamSheet" })
        assertTrue(snap.windowEvents.any { it.contains("PiP=true") })

        AppDiagnosticsHub.recordOverlay("MochyNetworkStreamSheet", false, "Main")
        val afterClose = AppDiagnosticsHub.getSnapshot()
        assertFalse(afterClose.openOverlays.any { it.name == "MochyNetworkStreamSheet" })
    }

    @Test
    fun `records API calls, HTTP errors, and network failures`() {
        val beforeTotal = AppDiagnosticsHub.getSnapshot().apiStats.totalRequests

        AppDiagnosticsHub.recordApiCall(
            method = "API/GET",
            url = "https://example.com/api/videos",
            statusCode = 200,
            durationMs = 85L,
            bytesCount = 512L,
        )
        AppDiagnosticsHub.recordApiCall(
            method = "API/POST",
            url = "https://example.com/api/sync/create",
            statusCode = 502,
            durationMs = 420L,
            errorMessage = "Bad Gateway",
            responseSnippet = """{"error":"upstream timeout"}""",
        )

        val snap = AppDiagnosticsHub.getSnapshot()
        assertEquals(beforeTotal + 2L, snap.apiStats.totalRequests)
        assertTrue(snap.apiStats.recentErrors.any { it.contains("HTTP 502") && it.contains("/api/sync/create") })
        assertTrue(snap.capturedErrors.any { it.contains("API_ERROR") && it.contains("502") })
    }

    @Test
    fun `records caught exceptions with compact stack location`() {
        val exception = IllegalStateException("Corrupt header", IllegalArgumentException("Bad offset"))
        AppDiagnosticsHub.recordError("TorrentSession", "Failed reading header", exception, category = "TORRENT")

        val snap = AppDiagnosticsHub.getSnapshot()
        assertTrue(
            snap.capturedErrors.any {
                it.contains("[TORRENT/TorrentSession]") &&
                    it.contains("IllegalStateException: Corrupt header") &&
                    it.contains("Bad offset")
            },
        )
    }
}
