package dev.roxy.kryptonplayer.settings.screens.discord

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.vibrancy
import dev.roxy.kryptonplayer.core.data.discord.DiscordProfile
import dev.roxy.kryptonplayer.core.data.discord.NowPlayingVideo
import dev.roxy.kryptonplayer.core.data.discord.PresenceActivityPayload
import dev.roxy.kryptonplayer.core.data.discord.PresenceConnection
import dev.roxy.kryptonplayer.core.data.discord.PresenceImage
import dev.roxy.kryptonplayer.core.data.discord.PresenceKind
import dev.roxy.kryptonplayer.core.data.discord.PresenceSettings
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import kotlinx.coroutines.delay

private val BannerHeight = 104.dp
private val AvatarSize = 72.dp
private val AvatarRing = 5.dp

/** Monochrome obsidian frosted top toggle pill card with pulsing status badge and animated text. */
@Composable
internal fun DiscordToggleCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    status: String,
    enabled: Boolean,
    connection: PresenceConnection = PresenceConnection.OFF,
    hasWarning: Boolean = false,
) {
    val shape = RoundedCornerShape(20.dp)
    val dotColor = when {
        hasWarning -> DiscordColors.ErrorRose
        !enabled || !checked -> DiscordColors.MutedDot
        connection == PresenceConnection.LIVE -> DiscordColors.OnlineGreen
        connection == PresenceConnection.CONNECTING || connection == PresenceConnection.RETRYING ->
            DiscordColors.WarningAmber
        else -> DiscordColors.Primary.copy(alpha = 0.65f)
    }
    val shouldPulse = enabled && checked &&
        (connection == PresenceConnection.LIVE || connection == PresenceConnection.CONNECTING || connection == PresenceConnection.RETRYING)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        DiscordColors.CardTopSheen,
                        DiscordColors.ToggleCard,
                    ),
                ),
            )
            .border(0.75.dp, DiscordColors.BorderStrong, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.11f))
                .border(0.6.dp, DiscordColors.BorderStrong, CircleShape),
        ) {
            Icon(
                painter = painterResource(id = NextIcons.Discord),
                contentDescription = null,
                tint = DiscordColors.Primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = "Enable rich presence",
                color = DiscordColors.Primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusIndicatorDot(color = dotColor, pulse = shouldPulse, size = 6)
                BlurredAnimatedText(
                    text = status,
                    color = if (hasWarning) DiscordColors.ErrorRose else DiscordColors.Secondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

/** Monochrome obsidian Discord profile card: banner, overlapping avatar, bio & embedded live preview. */
@Composable
internal fun DiscordProfileCard(
    profile: DiscordProfile?,
    video: NowPlayingVideo,
    settings: PresenceSettings,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        DiscordColors.Profile,
                        Color(0xF008090D),
                    ),
                ),
            )
            .border(0.75.dp, DiscordColors.Border, shape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(BannerHeight + AvatarSize / 2),
        ) {
            DiscordBanner(profile)
            DiscordAvatar(
                url = profile?.avatarUrl,
                modifier = Modifier
                    .padding(start = 22.dp)
                    .align(Alignment.BottomStart),
            )
        }
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp)) {
            BlurredAnimatedText(
                text = profile?.displayName ?: "Not connected",
                color = DiscordColors.Primary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            BlurredAnimatedText(
                text = profile?.let { listOfNotNull(it.username, it.pronouns).joinToString(" · ") }
                    ?: "Log in to show your profile here",
                color = DiscordColors.Secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            profile?.bio?.takeIf { it.isNotBlank() }?.let { bio ->
                Text(
                    text = bio,
                    color = DiscordColors.Secondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
        DiscordActivityPreview(
            video = video,
            settings = settings,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp),
        )
    }
}

@Composable
private fun DiscordBanner(profile: DiscordProfile?) {
    val color = profile?.bannerColor?.let { Color(0xFF000000 or it.toLong()) } ?: DiscordColors.Banner
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(BannerHeight)
            .background(color),
    ) {
        profile?.bannerUrl?.takeIf { it.isNotBlank() }?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Subtle monochrome fade so avatar and dark obsidian card blend cleanly.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.45f),
                    ),
                ),
        )
    }
}

@Composable
private fun DiscordAvatar(
    url: String?,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .size(AvatarSize)
            .clip(CircleShape)
            .background(DiscordColors.Cover)
            .border(1.dp, DiscordColors.BorderStrong, CircleShape)
            .padding(AvatarRing)
            .clip(CircleShape)
            .background(Color(0xFF20222A)),
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = "Your Discord picture",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painter = painterResource(id = NextIcons.Discord),
                contentDescription = null,
                tint = DiscordColors.Secondary,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

/** Activity preview card rendered from the exact PresenceActivityPayload sent to Discord Gateway. */
@Composable
internal fun DiscordActivityPreview(
    video: NowPlayingVideo,
    settings: PresenceSettings,
    modifier: Modifier = Modifier,
    backdrop: PlatformBackdrop? = null,
    isFloating: Boolean = false,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val nowMs by produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(1_000L)
                value = System.currentTimeMillis()
            }
        }
    }
    val activity = remember(video, settings, nowMs) {
        PresenceActivityPayload.build(video, settings, nowMs)
    }

    val shape = RoundedCornerShape(16.dp)
    val glassModifier = if (isFloating && backdrop != null) {
        Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                highlight = null,
                shadow = null,
                innerShadow = null,
                effects = {
                    runCatching {
                        vibrancy()
                        colorControls(
                            brightness = 0.0f,
                            contrast = 1.02f,
                            saturation = 1.0f,
                        )
                        blur(22.dp.toPx())
                    }
                },
                onDrawSurface = {
                    val surfaceColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Color(0xBE0E1015)
                    } else {
                        Color(0xDB0E1015)
                    }
                    drawRect(surfaceColor)
                },
            )
            .border(0.8.dp, DiscordColors.BorderStrong, shape)
    } else {
        Modifier
            .clip(shape)
            .background(DiscordColors.Activity)
            .border(0.75.dp, DiscordColors.Border, shape)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(glassModifier)
            .padding(14.dp),
    ) {
        val prefix = when (activity.kind) {
            PresenceKind.WATCHING -> "Watching"
            PresenceKind.LISTENING -> "Listening to"
            PresenceKind.PLAYING -> "Playing"
        }
        BlurredAnimatedText(
            text = "$prefix ${activity.name}",
            color = DiscordColors.Primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            DiscordPictures(
                largeChoice = settings.largeImage,
                smallChoice = settings.smallImage,
                video = video,
                largeCustom = settings.largeCustomImage,
                smallCustom = settings.smallCustomImage,
                nowMs = nowMs,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
            ) {
                activity.details?.let {
                    PreviewLine(it, size = 16, weight = FontWeight.Bold, color = DiscordColors.Primary)
                }
                activity.state?.let { PreviewLine(it) }
                activity.largeText?.let { PreviewLine(it) }
                DiscordTimes(activity = activity, nowMs = nowMs)
            }
        }
        if (activity.buttons.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                activity.buttons.forEach { button ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(0.6.dp, DiscordColors.Border, CircleShape),
                    ) {
                        BlurredAnimatedText(
                            text = button.label,
                            color = DiscordColors.Primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewLine(
    text: String,
    size: Int = 11,
    weight: FontWeight = FontWeight.Normal,
    color: Color = DiscordColors.Secondary,
) {
    BlurredAnimatedText(
        text = text,
        color = color,
        fontSize = size.sp,
        fontWeight = weight,
    )
}

@Composable
private fun DiscordTimes(
    activity: PresenceActivityPayload,
    nowMs: Long,
) {
    val start = activity.startMs ?: return
    val monoModifier = Modifier.padding(top = 6.dp)
    val end = activity.endMs
    if (activity.kind == PresenceKind.PLAYING || end == null) {
        Text(
            text = "${formatClock(nowMs - start)} elapsed",
            color = DiscordColors.Secondary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = monoModifier,
        )
        return
    }
    val total = (end - start).coerceAtLeast(1L)
    val elapsed = (nowMs - start).coerceIn(0L, total)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = monoModifier) {
        Text(
            text = formatClock(elapsed),
            color = DiscordColors.Secondary,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.18f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(elapsed.toFloat() / total)
                    .height(3.dp)
                    .background(DiscordColors.Primary),
            )
        }
        Text(
            text = formatClock(total),
            color = DiscordColors.Secondary,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

private fun formatClock(ms: Long): String {
    val seconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = seconds / 3600L
    val mins = (seconds % 3600L) / 60L
    val secs = seconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, mins, secs) else "%d:%02d".format(mins, secs)
}

@Composable
private fun DiscordPictures(
    largeChoice: PresenceImage,
    smallChoice: PresenceImage,
    video: NowPlayingVideo,
    largeCustom: String,
    smallCustom: String,
    nowMs: Long,
) {
    Box(Modifier.size(66.dp)) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DiscordColors.Cover)
                .border(0.6.dp, DiscordColors.Border, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (largeChoice != PresenceImage.OFF) {
                PictureSlot(
                    choice = largeChoice,
                    video = video,
                    customUrl = largeCustom,
                    nowMs = nowMs,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (largeChoice != PresenceImage.OFF && smallChoice != PresenceImage.OFF) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .clip(CircleShape)
                    .background(DiscordColors.Cover)
                    .padding(3.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                PictureSlot(
                    choice = smallChoice,
                    video = video,
                    customUrl = smallCustom,
                    nowMs = nowMs,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun PictureSlot(
    choice: PresenceImage,
    video: NowPlayingVideo,
    customUrl: String,
    nowMs: Long,
    modifier: Modifier,
) {
    when (choice) {
        PresenceImage.OFF -> Unit
        PresenceImage.ARTWORK -> {
            if (!video.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = modifier,
                )
            } else {
                KryptonMarkFallback(modifier)
            }
        }
        PresenceImage.APP_LOGO -> KryptonMarkFallback(modifier)
        PresenceImage.CUSTOM -> {
            if (customUrl.isNotBlank()) {
                AsyncImage(
                    model = customUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = modifier,
                )
            } else {
                KryptonMarkFallback(modifier)
            }
        }
        PresenceImage.PLAYBACK_STATUS -> {
            val fraction = if (video.durationMs > 0L) {
                (video.positionAt(nowMs).toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            MochyStatusBadge(
                playing = video.isPlaying,
                progress = fraction,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun KryptonMarkFallback(modifier: Modifier) {
    Box(
        modifier = modifier.background(Color(0xFF14161C)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_launcher_monochrome),
            contentDescription = "Krypton Player",
            tint = DiscordColors.Primary,
            modifier = Modifier.fillMaxSize(0.7f),
        )
    }
}

/** Circular progress + play/pause badge modeled after Mochy's DiscordPreview.kt. */
@Composable
private fun MochyStatusBadge(
    playing: Boolean,
    progress: Float,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val s = size.minDimension
        drawCircle(Color(0xFF16181F))
        val stroke = s * 0.085f
        val inset = s * 0.16f + stroke / 2
        val arcSize = Size(s - inset * 2, s - inset * 2)
        drawArc(
            color = Color.White.copy(alpha = 0.22f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(stroke),
        )
        val sweep = 360f * progress.coerceIn(0f, 1f)
        if (sweep > 0f) {
            drawArc(
                color = Color.White,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        val glyph = s * 0.30f
        val cx = s / 2
        val cy = s / 2
        if (playing) {
            val left = cx - glyph * 0.38f
            val triangle = Path().apply {
                moveTo(left, cy - glyph / 2)
                lineTo(left, cy + glyph / 2)
                lineTo(left + glyph * 0.9f, cy)
                close()
            }
            drawPath(triangle, Color.White)
        } else {
            val bar = glyph * 0.3f
            val gap = glyph * 0.26f
            listOf(cx - gap / 2 - bar, cx + gap / 2).forEach { x ->
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(x, cy - glyph / 2),
                    size = Size(bar, glyph),
                    cornerRadius = CornerRadius(bar / 2),
                )
            }
        }
    }
}

/** Floating frosted obsidian live preview sliding in when the top profile card scrolls under the header. */
@Composable
internal fun DiscordFloatingPreview(
    visible: Boolean,
    video: NowPlayingVideo,
    settings: PresenceSettings,
    modifier: Modifier = Modifier,
    backdrop: PlatformBackdrop? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240, easing = MochyMotion.EaseOut)) +
            slideInVertically(tween(280, easing = MochyMotion.EaseOut)) { it / 3 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 3 },
        modifier = modifier,
    ) {
        DiscordActivityPreview(
            video = video,
            settings = settings,
            backdrop = backdrop,
            isFloating = true,
            modifier = Modifier.shadow(elevation = 20.dp, shape = RoundedCornerShape(16.dp)),
        )
    }
}
