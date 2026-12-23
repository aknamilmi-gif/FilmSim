package com.filmsim.app.render

import android.graphics.Bitmap
import android.opengl.GLES11Ext
import android.opengl.GLES30
import com.filmsim.app.model.FilmLook
import com.filmsim.app.model.FilmStock
import com.filmsim.app.model.Histogram
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Lookup table for one film at one exposure error, ready for upload to the GPU. */
class FilmLut(val key: Key, val data: FloatBuffer) {
    /** [eighths] is the exposure error in 1/8-stop steps. */
    data class Key(val filmId: String, val eighths: Int)

    companion object {
        const val SIZE = 33

        fun build(film: FilmStock, key: Key): FilmLut {
            val cube = FilmLook.makeCube(film, key.eighths / 8.0, SIZE)
            val buffer = ByteBuffer.allocateDirect(cube.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            buffer.put(cube).position(0)
            return FilmLut(key, buffer)
        }
    }
}

/**
 * OpenGL ES 3 film pipeline. Camera frame -> film LUT -> halation and grain -> an off-screen 2:3
 * frame that is shown on screen, measured for the histogram, and saved as the photo.
 *
 * All calls must happen on one thread with a current GL context.
 */
class FilmPipeline {
    private class Target(val width: Int, val height: Int, val texture: Int, val framebuffer: Int)

    private val filmProgram = Program(CAMERA_VERTEX, FILM_FRAGMENT)
    private val gradeProgram = Program(QUAD_VERTEX, GRADE_FRAGMENT)
    private val highlightProgram = Program(QUAD_VERTEX, HIGHLIGHT_FRAGMENT)
    private val blurProgram = Program(QUAD_VERTEX, BLUR_FRAGMENT)
    private val copyProgram = Program(QUAD_VERTEX, COPY_FRAGMENT)

    private val film = makeTarget(FRAME_WIDTH, FRAME_HEIGHT)
    private val output = makeTarget(FRAME_WIDTH, FRAME_HEIGHT)
    private val glowA = makeTarget(FRAME_WIDTH / 8, FRAME_HEIGHT / 8)
    private val glowB = makeTarget(FRAME_WIDTH / 8, FRAME_HEIGHT / 8)
    private val histogramTarget = makeTarget(90, 135)
    private val meterTarget = makeTarget(24, 36)

    private val lutTexture = newTexture(GLES30.GL_TEXTURE_3D)
    var loadedLut: FilmLut.Key? = null
        private set

    fun uploadLut(lut: FilmLut) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexture)
        lut.data.position(0)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA16F, FilmLut.SIZE, FilmLut.SIZE, FilmLut.SIZE, 0,
            GLES30.GL_RGBA, GLES30.GL_FLOAT, lut.data,
        )
        loadedLut = lut.key
    }

    /**
     * Renders one frame into the output target.
     * [streamAspect] is short / long side of the upright camera image. [film] null = plain camera image.
     */
    fun render(cameraTexture: Int, textureMatrix: FloatArray, streamAspect: Float, film: FilmStock?, stops: Double) {
        val useFilm = film != null && loadedLut != null
        drawCamera(cameraTexture, textureMatrix, streamAspect, useFilm, this.film)

        val halation = if (useFilm) film!!.halation.toFloat() else 0f
        if (halation > 0f) drawGlow()

        // Underexposed negatives look grainier.
        val grain = if (useFilm) min(0.25, film!!.grain * (1 + 0.4 * max(0.0, -stops))) else 0.0

        gradeProgram.use()
        bind(output)
        texture(0, this.film.texture, gradeProgram, "uFilm")
        texture(1, glowA.texture, gradeProgram, "uGlow")
        GLES30.glUniform1f(gradeProgram.uniform("uHalation"), halation)
        GLES30.glUniform1f(gradeProgram.uniform("uGrain"), min(grain * 4, 0.9).toFloat())
        GLES30.glUniform2f(gradeProgram.uniform("uCells"), FRAME_WIDTH / 1.5f, FRAME_HEIGHT / 1.5f)
        GLES30.glUniform1ui(gradeProgram.uniform("uSeed"), Random.nextInt())
        quad()
    }

    /** Copies the output frame to the screen. */
    fun drawToScreen(width: Int, height: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        copy(output)
    }

    fun readHistogram(): Histogram {
        bind(histogramTarget)
        copy(output)
        return Histogram.fromRgba(readPixels(histogramTarget), histogramTarget.width * histogramTarget.height)
    }

    /** Average linear brightness of the untouched camera frame (0..1). */
    fun readCameraBrightness(cameraTexture: Int, textureMatrix: FloatArray, streamAspect: Float): Double {
        drawCamera(cameraTexture, textureMatrix, streamAspect, false, meterTarget)
        val pixels = readPixels(meterTarget)
        val count = meterTarget.width * meterTarget.height
        var sum = 0.0
        for (i in 0 until count) {
            fun linear(c: Int) = FilmLook.srgbToLinear((pixels.get(i * 4 + c).toInt() and 0xFF) / 255.0)
            sum += 0.2126 * linear(0) + 0.7152 * linear(1) + 0.0722 * linear(2)
        }
        return sum / count
    }

    /** The current output frame, top row first. */
    fun readBitmap(): Bitmap {
        bind(output)
        val pixels = readPixels(output)
        // GL rows run bottom-up, bitmaps top-down.
        val rowBytes = output.width * 4
        val flipped = ByteBuffer.allocateDirect(pixels.capacity())
        val row = ByteArray(rowBytes)
        for (y in output.height - 1 downTo 0) {
            pixels.position(y * rowBytes)
            pixels.get(row)
            flipped.put(row)
        }
        flipped.position(0)
        return Bitmap.createBitmap(output.width, output.height, Bitmap.Config.ARGB_8888)
            .apply { copyPixelsFromBuffer(flipped) }
    }

    // region passes

    private fun drawCamera(texture: Int, matrix: FloatArray, streamAspect: Float, useFilm: Boolean, target: Target) {
        filmProgram.use()
        bind(target)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES30.glUniform1i(filmProgram.uniform("uCamera"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexture)
        GLES30.glUniform1i(filmProgram.uniform("uLut"), 1)
        GLES30.glUniform1i(filmProgram.uniform("uUseFilm"), if (useFilm) 1 else 0)
        GLES30.glUniformMatrix4fv(filmProgram.uniform("uMatrix"), 1, false, matrix, 0)
        val (cropX, cropY) = cropToFilmFrame(streamAspect)
        GLES30.glUniform2f(filmProgram.uniform("uCrop"), cropX, cropY)
        quad()
    }

    /** Extracts bright highlights at 1/8 size and blurs them into [glowA]. */
    private fun drawGlow() {
        highlightProgram.use()
        bind(glowA)
        texture(0, film.texture, highlightProgram, "uFilm")
        GLES30.glUniform2f(highlightProgram.uniform("uTexel"), 1f / FRAME_WIDTH, 1f / FRAME_HEIGHT)
        quad()

        blurProgram.use()
        GLES30.glUniform1f(blurProgram.uniform("uSigma"), glowA.height * 0.012f)
        bind(glowB)
        texture(0, glowA.texture, blurProgram, "uSource")
        GLES30.glUniform2f(blurProgram.uniform("uStep"), 1f / glowA.width, 0f)
        quad()
        bind(glowA)
        texture(0, glowB.texture, blurProgram, "uSource")
        GLES30.glUniform2f(blurProgram.uniform("uStep"), 0f, 1f / glowA.height)
        quad()
    }

    private fun copy(source: Target) {
        copyProgram.use()
        texture(0, source.texture, copyProgram, "uSource")
        quad()
    }

    // endregion

    // region GL helpers

    private fun quad() = GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

    private fun bind(target: Target) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.framebuffer)
        GLES30.glViewport(0, 0, target.width, target.height)
    }

    private fun texture(unit: Int, texture: Int, program: Program, uniform: String) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLES30.glUniform1i(program.uniform(uniform), unit)
    }

    private fun readPixels(target: Target): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(target.width * target.height * 4).order(ByteOrder.nativeOrder())
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.framebuffer)
        GLES30.glReadPixels(0, 0, target.width, target.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer)
        return buffer
    }

    private fun makeTarget(width: Int, height: Int): Target {
        val texture = newTexture(GLES30.GL_TEXTURE_2D)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, width, height)
        val ids = IntArray(1)
        GLES30.glGenFramebuffers(1, ids, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ids[0])
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0,
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        check(status == GLES30.GL_FRAMEBUFFER_COMPLETE) { "Framebuffer ${width}x$height incomplete: $status" }
        return Target(width, height, texture, ids[0])
    }

    // endregion

    companion object {
        const val FRAME_WIDTH = 1280
        const val FRAME_HEIGHT = 1920

        /** Fraction of the upright camera image (width, height) that a portrait 2:3 frame covers. */
        fun cropToFilmFrame(streamAspect: Float): Pair<Float, Float> {
            val target = 2f / 3f
            return if (streamAspect > target) (target / streamAspect) to 1f else 1f to (streamAspect / target)
        }

        fun newTexture(type: Int): Int {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(type, ids[0])
            GLES30.glTexParameteri(type, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(type, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(type, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(type, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            if (type == GLES30.GL_TEXTURE_3D) {
                GLES30.glTexParameteri(type, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
            }
            return ids[0]
        }
    }
}

private class Program(vertex: String, fragment: String) {
    private val id: Int = GLES30.glCreateProgram()
    private val uniforms = HashMap<String, Int>()

    init {
        val shaders = listOf(compile(GLES30.GL_VERTEX_SHADER, vertex), compile(GLES30.GL_FRAGMENT_SHADER, fragment))
        shaders.forEach { GLES30.glAttachShader(id, it) }
        GLES30.glLinkProgram(id)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, ok, 0)
        check(ok[0] == GLES30.GL_TRUE) { "Program link failed: ${GLES30.glGetProgramInfoLog(id)}" }
        shaders.forEach { GLES30.glDeleteShader(it) }
    }

    fun use() = GLES30.glUseProgram(id)

    fun uniform(name: String): Int = uniforms.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] == GLES30.GL_TRUE) { "Shader compile failed: ${GLES30.glGetShaderInfoLog(shader)}" }
        return shader
    }
}
