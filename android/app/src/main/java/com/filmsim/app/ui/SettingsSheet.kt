package com.filmsim.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.app.AppModel
import com.filmsim.app.model.ExposureMath
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(model: AppModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Heading("Kalibrasi")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Koreksi meter", Modifier.weight(1f))
                StepButton("−", "Kurangi koreksi") { model.selectCalibration(step(model.calibration, -1)) }
                Text(ExposureMath.formatStops(model.calibration), fontWeight = FontWeight.SemiBold)
                StepButton("+", "Tambah koreksi") { model.selectCalibration(step(model.calibration, 1)) }
            }
            Note(
                "Bandingkan EV di aplikasi dengan lightmeter asli pada objek yang sama. " +
                    "Kalau lightmeter menunjukkan EV lebih tinggi, naikkan nilai ini.",
            )

            Heading("Film: ${model.film.name}")
            Text(
                String.format(
                    Locale.US, "ISO %.0f · latitude −%.1f / +%.1f stop",
                    model.film.iso, model.film.latitudeUnder, model.film.latitudeOver,
                ),
            )
            Note(model.film.note)

            Heading("Cara pakai")
            Note(
                "• Hijau terang pada meter = exposure pas (±⅓ stop).\n" +
                    "• Hijau samar = masih dalam latitude film.\n" +
                    "• Tahan A/B untuk melihat gambar asli HP.\n" +
                    "• Tombol bulat menyimpan frame simulasi ke Galeri.",
            )

            OutlinedButton(model::resetToDefaults, Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Reset ke f/9.0 · 1/120 · 31mm")
            }
        }
    }
}

/** Moves the calibration by a third of a stop, staying on exact thirds. */
private fun step(value: Double, direction: Int): Double = (Math.round(value * 3) + direction) / 3.0

@Composable
private fun Heading(text: String) =
    Text(text, Modifier.padding(top = 8.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Note(text: String) = Text(text, color = Color(0xFFB0B0B5), fontSize = 13.sp, lineHeight = 18.sp)

@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) =
    FilledTonalButton(onClick, Modifier.semantics { contentDescription = description }) { Text(symbol, fontSize = 18.sp) }
