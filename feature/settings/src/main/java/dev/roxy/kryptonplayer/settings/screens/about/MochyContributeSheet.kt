/*
 * Contribution, Credits & Rotating Version Ring UI components for Krypton Player.
 *
 * Design and layout adapted from Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/update/AboutSheet.kt (editorial credits, overlapping avatar stack, license card)
 *   - ui/screens/update/VersionRing.kt (scroll-reactive rotating concentric version ring)
 *   - ui/screens/donate/DonateSheet.kt & DonateParts.kt (high-contrast badge action rows, pill dismiss button)
 *   - ui/screens/settings/devspace/DevRepoCards.kt (filter chips and subtle pulse skeleton rows)
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.settings.screens.about

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.createMochyElementBlurEffect
import dev.roxy.kryptonplayer.core.ui.components.mochyItemPress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.floor

internal const val KRYPTON_GITHUB_REPO_URL = "https://github.com/RoxyBasicNeedBot/Krypton-Player"
internal const val KRYPTON_ISSUES_URL = "$KRYPTON_GITHUB_REPO_URL/issues/new/choose"
internal const val KRYPTON_PR_URL = "$KRYPTON_GITHUB_REPO_URL/pulls"
internal const val KRYPTON_LICENSE_URL = "$KRYPTON_GITHUB_REPO_URL/blob/main/LICENSE"
internal const val KRYPTON_TELEGRAM_URL = "https://t.me/KryptonPlayer"

internal const val MOCHY_MUSIC_REPO_URL = "https://github.com/realidkroo/Mochy-Music"
internal const val NEXT_PLAYER_REPO_URL = "https://github.com/anilbeesetti/nextplayer"
internal const val MPV_ANDROID_REPO_URL = "https://github.com/mpv-android/mpv-android"
internal const val MPV_RX_REPO_URL = "https://github.com/Riteshp2001/mpvRx"
internal const val FFMPEG_URL = "https://ffmpeg.org"
internal const val LIBASS_URL = "https://github.com/libass/libass"

private const val RingScrollZoom = 0.24f
private const val RingMaxBlurRadiusPx = 18f

@Immutable
data class AttributionCredit(
    val id: String,
    val name: String,
    val subtitle: String,
    val licenseTag: String,
    val githubUser: String,
    val url: String,
)

/**
 * Core upstream projects and open-source inspirations credited in About, Credits, and Libraries.
 */
val KryptonUpstreamCredits: List<AttributionCredit> = listOf(
    AttributionCredit(
        id = "mochy_music",
        name = "Mochy Music",
        subtitle = "Settings Hub, Watching Stats & About UI inspiration (v10.4.0)",
        licenseTag = "GPL-3.0",
        githubUser = "realidkroo",
        url = MOCHY_MUSIC_REPO_URL,
    ),
    AttributionCredit(
        id = "next_player",
        name = "Next Player",
        subtitle = "Core Android video player foundation by anilbeesetti",
        licenseTag = "GPL-3.0",
        githubUser = "anilbeesetti",
        url = NEXT_PLAYER_REPO_URL,
    ),
    AttributionCredit(
        id = "mpv_android",
        name = "mpv-android",
        subtitle = "libmpv native playback engine & Android bindings",
        licenseTag = "MIT",
        githubUser = "mpv-android",
        url = MPV_ANDROID_REPO_URL,
    ),
    AttributionCredit(
        id = "mpv_rx",
        name = "mpvRx",
        subtitle = "Modern mpv player controls & UX inspiration",
        licenseTag = "Apache-2.0",
        githubUser = "Riteshp2001",
        url = MPV_RX_REPO_URL,
    ),
    AttributionCredit(
        id = "ffmpeg",
        name = "FFmpeg",
        subtitle = "Cross-platform video/audio decoding, demuxing & muxing",
        licenseTag = "LGPL / GPL",
        githubUser = "FFmpeg",
        url = FFMPEG_URL,
    ),
    AttributionCredit(
        id = "libass",
        name = "libass",
        subtitle = "Portable ASS/SSA styled subtitle rendering engine",
        licenseTag = "ISC",
        githubUser = "libass",
        url = LIBASS_URL,
    ),
)

internal fun githubAvatarUrl(githubUser: String): String =
    "https://github.com/$githubUser.png?size=160"

/**
 * Shares Krypton Player's GitHub repository and download link via the system share sheet.
 */
fun shareKryptonApp(
    context: Context,
    versionName: String = "",
) {
    val versionSuffix = if (versionName.isNotBlank()) " (v$versionName)" else ""
    val shareText = "Check out Krypton Player$versionSuffix — a fast, open-source Android video player powered by libmpv, FFmpeg & libass:\n$KRYPTON_GITHUB_REPO_URL"
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Krypton Player")
        putExtra(Intent.EXTRA_TEXT, shareText)
    }
    runCatching {
        context.startActivity(Intent.createChooser(sendIntent, "Share Krypton Player"))
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.error_opening_link), Toast.LENGTH_SHORT).show()
    }
}

/**
 * Subtle staggered fade-and-rise entrance modifier modeled after Mochi Music's editorial cards.
 * Caps the stagger delay so lower items settle promptly without sluggish scrolling.
 */
@Composable
internal fun Modifier.mochyStaggeredEntrance(
    index: Int,
    stepDelayMs: Long = 42L,
    durationMs: Int = 340,
): Modifier {
    val progress = remember { Animatable(0f) }
    val cappedDelay = (index.coerceIn(0, 6)) * stepDelayMs
    LaunchedEffect(index) {
        if (cappedDelay > 0L) delay(cappedDelay)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = durationMs, easing = MochyMotion.EaseOut),
        )
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 14.dp.toPx()
    }
}

/**
 * Rotating circular text band adapted from Mochy Music v10.4.0's `VersionRing.kt` (GPL-3.0).
 * Slowly spins behind the hero emblem and gently zooms, blurs (API 31+), and fades out on scroll.
 */
@Composable
internal fun KryptonVersionRing(
    text: String,
    modifier: Modifier = Modifier,
    scrollProgress: () -> Float = { 0f },
    radius: Dp = 136.dp,
    band: Dp = 40.dp,
    ringColor: Color = Color.White.copy(alpha = 0.055f),
    textColor: Color = Color.White.copy(alpha = 0.24f),
    turnMillis: Int = 28_000,
) {
    val latestProgress = rememberUpdatedState(scrollProgress)
    val isVisible by remember { derivedStateOf { latestProgress.value() < 0.99f } }
    val infiniteTransition = rememberInfiniteTransition(label = "kryptonVersionRing")
    val turn by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = turnMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "kryptonVersionRingTurn",
    )

    Box(
        modifier = modifier
            .size(radius * 2)
            .graphicsLayer {
                val p = latestProgress.value().coerceIn(0f, 1f)
                val eased = p * p * (3f - 2f * p)
                val scale = 1f + RingScrollZoom * eased
                scaleX = scale
                scaleY = scale
                translationY = -p * 56.dp.toPx()
                val fade = 1f - eased
                alpha = fade
                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p > 0.01f && fade > 0.02f) {
                    createMochyElementBlurEffect(RingMaxBlurRadiusPx * eased)
                } else {
                    null
                }
            },
    ) {
        if (isVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = turn }
                    .drawWithCache {
                        val bandPx = band.toPx()
                        val mid = radius.toPx() - bandPx / 2f
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = textColor.toArgb()
                            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                            textSize = bandPx * 0.44f
                        }
                        val path = Path().apply {
                            addCircle(size.width / 2f, size.height / 2f, mid, Path.Direction.CCW)
                        }
                        val circumference = (2.0 * PI * mid).toFloat().coerceAtLeast(1f)
                        val unit = "$text  ·  "
                        val unitWidth = paint.measureText(unit).coerceAtLeast(1f)
                        val repeats = floor(circumference / unitWidth).toInt().coerceAtLeast(1)
                        val step = circumference / repeats
                        val caps = Rect().also { paint.getTextBounds("K", 0, 1, it) }
                        val lift = caps.height() / 2f
                        onDrawBehind {
                            drawCircle(color = ringColor, radius = mid, style = Stroke(width = bandPx))
                            drawIntoCanvas { canvas ->
                                repeat(repeats) { i ->
                                    canvas.nativeCanvas.drawTextOnPath(unit, path, i * step, lift, paint)
                                }
                            }
                        }
                    },
            )
        }
    }
}

/**
 * Reusable inline frosted obsidian Contribution & Community card styled after Mochy Music v10.4.0's
 * DonateSheet action rows (crisp rounded icon badges + spring press bounce).
 */
@Composable
fun MochyContributeCard(
    versionName: String,
    onOpenUrl: (String) -> Unit,
    onShareApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MochiSettingsCard(
        modifier = modifier,
        containerColor = MochiSettingsColors.Card,
        borderColor = MochiSettingsColors.Border,
        cornerRadius = 22.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MochyContributeActionRow(
                title = "Star Repository",
                subtitle = "Support Krypton Player on GitHub",
                iconVector = Icons.Rounded.Star,
                badgeColor = Color(0xFFF5F6FA),
                iconTint = Color(0xFF101116),
                testTag = "contribute_star_repo",
                onClick = { onOpenUrl(KRYPTON_GITHUB_REPO_URL) },
            )
            MochyContributeActionRow(
                title = "Report a Bug / Issue",
                subtitle = "File bug reports or request features",
                iconVector = Icons.Rounded.BugReport,
                badgeColor = Color(0xFF28191C),
                iconTint = Color(0xFFFF8A80),
                testTag = "contribute_report_bug",
                onClick = { onOpenUrl(KRYPTON_ISSUES_URL) },
            )
            MochyContributeActionRow(
                title = "Submit a Pull Request",
                subtitle = "Contribute code, fixes & translations",
                iconVector = Icons.Rounded.Code,
                badgeColor = Color(0xFF1D2230),
                iconTint = Color(0xFF9EB5FF),
                testTag = "contribute_submit_pr",
                onClick = { onOpenUrl(KRYPTON_PR_URL) },
            )
            MochyContributeActionRow(
                title = "Telegram @KryptonPlayer",
                subtitle = "Community support, previews & feedback",
                iconRes = R.drawable.ic_telegram,
                badgeColor = Color(0xFF152534),
                iconTint = Color(0xFF64B5F6),
                testTag = "contribute_telegram",
                onClick = { onOpenUrl(KRYPTON_TELEGRAM_URL) },
            )
            MochyContributeActionRow(
                title = "Share Krypton Player",
                subtitle = if (versionName.isNotBlank()) "Share v$versionName with friends" else "Share the open-source link",
                iconVector = Icons.Rounded.Share,
                badgeColor = MochiSettingsColors.IconBadge,
                iconTint = MochiSettingsColors.TextPrimary,
                testTag = "contribute_share_app",
                onClick = onShareApp,
            )
        }
    }
}

/**
 * Clean, self-contained Contribution & Credits modal bottom sheet adapted from Mochy Music v10.4.0's
 * `DonateSheet.kt` and `AboutSheet.kt` (GPL-3.0). Can be opened directly from Settings Hub or About.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MochyContributeModalSheet(
    versionName: String,
    onDismiss: () -> Unit,
    onLibrariesClick: (() -> Unit)? = null,
    onOpenCreditsSheet: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()

    fun dismissSmoothly(afterDismiss: (() -> Unit)? = null) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { cause ->
            onDismiss()
            if (cause == null) afterDismiss?.invoke()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MochiSettingsColors.Stage,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f)),
            )
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            KryptonVersionRing(
                text = "KRYPTON PLAYER",
                scrollProgress = { (scrollState.value / 240f).coerceIn(0f, 1f) },
                radius = 120.dp,
                band = 34.dp,
                ringColor = Color.White.copy(alpha = 0.045f),
                textColor = Color.White.copy(alpha = 0.18f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .layout { measurable, constraints ->
                        val loose = constraints.copy(
                            minWidth = 0,
                            minHeight = 0,
                            maxWidth = Constraints.Infinity,
                            maxHeight = Constraints.Infinity,
                        )
                        val placeable = measurable.measure(loose)
                        layout(0, 0) {
                            placeable.place(
                                x = (-160).dp.roundToPx(),
                                y = (-92).dp.roundToPx(),
                            )
                        }
                    },
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Contribute & Credits",
                            fontSize = 28.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.8).sp,
                            color = MochiSettingsColors.TextPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Help shape Krypton Player — open-source & GPL-3.0",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MochiSettingsColors.TextSecondary,
                        )
                    }
                    IconButton(onClick = { dismissSmoothly() }) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Close",
                            tint = MochiSettingsColors.TextSecondary,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochyContributeActionRow(
                        title = "Star Repository",
                        subtitle = "RoxyBasicNeedBot/Krypton-Player on GitHub",
                        iconVector = Icons.Rounded.Star,
                        badgeColor = Color(0xFFF5F6FA),
                        iconTint = Color(0xFF101116),
                        onClick = { uriHandler.openUriOrToast(KRYPTON_GITHUB_REPO_URL, context) },
                    )
                    MochyContributeActionRow(
                        title = "Report a Bug / Issues",
                        subtitle = "Share crash logs or UI glitches",
                        iconVector = Icons.Rounded.BugReport,
                        badgeColor = Color(0xFF28191C),
                        iconTint = Color(0xFFFF8A80),
                        onClick = { uriHandler.openUriOrToast(KRYPTON_ISSUES_URL, context) },
                    )
                    MochyContributeActionRow(
                        title = "Submit a Pull Request",
                        subtitle = "Code, performance & translations welcome",
                        iconVector = Icons.Rounded.Code,
                        badgeColor = Color(0xFF1D2230),
                        iconTint = Color(0xFF9EB5FF),
                        onClick = { uriHandler.openUriOrToast(KRYPTON_PR_URL, context) },
                    )
                    MochyContributeActionRow(
                        title = "Join Telegram @KryptonPlayer",
                        subtitle = "Community chat, builds & support",
                        iconRes = R.drawable.ic_telegram,
                        badgeColor = Color(0xFF152534),
                        iconTint = Color(0xFF64B5F6),
                        onClick = { uriHandler.openUriOrToast(KRYPTON_TELEGRAM_URL, context) },
                    )
                    MochyContributeActionRow(
                        title = "Share Krypton Player",
                        subtitle = "Spread the word with Android video lovers",
                        iconVector = Icons.Rounded.Share,
                        badgeColor = MochiSettingsColors.IconBadge,
                        iconTint = MochiSettingsColors.TextPrimary,
                        onClick = { shareKryptonApp(context = context, versionName = versionName) },
                    )
                }

                Spacer(Modifier.height(18.dp))

                // Compact source attribution footer crediting Mochy Music & upstream pillars
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MochiSettingsColors.Card,
                    border = BorderStroke(0.75.dp, MochiSettingsColors.Border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "UI & Open-Source Attribution",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MochiSettingsColors.TextPrimary,
                        )
                        Text(
                            text = "Settings Hub, Watching Stats & About design inspired by Mochy Music (realidkroo/Mochy-Music, GPL-3.0). Built on Next Player, mpv-android, mpvRx, FFmpeg & libass.",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MochiSettingsColors.TextSecondary,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MochiSettingsColors.Row,
                                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                                modifier = Modifier.clickable {
                                    uriHandler.openUriOrToast(MOCHY_MUSIC_REPO_URL, context)
                                },
                            ) {
                                Text(
                                    text = "Mochy Music · GPL-3.0",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MochiSettingsColors.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            if (onOpenCreditsSheet != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = MochiSettingsColors.Row,
                                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                                    modifier = Modifier.clickable {
                                        dismissSmoothly(afterDismiss = onOpenCreditsSheet)
                                    },
                                ) {
                                    Text(
                                        text = "All Credits",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MochiSettingsColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            } else if (onLibrariesClick != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = MochiSettingsColors.Row,
                                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                                    modifier = Modifier.clickable {
                                        dismissSmoothly(afterDismiss = onLibrariesClick)
                                    },
                                ) {
                                    Text(
                                        text = "Libraries",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MochiSettingsColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                MochyQuietPillButton(
                    text = "Done",
                    onClick = { dismissSmoothly() },
                )

                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/**
 * Full open-source credits modal bottom sheet adapted from Mochy Music v10.4.0's `CreditsSheetContent`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MochyCreditsModalSheet(
    onDismiss: () -> Unit,
    onLibrariesClick: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun dismissSmoothly(afterDismiss: (() -> Unit)? = null) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { cause ->
            onDismiss()
            if (cause == null) afterDismiss?.invoke()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MochiSettingsColors.Stage,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Credits & Attribution",
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.8).sp,
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "The open-source projects Krypton Player stands on",
                        fontSize = 13.sp,
                        color = MochiSettingsColors.TextSecondary,
                    )
                }
                IconButton(onClick = { dismissSmoothly() }) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = MochiSettingsColors.TextSecondary,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                items(KryptonUpstreamCredits, key = { it.id }) { credit ->
                    MochyCreditRowCard(
                        credit = credit,
                        onClick = { uriHandler.openUriOrToast(credit.url, context) },
                    )
                }

                item(key = "credits_open_libraries") {
                    MochyContributeActionRow(
                        title = "View All Open-Source Libraries",
                        subtitle = "Complete third-party dependency & license catalog",
                        iconVector = Icons.Rounded.Description,
                        badgeColor = MochiSettingsColors.IconBadge,
                        iconTint = MochiSettingsColors.TextPrimary,
                        onClick = {
                            dismissSmoothly(afterDismiss = onLibrariesClick)
                        },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            MochyQuietPillButton(
                text = "Done",
                onClick = { dismissSmoothly() },
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun MochyContributeActionRow(
    title: String,
    subtitle: String? = null,
    iconVector: ImageVector? = null,
    @DrawableRes iconRes: Int = 0,
    badgeColor: Color = MochiSettingsColors.IconBadge,
    iconTint: Color = MochiSettingsColors.TextPrimary,
    testTag: String = "",
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .mochyItemPress(interaction, pressedScale = 0.97f)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MochiSettingsColors.Row)
            .border(0.6.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(badgeColor),
        ) {
            when {
                iconRes != 0 -> Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
                iconVector != null -> Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.25).sp,
                color = MochiSettingsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        MochyArrowBadge()
    }
}

@Composable
internal fun MochyCreditRowCard(
    credit: AttributionCredit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .mochyItemPress(interaction, pressedScale = 0.98f)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MochiSettingsColors.Card)
            .border(0.75.dp, MochiSettingsColors.Border, RoundedCornerShape(18.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        MochyPersonAvatar(
            name = credit.name,
            avatarUrl = githubAvatarUrl(credit.githubUser),
            size = 42.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = credit.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.25).sp,
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MochiSettingsColors.IconBadge,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                ) {
                    Text(
                        text = credit.licenseTag,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = credit.subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MochiSettingsColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = Icons.Rounded.OpenInBrowser,
            contentDescription = null,
            tint = MochiSettingsColors.TextMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Overlapping circular avatar stack row adapted from Mochy Music v10.4.0's `AndMoreRow`.
 */
@Composable
internal fun MochyAvatarStackRow(
    avatars: List<Pair<String, String>>,
    title: String,
    subtitle: String? = null,
    countBadge: String? = null,
    trailingIcon: ImageVector = Icons.Rounded.ChevronRight,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val shown = avatars.take(5)
    val circleSize = 26.dp
    val step = 16.dp
    val stackWidth = circleSize + step * (shown.size - 1).coerceAtLeast(0)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .mochyItemPress(interaction, pressedScale = 0.975f)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MochiSettingsColors.Row)
            .border(0.6.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(18.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (shown.isNotEmpty()) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .width(stackWidth)
                    .height(circleSize),
            ) {
                shown.forEachIndexed { index, (name, url) ->
                    MochyPersonAvatar(
                        name = name,
                        avatarUrl = url,
                        size = circleSize,
                        modifier = Modifier
                            .offset(x = step * index)
                            .border(1.5.dp, MochiSettingsColors.Row, CircleShape),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = MochiSettingsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!countBadge.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = MochiSettingsColors.IconBadge,
                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
            ) {
                Text(
                    text = countBadge,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MochiSettingsColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f)),
        ) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = MochiSettingsColors.TextPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
internal fun MochyPersonAvatar(
    name: String,
    avatarUrl: String,
    size: Dp,
    modifier: Modifier = Modifier,
    @DrawableRes fallbackRes: Int? = null,
) {
    val initial = name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MochiSettingsColors.IconBadge),
    ) {
        Text(
            text = initial,
            fontSize = (size.value * 0.4f).sp,
            fontWeight = FontWeight.Bold,
            color = MochiSettingsColors.TextSecondary,
        )
        AsyncImage(
            model = avatarUrl,
            placeholder = fallbackRes?.let { painterResource(id = it) },
            error = fallbackRes?.let { painterResource(id = it) },
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
internal fun MochyArrowBadge(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f)),
    ) {
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
internal fun MochyQuietPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .mochyItemPress(interaction, pressedScale = 0.97f)
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(MochiSettingsColors.Row)
            .border(0.6.dp, MochiSettingsColors.BorderSubtle, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Text(
            text = text,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.25).sp,
            color = Color.White.copy(alpha = 0.56f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Subtle pulsing loading row placeholder adapted from Mochy Music v10.4.0's `DevRepoCards.kt`.
 */
@Composable
internal fun MochySkeletonRow(
    modifier: Modifier = Modifier,
    height: Dp = 54.dp,
) {
    val pulse by rememberInfiniteTransition(label = "mochy_skeleton").animateFloat(
        initialValue = 0.35f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "mochy_skeleton_pulse",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { alpha = pulse }
            .clip(RoundedCornerShape(16.dp))
            .background(MochiSettingsColors.Row),
    )
}
