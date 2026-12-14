package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.testing.Shared
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * KailashRenderer's uniforms, looked up once by name, against the shaders: a name misspelt would otherwise be set at −1
 * and ignored without a word, leaving that field at 0.
 */
class KailashUniformsTest {
    private fun shader(name: String): String = Shared.text("../android/app/src/main/shaders/$name")

    /** The fields of `struct name { … }` in Kailash.glsl, in order. */
    private fun fields(name: String): List<String> {
        val body = Regex("struct $name \\{(.*?)\\};", RegexOption.DOT_MATCHES_ALL).find(shader("Kailash.glsl"))!!
            .groupValues[1]
        return body.lines().map { it.substringBefore("//").trim() }.filter { it.isNotEmpty() }.flatMap { line ->
            line.removeSuffix(";").substringAfter(' ').split(',').map { it.trim() }
        }
    }

    private fun samplers(file: String): List<String> =
        Regex("uniform sampler2D (\\w+);").findAll(shader(file)).map { it.groupValues[1] }.toList()

    @Test
    fun kailashUIsSetFieldForField() =
        assertEquals(fields("KailashU"), KailashRenderer.Field.entries.map { it.name })

    @Test
    fun bloomUIsSetFieldForField() =
        assertEquals(fields("BloomU"), KailashRenderer.BloomField.entries.map { it.uniform })

    @Test
    fun eachSamplerIsPointedAtItsUnit() {
        assertEquals(samplers("kailashFragment.frag"), KailashRenderer.PICTURE_SAMPLERS)
        assertEquals(samplers("bloomBright.frag"), KailashRenderer.BLOOM_SAMPLERS)
        assertEquals(samplers("bloomBlur.frag"), KailashRenderer.BLOOM_SAMPLERS)
        assertEquals(samplers("bloomCompose.frag"), KailashRenderer.COMPOSE_SAMPLERS)
    }
}
