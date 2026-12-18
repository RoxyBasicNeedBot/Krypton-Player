package dev.roxy.kryptonplayer.settings.screens.discord

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.discord.DiscordProfile
import dev.roxy.kryptonplayer.core.data.discord.NowPlayingVideo
import dev.roxy.kryptonplayer.core.data.discord.PresenceActivityPayload
import dev.roxy.kryptonplayer.core.data.discord.PresenceConnection
import dev.roxy.kryptonplayer.core.data.discord.PresenceImage
import dev.roxy.kryptonplayer.core.data.discord.PresenceKind
import dev.roxy.kryptonplayer.core.data.discord.PresenceSettings
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import kotlinx.coroutines.delay

internal object DiscordColors {
    val Blurple = Color(0xFF5865F2)
    val OnlineGreen = Color(0xFF23A55A)
    val IdleAmber = Color(0xFFF0B232)
    val CardSurface = Color(0xFF111216)
    val ActivityCard = Color(0xFF191B22)
    val BannerDefault = Color(0xFF1C2038)
}

@Composable
internal fun DiscordProfilePreviewCard(
    profile: DiscordProfile?,
    signedIn: Boolean,
    connection: PresenceConnection,
    nowPlaying: NowPlayingVideo?,
    settings: PresenceSettings,
    modifier: Modifier = Modifier,
) {
    val displayVideo = nowPlaying ?: NowPlayingVideo.SamplePreview
    val isLiveVideo = nowPlaying != null

    MochiSettingsCard(
        modifier = modifier,
        containerColor = DiscordColors.CardSurface,
        borderColor = if (connection == PresenceConnection.LIVE) {
            DiscordColors.OnlineGreen.copy(alpha = 0.45f)
        } else {
            MochiSettingsColors.Border
        },
        cornerRadius = 24.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Banner + overlapping avatar header modeled after Discord native profile card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp),
            ) {
                val bannerTint = profile?.bannerColor?.let { Color(0xFF000000 or it.toLong()) }
                    ?: DiscordColors.BannerDefault

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    bannerTint,
                                    DiscordColors.Blurple.copy(alpha = 0.42f),
                                ),
                            ),
                        ),
                ) {
                    if (!profile?.bannerUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = profile?.bannerUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    // Status pill top-right
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.58f),
                        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (connection) {
                                            PresenceConnection.LIVE -> DiscordColors.OnlineGreen
                                            PresenceConnection.IDLE, PresenceConnection.CONNECTING -> DiscordColors.IdleAmber
                                            PresenceConnection.RETRYING -> DiscordColors.Blurple
                                            PresenceConnection.OFF -> MochiSettingsColors.TextMuted
                                        },
                                    ),
                            )
                            Text(
                                text = if (signedIn) connection.label else "Not Connected",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Avatar badge overlapping banner
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 18.dp)
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(DiscordColors.CardSurface)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(DiscordColors.Blurple.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!profile?.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = profile?.avatarUrl,
                            contentDescription = "Discord avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            painter = painterResource(id = NextIcons.Discord),
                            contentDescription = null,
                            tint = DiscordColors.Blurple,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(
                    text = profile?.displayName ?: "Connect your Discord",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val handleLine = when {
                    profile != null && !profile.pronouns.isNullOrBlank() ->
                        "@${profile.username}  •  ${profile.pronouns}"
                    profile != null -> "@${profile.username}"
                    else -> "Show live 4K cinema & Cloud status on your profile"
                }
                Text(
                    text = handleLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!profile?.bio.isNullOrBlank()) {
                    Text(
                        text = profile?.bio.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                        color = MochiSettingsColors.TextSecondary.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                DiscordActivityCardPreview(
                    video = displayVideo,
                    isSample = !isLiveVideo,
                    settings = settings,
                )

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun DiscordActivityCardPreview(
    video: NowPlayingVideo,
    isSample: Boolean,
    settings: PresenceSettings,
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

    val headerLabel = when (activity.kind) {
        PresenceKind.WATCHING -> "Watching ${activity.name}"
        PresenceKind.LISTENING -> "Listening to ${activity.name}"
        PresenceKind.PLAYING -> "Playing ${activity.name}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DiscordColors.ActivityCard)
            .border(0.75.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = headerLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                fontWeight = FontWeight.Bold,
                color = MochiSettingsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isSample) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = DiscordColors.Blurple.copy(alpha = 0.2f),
                ) {
                    Text(
                        text = "PREVIEW",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFB5BFFF),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (settings.largeImage != PresenceImage.OFF) {
                Box(modifier = Modifier.size(62.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0A0B0E))
                            .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val useRealPoster = settings.largeImage == PresenceImage.ARTWORK &&
                            !video.artworkUrl.isNullOrBlank()
                        val useCustomUrl = settings.largeImage == PresenceImage.CUSTOM &&
                            settings.largeCustomImage.startsWith("http", ignoreCase = true)

                        when {
                            useRealPoster -> AsyncImage(
                                model = video.artworkUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            useCustomUrl -> AsyncImage(
                                model = settings.largeCustomImage,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> Icon(
                                painter = painterResource(id = R.drawable.ic_launcher_monochrome),
                                contentDescription = null,
                                tint = MochiSettingsColors.TextPrimary,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }

                    if (settings.smallImage != PresenceImage.OFF) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 3.dp, y = 3.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(DiscordColors.ActivityCard)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(
                                    if (video.isPlaying) DiscordColors.OnlineGreen else DiscordColors.IdleAmber,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = NextIcons.Discord),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = activity.details ?: video.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                    fontWeight = FontWeight.Bold,
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                activity.state?.let { stateLine ->
                    Text(
                        text = stateLine,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                activity.largeText?.let { subText ->
                    Text(
                        text = subText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MochiSettingsColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (video.durationMs > 0L) {
            val posMs = video.positionAt(nowMs)
            val progress = (posMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50)),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.14f),
                strokeCap = StrokeCap.Round,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatDurationClock(posMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MochiSettingsColors.TextSecondary,
                )
                Text(
                    text = formatDurationClock(video.durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MochiSettingsColors.TextSecondary,
                )
            }
        }

        if (activity.buttons.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                activity.buttons.forEach { button ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF2B2D36),
                        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.08f)),
                    ) {
                        Text(
                            text = button.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = MochiSettingsColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatDurationClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
