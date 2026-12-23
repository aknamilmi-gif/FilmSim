package com.filmsim.app.model

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Builds the colour lookup table that turns a phone frame into a simulated film frame.
 * Same maths as FilmSim/Models/FilmLook.swift:
 * sRGB -> linear -> exposure gain -> saturation -> per-channel log exposure and colour shifts ->
 * characteristic curve (toe / straight line / shoulder) -> sRGB -> black lift.
 */
object FilmLook {
    const val MIDDLE_GREY = 0.18

    /** Upper asymptote of the shoulder, in stops above grey (2.47 = pure white). */
    private const val SHOULDER_CEILING = 2.6

    /** How deep the toe can go below its start, in stops. */
    private const val TOE_DEPTH = 3.5

    fun srgbToLinear(v: Double): Double =
        if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

    fun linearToSrgb(v: Double): Double {
        val c = v.coerceIn(0.0, 1.0)
        return if (c <= 0.0031308) c * 12.92 else 1.055 * c.pow(1 / 2.4) - 0.055
    }

    /** Characteristic curve: exposure in stops relative to grey -> linear display value. */
    fun tone(stops: Double, film: FilmStock): Double {
        val a = film.contrast
        val s = film.shoulder
        val t = film.toe
        val out = when {
            stops > s -> {
                val h = max(0.3, SHOULDER_CEILING - a * s)
                a * s + h * (1 - exp(-a * (stops - s) / h))
            }
            stops < t -> a * t - TOE_DEPTH * (1 - exp(-a * (t - stops) / TOE_DEPTH))
            else -> a * stops
        }
        return min(1.0, MIDDLE_GREY * 2.0.pow(out))
    }

    /** Maps one linear colour to an sRGB-encoded film colour, written to [out] at [offset]. */
    fun render(r: Double, g: Double, b: Double, film: FilmStock, gain: Double, out: FloatArray, offset: Int) {
        val lr = r * gain
        val lg = g * gain
        val lb = b * gain
        if (film.kind == FilmKind.BLACK_WHITE) {
            val y = max(lr * film.mono.r + lg * film.mono.g + lb * film.mono.b, 1e-6)
            val v = encode(log2(y / MIDDLE_GREY), film)
            out[offset] = v
            out[offset + 1] = v
            out[offset + 2] = v
            return
        }
        val luma = max(0.2126 * lr + 0.7152 * lg + 0.0722 * lb, 1e-6)
        val lumaStops = log2(luma / MIDDLE_GREY)
        val shadow = (-lumaStops / 3).coerceIn(0.0, 1.0)
        val high = (lumaStops / 3).coerceIn(0.0, 1.0)

        fun channel(v: Double, balance: Double, shadowTint: Double, highTint: Double): Float {
            val saturated = max(luma + (v - luma) * film.saturation, 1e-6)
            return encode(log2(saturated / MIDDLE_GREY) + balance + shadowTint * shadow + highTint * high, film)
        }
        out[offset] = channel(lr, film.balance.r, film.shadowTint.r, film.highlightTint.r)
        out[offset + 1] = channel(lg, film.balance.g, film.shadowTint.g, film.highlightTint.g)
        out[offset + 2] = channel(lb, film.balance.b, film.shadowTint.b, film.highlightTint.b)
    }

    private fun encode(stops: Double, film: FilmStock): Float =
        (film.blackLift + (1 - film.blackLift) * linearToSrgb(tone(stops, film))).toFloat()

    /** RGBA float cube, red varying fastest (the layout glTexImage3D expects). sRGB in, sRGB out. */
    fun makeCube(film: FilmStock, stops: Double, n: Int): FloatArray {
        val gain = 2.0.pow(stops)
        val levels = DoubleArray(n) { srgbToLinear(it.toDouble() / (n - 1)) }
        val values = FloatArray(n * n * n * 4)
        var i = 0
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
            render(levels[r], levels[g], levels[b], film, gain, values, i)
            values[i + 3] = 1f
            i += 4
        }
        return values
    }
}
