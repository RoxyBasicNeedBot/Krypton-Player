package dev.roxy.kryptonplayer.core.ui.modules

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import dev.roxy.kryptonplayer.core.data.modules.KryptonActiveLook
import dev.roxy.kryptonplayer.core.data.modules.ShaderSecurityGuard

val LocalKryptonActiveLook = staticCompositionLocalOf { KryptonActiveLook() }

private val uniformNameRegex = Regex("""\buniform\s+(?:float|float2|float3|float4|half|half2|half3|half4|int)\s+(\w+)\s*;""")
private val shaderInputRegex = Regex("""\buniform\s+shader\s+\w+\s*;""")

/**
 * Renders a safe live preview of a module backdrop shader:
 * - On Android 13+ (API 33+): compiles and renders via guarded AGSL RuntimeShader
 *   (only for validated standalone backdrop shaders without `uniform shader` inputs).
 * - On Android 12 & below (or low-risk fallback): renders a smooth radial glow matching [accentColor]
 *   so older GPUs (e.g. Mali-G52 on Android 11) never hitch or crash.
 */
@Composable
fun KryptonModuleBackdropPreview(
    shaderSource: String?,
    accentColor: Color,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val canRunAgsl = remember(shaderSource) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !shaderSource.isNullOrBlank() &&
            !shaderInputRegex.containsMatchIn(shaderSource) &&
            ShaderSecurityGuard.validate(shaderSource) == null
    }

    if (canRunAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderSource != null) {
        AgslBackdropPreviewApi33(
            shaderSource = shaderSource,
            accentColor = accentColor,
            animate = animate,
            modifier = modifier,
        )
    } else {
        FallbackRadialBackdropPreview(
            accentColor = accentColor,
            modifier = modifier,
        )
    }
}

@Composable
private fun FallbackRadialBackdropPreview(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0E)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.28f),
                        accentColor.copy(alpha = 0.08f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.22f, h * 0.28f),
                    radius = maxOf(w, h) * 0.72f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF6CE5FF).copy(alpha = 0.16f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.80f, h * 0.72f),
                    radius = maxOf(w, h) * 0.65f,
                ),
            )
        }
    }
}

@RequiresApi(33)
@Composable
private fun AgslBackdropPreviewApi33(
    shaderSource: String,
    accentColor: Color,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val compiled = remember(shaderSource) {
        runCatching { createAgslShader(shaderSource) }.getOrNull()
    }
    val declaredUniforms = remember(shaderSource) {
        uniformNameRegex.findAll(shaderSource).map { it.groupValues[1] }.toSet()
    }
    if (compiled == null) {
        FallbackRadialBackdropPreview(accentColor = accentColor, modifier = modifier)
        return
    }

    val transition = rememberInfiniteTransition(label = "krypton_module_shader")
    val timeSec by transition.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 60_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shader_time",
    )
    val brush = remember(compiled) { ShaderBrush(compiled.asAgslPaintShader()) }
    val primaryArgb = accentColor.toArgb()
    val secondaryArgb = Color(0xFF6CE5FF).toArgb()

    Canvas(modifier = modifier.fillMaxSize()) {
        runCatching {
            if ("size" in declaredUniforms) {
                compiled.setAgslUniform("size", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            }
            if ("time" in declaredUniforms) {
                compiled.setAgslUniform("time", if (animate) timeSec else 0f)
            }
            if ("playing" in declaredUniforms) {
                compiled.setAgslUniform("playing", if (animate) 1f else 0f)
            }
            if ("level" in declaredUniforms) {
                compiled.setAgslUniform("level", 0.35f)
            }
            if ("bass" in declaredUniforms) {
                compiled.setAgslUniform("bass", 0.25f)
            }
            if ("primaryColor" in declaredUniforms) {
                compiled.setAgslColorUniform("primaryColor", primaryArgb)
            }
            if ("secondaryColor" in declaredUniforms) {
                compiled.setAgslColorUniform("secondaryColor", secondaryArgb)
            }
            if ("accent" in declaredUniforms) {
                compiled.setAgslColorUniform("accent", primaryArgb)
            }
            if ("cover" in declaredUniforms) {
                compiled.setAgslColorUniform("cover", primaryArgb)
            }
            if ("played" in declaredUniforms) {
                compiled.setAgslColorUniform("played", secondaryArgb)
            }
            if ("remaining" in declaredUniforms) {
                compiled.setAgslColorUniform("remaining", Color(0xFF1F2937).toArgb())
            }
            drawRect(brush = brush)
        }
    }
}
