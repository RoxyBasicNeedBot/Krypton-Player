package dev.roxy.kryptonplayer.core.data.torrent

import android.net.Uri

/**
 * Parsed components of a `torrent://stream?hash=...&file=...&name=...&size=...` URI.
 */
data class ParsedTorrentUri(
    val hash: String,
    val fileIndex: Int,
    val fileName: String,
    val fileSize: Long,
)

/**
 * Builds and parses `torrent://` streaming URIs routed through [dev.roxy.kryptonplayer.core.data.tdlib.TelegramStreamingProxy].
 */
object TorrentUriParser {

    const val SCHEME = "torrent"
    const val HOST_STREAM = "stream"

    fun isTorrentUri(uri: Uri?): Boolean =
        uri?.scheme?.equals(SCHEME, ignoreCase = true) == true

    fun isTorrentUri(uriString: String?): Boolean =
        uriString?.startsWith("$SCHEME://", ignoreCase = true) == true

    fun buildStreamUri(
        infoHash: String,
        fileIndex: Int,
        fileName: String,
        fileSize: Long = 0L,
    ): String {
        val cleanHash = infoHash.trim()
        val clampedIndex = fileIndex.coerceAtLeast(0)
        val safeName = fileName.ifBlank { "file_$clampedIndex" }
        return Uri.Builder()
            .scheme(SCHEME)
            .authority(HOST_STREAM)
            .appendQueryParameter("hash", cleanHash)
            .appendQueryParameter("file", clampedIndex.toString())
            .appendQueryParameter("name", safeName)
            .appendQueryParameter("size", fileSize.coerceAtLeast(0L).toString())
            .build()
            .toString()
    }

    fun parse(uriString: String): ParsedTorrentUri? {
        if (!isTorrentUri(uriString)) return null
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return parse(parsed)
    }

    fun parse(uri: Uri): ParsedTorrentUri? {
        if (!isTorrentUri(uri)) return null
        val hash = uri.getQueryParameter("hash")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val rawFileIndex = uri.getQueryParameter("file") ?: uri.getQueryParameter("fileIndex")
        val fileIndex = rawFileIndex?.toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val fileName = uri.getQueryParameter("name")?.takeIf { it.isNotBlank() }
            ?: uri.getQueryParameter("fileName")?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.takeIf { it != HOST_STREAM && it.isNotBlank() }
            ?: "file_$fileIndex"
        val fileSize = (uri.getQueryParameter("size")?.toLongOrNull() ?: 0L).coerceAtLeast(0L)
        return ParsedTorrentUri(
            hash = hash,
            fileIndex = fileIndex,
            fileName = fileName,
            fileSize = fileSize,
        )
    }
}
