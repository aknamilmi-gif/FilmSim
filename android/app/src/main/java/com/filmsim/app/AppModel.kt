package com.filmsim.app

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.filmsim.app.camera.CameraController
import com.filmsim.app.camera.PhoneExposure
import com.filmsim.app.model.ExposureMath
import com.filmsim.app.model.FilmStock
import com.filmsim.app.model.Histogram
import com.filmsim.app.render.FilmRenderer
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Verdict(val text: String) {
    MEASURING("Measuring light…"),
    CORRECT("Correct exposure"),
    DARK_OK("A bit dark, still usable"),
    TOO_DARK("Too dark (underexposed)"),
    BRIGHT_OK("A bit bright, still safe"),
    TOO_BRIGHT("Too bright (overexposed)");

    companion object {
        fun of(error: Double?, film: FilmStock): Verdict = when {
            error == null -> MEASURING
            abs(error) <= 0.34 -> CORRECT
            error < 0 -> if (-error <= film.latitudeUnder) DARK_OK else TOO_DARK
            else -> if (error <= film.latitudeOver) BRIGHT_OK else TOO_BRIGHT
        }
    }
}

/** App state shared by all screens. Compose state is only written on the main thread. */
class AppModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val renderer = FilmRenderer()
    private val camera = CameraController(app, renderer)

    var film by mutableStateOf(FilmStock.find(prefs.getString("film", null)) ?: FilmStock.DEFAULT)
        private set
    var aperture by mutableStateOf(load("aperture", ExposureMath.DEFAULT_APERTURE))
        private set
    var shutter by mutableStateOf(load("shutter", ExposureMath.DEFAULT_SHUTTER))
        private set
    var focalLength by mutableStateOf(load("focalLength", ExposureMath.DEFAULT_FOCAL_LENGTH))
        private set

    /** EV offset to match a real light meter (+ = treat the scene as brighter). */
    var calibration by mutableStateOf(load("calibration", 0.0))
        private set

    /** While true the preview shows the plain phone image. */
    var bypass by mutableStateOf(false)
        private set

    var histogram by mutableStateOf(Histogram.EMPTY)
        private set
    var phoneExposure by mutableStateOf<PhoneExposure?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var meteredEV by mutableStateOf<Double?>(null)
    private var achievedFocalLength by mutableStateOf<Double?>(null)

    init {
        renderer.onStats = { stats -> viewModelScope.launch { show(stats) } }
        renderer.onError = { message -> viewModelScope.launch { error = "Rendering failed: $message" } }
        camera.onError = { error = it }
        camera.onFocalLength = { achievedFocalLength = it }
        camera.setFocalLength(focalLength)
        pushParams()
    }

    // region derived values

    val sceneEV100: Double? get() = meteredEV?.plus(calibration)

    /** Stops of over (+) / under (-) exposure the film camera would give. */
    val exposureError: Double?
        get() = sceneEV100?.let { ExposureMath.exposureError(it, film.iso, aperture, shutter) }

    val verdict: Verdict get() = Verdict.of(exposureError, film)

    val idealShutter: String
        get() = sceneEV100?.let { ExposureMath.formatShutter(ExposureMath.idealShutter(it, film.iso, aperture)) } ?: "--"

    val idealAperture: String
        get() = sceneEV100?.let { ExposureMath.formatAperture(ExposureMath.idealAperture(it, film.iso, shutter)) } ?: "--"

    val focalLengthNote: String?
        get() = achievedFocalLength
            ?.takeIf { abs(it - focalLength) > 1 }
            ?.let { "Phone can only do ≈${it.roundToInt()}mm" }

    // endregion

    // region actions

    fun startCamera(owner: LifecycleOwner) = camera.start(owner)

    fun selectFilm(value: FilmStock) {
        film = value
        prefs.edit().putString("film", value.id).apply()
        pushParams()
    }

    fun selectAperture(value: Double) {
        aperture = value
        save("aperture", value)
    }

    fun selectShutter(value: Double) {
        shutter = value
        save("shutter", value)
    }

    fun selectFocalLength(value: Double) {
        focalLength = value
        save("focalLength", value)
        camera.setFocalLength(value)
    }

    fun selectCalibration(value: Double) {
        calibration = value.coerceIn(-3.0, 3.0)
        save("calibration", calibration)
    }

    fun showOriginal(value: Boolean) {
        bypass = value
        pushParams()
    }

    fun resetToDefaults() {
        selectAperture(ExposureMath.DEFAULT_APERTURE)
        selectShutter(ExposureMath.DEFAULT_SHUTTER)
        selectFocalLength(ExposureMath.DEFAULT_FOCAL_LENGTH)
        selectCalibration(0.0)
    }

    /** Saves the current simulated frame to the gallery. */
    fun capture() {
        renderer.capture { bitmap ->
            viewModelScope.launch {
                val message = try {
                    withContext(Dispatchers.IO) { savePhoto(bitmap) }
                    "Saved to Gallery"
                } catch (e: IOException) {
                    "Could not save: ${e.message}"
                }
                Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // endregion

    private fun show(stats: FilmRenderer.FrameStats) {
        histogram = stats.histogram
        phoneExposure = camera.exposure
        // The renderer needs no such correction: its input frame is already that much darker.
        val offset = if (camera.tooDark) ExposureMath.darknessOffset(stats.cameraBrightness) else 0.0
        meteredEV = renderer.sceneEV?.plus(offset)
    }

    private fun pushParams() {
        renderer.params = FilmRenderer.Params(film, aperture, shutter, calibration, bypass)
        renderer.requestRender()
    }

    private fun load(key: String, default: Double): Double =
        prefs.getString(key, null)?.toDoubleOrNull() ?: default

    private fun save(key: String, value: Double) {
        prefs.edit().putString(key, value.toString()).apply()
        pushParams()
    }

    private fun savePhoto(bitmap: Bitmap) {
        val resolver = getApplication<Application>().contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "FilmSim_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/FilmSim")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("gallery not available")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("cannot write the file")
            stream.use {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException("could not create the JPEG")
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
