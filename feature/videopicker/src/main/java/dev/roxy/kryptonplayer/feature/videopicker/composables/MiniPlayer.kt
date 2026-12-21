package dev.roxy.kryptonplayer.feature.videopicker.composables

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackMediaItem
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import dev.roxy.kryptonplayer.core.ui.components.MochiTokens
import dev.roxy.kryptonplayer.core.ui.components.MochyFrostedGlass
import dev.roxy.kryptonplayer.core.ui.components.pressBounce
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private val MiniPlayerCapsuleHeight = 60.dp
private val MiniPlayerCornerRadius = 30.dp
private val MiniPlayerShape = RoundedCornerShape(MiniPlayerCornerRadius)
private val MiniPlayerThumbShape = RoundedCornerShape(12.dp)
private val MiniPlayerShadow = Shadow(
    radius = 12.dp,
    color = Color.Black.copy(alpha = 0.36f),
    spread = 1.dp,
)
private val MiniPlayerGlassTintBackdrop = Color(0xD4101114)
private val MiniPlayerGlassTintFallback = Color(0xF0101114)
private val MiniPlayerBorderBrush = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.22f),
        Color.White.copy(alpha = 0.08f),
    ),
)

/**
 * Shared chrome clearance flags reported by MediaPickerScreen so the app-level MiniPlayer
 * floats cleanly above both MochyNavigationDock and ExploreHighlightsSubNavBar without
 * overlapping or hovering awkwardly when a screen hides its bottom navigation bar.
 */
object MiniPlayerHostState {
    private data class ChromeState(
        val bottomNavHidden: Boolean,
        val exploreSubNavVisible: Boolean,
    )

    // Keyed per MediaPickerScreen instance so an outgoing screen's onDispose during
    // push/pop transitions never clobbers the active screen's dock/sub-nav visibility.
    private val chromeOwners = LinkedHashMap<Any, ChromeState>()

    private val _isExploreSubNavVisible = MutableStateFlow(false)
    val isExploreSubNavVisible: StateFlow<Boolean> = _isExploreSubNavVisible.asStateFlow()

    private val _isMediaPickerBottomNavHidden = MutableStateFlow(false)
    val isMediaPickerBottomNavHidden: StateFlow<Boolean> = _isMediaPickerBottomNavHidden.asStateFlow()

    fun updateMediaPickerChrome(
        owner: Any,
        bottomNavHidden: Boolean,
        exploreSubNavVisible: Boolean,
    ) {
        chromeOwners[owner] = ChromeState(
            bottomNavHidden = bottomNavHidden,
            exploreSubNavVisible = exploreSubNavVisible,
        )
        publishActiveChrome()
    }

    fun resetMediaPickerChrome(owner: Any) {
        if (chromeOwners.remove(owner) != null) {
            publishActiveChrome()
        }
    }

    private fun publishActiveChrome() {
        val active = chromeOwners.values.lastOrNull()
        _isMediaPickerBottomNavHidden.value = active?.bottomNavHidden ?: false
        _isExploreSubNavVisible.value = active?.exploreSubNavVisible ?: false
    }
}

/**
 * Determines whether the MiniPlayer should remain visible.
 * Keeps the capsule mounted during active, paused, loading, buffering, error, ended, and
 * non-cleared stopped states so transient transitions never make it flicker or vanish.
 * Hides only when playback has no current item (e.g. explicitly stopped with cleared playlist).
 */
fun shouldShowMiniPlayer(state: PlaybackStateSnapshot?): Boolean {
    if (state == null) return false
    val hasItem = state.currentItem != null
    if (!hasItem) return false
    return !state.isIdle ||
        state.isLoading ||
        state.isBuffering ||
        state.error != null ||
        state.isEnded ||
        state.playlist.isNotEmpty()
}

@Composable
fun rememberPlaybackState(playbackController: PlaybackController?): PlaybackStateSnapshot {
    val fallbackFlow = remember { MutableStateFlow(PlaybackStateSnapshot()) }
    val stateFlow = playbackController?.state ?: fallbackFlow
    val playbackState by stateFlow.collectAsStateWithLifecycle()
    return playbackState
}

@Composable
fun MiniPlayer(
    playbackController: PlaybackController,
    playbackState: PlaybackStateSnapshot = rememberPlaybackState(playbackController),
    onMiniPlayerClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: PlatformBackdrop? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val currentItem = playbackState.currentItem ?: return
    val currentPlaybackState by rememberUpdatedState(playbackState)
    val offsetXAnimatable = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    val layoutDirection = LocalLayoutDirection.current
    val haptic = LocalHapticFeedback.current
    val capsuleInteraction = remember { MutableInteractionSource() }

    val isBuffering = playbackState.isBuffering || playbackState.isLoading
    val hasError = playbackState.error != null
    val hasEnded = playbackState.isEnded && !playbackState.isPlaying

    val title = remember(currentItem.mediaId, currentItem.title, currentItem.uri) {
        currentItem.title.ifBlank {
            currentItem.uri.lastPathSegment
                ?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() }
                ?: "Unknown Media"
        }
    }
    val sourceLabel = remember(currentItem.uri) { resolveMediaSourceLabel(currentItem) }
    val statusLabel = when {
        hasError -> playbackState.error?.message?.takeIf { it.isNotBlank() } ?: "Playback error"
        playbackState.isLoading -> "Loading..."
        playbackState.isBuffering -> "Buffering..."
        hasEnded -> "Ended • Tap to replay"
        !currentItem.artist.isNullOrBlank() && playbackState.isPlaying -> currentItem.artist.orEmpty()
        !playbackState.isPlaying -> "Paused • $sourceLabel"
        else -> "Playing • $sourceLabel"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .height(MiniPlayerCapsuleHeight)
                .pointerInput(playbackController) {
                    detectHorizontalDragGestures(
                        onDragCancel = {
                            coroutineScope.launch {
                                offsetXAnimatable.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                )
                            }
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val adjustedDrag = if (layoutDirection == LayoutDirection.Rtl) -dragAmount else dragAmount
                            val allowLeft = adjustedDrag < 0 && currentPlaybackState.hasNext
                            val allowRight = adjustedDrag > 0 && currentPlaybackState.hasPrevious
                            if (allowLeft || allowRight) {
                                coroutineScope.launch {
                                    offsetXAnimatable.snapTo((offsetXAnimatable.value + adjustedDrag).coerceIn(-220f, 220f))
                                }
                            }
                        },
                        onDragEnd = {
                            val currentOffset = offsetXAnimatable.value
                            val threshold = 135f
                            if (currentOffset > threshold && currentPlaybackState.hasPrevious) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                playbackController.seekToPrevious()
                            } else if (currentOffset < -threshold && currentPlaybackState.hasNext) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                playbackController.seekToNext()
                            }
                            coroutineScope.launch {
                                offsetXAnimatable.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                )
                            }
                        },
                    )
                },
        ) {
            if (offsetXAnimatable.value.absoluteValue > 28f) {
                Icon(
                    imageVector = if (offsetXAnimatable.value > 0) Icons.Rounded.SkipPrevious else Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = Color.White.copy(
                        alpha = (offsetXAnimatable.value.absoluteValue / 135f).coerceIn(0f, 0.85f),
                    ),
                    modifier = Modifier
                        .align(if (offsetXAnimatable.value > 0) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 10.dp)
                        .size(22.dp),
                )
            }

            MochyFrostedGlass(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(offsetXAnimatable.value.roundToInt(), 0) }
                    .pressBounce(interactionSource = capsuleInteraction, pressedScale = 0.975f)
                    .dropShadow(MiniPlayerShape, MiniPlayerShadow)
                    .clip(MiniPlayerShape)
                    .clickable(
                        interactionSource = capsuleInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMiniPlayerClick()
                        },
                    ),
                blurRadius = 22.dp,
                tintColor = if (backdrop != null) MiniPlayerGlassTintBackdrop else MiniPlayerGlassTintFallback,
                borderColor = Color.Transparent,
                cornerRadius = MiniPlayerCornerRadius,
                progressive = backdrop == null,
                backdrop = backdrop,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(width = 0.5.dp, brush = MiniPlayerBorderBrush, shape = MiniPlayerShape),
                ) {
                    // Subtle monochrome progress hairline along the bottom rim
                    MiniPlayerProgressBar(
                        positionMs = playbackState.currentPositionMs,
                        durationMs = playbackState.durationMs,
                        isLoadingOrBuffering = isBuffering,
                        hasError = hasError,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 9.dp, end = 8.dp),
                    ) {
                    // 1. Rounded video / artwork thumbnail with monochrome fallback + buffering ring
                    MiniPlayerThumbnail(
                        item = currentItem,
                        isBuffering = isBuffering,
                    )

                    Spacer(modifier = Modifier.width(11.dp))

                    // 2. Title + live status / source subtitle
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = title,
                            color = Color(0xFFF5F5F7),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.basicMarquee(),
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = statusLabel,
                            color = if (hasError) MochiTokens.DestructiveAccent else MochiTokens.SubtleText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // 3. Compact balanced monochrome controls
                    if (playbackState.hasPrevious) {
                        MiniPlayerIconAction(
                            icon = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = Color.White.copy(alpha = 0.78f),
                            size = 30.dp,
                            iconSize = 19.dp,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                playbackController.seekToPrevious()
                            },
                        )
                    }

                    val primaryInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .pressBounce(interactionSource = primaryInteraction, pressedScale = 0.86f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .semantics {
                                contentDescription = when {
                                    hasEnded -> "Replay"
                                    playbackState.isPlaying -> "Pause"
                                    else -> "Play"
                                }
                            }
                            .clickable(
                                interactionSource = primaryInteraction,
                                indication = null,
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (hasEnded) {
                                        playbackController.play()
                                    } else {
                                        playbackController.togglePlayPause()
                                    }
                                },
                            ),
                    ) {
                        Icon(
                            imageVector = when {
                                hasEnded -> Icons.Rounded.Replay
                                playbackState.isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    if (playbackState.hasNext) {
                        MiniPlayerIconAction(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = Color.White.copy(alpha = 0.78f),
                            size = 30.dp,
                            iconSize = 19.dp,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                playbackController.seekToNext()
                            },
                        )
                    }

                        MiniPlayerIconAction(
                            icon = Icons.Rounded.Close,
                            contentDescription = "Close Mini Player",
                            tint = Color.White.copy(alpha = 0.62f),
                            size = 30.dp,
                            iconSize = 17.dp,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (onDismiss != null) {
                                    onDismiss()
                                } else {
                                    playbackController.stop(clearPlaylist = true)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerThumbnail(
    item: PlaybackMediaItem,
    isBuffering: Boolean,
) {
    val artworkUri = item.artworkUri
    val videoUri = item.uri
    val videoUriStr = videoUri.toString()
    val model: Any? = when {
        artworkUri != null && !artworkUri.toString().contains("artwork_default") -> artworkUri
        !videoUriStr.startsWith("http://") &&
            !videoUriStr.startsWith("https://") &&
            !videoUriStr.startsWith("tdlib://") -> videoUri
        else -> null
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .clip(MiniPlayerThumbShape)
            .background(Color(0xFF1A1B20))
            .border(0.5.dp, Color.White.copy(alpha = 0.16f), MiniPlayerThumbShape),
    ) {
        Icon(
            imageVector = Icons.Rounded.VideoLibrary,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.56f),
            modifier = Modifier.size(18.dp),
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (isBuffering) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.22f),
                    strokeWidth = 1.8.dp,
                    strokeCap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerIconAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .pressBounce(interactionSource = interactionSource, pressedScale = 0.84f)
            .clip(CircleShape)
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun MiniPlayerProgressBar(
    positionMs: Long,
    durationMs: Long,
    isLoadingOrBuffering: Boolean,
    hasError: Boolean,
    modifier: Modifier = Modifier,
) {
    val progressFraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.5.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f)),
    ) {
        when {
            hasError -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MochiTokens.DestructiveAccent.copy(alpha = 0.72f)),
                )
            }
            durationMs > 0L -> {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progressFraction)
                        .background(Color.White.copy(alpha = 0.86f)),
                )
            }
            isLoadingOrBuffering -> {
                val infiniteTransition = rememberInfiniteTransition(label = "miniPlayerIndeterminate")
                val pulse by infiniteTransition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 0.75f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 850, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "miniPlayerIndeterminateAlpha",
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.4f)
                        .align(Alignment.Center)
                        .background(Color.White.copy(alpha = pulse)),
                )
            }
        }
    }
}

private fun resolveMediaSourceLabel(item: PlaybackMediaItem): String {
    val uriStr = item.uri.toString()
    val scheme = item.uri.scheme?.lowercase().orEmpty()
    return when {
        scheme == "tdlib" || uriStr.contains("offline_media") -> "Telegram Cloud"
        scheme == "http" || scheme == "https" || scheme == "rtsp" || scheme == "rtmp" || scheme == "rtmps" -> "Stream"
        else -> "Local"
    }
}
