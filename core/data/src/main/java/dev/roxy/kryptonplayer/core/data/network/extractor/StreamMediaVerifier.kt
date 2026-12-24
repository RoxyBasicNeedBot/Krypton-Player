package dev.roxy.kryptonplayer.core.data.network.extractor

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream

sealed interface MagicHeaderVerdict {
    data class VerifiedMedia(val format: String) : MagicHeaderVerdict
    data class Blocked(val reason: String) : MagicHeaderVerdict
    data object Indeterminate : MagicHeaderVerdict
}

data class ManifestValidationResult(
    val isSafe: Boolean,
    val reason: String? = null,
)

/**
 * Inspects initial media bytes & HLS/DASH playlists before handing any URL to `libmpv`,
 * ensuring disguised APKs (`PK`), Windows EXEs (`MZ`), ELF/WASM binaries, HTML ad pages,
 * or `.m3u8` playlists pointing to private/tracker/malware URIs are blocked.
 */
object StreamMediaVerifier {

    private const val MAX_PLAYLIST_BYTES = 512 * 1024
    private const val MAX_BINARY_PROBE_BYTES = 512
    private val M3U8_URI_ATTR_REGEX = Regex("""URI=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    /**
     * Performs a tiny ranged HTTP probe (`Range: bytes=0-511`, or up to 512 KB if HLS/DASH manifest)
     * using the exact resolved headers (`Referer`, `User-Agent`, `Cookie`) and verifies the payload
     * is genuine video/audio/playlist data rather than an HTML page, APK, or executable.
     */
    fun verifyPlayableSource(
        source: ResolvedStreamSource,
        client: OkHttpClient,
        allowPrivateNetwork: Boolean,
    ): MagicHeaderVerdict {
        val urlGate = StreamSecurityGuard.inspectRequestUrl(source.url, blockPrivateNetwork = !allowPrivateNetwork)
        if (urlGate.isBlocked) {
            return MagicHeaderVerdict.Blocked(urlGate.reason ?: "Blocked unsafe stream URL")
        }

        val parsedUrl = source.url.toHttpUrlOrNull()
            ?: return MagicHeaderVerdict.Blocked("Invalid stream URL")
        val reqBuilder = Request.Builder().url(parsedUrl).get()
        source.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (!source.isHls && !source.isDash) {
            reqBuilder.header("Range", "bytes=0-511")
        }

        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                val finalGate = StreamSecurityGuard.inspectRequestUrl(finalUrl, blockPrivateNetwork = !allowPrivateNetwork)
                if (finalGate.isBlocked) {
                    return@use MagicHeaderVerdict.Blocked(finalGate.reason ?: "Blocked unsafe redirect")
                }

                val ct = resp.header("Content-Type")?.lowercase().orEmpty()
                val cd = resp.header("Content-Disposition")
                if (StreamSecurityGuard.isDangerousPayloadResponse(ct, cd, finalUrl)) {
                    return@use MagicHeaderVerdict.Blocked("Blocked executable/APK file response")
                }

                if (!resp.isSuccessful && resp.code != 206) {
                    return@use MagicHeaderVerdict.Indeterminate
                }

                val looksLikeManifest = source.isHls || source.isDash ||
                    "mpegurl" in ct || "dash+xml" in ct ||
                    ".m3u8" in finalUrl.lowercase() || ".mpd" in finalUrl.lowercase()

                val cap = if (looksLikeManifest) MAX_PLAYLIST_BYTES else MAX_BINARY_PROBE_BYTES
                val prefix = readPrefixBytes(resp.body, cap)

                val byteVerdict = inspectMagicHeader(
                    prefix = prefix,
                    contentType = ct,
                    url = finalUrl,
                    allowPrivateNetwork = allowPrivateNetwork,
                )
                if (byteVerdict is MagicHeaderVerdict.Blocked) {
                    return@use byteVerdict
                }
                if (byteVerdict is MagicHeaderVerdict.VerifiedMedia) {
                    return@use byteVerdict
                }

                // If Content-Type explicitly promises video/audio & bytes aren't HTML/APK/EXE/WASM, allow
                if (ct.startsWith("video/") || ct.startsWith("audio/")) {
                    MagicHeaderVerdict.VerifiedMedia(ct)
                } else if ("text/html" in ct || "application/json" in ct || "text/plain" in ct) {
                    MagicHeaderVerdict.Blocked("Server returned non-video response ($ct)")
                } else {
                    MagicHeaderVerdict.Indeterminate
                }
            }
        }.getOrDefault(MagicHeaderVerdict.Indeterminate)
    }

    /**
     * Pure byte-signature & manifest inspection testable without network.
     */
    fun inspectMagicHeader(
        prefix: ByteArray,
        contentType: String?,
        url: String,
        allowPrivateNetwork: Boolean = false,
    ): MagicHeaderVerdict {
        if (prefix.isEmpty()) return MagicHeaderVerdict.Indeterminate

        // 1. Reject disguised archives / APKs / EXEs / ELF / WASM / PDFs at byte 0
        if (prefix.size >= 4 && prefix[0] == 0x50.toByte() && prefix[1] == 0x4B.toByte() &&
            prefix[2] == 0x03.toByte() && prefix[3] == 0x04.toByte()
        ) {
            return MagicHeaderVerdict.Blocked("Blocked APK/ZIP binary disguised as video stream")
        }
        if (prefix.size >= 2 && prefix[0] == 0x4D.toByte() && prefix[1] == 0x5A.toByte()) {
            return MagicHeaderVerdict.Blocked("Blocked Windows executable (MZ) payload")
        }
        if (prefix.size >= 4 && prefix[0] == 0x7F.toByte() && prefix[1] == 'E'.code.toByte() &&
            prefix[2] == 'L'.code.toByte() && prefix[3] == 'F'.code.toByte()
        ) {
            return MagicHeaderVerdict.Blocked("Blocked ELF binary payload")
        }
        if (prefix.size >= 4 && prefix[0] == 0x00.toByte() && prefix[1] == 'a'.code.toByte() &&
            prefix[2] == 's'.code.toByte() && prefix[3] == 'm'.code.toByte()
        ) {
            return MagicHeaderVerdict.Blocked("Blocked WebAssembly binary payload")
        }

        // 2. Inspect text prefixes (HTML traps vs valid HLS #EXTM3U / DASH <MPD>)
        val textPreview = String(prefix, Charsets.UTF_8)
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        val lowerText = textPreview.take(128).lowercase()

        if (lowerText.startsWith("<!doctype html") ||
            lowerText.startsWith("<html") ||
            lowerText.startsWith("<script") ||
            lowerText.startsWith("<head") ||
            lowerText.startsWith("<body")
        ) {
            return MagicHeaderVerdict.Blocked("Stream URL returned HTML web page instead of video")
        }
        if (lowerText.startsWith("%pdf-")) {
            return MagicHeaderVerdict.Blocked("Stream URL returned PDF document instead of video")
        }
        if (lowerText.startsWith("{") && ("\"error\"" in lowerText || "\"message\"" in lowerText)) {
            return MagicHeaderVerdict.Blocked("Stream URL returned JSON error payload instead of video")
        }

        if (textPreview.startsWith("#EXTM3U")) {
            val manifestCheck = validateM3u8Manifest(textPreview, url, allowPrivateNetwork)
            return if (manifestCheck.isSafe) {
                MagicHeaderVerdict.VerifiedMedia("HLS Playlist (#EXTM3U)")
            } else {
                MagicHeaderVerdict.Blocked(manifestCheck.reason ?: "Blocked unsafe URL inside HLS playlist")
            }
        }

        if ((textPreview.startsWith("<?xml") || textPreview.startsWith("<MPD")) && "<MPD" in textPreview) {
            val mpdCheck = validateDashManifest(textPreview, url, allowPrivateNetwork)
            return if (mpdCheck.isSafe) {
                MagicHeaderVerdict.VerifiedMedia("MPEG-DASH MPD")
            } else {
                MagicHeaderVerdict.Blocked(mpdCheck.reason ?: "Blocked unsafe URL inside DASH MPD")
            }
        }

        // 3. Binary container magic signatures
        // MP4 / MOV / M4V / 3GP ISOBMFF (`....ftyp`, `....moov`, `....mdat`, `....free`, `....wide`)
        if (prefix.size >= 8) {
            val box = String(prefix, 4, 4, Charsets.US_ASCII)
            if (box == "ftyp" || box == "moov" || box == "mdat" || box == "free" || box == "wide") {
                return MagicHeaderVerdict.VerifiedMedia("MP4 / ISOBMFF ($box)")
            }
        }

        // Matroska (.mkv) / WebM (.webm) EBML header: 1A 45 DF A3
        if (prefix.size >= 4 && prefix[0] == 0x1A.toByte() && prefix[1] == 0x45.toByte() &&
            prefix[2] == 0xDF.toByte() && prefix[3] == 0xA3.toByte()
        ) {
            return MagicHeaderVerdict.VerifiedMedia("Matroska / WebM")
        }

        // FLV header: F L V 01
        if (prefix.size >= 4 && prefix[0] == 'F'.code.toByte() && prefix[1] == 'L'.code.toByte() &&
            prefix[2] == 'V'.code.toByte() && prefix[3] == 0x01.toByte()
        ) {
            return MagicHeaderVerdict.VerifiedMedia("FLV")
        }

        // RIFF / AVI / WAV
        if (prefix.size >= 4 && prefix[0] == 'R'.code.toByte() && prefix[1] == 'I'.code.toByte() &&
            prefix[2] == 'F'.code.toByte() && prefix[3] == 'F'.code.toByte()
        ) {
            return MagicHeaderVerdict.VerifiedMedia("AVI / RIFF")
        }

        // Ogg
        if (prefix.size >= 4 && prefix[0] == 'O'.code.toByte() && prefix[1] == 'g'.code.toByte() &&
            prefix[2] == 'g'.code.toByte() && prefix[3] == 'S'.code.toByte()
        ) {
            return MagicHeaderVerdict.VerifiedMedia("OGG")
        }

        // MPEG-TS (sync byte 0x47 at 0 and 188 when long enough)
        if (prefix[0] == 0x47.toByte() && (prefix.size < 189 || prefix[188] == 0x47.toByte())) {
            return MagicHeaderVerdict.VerifiedMedia("MPEG-TS")
        }

        // Explicitly reject unknown non-binary if Content-Type claims HTML/JSON
        val ct = contentType?.lowercase().orEmpty()
        if ("text/html" in ct || "application/javascript" in ct || "text/javascript" in ct) {
            return MagicHeaderVerdict.Blocked("Blocked non-media response ($ct)")
        }

        return MagicHeaderVerdict.Indeterminate
    }

    /**
     * Audits every URI inside an HLS `.m3u8` manifest (`#EXT-X-KEY`, `#EXT-X-MAP`, `#EXT-X-MEDIA`,
     * and variant/segment lines) so no playlist can sneak SSRF (`127.0.0.1`), `.apk`, or tracker calls.
     */
    fun validateM3u8Manifest(
        manifestText: String,
        playlistUrl: String,
        allowPrivateNetwork: Boolean = false,
    ): ManifestValidationResult {
        val lines = manifestText.lineSequence()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("#")) {
                M3U8_URI_ATTR_REGEX.findAll(line).forEach { match ->
                    val resolved = HostStreamParsers.resolveRelativeOrProtocolUrl(playlistUrl, match.groupValues[1])
                    val threat = StreamSecurityGuard.inspectRequestUrl(resolved, blockPrivateNetwork = !allowPrivateNetwork)
                    if (threat.isBlocked) {
                        return ManifestValidationResult(
                            isSafe = false,
                            reason = "Blocked unsafe tag URI in HLS playlist: ${threat.reason}",
                        )
                    }
                }
                continue
            }

            val resolvedUri = HostStreamParsers.resolveRelativeOrProtocolUrl(playlistUrl, line)
            val threat = StreamSecurityGuard.inspectRequestUrl(resolvedUri, blockPrivateNetwork = !allowPrivateNetwork)
            if (threat.isBlocked) {
                return ManifestValidationResult(
                    isSafe = false,
                    reason = "Blocked unsafe segment/variant in HLS playlist: ${threat.reason}",
                )
            }
        }
        return ManifestValidationResult(isSafe = true)
    }

    private fun validateDashManifest(
        manifestText: String,
        mpdUrl: String,
        allowPrivateNetwork: Boolean,
    ): ManifestValidationResult {
        Regex("""<BaseURL[^>]*>([^<]+)</BaseURL>""", RegexOption.IGNORE_CASE).findAll(manifestText).forEach { match ->
            val resolved = HostStreamParsers.resolveRelativeOrProtocolUrl(mpdUrl, match.groupValues[1].trim())
            val threat = StreamSecurityGuard.inspectRequestUrl(resolved, blockPrivateNetwork = !allowPrivateNetwork)
            if (threat.isBlocked) {
                return ManifestValidationResult(
                    isSafe = false,
                    reason = "Blocked unsafe BaseURL in DASH MPD: ${threat.reason}",
                )
            }
        }
        return ManifestValidationResult(isSafe = true)
    }

    private fun readPrefixBytes(body: okhttp3.ResponseBody?, maxBytes: Int): ByteArray {
        if (body == null) return ByteArray(0)
        return runCatching {
            body.byteStream().use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(minOf(8192, maxBytes))
                var total = 0
                while (total < maxBytes) {
                    val n = input.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toByteArray()
            }
        }.getOrDefault(ByteArray(0))
    }
}
