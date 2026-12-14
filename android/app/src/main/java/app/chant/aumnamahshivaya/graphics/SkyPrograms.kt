package app.chant.aumnamahshivaya.graphics

import android.content.res.AssetManager
import android.opengl.GLES30
import android.util.Log

private const val TAG = SKY_LOG

// The skies' shader programs: built from the assets' shader files for SkyContext's context; read as
// `SkyContext.program(…)` at the call.

/**
 * A program of two shader files from the assets (android/app/src/main/shaders), each `#include "…"` line replaced by
 * that file's text; null, with the compiler's log, if it doesn't build.
 */
internal fun SkyContext.program(assets: AssetManager, vertex: String, fragment: String): Int? =
    link(vertex, source(assets, vertex), fragment, source(assets, fragment))

/**
 * The same program as a SkyProgram that knows its shaders' text, so its uniforms' names can be checked against it
 * in debuggable builds (SkyProgram.location).
 */
internal fun SkyContext.skyProgram(assets: AssetManager, vertex: String, fragment: String): SkyProgram? {
    val vertexSource = source(assets, vertex)
    val fragmentSource = source(assets, fragment)
    val program = link(vertex, vertexSource, fragment, fragmentSource) ?: return null
    return SkyProgram(program, "$vertexSource\n$fragmentSource")
}

private fun SkyContext.link(vertex: String, vertexSource: String, fragment: String, fragmentSource: String): Int? {
    val vs = shader(GLES30.GL_VERTEX_SHADER, vertex, vertexSource) ?: return null
    val fs = shader(GLES30.GL_FRAGMENT_SHADER, fragment, fragmentSource) ?: return null
    val program = GLES30.glCreateProgram()
    GLES30.glAttachShader(program, vs)
    GLES30.glAttachShader(program, fs)
    GLES30.glLinkProgram(program)
    GLES30.glDeleteShader(vs)
    GLES30.glDeleteShader(fs)
    val linked = IntArray(1)
    GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linked, 0)
    if (linked[0] == 0) {
        Log.e(TAG, "$vertex + $fragment don't link: ${GLES30.glGetProgramInfoLog(program)}")
        GLES30.glDeleteProgram(program)
        return null
    }
    return program
}

/** A shader file's text with its includes resolved (each file once). */
private fun SkyContext.source(assets: AssetManager, name: String, included: MutableSet<String> = mutableSetOf()): String {
    included += name
    return assets.open(name).bufferedReader().use { it.readText() }.lines().joinToString("\n") { line ->
        val file = INCLUDE.matchEntire(line.trim())?.groupValues?.get(1) ?: return@joinToString line
        if (file in included) "" else source(assets, file, included)
    }
}

private val INCLUDE = Regex("#include\\s+\"([^\"]+)\"")

private fun SkyContext.shader(kind: Int, name: String, source: String): Int? {
    val shader = GLES30.glCreateShader(kind)
    GLES30.glShaderSource(shader, source)
    GLES30.glCompileShader(shader)
    val compiled = IntArray(1)
    GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
    if (compiled[0] == 0) {
        Log.e(TAG, "$name doesn't compile: ${GLES30.glGetShaderInfoLog(shader)}")
        GLES30.glDeleteShader(shader)
        return null
    }
    return shader
}

/**
 * A built program and its uniforms' locations by name ("u.w", "layer[0]", …): looked up by `get` the first time each is
 * set, or by `location` once, as the program is made, for a draw that keeps them (on the GL thread). One GL hasn't kept
 * (the shader doesn't use it) is −1, ignored. With its shaders' text (`source`, SkyContext.skyProgram), a debuggable
 * build checks each name `location` looks up against it.
 */
internal class SkyProgram(val name: Int, private val source: String? = null) {
    private val locations = HashMap<String, Int>()
    operator fun get(uniform: String): Int = locations.getOrPut(uniform) { GLES30.glGetUniformLocation(name, uniform) }

    /**
     * The uniform's location, looked up now. In a debuggable build, a name GL hasn't kept whose parts aren't in the
     * shaders' text at all (misspelt, rather than unused) throws, so the sky that asked for it fails at once.
     */
    fun location(uniform: String): Int {
        val location = GLES30.glGetUniformLocation(name, uniform)
        if (location == -1 && source != null && SkyContext.build == SkyContext.Build.DEBUGGABLE) {
            val missing = IDENTIFIER.findAll(uniform).map { it.value }
                .filterNot { Regex("\\b$it\\b").containsMatchIn(source) }.toList()
            check(missing.isEmpty()) { "The uniform $uniform isn't in its shaders (${missing.joinToString()})" }
        }
        return location
    }

    /** Points the sampler `sampler` at texture unit `unit`, once, with the program in use (SkyContext.bindTexture). */
    fun sampler(sampler: String, unit: Int) {
        GLES30.glUniform1i(location(sampler), unit)
    }

    /** Binds `texture` to texture unit `unit` and points the sampler `sampler` at it. */
    fun bind(sampler: String, unit: Int, texture: Int) {
        SkyContext.bindTexture(unit, texture)
        GLES30.glUniform1i(get(sampler), unit)
    }

    private companion object {
        val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
    }
}

/**
 * A uniform struct's float fields in a program (`prefix.field`, each named by one of `fields`, F's entries in order):
 * their locations looked up once, as the program is made, and their values set each frame, then uploaded together
 * with no allocation (on the GL thread).
 */
internal class UniformFields<F : Enum<F>>(program: SkyProgram, prefix: String, fields: List<F>) {
    private val locations = IntArray(fields.size) { program.location("$prefix.${fields[it].name}") }
    private val values = FloatArray(fields.size)

    operator fun set(field: F, value: Double) {
        values[field.ordinal] = value.toFloat()
    }

    /** Sets the fields' values in the program, which is in use. */
    fun upload() {
        for (i in locations.indices) GLES30.glUniform1f(locations[i], values[i])
    }
}
