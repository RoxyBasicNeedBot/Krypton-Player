package dev.roxy.kryptonplayer.core.common.extensions

import android.net.Uri
import java.util.Locale

/**
 * Playback URI schemes supported by Krypton Player's mpv/local/TDLib pipeline.
 * (`fd` is internal-only inside PlaybackSession and accepted only for diagnostics.)
 */
val PLAYABLE_URI_SCHEMES: Set<String> = setOf(
    "http",
    "https",
    "content",
    "file",
    "tdlib",
    "rtsp",
    "rtmp",
    "rtmps",
    "rtmpe",
    "rtp",
    "udp",
    "mms",
    "mmst",
    "mmsh",
    "httplive",
)

private val NETWORK_URI_SCHEMES: Set<String> = setOf(
    "http",
    "https",
    "rtsp",
    "rtmp",
    "rtmps",
    "rtmpe",
    "rtp",
    "udp",
    "mms",
    "mmst",
    "mmsh",
    "httplive",
)

private val PLAYABLE_URL_REGEX = Regex(
    """(?i)\b(?:https?|tdlib|rtsp|rtmps?|rtmpe|rtp|udp|mms[th]?|httplive)://[^\s<>"']+""",
)

/**
 * Returns a safe, lowercased URI scheme for Crashlytics/diagnostic keys and exceptions.
 * Arbitrary text before ':' (such as a pasted title + URL) is collapsed to "invalid" so
 * user media titles never leak into crash reports or bypass stream-error filters.
 */
fun sanitizeDiagnosticScheme(uriString: String?): String {
    if (uriString.isNullOrBlank()) return "unknown"
    val rawScheme = runCatching { Uri.parse(uriString.trim()).scheme }
        .getOrNull()
        ?.trim()
        ?.lowercase(Locale.US)
        .orEmpty()
    return when {
        rawScheme.isEmpty() -> "unknown"
        rawScheme in PLAYABLE_URI_SCHEMES || rawScheme == "fd" -> rawScheme
        else -> "invalid"
    }
}

/**
 * Extracts the first supported playback URL from raw pasted or shared text
 * (for example, `"Movie Title https://example.com/v.mp4"` -> `"https://example.com/v.mp4"`).
 */
fun extractFirstPlayableUrl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    return PLAYABLE_URL_REGEX.findAll(text)
        .map { it.value.trimEnd('.', ',', ';') }
        .firstOrNull { isValidPlayableUri(it) }
}

/**
 * Validates that [raw] is a well-formed playback URI with an allowed scheme
 * and no control characters, without rejecting legitimate local or network streams.
 */
fun isValidPlayableUri(raw: String?): Boolean {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return false
    if (trimmed.any { it == '\n' || it == '\r' || it == '\u0000' }) return false
    val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
    val scheme = parsed.scheme?.lowercase(Locale.US) ?: return false
    if (scheme !in PLAYABLE_URI_SCHEMES) return false
    return if (scheme in NETWORK_URI_SCHEMES) {
        val host = parsed.host
        (!host.isNullOrBlank() && host.none(Char::isWhitespace)) || parsed.port > 0
    } else {
        !parsed.authority.isNullOrBlank() || !parsed.path.isNullOrBlank()
    }
}

/**
 * Whether the Uri authority is ExternalStorageProvider.
 */
val Uri.isExternalStorageDocument: Boolean
    get() = "com.android.externalstorage.documents" == authority

/**
 * Whether the Uri authority is DownloadsProvider.
 */
val Uri.isDownloadsDocument: Boolean
    get() = "com.android.providers.downloads.documents" == authority

/**
 * Whether the Uri authority is MediaProvider.
 */
val Uri.isMediaDocument: Boolean
    get() = "com.android.providers.media.documents" == authority

/**
 * Whether the Uri authority is Google Photos.
 */
val Uri.isGooglePhotosUri: Boolean
    get() = "com.google.android.apps.photos.content" == authority

/**
 * Whether the Uri authority is PhotoPicker.
 */
val Uri.isLocalPhotoPickerUri: Boolean
    get() = toString().contains("com.android.providers.media.photopicker")

/**
 * Whether the Uri authority is PhotoPicker.
 */
val Uri.isCloudPhotoPickerUri: Boolean
    get() = toString().contains("com.google.android.apps.photos.cloudpicker")

/**
 * Returns the query parameter for [key] when this URI is hierarchical, or null for opaque URIs.
 */
fun Uri.safeQueryParameter(key: String): String? =
    if (isHierarchical) runCatching { getQueryParameter(key) }.getOrNull() else null
