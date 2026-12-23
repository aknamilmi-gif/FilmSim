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
            Heading("Calibration")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Meter correction", Modifier.weight(1f))
                StepButton("−", "Decrease correction") { model.selectCalibration(step(model.calibration, -1)) }
                Text(ExposureMath.formatStops(model.calibration), fontWeight = FontWeight.SemiBold)
                StepButton("+", "Increase correction") { model.selectCalibration(step(model.calibration, 1)) }
            }
            Note(
                "Compare the EV in the app with a real light meter on the same subject. " +
                    "If the light meter shows a higher EV, raise this value.",
            )

            Heading("Film: ${model.film.name}")
            Text(
                String.format(
                    Locale.US, "ISO %.0f · latitude −%.1f / +%.1f stops",
                    model.film.iso, model.film.latitudeUnder, model.film.latitudeOver,
                ),
            )
            Note(model.film.note)

            Heading("How to use")
            Note(
                "• Bright green on the meter = correct exposure (±⅓ stop).\n" +
                    "• Faint green = still within the film's latitude.\n" +
                    "• Hold A/B to see the phone's original image.\n" +
                    "• The round button saves the simulated frame to the Gallery.",
            )

            OutlinedButton(model::resetToDefaults, Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Reset to f/9.0 · 1/120 · 31mm")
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
