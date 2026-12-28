package com.getter.browser

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.util.Log

/** What is known about the driver of the phone's graphics chip. Pages are drawn with it inside Getter's process. */
internal object GraphicsDriver {
    private const val TAG = "GraphicsDriver"

    // Phones with Android 11 and newer come with 5xx or later. The crash was seen with 415, on Android 10.
    private const val FIRST_NEWER_ADRENO = 500
    private val adrenoVersion = Regex("V@0*(\\d+)")

    /** True for old Adreno drivers, which crash after a page painted a big and detailed picture with them. */
    val crashesOnBigPaintings: Boolean by lazy {
        runCatching { readNames() }
            .onFailure { Log.w(TAG, "Couldn't ask the graphics driver for its version", it) }
            .getOrNull()
            ?.let { (chip, version) -> isOldAdreno(chip, version) } ?: false
    }

    /** [chip] is like "Adreno (TM) 610", [version] like "OpenGL ES 3.2 V@415.0 (GIT@…)". */
    internal fun isOldAdreno(chip: String, version: String): Boolean {
        if (!chip.contains("Adreno", ignoreCase = true)) return false
        val number = adrenoVersion.find(version)?.groupValues?.get(1)?.toIntOrNull() ?: return false
        return number < FIRST_NEWER_ADRENO
    }

    /** The driver only answers while something can be drawn, so this sets up a drawing of one dot. */
    private fun readNames(): Pair<String, String> {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 1)) { "no display" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )
        EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, IntArray(1), 0)
        val config = checkNotNull(configs[0]) { "no configuration" }
        val context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        val surface = EGL14.eglCreatePbufferSurface(
            display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
        )
        try {
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "no context" }
            return GLES20.glGetString(GLES20.GL_RENDERER).orEmpty() to GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
        } finally {
            // Not eglTerminate: the rest of the app draws with the same display.
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
        }
    }
}
