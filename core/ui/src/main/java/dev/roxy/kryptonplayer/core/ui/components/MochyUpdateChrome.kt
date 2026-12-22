/*
 * Monochrome update sheet chrome, spinning VersionRing, changelog container,
 * install target card, and pill-filling download progress button adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/update/UpdateSheet.kt
 *   - ui/screens/update/UpdatePromptSheet.kt
 *   - ui/screens/update/VersionRing.kt
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.core.ui.components

import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import dev.roxy.kryptonplayer.core.ui.R as CoreUiR
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor

internal object MochyUpdateColors {
    val SheetBg = Color(0xFF0D0D10)
    val CardSurface = Color(0xFF1C1C1E)
    val ElevatedSurface = Color(0xFF282830)
    val ProgressFill = Color(0xFF444444)
    val IconDisc = Color(0xFFDADADA)
    val IconInk = Color(0xFF1C1C1E)
    val StableGreen = Color(0xFF9CF58A)
    val ErrorRed = Color(0xFFF07A70)
    val Muted = Color(0xFF8E8E93)
    val Hairline = Color.White.copy(alpha = 0.08f)
    val SoftText = Color(0xFF9A9A9A)
}

private const val RingScrollZoom = 0.42f
private const val RingMaxBlurRadius = 28f

@RequiresApi(Build.VERSION_CODES.S)
private fun createDecalRingBlur(radiusPx: Float): RenderEffect? {
    if (radiusPx <= 0.35f) return null
    return AndroidRenderEffect
        .createBlurEffect(radiusPx, radiusPx, Shader.TileMode.DECAL)
        .asComposeRenderEffect()
}

internal fun shortUpdateVersion(raw: String): String =
    raw.trim().removePrefix("v").removePrefix("V").substringBefore(' ').ifBlank { raw.trim() }

internal fun formatMochyUpdateBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

internal fun formatMochyUpdateSpeed(bytesPerSec: Long): String =
    if (bytesPerSec <= 0L) "" else "${formatMochyUpdateBytes(bytesPerSec)}/s"

internal fun formatUpdateEta(downloaded: Long, total: Long, speedBytesPerSec: Long): String {
    if (total <= 0L || speedBytesPerSec <= 0L || downloaded >= total) return ""
    val secs = ((total - downloaded) / speedBytesPerSec).coerceAtLeast(0L)
    return when {
        secs < 60L -> String.format(Locale.US, "ETA %02ds", secs)
        secs < 3600L -> String.format(Locale.US, "ETA %dm %02ds", secs / 60L, secs % 60L)
        else -> String.format(Locale.US, "ETA %dh %02dm", secs / 3600L, (secs % 3600L) / 60L)
    }
}

/**
 * Spinning concentric version ring drawn with text along a CCW path,
 * zooming, fading, and blurring away on API 31+ as the sheet scrolls.
 */
@Composable
internal fun MochyVersionRing(
    text: String,
    modifier: Modifier = Modifier,
    scrollProgress: () -> Float = { 0f },
    radius: Dp = 140.dp,
    band: Dp = 46.dp,
    ringColor: Color = Color.White.copy(alpha = 0.08f),
    textColor: Color = Color.White.copy(alpha = 0.30f),
    turnMillis: Int = 26_000,
) {
    val latestProgress = rememberUpdatedState(scrollProgress)
    val spinning by remember { derivedStateOf { latestProgress.value() < 0.99f } }
    val turn = if (spinning) {
        rememberInfiniteTransition(label = "kryptonVersionRing").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(turnMillis, easing = LinearEasing), RepeatMode.Restart),
            label = "kryptonVersionRingTurn",
        ).value
    } else {
        0f
    }

    Box(
        modifier
            .size(radius * 2)
            .graphicsLayer {
                val p = latestProgress.value().coerceIn(0f, 1f)
                val eased = p * p * (3f - 2f * p)
                val scale = 1f + RingScrollZoom * eased
                scaleX = scale
                scaleY = scale
                translationY = -p * 72.dp.toPx()
                val fade = 1f - eased
                alpha = fade
                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p > 0.005f && fade > 0.01f) {
                    createDecalRingBlur(RingMaxBlurRadius * eased)
                } else {
                    null
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = turn }
                .drawWithCache {
                    val bandPx = band.toPx()
                    val mid = radius.toPx() - bandPx / 2f
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = textColor.toArgb()
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        textSize = bandPx * 0.46f
                    }
                    val path = Path().apply {
                        addCircle(size.width / 2f, size.height / 2f, mid, Path.Direction.CCW)
                    }
                    val circumference = (2 * PI * mid).toFloat()
                    val unit = "$text  ·  "
                    val repeats = floor(circumference / paint.measureText(unit)).toInt().coerceAtLeast(1)
                    val step = circumference / repeats
                    val caps = Rect().also { paint.getTextBounds("K", 0, 1, it) }
                    val lift = caps.height() / 2f
                    onDrawBehind {
                        drawCircle(ringColor, radius = mid, style = Stroke(bandPx))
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

/** Monochrome circular or rounded-square Krypton scalloped brand emblem badge. */
@Composable
internal fun MochyUpdateBrandBadge(
    size: Dp = 84.dp,
    circular: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val shape = if (circular) CircleShape else RoundedCornerShape(22.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MochyUpdateColors.CardSurface)
            .border(0.75.dp, Color.White.copy(alpha = 0.08f), shape),
    ) {
        Icon(
            painter = painterResource(id = CoreUiR.drawable.ic_launcher_monochrome),
            contentDescription = "Krypton Player",
            tint = Color.White,
            modifier = Modifier.size(size * 0.56f),
        )
    }
}

/** Renders the installed application icon bitmap, falling back to the scalloped monochrome emblem. */
@Composable
internal fun MochyUpdateAppIconImage(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val icon = remember(context) {
        runCatching {
            context.packageManager
                .getApplicationIcon(context.packageName)
                .toBitmap(width = 192, height = 192)
                .asImageBitmap()
        }.getOrNull()
    }

    if (icon != null) {
        Image(bitmap = icon, contentDescription = null, modifier = modifier)
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.background(MochyUpdateColors.ElevatedSurface),
        ) {
            Icon(
                painter = painterResource(id = CoreUiR.drawable.ic_launcher_monochrome),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.fillMaxSize(0.62f),
            )
        }
    }
}

/** Outlined monochrome / stable-green channel pill tag. */
@Composable
internal fun MochyUpdateTagPill(
    label: String,
    accentColor: Color = Color.White.copy(alpha = 0.85f),
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = label,
        transitionSpec = {
            (scaleIn(spring(dampingRatio = 0.55f, stiffness = 500f), initialScale = 0.65f) + fadeIn())
                .togetherWith(scaleOut(targetScale = 0.65f) + fadeOut())
        },
        label = "updateTagPill",
        modifier = modifier,
    ) { text ->
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(accentColor.copy(alpha = 0.14f))
                .border(0.75.dp, accentColor.copy(alpha = 0.36f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = text,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = accentColor,
                maxLines = 1,
            )
        }
    }
}

/** Exact Mochy `TO BE INSTALLED` APK target card. */
@Composable
internal fun MochyUpdateTargetCard(
    fileName: String,
    packageName: String,
    fileSizeBytes: Long,
    abiBadge: String? = null,
    isRecommended: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val clickableMod = if (onClick != null) {
        Modifier
            .bouncyPress(0.98f)
            .clickable(onClick = onClick)
    } else {
        Modifier
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MochyUpdateColors.CardSurface)
            .border(
                width = 0.75.dp,
                color = if (isRecommended) Color.White.copy(alpha = 0.16f) else MochyUpdateColors.Hairline,
                shape = RoundedCornerShape(18.dp),
            )
            .then(clickableMod)
            .padding(14.dp),
    ) {
        MochyUpdateAppIconImage(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = fileName.ifBlank { "app-arm64-v8a-release.apk" },
                fontFamily = JioHotstarFontFamily,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append(packageName)
                    if (fileSizeBytes > 0L) {
                        append(" · ")
                        append(formatMochyUpdateBytes(fileSizeBytes))
                    }
                },
                fontFamily = JioHotstarFontFamily,
                color = MochyUpdateColors.SoftText,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!abiBadge.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            MochyUpdateTagPill(
                label = if (isRecommended) "$abiBadge ★" else abiBadge,
                accentColor = if (isRecommended) MochyUpdateColors.StableGreen else Color.White.copy(alpha = 0.78f),
            )
        }
    }
}

/**
 * Exact Mochy `PromptButton`: `56.dp` capsule (`#1C1C1E`) with an animated
 * left-to-right progress fill (`#444444`) while downloading or verifying.
 */
@Composable
internal fun MochyUpdatePillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    dimmed: Boolean = false,
    progress: Float = 0f,
    indeterminate: Boolean = false,
    highlightWhite: Boolean = false,
    trailingCancel: (() -> Unit)? = null,
) {
    val clampedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160),
        label = "mochyUpdatePillProgress",
    )
    val containerColor = when {
        highlightWhite && enabled && !dimmed -> Color.White
        else -> MochyUpdateColors.CardSurface
    }
    val textColor = when {
        highlightWhite && enabled && !dimmed -> MochyUpdateColors.SheetBg
        dimmed -> Color.White.copy(alpha = 0.42f)
        else -> Color.White
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .height(54.dp)
                .clip(CircleShape)
                .background(containerColor)
                .border(
                    width = 0.75.dp,
                    color = if (highlightWhite && enabled && !dimmed) Color.Transparent else MochyUpdateColors.Hairline,
                    shape = CircleShape,
                )
                .bouncyPress(if (enabled) 0.97f else 1f)
                .clickable(
                    enabled = enabled,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
        ) {
            if (clampedProgress > 0f && !highlightWhite) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .fillMaxWidth(fraction = clampedProgress)
                        .background(MochyUpdateColors.ProgressFill),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 18.dp),
            ) {
                if (indeterminate) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        strokeCap = StrokeCap.Round,
                        color = textColor,
                        trackColor = textColor.copy(alpha = 0.22f),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = label,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = textColor.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (trailingCancel != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MochyUpdateColors.CardSurface)
                    .border(0.75.dp, MochyUpdateColors.ErrorRed.copy(alpha = 0.28f), CircleShape)
                    .bouncyPress(0.92f)
                    .clickable(onClick = trailingCancel),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Cancel download",
                    tint = MochyUpdateColors.ErrorRed,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Exact Mochy `UpdateStatusCard` showing large version readout & pill action button. */
@Composable
internal fun MochyUpdateStatusCard(
    eyebrow: String,
    bigValue: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    pulsing: Boolean = false,
) {
    val pulseAlpha = if (pulsing) {
        rememberInfiniteTransition(label = "mochyUpdateStatusPulse").animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "mochyUpdateStatusAlpha",
        ).value
    } else {
        1f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MochyUpdateColors.CardSurface)
            .border(0.75.dp, MochyUpdateColors.Hairline, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        AnimatedContent(
            targetState = Triple(eyebrow, bigValue, actionLabel),
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(spring(dampingRatio = 0.82f, stiffness = 400f)) { it / 4 })
                    .togetherWith(fadeOut(tween(120)))
                    .using(SizeTransform(clip = false))
            },
            label = "mochyUpdateStatusContent",
        ) { (title, big, action) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MochyUpdateColors.SoftText,
                        letterSpacing = (-0.3).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = big,
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 36.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = (-1.6).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer { alpha = pulseAlpha },
                    )
                }
                if (!action.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = action,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = 0.6.sp,
                        modifier = Modifier
                            .bouncyPress(0.95f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .clickable(onClick = onAction)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

/** Exact Mochy `ActionRow` (`56.dp`, `#1C1C1E`, `28.dp` `#DADADA` disc). */
@Composable
internal fun MochyUpdateActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
    spinning: Boolean = false,
) {
    val contentAlpha = if (enabled) 1f else 0.42f
    val spin = remember { Animatable(0f) }
    LaunchedEffect(spinning) {
        if (spinning) {
            while (true) {
                spin.animateTo(spin.value + 360f, tween(900, easing = LinearEasing))
            }
        } else {
            val rest = ceil(spin.value / 360f) * 360f
            spin.animateTo(rest, spring(dampingRatio = 0.7f, stiffness = 300f))
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MochyUpdateColors.CardSurface.copy(alpha = if (enabled) 1f else 0.6f))
            .bouncyPress(if (enabled) 0.97f else 1f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .graphicsLayer { alpha = contentAlpha }
                .size(28.dp)
                .clip(CircleShape)
                .background(MochyUpdateColors.IconDisc),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MochyUpdateColors.IconInk,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = spin.value },
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            color = Color.White.copy(alpha = contentAlpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!hint.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = hint,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.44f),
            )
        }
    }
}
