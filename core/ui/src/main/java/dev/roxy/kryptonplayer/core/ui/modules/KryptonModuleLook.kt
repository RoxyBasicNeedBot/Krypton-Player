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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/**
 * Verifies an AGSL shader compiles cleanly with [android.graphics.RuntimeShader] on API 33+.
 * Returns null when compiled cleanly (or on API < 33 where transpilation/fallback applies),
 * or a short error message when compilation fails.
 */
fun validateAgslShaderCompilation(source: String): String? {
    val staticErr = ShaderSecurityGuard.validate(source)
    if (staticErr != null) return staticErr
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return runCatching {
        createAgslShader(source)
        null
    }.getOrElse { err ->
        err.message?.take(160) ?: "AGSL compile error"
    }
}

private val uniformDeclRegex = Regex(
    """(layout\s*\(\s*color\s*\)\s*)?\buniform\s+(float2|float3|float4|half2|half3|half4|float|half)\s+(\w+)\s*;""",
)
private val shaderInputRegex = Regex("""\buniform\s+shader\s+\w+\s*;""")

private data class UniformSpec(val type: String, val isColor: Boolean)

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
        uniformDeclRegex.findAll(shaderSource).associate { match ->
            match.groupValues[3] to UniformSpec(
                type = match.groupValues[2],
                isColor = match.groupValues[1].isNotBlank(),
            )
        }
    }
    var bindFailed by remember(shaderSource) { mutableStateOf(false) }
    if (compiled == null || bindFailed) {
        FallbackRadialBackdropPreview(accentColor = accentColor, modifier = modifier)
        return
    }

    val timeSec = if (animate) {
        val transition = rememberInfiniteTransition(label = "krypton_module_shader")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 60f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 60_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shader_time",
        )
        animated
    } else {
        0f
    }
    val brush = remember(compiled) { ShaderBrush(compiled.asAgslPaintShader()) }
    val primaryArgb = accentColor.toArgb()
    val secondaryArgb = Color(0xFF6CE5FF).toArgb()

    Canvas(modifier = modifier.fillMaxSize()) {
        val boundOk = runCatching {
            fun setFloat(name: String, value: Float) {
                val spec = declaredUniforms[name] ?: return
                if (!spec.isColor && (spec.type == "float" || spec.type == "half")) {
                    compiled.setAgslUniform(name, value)
                }
            }
            fun setVec2(name: String, x: Float, y: Float) {
                val spec = declaredUniforms[name] ?: return
                if (!spec.isColor && (spec.type == "float2" || spec.type == "half2")) {
                    compiled.setAgslUniform(name, x, y)
                }
            }
            fun setColor(name: String, argb: Int) {
                val spec = declaredUniforms[name] ?: return
                if (spec.isColor) {
                    compiled.setAgslColorUniform(name, argb)
                }
            }

            setVec2("size", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            setFloat("time", if (animate) timeSec else 0f)
            setFloat("playing", if (animate) 1f else 0f)
            setFloat("level", 0.35f)
            setFloat("bass", 0.25f)
            setColor("primaryColor", primaryArgb)
            setColor("secondaryColor", secondaryArgb)
            setColor("accent", primaryArgb)
            setColor("cover", primaryArgb)
            setColor("played", secondaryArgb)
            setColor("remaining", Color(0xFF1F2937).toArgb())
        }.isSuccess
        if (boundOk) {
            drawRect(brush = brush)
        } else {
            bindFailed = true
        }
    }
}
