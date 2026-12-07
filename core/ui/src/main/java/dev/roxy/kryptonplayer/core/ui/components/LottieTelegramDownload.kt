package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Static Mochi-styled download icon replacing the fading animated Lottie download loop. */
@Composable
fun LottieTelegramDownload(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    @Suppress("UNUSED_PARAMETER") isPlaying: Boolean = true,
    @Suppress("UNUSED_PARAMETER") iterations: Int = 1,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ArrowDownward,
            contentDescription = "Download",
            tint = tint,
            modifier = Modifier.size(size * 0.85f),
        )
    }
}
