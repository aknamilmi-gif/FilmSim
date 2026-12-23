package com.filmsim.app.camera

import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.filmsim.app.model.ExposureMath
import com.filmsim.app.render.FilmRenderer
import com.filmsim.app.render.FrameSource
import kotlin.math.abs

/** What the phone's auto-exposure is using right now. */
data class PhoneExposure(val iso: Double, val shutter: Double, val aperture: Double)

/** Runs the back camera, meters the scene from capture metadata, and feeds frames to the renderer. */
@OptIn(ExperimentalCamera2Interop::class)
class CameraController(private val context: Context, private val renderer: FilmRenderer) {
    @Volatile var exposure: PhoneExposure? = null
        private set

    /** True when auto-exposure ran out of range because the scene is too dark. */
    @Volatile var tooDark = false
        private set

    /** Receives the 35mm-equivalent focal length actually achieved. Main thread. */
    var onFocalLength: (Double) -> Unit = {}
    var onError: (String) -> Unit = {}

    private var camera: Camera? = null
    private var focalLength = ExposureMath.DEFAULT_FOCAL_LENGTH
    private var streamAspect = 4.0 / 3.0

    fun start(owner: LifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                bind(future.get(), owner)
            } catch (e: Exception) {
                Log.e(TAG, "Camera start failed", e)
                onError("Could not open the camera: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun setFocalLength(mm: Double) {
        focalLength = mm
        applyFocalLength()
    }

    private fun bind(provider: ProcessCameraProvider, owner: LifecycleOwner) {
        val resolution = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO),
            )
            .setResolutionStrategy(
                ResolutionStrategy(Size(1920, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
            )
            .build()
        val builder = Preview.Builder().setResolutionSelector(resolution)
        Camera2Interop.Extender(builder).setSessionCaptureCallback(meter)
        val preview = builder.build()
        preview.setSurfaceProvider(ContextCompat.getMainExecutor(context)) { request ->
            val size = request.resolution
            streamAspect = maxOf(size.width, size.height).toDouble() / minOf(size.width, size.height)
            applyFocalLength()
            renderer.setSource(CameraSource(request))
        }

        provider.unbindAll()
        camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
        applyFocalLength()
    }

    private fun applyFocalLength() {
        val camera = camera ?: return
        val base = baseFocalLength(camera) ?: return
        val zoom = camera.cameraInfo.zoomState.value ?: return
        val ratio = (focalLength / base).toFloat().coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
        camera.cameraControl.setZoomRatio(ratio)
        onFocalLength(ratio * base)
    }

    private fun baseFocalLength(camera: Camera): Double? {
        val info = Camera2CameraInfo.from(camera.cameraInfo)
        val lens = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            ?.firstOrNull() ?: return null
        val physical = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
        val pixels = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return null
        val active = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return null
        if (lens <= 0f || physical.width <= 0f || physical.height <= 0f) return null
        return ExposureMath.baseFocalLength(
            lens.toDouble(),
            physical.width.toDouble() * active.width() / pixels.width,
            physical.height.toDouble() * active.height() / pixels.height,
            streamAspect,
        )
    }

    private val meter = object : CameraCaptureSession.CaptureCallback() {
        private var smoothed: Double? = null
        private var unmetered = 0

        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult,
        ) {
            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0
            val time = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L
            val aperture = result.get(CaptureResult.LENS_APERTURE) ?: 0f
            if (iso <= 0 || time <= 0 || aperture <= 0f) {
                // Some budget phones never report their exposure, so there is nothing to meter with.
                if (++unmetered == 60 && smoothed == null) {
                    ContextCompat.getMainExecutor(context).execute {
                        onError("This phone does not report exposure data, so the meter cannot work")
                    }
                }
                return
            }
            // Digital gain applied after the sensor counts as extra ISO (100 = none).
            val boost = result.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100
            val now = PhoneExposure(iso * boost / 100.0, time / 1e9, aperture.toDouble())

            val ev = ExposureMath.sceneEV100(now.aperture, now.shutter, now.iso)
            val last = smoothed
            // Follow big jumps at once, smooth out small ones.
            val next = if (last != null && abs(ev - last) < 3) last + (ev - last) * 0.15 else ev
            smoothed = next
            exposure = now
            tooDark = result.get(CaptureResult.CONTROL_AE_STATE) == CameraMetadata.CONTROL_AE_STATE_FLASH_REQUIRED
            renderer.sceneEV = next
        }
    }

    private inner class CameraSource(private val request: SurfaceRequest) : FrameSource {
        override val resolution: Size = request.resolution

        override fun provide(surface: Surface, onReleased: () -> Unit) {
            // The listener also runs at once if the request was already cancelled.
            request.provideSurface(surface, ContextCompat.getMainExecutor(context)) { onReleased() }
        }

        override fun invalidate() {
            request.invalidate()
        }
    }

    private companion object {
        const val TAG = "CameraController"
    }
}
