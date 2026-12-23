package com.filmsim.app

import com.filmsim.app.model.ExposureMath
import com.filmsim.app.model.FilmKind
import com.filmsim.app.model.FilmLook
import com.filmsim.app.model.FilmStock
import com.filmsim.app.model.Histogram
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {
    private fun render(film: FilmStock, stops: Double, r: Int, g: Int, b: Int): List<Int> {
        val out = FloatArray(3)
        fun linear(v: Int) = FilmLook.srgbToLinear(v / 255.0)
        FilmLook.render(linear(r), linear(g), linear(b), film, 2.0.pow(stops), out, 0)
        return out.map { (it * 255).roundToInt() }
    }

    @Test
    fun exposureErrorOfTheDefaultCamera() {
        fun error(scene: Double, iso: Double) = ExposureMath.exposureError(scene, iso, 9.0, 1.0 / 120)
        assertEquals(13.25, ExposureMath.ev(9.0, 1.0 / 120), 0.01)
        assertEquals(3.75, error(15.0, 400.0), 0.01)
        assertEquals(-0.25, error(12.0, 200.0), 0.01)
        assertEquals(-4.25, error(7.0, 400.0), 0.01)
    }

    @Test
    fun meterReadsSunlight() {
        // Sunny 16: f/16 at 1/100 and ISO 100 is about EV 15.
        assertEquals(14.6, ExposureMath.sceneEV100(16.0, 1.0 / 100, 100.0), 0.1)
        // The same light metered by a phone at f/1.6.
        assertEquals(14.3, ExposureMath.sceneEV100(1.6, 1.0 / 4000, 50.0), 0.1)
    }

    @Test
    fun suggestedSettingsAreExactlyCorrect() {
        val scene = 12.3
        val shutter = ExposureMath.idealShutter(scene, 400.0, 9.0)
        val aperture = ExposureMath.idealAperture(scene, 400.0, 1.0 / 120)
        assertEquals(0.0, ExposureMath.exposureError(scene, 400.0, 9.0, shutter), 1e-9)
        assertEquals(0.0, ExposureMath.exposureError(scene, 400.0, aperture, 1.0 / 120), 1e-9)
    }

    @Test
    fun focalLengthFollowsTheSensorCrop() {
        // A full-frame 36x24 sensor streaming 3:2 is its own 35mm equivalent.
        assertEquals(50.0, ExposureMath.baseFocalLength(50.0, 36.0, 24.0, 1.5), 1e-9)
        // 4:3 sensor, 4:3 stream: the long side is kept whole.
        assertEquals(6.0 * 36 / 9.6, ExposureMath.baseFocalLength(6.0, 9.6, 7.2, 4.0 / 3), 1e-6)
        // 16:9 stream: full sensor width, then the 2:3 crop takes 1.5 / (16/9) of it.
        assertEquals(6.0 * 36 / (9.6 * 0.84375), ExposureMath.baseFocalLength(6.0, 9.6, 7.2, 16.0 / 9), 1e-6)
    }

    @Test
    fun matchesTheIosRenderer() {
        // Measured by Tools/RenderCheck on macOS: film LUT at +0.5 stop.
        val expected = listOf(153, 154, 154)
        val actual = render(FilmStock.SUPERIA_XTRA400, 0.5, 128, 127, 127)
        expected.zip(actual).forEach { (e, a) -> assertEquals("$actual", e.toDouble(), a.toDouble(), 1.0) }
    }

    @Test
    fun everyFilmBrightensWithExposure() {
        for (film in FilmStock.ALL) {
            val steps = (-6..5).map { render(film, it.toDouble(), 118, 118, 118).sum() }
            assertEquals(film.name, steps.sorted(), steps)
            assertTrue(film.name, steps.last() - steps.first() > 400)
        }
    }

    @Test
    fun blackAndWhiteFilmsAreNeutral() {
        for (film in FilmStock.ALL.filter { it.kind == FilmKind.BLACK_WHITE }) {
            assertEquals(film.name, 1, render(film, 0.0, 200, 90, 30).distinct().size)
        }
    }

    @Test
    fun cubeStoresRedFastest() {
        val film = FilmStock.KODAK_GOLD200
        val n = 5
        val cube = FilmLook.makeCube(film, 0.0, n)
        val index = (1 * n * n + 2 * n + 4) * 4  // b=1, g=2, r=4
        val out = FloatArray(3)
        fun level(i: Int) = FilmLook.srgbToLinear(i / 4.0)
        FilmLook.render(level(4), level(2), level(1), film, 1.0, out, 0)
        for (c in 0..2) assertEquals(out[c], cube[index + c], 0f)
        assertEquals(1f, cube[index + 3], 0f)
    }

    @Test
    fun histogramCountsClipping() {
        val pixels = ByteBuffer.allocate(16)
        for (v in listOf(255, 0, 128, 128)) repeat(4) { pixels.put(v.toByte()) }
        val histogram = Histogram.fromRgba(pixels, 4)
        assertEquals(0.25f, histogram.clippedHighlights, 0f)
        assertEquals(0.25f, histogram.clippedShadows, 0f)
        assertEquals(1f, histogram.luma[32], 0f)
    }

    @Test
    fun verdictUsesTheFilmLatitude() {
        assertEquals(Verdict.CORRECT, Verdict.of(-0.3, FilmStock.XP2))
        assertEquals(Verdict.TOO_DARK, Verdict.of(-1.5, FilmStock.XP2))
        assertEquals(Verdict.DARK_OK, Verdict.of(-1.5, FilmStock.PORTRA400))
        assertEquals(Verdict.BRIGHT_OK, Verdict.of(3.5, FilmStock.PORTRA400))
        assertEquals(Verdict.TOO_BRIGHT, Verdict.of(3.5, FilmStock.HP5))
        assertEquals(Verdict.MEASURING, Verdict.of(null, FilmStock.HP5))
    }
}
