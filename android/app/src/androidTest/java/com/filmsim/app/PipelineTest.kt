package com.filmsim.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES11Ext
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filmsim.app.model.FilmLook
import com.filmsim.app.model.FilmStock
import com.filmsim.app.render.FilmLut
import com.filmsim.app.render.FilmPipeline
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Renders synthetic frames through the real shaders, off screen. */
@RunWith(AndroidJUnit4::class)
class PipelineTest {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private lateinit var pipeline: FilmPipeline

    @Before
    fun createContext() {
        assertTrue(EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0))
        val configs = arrayOfNulls<EGLConfig>(1)
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x40, // EGL_OPENGL_ES3_BIT
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE,
        )
        assertTrue(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, IntArray(1), 0))
        val context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        val surface = EGL14.eglCreatePbufferSurface(
            display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
        )
        assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context))
        pipeline = FilmPipeline()
    }

    @After
    fun releaseContext() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglReleaseThread()
    }

    private fun render(film: FilmStock?, eighths: Int = 0, draw: (Canvas) -> Unit): Bitmap {
        val texture = FilmPipeline.newTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
        val surfaceTexture = SurfaceTexture(texture)
        surfaceTexture.setDefaultBufferSize(1080, 1440)
        val surface = Surface(surfaceTexture)
        val canvas = surface.lockCanvas(null)
        draw(canvas)
        surface.unlockCanvasAndPost(canvas)
        surfaceTexture.updateTexImage()
        val matrix = FloatArray(16)
        surfaceTexture.getTransformMatrix(matrix)
        if (film != null) pipeline.uploadLut(FilmLut.build(film, FilmLut.Key(film.id, eighths)))
        pipeline.render(texture, matrix, 0.75f, film, eighths / 8.0)
        val bitmap = pipeline.readBitmap()
        surface.release()
        surfaceTexture.release()
        return bitmap
    }

    private fun assertColor(name: String, expected: Int, actual: Int, tolerance: Int = 4) {
        val worst = maxOf(
            abs(Color.red(expected) - Color.red(actual)),
            abs(Color.green(expected) - Color.green(actual)),
            abs(Color.blue(expected) - Color.blue(actual)),
        )
        assertTrue("$name: expected ${Integer.toHexString(expected)}, got ${Integer.toHexString(actual)}", worst <= tolerance)
    }

    private fun solid(color: Int): (Canvas) -> Unit = { it.drawColor(color) }

    @Test
    fun imageIsUprightAndCroppedToTwoByThree() {
        val image = render(null) { canvas ->
            val paint = Paint()
            fun box(color: Int, l: Float, t: Float, r: Float, b: Float) =
                canvas.drawRect(l, t, r, b, paint.apply { this.color = color })
            box(Color.RED, 0f, 0f, 540f, 720f)
            box(Color.GREEN, 540f, 0f, 1080f, 720f)
            box(Color.BLUE, 0f, 720f, 540f, 1440f)
            box(Color.WHITE, 540f, 720f, 1080f, 1440f)
            box(Color.BLACK, 0f, 0f, 56f, 1440f)  // outside the 960 px wide crop
        }
        assertEquals(1280, image.width)
        assertEquals(1920, image.height)
        assertColor("top left", Color.RED, image.getPixel(10, 10))
        assertColor("top right", Color.GREEN, image.getPixel(1270, 10))
        assertColor("bottom left", Color.BLUE, image.getPixel(10, 1910))
        assertColor("bottom right", Color.WHITE, image.getPixel(1270, 1910))
    }

    @Test
    fun filmLookMatchesTheIosRenderer() {
        val film = FilmStock.SUPERIA_XTRA400.copy(grain = 0.0)
        val image = render(film, eighths = 4, solid(Color.rgb(128, 127, 127)))
        assertColor("film LUT", Color.rgb(153, 154, 154), image.getPixel(640, 960), 2)
    }

    @Test
    fun colorsGoThroughTheRightPartOfTheTable() {
        val film = FilmStock.KODAK_GOLD200.copy(grain = 0.0)
        for (color in listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.WHITE, Color.rgb(200, 90, 40), Color.rgb(30, 80, 190))) {
            val expected = FloatArray(3)
            fun linear(v: Int) = FilmLook.srgbToLinear(v / 255.0)
            FilmLook.render(linear(Color.red(color)), linear(Color.green(color)), linear(Color.blue(color)), film, 1.0, expected, 0)
            val actual = render(film, 0, solid(color)).getPixel(640, 960)
            assertColor(Integer.toHexString(color), Color.rgb(expected[0], expected[1], expected[2]), actual, 8)
        }
    }

    @Test
    fun everyFilmRendersAndGrainKeepsTheBrightness() {
        for (film in FilmStock.ALL) {
            val clean = Color.green(render(film.copy(grain = 0.0), 0, solid(Color.GRAY)).getPixel(640, 960))
            val grainy = render(film, 0, solid(Color.GRAY))
            val samples = (0 until 4000).map { Color.green(grainy.getPixel(it * 37 % 1280, it * 53 % 1920)) }
            assertEquals("${film.name} mean", clean.toDouble(), samples.average(), 4.0)
            assertTrue("${film.name} has no grain", samples.max() - samples.min() >= 4)
        }
    }

    @Test
    fun halationGlowsRedAroundHighlights() {
        val image = render(FilmStock.CINESTILL800_T.copy(grain = 0.0), 0) { canvas ->
            canvas.drawColor(Color.BLACK)
            canvas.drawRect(440f, 620f, 640f, 820f, Paint().apply { color = Color.WHITE })
        }
        // The square's left edge is at (440 - 60) / 960 * 1280 = 507 px.
        val near = image.getPixel(495, 960)
        val far = image.getPixel(100, 960)
        assertTrue("near ${Integer.toHexString(near)}", Color.red(near) > Color.blue(near) + 20)
        assertTrue("glow reaches too far: ${Integer.toHexString(far)}", Color.red(far) < 40)
    }

    @Test
    fun histogramSeesTheSimulatedFrame() {
        render(FilmStock.HP5, -16, solid(Color.GRAY))
        val dark = pipeline.readHistogram().luma.indexOfFirst { it == 1f }
        render(FilmStock.HP5, 8, solid(Color.GRAY))
        val bright = pipeline.readHistogram().luma.indexOfFirst { it == 1f }
        assertTrue("dark bin $dark, bright bin $bright", dark in 1..20 && bright in 38..62)
    }
}
