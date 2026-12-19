package dev.roxy.kryptonplayer.core.data.skip

import dev.roxy.kryptonplayer.core.model.IntroSkipProvider
import dev.roxy.kryptonplayer.core.model.SkipSegmentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroSkipParserTest {

    @Test
    fun `parseMediaTitle parses fansub anime filenames, TV SxxExx, and IMDb IDs`() {
        val anime = IntroSkipParser.parseMediaTitle("[SubsPlease] Jujutsu Kaisen - 05 (1080p) [ABCDEF12].mkv")
        assertEquals("Jujutsu Kaisen", anime.cleanTitle)
        assertEquals(5, anime.episode)
        assertTrue(anime.isLikelyAnime)

        val tv = IntroSkipParser.parseMediaTitle("Breaking.Bad.S01E03.1080p.WEB-DL.x265-GROUP.mkv")
        assertEquals("Breaking Bad", tv.cleanTitle)
        assertEquals(1, tv.season)
        assertEquals(3, tv.episode)
        assertFalse(tv.isLikelyAnime)

        val imdbTagged = IntroSkipParser.parseMediaTitle("Severance S02E01 tt11280740 1080p")
        assertEquals("tt11280740", imdbTagged.explicitImdbId)
        assertEquals(2, imdbTagged.season)
        assertEquals(1, imdbTagged.episode)

        val numericMovie = IntroSkipParser.parseMediaTitle("1917 (2019) 1080p BluRay.mkv")
        assertEquals("1917", numericMovie.cleanTitle)
        assertEquals(2019, numericMovie.year)
    }

    @Test
    fun `parseAniSkipJson parses OP ED and recap segments cleanly`() {
        val json = """
            {
              "found": true,
              "results": [
                {"skipType": "op", "interval": {"startTime": 15.2, "endTime": 105.5}},
                {"skipType": "ed", "interval": {"startTime": 1320.0, "endTime": 1410.0}},
                {"skipType": "recap", "interval": {"startTime": 2.0, "endTime": 3.0}}
              ]
            }
        """.trimIndent()
        val segs = IntroSkipParser.parseAniSkipJson(json, durationMs = 1_440_000L)
        assertEquals(2, segs.size) // 1s recap dropped (< 3s minimum)
        assertEquals(SkipSegmentType.INTRO, segs[0].type)
        assertEquals(15_200L, segs[0].startMs)
        assertEquals(105_500L, segs[0].endMs)
        assertEquals(IntroSkipProvider.ANI_SKIP, segs[0].provider)
        assertEquals(SkipSegmentType.OUTRO, segs[1].type)
    }

    @Test
    fun `parseIntroDbJson parseTheIntroDbJson and parseSkipDbJson normalize timestamps`() {
        val introDbJson = """
            {
              "imdb_id": "tt0903747",
              "intro": {"start_ms": 2500, "end_ms": 58000, "confidence": 0.92},
              "recap": null,
              "outro": {"start_sec": 3400.0, "end_sec": 3480.0, "confidence": 0.85}
            }
        """.trimIndent()
        val introDb = IntroSkipParser.parseIntroDbJson(introDbJson, durationMs = 3_500_000L)
        assertEquals(2, introDb.size)
        assertEquals(SkipSegmentType.INTRO, introDb[0].type)
        assertEquals(2_500L, introDb[0].startMs)
        assertEquals(58_000L, introDb[0].endMs)
        assertEquals(SkipSegmentType.OUTRO, introDb[1].type)

        val tidbJson = """
            {
              "intro": [{"start_ms": null, "end_ms": 45000}],
              "preview": [{"start_ms": 1680000, "end_ms": 1740000}]
            }
        """.trimIndent()
        val tidb = IntroSkipParser.parseTheIntroDbJson(tidbJson, durationMs = 1_800_000L)
        assertEquals(2, tidb.size)
        assertEquals(0L, tidb[0].startMs)
        assertEquals(45_000L, tidb[0].endMs)
        assertEquals(SkipSegmentType.PREVIEW, tidb[1].type)

        val skipDbJson = """
            {
              "segments": {
                "intro": {"start_ms": 229500, "end_ms": 246500, "confidence": 0.9},
                "outro": {"start_ms": 3434000, "end_ms": 3500000, "confidence": 0.9}
              }
            }
        """.trimIndent()
        val skipDb = IntroSkipParser.parseSkipDbJson(skipDbJson, durationMs = 3_500_000L)
        assertEquals(2, skipDb.size)
        assertEquals(IntroSkipProvider.SKIP_DB, skipDb[0].provider)
    }

    @Test
    fun `parseJikanMalId chooses exact matching anime title`() {
        val jikanJson = """
            {
              "data": [
                {"mal_id": 999, "title": "Steins;Gate 0"},
                {"mal_id": 9253, "title": "Steins;Gate", "title_english": "Steins;Gate"}
              ]
            }
        """.trimIndent()
        val malId = IntroSkipParser.parseJikanMalId(jikanJson, "Steins;Gate")
        assertNotNull(malId)
        assertEquals(9253, malId)

        // Unrelated title must return null instead of attaching wrong anime timestamps
        assertEquals(null, IntroSkipParser.parseJikanMalId(jikanJson, "Completely Different Show"))
    }

    @Test
    fun `reliability guards drop junk titles, low-confidence segments, mid-movie credits, and duplicate outro credits`() {
        assertFalse(IntroSkipParser.isReliableTitleQuery("video"))
        assertFalse(IntroSkipParser.isReliableTitleQuery("VID_20261219_123456"))
        assertFalse(IntroSkipParser.isReliableTitleQuery("ab"))
        assertTrue(IntroSkipParser.isReliableTitleQuery("Attack on Titan"))

        val noisyTidbJson = """
            {
              "intro": [{"start_ms": 10000, "end_ms": 90000, "confidence": 0.35}],
              "credits": [{"start_ms": 300000, "end_ms": 400000}, {"start_ms": 1325000, "end_ms": 1410000}],
              "outro": [{"start_ms": 1320000, "end_ms": 1410000}]
            }
        """.trimIndent()
        val cleaned = IntroSkipParser.parseTheIntroDbJson(noisyTidbJson, durationMs = 1_440_000L)
        // Low-conf intro dropped, mid-movie credits (300s / 1440s = 20%) dropped, overlapping credits deduped in favor of OUTRO
        assertEquals(1, cleaned.size)
        assertEquals(SkipSegmentType.OUTRO, cleaned.first().type)
    }
}
