package dev.roxy.kryptonplayer.core.ui.modules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgslTranspilerTest {

    @Test
    fun transpile_parenthesizesCompoundEvalArgumentsForOperatorPrecedence() {
        val agsl = """
            uniform shader content;
            uniform float2 n;
            uniform float spread;
            half4 main(float2 at) {
                return content.eval(at - n * spread);
            }
        """.trimIndent()

        val result = AgslTranspiler.transpile(agsl)
        assertNotNull(result)
        result!!
        assertEquals(listOf("content"), result.shaderInputs)
        assertTrue("content" in result.declaredUniforms)
        assertTrue("spread" in result.declaredUniforms)
        assertTrue(
            result.glsl.contains(
                "texture(content, (1.0 / max(_u_content_size, vec2(1.0))) * (at - n * spread))",
            ),
        )
        assertTrue(result.glsl.contains("vec4 _agsl_main(vec2 at)"))
        assertTrue(result.glsl.contains("#version 300 es"))
    }
}
