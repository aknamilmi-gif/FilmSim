package com.filmsim.app

import android.Manifest
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.filmsim.app.model.FilmStock
import com.filmsim.app.model.Histogram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the whole app against the device's (or emulator's) camera. */
@RunWith(AndroidJUnit4::class)
class AppTest {
    @get:Rule
    val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun <T> onModel(block: (AppModel) -> T): T {
        var result: T? = null
        scenario.onActivity { result = block(it.model) }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun waitFor(what: String, seconds: Int = 60, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000
        while (!condition()) {
            if (System.currentTimeMillis() > end) {
                throw AssertionError("Timed out waiting for $what; app error: ${onModel { it.error }}")
            }
            Thread.sleep(200)
        }
    }

    private fun Histogram.hasImage() = luma.any { it > 0f }

    @Test
    fun metersPreviewsAndSaves() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("camera frames") { onModel { it.histogram.hasImage() } }
        waitFor("a meter reading") { onModel { it.sceneEV100 != null } }
        onModel {
            Log.i("AppTest", "EV ${it.sceneEV100} error ${it.exposureError} phone ${it.phoneExposure} zoom ${it.focalLengthNote}")
        }

        // Every film, and switching to the original and back, must keep frames coming.
        for (film in FilmStock.ALL) {
            val before = onModel { model -> model.selectFilm(film); model.histogram }
            waitFor("frames with ${film.name}", 20) { onModel { it.histogram !== before } }
        }
        onModel { it.selectFilm(FilmStock.DEFAULT) }
        for (original in listOf(true, false)) {
            val before = onModel { model -> model.showOriginal(original); model.histogram }
            waitFor("frames with original=$original", 20) { onModel { it.histogram !== before } }
        }

        // Coming back from the background restarts the preview.
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        val paused = onModel { it.histogram }
        waitFor("frames after resuming") { onModel { it.histogram !== paused } }

        // A recreated activity gets a new GL context.
        scenario.recreate()
        val recreated = onModel { it.histogram }
        waitFor("frames after recreating") { onModel { it.histogram !== recreated } }

        val previous = latestPhoto()
        onModel { it.capture() }
        waitFor("the saved photo", 30) { latestPhoto() != previous }
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        val photo = resolver.openInputStream(latestPhoto()!!).use { BitmapFactory.decodeStream(it) }
        assertNotNull(photo)
        assertEquals(1280, photo.width)
        assertEquals(1920, photo.height)
        assertNull(onModel { it.error })
        scenario.close()
    }

    private fun latestPhoto(): Uri? {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        resolver.query(
            images, arrayOf(MediaStore.Images.Media._ID),
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE 'FilmSim_%'", null, "${MediaStore.Images.Media._ID} DESC",
        ).use { cursor ->
            return if (cursor != null && cursor.moveToFirst()) Uri.withAppendedPath(images, cursor.getString(0)) else null
        }
    }
}
