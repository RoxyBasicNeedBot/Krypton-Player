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
}
