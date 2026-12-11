package dev.roxy.kryptonplayer.core.data.archive

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Result of scanning a ZIP/CBZ archive stream without writing entries to disk.
 */
data class ZipScanVerdict(
    val ok: Boolean,
    val safeCount: Int,
    val blockedCount: Int,
    val blockedSamples: List<String>,
    val totalDeclaredBytes: Long,
    val error: String? = null,
)

/**
 * Result of scanning a generic downloaded or picked payload header.
 */
data class PayloadScanVerdict(
    val isSafe: Boolean,
    val detectedKind: String,
    val reason: String? = null,
)

/**
 * Central malware, path-traversal, zip-bomb, image-header, and SSRF validation rules.
 * Pure Kotlin/Java helpers with zero disk writes or Android Context dependencies so they can run
 * safely inside both the main app process and the isolated `:torrent_sandbox` process.
 */
object SafeArchiveRules {

    const val HEADER_INSPECT_BYTES = 512
    const val PAYLOAD_INSPECT_BYTES = 64 * 1024
    const val MAX_ZIP_ENTRIES = 10_000
    const val MAX_TOTAL_BYTES: Long = 16L * 1024L * 1024L * 1024L
    const val MAX_ENTRY_BYTES: Long = 4L * 1024L * 1024L * 1024L
    const val ZIP_BOMB_RATIO_TRIGGER_BYTES: Long = 100L * 1024L * 1024L
    const val ZIP_BOMB_ENTRY_MIN_BYTES: Long = 1_048_576L
    const val MAX_COMPRESSION_RATIO: Double = 100.0
    const val STORAGE_RESERVE_BYTES: Long = 100L * 1024L * 1024L
    private const val MAX_BLOCKED_SAMPLES = 25

    val DANGEROUS_EXTENSIONS: Set<String> = setOf(
        "exe", "msi", "bat", "cmd", "com", "scr", "pif", "vbs", "vbe",
        "js", "jse", "wsf", "wsh", "ps1", "psm1", "reg", "apk", "xap",
        "dex", "odex", "vdex", "elf", "so", "dll", "sys", "drv", "lnk",
        "jar", "sh", "bin", "dmg", "pkg", "deb", "rpm", "appimage",
        "svg", "html", "htm", "mht", "mhtml",
    )

    // Intermediate segments excluded only for domain/word collisions like "RARBG.com.mp4".
    private val INTERMEDIATE_EXECUTABLE_TOKENS: Set<String> =
        DANGEROUS_EXTENSIONS - setOf("com", "so", "bin", "sh", "reg", "jar", "html", "htm")

    private val ISO_BMFF_IMAGE_BRANDS: Set<String> = setOf(
        "avif", "avis", "heic", "heix", "mif1", "msf1",
    )

    fun isMetadataJunkPath(entryPath: String): Boolean {
        val normalized = entryPath.replace('\\', '/')
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return true
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return true
        val leafName = segments.last()
        return leafName.startsWith("._") ||
            leafName.equals(".DS_Store", ignoreCase = true) ||
            leafName.equals("Thumbs.db", ignoreCase = true) ||
            leafName.equals("desktop.ini", ignoreCase = true)
    }

    fun isSuspiciousEntryPath(entryPath: String): Boolean {
        if (entryPath.isBlank()) return true
        if (entryPath.indexOf('\u0000') >= 0) return true
        for (ch in entryPath) {
            if (ch < ' ' || ch == '\u007F' || isBidiOverrideChar(ch)) {
                return true
            }
        }

        val normalized = entryPath.replace('\\', '/')
        if (normalized.startsWith("/") || hasWindowsDrivePrefix(normalized)) {
            return true
        }

        val segments = normalized.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return true
        if (segments.any { it == ".." }) return true

        // Directories only require path traversal / control-character checks.
        if (normalized.endsWith("/")) return false

        val cleanedLeaf = segments.last().trimEnd(' ', '.')
        if (cleanedLeaf.isEmpty()) return true

        val dotTokens = cleanedLeaf.split('.').map { it.lowercase(Locale.ROOT) }
        if (dotTokens.size < 2) return false

        val finalExt = dotTokens.last()
        if (finalExt in DANGEROUS_EXTENSIONS) {
            return true
        }

        if (dotTokens.size >= 3) {
            for (i in 1 until dotTokens.lastIndex) {
                if (dotTokens[i] in INTERMEDIATE_EXECUTABLE_TOKENS) {
                    return true
                }
            }
        }
        return false
    }

    fun detectDangerousMagic(header: ByteArray): String? {
        if (header.isEmpty()) return null
        val len = minOf(header.size, HEADER_INSPECT_BYTES)
        fun byteAt(index: Int): Int = header[index].toInt() and 0xFF

        if (len >= 2 && byteAt(0) == 0x4D && byteAt(1) == 0x5A) {
            return "Windows PE executable payload blocked"
        }
        if (len >= 4 && byteAt(0) == 0x7F && byteAt(1) == 0x45 && byteAt(2) == 0x4C && byteAt(3) == 0x46) {
            return "Native ELF binary payload blocked"
        }
        if (len >= 4 && byteAt(0) == 0x64 && byteAt(1) == 0x65 && (byteAt(2) == 0x78 || byteAt(2) == 0x79) && byteAt(3) == 0x0A) {
            return "Executable Dalvik DEX payload blocked"
        }
        if (len >= 4) {
            val magic = (byteAt(0) shl 24) or (byteAt(1) shl 16) or (byteAt(2) shl 8) or byteAt(3)
            if (magic == 0xCAFEBABE.toInt() ||
                magic == 0xFEEDFACE.toInt() ||
                magic == 0xFEEDFACF.toInt() ||
                magic == 0xCEFAEDFE.toInt() ||
                magic == 0xCFFAEDFE.toInt()
            ) {
                return "Binary executable blocked"
            }
        }
        if (len >= 2 && byteAt(0) == 0x23 && byteAt(1) == 0x21) {
            return "Executable script blocked"
        }

        val startOffset = if (len >= 3 && byteAt(0) == 0xEF && byteAt(1) == 0xBB && byteAt(2) == 0xBF) 3 else 0
        if (len > startOffset) {
            val prefix = String(header, startOffset, len - startOffset, Charsets.UTF_8)
                .trimStart()
                .lowercase(Locale.ROOT)
            if (prefix.startsWith("<!doctype html") ||
                prefix.startsWith("<html") ||
                prefix.startsWith("<script")
            ) {
                return "Active HTML/Script payload blocked"
            }
        }
        return null
    }

    fun isZipMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        return b0 == 0x50 && b1 == 0x4B && (
            (b2 == 0x03 && b3 == 0x04) ||
                (b2 == 0x05 && b3 == 0x06) ||
                (b2 == 0x07 && b3 == 0x08)
            )
    }

    fun isTorrentMagic(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
        return bytes[0] == 'd'.code.toByte() && (bytes[1].toInt() and 0xFF) in '0'.code..'9'.code
    }

    fun isValidImageHeader(bytes: ByteArray): Boolean = sniffImageMimeType(bytes) != null

    fun sniffImageMimeType(bytes: ByteArray): String? {
        if (bytes.size < 2) return null
        fun byteAt(index: Int): Int = bytes[index].toInt() and 0xFF

        if (bytes.size >= 3 && byteAt(0) == 0xFF && byteAt(1) == 0xD8 && byteAt(2) == 0xFF) {
            return "image/jpeg"
        }
        if (bytes.size >= 4 && byteAt(0) == 0x89 && byteAt(1) == 0x50 && byteAt(2) == 0x4E && byteAt(3) == 0x47) {
            if (bytes.size < 8 || (byteAt(4) == 0x0D && byteAt(5) == 0x0A && byteAt(6) == 0x1A && byteAt(7) == 0x0A)) {
                return "image/png"
            }
        }
        if (bytes.size >= 4 && byteAt(0) == 'G'.code && byteAt(1) == 'I'.code && byteAt(2) == 'F'.code && byteAt(3) == '8'.code) {
            if (bytes.size < 6 || ((byteAt(4) == '7'.code || byteAt(4) == '9'.code) && byteAt(5) == 'a'.code)) {
                return "image/gif"
            }
        }
        if (bytes.size >= 12 && asciiEquals(bytes, 0, "RIFF") && asciiEquals(bytes, 8, "WEBP")) {
            return "image/webp"
        }
        if (byteAt(0) == 'B'.code && byteAt(1) == 'M'.code) {
            return "image/bmp"
        }
        if (bytes.size >= 4 && (
                (byteAt(0) == 0x49 && byteAt(1) == 0x49 && byteAt(2) == 0x2A && byteAt(3) == 0x00) ||
                    (byteAt(0) == 0x4D && byteAt(1) == 0x4D && byteAt(2) == 0x00 && byteAt(3) == 0x2A)
                )
        ) {
            return "image/tiff"
        }
        if (bytes.size >= 12 && asciiEquals(bytes, 4, "ftyp")) {
            val majorBrand = String(bytes, 8, 4, Charsets.US_ASCII).lowercase(Locale.ROOT)
            if (majorBrand in ISO_BMFF_IMAGE_BRANDS) {
                return if (majorBrand.startsWith("avif") || majorBrand == "avis") "image/avif" else "image/heic"
            }
            var offset = 16
            val scanLimit = minOf(bytes.size, 64)
            while (offset + 4 <= scanLimit) {
                val compatBrand = String(bytes, offset, 4, Charsets.US_ASCII).lowercase(Locale.ROOT)
                if (compatBrand in ISO_BMFF_IMAGE_BRANDS) {
                    return if (compatBrand.startsWith("avif") || compatBrand == "avis") "image/avif" else "image/heic"
                }
                offset += 4
            }
        }
        return null
    }

    /**
     * Validates that [rawUrl] is a public `http`/`https` URL without credentials, private IP literals,
     * local hostnames, or DNS resolution to loopback/site-local/link-local/multicast/ULA addresses.
     * Note: Performs DNS resolution; invoke on a background/IO thread.
     */
    fun isSafePublicHttpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false

        val httpUrl = trimmed.toHttpUrlOrNull() ?: return false
        if (!httpUrl.scheme.equals("http", ignoreCase = true) &&
            !httpUrl.scheme.equals("https", ignoreCase = true)
        ) {
            return false
        }
        if (httpUrl.username.isNotEmpty() || httpUrl.password.isNotEmpty()) return false

        val parsedUri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (parsedUri.rawUserInfo != null || parsedUri.userInfo != null) return false

        val host = httpUrl.host.trim().trimEnd('.').lowercase(Locale.US)
        if (host.isEmpty() || isForbiddenLiteralHost(host)) return false

        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (_: Exception) {
            return false
        }
        if (addresses.isEmpty()) return false

        return addresses.none(::isBlockedInetAddress)
    }

    /**
     * Inspects a ZIP/CBZ stream without touching the filesystem, checking entry count, paths,
     * first 512 header bytes of each entry, declared sizes, and compression ratio bombs.
     */
    fun inspectZipStream(inputStream: InputStream): ZipScanVerdict {
        val blockedSamples = mutableListOf<String>()
        var entryCount = 0
        var safeCount = 0
        var blockedCount = 0
        var totalDeclaredBytes = 0L
        val headerBuffer = ByteArray(HEADER_INSPECT_BYTES)
        val drainBuffer = ByteArray(8 * 1024)

        return try {
            ZipInputStream(BufferedInputStream(inputStream, 64 * 1024)).use { zipIn ->
                while (true) {
                    val entry = zipIn.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        return ZipScanVerdict(
                            ok = false,
                            safeCount = safeCount,
                            blockedCount = blockedCount,
                            blockedSamples = blockedSamples,
                            totalDeclaredBytes = totalDeclaredBytes,
                            error = "Archive exceeds maximum entry count ($MAX_ZIP_ENTRIES)",
                        )
                    }

                    val entryName = entry.name.orEmpty()
                    if (isMetadataJunkPath(entryName)) {
                        zipIn.closeEntry()
                        continue
                    }

                    if (isSuspiciousEntryPath(entryName)) {
                        blockedCount++
                        if (blockedSamples.size < MAX_BLOCKED_SAMPLES) {
                            blockedSamples.add("$entryName (blocked path or extension)")
                        }
                        zipIn.closeEntry()
                        continue
                    }

                    if (entry.isDirectory) {
                        zipIn.closeEntry()
                        continue
                    }

                    val declaredSize = entry.size
                    if (declaredSize > MAX_ENTRY_BYTES) {
                        return ZipScanVerdict(
                            ok = false,
                            safeCount = safeCount,
                            blockedCount = blockedCount,
                            blockedSamples = blockedSamples,
                            totalDeclaredBytes = totalDeclaredBytes,
                            error = "Zip entry exceeds maximum size (4 GiB): $entryName",
                        )
                    }
                    if (declaredSize > 0L) {
                        if (declaredSize > MAX_TOTAL_BYTES - totalDeclaredBytes) {
                            return ZipScanVerdict(
                                ok = false,
                                safeCount = safeCount,
                                blockedCount = blockedCount,
                                blockedSamples = blockedSamples,
                                totalDeclaredBytes = totalDeclaredBytes,
                                error = "Archive exceeds maximum decompressed size ($MAX_TOTAL_BYTES bytes)",
                            )
                        }
                        val nextTotal = totalDeclaredBytes + declaredSize
                        if (isZipBombRatio(nextTotal, declaredSize, entry.compressedSize)) {
                            return ZipScanVerdict(
                                ok = false,
                                safeCount = safeCount,
                                blockedCount = blockedCount,
                                blockedSamples = blockedSamples,
                                totalDeclaredBytes = nextTotal,
                                error = "Zip-bomb compression ratio detected",
                            )
                        }
                    }

                    var headerRead = 0
                    while (headerRead < HEADER_INSPECT_BYTES) {
                        val read = zipIn.read(headerBuffer, headerRead, HEADER_INSPECT_BYTES - headerRead)
                        if (read <= 0) break
                        headerRead += read
                    }

                    val headerSlice = if (headerRead == HEADER_INSPECT_BYTES) {
                        headerBuffer
                    } else {
                        headerBuffer.copyOf(headerRead)
                    }
                    val dangerousReason = detectDangerousMagic(headerSlice)
                    if (dangerousReason != null) {
                        blockedCount++
                        if (blockedSamples.size < MAX_BLOCKED_SAMPLES) {
                            blockedSamples.add("$entryName ($dangerousReason)")
                        }
                    } else {
                        safeCount++
                    }

                    var streamedEntryBytes = headerRead.toLong()
                    if (declaredSize < 0L) {
                        while (true) {
                            val skipped = zipIn.read(drainBuffer)
                            if (skipped < 0) break
                            if (skipped == 0) continue
                            streamedEntryBytes += skipped
                            if (streamedEntryBytes > MAX_ENTRY_BYTES) {
                                return ZipScanVerdict(
                                    ok = false,
                                    safeCount = safeCount,
                                    blockedCount = blockedCount,
                                    blockedSamples = blockedSamples,
                                    totalDeclaredBytes = totalDeclaredBytes,
                                    error = "Zip entry exceeds maximum size (4 GiB): $entryName",
                                )
                            }
                            if (streamedEntryBytes > MAX_TOTAL_BYTES - totalDeclaredBytes) {
                                return ZipScanVerdict(
                                    ok = false,
                                    safeCount = safeCount,
                                    blockedCount = blockedCount,
                                    blockedSamples = blockedSamples,
                                    totalDeclaredBytes = totalDeclaredBytes,
                                    error = "Archive exceeds maximum decompressed size ($MAX_TOTAL_BYTES bytes)",
                                )
                            }
                        }
                    }

                    zipIn.closeEntry()

                    val finalEntrySize = entry.size.takeIf { it > 0L } ?: streamedEntryBytes
                    if (finalEntrySize > MAX_ENTRY_BYTES || finalEntrySize > MAX_TOTAL_BYTES - totalDeclaredBytes) {
                        return ZipScanVerdict(
                            ok = false,
                            safeCount = safeCount,
                            blockedCount = blockedCount,
                            blockedSamples = blockedSamples,
                            totalDeclaredBytes = totalDeclaredBytes,
                            error = "Archive exceeds maximum decompressed size limit",
                        )
                    }
                    totalDeclaredBytes += finalEntrySize
                    if (isZipBombRatio(totalDeclaredBytes, finalEntrySize, entry.compressedSize)) {
                        return ZipScanVerdict(
                            ok = false,
                            safeCount = safeCount,
                            blockedCount = blockedCount,
                            blockedSamples = blockedSamples,
                            totalDeclaredBytes = totalDeclaredBytes,
                            error = "Zip-bomb compression ratio detected",
                        )
                    }
                }
            }

            if (entryCount == 0) {
                ZipScanVerdict(
                    ok = false,
                    safeCount = 0,
                    blockedCount = blockedCount,
                    blockedSamples = blockedSamples,
                    totalDeclaredBytes = 0L,
                    error = "Archive contains no readable entries",
                )
            } else {
                ZipScanVerdict(
                    ok = true,
                    safeCount = safeCount,
                    blockedCount = blockedCount,
                    blockedSamples = blockedSamples,
                    totalDeclaredBytes = totalDeclaredBytes,
                    error = null,
                )
            }
        } catch (t: Throwable) {
            ZipScanVerdict(
                ok = false,
                safeCount = safeCount,
                blockedCount = blockedCount,
                blockedSamples = blockedSamples,
                totalDeclaredBytes = totalDeclaredBytes,
                error = t.message ?: "Failed to inspect archive stream",
            )
        }
    }

    /**
     * Reads up to 64 KiB from [inputStream] and classifies payload safety and format.
     */
    fun inspectPayloadStream(inputStream: InputStream): PayloadScanVerdict {
        return try {
            val buffer = ByteArray(PAYLOAD_INSPECT_BYTES)
            var totalRead = 0
            while (totalRead < buffer.size) {
                val read = inputStream.read(buffer, totalRead, buffer.size - totalRead)
                if (read <= 0) break
                totalRead += read
            }
            if (totalRead <= 0) {
                return PayloadScanVerdict(
                    isSafe = false,
                    detectedKind = "EMPTY",
                    reason = "Payload file is empty",
                )
            }

            val head = if (totalRead == buffer.size) buffer else buffer.copyOf(totalRead)
            val danger = detectDangerousMagic(head)
            if (danger != null) {
                return PayloadScanVerdict(
                    isSafe = false,
                    detectedKind = classifyDangerousKind(head, danger),
                    reason = danger,
                )
            }

            val kind = when {
                isZipMagic(head) -> "ZIP"
                isTorrentMagic(head) -> "TORRENT"
                isValidImageHeader(head) -> "IMAGE"
                else -> "OTHER"
            }
            PayloadScanVerdict(
                isSafe = true,
                detectedKind = kind,
                reason = null,
            )
        } catch (t: Throwable) {
            PayloadScanVerdict(
                isSafe = false,
                detectedKind = "ERROR",
                reason = t.message ?: "Failed to inspect payload",
            )
        }
    }

    fun isZipBombRatio(totalWrittenBytes: Long, entryBytes: Long, compressedBytes: Long): Boolean {
        return totalWrittenBytes > ZIP_BOMB_RATIO_TRIGGER_BYTES &&
            compressedBytes > 0L &&
            entryBytes > ZIP_BOMB_ENTRY_MIN_BYTES &&
            (entryBytes.toDouble() / compressedBytes.toDouble()) > MAX_COMPRESSION_RATIO
    }

    private fun classifyDangerousKind(head: ByteArray, reason: String): String = when {
        reason.contains("DEX", ignoreCase = true) -> "DEX"
        reason.contains("ELF", ignoreCase = true) -> "ELF"
        reason.contains("PE", ignoreCase = true) -> "MZ"
        reason.contains("HTML", ignoreCase = true) -> "HTML"
        head.size >= 2 && head[0] == '#'.code.toByte() && head[1] == '!'.code.toByte() -> "SCRIPT"
        else -> "EXECUTABLE"
    }

    private fun isBidiOverrideChar(ch: Char): Boolean =
        ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069'

    private fun hasWindowsDrivePrefix(path: String): Boolean =
        path.length >= 2 && path[0].isLetter() && path[1] == ':'

    private fun asciiEquals(bytes: ByteArray, offset: Int, expected: String): Boolean {
        if (offset + expected.length > bytes.size) return false
        for (i in expected.indices) {
            if ((bytes[offset + i].toInt() and 0xFF) != expected[i].code) return false
        }
        return true
    }

    private fun isForbiddenLiteralHost(host: String): Boolean {
        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host.endsWith(".arpa") ||
            host == "0.0.0.0" ||
            host == "::1" ||
            host == "[::1]" ||
            host == "::"
        ) {
            return true
        }
        if (host.startsWith("127.") ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            host.startsWith("169.254.") ||
            host.startsWith("0.")
        ) {
            return true
        }
        if (host.startsWith("172.")) {
            val secondOctet = host.substringAfter('.').substringBefore('.').toIntOrNull()
            if (secondOctet != null && secondOctet in 16..31) return true
        }
        return false
    }

    private fun isBlockedInetAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        return when (address) {
            is Inet4Address -> isBlockedIpv4Bytes(address.address, 0)
            is Inet6Address -> {
                val raw = address.address
                if (raw.size != 16) return true
                val first = raw[0].toInt() and 0xFF
                val second = raw[1].toInt() and 0xFF
                // Unique Local Addresses (fc00::/7) and Link-Local (fe80::/10)
                if ((first and 0xFE) == 0xFC) return true
                if (first == 0xFE && (second and 0xC0) == 0x80) return true
                // IPv4-mapped IPv6 (::ffff:a.b.c.d)
                val isMappedIpv4 = (0..9).all { raw[it] == 0.toByte() } &&
                    raw[10] == 0xFF.toByte() &&
                    raw[11] == 0xFF.toByte()
                isMappedIpv4 && isBlockedIpv4Bytes(raw, 12)
            }
            else -> true
        }
    }

    private fun isBlockedIpv4Bytes(bytes: ByteArray, offset: Int): Boolean {
        if (offset + 4 > bytes.size) return true
        val b0 = bytes[offset].toInt() and 0xFF
        val b1 = bytes[offset + 1].toInt() and 0xFF
        return b0 == 0 ||
            b0 == 10 ||
            b0 == 127 ||
            (b0 == 169 && b1 == 254) ||
            (b0 == 172 && b1 in 16..31) ||
            (b0 == 192 && b1 == 168) ||
            (b0 == 100 && (b1 and 0xC0) == 64)
    }

    fun cleanupEmptyDirectories(rootDir: File) {
        if (!rootDir.exists() || !rootDir.isDirectory) return
        rootDir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                cleanupEmptyDirectories(child)
                if (child.list()?.isEmpty() == true) {
                    runCatching { child.delete() }
                }
            }
        }
    }
}
