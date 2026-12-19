package dev.roxy.kryptonplayer.settings.screens.discord

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.data.discord.DiscordAuthManager
import dev.roxy.kryptonplayer.core.data.discord.DiscordAuthMode
import dev.roxy.kryptonplayer.core.data.discord.DiscordLoginState
import dev.roxy.kryptonplayer.core.data.discord.PresenceButtonConfig
import dev.roxy.kryptonplayer.core.data.discord.PresenceButtonTarget
import dev.roxy.kryptonplayer.core.data.discord.PresenceConnection
import dev.roxy.kryptonplayer.core.data.discord.PresenceDiagnostics
import dev.roxy.kryptonplayer.core.data.discord.PresenceFormatter
import dev.roxy.kryptonplayer.core.data.discord.PresenceImage
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Monochrome obsidian frosted glass palette matching Telegram Cloud & Mochi surfaces. */
internal object DiscordColors {
    val Canvas = Color(0xFF000000)
    val Card = Color(0xD9111216)
    val CardTopSheen = Color(0xE6181A22)
    val ToggleCard = Color(0xE016181F)
    val Field = Color(0xFF0B0C10)
    val FieldSelected = Color(0xFF252832)
    val Profile = Color(0xE00C0D12)
    val Activity = Color(0xE8171920)
    val Cover = Color(0xFF090A0D)
    val Banner = Color(0xFF262832)
    val Border = Color.White.copy(alpha = 0.08f)
    val BorderStrong = Color.White.copy(alpha = 0.14f)
    val Divider = Color.White.copy(alpha = 0.06f)
    val Primary = Color(0xFFF4F5F8)
    val Secondary = Color(0xFF9499A7)
    val Hint = Color(0xFF6B707D)
    val ButtonPrimaryFill = Color(0xFFF4F5F8)
    val ButtonPrimaryInk = Color(0xFF0B0C10)
    val BadgeBg = Color(0xFF1F222B)
    val OnlineGreen = Color(0xFF4ADE80)
    val WarningAmber = Color(0xFFFBBF24)
    val ErrorRose = Color(0xFFFB7185)
    val MutedDot = Color(0xFF6B707D)
}

private val CardShape = RoundedCornerShape(20.dp)
private val FieldHeight = 38.dp
private val SliderLabelWidth = 52.dp
private const val UnfoldMs = 280
private const val DiscordDevPortalUrl = "https://discord.com/developers/applications"

/**
 * Smooth animated text transition with fade + slide + scale and a subtle transient focus blur
 * on Android 12+ (`Build.VERSION_CODES.S`), degrading gracefully on older Android versions.
 */
@Composable
internal fun BlurredAnimatedText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = null,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign? = null,
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (fadeIn(tween(240, easing = MochyMotion.EaseOut)) +
                slideInVertically(tween(260, easing = MochyMotion.EaseOut)) { it / 3 } +
                scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = MochyMotion.EaseOut))) togetherWith
                (fadeOut(tween(150)) +
                    slideOutVertically(tween(180)) { -it / 4 } +
                    scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
        },
        modifier = modifier,
        label = "discord_blurred_text",
    ) { slotText ->
        val blurDp by transition.animateDp(
            transitionSpec = { tween(durationMillis = 220, easing = MochyMotion.EaseOut) },
            label = "discord_text_blur_dp",
        ) { state ->
            if (state == EnterExitState.Visible) 0.dp else 3.5.dp
        }
        val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.1.dp) {
            Modifier.blur(blurDp)
        } else {
            Modifier
        }
        Text(
            text = slotText,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            lineHeight = lineHeight,
            fontFamily = fontFamily,
            maxLines = maxLines,
            overflow = overflow,
            textAlign = textAlign,
            modifier = blurMod,
        )
    }
}

/** Pulsing monochrome-harmonized status dot matching Telegram Cloud's Ready badge. */
@Composable
internal fun StatusIndicatorDot(
    color: Color,
    pulse: Boolean,
    modifier: Modifier = Modifier,
    size: Int = 8,
) {
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(280, easing = MochyMotion.EaseOut),
        label = "discord_status_dot_color",
    )
    val infinite = rememberInfiniteTransition(label = "discord_dot_pulse")
    val haloScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 2.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_250, easing = MochyMotion.EaseOut),
            repeatMode = RepeatMode.Restart,
        ),
        label = "discord_dot_halo_scale",
    )
    val haloAlpha by infinite.animateFloat(
        initialValue = 0.42f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_250, easing = MochyMotion.EaseOut),
            repeatMode = RepeatMode.Restart,
        ),
        label = "discord_dot_halo_alpha",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size((size + 8).dp),
    ) {
        if (pulse) {
            Box(
                modifier = Modifier
                    .size(size.dp)
                    .graphicsLayer {
                        scaleX = haloScale
                        scaleY = haloScale
                        alpha = haloAlpha
                    }
                    .clip(CircleShape)
                    .background(animatedColor),
            )
        }
        Box(
            modifier = Modifier
                .size(size.dp)
                .clip(CircleShape)
                .background(animatedColor),
        )
    }
}

@Composable
internal fun DiscordSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = DiscordColors.Secondary.copy(alpha = 0.85f),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        modifier = modifier.padding(start = 6.dp, top = 22.dp, bottom = 10.dp),
    )
}

@Composable
internal fun DiscordCard(
    modifier: Modifier = Modifier,
    color: Color = DiscordColors.Card,
    borderColor: Color = DiscordColors.Border,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        DiscordColors.CardTopSheen.copy(alpha = color.alpha),
                        color,
                        DiscordColors.Field.copy(alpha = (color.alpha * 0.96f).coerceAtMost(0.95f)),
                    ),
                ),
            )
            .border(0.75.dp, borderColor, CardShape)
            .padding(horizontal = 15.dp, vertical = 14.dp),
        content = content,
    )
}

@Composable
internal fun DiscordCardTitle(text: String) {
    Text(
        text = text,
        color = DiscordColors.Primary,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
internal fun DiscordSwitchCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    DiscordCard(
        modifier = Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.48f },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (enabled) Modifier.clickable { onCheckedChange(!checked) } else Modifier,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            ) {
                DiscordCardTitle(title)
                Text(
                    text = description,
                    color = DiscordColors.Secondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            MochiSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        }
    }
}

/**
 * Collapsible zero-secret Live Gateway Diagnostics panel + instant Test / Send Status button
 * and one-tap Shareable Report copy so users can confirm Discord RPC health right in-app.
 */
@Composable
internal fun DiscordDiagnosticsCard(
    diagnostics: PresenceDiagnostics,
    connection: PresenceConnection,
    signedIn: Boolean,
    enabled: Boolean,
    onSendTest: () -> Unit,
    initiallyExpanded: Boolean = false,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val chevronTurn by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(UnfoldMs, easing = MochyMotion.EaseOut),
        label = "diag_chevron",
    )

    val hasIssue = diagnostics.hasMissingSocialScopeWarning ||
        !diagnostics.lastError.isNullOrBlank() ||
        diagnostics.gatewayState.startsWith("Closed") ||
        diagnostics.gatewayState.startsWith("Offline") ||
        diagnostics.gatewayState.startsWith("Auth missing")

    val (dotColor, shouldPulse) = when {
        diagnostics.hasMissingSocialScopeWarning || hasIssue -> DiscordColors.ErrorRose to false
        connection == PresenceConnection.LIVE -> DiscordColors.OnlineGreen to true
        connection == PresenceConnection.CONNECTING || connection == PresenceConnection.RETRYING ->
            DiscordColors.WarningAmber to true
        else -> DiscordColors.MutedDot to false
    }

    val scopeText = when {
        diagnostics.authMode == null -> "None (signed out)"
        diagnostics.grantedScopes.isNullOrBlank() -> "Unknown (pasted token)"
        diagnostics.hasSocialPresenceScope -> "OK • social_layer_presence"
        else -> "Missing sdk.social_layer_presence"
    }
    val scopeColor = when {
        diagnostics.hasMissingSocialScopeWarning -> DiscordColors.ErrorRose
        diagnostics.hasSocialPresenceScope -> DiscordColors.OnlineGreen
        else -> DiscordColors.Secondary
    }
    val authModeLabel = when (diagnostics.authMode) {
        DiscordAuthMode.OAUTH_BEARER -> "OAuth2 Bearer"
        DiscordAuthMode.DIRECT_TOKEN -> "Direct Token"
        null -> "Signed out"
    }
    val sendText = when (val accepted = diagnostics.lastSendAccepted) {
        true -> diagnostics.lastSentAtMs?.let { "Accepted • ${formatRelativeAge(it)}" } ?: "Accepted"
        false -> diagnostics.lastSentAtMs?.let { "Rejected • ${formatRelativeAge(it)}" } ?: "Rejected"
        null -> "Never"
    }

    val borderColor = if (diagnostics.hasMissingSocialScopeWarning) {
        DiscordColors.ErrorRose.copy(alpha = 0.35f)
    } else {
        DiscordColors.Border
    }

    DiscordCard(borderColor = borderColor) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
        ) {
            StatusIndicatorDot(color = dotColor, pulse = shouldPulse, size = 7)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                DiscordCardTitle("Live Gateway Diagnostics")
                BlurredAnimatedText(
                    text = diagnostics.gatewayState,
                    color = if (hasIssue) DiscordColors.ErrorRose else DiscordColors.Secondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse diagnostics" else "Expand diagnostics",
                tint = DiscordColors.Primary.copy(alpha = 0.85f),
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = chevronTurn },
            )
        }

        AnimatedVisibility(
            visible = diagnostics.hasMissingSocialScopeWarning,
            enter = expandVertically(spring(dampingRatio = 0.88f, stiffness = 460f)) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(140)),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DiscordColors.ErrorRose.copy(alpha = 0.12f))
                    .border(0.75.dp, DiscordColors.ErrorRose.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 11.dp, vertical = 9.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = DiscordColors.ErrorRose,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Discord did not grant sdk.social_layer_presence. Enable Discord Social SDK → Getting Started in Developer Portal, then sign out and sign in again.",
                    color = DiscordColors.Primary.copy(alpha = 0.92f),
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val canTest = signedIn && enabled
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(if (canTest) DiscordColors.ButtonPrimaryFill else DiscordColors.FieldSelected)
                    .border(
                        0.75.dp,
                        if (canTest) Color.Transparent else DiscordColors.Border,
                        CircleShape,
                    )
                    .clickable(onClick = onSendTest),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = if (canTest) DiscordColors.ButtonPrimaryInk else DiscordColors.Secondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Send Status Now",
                        color = if (canTest) DiscordColors.ButtonPrimaryInk else DiscordColors.Secondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(DiscordColors.Field)
                    .border(0.75.dp, DiscordColors.Border, CircleShape)
                    .clickable {
                        clipboard.setText(AnnotatedString(diagnostics.toShareableReport()))
                        Toast.makeText(context, "Diagnostics copied (zero secrets)", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy diagnostics",
                        tint = DiscordColors.Primary.copy(alpha = 0.85f),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Copy",
                        color = DiscordColors.Primary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 500f)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(220)) + fadeOut(tween(130)),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DiscordColors.Field)
                    .border(0.75.dp, DiscordColors.Border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                DiagnosticRow(
                    label = "Client ID",
                    value = if (diagnostics.clientIdConfigured) "Set (${diagnostics.clientIdMasked})" else "Not configured",
                    valueColor = if (diagnostics.clientIdConfigured) DiscordColors.Primary else DiscordColors.WarningAmber,
                )
                DiagnosticRow(label = "Auth Mode", value = authModeLabel)
                DiagnosticRow(label = "Scopes", value = scopeText, valueColor = scopeColor)
                HorizontalDivider(thickness = 0.6.dp, color = DiscordColors.Divider)
                DiagnosticRow(
                    label = "Gateway",
                    value = diagnostics.gatewayState,
                    valueColor = when {
                        diagnostics.gatewayState == "READY" -> DiscordColors.OnlineGreen
                        hasIssue -> DiscordColors.ErrorRose
                        else -> DiscordColors.Primary
                    },
                )
                DiagnosticRow(label = "Last Send", value = sendText)
                DiagnosticRow(label = "Assets", value = diagnostics.lastAssetStatus)
                DiagnosticRow(label = "Thumbnail", value = diagnostics.thumbnailStatus)
                DiagnosticRow(label = "Playback", value = diagnostics.playbackSeen)
                diagnostics.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                    HorizontalDivider(thickness = 0.6.dp, color = DiscordColors.Divider)
                    DiagnosticRow(
                        label = "Last Error",
                        value = err,
                        valueColor = DiscordColors.ErrorRose,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    valueColor: Color = DiscordColors.Primary,
    maxLines: Int = 1,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            color = DiscordColors.Secondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(74.dp),
        )
        BlurredAnimatedText(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            maxLines = maxLines,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun formatRelativeAge(timestampMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 5L -> "just now"
        diffSec < 60L -> "${diffSec}s ago"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        else -> "${diffSec / 3600L}h ago"
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        color = DiscordColors.Secondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
    )
}

@Composable
internal fun DiscordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    isSecret: Boolean = false,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        textStyle = TextStyle(
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = DiscordColors.Primary,
        ),
        cursorBrush = SolidColor(DiscordColors.Primary),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FieldHeight)
                    .clip(CircleShape)
                    .background(DiscordColors.Field)
                    .border(0.75.dp, DiscordColors.Border, CircleShape)
                    .padding(horizontal = 16.dp),
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = hint,
                        color = DiscordColors.Hint,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                inner()
            }
        },
    )
}

@Composable
internal fun DiscordTextCard(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    hint: String = "Hidden",
) {
    DiscordCard {
        DiscordCardTitle(title)
        Spacer(Modifier.height(10.dp))
        DiscordTextField(value = value, onValueChange = onValueChange, hint = hint)
    }
}

/** Pill dropdown that unfolds downward into its own option rows (exact Mochy interaction). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun <T> DiscordDropdown(
    selected: T,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    optionIcon: (@Composable (T) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val chevronTurn by animateFloatAsState(if (open) 180f else 0f, tween(UnfoldMs), label = "discord_dropdown_chevron")
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(open) {
        if (open) {
            delay(UnfoldMs.toLong())
            runCatching { bringIntoView.bringIntoView() }
        }
    }
    val shape = RoundedCornerShape(FieldHeight / 2)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoView)
            .clip(shape)
            .background(DiscordColors.Field)
            .border(0.75.dp, DiscordColors.Border, shape),
    ) {
        DropdownRow(
            text = label(selected),
            leadingIcon = optionIcon?.let { iconFn -> { iconFn(selected) } },
            color = if (open) DiscordColors.Primary else DiscordColors.Secondary,
            onClick = { open = !open },
        ) {
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (open) "Close" else "Open",
                tint = DiscordColors.Primary,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = chevronTurn },
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(180, delayMillis = 60)),
            exit = shrinkVertically(tween(UnfoldMs), shrinkTowards = Alignment.Top) + fadeOut(tween(140)),
        ) {
            Column(Modifier.padding(bottom = 4.dp)) {
                options.forEach { option ->
                    DropdownRow(
                        text = label(option),
                        leadingIcon = optionIcon?.let { iconFn -> { iconFn(option) } },
                        color = DiscordColors.Primary,
                        highlighted = option == selected,
                        onClick = {
                            open = false
                            if (option != selected) onSelect(option)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DropdownRow(
    text: String,
    leadingIcon: (@Composable () -> Unit)?,
    color: Color,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    trailing: (@Composable BoxScope.() -> Unit)? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(FieldHeight)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(CircleShape)
            .background(if (highlighted) DiscordColors.FieldSelected else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = color,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.let { Box(Modifier.align(Alignment.CenterEnd), content = it) }
    }
}

/**
 * Step-by-step Discord sign-in guide rendered inline in monochrome obsidian glass style
 * so users immediately understand both OAuth2 browser login and direct token login.
 */
@Composable
internal fun DiscordHowToLoginCard(
    clientId: String,
    onClientIdChange: (String) -> Unit,
    hasBuiltInClientId: Boolean,
    redirectUri: String = DiscordAuthManager.CUSTOM_CALLBACK_URI,
    loginState: DiscordLoginState,
    onStartOAuth: (String) -> Unit,
    onConnectToken: (String) -> Unit,
    initiallyExpanded: Boolean,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    var method by remember { mutableStateOf(0) } // 0 = Browser OAuth (recommended), 1 = Token
    var tokenInput by remember { mutableStateOf("") }
    val chevronTurn by animateFloatAsState(if (expanded) 180f else 0f, tween(UnfoldMs), label = "howto_chevron")
    val isBusy = loginState == DiscordLoginState.Finishing

    DiscordCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
        ) {
            Column(modifier = Modifier.weight(1f)) {
                DiscordCardTitle(
                    if (hasBuiltInClientId) "How sign-in works / Other options" else "How to sign in with Discord",
                )
                Text(
                    text = if (hasBuiltInClientId) {
                        "Tap the button above, or switch to your own App ID / token"
                    } else {
                        "Follow 3 quick steps to connect your Discord account safely"
                    },
                    color = DiscordColors.Secondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = DiscordColors.Primary,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = chevronTurn },
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 500f)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(240)) + fadeOut(tween(130)),
        ) {
            Column(modifier = Modifier.padding(top = 14.dp)) {
                DiscordSegmented(
                    options = listOf(0, 1),
                    selected = method,
                    label = { if (it == 0) "Browser Login" else "Paste Token" },
                    onSelect = { method = it },
                )

                Spacer(Modifier.height(14.dp))

                AnimatedContent(
                    targetState = method,
                    transitionSpec = {
                        (fadeIn(tween(220, easing = MochyMotion.EaseOut)) +
                            slideInVertically(tween(240, easing = MochyMotion.EaseOut)) { it / 12 }) togetherWith
                            fadeOut(tween(140))
                    },
                    label = "howto_method_switch",
                ) { activeMethod ->
                    Column {
                        if (activeMethod == 0) {
                            GuideStepRow(
                                step = "1",
                                text = "Open Discord Developer Portal, tap New Application, and copy its Application ID.",
                            )
                            Spacer(Modifier.height(8.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                                    .clip(CircleShape)
                                    .background(DiscordColors.Field)
                                    .border(0.75.dp, DiscordColors.Border, CircleShape)
                                    .clickable {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(DiscordDevPortalUrl))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }.onFailure {
                                            Toast.makeText(context, "No browser found to open Discord Portal.", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = DiscordColors.Primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "Open Discord Developer Portal",
                                        color = DiscordColors.Primary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            GuideStepRow(
                                step = "2",
                                text = "In OAuth2 → Redirects add this exact URI, turn ON Public Client, and enable Discord Social SDK → Getting Started:",
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                                    .clip(CircleShape)
                                    .background(DiscordColors.Field)
                                    .border(0.75.dp, DiscordColors.Border, CircleShape)
                                    .clickable {
                                        clipboard.setText(AnnotatedString(redirectUri))
                                        Toast.makeText(context, "Redirect URI copied!", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 14.dp),
                            ) {
                                Text(
                                    text = redirectUri,
                                    color = DiscordColors.Primary.copy(alpha = 0.90f),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy redirect URI",
                                    tint = DiscordColors.Primary.copy(alpha = 0.78f),
                                    modifier = Modifier.size(15.dp),
                                )
                            }

                            Spacer(Modifier.height(12.dp))
                            GuideStepRow(
                                step = "3",
                                text = "Paste your Application ID below and tap Continue in Browser:",
                            )
                            Spacer(Modifier.height(8.dp))
                            DiscordTextField(
                                value = clientId,
                                onValueChange = { onClientIdChange(it.filter(Char::isDigit)) },
                                hint = "e.g. 1234567890123456789",
                            )
                            Spacer(Modifier.height(10.dp))
                            val canLaunch = clientId.trim().length >= 10 && !isBusy
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clip(CircleShape)
                                    .background(if (canLaunch) DiscordColors.ButtonPrimaryFill else DiscordColors.FieldSelected)
                                    .clickable(enabled = canLaunch) { onStartOAuth(clientId.trim()) },
                            ) {
                                BlurredAnimatedText(
                                    text = when {
                                        loginState == DiscordLoginState.InBrowser -> "Waiting for Discord… Tap to retry"
                                        isBusy -> "Signing in…"
                                        else -> "Continue in Discord Browser"
                                    },
                                    color = if (canLaunch) DiscordColors.ButtonPrimaryInk else DiscordColors.Secondary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        } else {
                            Text(
                                text = "Already have a Discord OAuth access token or RPC token? Paste it below. Krypton verifies it directly with discord.com and stores it only on your device.",
                                color = DiscordColors.Secondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                            Spacer(Modifier.height(10.dp))
                            DiscordTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it },
                                hint = "Paste Discord token",
                                isSecret = true,
                            )
                            Spacer(Modifier.height(10.dp))
                            val canSubmit = tokenInput.trim().length >= 20 && !isBusy
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clip(CircleShape)
                                    .background(if (canSubmit) DiscordColors.ButtonPrimaryFill else DiscordColors.FieldSelected)
                                    .clickable(enabled = canSubmit) { onConnectToken(tokenInput) },
                            ) {
                                BlurredAnimatedText(
                                    text = if (isBusy) "Verifying with Discord…" else "Verify & Log in",
                                    color = if (canSubmit) DiscordColors.ButtonPrimaryInk else DiscordColors.Secondary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideStepRow(
    step: String,
    text: String,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
                .border(0.6.dp, DiscordColors.BorderStrong, CircleShape),
        ) {
            Text(
                text = step,
                color = DiscordColors.Primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = text,
            color = DiscordColors.Primary.copy(alpha = 0.86f),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun DiscordImageSourceCard(
    title: String,
    selected: PresenceImage,
    options: List<PresenceImage>,
    onSelect: (PresenceImage) -> Unit,
    customPicture: String = "",
    onCustomPictureChange: (String) -> Unit = {},
    onPickCustom: () -> Unit = {},
) {
    DiscordCard {
        DiscordCardTitle(title)
        Spacer(Modifier.height(10.dp))
        DiscordDropdown(
            selected = selected,
            options = options,
            label = { image ->
                when (image) {
                    PresenceImage.OFF -> "Turn it off"
                    PresenceImage.ARTWORK -> "Video / poster artwork"
                    PresenceImage.APP_LOGO -> "Krypton logo"
                    PresenceImage.PLAYBACK_STATUS -> "Playback status"
                    PresenceImage.CUSTOM -> "Your own picture"
                }
            },
            onSelect = onSelect,
        )
        AnimatedVisibility(
            visible = selected == PresenceImage.CUSTOM,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 500f)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(220)) + fadeOut(tween(130)),
        ) {
            Column {
                CustomPictureRow(
                    picture = customPicture,
                    onPictureUrlChange = onCustomPictureChange,
                    onPick = onPickCustom,
                )
            }
        }
    }
}

@Composable
private fun CustomPictureRow(
    picture: String,
    onPictureUrlChange: (String) -> Unit,
    onPick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 12.dp),
    ) {
        AsyncImage(
            model = picture.takeIf { it.isNotBlank() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DiscordColors.Field)
                .border(0.75.dp, DiscordColors.Border, RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(CircleShape)
                .background(DiscordColors.Field)
                .border(0.75.dp, DiscordColors.Border, CircleShape)
                .clickable(onClick = onPick),
        ) {
            BlurredAnimatedText(
                text = if (picture.isBlank()) "Choose a picture" else "Change picture",
                color = DiscordColors.Primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    DiscordTextField(
        value = picture,
        onValueChange = onPictureUrlChange,
        hint = "Or paste an HTTPS image link",
    )
    Text(
        text = "Discord displays public web image links on your friends' devices. Local gallery picks are automatically uploaded via uguu/catbox.",
        color = DiscordColors.Secondary,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

@Composable
internal fun DiscordButtonCard(
    title: String,
    button: PresenceButtonConfig,
    onChange: (PresenceButtonConfig) -> Unit,
) {
    DiscordCard {
        DiscordCardTitle(title)
        FieldLabel("Label")
        DiscordTextField(
            value = button.text,
            onValueChange = { onChange(button.copy(text = it)) },
            hint = "No button",
        )
        FieldLabel("Opens")
        DiscordDropdown(
            selected = button.target,
            options = PresenceButtonTarget.entries,
            label = { it.label },
            onSelect = { onChange(button.copy(target = it)) },
            optionIcon = { target ->
                val icon = when (target) {
                    PresenceButtonTarget.GITHUB -> Icons.Rounded.Code
                    PresenceButtonTarget.WEBSITE -> Icons.Rounded.Language
                    PresenceButtonTarget.TELEGRAM -> null
                    PresenceButtonTarget.TMDB_SEARCH -> Icons.Rounded.Movie
                    PresenceButtonTarget.IMDB_SEARCH -> Icons.Rounded.Star
                }
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = DiscordColors.Primary.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Icon(
                        painter = painterResource(id = NextIcons.TelegramMonochrome),
                        contentDescription = null,
                        tint = DiscordColors.Primary.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            },
        )
    }
}

/** Pill segmented selector with animated obsidian selection state. */
@Composable
internal fun <T> DiscordSegmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(CircleShape)
            .background(DiscordColors.Field)
            .border(0.75.dp, DiscordColors.Border, CircleShape)
            .padding(4.dp),
    ) {
        options.forEachIndexed { index, option ->
            if (index > 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .height(12.dp)
                        .background(
                            Color.White.copy(
                                alpha = if (option == selected || options[index - 1] == selected) 0f else 0.2f,
                            ),
                        ),
                )
            }
            val isSelected = option == selected
            val pillBg by animateColorAsState(
                targetValue = if (isSelected) DiscordColors.FieldSelected else Color.Transparent,
                animationSpec = tween(220, easing = MochyMotion.EaseOut),
                label = "discord_seg_bg",
            )
            val labelColor by animateColorAsState(
                targetValue = if (isSelected) DiscordColors.Primary else DiscordColors.Secondary,
                animationSpec = tween(220, easing = MochyMotion.EaseOut),
                label = "discord_seg_text",
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(pillBg)
                    .clickable { onSelect(option) },
            ) {
                Text(
                    text = label(option),
                    color = labelColor,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Thin white step slider with floating monospace readout riding above the fill (exact Mochy look). */
@Composable
internal fun DiscordStepSlider(
    value: Int,
    values: List<Int>,
    label: (Int) -> String,
    onValueChange: (Int) -> Unit,
) {
    val latest by rememberUpdatedState(onValueChange)
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp),
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val lastIndex = values.lastIndex.coerceAtLeast(1)

        fun valueAt(x: Float): Int {
            val fraction = (x / widthPx).coerceIn(0f, 1f)
            return values[(fraction * lastIndex).roundToInt().coerceIn(0, values.lastIndex)]
        }

        val fraction = values.indexOf(value).coerceAtLeast(0).toFloat() / lastIndex
        val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = DiscordColors.Secondary)

        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .pointerInput(widthPx, values) { detectTapGestures { latest(valueAt(it.x)) } }
                .pointerInput(widthPx, values) {
                    detectHorizontalDragGestures { change, _ -> latest(valueAt(change.position.x)) }
                }
                .drawBehind {
                    val y = size.height - 6.dp.toPx()
                    val thickness = 3.dp.toPx()
                    val radius = CornerRadius(thickness / 2)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.16f),
                        topLeft = Offset(0f, y - thickness / 2),
                        size = Size(size.width, thickness),
                        cornerRadius = radius,
                    )
                    drawRoundRect(
                        color = DiscordColors.Primary,
                        topLeft = Offset(0f, y - thickness / 2),
                        size = Size(size.width * fraction.coerceAtLeast(0.02f), thickness),
                        cornerRadius = radius,
                    )
                },
        )
        val labelWidth = with(density) { SliderLabelWidth.toPx() }
        val labelX = (widthPx * fraction - labelWidth / 2).coerceIn(0f, (widthPx - labelWidth * 2).coerceAtLeast(0f))
        Text(
            text = label(value),
            style = mono.copy(color = DiscordColors.Primary),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .offset { IntOffset(labelX.roundToInt(), 0) }
                .width(SliderLabelWidth),
        )
        Text(
            text = label(values.last()),
            style = mono,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

@Composable
internal fun DiscordNoticeCard(text: String) {
    DiscordCard {
        Text(
            text = text,
            color = DiscordColors.Primary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Exact Mochy placeholder guide card with worked example (tap any placeholder to copy). */
@Composable
internal fun DiscordPlaceholderCard() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val body = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = DiscordColors.Primary.copy(alpha = 0.85f),
    )

    DiscordCard {
        Text(
            text = "Placeholder list",
            color = DiscordColors.Primary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        PresenceFormatter.Placeholders.forEach { (placeholder, meaning) ->
            Text(
                text = "$placeholder = $meaning",
                style = body,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(placeholder))
                        Toast.makeText(context, "Copied $placeholder", Toast.LENGTH_SHORT).show()
                    }
                    .padding(vertical = 2.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("For example, this state line", style = body)
        Text(
            text = "{resolution} · {codec} · {hdr} on {source}",
            style = body.copy(color = DiscordColors.Primary, fontWeight = FontWeight.Medium),
        )
        Spacer(Modifier.height(10.dp))
        Text("Shows up as", style = body)
        Text(
            text = "4K UHD · HEVC 10-bit · HDR10 on libmpv Engine",
            style = body.copy(color = DiscordColors.Primary, fontWeight = FontWeight.Medium),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Tap any placeholder above to copy it into any line below.",
            style = body.copy(color = DiscordColors.Secondary, fontSize = 12.sp),
        )
    }
}
