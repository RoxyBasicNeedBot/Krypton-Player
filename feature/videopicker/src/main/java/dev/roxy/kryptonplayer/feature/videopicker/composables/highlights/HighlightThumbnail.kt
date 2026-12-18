package dev.roxy.kryptonplayer.feature.videopicker.composables.highlights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.components.shimmer

/**
 * Resilient monochrome cinema thumbnail that normalizes [primaryUrl] (decoding XML entities and
 * upgrading cleartext HTTP to HTTPS), falls back cleanly to a distinct [fallbackUrl] on network
 * error, shows an obsidian shimmer while loading, and degrades to a subtle mark if offline.
 */
@Composable
fun HighlightThumbnailImage(
    primaryUrl: String?,
    fallbackUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackIconSize: Dp = 28.dp,
) {
    val context = LocalContext.current
    val normalizedPrimary = remember(primaryUrl) { sanitizeThumbnailUrl(primaryUrl) }
    val normalizedFallback = remember(normalizedPrimary, fallbackUrl) {
        sanitizeThumbnailUrl(fallbackUrl)?.takeIf { it != normalizedPrimary }
    }

    var useFallback by remember(normalizedPrimary, normalizedFallback) { mutableStateOf(false) }
    var allFailed by remember(normalizedPrimary, normalizedFallback) { mutableStateOf(false) }

    val activeModel = when {
        allFailed -> null
        !useFallback && normalizedPrimary != null -> normalizedPrimary
        normalizedFallback != null -> normalizedFallback
        else -> null
    }
    var isLoading by remember(activeModel) { mutableStateOf(activeModel != null) }

    Box(
        modifier = modifier.background(MochiTokens.CardSurface),
        contentAlignment = Alignment.Center,
    ) {
        if (activeModel != null) {
            key(activeModel) {
                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .shimmer(),
                    )
                }
                val request = remember(context, activeModel) {
                    ImageRequest.Builder(context)
                        .data(activeModel)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    onSuccess = { isLoading = false },
                    onError = {
                        if (!useFallback && activeModel == normalizedPrimary && normalizedFallback != null) {
                            useFallback = true
                        } else {
                            allFailed = true
                            isLoading = false
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MochiTokens.CardSurface,
                                MochiTokens.ElevatedSurface,
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = HighlightIcons.HighlightsTwinOutline,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.28f),
                    modifier = Modifier.size(fallbackIconSize),
                )
            }
        }
    }
}

private fun sanitizeThumbnailUrl(rawUrl: String?): String? {
    val trimmed = rawUrl?.trim()
        ?.replace("&amp;", "&")
        ?.takeIf { it.isNotBlank() }
        ?: return null
    val upgraded = when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://", ignoreCase = true) -> "https://${trimmed.substring(7)}"
        else -> trimmed
    }
    if (!upgraded.startsWith("https://", ignoreCase = true)) return null
    val lower = upgraded.lowercase()
    if (lower.endsWith(".svg") ||
        lower.endsWith(".gif") ||
        lower.contains("scorecardresearch") ||
        lower.contains("feedburner") ||
        lower.contains("doubleclick") ||
        lower.contains("/1x1")
    ) {
        return null
    }
    return upgraded
}
