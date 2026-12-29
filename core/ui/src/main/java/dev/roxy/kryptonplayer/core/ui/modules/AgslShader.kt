// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
// RuntimeShader is kept behind Any so Android 7-12 never fails class verification at startup.
package dev.roxy.kryptonplayer.core.ui.modules

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi

@RequiresApi(33)
internal fun createAgslShader(source: String): Any = RuntimeShader(source)

@RequiresApi(33)
internal fun Any.setAgslUniform(name: String, value: Float) {
    (this as RuntimeShader).setFloatUniform(name, value)
}

@RequiresApi(33)
internal fun Any.setAgslUniform(name: String, first: Float, second: Float) {
    (this as RuntimeShader).setFloatUniform(name, first, second)
}

@RequiresApi(33)
internal fun Any.setAgslUniform(name: String, first: Float, second: Float, third: Float) {
    (this as RuntimeShader).setFloatUniform(name, first, second, third)
}

@RequiresApi(33)
internal fun Any.setAgslUniform(
    name: String,
    first: Float,
    second: Float,
    third: Float,
    fourth: Float,
) {
    (this as RuntimeShader).setFloatUniform(name, first, second, third, fourth)
}

@RequiresApi(33)
internal fun Any.setAgslColorUniform(name: String, color: Int) {
    (this as RuntimeShader).setColorUniform(name, color)
}

@RequiresApi(33)
internal fun agslRenderEffect(shader: Any, inputName: String): RenderEffect =
    RenderEffect.createRuntimeShaderEffect(shader as RuntimeShader, inputName)

@RequiresApi(33)
internal fun Any.setAgslInputShader(name: String, input: Shader) {
    (this as RuntimeShader).setInputShader(name, input)
}

@RequiresApi(33)
internal fun Any.asAgslPaintShader(): Shader = this as RuntimeShader
