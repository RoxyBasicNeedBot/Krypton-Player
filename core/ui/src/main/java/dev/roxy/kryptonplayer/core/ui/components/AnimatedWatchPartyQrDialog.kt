package dev.roxy.kryptonplayer.core.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.utils.QrCodeGenerator
import dev.roxy.kryptonplayer.core.ui.utils.QrMatrix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Immutable
data class WatchPartyQrMember(
    val username: String,
    val isHost: Boolean = false,
)

@Immutable
private data class QrCardThemePreset(
    val id: String,
    val cardBg: Color,
    val cardEdge: Color,
    val qrStart: Color,
    val qrEnd: Color,
    val badgeBg: Color,
    val sparkleColor: Color,
    val accentColor: Color,
)

private val QrCardThemes = listOf(
    QrCardThemePreset(
        id = "obsidian_gold",
        cardBg = Color(0xFF17191D),
        cardEdge = Color(0x33FFD166),
        qrStart = Color(0xFF0A0A0D),
        qrEnd = Color(0xFF1C1F26),
        badgeBg = Color(0xFF0E0F12),
        sparkleColor = Color(0xFFFFD166),
        accentColor = Color(0xFFFFD166),
    ),
    QrCardThemePreset(
        id = "crimson_cinema",
        cardBg = Color(0xFF181115),
        cardEdge = Color(0x40FF4D6D),
        qrStart = Color(0xFFB51734),
        qrEnd = Color(0xFF2B0A14),
        badgeBg = Color(0xFF1E0810),
        sparkleColor = Color(0xFFFF758F),
        accentColor = Color(0xFFFF4D6D),
    ),
    QrCardThemePreset(
        id = "electric_cyan",
        cardBg = Color(0xFF0E171D),
        cardEdge = Color(0x4048CAE4),
        qrStart = Color(0xFF0077B6),
        qrEnd = Color(0xFF023E58),
        badgeBg = Color(0xFF071A26),
        sparkleColor = Color(0xFF72EFDD),
        accentColor = Color(0xFF48CAE4),
    ),
    QrCardThemePreset(
        id = "royal_violet",
        cardBg = Color(0xFF16111F),
        cardEdge = Color(0x40C084FC),
        qrStart = Color(0xFF6D28D9),
        qrEnd = Color(0xFF2E1065),
        badgeBg = Color(0xFF1B0A3A),
        sparkleColor = Color(0xFFD8B4FE),
        accentColor = Color(0xFFA855F7),
    ),
    QrCardThemePreset(
        id = "emerald_pulse",
        cardBg = Color(0xFF0F1915),
        cardEdge = Color(0x4034D399),
        qrStart = Color(0xFF047857),
        qrEnd = Color(0xFF064E3B),
        badgeBg = Color(0xFF05241B),
        sparkleColor = Color(0xFF6EE7B7),
        accentColor = Color(0xFF34D399),
    ),
)

private val QrEmojiPacks: List<List<Int>>
    get() = TelegramAnimatedEmojis.qrAnimatedPacks

@Immutable
private data class FloatingEmojiSeed(
    val xFraction: Float,
    val yFraction: Float,
    val sizeDp: Float,
    val driftSpeed: Float,
    val swayAmplitude: Float,
    val swayPhase: Float,
    val baseRotationDeg: Float,
    val wobbleDeg: Float,
    val alpha: Float,
    val emojiIndex: Int,
)

@Immutable
private data class SparkleSeed(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val isDiamond: Boolean,
    val pulsePhase: Float,
    val driftSpeed: Float,
)

@Composable
fun AnimatedWatchPartyQrDialog(
    roomId: String,
    inviteLink: String,
    onDismiss: () -> Unit,
    title: String = "Watch Party",
    subtitle: String? = null,
    expiresInSeconds: Int = 60 * 60,
    members: List<WatchPartyQrMember> = emptyList(),
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    centerLogoRes: Int = R.drawable.app_logo_monochrome,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var themeIndex by remember { mutableIntStateOf(0) }
    var emojiPackIndex by remember { mutableIntStateOf(0) }
    var liquidStyle by remember { mutableStateOf(true) }
    var replayTrigger by remember { mutableIntStateOf(0) }
    var copiedFeedback by remember { mutableStateOf(false) }

    val theme = QrCardThemes[themeIndex]
    val animatedCardBg by animateColorAsState(theme.cardBg, tween(380), label = "qrCardBg")
    val animatedCardEdge by animateColorAsState(theme.cardEdge, tween(380), label = "qrCardEdge")
    val animatedQrStart by animateColorAsState(theme.qrStart, tween(380), label = "qrStart")
    val animatedQrEnd by animateColorAsState(theme.qrEnd, tween(380), label = "qrEnd")
    val animatedBadgeBg by animateColorAsState(theme.badgeBg, tween(380), label = "qrBadgeBg")
    val animatedSparkle by animateColorAsState(theme.sparkleColor, tween(380), label = "qrSparkle")
    val animatedAccent by animateColorAsState(theme.accentColor, tween(380), label = "qrAccent")

    // High error-correction matrix for crisp vector QR rendering with logo cutout
    var qrMatrix by remember(inviteLink) { mutableStateOf<QrMatrix?>(null) }
    LaunchedEffect(inviteLink) {
        qrMatrix = withContext(Dispatchers.Default) {
            QrCodeGenerator.encodeMatrix(inviteLink)
        }
    }

    // Live countdown timer (matches screenshot's tabular-nums clock below the QR)
    var remainingSeconds by remember(roomId, expiresInSeconds) { mutableIntStateOf(expiresInSeconds.coerceAtLeast(0)) }
    LaunchedEffect(roomId, expiresInSeconds) {
        remainingSeconds = expiresInSeconds.coerceAtLeast(0)
        while (remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds--
        }
    }

    // Clear copied checkmark automatically
    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1600L)
            copiedFeedback = false
        }
    }

    // Dialog spring entrance
    val dialogEnter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        dialogEnter.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow,
            ),
        )
    }

    // Wave-in reveal for QR modules (replays on style toggle or sparkle tap)
    val qrReveal = remember { Animatable(0f) }
    LaunchedEffect(qrMatrix, replayTrigger) {
        if (qrMatrix != null) {
            qrReveal.snapTo(0f)
            qrReveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            )
        }
    }

    // Continuous ambient motion phase for floating emojis & golden sparkles
    val infinite = rememberInfiniteTransition(label = "qrBackdropMotion")
    val motionPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "motionPhase",
    )
    val logoPulse by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "logoPulse",
    )

    val emojiSeeds = remember {
        val rng = Random(4217)
        List(10) { idx ->
            // Place drifting animated Lottie stickers around the card perimeter so they frame the QR cleanly.
            val onLeft = idx % 2 == 0
            val xBand = if (onLeft) {
                0.03f + rng.nextFloat() * 0.14f
            } else {
                0.83f + rng.nextFloat() * 0.14f
            }
            val row = idx / 2
            FloatingEmojiSeed(
                xFraction = xBand.coerceIn(0.03f, 0.97f),
                yFraction = ((row + rng.nextFloat() * 0.72f) / 5.0f).coerceIn(0.04f, 0.96f),
                sizeDp = 26f + rng.nextFloat() * 12f,
                driftSpeed = if (idx % 3 == 0) 2f else 1f,
                swayAmplitude = 0.015f + rng.nextFloat() * 0.020f,
                swayPhase = rng.nextFloat() * (2f * PI.toFloat()),
                baseRotationDeg = -18f + rng.nextFloat() * 36f,
                wobbleDeg = 5f + rng.nextFloat() * 7f,
                alpha = 0.85f + rng.nextFloat() * 0.15f,
                emojiIndex = idx,
            )
        }
    }
    val sparkleSeeds = remember {
        val rng = Random(9187)
        List(38) { idx ->
            SparkleSeed(
                xFraction = rng.nextFloat(),
                yFraction = rng.nextFloat(),
                radiusDp = 1.6f + rng.nextFloat() * 3.0f,
                isDiamond = idx % 4 == 0,
                pulsePhase = rng.nextFloat() * (2f * PI.toFloat()),
                driftSpeed = if (idx % 3 == 0) 2f else 1f,
            )
        }
    }
    val emojis = QrEmojiPacks[emojiPackIndex]

    val copyInvite: () -> Unit = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Watch Party Invite Link", inviteLink))
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        copiedFeedback = true
        Toast.makeText(context, "Invite link copied!", Toast.LENGTH_SHORT).show()
    }

    val copyRoomCode: () -> Unit = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Watch Party Room Code", roomId))
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        Toast.makeText(context, "Room code copied!", Toast.LENGTH_SHORT).show()
    }

    val shareInvite: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val shareText = "Join my Krypton Player Watch Party!\nRoom Code: $roomId\n$inviteLink"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Krypton Watch Party")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share Watch Party"))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = true,
            dismissOnBackPress = true,
        ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.68f * dialogEnter.value))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            val isLandscape = maxHeight < 520.dp && maxWidth > maxHeight
            val cardWidth = if (isLandscape) (maxWidth * 0.88f).coerceAtMost(660.dp) else maxWidth.coerceAtMost(372.dp)
            val qrCardSize = if (isLandscape) (maxHeight - 84.dp).coerceIn(176.dp, 232.dp) else 248.dp

            Box(
                modifier = Modifier
                    .width(cardWidth)
                    .graphicsLayer {
                        val s = 0.86f + 0.14f * dialogEnter.value
                        scaleX = s
                        scaleY = s
                        alpha = dialogEnter.value.coerceIn(0f, 1f)
                    }
                    .shadow(28.dp, RoundedCornerShape(32.dp), clip = false)
                    .clip(RoundedCornerShape(32.dp))
                    .background(animatedCardBg)
                    .border(1.dp, animatedCardEdge, RoundedCornerShape(32.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                // Animated sparkles + glowing radial aura + drifting Telegram animated Lottie emojis
                FloatingQrBackdropCanvas(
                    modifier = Modifier.matchParentSize(),
                    motionPhase = motionPhase,
                    sparkleSeeds = sparkleSeeds,
                    sparkleColor = animatedSparkle,
                    accentColor = animatedAccent,
                )
                if (emojis.isNotEmpty()) {
                    FloatingTelegramEmojiLayer(
                        modifier = Modifier.matchParentSize(),
                        motionPhase = motionPhase,
                        emojiRawResList = emojis,
                        emojiSeeds = emojiSeeds,
                    )
                }

                // Top-right close button (matching Telegram's translucent circle X)
                QrGlassCircleButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }

                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QrWhiteCenterCard(
                            qrMatrix = qrMatrix,
                            revealProgress = qrReveal.value,
                            liquidStyle = liquidStyle,
                            qrStart = animatedQrStart,
                            qrEnd = animatedQrEnd,
                            badgeBg = animatedBadgeBg,
                            logoRes = centerLogoRes,
                            logoPulse = logoPulse,
                            remainingSeconds = remainingSeconds,
                            cardSize = qrCardSize,
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            QrRoomHeader(
                                title = title,
                                roomId = roomId,
                                accentColor = animatedAccent,
                                subtitle = subtitle,
                                members = members,
                                onCopyCode = copyRoomCode,
                                alignCenter = false,
                            )
                            if (primaryActionLabel != null && onPrimaryAction != null) {
                                Button(
                                    onClick = onPrimaryAction,
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = animatedAccent,
                                        contentColor = Color(0xFF0E0F12),
                                    ),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(primaryActionLabel, fontWeight = FontWeight.Bold)
                                }
                            }
                            QrActionBottomBar(
                                copiedFeedback = copiedFeedback,
                                accentColor = animatedAccent,
                                onCopy = copyInvite,
                                onCycleTheme = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    themeIndex = (themeIndex + 1) % QrCardThemes.size
                                },
                                onCycleEmojis = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    emojiPackIndex = (emojiPackIndex + 1) % QrEmojiPacks.size
                                },
                                onToggleStyleReplay = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    liquidStyle = !liquidStyle
                                    replayTrigger++
                                },
                                onShare = shareInvite,
                                compact = true,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(modifier = Modifier.height(6.dp))
                        QrRoomHeader(
                            title = title,
                            roomId = roomId,
                            accentColor = animatedAccent,
                            subtitle = null,
                            members = emptyList(),
                            onCopyCode = copyRoomCode,
                            alignCenter = true,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        QrWhiteCenterCard(
                            qrMatrix = qrMatrix,
                            revealProgress = qrReveal.value,
                            liquidStyle = liquidStyle,
                            qrStart = animatedQrStart,
                            qrEnd = animatedQrEnd,
                            badgeBg = animatedBadgeBg,
                            logoRes = centerLogoRes,
                            logoPulse = logoPulse,
                            remainingSeconds = remainingSeconds,
                            cardSize = qrCardSize,
                        )

                        if (members.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            QrMembersStrip(members = members, accentColor = animatedAccent)
                        } else if (!subtitle.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (primaryActionLabel != null && onPrimaryAction != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onPrimaryAction,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth(0.86f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = animatedAccent,
                                    contentColor = Color(0xFF0E0F12),
                                ),
                                contentPadding = PaddingValues(vertical = 12.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(primaryActionLabel, fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        QrActionBottomBar(
                            copiedFeedback = copiedFeedback,
                            accentColor = animatedAccent,
                            onCopy = copyInvite,
                            onCycleTheme = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                themeIndex = (themeIndex + 1) % QrCardThemes.size
                            },
                            onCycleEmojis = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                emojiPackIndex = (emojiPackIndex + 1) % QrEmojiPacks.size
                            },
                            onToggleStyleReplay = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                liquidStyle = !liquidStyle
                                replayTrigger++
                            },
                            onShare = shareInvite,
                            compact = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QrRoomHeader(
    title: String,
    roomId: String,
    accentColor: Color,
    subtitle: String?,
    members: List<WatchPartyQrMember>,
    onCopyCode: () -> Unit,
    alignCenter: Boolean,
) {
    Column(
        horizontalAlignment = if (alignCenter) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.12f))
                .border(1.dp, accentColor.copy(alpha = 0.38f), RoundedCornerShape(50))
                .clickable(onClick = onCopyCode)
                .padding(horizontal = 14.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = roomId,
                color = accentColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.6.sp,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            )
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copy room code",
                tint = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(13.dp),
            )
        }
        if (members.isNotEmpty()) {
            QrMembersStrip(members = members, accentColor = accentColor)
        } else if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.74f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QrMembersStrip(
    members: List<WatchPartyQrMember>,
    accentColor: Color,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Group,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = "${members.size}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        items(members) { member ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (member.isHost) accentColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f),
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = member.username,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = if (member.isHost) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (member.isHost) {
                    Text(
                        text = "HOST",
                        color = accentColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun QrWhiteCenterCard(
    qrMatrix: QrMatrix?,
    revealProgress: Float,
    liquidStyle: Boolean,
    qrStart: Color,
    qrEnd: Color,
    badgeBg: Color,
    logoRes: Int,
    logoPulse: Float,
    remainingSeconds: Int,
    cardSize: Dp,
) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = Color.White,
        shadowElevation = 14.dp,
        modifier = Modifier.width(cardSize),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = qrMatrix != null,
                    enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.92f, animationSpec = tween(260)),
                    exit = fadeOut(tween(120)),
                ) {
                    if (qrMatrix != null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            AnimatedLiquidQrCanvas(
                                matrix = qrMatrix,
                                revealProgress = revealProgress,
                                liquidStyle = liquidStyle,
                                startColor = qrStart,
                                endColor = qrEnd,
                                modifier = Modifier.fillMaxSize(),
                            )
                            // Center Krypton monochrome logo badge (safe inside 30% EC-H cutout)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize(0.205f)
                                    .graphicsLayer {
                                        val s = logoPulse * (0.4f + 0.6f * revealProgress.coerceIn(0f, 1f))
                                        scaleX = s
                                        scaleY = s
                                    }
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(badgeBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(id = logoRes),
                                    contentDescription = "Krypton Player Logo",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize(0.76f),
                                )
                            }
                        }
                    }
                }
                if (qrMatrix == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(38.dp),
                        color = qrStart,
                        strokeWidth = 3.dp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formatQrCountdown(remainingSeconds),
                color = Color(0xFF0A0A0D),
                fontSize = 26.sp,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFeatureSettings = "tnum",
                    letterSpacing = 0.6.sp,
                ),
            )
        }
    }
}

@Composable
private fun AnimatedLiquidQrCanvas(
    matrix: QrMatrix,
    revealProgress: Float,
    liquidStyle: Boolean,
    startColor: Color,
    endColor: Color,
    modifier: Modifier = Modifier,
) {
    val brush = remember(startColor, endColor) {
        Brush.linearGradient(colors = listOf(startColor, endColor))
    }

    Canvas(modifier = modifier) {
        val count = matrix.size
        if (count <= 0) return@Canvas
        val cell = size.minDimension / count
        val center = count / 2f
        val maxDist = hypot(center, center).coerceAtLeast(1f)
        val cutoutHalf = count * 0.118f // Safe circular cutout under center logo badge

        // Draw 3 rounded finder eyes first with crisp Telegram-style rings
        drawFinderEye(0, 0, cell, brush, revealProgress, liquidStyle)
        drawFinderEye(count - 7, 0, cell, brush, revealProgress, liquidStyle)
        drawFinderEye(0, count - 7, cell, brush, revealProgress, liquidStyle)

        for (y in 0 until count) {
            for (x in 0 until count) {
                if (!matrix.get(x, y)) continue
                if (isInFinderPattern(x, y, count)) continue

                val dx = (x + 0.5f) - center
                val dy = (y + 0.5f) - center
                if (hypot(dx, dy) < cutoutHalf) continue

                val distNorm = (hypot(dx, dy) / maxDist).coerceIn(0f, 1f)
                val localProgress = ((revealProgress * 1.42f) - distNorm * 0.42f).coerceIn(0f, 1f)
                if (localProgress <= 0.01f) continue

                // Subtle spring overshoot feel on pop-in
                val scale = if (localProgress < 0.72f) {
                    (localProgress / 0.72f) * 1.08f
                } else {
                    1.08f - ((localProgress - 0.72f) / 0.28f) * 0.08f
                }

                val cx = (x + 0.5f) * cell
                val cy = (y + 0.5f) * cell
                val drawSize = cell * scale * (if (liquidStyle) 0.94f else 0.88f)
                val half = drawSize / 2f

                if (liquidStyle) {
                    val right = matrix.get(x + 1, y) && !isInFinderPattern(x + 1, y, count) &&
                        hypot((x + 1.5f) - center, dy) >= cutoutHalf
                    val down = matrix.get(x, y + 1) && !isInFinderPattern(x, y + 1, count) &&
                        hypot(dx, (y + 1.5f) - center) >= cutoutHalf

                    drawCircle(
                        brush = brush,
                        radius = half,
                        center = Offset(cx, cy),
                    )
                    if (right && localProgress > 0.45f) {
                        drawRect(
                            brush = brush,
                            topLeft = Offset(cx, cy - half),
                            size = Size(cell, drawSize),
                        )
                    }
                    if (down && localProgress > 0.45f) {
                        drawRect(
                            brush = brush,
                            topLeft = Offset(cx - half, cy),
                            size = Size(drawSize, cell),
                        )
                    }
                } else {
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(cx - half, cy - half),
                        size = Size(drawSize, drawSize),
                        cornerRadius = CornerRadius(cell * 0.22f, cell * 0.22f),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawFinderEye(
    startX: Int,
    startY: Int,
    cell: Float,
    brush: Brush,
    revealProgress: Float,
    liquidStyle: Boolean,
) {
    val eyeScale = (revealProgress * 1.35f).coerceIn(0f, 1f)
    if (eyeScale <= 0.01f) return
    val eyeSize = cell * 7f
    val left = startX * cell
    val top = startY * cell
    val pivot = Offset(left + eyeSize / 2f, top + eyeSize / 2f)
    val outerCorner = if (liquidStyle) cell * 2.0f else cell * 1.1f
    val innerCorner = if (liquidStyle) cell * 1.05f else cell * 0.55f

    withTransform({
        scale(scaleX = eyeScale, scaleY = eyeScale, pivot = pivot)
    }) {
        drawRoundRect(
            brush = brush,
            topLeft = Offset(left + cell * 0.5f, top + cell * 0.5f),
            size = Size(eyeSize - cell, eyeSize - cell),
            cornerRadius = CornerRadius(outerCorner, outerCorner),
            style = Stroke(width = cell),
        )
        drawRoundRect(
            brush = brush,
            topLeft = Offset(left + cell * 2f, top + cell * 2f),
            size = Size(cell * 3f, cell * 3f),
            cornerRadius = CornerRadius(innerCorner, innerCorner),
        )
    }
}

private fun isInFinderPattern(x: Int, y: Int, count: Int): Boolean {
    val topLeft = x < 7 && y < 7
    val topRight = x >= count - 7 && y < 7
    val bottomLeft = x < 7 && y >= count - 7
    return topLeft || topRight || bottomLeft
}

@Composable
private fun FloatingQrBackdropCanvas(
    modifier: Modifier,
    motionPhase: Float,
    sparkleSeeds: List<SparkleSeed>,
    sparkleColor: Color,
    accentColor: Color,
) {
    val diamondPath = remember { Path() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Soft ambient radial glow behind center QR card
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.46f),
                radius = size.minDimension * 0.72f,
            ),
            radius = size.minDimension * 0.72f,
            center = Offset(w * 0.5f, h * 0.46f),
        )

        val twoPi = (2.0 * PI).toFloat()

        // Twinkling golden/accent sparkles & diamond glints
        for (sparkle in sparkleSeeds) {
            val yWrapped = ((sparkle.yFraction - motionPhase * sparkle.driftSpeed) % 1f + 1f) % 1f
            val x = sparkle.xFraction * w
            val y = yWrapped * h
            val twinkle = 0.35f + 0.65f * abs(sin(motionPhase * twoPi * 2f + sparkle.pulsePhase))
            val r = sparkle.radiusDp.dp.toPx() * (0.7f + 0.45f * twinkle)
            val color = sparkleColor.copy(alpha = 0.28f + 0.68f * twinkle)

            if (sparkle.isDiamond) {
                diamondPath.reset()
                diamondPath.moveTo(x, y - r * 1.9f)
                diamondPath.quadraticTo(x, y, x + r * 1.9f, y)
                diamondPath.quadraticTo(x, y, x, y + r * 1.9f)
                diamondPath.quadraticTo(x, y, x - r * 1.9f, y)
                diamondPath.quadraticTo(x, y, x, y - r * 1.9f)
                diamondPath.close()
                drawPath(diamondPath, color = color)
            } else {
                drawCircle(color = color, radius = r, center = Offset(x, y))
            }
        }
    }
}

@Composable
private fun FloatingTelegramEmojiLayer(
    modifier: Modifier,
    motionPhase: Float,
    emojiRawResList: List<Int>,
    emojiSeeds: List<FloatingEmojiSeed>,
) {
    val twoPi = (2.0 * PI).toFloat()
    BoxWithConstraints(modifier = modifier) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        if (widthPx <= 0f || heightPx <= 0f) return@BoxWithConstraints

        for (seed in emojiSeeds) {
            val rawRes = emojiRawResList[seed.emojiIndex % emojiRawResList.size]
            val yWrapped = ((seed.yFraction - motionPhase * seed.driftSpeed) % 1f + 1f) % 1f
            val edgeFade = when {
                yWrapped < 0.08f -> yWrapped / 0.08f
                yWrapped > 0.92f -> (1f - yWrapped) / 0.08f
                else -> 1f
            }
            val swayX = sin(motionPhase * twoPi * 2f + seed.swayPhase) * seed.swayAmplitude * widthPx
            val centerX = seed.xFraction * widthPx + swayX
            val centerY = yWrapped * heightPx
            val rot = seed.baseRotationDeg + sin(motionPhase * twoPi + seed.swayPhase) * seed.wobbleDeg
            val sizeDp = seed.sizeDp.dp

            TelegramAnimatedEmoji(
                rawRes = rawRes,
                size = sizeDp,
                modifier = Modifier.graphicsLayer {
                    translationX = centerX - size.width / 2f
                    translationY = centerY - size.height / 2f
                    rotationZ = rot
                    alpha = (seed.alpha * edgeFade).coerceIn(0f, 1f)
                },
            )
        }
    }
}

@Composable
private fun QrActionBottomBar(
    copiedFeedback: Boolean,
    accentColor: Color,
    onCopy: () -> Unit,
    onCycleTheme: () -> Unit,
    onCycleEmojis: () -> Unit,
    onToggleStyleReplay: () -> Unit,
    onShare: () -> Unit,
    compact: Boolean,
) {
    val barSpacing = if (compact) 8.dp else 14.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (compact) Arrangement.Start else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QrGlassCircleButton(onClick = onCopy, size = if (compact) 40.dp else 44.dp) {
            AnimatedContent(
                targetState = copiedFeedback,
                transitionSpec = {
                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.7f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(targetScale = 0.7f))
                },
                label = "copyIconSwitch",
            ) { copied ->
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = "Copy invite link",
                    tint = if (copied) accentColor else Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        if (compact) Spacer(Modifier.width(barSpacing))

        // Center pill trio (Brush / Emoji pack / Liquid-dot & sparkle replay)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QrCapsuleIconButton(onClick = onCycleTheme, contentDescription = "Change QR theme") {
                Icon(
                    imageVector = Icons.Rounded.Brush,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }
            QrCapsuleIconButton(onClick = onCycleEmojis, contentDescription = "Change background emojis") {
                Icon(
                    imageVector = Icons.Rounded.SentimentSatisfied,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }
            QrCapsuleIconButton(onClick = onToggleStyleReplay, contentDescription = "Toggle QR style and replay animation") {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        if (compact) Spacer(Modifier.width(barSpacing))

        QrGlassCircleButton(onClick = onShare, size = if (compact) 40.dp else 44.dp) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = "Share Watch Party",
                tint = Color.White,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun QrGlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun QrCapsuleIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private fun formatQrCountdown(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "$mins:${secs.toString().padStart(2, '0')}"
}
