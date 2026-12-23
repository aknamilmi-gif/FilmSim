package com.filmsim.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.filmsim.app.AppModel
import com.filmsim.app.Verdict
import com.filmsim.app.model.ExposureMath
import com.filmsim.app.model.FilmKind
import com.filmsim.app.model.FilmStock
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal val Green = Color(0xFF30D158)
internal val Yellow = Color(0xFFFFD60A)
internal val Red = Color(0xFFFF453A)
internal val Grey = Color(0xFF9A9A9F)
private val Orange = Color(0xFFFF9500)

private val Verdict.color: Color
    get() = when (this) {
        Verdict.MEASURING -> Grey
        Verdict.CORRECT -> Green
        Verdict.DARK_OK, Verdict.BRIGHT_OK -> Yellow
        Verdict.TOO_DARK, Verdict.TOO_BRIGHT -> Red
    }

@Composable
fun FilmSimScreen(model: AppModel) {
    var showSettings by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TopBar(model)
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Preview(model) }
        Meter(model)
        Controls(model)
        BottomBar(model, onSettings = { showSettings = true })
    }

    if (showSettings) SettingsSheet(model, onDismiss = { showSettings = false })
}

// region top bar

@Composable
private fun TopBar(model: AppModel) {
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        FilmMenu(model, Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                model.sceneEV100?.let { String.format(Locale.US, "EV %.1f", it) } ?: "EV --",
                color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            )
            model.phoneExposure?.let {
                Text(
                    "Phone ISO ${it.iso.roundToInt()} · ${ExposureMath.formatShutter(it.shutter)} · " +
                        ExposureMath.formatAperture(it.aperture),
                    color = Grey, fontSize = 11.sp, lineHeight = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun FilmMenu(model: AppModel, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(Modifier.clickable(role = Role.Button) { open = true }) {
            Text(
                "${model.film.name} ▾", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text("ISO ${model.film.iso.roundToInt()}", color = Orange, fontSize = 12.sp, lineHeight = 14.sp)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            for ((kind, title) in listOf(FilmKind.COLOR to "Colour film", FilmKind.BLACK_WHITE to "Black and white film")) {
                Text(title, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = Grey, fontSize = 12.sp)
                for (stock in FilmStock.ALL.filter { it.kind == kind }) {
                    MenuItem("${stock.name} · ${stock.iso.roundToInt()}", stock == model.film) {
                        model.selectFilm(stock)
                        open = false
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = if (selected) Orange else Color.White) },
        trailingIcon = { if (selected) Text("✓", color = Orange) },
        onClick = onClick,
    )
}

// endregion

// region preview

@Composable
private fun Preview(model: AppModel) {
    Box(Modifier.aspectRatio(2f / 3f).background(Color(0xFF141414))) {
        CameraGate(model)

        Badge(
            listOf(
                ExposureMath.formatAperture(model.aperture),
                ExposureMath.formatShutter(model.shutter),
                ExposureMath.formatFocal(model.focalLength),
            ).joinToString(" · "),
            Color.Black.copy(alpha = 0.55f),
            Modifier.align(Alignment.TopStart).padding(8.dp),
        )
        HistogramView(
            model.histogram,
            Modifier.align(Alignment.TopEnd).padding(8.dp).size(width = 128.dp, height = 64.dp),
        )

        val note = when {
            model.error != null -> model.error!! to Red
            model.bypass -> "ORIGINAL" to Color.Gray
            else -> model.focalLengthNote?.let { it to Orange }
        }
        if (note != null) {
            Badge(
                note.first, note.second.copy(alpha = 0.75f),
                Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 8.dp, end = 96.dp),
            )
        }
        model.exposureError?.let {
            Badge(
                ExposureMath.formatStops(it), Color.Black.copy(alpha = 0.55f),
                Modifier.align(Alignment.BottomEnd).padding(8.dp), model.verdict.color,
            )
        }
    }
}

/** The live preview once the camera permission is granted, otherwise a request for it. */
@Composable
private fun CameraGate(model: AppModel) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasPermission()) }
    // Picks up a permission granted from the settings page.
    LifecycleResumeEffect(Unit) {
        granted = hasPermission()
        onPauseOrDispose {}
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    if (granted) {
        FilmPreview(model.renderer, Modifier.fillMaxSize())
        LaunchedEffect(owner) { model.startCamera(owner) }
    } else {
        LaunchedEffect(Unit) { launcher.launch(Manifest.permission.CAMERA) }
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            Text("Allow the camera to measure light.", color = Color.White, textAlign = TextAlign.Center)
            Button({ launcher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            // After two refusals Android stops asking, so the only way left is the settings page.
            Button({
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            }) { Text("Open Settings") }
        }
    }
}

@Composable
private fun Badge(text: String, background: Color, modifier: Modifier, color: Color = Color.White) {
    Text(
        text,
        modifier.background(background, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
        color = color, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
    )
}

// endregion

// region meter and settings

@Composable
private fun Meter(model: AppModel) {
    val verdict = model.verdict
    Column {
        Text(verdict.text, color = verdict.color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Ideal: ${model.idealShutter} @ ${ExposureMath.formatAperture(model.aperture)}  ·  " +
                "${model.idealAperture} @ ${ExposureMath.formatShutter(model.shutter)}",
            color = Grey, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1,
        )
        ExposureMeter(model.exposureError, model.film, verdict.color, Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Controls(model: AppModel) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Chip(
            "Aperture", model.aperture, ExposureMath.APERTURES, ExposureMath::formatAperture,
            model::selectAperture, Modifier.weight(1f),
        )
        Chip(
            "Shutter", model.shutter, ExposureMath.SHUTTERS, ExposureMath::formatShutter,
            model::selectShutter, Modifier.weight(1f),
        )
        Chip(
            "Focal", model.focalLength, ExposureMath.FOCAL_LENGTHS, ExposureMath::formatFocal,
            model::selectFocalLength, Modifier.weight(1f),
        )
    }
}

@Composable
private fun Chip(
    caption: String,
    current: Double,
    options: List<Double>,
    format: (Double) -> String,
    onSelect: (Double) -> Unit,
    modifier: Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.1f))
                .clickable(role = Role.Button) { open = true }
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(caption, color = Grey, fontSize = 11.sp, lineHeight = 13.sp)
            Text(format(current), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            for (option in options) {
                MenuItem(format(option), abs(option - current) < 1e-9) {
                    onSelect(option)
                    open = false
                }
            }
        }
    }
}

// endregion

// region bottom bar

@Composable
private fun BottomBar(model: AppModel, onSettings: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (pressed) {
            delay(120)
            pressed = false
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 4.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 72.dp, height = 48.dp)
                .background(if (model.bypass) Color.White else Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                .semantics { contentDescription = "Hold to see the phone's original image" }
                .pointerInput(model) {
                    detectTapGestures(onPress = {
                        model.showOriginal(true)
                        tryAwaitRelease()
                        model.showOriginal(false)
                    })
                },
            Alignment.Center,
        ) {
            Text("A/B", color = if (model.bypass) Color.Black else Color.White, fontWeight = FontWeight.Bold)
        }

        Box(
            Modifier
                .size(66.dp)
                .border(4.dp, Color.White, CircleShape)
                .padding(7.dp)
                .clip(CircleShape)
                .background(if (pressed) Orange else Color.White)
                .clickable(role = Role.Button, onClickLabel = "Save simulated photo") {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    pressed = true
                    model.capture()
                }
                .semantics { contentDescription = "Save simulated photo" },
        )

        Box(
            Modifier
                .size(width = 72.dp, height = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .clickable(role = Role.Button, onClick = onSettings),
            Alignment.Center,
        ) {
            Text("Settings", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// endregion
