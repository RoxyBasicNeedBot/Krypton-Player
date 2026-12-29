// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.core.ui.modules

import androidx.compose.runtime.Immutable

/**
 * A module AGSL/SkSL shader transpiled to GLSL ES 3.00 for Android 12 and below compatibility checks.
 */
@Immutable
data class TranspiledAgsl(
    val glsl: String,
    val declaredUniforms: Set<String>,
    val shaderInputs: List<String>,
)

/**
 * Lightweight AGSL -> GLSL ES 3.00 fragment shader transpiler for inspecting and preparing
 * module shaders on devices without API 33 RuntimeShader support.
 */
object AgslTranspiler {
    private val lineComment = Regex("""//[^\n]*""")
    private val blockComment = Regex("""/\*[\s\S]*?\*/""")
    private val layoutColor = Regex("""\blayout\s*\(\s*color\s*\)\s*""")
    private val uniformShader = Regex("""\buniform\s+shader\s+(\w+)\s*;""")
    private val uniformDecl = Regex("""\buniform\s+\w+\s+(\w+)\s*[;\[]""")
    private val mainWithArg = Regex(
        """\b(half4|float4|vec4)\s+main\s*\(\s*(?:in\s+)?(?:float2|half2|vec2)\s+(\w+)\s*\)""",
    )
    private val mainNoArg = Regex("""\b(half4|float4|vec4)\s+main\s*\(\s*(?:void)?\s*\)""")
    private val tokenPattern = Regex("""\b[A-Za-z_]\w*\b""")

    private val typeMap = mapOf(
        "float2" to "vec2",
        "float3" to "vec3",
        "float4" to "vec4",
        "half" to "float",
        "half2" to "vec2",
        "half3" to "vec3",
        "half4" to "vec4",
        "int2" to "ivec2",
        "int3" to "ivec3",
        "int4" to "ivec4",
        "uint2" to "uvec2",
        "uint3" to "uvec3",
        "uint4" to "uvec4",
        "bool2" to "bvec2",
        "bool3" to "bvec3",
        "bool4" to "bvec4",
        "float2x2" to "mat2",
        "half2x2" to "mat2",
        "float3x3" to "mat3",
        "half3x3" to "mat3",
        "float4x4" to "mat4",
        "half4x4" to "mat4",
        "sk_FragCoord" to "_agsl_frag_coord",
    )

    fun transpile(source: String): TranspiledAgsl? {
        val clean = source
            .replace(blockComment) { m -> "\n".repeat(m.value.count { it == '\n' }) }
            .replace(lineComment, "")
        val shaderInputs = uniformShader.findAll(clean).map { it.groupValues[1] }.distinct().toList()
        val hasMainWithArg = mainWithArg.containsMatchIn(clean)
        val hasMainNoArg = !hasMainWithArg && mainNoArg.containsMatchIn(clean)
        if (!hasMainWithArg && !hasMainNoArg) return null

        var body = layoutColor.replace(clean, "")
        val declared = uniformDecl.findAll(body).map { it.groupValues[1] }.toSet()
        body = uniformShader.replace(body) { match -> "uniform sampler2D ${match.groupValues[1]};" }
        for (input in shaderInputs) {
            body = rewriteEvalCalls(body, input)
        }
        body = tokenPattern.replace(body) { match -> typeMap[match.value] ?: match.value }
        body = if (hasMainWithArg) {
            val m = mainWithArg.find(body) ?: return null
            body.replaceRange(m.range, "vec4 _agsl_main(vec2 ${m.groupValues[2]})")
        } else {
            val m = mainNoArg.find(body) ?: return null
            body.replaceRange(m.range, "vec4 _agsl_main()")
        }

        val glsl = buildString(body.length + 512) {
            appendLine("#version 300 es")
            appendLine("precision highp float;")
            appendLine("uniform vec2 _u_viewport;")
            appendLine("uniform float _u_flip_y;")
            if (shaderInputs.isNotEmpty()) {
                appendLine("uniform vec2 _u_content_size;")
            }
            appendLine("vec2 _agsl_frag_coord;")
            appendLine("out vec4 _agsl_out_color;")
            appendLine(body)
            appendLine("void main() {")
            appendLine("    float _y = _u_flip_y > 0.5 ? (_u_viewport.y - gl_FragCoord.y) : gl_FragCoord.y;")
            appendLine("    _agsl_frag_coord = vec2(gl_FragCoord.x, _y);")
            if (hasMainWithArg) {
                appendLine("    _agsl_out_color = _agsl_main(_agsl_frag_coord);")
            } else {
                appendLine("    _agsl_out_color = _agsl_main();")
            }
            appendLine("}")
        }

        return TranspiledAgsl(
            glsl = glsl,
            declaredUniforms = declared,
            shaderInputs = shaderInputs,
        )
    }

    private fun rewriteEvalCalls(source: String, inputName: String): String {
        val pattern = Regex("""\b${Regex.escape(inputName)}\s*\.\s*eval\s*\(""")
        return pattern.replace(source) { "texture($inputName, (1.0 / max(_u_content_size, vec2(1.0))) * " }
    }
}
