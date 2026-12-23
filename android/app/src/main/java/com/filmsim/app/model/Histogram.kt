package com.filmsim.app.model

import java.nio.ByteBuffer

/** RGB + luminance histogram of the simulated frame, normalised to 0..1 for drawing. */
class Histogram(
    val red: FloatArray,
    val green: FloatArray,
    val blue: FloatArray,
    val luma: FloatArray,
    /** Fraction of pixels with a clipped channel (>= 250). */
    val clippedHighlights: Float,
    /** Fraction of pixels that are almost black (luma <= 5). */
    val clippedShadows: Float,
) {
    companion object {
        const val BINS = 64

        val EMPTY = Histogram(FloatArray(BINS), FloatArray(BINS), FloatArray(BINS), FloatArray(BINS), 0f, 0f)

        /** Builds a histogram from [pixelCount] 8-bit RGBA pixels. */
        fun fromRgba(pixels: ByteBuffer, pixelCount: Int): Histogram {
            val r = FloatArray(BINS)
            val g = FloatArray(BINS)
            val b = FloatArray(BINS)
            val l = FloatArray(BINS)
            var high = 0
            var low = 0
            for (i in 0 until pixelCount) {
                val pr = pixels.get(i * 4).toInt() and 0xFF
                val pg = pixels.get(i * 4 + 1).toInt() and 0xFF
                val pb = pixels.get(i * 4 + 2).toInt() and 0xFF
                val y = (54 * pr + 183 * pg + 19 * pb) shr 8
                r[pr shr 2]++
                g[pg shr 2]++
                b[pb shr 2]++
                l[y shr 2]++
                if (pr >= 250 || pg >= 250 || pb >= 250) high++
                if (y <= 5) low++
            }
            // Scale by the tallest inner bin so a spike at pure black/white does not flatten the rest.
            fun innerMax(v: FloatArray): Float {
                var m = 1f
                for (i in 1 until v.size - 1) if (v[i] > m) m = v[i]
                return m
            }
            fun normalise(v: FloatArray, peak: Float) = FloatArray(v.size) { (v[it] / peak).coerceAtMost(1f) }

            val rgbPeak = maxOf(innerMax(r), innerMax(g), innerMax(b))
            val count = pixelCount.coerceAtLeast(1).toFloat()
            return Histogram(
                normalise(r, rgbPeak), normalise(g, rgbPeak), normalise(b, rgbPeak),
                normalise(l, innerMax(l)), high / count, low / count,
            )
        }
    }
}
