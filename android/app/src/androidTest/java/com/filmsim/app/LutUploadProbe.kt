package com.filmsim.app

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.util.Half
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filmsim.app.render.FilmPipeline
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import org.junit.Test
import org.junit.runner.RunWith

/** TEMPORARY: finds out which 3D texture uploads arrive complete. */
@RunWith(AndroidJUnit4::class)
class LutUploadProbe {
    private val n = 33
    private fun direct(bytes: Int) = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
    private fun each(put: (Float) -> Unit) { for (b in 0 until n) for (i in 0 until n * n) put((b + 8) / 40f) }

    private fun floats() = direct(n * n * n * 16).also { d -> each { v -> repeat(4) { d.putFloat(v) } }; d.position(0) }
    private fun halves() = direct(n * n * n * 8).also { d -> each { v -> repeat(4) { d.putShort(Half.toHalf(v)) } }; d.position(0) }
    private fun bytes() = direct(n * n * n * 4).also { d -> each { v -> repeat(4) { d.put((v * 255).roundToInt().toByte()) } }; d.position(0) }
    private fun tens() = direct(n * n * n * 4).also { d ->
        each { v -> val t = (v * 1023).roundToInt(); d.putInt(t or (t shl 10) or (t shl 20) or (3 shl 30)) }; d.position(0)
    }

    private fun image(internal: Int, type: Int, data: java.nio.Buffer) =
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, internal, n, n, n, 0, GLES30.GL_RGBA, type, data)

    private fun sub(z: Int, depth: Int, type: Int, data: java.nio.Buffer) =
        GLES30.glTexSubImage3D(GLES30.GL_TEXTURE_3D, 0, 0, 0, z, n, n, depth, GLES30.GL_RGBA, type, data)

    private fun storage(internal: Int) = GLES30.glTexStorage3D(GLES30.GL_TEXTURE_3D, 1, internal, n, n, n)

    @Test
    fun probe() {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
        val configs = arrayOfNulls<EGLConfig>(1)
        EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, configs, 0, 1, IntArray(1), 0)
        val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, n, EGL14.EGL_HEIGHT, 2, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(display, surface, surface, context)
        Log.i("AppTest", "GL ${GLES30.glGetString(GLES30.GL_RENDERER)} / ${GLES30.glGetString(GLES30.GL_VERSION)}")

        val program = GLES30.glCreateProgram()
        fun shader(type: Int, source: String) = GLES30.glCreateShader(type).also {
            GLES30.glShaderSource(it, source); GLES30.glCompileShader(it); GLES30.glAttachShader(program, it)
        }
        shader(GLES30.GL_VERTEX_SHADER, "#version 300 es\nvoid main(){vec2 p=vec2(float(gl_VertexID&1),float(gl_VertexID>>1));gl_Position=vec4(p*2.0-1.0,0.0,1.0);}")
        shader(GLES30.GL_FRAGMENT_SHADER, """#version 300 es
            precision highp float; precision highp sampler3D;
            uniform sampler3D t; out vec4 c;
            void main(){ int z=int(gl_FragCoord.x);
              c = gl_FragCoord.y < 1.0 ? texelFetch(t, ivec3(16,16,z), 0) : texture(t, vec3(0.5,0.5,(float(z)+0.5)/33.0)); }""")
        GLES30.glLinkProgram(program)
        GLES30.glUseProgram(program)
        GLES30.glViewport(0, 0, n, 2)

        val f = GLES30.GL_FLOAT; val h = GLES30.GL_HALF_FLOAT; val u = GLES30.GL_UNSIGNED_BYTE
        val variants = linkedMapOf<String, () -> Unit>(
            "A image16F float" to { image(GLES30.GL_RGBA16F, f, floats()) },
            "A2 image16F FloatBuffer" to { image(GLES30.GL_RGBA16F, f, floats().asFloatBuffer()) },
            "B storage16F+sub float" to { storage(GLES30.GL_RGBA16F); sub(0, n, f, floats()) },
            "C storage16F+slices float" to {
                storage(GLES30.GL_RGBA16F); val d = floats()
                for (z in 0 until n) { d.position(z * n * n * 16); sub(z, 1, f, d.slice().order(ByteOrder.nativeOrder())) }
            },
            "D image16F half" to { image(GLES30.GL_RGBA16F, h, halves()) },
            "E imageRGB10A2" to { image(GLES30.GL_RGB10_A2, GLES30.GL_UNSIGNED_INT_2_10_10_10_REV, tens()) },
            "F imageRGBA8" to { image(GLES30.GL_RGBA8, u, bytes()) },
        )
        for ((name, upload) in variants) {
            val texture = FilmPipeline.newTexture(GLES30.GL_TEXTURE_3D)
            upload()
            val error = GLES30.glGetError()
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            val out = direct(n * 2 * 4)
            GLES30.glReadPixels(0, 0, n, 2, GLES30.GL_RGBA, u, out)
            fun good(row: Int) = (0 until n).count { z ->
                Math.abs((out.get((row * n + z) * 4).toInt() and 0xFF) - (z + 8) / 40f * 255) <= 2
            }
            Log.i("AppTest", "LUT $name: err=$error fetch=${good(0)}/33 linear=${good(1)}/33")
            GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
        }
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)

        val cameras = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(CameraManager::class.java)
        for (id in cameras.cameraIdList) {
            val c = cameras.getCameraCharacteristics(id)
            Log.i("AppTest", "CAM $id facing=${c.get(CameraCharacteristics.LENS_FACING)} zoom=${c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)} digital=${c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)}")
        }
    }
}
