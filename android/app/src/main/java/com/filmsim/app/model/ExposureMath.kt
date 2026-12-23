package com.filmsim.app.model

import java.util.Locale
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal fun log2(x: Double): Double = ln(x) / ln(2.0)

/** Light-meter maths. All EV values use the usual definition EV = log2(N² / t). */
object ExposureMath {
    val APERTURES = listOf(1.4, 1.8, 2.0, 2.8, 3.5, 4.0, 4.5, 5.6, 6.3, 8.0, 9.0, 10.0, 11.0, 13.0, 16.0, 22.0)
    val SHUTTERS = listOf(
        1.0 / 2000, 1.0 / 1000, 1.0 / 500, 1.0 / 250, 1.0 / 125, 1.0 / 120, 1.0 / 100,
        1.0 / 60, 1.0 / 30, 1.0 / 15, 1.0 / 8, 1.0 / 4, 1.0 / 2, 1.0,
    )
    val FOCAL_LENGTHS = listOf(24.0, 28.0, 31.0, 35.0, 40.0, 50.0, 85.0, 105.0)

    const val DEFAULT_APERTURE = 9.0
    const val DEFAULT_SHUTTER = 1.0 / 120
    const val DEFAULT_FOCAL_LENGTH = 31.0

    fun ev(aperture: Double, shutter: Double): Double = log2(aperture * aperture / shutter)

    /** Scene brightness as EV at ISO 100, from the settings the phone's auto-exposure chose. */
    fun sceneEV100(aperture: Double, shutter: Double, iso: Double): Double =
        ev(aperture, shutter) - log2(iso / 100)

    fun requiredEV(sceneEV100: Double, filmISO: Double): Double = sceneEV100 + log2(filmISO / 100)

    /** Exposure error of the film camera in stops. Positive = over, negative = under. */
    fun exposureError(sceneEV100: Double, filmISO: Double, aperture: Double, shutter: Double): Double =
        requiredEV(sceneEV100, filmISO) - ev(aperture, shutter)

    fun idealShutter(sceneEV100: Double, filmISO: Double, aperture: Double): Double =
        aperture * aperture / 2.0.pow(requiredEV(sceneEV100, filmISO))

    fun idealAperture(sceneEV100: Double, filmISO: Double, shutter: Double): Double =
        sqrt(shutter * 2.0.pow(requiredEV(sceneEV100, filmISO)))

    /**
     * How far (in stops, zero or negative) the scene is below what auto-exposure could reach,
     * judged from the average linear brightness of the phone's frame. Only meaningful when the
     * phone reports that it ran out of exposure range.
     */
    fun darknessOffset(meanLinear: Double): Double =
        log2(max(meanLinear, 1e-4) / FilmLook.MIDDLE_GREY).coerceIn(-6.0, 0.0)

    /**
     * 35mm-equivalent focal length, at zoom 1x, of the 2:3 frame cropped out of the camera stream.
     * [sensorWidthMm] x [sensorHeightMm] is the active sensor area; [streamAspect] is long / short side.
     */
    fun baseFocalLength(
        lensFocalMm: Double,
        sensorWidthMm: Double,
        sensorHeightMm: Double,
        streamAspect: Double,
    ): Double {
        val sensorLong = max(sensorWidthMm, sensorHeightMm)
        val sensorShort = minOf(sensorWidthMm, sensorHeightMm)
        // The stream is the largest rectangle of its aspect that fits the sensor.
        var long = minOf(sensorLong, sensorShort * streamAspect)
        // Cropping to 2:3 shortens the long side only when the stream is wider than 3:2.
        if (streamAspect > 1.5) long *= 1.5 / streamAspect
        return lensFocalMm * 36.0 / long
    }

    fun formatShutter(t: Double): String = when {
        t >= 1 && t == Math.rint(t) -> String.format(Locale.US, "%.0fs", t)
        t >= 1 -> String.format(Locale.US, "%.1fs", t)
        else -> "1/${(1 / t).roundToInt()}"
    }

    fun formatAperture(n: Double): String =
        if (n < 10) String.format(Locale.US, "f/%.1f", n) else String.format(Locale.US, "f/%.0f", n)

    fun formatFocal(mm: Double): String = String.format(Locale.US, "%.0fmm", mm)

    fun formatStops(ev: Double): String = String.format(Locale.US, "%+.1f EV", ev)
}
