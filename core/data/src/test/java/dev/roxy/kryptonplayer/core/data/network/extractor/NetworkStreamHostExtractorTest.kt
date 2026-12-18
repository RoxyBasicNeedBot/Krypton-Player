package dev.roxy.kryptonplayer.core.data.network.extractor

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkStreamHostExtractorTest {

    @Test
    fun `detectHostKind prioritizes video hosters even when URL ends with mp4`() {
        assertEquals(
            StreamHostKind.LULUSTREAM,
            StreamHostDetector.detectHostKind("https://lulustream.com/d/yzip3nvuot20/movie.mp4"),
        )
        assertEquals(
            StreamHostKind.LULUSTREAM,
            StreamHostDetector.detectHostKind("https://luluvdo.com/e/abc123"),
        )
        assertEquals(
            StreamHostKind.STREAMTAPE,
            StreamHostDetector.detectHostKind("https://streamtape.com/v/abc123/video_1080p.mp4"),
        )
        assertEquals(
            StreamHostKind.STREAMTAPE,
            StreamHostDetector.detectHostKind("https://shavetape.cash/e/xyz987"),
        )
        assertEquals(
            StreamHostKind.DOODSTREAM,
            StreamHostDetector.detectHostKind("https://ds2play.com/e/qwert123"),
        )
        assertEquals(
            StreamHostKind.STREAMWISH,
            StreamHostDetector.detectHostKind("https://streamwish.to/e/sample12"),
        )
        assertEquals(
            StreamHostKind.VIDHIDE,
            StreamHostDetector.detectHostKind("https://vidhidepro.com/v/sample12"),
        )
        assertEquals(
            StreamHostKind.FILEMOON,
            StreamHostDetector.detectHostKind("https://filemoon.sx/e/sample12"),
        )
        assertEquals(
            StreamHostKind.MIXDROP,
            StreamHostDetector.detectHostKind("https://mixdrop.ag/e/sample12/film.mp4"),
        )
        assertEquals(
            StreamHostKind.VOE,
            StreamHostDetector.detectHostKind("https://voe.sx/abcdefg"),
        )
        assertEquals(
            StreamHostKind.GOFILE,
            StreamHostDetector.detectHostKind("https://gofile.io/d/xyz99"),
        )
        assertEquals(
            StreamHostKind.PIXELDRAIN,
            StreamHostDetector.detectHostKind("https://pixeldrain.com/u/abcd1234"),
        )
        assertEquals(
            StreamHostKind.DIRECT,
            StreamHostDetector.detectHostKind("https://pixeldrain.com/api/file/abcd1234"),
        )
        assertEquals(
            StreamHostKind.DIRECT,
            StreamHostDetector.detectHostKind("https://cdn.example.com/live/master.m3u8?token=abc"),
        )
        assertEquals(
            StreamHostKind.GENERIC_WEB,
            StreamHostDetector.detectHostKind("https://embed.example.org/watch/42"),
        )
    }

    @Test
    fun `unpackFirst decodes Dean Edwards packed LuluStream JWPlayer script`() {
        val packedHtml = """
            <html><head><title>Watch Demo Movie - LuluStream</title></head><body>
            <script type="text/javascript">
            eval(function(p,a,c,k,e,d){while(c--)if(k[c])p=p.replace(new RegExp('\\b'+c.toString(a)+'\\b','g'),k[c]);return p}('0.1({2:[{3:"4://5.6.7/8/9.a",b:"c"}],d:[{3:"4://5.6.7/e/f.g",b:"h",i:"j"}]});',20,20,'jwplayer|setup|sources|file|https|cdn|lulustream|com|hls|master|m3u8|label|1080p|tracks|subs|en|vtt|English|kind|captions'.split('|')))
            </script></body></html>
        """.trimIndent()

        val unpacked = JsUnpacker.unpackFirst(packedHtml)
        assertNotNull(unpacked)
        assertTrue(unpacked!!.contains("https://cdn.lulustream.com/hls/master.m3u8"))

        val headers = mapOf("Referer" to "https://lulustream.com/e/abc123")
        val bundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
            pageUrl = "https://lulustream.com/e/abc123",
            html = packedHtml,
            headers = headers,
            hostLabelPrefix = "LuluStream",
        )
        assertEquals(1, bundle.sources.size)
        assertEquals("https://cdn.lulustream.com/hls/master.m3u8", bundle.sources.first().url)
        assertTrue(bundle.sources.first().isHls)
        assertEquals("1080p", bundle.sources.first().qualityLabel)
        assertEquals(1, bundle.subtitles.size)
        assertEquals("https://cdn.lulustream.com/subs/en.vtt", bundle.subtitles.first().url)
        assertEquals("English", bundle.subtitles.first().label)
        assertEquals("Demo Movie", JsUnpacker.extractHtmlTitle(packedHtml))
    }

    @Test
    fun `extractStreamtapeUrl evaluates obfuscated robotlink substring chains`() {
        val html = """
            <html>
            <div id="robotlink" style="display:none;">//streamtape.com/fake</div>
            <script>
                document.getElementById('norobotlink').innerHTML = '//streamtape.com/get_' + ('xyzabvideo?id=TOKEN123&expires=99999').substring(5);
            </script>
            </html>
        """.trimIndent()

        val resolved = JsUnpacker.extractStreamtapeUrl(html)
        assertEquals(
            "https://streamtape.com/get_video?id=TOKEN123&expires=99999&stream=1",
            resolved,
        )

        val chainedHtml = """
            <script>
                document.getElementById('robotlink').innerHTML = ('xx//streamtape.to/get_video?id=').substring(2) + ('aaabbbCCC987&ip=1.2.3.4').substring(3).substring(3);
            </script>
        """.trimIndent()
        val chainedResolved = JsUnpacker.extractStreamtapeUrl(chainedHtml)
        assertEquals(
            "https://streamtape.to/get_video?id=CCC987&ip=1.2.3.4&stream=1",
            chainedResolved,
        )
    }

    @Test
    fun `parseDoodStreamMetadata and parseMixDropHtml extract valid endpoints`() {
        val doodHtml = """
            <script>
                ${'$'}.get('/pass_md5/123456-abcdef/tokenhash', function(data) {
                    var link = data + makePlay() + "?token=doodTok99&expiry=" + Date.now();
                });
            </script>
        """.trimIndent()

        val doodMeta = HostStreamParsers.parseDoodStreamMetadata("https://dood.wf/e/myid", doodHtml)
        assertNotNull(doodMeta)
        assertEquals("https://dood.wf/pass_md5/123456-abcdef/tokenhash", doodMeta!!.passMd5Url)
        assertEquals("doodTok99", doodMeta.token)
        val built = HostStreamParsers.buildDoodFinalUrl(
            passMd5Prefix = "https://cdn99.doodcdn.io/stream/",
            token = doodMeta.token,
            randomSuffix = "AbCdEf1234",
            expiryMs = 1790000000000L,
        )
        assertEquals(
            "https://cdn99.doodcdn.io/stream/AbCdEf1234?token=doodTok99&expiry=1790000000000",
            built,
        )

        val mixHtml = """
            <script>
                MDCore.wurl = "//s-mx12.mxdrop.net/v/12345.mp4?s=abc&e=999";
            </script>
        """.trimIndent()
        val mixSources = HostStreamParsers.parseMixDropHtml(
            "https://mixdrop.ag/e/xyz",
            mixHtml,
            mapOf("Referer" to "https://mixdrop.ag/e/xyz"),
        )
        assertEquals(1, mixSources.size)
        assertEquals("https://s-mx12.mxdrop.net/v/12345.mp4?s=abc&e=999", mixSources.first().url)
    }

    @Test
    fun `parseVoeHtml decodes base64 HLS URL and parseVidHide links`() {
        // Base64 of "https://cdn.voe.sx/master/index.m3u8" -> "aHR0cHM6Ly9jZG4udm9lLnN4L21hc3Rlci9pbmRleC5tM3U4"
        val voeHtml = """<script>var sources = {'hls': 'aHR0cHM6Ly9jZG4udm9lLnN4L21hc3Rlci9pbmRleC5tM3U4'};</script>"""
        val voeParsed = HostStreamParsers.parseVoeHtml("https://voe.sx/demo", voeHtml, emptyMap())
        assertEquals(1, voeParsed.sources.size)
        assertEquals("https://cdn.voe.sx/master/index.m3u8", voeParsed.sources.first().url)

        val vidHideHtml = """<script>var links = {"hls2":"https://cdn1.vidhide.com/hls/720.m3u8","hls4":"https://cdn2.vidhide.com/hls/1080p/master.m3u8"};</script>"""
        val bundle = HostStreamParsers.parseStandardPackedOrEmbedHtml(
            "https://vidhidepro.com/v/demo",
            vidHideHtml,
            mapOf("Referer" to "https://vidhidepro.com/v/demo"),
            "VidHide",
        )
        assertEquals(2, bundle.sources.size)
        assertTrue(bundle.sources.any { it.url.contains("master.m3u8") })
    }

    @Test
    fun `resolver orchestrates DoodStream pass_md5 fetch and Cloudflare fallback detection`() = runBlocking {
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val urlStr = req.url.toString()
                val (code, body) = when {
                    "dood.wf/e/clip1" in urlStr -> 200 to """
                        <html><head><title>Dood Clip</title></head>
                        <script>${'$'}.get('/pass_md5/h1/h2', function(){ return "?token=tk77&expiry=1"; });</script>
                        </html>
                    """.trimIndent()
                    "dood.wf/pass_md5/h1/h2" in urlStr -> 200 to "https://node.dood.cdn/u/"
                    "lulustream.com/e/cfblock" in urlStr -> 403 to "<html><title>Just a moment...</title>cf_chl_opt</html>"
                    else -> 404 to ""
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("OK")
                    .body(body.toResponseBody("text/html".toMediaType()))
                    .build()
            }
            .build()

        val resolver = NetworkStreamHostResolver(mockClient)

        val doodRes = resolver.resolve("https://dood.wf/e/clip1")
        assertTrue(doodRes.isResolved)
        assertFalse(doodRes.needsBrowserSniff)
        assertEquals("Dood Clip", doodRes.title)
        val cdnUrl = doodRes.sources.first().url
        assertTrue(cdnUrl.startsWith("https://node.dood.cdn/u/"))
        assertTrue("?token=tk77&expiry=" in cdnUrl)
        assertEquals("https://dood.wf/e/clip1", doodRes.sources.first().headers["Referer"])

        val cfRes = resolver.resolve("https://lulustream.com/e/cfblock")
        assertFalse(cfRes.isResolved)
        assertTrue(cfRes.needsBrowserSniff)
    }
}
