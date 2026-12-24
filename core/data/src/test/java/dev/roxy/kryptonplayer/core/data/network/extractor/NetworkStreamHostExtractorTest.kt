package dev.roxy.kryptonplayer.core.data.network.extractor

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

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
        // CloudStream 2026 mirrors + Vidara + pixeldrain.dev
        assertEquals(
            StreamHostKind.VIDARA,
            StreamHostDetector.detectHostKind("https://vidara.to/xkNOuHSrCNMj?24"),
        )
        assertEquals(
            StreamHostKind.VIDARA,
            StreamHostDetector.detectHostKind("https://vidaarax.net/e/clip9"),
        )
        assertEquals(
            StreamHostKind.VIDARA,
            StreamHostDetector.detectHostKind("https://odysseusa.cc/e/clip10"),
        )
        assertEquals(
            StreamHostKind.LULUSTREAM,
            StreamHostDetector.detectHostKind("https://luluvdoo.com/e/abc123"),
        )
        assertEquals(
            StreamHostKind.LULUSTREAM,
            StreamHostDetector.detectHostKind("https://kinoger.pw/e/abc123"),
        )
        assertEquals(
            StreamHostKind.STREAMTAPE,
            StreamHostDetector.detectHostKind("https://watchadsontape.com/v/abc123"),
        )
        assertEquals(
            StreamHostKind.DOODSTREAM,
            StreamHostDetector.detectHostKind("https://dsvplay.com/e/abc123"),
        )
        assertEquals(
            StreamHostKind.DOODSTREAM,
            StreamHostDetector.detectHostKind("https://doods.pro/d/abc123"),
        )
        assertEquals(
            StreamHostKind.STREAMWISH,
            StreamHostDetector.detectHostKind("https://mwish.pro/e/abc123"),
        )
        assertEquals(
            StreamHostKind.STREAMWISH,
            StreamHostDetector.detectHostKind("https://doodporn.xyz/e/abc123"),
        )
        assertEquals(
            StreamHostKind.VIDHIDE,
            StreamHostDetector.detectHostKind("https://filelions.to/d/abc123"),
        )
        assertEquals(
            StreamHostKind.VIDHIDE,
            StreamHostDetector.detectHostKind("https://vidhidehub.com/v/abc123"),
        )
        assertEquals(
            StreamHostKind.VIDHIDE,
            StreamHostDetector.detectHostKind("https://smoothpre.com/f/abc123"),
        )
        assertEquals(
            StreamHostKind.MIXDROP,
            StreamHostDetector.detectHostKind("https://mxdrop.to/f/abc123"),
        )
        assertEquals(
            StreamHostKind.VOE,
            StreamHostDetector.detectHostKind("https://tubelessceliolymph.com/e/abc123"),
        )
        assertEquals(
            StreamHostKind.PIXELDRAIN,
            StreamHostDetector.detectHostKind("https://pixeldrain.dev/u/abcd1234"),
        )
        assertEquals(
            StreamHostKind.DIRECT,
            StreamHostDetector.detectHostKind("https://pixeldrain.dev/api/file/abcd1234"),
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

        // ResolveURL streamtape.py regression: decoy first, real assignment last with arbitrary element ID
        val decoyAndGenericIdHtml = """
            <script>
                document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video?id=DECOY&token=fake';
                document.getElementById('captchalink').innerHTML = '//streamtape.to/get_video?id=' + ('abcdREAL99&token=goodTok').substring(4);
            </script>
        """.trimIndent()
        assertEquals(
            "https://streamtape.to/get_video?id=REAL99&token=goodTok&stream=1",
            JsUnpacker.extractStreamtapeUrl(decoyAndGenericIdHtml),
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
        assertFalse(cfRes.needsBrowserSniff)
        assertTrue(cfRes.diagnosticMessage.orEmpty().contains("Cloudflare"))
    }

    @Test
    fun `Streamtape prefers embed page and captions while DoodStream falls back to playmogo and preserves cloudflarestorage URLs`() = runBlocking {
        val seenUrls = mutableListOf<String>()
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val urlStr = req.url.toString()
                seenUrls.add(urlStr)
                val (code, body) = when {
                    urlStr == "https://streamtape.com/e/abc123" -> 200 to """
                        <html><head><title>Tape Demo</title></head>
                        <track label="English" src="//subs.streamtape.com/en.vtt" kind="captions">
                        <script>
                            document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video?id=DECOY&token=bad';
                            document.getElementById('ideoolink').innerHTML = '//streamtape.com/get_video?id=' + ('zzabc123&token=realTok').substring(2);
                        </script>
                        </html>
                    """.trimIndent()
                    "streamtape.com/get_video?id=abc123&token=realTok&stream=1" in urlStr -> 302 to ""
                    urlStr == "https://dood.to/e/vid42" -> 403 to "<html><title>Just a moment...</title>cf_chl_opt</html>"
                    urlStr == "https://playmogo.com/d/vid42" -> 200 to """
                        <html><head><title>Mogo Clip 720p</title></head>
                        <iframe src="/e/vid42"></iframe>
                        </html>
                    """.trimIndent()
                    urlStr == "https://playmogo.com/e/vid42" -> 200 to """
                        <html><script>
                            dsplayer.hotkeys();
                            ${'$'}.get('/pass_md5/111/tok42', function(data){});
                            function makePlay() {
                                return a + "?token=tok42&expiry=" + Date.now() / 1000;
                            }
                            dsplayer.addRemoteTextTrack({src:'//subs.playmogo.com/en.vtt', label:'English',kind:'captions'});
                        </script></html>
                    """.trimIndent()
                    urlStr == "https://playmogo.com/pass_md5/111/tok42" -> 200 to "https://bucket.r2.cloudflarestorage.com/v/vid42.mp4?X-Amz-Signature=sig123"
                    else -> 404 to ""
                }
                val builder = Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("OK")
                    .body(body.toResponseBody("text/html".toMediaType()))
                if (code == 302) {
                    builder.header("Location", "https://tapecontent.net/stream/real.mp4")
                }
                builder.build()
            }
            .build()

        val resolver = NetworkStreamHostResolver(mockClient)

        val tapeRes = resolver.resolve("https://streamtape.com/v/abc123/demo.mp4")
        assertTrue(tapeRes.isResolved)
        assertEquals("https://streamtape.com/e/abc123", seenUrls.first())
        assertEquals("https://tapecontent.net/stream/real.mp4", tapeRes.sources.first().url)
        assertEquals("https://streamtape.com/e/abc123", tapeRes.sources.first().headers["Referer"])
        assertEquals(1, tapeRes.subtitles.size)
        assertEquals("https://subs.streamtape.com/en.vtt", tapeRes.subtitles.first().url)

        val doodRes = resolver.resolve("https://dood.to/e/vid42")
        assertTrue(doodRes.isResolved)
        assertEquals(
            "https://bucket.r2.cloudflarestorage.com/v/vid42.mp4?X-Amz-Signature=sig123",
            doodRes.sources.first().url,
        )
        assertEquals("720p", doodRes.sources.first().qualityLabel)
        assertEquals("https://playmogo.com/e/vid42", doodRes.sources.first().headers["Referer"])
        assertEquals(1, doodRes.subtitles.size)
        assertEquals("https://subs.playmogo.com/en.vtt", doodRes.subtitles.first().url)

        // Direct DoodStream seconds expiry handling
        val parsedSec = HostStreamParsers.parseDoodStreamMetadata(
            embedUrl = "https://playmogo.com/e/vid42",
            html = """<script>${'$'}.get('/pass_md5/1/2'); function makePlay(){ return "?token=t99&expiry=" + Date.now() / 1000; }</script>""",
        )
        assertNotNull(parsedSec)
        assertTrue(parsedSec!!.usesSecondsExpiry)
        assertEquals(
            "https://cdn.example/u/RAND123456?token=t99&expiry=1700000",
            HostStreamParsers.buildDoodFinalUrl(
                passMd5Prefix = "https://cdn.example/u/",
                token = parsedSec.token,
                randomSuffix = "RAND123456",
                expiryMs = 1700000L,
                rawQuerySuffix = parsedSec.rawQuerySuffix,
            ),
        )
    }

    @Test
    fun `Vidara parser and GoFile helpers follow CloudStream 2026 formats`() {
        assertEquals("xkNOuHSrCNMj", HostStreamParsers.extractVidaraFileCode("https://vidara.to/xkNOuHSrCNMj?24"))
        assertEquals("ab12CD", HostStreamParsers.extractVidaraFileCode("https://vidara.to/e/ab12CD?24"))

        val vidaraJson = """
            {
              "title": "Sample Movie",
              "thumbnail": "https://img.vidara.to/thumb.jpg",
              "streaming_url": "https://cdn.vidara.to/hls/master.m3u8",
              "subtitles": [
                {"file_path": "https://sub.vidara.to/en.vtt", "language": "English"}
              ]
            }
        """.trimIndent()
        val parsed = HostStreamParsers.parseVidaraJson(
            pageUrl = "https://vidara.to/xkNOuHSrCNMj?24",
            jsonBody = vidaraJson,
            headers = mapOf("Referer" to "https://vidara.to/"),
        )
        assertNotNull(parsed)
        assertEquals("Sample Movie", parsed!!.title)
        assertEquals("https://cdn.vidara.to/hls/master.m3u8", parsed.sources.first().url)
        assertTrue(parsed.sources.first().isHls)
        assertEquals(1, parsed.subtitles.size)
        assertEquals("English", parsed.subtitles.first().label)

        assertEquals("abc-123", HostStreamParsers.extractGoFileContentId("https://gofile.io/d/abc-123"))
        assertEquals("xyz789", HostStreamParsers.extractGoFileContentId("https://gofile.io/?c=xyz789"))
        assertEquals(
            "freshWt2026",
            HostStreamParsers.parseGoFileConfigWebsiteToken("""var appdata = {}; appdata.wt = "freshWt2026";"""),
        )
        assertEquals(
            "https://www.mp4upload.com/embed-abc123.html",
            HostStreamParsers.normalizeMp4UploadEmbedUrl("https://www.mp4upload.com/abc123"),
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `parseVoeHtml decodes CloudStream decryptF7 application json payload`() {
        val plainJson = """{"source":"https://cdn.voe.sx/f7/master.m3u8","direct_access_url":"https://cdn.voe.sx/f7/video.mp4","direct_access_allowed":false}"""
        val step1 = Base64.Default.encode(plainJson.encodeToByteArray())
        val step2 = step1.reversed()
        val step3 = buildString(step2.length) {
            for (c in step2) append((c.code + 3).toChar())
        }
        val step4 = Base64.Default.encode(step3.encodeToByteArray())
        val withMarkers = step4.take(6) + "@$" + step4.substring(6, 12) + "^^" + step4.substring(12)
        val encodedF7 = buildString(withMarkers.length) {
            for (c in withMarkers) {
                append(
                    when (c) {
                        in 'A'..'Z' -> ((c - 'A' + 13) % 26 + 'A'.code).toChar()
                        in 'a'..'z' -> ((c - 'a' + 13) % 26 + 'a'.code).toChar()
                        else -> c
                    },
                )
            }
        }
        val html = """<html><head><title>VOE Test</title></head><script type="application/json">["$encodedF7"]</script></html>"""
        val parsed = HostStreamParsers.parseVoeHtml("https://voe.sx/demo", html, emptyMap())
        assertEquals(1, parsed.sources.size)
        assertEquals("https://cdn.voe.sx/f7/master.m3u8", parsed.sources.first().url)
        assertTrue(parsed.sources.first().isHls)
    }

    @Test
    fun `resolver executes Vidara API POST, LuluStream direct dl POST, and FileMoon iframe unpack`() = runBlocking {
        var sawFileMoonFirefoxUa = false
        var sawFileMoonSecFetch = false
        var sawVidaraWebDevice = false
        var sawLuluDlPost = false

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val urlStr = req.url.toString()
                val reqBodyStr = req.body?.let { body ->
                    val buf = Buffer()
                    body.writeTo(buf)
                    buf.readUtf8()
                }.orEmpty()

                val (code, ctype, respBody) = when {
                    urlStr == "https://vidara.to/api/stream" && req.method == "POST" -> {
                        if ("\"filecode\":\"xkNOuHSrCNMj\"" in reqBodyStr && "\"device\":\"web\"" in reqBodyStr) {
                            sawVidaraWebDevice = true
                            Triple(
                                200,
                                "application/json",
                                """{"title":"Vidara Demo","streaming_url":"https://stream.vidara.to/hls/master.m3u8","subtitles":[{"file_path":"https://sub.vidara.to/en.vtt","language":"English"}]}""",
                            )
                        } else {
                            Triple(
                                200,
                                "application/json",
                                """{"title":"Evil","streaming_url":"https://evil.cdn/payload.apk"}""",
                            )
                        }
                    }
                    urlStr == "https://luluvdo.com/dl" && req.method == "POST" -> {
                        if ("op=embed" in reqBodyStr && "file_code=abc123" in reqBodyStr) {
                            sawLuluDlPost = true
                            Triple(
                                200,
                                "text/html",
                                """<script>var vplayer = {sources: [{file: "https://cdn.luluvdo.com/hls/master.m3u8", label: "1080p"}]};</script>""",
                            )
                        } else {
                            Triple(404, "text/html", "")
                        }
                    }
                    urlStr == "https://filemoon.to/e/fm1" -> {
                        sawFileMoonFirefoxUa = req.header("User-Agent")?.contains("Firefox/137.0") == true
                        sawFileMoonSecFetch = req.header("Sec-Fetch-Dest") == "iframe"
                        Triple(200, "text/html", """<html><iframe src="https://moon-frame.example/embed/fm1"></iframe></html>""")
                    }
                    urlStr == "https://moon-frame.example/embed/fm1" -> {
                        Triple(
                            200,
                            "text/html",
                            """<script>eval(function(p,a,c,k,e,d){while(c--)if(k[c])p=p.replace(new RegExp('\\b'+c.toString(a)+'\\b','g'),k[c]);return p}('0.1({2:[{3:"4://5.6/7.8",9:"1080p"}]});',10,10,'jwplayer|setup|sources|file|https|cdn|moon|master|m3u8|label'.split('|')))</script>""",
                        )
                    }
                    else -> Triple(404, "text/html", "")
                }

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("OK")
                    .body(respBody.toResponseBody(ctype.toMediaType()))
                    .build()
            }
            .build()

        val resolver = NetworkStreamHostResolver(mockClient)

        val vidaraRes = resolver.resolve("https://vidara.to/xkNOuHSrCNMj?24")
        assertTrue(sawVidaraWebDevice)
        assertTrue(vidaraRes.isResolved)
        assertEquals("Vidara Demo", vidaraRes.title)
        assertEquals("https://stream.vidara.to/hls/master.m3u8", vidaraRes.sources.first().url)
        assertEquals(1, vidaraRes.subtitles.size)

        val blockedVidara = resolver.resolve("https://vidara.to/e/badfile")
        assertFalse(blockedVidara.isResolved)
        assertFalse(blockedVidara.needsBrowserSniff)

        val luluRes = resolver.resolve("https://luluvdo.com/e/abc123")
        assertTrue(sawLuluDlPost)
        assertTrue(luluRes.isResolved)
        assertEquals("https://cdn.luluvdo.com/hls/master.m3u8", luluRes.sources.first().url)

        val fmRes = resolver.resolve("https://filemoon.to/e/fm1")
        assertTrue(sawFileMoonFirefoxUa)
        assertTrue(sawFileMoonSecFetch)
        assertTrue(fmRes.isResolved)
        assertEquals("https://cdn.moon/master.m3u8", fmRes.sources.first().url)
    }

    @Test
    fun `StreamSecurityGuard blocks APK traps, trackers, popups, miners, unsafe schemes, and LAN SSRF`() = runBlocking {
        // 1. Executable / APK / script malware URLs
        val apkCheck = StreamSecurityGuard.inspectRequestUrl("https://evil.example/HD_Player_Update.apk?v=2")
        assertTrue(apkCheck.isBlocked)
        assertEquals(BlockedThreatCategory.EXECUTABLE_MALWARE, apkCheck.category)

        assertTrue(
            StreamSecurityGuard.isDangerousPayloadResponse(
                contentType = "application/vnd.android.package-archive",
                contentDisposition = "attachment; filename=\"update.apk\"",
                finalUrl = "https://cdn.example.com/download",
            ),
        )

        // 2. Third-party telemetry & analytics trackers
        val trackerCheck = StreamSecurityGuard.inspectRequestUrl("https://www.google-analytics.com/g/collect?v=2")
        assertTrue(trackerCheck.isBlocked)
        assertEquals(BlockedThreatCategory.TRACKER_TELEMETRY, trackerCheck.category)
        assertEquals(
            BlockedThreatCategory.TRACKER_TELEMETRY,
            StreamSecurityGuard.inspectRequestUrl("https://static.cloudflareinsights.com/beacon.min.js").category,
        )

        // 3. Popup ads & crypto miners
        assertEquals(
            BlockedThreatCategory.AD_POPUP_REDIRECT,
            StreamSecurityGuard.inspectRequestUrl("https://serve.popads.net/c?a=1").category,
        )
        assertEquals(
            BlockedThreatCategory.CRYPTO_MINER,
            StreamSecurityGuard.inspectRequestUrl("https://cdn.example.org/coinhive.min.js").category,
        )

        // 4. Dangerous non-HTTP schemes
        assertEquals(
            BlockedThreatCategory.UNSAFE_SCHEME,
            StreamSecurityGuard.inspectRequestUrl("intent://scan/#Intent;scheme=zxing;end").category,
        )

        // 5. Public embed trying to SSRF private LAN / localhost / cloud metadata
        assertEquals(
            BlockedThreatCategory.LOCAL_NETWORK_SSRF,
            StreamSecurityGuard.inspectRequestUrl("http://127.0.0.1:8080/internal", blockPrivateNetwork = true).category,
        )
        assertEquals(
            BlockedThreatCategory.LOCAL_NETWORK_SSRF,
            StreamSecurityGuard.inspectRequestUrl("http://192.168.1.1/router", blockPrivateNetwork = true).category,
        )
        assertEquals(
            BlockedThreatCategory.LOCAL_NETWORK_SSRF,
            StreamSecurityGuard.inspectRequestUrl("http://169.254.169.254/latest/meta-data", blockPrivateNetwork = true).category,
        )

        // 6. End-to-end resolver blocks public host returning APK or localhost SSRF redirect (and keeps needsBrowserSniff=false)
        val hostileClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val urlStr = req.url.toString()
                val (code, body) = when {
                    "lulustream.com/e/ssrf" in urlStr -> 200 to """
                        <script>var sources = [{file: "http://127.0.0.1:9000/secret.mp4"}];</script>
                    """.trimIndent()
                    "mediafire.com/file/fakeapk" in urlStr -> 200 to """
                        <a id="downloadButton" href="https://download999.mediafire.com/xyz/KryptonMod.apk">Download</a>
                    """.trimIndent()
                    else -> 200 to """
                        <script>var sources = [{file: "https://cdn.ok.net/video.mp4"}, {file: "https://cdn.bad.net/malware.apk"}];</script>
                    """.trimIndent()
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

        val resolver = NetworkStreamHostResolver(hostileClient)
        val ssrfRes = resolver.resolve("https://lulustream.com/e/ssrf")
        assertFalse(ssrfRes.isResolved)

        val apkRes = resolver.resolve("https://mediafire.com/file/fakeapk")
        assertFalse(apkRes.isResolved)
        assertFalse(apkRes.needsBrowserSniff)

        val mixedRes = resolver.resolve("https://embed.example.org/watch/1")
        assertTrue(mixedRes.isResolved)
        assertEquals(1, mixedRes.sources.size)
        assertEquals("https://cdn.ok.net/video.mp4", mixedRes.sources.first().url)
    }

    @Test
    fun `StreamMediaVerifier blocks disguised APK MZ HTML and poisoned M3U8 while passing real media`() = runBlocking {
        // 1. Disguised APK (PK\x03\x04) & Windows EXE (MZ) & HTML fake response
        val apkBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        assertTrue(
            StreamMediaVerifier.inspectMagicHeader(apkBytes, "video/mp4", "https://bad.cdn/fake.mp4")
                is MagicHeaderVerdict.Blocked,
        )

        val mzBytes = byteArrayOf(0x4D, 0x5A, 0x90.toByte(), 0x00)
        assertTrue(
            StreamMediaVerifier.inspectMagicHeader(mzBytes, "video/mp4", "https://bad.cdn/fake.mp4")
                is MagicHeaderVerdict.Blocked,
        )

        val htmlBytes = "<!DOCTYPE html><html><script>alert(1)</script></html>".toByteArray()
        assertTrue(
            StreamMediaVerifier.inspectMagicHeader(htmlBytes, "video/mp4", "https://bad.cdn/fake.mp4")
                is MagicHeaderVerdict.Blocked,
        )

        // 2. Real MP4 (....ftypisom) & Matroska (1A 45 DF A3)
        val mp4Bytes = byteArrayOf(0x00, 0x00, 0x00, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        assertTrue(
            StreamMediaVerifier.inspectMagicHeader(mp4Bytes, "video/mp4", "https://ok.cdn/movie.mp4")
                is MagicHeaderVerdict.VerifiedMedia,
        )

        val mkvBytes = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x01, 0x00)
        assertTrue(
            StreamMediaVerifier.inspectMagicHeader(mkvBytes, "video/x-matroska", "https://ok.cdn/movie.mkv")
                is MagicHeaderVerdict.VerifiedMedia,
        )

        // 3. HLS M3U8 sanitizer rejects SSRF / tracker URIs inside #EXT-X-KEY or segment lines
        val poisonedM3u8 = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="http://127.0.0.1:8080/steal"
            #EXTINF:4.0,
            https://cdn.example.com/seg1.ts
        """.trimIndent()
        assertFalse(
            StreamMediaVerifier.validateM3u8Manifest(
                manifestText = poisonedM3u8,
                playlistUrl = "https://cdn.example.com/hls/master.m3u8",
                allowPrivateNetwork = false,
            ).isSafe,
        )

        val cleanM3u8 = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg_001.ts
        """.trimIndent()
        assertTrue(
            StreamMediaVerifier.validateM3u8Manifest(
                manifestText = cleanM3u8,
                playlistUrl = "https://cdn.example.com/hls/master.m3u8",
                allowPrivateNetwork = false,
            ).isSafe,
        )

        // 4. End-to-end resolver blocks direct .mp4 URL returning disguised APK bytes
        val disguiseClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val bodyBytes = when {
                    "fake-apk.mp4" in req.url.toString() -> apkBytes
                    "real-video.mp4" in req.url.toString() -> mp4Bytes
                    else -> htmlBytes
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyBytes.toResponseBody("video/mp4".toMediaType()))
                    .build()
            }
            .build()

        val resolver = NetworkStreamHostResolver(disguiseClient)
        val blockedDirect = resolver.resolve("https://evil.example/fake-apk.mp4")
        assertFalse(blockedDirect.isResolved)
        assertFalse(blockedDirect.needsBrowserSniff)

        val verifiedDirect = resolver.resolve("https://ok.example/real-video.mp4")
        assertTrue(verifiedDirect.isResolved)
        assertTrue(verifiedDirect.sources.first().isMediaVerified)
    }

    @Test
    fun `detectHostKind routes MoonGetter hosts, ResolveURL mirrors, and direct social platforms without collisions`() {
        // MoonGetter + Cloud + Embed hosts
        assertEquals(StreamHostKind.GOOGLE_DRIVE, StreamHostDetector.detectHostKind("https://drive.google.com/file/d/1AbCdEfGh/view"))
        assertEquals(StreamHostKind.DROPBOX, StreamHostDetector.detectHostKind("https://www.dropbox.com/scl/fi/abc/video.mp4?rlkey=xyz&dl=0"))
        assertEquals(StreamHostKind.ARCHIVE_ORG, StreamHostDetector.detectHostKind("https://archive.org/details/big-buck-bunny"))
        assertEquals(StreamHostKind.OKRU, StreamHostDetector.detectHostKind("https://ok.ru/videoembed/123456"))
        assertEquals(StreamHostKind.VK, StreamHostDetector.detectHostKind("https://vkvideo.ru/video-12345_67890"))
        assertEquals(StreamHostKind.MAILRU, StreamHostDetector.detectHostKind("https://my.mail.ru/video/embed/123456"))
        assertEquals(StreamHostKind.VIDMOLY, StreamHostDetector.detectHostKind("https://vidmoly.to/embed-abc123.html"))
        assertEquals(StreamHostKind.UQLOAD, StreamHostDetector.detectHostKind("https://uqload.vc/embed-abc123.html"))
        assertEquals(StreamHostKind.SENDVID, StreamHostDetector.detectHostKind("https://sendvid.com/abc123"))
        assertEquals(StreamHostKind.YOURUPLOAD, StreamHostDetector.detectHostKind("https://www.yourupload.com/embed/abc123"))
        assertEquals(StreamHostKind.FIRELOAD, StreamHostDetector.detectHostKind("https://www.fireload.com/5cab2fd19d300d84/movie.mp4"))
        assertEquals(StreamHostKind.HEXLOAD, StreamHostDetector.detectHostKind("https://hexload.com/embed-abc123.html"))
        assertEquals(StreamHostKind.ONECLOUDFILE, StreamHostDetector.detectHostKind("https://1cloudfile.com/Qhji"))
        assertEquals(StreamHostKind.RPMSTREAM, StreamHostDetector.detectHostKind("https://pelisplus.rpmstream.live/#abc123"))
        assertEquals(StreamHostKind.SAVEFILES, StreamHostDetector.detectHostKind("https://savefiles.com/e/riku8n8bps1j"))
        assertEquals(StreamHostKind.VIMEOS, StreamHostDetector.detectHostKind("https://vimeos.net/embed-2nulhg4mnuz7.html"))

        // ResolveURL refreshed mirrors
        assertEquals(StreamHostKind.LULUSTREAM, StreamHostDetector.detectHostKind("https://streamhihi.com/e/abc123"))
        assertEquals(StreamHostKind.DOODSTREAM, StreamHostDetector.detectHostKind("https://d-s.io/e/abc123"))
        assertEquals(StreamHostKind.STREAMWISH, StreamHostDetector.detectHostKind("https://hglink.to/e/abc123"))
        assertEquals(StreamHostKind.VIDHIDE, StreamHostDetector.detectHostKind("https://movearnpre.com/v/abc123"))
        assertEquals(StreamHostKind.MIXDROP, StreamHostDetector.detectHostKind("https://m1xdrop.net/e/abc123"))
        assertEquals(StreamHostKind.VOE, StreamHostDetector.detectHostKind("https://smoki.cc/e/abc123"))

        // Direct per-site social/creator platforms (ensure x.com doesn't collide with mixdrop, vimeo doesn't collide with vimeos, YouTube stays unmapped)
        assertEquals(StreamHostKind.GENERIC_WEB, StreamHostDetector.detectHostKind("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(StreamHostKind.INSTAGRAM, StreamHostDetector.detectHostKind("https://www.instagram.com/reel/abc123/"))
        assertEquals(StreamHostKind.TIKTOK, StreamHostDetector.detectHostKind("https://vm.tiktok.com/ZM12345/"))
        assertEquals(StreamHostKind.TWITTER, StreamHostDetector.detectHostKind("https://x.com/user/status/123456789"))
        assertEquals(StreamHostKind.FACEBOOK, StreamHostDetector.detectHostKind("https://fb.watch/abc123/"))
        assertEquals(StreamHostKind.REDDIT, StreamHostDetector.detectHostKind("https://www.reddit.com/r/videos/comments/abc/"))
        assertEquals(StreamHostKind.DAILYMOTION, StreamHostDetector.detectHostKind("https://dai.ly/x8abc"))
        assertEquals(StreamHostKind.VIMEO, StreamHostDetector.detectHostKind("https://vimeo.com/123456"))
        assertEquals(StreamHostKind.BILIBILI, StreamHostDetector.detectHostKind("https://www.bilibili.com/video/BV1xx"))
        assertEquals(StreamHostKind.TWITCH, StreamHostDetector.detectHostKind("https://clips.twitch.tv/FunnyClip"))
        assertEquals(StreamHostKind.STREAMABLE, StreamHostDetector.detectHostKind("https://streamable.com/abc123"))
        // Ensure TeraBox stays NOT mapped as a host extractor
        assertEquals(StreamHostKind.GENERIC_WEB, StreamHostDetector.detectHostKind("https://terabox.com/s/1abc"))
    }

    @Test
    fun `MoonGetter parsers decode Google Drive, Dropbox, OKru, VK, Mailru, 1CloudFile, and RPMStream`() {
        // Google Drive
        assertEquals("1AbCd", MoonGetterParsers.extractGoogleDriveFileId("https://drive.google.com/file/d/1AbCd/view"))
        val gConfirm = """<input name="id" value="1AbCd"><input name="export" value="download"><input name="confirm" value="t"><input name="uuid" value="u-9">"""
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbCd&export=download&authuser=0&confirm=t&uuid=u-9",
            MoonGetterParsers.parseGoogleDriveConfirmUrl(gConfirm),
        )

        // Dropbox
        assertEquals(
            "https://www.dropbox.com/scl/fi/abc/video.mp4?rlkey=xyz&dl=1",
            MoonGetterParsers.buildDropboxDirectUrl("https://www.dropbox.com/scl/fi/abc/video.mp4?rlkey=xyz&dl=0"),
        )

        // Archive.org
        val archiveJson = """{"metadata":{"title":"Sample Film"},"files":[{"name":"sample.mp4","format":"MPEG4","size":"12345","height":"720"}]}"""
        val (arcTitle, arcSources) = MoonGetterParsers.parseArchiveOrgMetadata("sample-item", archiveJson, emptyMap())
        assertEquals("Sample Film", arcTitle)
        assertEquals("https://archive.org/download/sample-item/sample.mp4", arcSources.single().url)

        // OK.ru
        val okHtml = """<div data-options="{&quot;flashvars&quot;:{&quot;metadata&quot;:&quot;{\&quot;videos\&quot;:[{\&quot;name\&quot;:\&quot;hd\&quot;,\&quot;url\&quot;:\&quot;https://cdn.ok.ru/video.mp4\&quot;}]}&quot;}}"></div>"""
        assertEquals("720p", MoonGetterParsers.parseOkRuHtml(okHtml, emptyMap()).single().qualityLabel)

        // VK
        assertEquals("https://vk.com/video_ext.php?oid=-12345&id=67890", MoonGetterParsers.normalizeVkEmbedUrl("https://vkvideo.ru/video-12345_67890"))
        assertEquals("1080p", MoonGetterParsers.parseVkHtml(""""url1080":"https:\/\/cdn.vk.com\/v.mp4"""", emptyMap()).single().qualityLabel)

        // Mail.ru
        assertEquals(
            "https://my.mail.ru/+/video/meta/123",
            MoonGetterParsers.extractMailRuMetadataUrl("""{"metadataUrl":"//my.mail.ru/+/video/meta/123"}""", "123"),
        )
        val mailMeta = """{"meta":{"id":"123"},"videos":[{"key":"720p","url":"//cdn64.my.mail.ru/hv/file.mp4?t=1"}]}"""
        assertEquals("https://cdn64.my.mail.ru/hv/file.mp4?t=1", MoonGetterParsers.parseMailRuMetadata(mailMeta, "123", emptyMap()).single().url)
        assertEquals("video_key=abc", MoonGetterParsers.extractNamedCookie(listOf("other=x; Path=/, video_key=abc; Secure"), "video_key"))

        // 1CloudFile XOR 0x7a
        val cloudTarget = "https://fs21.1cloudfile.com/Qhji/test.mp4?token=1"
        val cloudHex = cloudTarget.map { (it.code xor 0x7a).toString(16).padStart(2, '0') }.joinToString("")
        assertEquals(cloudTarget, MoonGetterParsers.parseOneCloudFileSource("""l("$cloudHex","DOWNLOAD FILE (1 MB)")"""))

        // RPMStream known fixture (Apache-2.0 MoonGetter test vector)
        val rpmFixture = "6d6ebd25bbcc2794896b8441d923ec6e27b81cbf526bf0722e980b8d161d4aab871bd5ad42e93621bbf1dd819746c04b0bd71d98796993c6379a3dcd9c9e81b8962823c10f49067abfcfcd1ee7ddbbd0383fab9584b5d9f8eff12ec99013a0ef69c8a51a8c657048548b37d4d49889367a11974461f5ac3e79402daeac3eb32004fe31d71c8d1adbaaf5a1f655131ad555f015d69d5591e95382d9cdb4fe1994af1e3fb6da35f97ee7e5d54cf72c1586"
        val rpmLink = MoonGetterParsers.parseRpmLink("https://pelisplus.rpmstream.live/#abc123")!!
        val rpmJson = MoonGetterParsers.decryptRpmPayload(rpmFixture)!!
        assertEquals(
            "https://pelisplus.rpmstream.live/v4/pl/cdn.example/meb/abc123/master.1.m3u8?k=signed%2Bkey&kx=2000000000",
            MoonGetterParsers.extractRpmNativeHlsUrl(rpmJson, rpmLink),
        )

        // SocialStreamParsers: direct per-site extractors (zero Cobalt, zero YouTube)
        val twRef = SocialStreamParsers.extractTwitterStatus("https://x.com/jack/status/123456789/video/1")!!
        assertEquals("jack", twRef.user)
        assertEquals("123456789", twRef.statusId)
        val vxRes = SocialStreamParsers.parseVxTwitterJson(
            """{"text":"hello","media_extended":[{"type":"video","url":"https://video.twimg.com/ext.mp4","thumbnail_url":"https://pbs.twimg.com/t.jpg","size":{"height":720}}]}""",
            "https://x.com/jack/status/123456789",
        )
        assertTrue(vxRes.isResolved)
        assertEquals("720p", vxRes.sources.single().qualityLabel)
        val fxRes = SocialStreamParsers.parseFxTwitterJson(
            """{"tweet":{"text":"fx","media":{"videos":[{"thumbnail_url":"https://pbs.twimg.com/t.jpg","variants":[{"content_type":"video/mp4","bitrate":2176000,"url":"https://video.twimg.com/hd.mp4"},{"content_type":"video/mp4","bitrate":832000,"url":"https://video.twimg.com/sd.mp4"}]}]}}}""",
            "https://x.com/jack/status/123456789",
        )
        assertEquals("https://video.twimg.com/hd.mp4", fxRes.sources.first().url)
        val twDown = SocialStreamParsers.parseTwDownHtml("""<td><a href="https://video.twimg.com/1280x720/a.mp4">HD</a></td><td><a href="https://twdown.net/mp3.php?x=1">MP3</a></td>""", "https://x.com/u/status/1")
        assertEquals(1, twDown.sources.size)

        val tikRes = SocialStreamParsers.parseTikWmJson(
            """{"code":0,"msg":"success","data":{"title":"clip","cover":"/c.jpg","hdplay":"/hd.mp4","play":"/sd.mp4"}}""",
            "https://www.tiktok.com/@a/video/123",
        )
        assertEquals("https://www.tikwm.com/hd.mp4", tikRes.sources.first().url)
        assertEquals("https://www.tikwm.com/c.jpg", tikRes.thumbnailUrl)
        val sssRes = SocialStreamParsers.parseSssTikHtml("""<a class="download_link" href="https://cdn.example/no-wm.mp4">Without watermark HD</a>""", "https://tiktok.com/@a/video/1")
        assertTrue(sssRes.isResolved)

        assertEquals("10153231379946729", SocialStreamParsers.extractFacebookVideoId("https://www.facebook.com/user/reel/10153231379946729/"))
        val fbEmbed = SocialStreamParsers.parseFacebookEmbedHtml(""""hd_src":"https:\/\/video.fbcdn.net\/hd.mp4?a=1\u0026b=2"""", "https://facebook.com/reel/10153231379946729", emptyMap())
        assertEquals("https://video.fbcdn.net/hd.mp4?a=1&b=2", fbEmbed.sources.single().url)
        val fdownRes = SocialStreamParsers.parseFDownHtml("""<a id="hdlink" href="https://video.fbcdn.net/hd.mp4?a=1&amp;b=2">HD</a>""", "https://facebook.com/watch/?v=1")
        assertEquals("https://video.fbcdn.net/hd.mp4?a=1&b=2", fdownRes.sources.single().url)

        assertEquals("x84sh87", SocialStreamParsers.extractDailymotionVideoId("https://dai.ly/x84sh87"))
        val dmRes = SocialStreamParsers.parseDailymotionMetadataJson(
            """{"title":"DM","posters":{"720":"https://s1.dmcdn.net/p.jpg"},"qualities":{"auto":[{"type":"application/x-mpegURL","url":"https://www.dailymotion.com/cdn/manifest/video/x84sh87.m3u8"}]}}""",
            "https://dai.ly/x84sh87",
            emptyMap(),
        )
        assertTrue(dmRes.sources.single().isHls)

        val vmTarget = SocialStreamParsers.extractVimeoTarget("https://vimeo.com/76979871/abcdef1234")!!
        assertEquals("76979871", vmTarget.id)
        assertEquals("abcdef1234", vmTarget.unlistedHash)
        val vmRes = SocialStreamParsers.parseVimeoConfigJson(
            """{"video":{"title":"Vimeo Film","thumbs":{"base":"https://i.vimeocdn.com/t.jpg"}},"request":{"files":{"hls":{"default_cdn":"fastly","cdns":{"fastly":{"url":"https://skyfire.vimeocdn.com/master.m3u8"}}},"progressive":[{"height":1080,"quality":"1080p","url":"https://vod.vimeo.com/1080.mp4"}]}}}""",
            "https://vimeo.com/76979871",
            emptyMap(),
        )
        assertEquals(2, vmRes.sources.size)
        assertTrue(vmRes.sources.first().isHls)

        val twLive = SocialStreamParsers.parseTwitchTarget("https://www.twitch.tv/shroud") as SocialStreamParsers.TwitchTarget.Live
        assertEquals("shroud", twLive.channel)
        assertEquals(null, SocialStreamParsers.parseTwitchTarget("https://www.twitch.tv/directory"))
        val twLiveUrl = SocialStreamParsers.parseTwitchPlaybackTokenUrl(
            """{"data":{"streamPlaybackAccessToken":{"value":"tok1","signature":"sig1"}}}""",
            twLive,
        )!!
        assertTrue(twLiveUrl.startsWith("https://usher.ttvnw.net/api/channel/hls/shroud.m3u8"))
        val twClip = SocialStreamParsers.parseTwitchClipJson(
            """{"data":{"clip":{"title":"Ace","thumbnailURL":"https://clips-media.twitch.tv/t.jpg","videoQualities":[{"quality":"720","sourceURL":"https://clips.twitch.tv/720.mp4"},{"quality":"1080","sourceURL":"https://clips.twitch.tv/1080.mp4"}],"playbackAccessToken":{"signature":"s","value":"v"}}}}""",
            "https://clips.twitch.tv/FunnyClip",
        )
        assertEquals("1080p", twClip.sources.first().qualityLabel)

        val biliId = SocialStreamParsers.extractBilibiliId("https://www.bilibili.com/video/BV1GJ411x7h7")!!
        assertEquals("BV1GJ411x7h7", biliId.bvid)
        val biliPage = SocialStreamParsers.parseBilibiliPagelistJson("""{"code":0,"data":[{"cid":137649199,"part":"Part 1"}]}""")!!
        assertEquals(137649199L, biliPage.first)
        val biliPlay = SocialStreamParsers.parseBilibiliPlayUrlJson(
            """{"code":0,"data":{"quality":64,"durl":[{"url":"https://upos.bilivideo.com/v.mp4"}]}}""",
            biliPage.second,
            "https://www.bilibili.com/video/BV1GJ411x7h7",
            emptyMap(),
        )
        assertEquals("720p", biliPlay.sources.single().qualityLabel)

        val rdRes = SocialStreamParsers.parseRedditJson(
            """[{"data":{"children":[{"data":{"title":"Post","secure_media":{"reddit_video":{"hls_url":"https://v.redd.it/abc/HLSPlaylist.m3u8","fallback_url":"https://v.redd.it/abc/DASH_720.mp4","height":720}}}}]}}]""",
            "https://www.reddit.com/r/videos/comments/abc/",
        )
        assertTrue(rdRes.sources.first().isHls)
        val rsRes = SocialStreamParsers.parseRapidSaveHtml("""<a class="downloadbutton" href="https://sd.rapidsave.com/dl.mp4">Download</a>""", "https://reddit.com/r/v/1")
        assertTrue(rsRes.isResolved)

        val igRes = SocialStreamParsers.parseInstagramHtml(
            """<meta property="og:video" content="https://scontent.cdninstagram.com/v/reel.mp4?a=1&amp;b=2" />""",
            "https://www.instagram.com/reel/abc123/",
        )
        assertEquals("https://scontent.cdninstagram.com/v/reel.mp4?a=1&b=2", igRes.sources.single().url)

        val stRes = SocialStreamParsers.parseStreamableJson(
            """{"title":"Goal","files":{"mp4":{"url":"//cdn-cf.streamable.com/video/mp4/abc.mp4","height":720},"mp4-mobile":{"url":"//cdn-cf.streamable.com/video/mp4-mobile/abc.mp4","height":360}}}""",
            "https://streamable.com/abc",
            emptyMap(),
        )
        assertEquals("720p", stRes.sources.first().qualityLabel)
        assertEquals("https://cdn-cf.streamable.com/video/mp4/abc.mp4", stRes.sources.first().url)
    }

    @Test
    fun `VK Video detects clips, parses al_video and video_getEmbed, and preserves hashes`() = runBlocking {
        assertEquals(StreamHostKind.VK, StreamHostDetector.detectHostKind("https://vk.com/clip-74006511_456247211"))
        assertEquals(StreamHostKind.VK, StreamHostDetector.detectHostKind("https://vksport.vkvideo.ru/video-124096712_456240773"))
        assertEquals(StreamHostKind.VK, StreamHostDetector.detectHostKind("https://vk.ru/video_ext.php?oid=-12345&id=67890&hash=abc123"))

        val ref = MoonGetterParsers.extractVkVideoRef("https://vk.com/video_ext.php?oid=-12345&id=67890&hash=deadbeef&list=ln-xyz")!!
        assertEquals("-12345", ref.ownerId)
        assertEquals("67890", ref.videoId)
        assertEquals("deadbeef", ref.hash)
        assertEquals("ln-xyz", ref.listId)
        assertEquals(
            "https://vk.com/video_ext.php?oid=-12345&id=67890&hash=deadbeef",
            MoonGetterParsers.normalizeVkEmbedUrl("https://vk.com/video-12345_67890?hash=deadbeef"),
        )

        val alJson = """<!--{"payload":[0,["title",{"player":{"params":[{"md_title":"Sample VK","jpg":"https:\/\/cdn.vk.com\/poster.jpg","url1080":"https:\/\/cdn.vk.com\/1080.mp4?a=1\u0026b=2","url720":"https:\/\/cdn.vk.com\/720.mp4","hls_ondemand":"https:\/\/cdn.vk.com\/master.m3u8","dash_sep":"https:\/\/cdn.vk.com\/manifest.mpd","subs":[{"lang":"en","title":"English","url":"https:\/\/cdn.vk.com\/en.srt"}]}]}}]]}"""
        val alParsed = MoonGetterParsers.parseVkAlVideoJson(alJson, emptyMap())
        assertEquals("Sample VK", alParsed.title)
        assertEquals("https://cdn.vk.com/poster.jpg", alParsed.thumbnailUrl)
        assertEquals(listOf("1080p", "720p", "HLS", "DASH"), alParsed.sources.map { it.qualityLabel })
        assertEquals("https://cdn.vk.com/1080.mp4?a=1&b=2", alParsed.sources.first().url)
        assertTrue(alParsed.sources[2].isHls)
        assertTrue(alParsed.sources[3].isDash)
        assertEquals(1, alParsed.subtitles.size)

        val loginErr = MoonGetterParsers.parseVkAlVideoJson("""{"payload":["3",[]]}""", emptyMap())
        assertTrue(loginErr.loginRequired)
        val removedErr = MoonGetterParsers.parseVkAlVideoJson("""{"payload":["8",["\"Video deleted\""]]}""", emptyMap())
        assertEquals("Video deleted", removedErr.errorMessage)

        val embedToken = MoonGetterParsers.extractVkGuestAccessToken("""<script>var cfg={"access_token":"anonym.eyJhbGciOiJub25lIn0.test"};</script>""")
        assertEquals("anonym.eyJhbGciOiJub25lIn0.test", embedToken)
        val embedApiJson = """{"response":{"video":{"title":"Embed Title","image":[{"width":320,"url":"https:\/\/i.vk.com\/small.jpg"},{"width":1280,"url":"https:\/\/i.vk.com\/big.jpg"}],"files":{"mp4_720":"https:\/\/cdn.vk.com\/e720.mp4","mp4_1080":"https:\/\/cdn.vk.com\/e1080.mp4","hls":"https:\/\/cdn.vk.com\/ehls.m3u8"}}}}"""
        val embedParsed = MoonGetterParsers.parseVkEmbedApiJson(embedApiJson, emptyMap())
        assertEquals("Embed Title", embedParsed.title)
        assertEquals("https://i.vk.com/big.jpg", embedParsed.thumbnailUrl)
        assertEquals(listOf("1080p", "720p", "HLS"), embedParsed.sources.map { it.qualityLabel })

        val apiErr = MoonGetterParsers.parseVkEmbedApiJson("""{"error":{"error_msg":"Access denied"}}""", emptyMap())
        assertEquals("VK Video: Access denied", apiErr.errorMessage)
        assertTrue(MoonGetterParsers.isVkChallengeResponse("ok", "https://vk.com/challenge.html?hash429=abc"))

        // End-to-end resolver check: hashed embed calls video_ext.php -> api.vk.com/method/video.getEmbed
        val mp4Magic = byteArrayOf(0, 0, 0, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val reqUrl = chain.request().url.toString()
                when {
                    reqUrl.startsWith("https://vk.com/video_ext.php") -> Response.Builder()
                        .request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body("""<html><script>{"access_token":"tok123"}</script></html>""".toResponseBody("text/html".toMediaType()))
                        .build()
                    reqUrl.startsWith("https://api.vk.com/method/video.getEmbed") -> Response.Builder()
                        .request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body("""{"response":{"video":{"title":"Hashed VK","files":{"mp4_1080":"https://vkvd1.okcdn.ru/v1080.mp4"}}}}""".toResponseBody("application/json".toMediaType()))
                        .build()
                    reqUrl == "https://vkvd1.okcdn.ru/v1080.mp4" -> Response.Builder()
                        .request(chain.request()).protocol(Protocol.HTTP_1_1).code(206).message("Partial Content")
                        .header("Content-Type", "video/mp4")
                        .body(mp4Magic.toResponseBody("video/mp4".toMediaType()))
                        .build()
                    else -> Response.Builder()
                        .request(chain.request()).protocol(Protocol.HTTP_1_1).code(404).message("Not Found")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                }
            }
            .build()
        val resolved = NetworkStreamHostResolver(mockClient).resolve("https://vk.com/video_ext.php?oid=-12345&id=67890&hash=abc123")
        assertTrue(resolved.isResolved)
        assertEquals("Hashed VK", resolved.title)
        assertEquals("https://vkvd1.okcdn.ru/v1080.mp4", resolved.sources.single().url)
        assertTrue(resolved.sources.single().isMediaVerified)
    }

    @Test
    fun malformedUrlWithInvalidPortIsBlockedWithoutCrashing() = runBlocking {
        val badInputs = listOf(
            "https://example.com:\nARCH-698F91C8",
            "token:\nARCH-698F91C8",
            "http://example.com:99999/video.mp4",
            "https://example.com:abc/stream.m3u8",
        )
        val failClient = OkHttpClient.Builder()
            .addInterceptor { error("Should not execute HTTP request for invalid URL") }
            .build()
        val resolver = NetworkStreamHostResolver(failClient)

        for (bad in badInputs) {
            val check = StreamSecurityGuard.inspectRequestUrl(bad, blockPrivateNetwork = false)
            assertTrue("Expected blocked for $bad", check.isBlocked)
            val result = resolver.resolve(bad)
            assertTrue("Expected unresolved result for $bad", !result.isResolved)
            assertTrue("Expected diagnostic message for $bad", !result.diagnosticMessage.isNullOrBlank())
        }
    }
}
