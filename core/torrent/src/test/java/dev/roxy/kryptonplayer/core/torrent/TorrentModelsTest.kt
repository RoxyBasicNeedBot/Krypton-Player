package dev.roxy.kryptonplayer.core.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentModelsTest {

    @Test
    fun classifyMediaExtension_identifiesCategoriesCaseInsensitively() {
        assertEquals(ExtractedFileCategory.VIDEO, classifyMediaExtension("Episode.01.MKV"))
        assertEquals(ExtractedFileCategory.VIDEO, classifyMediaExtension("folder/Movie.2025.mp4"))
        assertEquals(ExtractedFileCategory.IMAGE, classifyMediaExtension("Poster.JPG"))
        assertEquals(ExtractedFileCategory.IMAGE, classifyMediaExtension("covers/thumb.webp"))
        assertEquals(ExtractedFileCategory.SUBTITLE, classifyMediaExtension("subs/English.SRT"))
        assertEquals(ExtractedFileCategory.SUBTITLE, classifyMediaExtension("track.ass"))
        assertEquals(ExtractedFileCategory.ARCHIVE, classifyMediaExtension("extras.zip"))
        assertEquals(ExtractedFileCategory.ARCHIVE, classifyMediaExtension("backup.7z"))
        assertEquals(ExtractedFileCategory.OTHER, classifyMediaExtension("README.txt"))
        assertEquals(ExtractedFileCategory.OTHER, classifyMediaExtension(".hiddenfile"))
        assertEquals(ExtractedFileCategory.OTHER, classifyMediaExtension("noextension"))
    }

    @Test
    fun normalizeInfoHash_and_hexToBytes20_validateLengthAndHex() {
        val sampleHex = "0123456789ABCDEF0123456789ABCDEF01234567"
        assertEquals("0123456789abcdef0123456789abcdef01234567", normalizeInfoHash("  $sampleHex "))
        val decoded = hexToBytes20(sampleHex)
        assertNotNull(decoded)
        assertEquals(20, decoded?.size)
        assertNull(hexToBytes20("short"))
        assertNull(hexToBytes20("zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"))
    }

    @Test
    fun hydrateMagnetTrackers_appendsCuratedTrackersWhenSparse() {
        val bareMagnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Sample"
        val hydrated = hydrateMagnetTrackers(bareMagnet)
        assertTrue(hydrated.contains("tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce"))

        val richMagnet = "$bareMagnet&tr=udp%3A%2F%2Fa.example%3A80&tr=udp%3A%2F%2Fb.example%3A80&tr=udp%3A%2F%2Fc.example%3A80"
        assertEquals(richMagnet, hydrateMagnetTrackers(richMagnet))
    }
}
