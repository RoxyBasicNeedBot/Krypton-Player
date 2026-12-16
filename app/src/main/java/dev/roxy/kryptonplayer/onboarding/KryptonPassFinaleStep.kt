package dev.roxy.kryptonplayer.onboarding

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.R
import dev.roxy.kryptonplayer.core.ui.R as CoreUiR
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private const val KRYPTON_PASS_ASPECT = 1.89f
private const val CARD_CENTER_Y_FRACTION = 0.43f

/**
 * Stage 4 — Holographic Brushed-Silver Krypton Member Card Finale:
 * - Expanding monochrome halo ripple & silver confetti burst on reveal
 * - 3D overshoot entrance + 120Hz interactive drag-to-tilt physics
 * - Brushed metallic texture, animated specular sweep, barcode, & vertical marquee edge
 * - Stays interactive until the user explicitly taps Enter Krypton Player
 */
@Composable
internal fun KryptonPassFinaleStep(
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val identity = remember { OnboardingProfilePrefs.ensureCardIdentity(context) }
    val confetti = remember { SilverConfettiBurst.create(count = 72, seed = identity.cardNumber.hashCode()) }

    var dragTiltX by remember { mutableFloatStateOf(0f) }
    var dragTiltY by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var hasCompleted by remember { mutableStateOf(false) }
    val clockSeconds = remember { mutableFloatStateOf(0f) }

    val smoothTiltX by animateFloatAsState(
        targetValue = if (isDragging) dragTiltX else 0f,
        animationSpec = if (isDragging) snap() else spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessLow),
        label = "finaleTiltX",
    )
    val smoothTiltY by animateFloatAsState(
        targetValue = if (isDragging) dragTiltY else 0f,
        animationSpec = if (isDragging) snap() else spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessLow),
        label = "finaleTiltY",
    )

    fun finishOnce() {
        if (!hasCompleted) {
            hasCompleted = true
            onFinished()
        }
    }

    LaunchedEffect(Unit) {
        var startNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos == 0L) startNanos = frameNanos
                clockSeconds.floatValue = (frameNanos - startNanos) / 1_000_000_000f
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(KryptonOnbColors.Page),
    ) {
        val side = rememberOnbSidePadding(maxWidth)
        KryptonWelcomeDots(spacing = 22.dp)

        // Subtle radial ambient depth + expanding halo ripple rings on card reveal
        Canvas(modifier = Modifier.fillMaxSize()) {
            val t = clockSeconds.floatValue
            val center = Offset(size.width * 0.5f, size.height * CARD_CENTER_Y_FRACTION)
            val far = hypot(size.width, size.height)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.08f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = size.minDimension * 0.72f,
                ),
                radius = size.minDimension * 0.72f,
                center = center,
            )

            val ringOne = MochyMotion.EaseOut.transform((t / 0.95f).coerceIn(0f, 1f))
            if (ringOne in 0.001f..0.999f) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.14f * (1f - ringOne)),
                    radius = far * 0.65f * ringOne,
                    center = center,
                )
            }

            val ringTwo = MochyMotion.EaseOut.transform(((t - 0.12f) / 1.15f).coerceIn(0f, 1f))
            if (ringTwo in 0.001f..0.999f) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.34f * (1f - ringTwo)),
                    radius = far * 0.72f * ringTwo,
                    center = center,
                    style = Stroke(width = (3.dp.toPx() * (1f - ringTwo)) + 1f),
                )
            }

            // Falling silver confetti particles after initial card pop
            confetti.draw(
                scope = this,
                origin = center,
                time = t - 0.14f,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = KryptonOnbColors.MaxContentWidth)
                .fillMaxSize()
                .padding(horizontal = side)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.weight(1f))

            // Interactive 3D Brushed-Silver Krypton Pass Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 368.dp)
                    .aspectRatio(KRYPTON_PASS_ASPECT)
                    .graphicsLayer {
                        val t = clockSeconds.floatValue
                        val enterReveal = finaleEaseOutBack((t / 0.72f).coerceIn(0f, 1f))
                        val cardAlpha = (t / 0.24f).coerceIn(0f, 1f)
                        val idleTiltY = sin(t * 1.25f) * 4.5f
                        val idleTiltX = sin(t * 0.9f) * 2.2f

                        cameraDistance = 14f * density
                        rotationY = ((1f - enterReveal) * -42f + smoothTiltY + if (isDragging) 0f else idleTiltY)
                            .coerceIn(-28f, 28f)
                        rotationX = (smoothTiltX + if (isDragging) 0f else idleTiltX).coerceIn(-18f, 18f)
                        rotationZ = -2.5f * enterReveal
                        val scale = 0.72f + 0.28f * enterReveal
                        scaleX = scale
                        scaleY = scale
                        alpha = cardAlpha
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                isDragging = true
                                dragTiltX = 0f
                                dragTiltY = 0f
                            },
                            onDragEnd = {
                                isDragging = false
                                dragTiltX = 0f
                                dragTiltY = 0f
                            },
                            onDragCancel = {
                                isDragging = false
                                dragTiltX = 0f
                                dragTiltY = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragTiltY = (dragTiltY + dragAmount.x * 0.14f).coerceIn(-24f, 24f)
                                dragTiltX = (dragTiltX - dragAmount.y * 0.14f).coerceIn(-18f, 18f)
                            },
                        )
                    },
            ) {
                BrushedSilverKryptonCard(
                    clockSeconds = clockSeconds,
                    identity = identity,
                )
            }

            Spacer(Modifier.height(32.dp))

            Text(
                text = stringResource(R.string.onb_done_title),
                fontFamily = JioHotstarFontFamily,
                color = KryptonOnbColors.Title,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = KryptonTitleTracking,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val textProgress = MochyMotion.EaseOut.transform(((clockSeconds.floatValue - 0.22f) / 0.52f).coerceIn(0f, 1f))
                    alpha = textProgress
                    translationY = (1f - textProgress) * 18.dp.toPx()
                },
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.onb_done_subtitle),
                fontFamily = JioHotstarFontFamily,
                color = KryptonOnbColors.Muted,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = KryptonSubtitleTracking,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val subProgress = MochyMotion.EaseOut.transform(((clockSeconds.floatValue - 0.30f) / 0.50f).coerceIn(0f, 1f))
                    alpha = subProgress
                    translationY = (1f - subProgress) * 14.dp.toPx()
                },
            )

            Spacer(Modifier.weight(1f))

            KryptonOnbSwipeSliderButton(
                text = stringResource(R.string.onb_done_enter),
                onSlideComplete = { finishOnce() },
                testTag = "onboarding_done_enter_button",
                modifier = Modifier
                    .padding(bottom = 24.dp)
                    .graphicsLayer {
                        val ctaProgress = MochyMotion.EaseOut.transform(((clockSeconds.floatValue - 0.38f) / 0.45f).coerceIn(0f, 1f))
                        alpha = ctaProgress
                        translationY = (1f - ctaProgress) * 16.dp.toPx()
                    },
            )
        }
    }
}

@Composable
private fun BrushedSilverKryptonCard(
    clockSeconds: FloatState,
    identity: OnboardingCardIdentity,
) {
    val cardShape = RoundedCornerShape(22.dp)
    val bodyInk = Color(0xFF141418)
    val mutedInk = Color(0xFF42434A)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFE7E8ED),
                        Color(0xFFD2D4DC),
                        Color(0xFFC1C4CD),
                        Color(0xFFDFE0E5),
                        Color(0xFFECEEF3),
                    ),
                ),
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.72f),
                shape = cardShape,
            ),
    ) {
        val unit = maxWidth / 336f

        // Brushed metallic lines + iridescent holographic sheen sweep
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val holographicWash = Brush.linearGradient(
                        0.0f to Color.Transparent,
                        0.30f to Color.White.copy(alpha = 0.09f),
                        0.50f to Color.White.copy(alpha = 0.24f),
                        0.70f to Color(0xFFE2E4EA).copy(alpha = 0.12f),
                        1.0f to Color.Transparent,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, 0f),
                    )
                    val sheenColors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.46f),
                        Color.Transparent,
                    )

                    onDrawBehind {
                        val heightInt = size.height.toInt()
                        var y = 0
                        while (y <= heightInt) {
                            drawLine(
                                color = Color.Black.copy(alpha = if (y % 8 == 0) 0.025f else 0.012f),
                                start = Offset(0f, y.toFloat()),
                                end = Offset(size.width, y.toFloat()),
                                strokeWidth = 1f,
                            )
                            y += 4
                        }

                        drawRect(brush = holographicWash, blendMode = BlendMode.Screen)

                        val sweepPhase = ((clockSeconds.floatValue * 0.42f) % 1.9f) - 0.45f
                        val startX = size.width * sweepPhase
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = sheenColors,
                                start = Offset(startX - size.width * 0.25f, 0f),
                                end = Offset(startX + size.width * 0.25f, size.height),
                            ),
                        )
                    }
                },
        )

        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = unit * 18f, top = unit * 16f, end = unit * 12f, bottom = unit * 16f),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Header: Krypton Brand + Generated USR# ID
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0xFF18181A)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(id = CoreUiR.drawable.ic_launcher_monochrome),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                colorFilter = ColorFilter.tint(Color.White),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Text(
                            text = "KRYPTON PASS",
                            fontFamily = JioHotstarFontFamily,
                            color = bodyInk,
                            fontSize = (unit.value * 11.5f).sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.06.em,
                        )
                    }

                    Text(
                        text = "USR#${identity.cardNumber.takeLast(6)}",
                        color = mutedInk,
                        fontFamily = FontFamily.Monospace,
                        fontSize = (unit.value * 10.5f).sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                // Middle: Profile Avatar + Member Name & Join Date
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(unit * 58f)
                            .clip(CircleShape)
                            .background(Color(0xFF1E1E22))
                            .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!identity.profilePicUri.isNullOrBlank()) {
                            val model = if (identity.profilePicUri.contains("://")) {
                                identity.profilePicUri
                            } else {
                                "file://${identity.profilePicUri}"
                            }
                            AsyncImage(
                                model = model,
                                contentDescription = identity.username,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Text(
                                text = identity.username.firstOrNull()?.uppercaseChar()?.toString() ?: "K",
                                fontFamily = JioHotstarFontFamily,
                                color = Color.White,
                                fontSize = (unit.value * 22f).sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    Spacer(Modifier.width(unit * 12f))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CINEMA MEMBER",
                            fontFamily = JioHotstarFontFamily,
                            color = mutedInk,
                            fontSize = (unit.value * 9.5f).sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.08.em,
                        )
                        Text(
                            text = identity.username,
                            fontFamily = JioHotstarFontFamily,
                            color = bodyInk,
                            fontSize = (unit.value * 20f).sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.03).em,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = identity.joinedText,
                            fontFamily = JioHotstarFontFamily,
                            color = mutedInk,
                            fontSize = (unit.value * 10f).sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                // Bottom: Verified Cinema Tag + Seeded Barcode Graphic
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xFF1A1A1D))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "LIBMPV · LOCAL · CLOUD",
                            fontFamily = JioHotstarFontFamily,
                            color = Color(0xFFEAEAEA),
                            fontSize = (unit.value * 9f).sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.05.em,
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .width(unit * 68f)
                            .height(unit * 16f),
                    ) {
                        val barUnit = 1.6.dp.toPx()
                        var x = 0f
                        val random = Random(identity.cardNumber.hashCode())
                        while (x < size.width) {
                            val w = if (random.nextBoolean()) barUnit * 1.9f else barUnit
                            drawRect(
                                color = bodyInk.copy(alpha = 0.72f),
                                topLeft = Offset(x, 0f),
                                size = Size(w.coerceAtMost(size.width - x), size.height),
                            )
                            x += w + (if (random.nextBoolean()) barUnit * 1.4f else barUnit * 2.1f)
                        }
                    }
                }
            }

            // Right Edge Vertical Marquee Strip
            Box(
                modifier = Modifier
                    .width(unit * 40f)
                    .fillMaxHeight()
                    .clipToBounds()
                    .background(Color.Black.copy(alpha = 0.06f)),
            ) {
                FinaleVerticalMarquee(
                    text = "KRYPTON PLAYER • PASS • CINEMA • ",
                    textColor = mutedInk,
                    fontSize = (unit.value * 9f).sp,
                )
            }
        }
    }
}

@Composable
private fun FinaleVerticalMarquee(
    text: String,
    textColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
) {
    val measurer = rememberTextMeasurer()
    val singleSegment = remember(text, textColor, fontSize, measurer) {
        measurer.measure(
            text = text,
            style = TextStyle(
                color = textColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp,
            ),
            softWrap = false,
            maxLines = 1,
        )
    }
    val repeatedText = remember(text) { text.repeat(8) }
    val measured = remember(repeatedText, textColor, fontSize, measurer) {
        measurer.measure(
            text = repeatedText,
            style = TextStyle(
                color = textColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp,
            ),
            softWrap = false,
            maxLines = 1,
        )
    }

    val singleLenPx = singleSegment.size.width.toFloat().coerceAtLeast(1f)
    val infiniteTransition = rememberInfiniteTransition(label = "finaleCardMarquee")
    val shift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = singleLenPx,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "finaleMarqueeScroll",
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val textCenterY = (size.height - measured.size.height) / 2f
        rotate(90f, pivot = Offset(size.width / 2f, size.height / 2f)) {
            translate(left = (size.width / 2f) - shift - (singleLenPx * 2f), top = textCenterY) {
                drawText(textLayoutResult = measured)
            }
        }
    }
}

private fun finaleEaseOutBack(t: Float): Float {
    val c1 = 1.35f
    val c3 = c1 + 1f
    val x = t - 1f
    return 1f + c3 * x * x * x + c1 * x * x
}

/**
 * Monochrome silver & graphite confetti burst around the Pass Card reveal.
 */
private class SilverConfettiBurst private constructor(
    private val pieces: List<Piece>,
) {
    private class Piece(
        val vx: Float,
        val vy: Float,
        val spin: Float,
        val flutter: Float,
        val w: Float,
        val h: Float,
        val round: Boolean,
        val color: Color,
    )

    fun draw(scope: DrawScope, origin: Offset, time: Float) = with(scope) {
        if (time <= 0f) return@with
        val unit = size.minDimension / 400f
        val gravity = 860f * unit
        for (p in pieces) {
            val fade = (1f - ((time - 1.7f) / 0.9f)).coerceIn(0f, 1f)
            if (fade <= 0f) continue
            val x = origin.x + p.vx * unit * time + sin(time * p.flutter) * 9f * unit
            val y = origin.y + p.vy * unit * time + 0.5f * gravity * time * time
            if (y > size.height + 24f) continue
            val pw = p.w * unit
            val ph = p.h * unit * (0.35f + 0.65f * abs(cos(time * p.flutter)))
            rotate(degrees = p.spin * time, pivot = Offset(x, y)) {
                if (p.round) {
                    drawCircle(
                        color = p.color.copy(alpha = p.color.alpha * fade),
                        radius = pw / 2f,
                        center = Offset(x, y),
                    )
                } else {
                    drawRect(
                        color = p.color.copy(alpha = p.color.alpha * fade),
                        topLeft = Offset(x - pw / 2f, y - ph / 2f),
                        size = Size(pw, ph),
                    )
                }
            }
        }
    }

    companion object {
        private val palette = listOf(
            Color.White,
            Color(0xFFE9EAEE),
            Color(0xFFC4C6CC),
            Color(0xFF9EA1A8),
            Color(0xFF6B6E76),
        )

        fun create(count: Int, seed: Int): SilverConfettiBurst {
            val random = Random(seed)
            val list = List(count) {
                val angle = (-PI / 2 + (random.nextFloat() - 0.5f) * PI * 1.3f).toFloat()
                val speed = 240f + random.nextFloat() * 410f
                Piece(
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed,
                    spin = (random.nextFloat() - 0.5f) * 680f,
                    flutter = 4f + random.nextFloat() * 7f,
                    w = 5f + random.nextFloat() * 5.5f,
                    h = 3f + random.nextFloat() * 3.5f,
                    round = random.nextFloat() < 0.28f,
                    color = palette[random.nextInt(palette.size)],
                )
            }
            return SilverConfettiBurst(list)
        }
    }
}

@DayNightPreview
@Composable
private fun KryptonPassFinaleStepPreview() {
    KryptonPlayerTheme {
        KryptonPassFinaleStep(
            onFinished = {},
        )
    }
}
