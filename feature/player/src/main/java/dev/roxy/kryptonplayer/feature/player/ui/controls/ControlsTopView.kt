@file:kotlin.OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package dev.roxy.kryptonplayer.feature.player.ui.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.LottieHeartLikeButton
import dev.roxy.kryptonplayer.core.ui.components.LottieLyricsIcon
import dev.roxy.kryptonplayer.core.ui.components.WatchPartyPulseIndicator
import dev.roxy.kryptonplayer.core.ui.extensions.copy
import dev.roxy.kryptonplayer.feature.player.buttons.PlayerButton
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlsTopView(
    modifier: Modifier = Modifier,
    title: String,
    onAudioClick: () -> Unit = {},
    onSubtitleClick: () -> Unit = {},
    onBackClick: () -> Unit,
    onMoreOptionsClick: () -> Unit = {},
    watchPartyRoomId: String? = null,
    watchPartyMemberCount: Int = 0,
    onWatchPartyChatClick: (() -> Unit)? = null,
    onWatchPartyInfoClick: () -> Unit = {},
    hasLyrics: Boolean = false,
    onLyricsClick: () -> Unit = {},
    decoderText: String = "HW",
    onDecoderClick: () -> Unit = {},
    showLikeButton: Boolean = true,
    isLiked: Boolean = false,
    onToggleLike: () -> Unit = {},
    cacheDurationSeconds: Float = 0f,
    isBuffering: Boolean = false,
) {
    val systemBarsPadding = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()

    Row(
        modifier = modifier
            .padding(systemBarsPadding.copy(bottom = 0.dp))
            .padding(horizontal = 10.dp)
            .padding(bottom = 10.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Back Button
        PlayerButton(
            size = 40.dp,
            glassStyle = false,
            onClick = onBackClick,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_left),
                contentDescription = "Back",
                tint = Color.White.copy(alpha = 0.94f),
                modifier = Modifier.size(22.dp),
            )
        }

        // Title + subtle monochrome cache badge
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title.ifBlank { "Playing Video" },
                style = MaterialTheme.typography.titleMedium.copy(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.85f),
                        blurRadius = 8f,
                    ),
                    fontSize = 15.5.sp,
                    lineHeight = 19.sp,
                ),
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Compact monochrome cache-ahead capsule
        AnimatedVisibility(
            visible = cacheDurationSeconds > 0f || isBuffering,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            CacheDurationBadge(
                cacheDurationSeconds = cacheDurationSeconds,
                isBuffering = isBuffering,
            )
        }

        // Live Watch Party Badge (if active)
        if (watchPartyRoomId != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .background(Color(0xFFE53935), shape = RoundedCornerShape(16.dp))
                    .clickable { onWatchPartyInfoClick() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                WatchPartyPulseIndicator(
                    color = Color(0xFF00E676),
                    height = 12.dp,
                )
                Text(
                    text = "LIVE ($watchPartyMemberCount)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (onWatchPartyChatClick != null) {
                PlayerButton(
                    size = 40.dp,
                    glassStyle = false,
                    onClick = onWatchPartyChatClick,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Chat,
                        contentDescription = "Chat",
                        tint = Color.White.copy(alpha = 0.94f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Instant Live Synced Lyrics Button (if song has lyrics)
        if (hasLyrics) {
            PlayerButton(
                size = 40.dp,
                glassStyle = false,
                onClick = onLyricsClick,
            ) {
                LottieLyricsIcon(
                    size = 22.dp,
                    isPlaying = true,
                )
            }
        }

        // Lottie Heart Like Button (Top Bar)
        if (showLikeButton) {
            LottieHeartLikeButton(
                isLiked = isLiked,
                onToggleLike = onToggleLike,
                size = 24.dp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        // Subtitles Button
        PlayerButton(
            size = 40.dp,
            glassStyle = false,
            onClick = onSubtitleClick,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_subtitle_track),
                contentDescription = "Subtitles",
                modifier = Modifier.size(22.dp),
                tint = Color.White.copy(alpha = 0.94f),
            )
        }

        // Audio Track Button
        PlayerButton(
            size = 40.dp,
            glassStyle = false,
            onClick = onAudioClick,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_audio_track),
                contentDescription = "Audio Track",
                modifier = Modifier.size(22.dp),
                tint = Color.White.copy(alpha = 0.94f),
            )
        }

        // Overflow Horizontal Three-Dot Button (More Options)
        PlayerButton(
            size = 40.dp,
            glassStyle = false,
            onClick = onMoreOptionsClick,
        ) {
            Icon(
                imageVector = Icons.Filled.MoreHoriz,
                contentDescription = "More Options",
                tint = Color.White.copy(alpha = 0.94f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun CacheDurationBadge(
    cacheDurationSeconds: Float,
    isBuffering: Boolean,
    modifier: Modifier = Modifier,
) {
    val safeCache = cacheDurationSeconds.coerceAtLeast(0f)
    val label = String.format(Locale.US, "%.1fs", safeCache)
    Row(
        modifier = modifier
            .height(24.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.52f))
            .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isBuffering) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.88f),
                strokeWidth = 1.5.dp,
                modifier = Modifier.size(10.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Cached,
                contentDescription = "Cached ahead",
                tint = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(11.dp),
            )
        }
        Text(
            text = label,
            style = TextStyle(
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}
