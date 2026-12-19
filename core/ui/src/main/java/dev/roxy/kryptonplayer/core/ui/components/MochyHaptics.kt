/*
 * Hardware LRA haptics engine & rounded press-highlight indication ported and adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 * https://github.com/realidkroo/Mochy-Music
 * (ui/component/MochyHaptics.kt & ui/component/TouchFeedback.kt)
 */
package dev.roxy.kryptonplayer.core.ui.components

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Tactile sensitivity preset matching Mochy Music v10.4.0. */
enum class HapticStrength {
    GENTLE,
    STRONG,
}

/** Distinct tactile cues calibrated for LRA motors with clean waveform/view fallbacks. */
enum class HapticCue {
    TAP,
    TICK,
    PLAY,
    PAUSE,
    SKIP,
    TOGGLE_ON,
    TOGGLE_OFF,
    LIKE,
    UNLIKE,
    SHEET_OPEN,
    SHEET_CLOSE,
    LONG_PRESS,
    CONFIRM,
    REJECT,
    EDGE_BUMP,
}

/** Live global snapshot read by both Compose controls and non-Compose callbacks. */
object MochyHapticsConfig {
    @Volatile var enabled: Boolean = true
    @Volatile var strength: HapticStrength = HapticStrength.STRONG
}

/**
 * Hardware-backed haptics engine provided at the root via [LocalMochyHaptics] and
 * [androidx.compose.ui.platform.LocalHapticFeedback] so every button, dock tab, row,
 * and tile fires crisp LRA pulses instead of Android's weak default tick.
 */
@Stable
class MochyHaptics internal constructor(
    private val view: View?,
) : HapticFeedback {
    private val vibrator: Vibrator? = view?.context?.applicationContext?.resolveVibrator()
    private val hasVibrator: Boolean = runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)
    private val hasAmplitude: Boolean = hasVibrator && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        runCatching { vibrator?.hasAmplitudeControl() == true }.getOrDefault(false)

    private val supportsBasicPrimitives: Boolean = hasVibrator && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        runCatching {
            vibrator?.areAllPrimitivesSupported(
                VibrationEffect.Composition.PRIMITIVE_CLICK,
                VibrationEffect.Composition.PRIMITIVE_TICK,
            ) == true
        }.getOrDefault(false)

    private val supportsRichPrimitives: Boolean = supportsBasicPrimitives && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        runCatching {
            vibrator?.areAllPrimitivesSupported(
                VibrationEffect.Composition.PRIMITIVE_THUD,
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
            ) == true
        }.getOrDefault(false)

    @Volatile private var lastFiredMs: Long = 0L
    @Volatile private var lastCue: HapticCue? = null
    @Volatile private var previewHoldUntilMs: Long = 0L

    fun play(cue: HapticCue) {
        if (!MochyHapticsConfig.enabled) return
        fire(cue, MochyHapticsConfig.strength, isPreview = false)
    }

    fun preview(cue: HapticCue, strength: HapticStrength) {
        fire(cue, strength, isPreview = true)
    }

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        val cue = when (hapticFeedbackType) {
            HapticFeedbackType.LongPress -> HapticCue.LONG_PRESS
            HapticFeedbackType.TextHandleMove,
            HapticFeedbackType.SegmentTick,
            HapticFeedbackType.SegmentFrequentTick -> HapticCue.TICK
            HapticFeedbackType.Confirm -> HapticCue.CONFIRM
            HapticFeedbackType.Reject -> HapticCue.REJECT
            HapticFeedbackType.ToggleOn -> HapticCue.TOGGLE_ON
            HapticFeedbackType.ToggleOff -> HapticCue.TOGGLE_OFF
            HapticFeedbackType.GestureThresholdActivate -> HapticCue.PLAY
            HapticFeedbackType.GestureEnd -> HapticCue.SHEET_CLOSE
            HapticFeedbackType.ContextClick,
            HapticFeedbackType.KeyboardTap,
            HapticFeedbackType.VirtualKey -> HapticCue.TAP
            else -> HapticCue.TAP
        }
        play(cue)
    }

    private fun fire(cue: HapticCue, strength: HapticStrength, isPreview: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (isPreview) {
            previewHoldUntilMs = now + 120L
        } else {
            if (now < previewHoldUntilMs) return
            val minGap = if (cue == HapticCue.TICK) 8L else 18L
            if (now - lastFiredMs < minGap && (lastCue == cue || cue == HapticCue.TAP || cue == HapticCue.TICK)) {
                return
            }
        }
        lastFiredMs = now
        lastCue = cue

        val vib = vibrator
        if (hasVibrator && vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val played = runCatching {
                val effect = buildEffect(cue, strength) ?: return@runCatching false
                vibrateTouch(vib, effect)
                true
            }.getOrDefault(false)
            if (played) return
        }

        fallbackViewHaptic(cue, strength)
    }

    private fun buildEffect(cue: HapticCue, strength: HapticStrength): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val strong = strength == HapticStrength.STRONG

        if (supportsBasicPrimitives && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return buildPrimitiveEffect(cue, strong)
        }
        if (hasAmplitude) {
            return buildWaveformEffect(cue, strong)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return buildPredefinedEffect(cue, strong)
        }
        val duration = when (cue) {
            HapticCue.TICK -> if (strong) 8L else 5L
            HapticCue.TAP, HapticCue.TOGGLE_OFF, HapticCue.UNLIKE, HapticCue.SHEET_CLOSE -> if (strong) 12L else 7L
            HapticCue.PLAY, HapticCue.PAUSE, HapticCue.SKIP, HapticCue.TOGGLE_ON, HapticCue.SHEET_OPEN, HapticCue.EDGE_BUMP -> if (strong) 18L else 10L
            HapticCue.LIKE, HapticCue.LONG_PRESS, HapticCue.CONFIRM, HapticCue.REJECT -> if (strong) 24L else 14L
        }
        return VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun buildPrimitiveEffect(cue: HapticCue, strong: Boolean): VibrationEffect {
        val click = VibrationEffect.Composition.PRIMITIVE_CLICK
        val tick = VibrationEffect.Composition.PRIMITIVE_TICK
        val thud = if (supportsRichPrimitives && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibrationEffect.Composition.PRIMITIVE_THUD
        } else {
            click
        }
        val lowTick = if (supportsRichPrimitives && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibrationEffect.Composition.PRIMITIVE_LOW_TICK
        } else {
            tick
        }
        val comp = VibrationEffect.startComposition()
        when (cue) {
            HapticCue.TAP -> comp.addPrimitive(tick, if (strong) 0.64f else 0.28f)
            HapticCue.TICK -> comp.addPrimitive(lowTick, if (strong) 0.50f else 0.22f)
            HapticCue.PLAY -> {
                comp.addPrimitive(tick, if (strong) 0.52f else 0.22f)
                comp.addPrimitive(click, if (strong) 0.96f else 0.48f, 18)
            }
            HapticCue.PAUSE -> comp.addPrimitive(click, if (strong) 0.84f else 0.40f)
            HapticCue.SKIP -> {
                comp.addPrimitive(click, if (strong) 0.80f else 0.38f)
                comp.addPrimitive(tick, if (strong) 0.54f else 0.24f, 24)
            }
            HapticCue.TOGGLE_ON -> {
                comp.addPrimitive(lowTick, if (strong) 0.50f else 0.22f)
                comp.addPrimitive(click, if (strong) 0.88f else 0.44f, 16)
            }
            HapticCue.TOGGLE_OFF -> comp.addPrimitive(lowTick, if (strong) 0.68f else 0.32f)
            HapticCue.LIKE -> {
                comp.addPrimitive(tick, if (strong) 0.72f else 0.34f)
                comp.addPrimitive(thud, if (strong) 1.0f else 0.58f, 54)
            }
            HapticCue.UNLIKE -> comp.addPrimitive(lowTick, if (strong) 0.58f else 0.26f)
            HapticCue.SHEET_OPEN -> comp.addPrimitive(thud, if (strong) 0.78f else 0.36f)
            HapticCue.SHEET_CLOSE -> comp.addPrimitive(lowTick, if (strong) 0.56f else 0.26f)
            HapticCue.LONG_PRESS -> comp.addPrimitive(thud, if (strong) 0.95f else 0.48f)
            HapticCue.CONFIRM -> {
                comp.addPrimitive(tick, if (strong) 0.68f else 0.32f)
                comp.addPrimitive(click, if (strong) 0.96f else 0.48f, 40)
            }
            HapticCue.REJECT -> {
                comp.addPrimitive(thud, if (strong) 0.88f else 0.44f)
                comp.addPrimitive(thud, if (strong) 0.88f else 0.44f, 48)
            }
            HapticCue.EDGE_BUMP -> comp.addPrimitive(thud, if (strong) 0.66f else 0.30f)
        }
        return comp.compose()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildWaveformEffect(cue: HapticCue, strong: Boolean): VibrationEffect = when (cue) {
        HapticCue.TAP -> VibrationEffect.createOneShot(if (strong) 11L else 7L, if (strong) 118 else 40)
        HapticCue.TICK -> VibrationEffect.createOneShot(if (strong) 8L else 5L, if (strong) 84 else 28)
        HapticCue.PLAY -> VibrationEffect.createWaveform(
            if (strong) longArrayOf(0, 8, 16, 16) else longArrayOf(0, 6, 16, 11),
            if (strong) intArrayOf(0, 110, 0, 225) else intArrayOf(0, 36, 0, 88),
            -1,
        )
        HapticCue.PAUSE -> VibrationEffect.createOneShot(if (strong) 15L else 10L, if (strong) 185 else 68)
        HapticCue.SKIP -> VibrationEffect.createWaveform(
            if (strong) longArrayOf(0, 13, 22, 8) else longArrayOf(0, 9, 22, 6),
            if (strong) intArrayOf(0, 175, 0, 108) else intArrayOf(0, 64, 0, 36),
            -1,
        )
        HapticCue.TOGGLE_ON -> VibrationEffect.createWaveform(
            if (strong) longArrayOf(0, 7, 15, 14) else longArrayOf(0, 5, 15, 10),
            if (strong) intArrayOf(0, 96, 0, 200) else intArrayOf(0, 32, 0, 78),
            -1,
        )
        HapticCue.TOGGLE_OFF -> VibrationEffect.createOneShot(if (strong) 12L else 8L, if (strong) 130 else 44)
        HapticCue.LIKE -> VibrationEffect.createWaveform(
            if (strong) longArrayOf(0, 12, 54, 20) else longArrayOf(0, 9, 54, 15),
            if (strong) intArrayOf(0, 160, 0, 245) else intArrayOf(0, 62, 0, 110),
            -1,
        )
        HapticCue.UNLIKE -> VibrationEffect.createOneShot(if (strong) 11L else 7L, if (strong) 115 else 38)
        HapticCue.SHEET_OPEN -> VibrationEffect.createOneShot(if (strong) 16L else 11L, if (strong) 156 else 54)
        HapticCue.SHEET_CLOSE -> VibrationEffect.createOneShot(if (strong) 11L else 7L, if (strong) 105 else 34)
        HapticCue.LONG_PRESS -> VibrationEffect.createOneShot(if (strong) 20L else 14L, if (strong) 210 else 82)
        HapticCue.CONFIRM -> VibrationEffect.createWaveform(
            if (strong) longArrayOf(0, 10, 40, 17) else longArrayOf(0, 8, 40, 12),
            if (strong) intArrayOf(0, 150, 0, 235) else intArrayOf(0, 54, 0, 96),
            -1,
        )
        HapticCue.REJECT -> VibrationEffect.createWaveform(
            if (strong) longArrayOf(0, 17, 46, 17) else longArrayOf(0, 12, 46, 12),
            if (strong) intArrayOf(0, 195, 0, 195) else intArrayOf(0, 72, 0, 72),
            -1,
        )
        HapticCue.EDGE_BUMP -> VibrationEffect.createOneShot(if (strong) 14L else 9L, if (strong) 140 else 46)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildPredefinedEffect(cue: HapticCue, strong: Boolean): VibrationEffect {
        val id = when (cue) {
            HapticCue.TICK -> VibrationEffect.EFFECT_TICK
            HapticCue.TAP, HapticCue.TOGGLE_OFF, HapticCue.UNLIKE, HapticCue.SHEET_CLOSE ->
                if (strong) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK
            HapticCue.PLAY, HapticCue.PAUSE, HapticCue.SKIP, HapticCue.TOGGLE_ON, HapticCue.SHEET_OPEN, HapticCue.EDGE_BUMP ->
                if (strong) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
            HapticCue.LIKE, HapticCue.CONFIRM, HapticCue.REJECT -> VibrationEffect.EFFECT_DOUBLE_CLICK
            HapticCue.LONG_PRESS -> VibrationEffect.EFFECT_HEAVY_CLICK
        }
        return VibrationEffect.createPredefined(id)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun vibrateTouch(vibrator: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            TouchAttrs.vibrate(vibrator, effect)
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect)
        }
    }

    private fun fallbackViewHaptic(cue: HapticCue, strength: HapticStrength) {
        val target = view ?: return
        val strong = strength == HapticStrength.STRONG
        val constant = when (cue) {
            HapticCue.TICK -> HapticFeedbackConstants.CLOCK_TICK
            HapticCue.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
            HapticCue.CONFIRM -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            HapticCue.REJECT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            HapticCue.PLAY, HapticCue.PAUSE, HapticCue.SKIP, HapticCue.LIKE ->
                if (strong) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.KEYBOARD_TAP
            else -> if (strong) HapticFeedbackConstants.KEYBOARD_TAP else HapticFeedbackConstants.CLOCK_TICK
        }
        @Suppress("DEPRECATION")
        target.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object TouchAttrs {
        private val attrs: VibrationAttributes = VibrationAttributes.Builder()
            .setUsage(VibrationAttributes.USAGE_TOUCH)
            .build()

        fun vibrate(vibrator: Vibrator, effect: VibrationEffect) {
            vibrator.vibrate(effect, attrs)
        }
    }

    companion object {
        val NoOp = MochyHaptics(null)
    }
}

val LocalMochyHaptics = staticCompositionLocalOf { MochyHaptics.NoOp }

@Composable
fun rememberMochyHaptics(): MochyHaptics {
    val view = LocalView.current
    return remember(view) { MochyHaptics(view) }
}

private fun Context.resolveVibrator(): Vibrator? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}.getOrNull()

/** Soft white press glow matching Mochy Music v10.4.0 (#1E1E1E lift on dark cards/rows). */
val MochyHighlightColor = Color.White.copy(alpha = 0.12f)

/**
 * Rounded press-highlight indication ported from Mochy Music v10.4.0 (`TouchFeedback.kt`).
 * Flashes in on fast taps (`70ms`) before fading out (`340ms`) so every tap feels responsive.
 */
@Immutable
class RoundedHighlight(
    private val cornerRadius: Dp,
    private val spillX: Dp = 0.dp,
    private val spillY: Dp = 0.dp,
    private val color: Color = MochyHighlightColor,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        RoundedHighlightNode(interactionSource, cornerRadius, spillX, spillY, color)

    override fun equals(other: Any?): Boolean =
        other is RoundedHighlight &&
            other.cornerRadius == cornerRadius &&
            other.spillX == spillX &&
            other.spillY == spillY &&
            other.color == color

    override fun hashCode(): Int {
        var result = cornerRadius.hashCode()
        result = 31 * result + spillX.hashCode()
        result = 31 * result + spillY.hashCode()
        result = 31 * result + color.hashCode()
        return result
    }
}

private class RoundedHighlightNode(
    private val interactionSource: InteractionSource,
    private val cornerRadius: Dp,
    private val spillX: Dp,
    private val spillY: Dp,
    private val color: Color,
) : Modifier.Node(), DrawModifierNode {
    private val strength = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            val presses = ArrayList<PressInteraction.Press>()
            var focused = false
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses.add(interaction)
                    is PressInteraction.Release -> presses.remove(interaction.press)
                    is PressInteraction.Cancel -> presses.remove(interaction.press)
                    is FocusInteraction.Focus -> focused = true
                    is FocusInteraction.Unfocus -> focused = false
                    else -> return@collect
                }
                if (presses.isNotEmpty() || focused) {
                    launch { strength.animateTo(1f, tween(90)) }
                } else {
                    launch {
                        if (strength.value < 1f) strength.animateTo(1f, tween(70))
                        strength.animateTo(0f, tween(340))
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val s = strength.value
        if (s > 0f) {
            val dx = spillX.toPx()
            val dy = spillY.toPx()
            drawRoundRect(
                color = color.copy(alpha = color.alpha * s),
                topLeft = Offset(-dx, -dy),
                size = Size(size.width + dx * 2f, size.height + dy * 2f),
                cornerRadius = CornerRadius(cornerRadius.toPx()),
            )
        }
        drawContent()
    }
}

/** TV/D-pad remote focus wash & thin white outline matching Mochy Music v10.4.0 (`TouchFeedback.kt`). */
object RemoteFocus : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = RemoteFocusNode(interactionSource)

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = javaClass.hashCode()
}

private class RemoteFocusNode(private val interactionSource: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val strength = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                val target = when (interaction) {
                    is FocusInteraction.Focus -> 1f
                    is FocusInteraction.Unfocus -> 0f
                    else -> return@collect
                }
                launch { strength.animateTo(target, tween(if (target > 0f) 120 else 200)) }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val s = strength.value
        if (s <= 0f) return
        val corner = CornerRadius(minOf(size.minDimension / 2f, RemoteFocusCorner.toPx()))
        drawRoundRect(color = Color.White.copy(alpha = 0.16f * s), cornerRadius = corner)
        val stroke = RemoteFocusStroke.toPx()
        drawRoundRect(
            color = Color.White.copy(alpha = 0.85f * s),
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = corner,
            style = Stroke(stroke),
        )
    }
}

private val RemoteFocusCorner = 20.dp
private val RemoteFocusStroke = 2.dp
