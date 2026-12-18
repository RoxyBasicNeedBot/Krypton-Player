package dev.roxy.kryptonplayer.feature.videopicker.composables.highlights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.components.shimmer

/**
 * Resilient monochrome cinema thumbnail that loads [primaryUrl], falls back automatically to
 * [fallbackUrl] on network failure, shows an obsidian shimmer while loading, and degrades to a
 * subtle cinema mark instead of a blank box when offline.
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
    var primaryFailed by remember(primaryUrl) { mutableStateOf(false) }
    var fallbackFailed by remember(fallbackUrl) { mutableStateOf(false) }
    var isLoading by remember(primaryUrl, fallbackUrl) { mutableStateOf(true) }

    val activeModel = when {
        !primaryUrl.isNullOrBlank() && !primaryFailed -> primaryUrl
        !fallbackUrl.isNullOrBlank() && !fallbackFailed -> fallbackUrl
        else -> null
    }

    Box(
        modifier = modifier.background(MochiTokens.CardSurface),
        contentAlignment = Alignment.Center,
    ) {
        if (activeModel != null) {
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .shimmer(),
                )
            }
            AsyncImage(
                model = activeModel,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onSuccess = { isLoading = false },
                onError = {
                    if (activeModel == primaryUrl) {
                        primaryFailed = true
                    } else {
                        fallbackFailed = true
                        isLoading = false
                    }
                    if (activeModel == primaryUrl && fallbackUrl.isNullOrBlank()) {
                        isLoading = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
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
