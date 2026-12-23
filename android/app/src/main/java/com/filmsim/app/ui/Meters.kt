package com.filmsim.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.app.model.FilmStock
import com.filmsim.app.model.Histogram
import kotlin.math.abs
import kotlin.math.roundToInt

private const val RANGE = 3f

/**
 * Scale from -3 to +3 stops. Pale green is the film's latitude, bright green is ±1/3 stop,
 * and the needle is the current exposure error.
 */
@Composable
fun ExposureMeter(error: Double?, film: FilmStock, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(28.dp)) {
            fun x(stops: Float) = (stops.coerceIn(-RANGE, RANGE) + RANGE) / (2 * RANGE) * size.width
            fun band(from: Float, to: Float, color: Color) = drawRect(
                color, Offset(x(from), 4.dp.toPx()), Size(x(to) - x(from), 10.dp.toPx()),
            )
            band(-film.latitudeUnder.toFloat(), film.latitudeOver.toFloat(), Green.copy(alpha = 0.22f))
            band(-1f / 3, 1f / 3, Green.copy(alpha = 0.65f))
            for (i in -9..9) {
                val major = i % 3 == 0
                val top = (if (major) 2 else 5).dp.toPx()
                val length = (if (major) 14 else 8).dp.toPx()
                drawLine(
                    Color.White.copy(alpha = if (major) 0.9f else 0.4f),
                    Offset(x(i / 3f), top), Offset(x(i / 3f), top + length), 1.dp.toPx(),
                )
            }
            if (error != null) needle(x(error.toFloat()), error, color)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            for (v in -3..3) Text(if (v > 0) "+$v" else "$v", color = Grey, fontSize = 11.sp, lineHeight = 13.sp)
        }
    }
}

/** Points up at the scale, or sideways when the reading is off the scale. */
private fun DrawScope.needle(x: Float, error: Double, color: Color) {
    val half = 6.dp.toPx()
    val top = 17.dp.toPx()
    val bottom = 27.dp.toPx()
    val middle = (top + bottom) / 2
    val path = Path()
    if (abs(error) <= RANGE) {
        path.moveTo(x, top)
        path.lineTo(x + half, bottom)
        path.lineTo(x - half, bottom)
    } else {
        val direction = if (error > 0) -1 else 1  // from the tip back into the scale
        path.moveTo(x, middle)
        path.lineTo(x + direction * 2 * half, top)
        path.lineTo(x + direction * 2 * half, bottom)
    }
    path.close()
    drawPath(path, color)
}

/** Live RGB histogram (additive colours) with a white luminance line and clipping warnings. */
@Composable
fun HistogramView(histogram: Histogram, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.55f))) {
        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
            for (q in 1..3) {
                val x = size.width * q / 4
                drawLine(Color.White.copy(alpha = 0.15f), Offset(x, 0f), Offset(x, size.height))
            }
            drawPath(curve(histogram.red, true), Color(0xCCFF2626), blendMode = BlendMode.Screen)
            drawPath(curve(histogram.green, true), Color(0xCC26FF33), blendMode = BlendMode.Screen)
            drawPath(curve(histogram.blue, true), Color(0xE63366FF), blendMode = BlendMode.Screen)
            drawPath(curve(histogram.luma, false), Color.White.copy(alpha = 0.9f), style = Stroke(1.dp.toPx()))
        }
        if (histogram.clippedShadows > 0.02f) {
            ClipLabel("▼${percent(histogram.clippedShadows)}", Color(0xCC2962FF), Modifier.align(Alignment.TopStart))
        }
        if (histogram.clippedHighlights > 0.02f) {
            ClipLabel("▲${percent(histogram.clippedHighlights)}", Color(0xCCE53935), Modifier.align(Alignment.TopEnd))
        }
    }
}

private fun DrawScope.curve(values: FloatArray, closed: Boolean) = Path().apply {
    val step = size.width / (values.size - 1)
    if (closed) moveTo(0f, size.height)
    values.forEachIndexed { i, v ->
        val y = size.height * (1 - v)
        if (i == 0 && !closed) moveTo(0f, y) else lineTo(i * step, y)
    }
    if (closed) {
        lineTo(size.width, size.height)
        close()
    }
}

private fun percent(v: Float) = "${(v * 100).roundToInt()}%"

@Composable
private fun ClipLabel(text: String, color: Color, modifier: Modifier) {
    Text(
        text,
        modifier.padding(3.dp).background(color, RoundedCornerShape(3.dp)).padding(horizontal = 3.dp),
        color = Color.White, fontSize = 9.sp, lineHeight = 12.sp,
    )
}
