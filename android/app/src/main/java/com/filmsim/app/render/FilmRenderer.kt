package com.filmsim.app.render

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import android.util.Size
import android.view.Surface
import com.filmsim.app.model.ExposureMath
import com.filmsim.app.model.FilmStock
import com.filmsim.app.model.Histogram
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.roundToInt

/** Something that wants a Surface to draw camera frames into (a CameraX SurfaceRequest). */
interface FrameSource {
    val resolution: Size

    /** Hands over the surface. [onReleased] must run once the camera no longer uses it. */
    fun provide(surface: Surface, onReleased: () -> Unit)

    /** The surface died with its GL context: ask again for a new one. */
    fun invalidate()
}

/** Draws camera frames as simulated film. Callbacks named on* arrive on background threads. */
class FilmRenderer : GLSurfaceView.Renderer {
    data class Params(
        val film: FilmStock = FilmStock.DEFAULT,
        val aperture: Double = ExposureMath.DEFAULT_APERTURE,
        val shutter: Double = ExposureMath.DEFAULT_SHUTTER,
        val calibration: Double = 0.0,
        /** Show the plain phone image (A/B comparison). */
        val bypass: Boolean = false,
    )

    /** [cameraBrightness] is the average linear brightness of the untouched camera frame. */
    class FrameStats(val histogram: Histogram, val cameraBrightness: Double)

    private class Input(val source: FrameSource, val texture: Int, val surfaceTexture: SurfaceTexture) {
        // The upright (portrait) image: short side / long side.
        val aspect = source.resolution.run { minOf(width, height).toFloat() / maxOf(width, height) }
        var released = false
    }

    @Volatile var params = Params()

    /** Scene brightness implied by the phone's exposure settings, EV at ISO 100. */
    @Volatile var sceneEV: Double? = null
    @Volatile var requestRender: () -> Unit = {}
    @Volatile var runOnGlThread: (() -> Unit) -> Unit = {}
    @Volatile var onStats: (FrameStats) -> Unit = {}
    @Volatile var onError: (String) -> Unit = {}

    private val pendingSource = AtomicReference<FrameSource?>()
    private val pendingCapture = AtomicReference<((Bitmap) -> Unit)?>()

    private val lutBuilder = Executors.newSingleThreadExecutor()
    private val luts = ConcurrentHashMap<FilmLut.Key, FilmLut>()
    @Volatile private var building: FilmLut.Key? = null

    // GL thread only.
    private var pipeline: FilmPipeline? = null
    private var input: Input? = null
    private val matrix = FloatArray(16)
    private var width = 0
    private var height = 0
    private var frames = 0
    private var hasFrame = false

    fun setSource(source: FrameSource) {
        pendingSource.set(source)
        requestRender()
    }

    /** Delivers the next rendered frame as a bitmap. */
    fun capture(callback: (Bitmap) -> Unit) {
        pendingCapture.set(callback)
        requestRender()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // A new GL context: everything created in the old one is gone.
        val old = input
        input = null
        hasFrame = false
        pipeline = try {
            FilmPipeline()
        } catch (e: IllegalStateException) {
            Log.e(TAG, "GL setup failed", e)
            onError(e.message ?: "GL setup failed")
            null
        }
        old?.source?.invalidate()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        val pipeline = pipeline
        if (pipeline == null) {
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            return
        }
        pendingSource.getAndSet(null)?.let(::connect)

        val input = input
        if (input != null && !input.released) {
            input.surfaceTexture.updateTexImage()
            if (input.surfaceTexture.timestamp != 0L) {
                renderFrame(pipeline, input)
                hasFrame = true
            }
        }
        if (hasFrame) {
            pipeline.drawToScreen(width, height)
        } else {
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }
    }

    private fun renderFrame(pipeline: FilmPipeline, input: Input) {
        input.surfaceTexture.getTransformMatrix(matrix)
        val p = params
        val stops = sceneEV
            ?.let { ExposureMath.exposureError(it + p.calibration, p.film.iso, p.aperture, p.shutter) }
            ?.coerceIn(-8.0, 8.0) ?: 0.0

        val lut = lutFor(p.film, stops)
        if (lut != null && pipeline.loadedLut != lut.key) pipeline.uploadLut(lut)

        pipeline.render(input.texture, matrix, input.aspect, if (p.bypass) null else p.film, stops)

        pendingCapture.getAndSet(null)?.invoke(pipeline.readBitmap())

        frames++
        if (frames % 3 == 0) {  // about 10 updates per second
            val brightness = pipeline.readCameraBrightness(input.texture, matrix, input.aspect)
            onStats(FrameStats(pipeline.readHistogram(), brightness))
        }
    }

    /** The lookup table for this look, or null while it is being built in the background. */
    private fun lutFor(film: FilmStock, stops: Double): FilmLut? {
        val key = FilmLut.Key(film.id, (stops * 8).roundToInt())
        luts[key]?.let { return it }
        if (building == null) {
            building = key
            lutBuilder.execute {
                if (luts.size > 48) luts.clear()
                luts[key] = FilmLut.build(film, key)
                building = null
                requestRender()
            }
        }
        return null
    }

    private fun connect(source: FrameSource) {
        val texture = FilmPipeline.newTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
        val surfaceTexture = SurfaceTexture(texture)
        surfaceTexture.setDefaultBufferSize(source.resolution.width, source.resolution.height)
        surfaceTexture.setOnFrameAvailableListener { requestRender() }
        val surface = Surface(surfaceTexture)
        val next = Input(source, texture, surfaceTexture)
        val owner = pipeline
        input = next
        source.provide(surface) {
            // On the GL thread, so the surface never disappears in the middle of a frame.
            runOnGlThread {
                next.released = true
                surface.release()
                surfaceTexture.release()
                // Only delete the texture if its GL context is still the current one.
                if (pipeline === owner) GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
            }
        }
    }

    private companion object {
        const val TAG = "FilmRenderer"
    }
}
