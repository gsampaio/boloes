package com.gsampaio.bolao.printer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import com.gsampaio.bolao.Feedback
import com.gsampaio.bolao.ui.PaperArt
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

internal data class Controls(val key: Rect, val finished: Boolean, val display: CheckSequence.Display)

// Created only by AndroidView. There is no XML layout or no-argument scene.
@SuppressLint("ViewConstructor")
internal class PrinterView(
    context: Context,
    private val art: PaperArt,
    private val sequence: CheckSequence,
    feedback: Feedback,
    still: Boolean,
    playback: Playback,
    private val controls: (Controls) -> Unit,
    result: () -> Unit,
    closed: () -> Unit,
    private val unavailable: () -> Unit,
) : GLSurfaceView(context), GLSurfaceView.Renderer {
    private val scene = PrinterScene(sequence, still, playback, feedback::play,
        result = { send(result) }, closed = { send(closed) })
    private var gpu: PrinterGpu? = null
    private var w = 0
    private var h = 0
    private var last = 0L
    private var previous: Controls? = null
    @Volatile private var failed = false
    private var first = true
    @Volatile private var disposed = false
    @Volatile private var paused = false
    @Volatile var bottomInset = 0
    private val scheduled = AtomicBoolean()
    private val renderNext = Runnable {
        scheduled.set(false)
        if (!disposed && !paused) requestRender()
    }

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(::chooseConfig)
        preserveEGLContextOnPause = true
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        for (samples in intArrayOf(4, 2, 0)) for (depth in intArrayOf(24, 16)) {
            val attributes = intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, depth, EGL10.EGL_SAMPLES, samples, EGL10.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (egl.eglChooseConfig(display, attributes, configs, 1, count) && count[0] > 0) return configs[0]!!
        }
        error("No OpenGL ES 3 window configuration")
    }

    private fun send(action: () -> Unit) {
        post { if (!disposed && !failed) action() }
    }

    private fun failure(error: Exception) {
        failed = true
        Log.e("Bolões", "Could not render the check", error)
        post { if (!disposed) unavailable() }
    }

    override fun onSurfaceCreated(gl: GL10, config: EGLConfig) {
        try {
            gpu = PrinterGpu(resources, art, sequence)
            first = true
            last = 0
        } catch (e: Exception) {
            failure(e)
        }
    }

    override fun onSurfaceChanged(gl: GL10, width: Int, height: Int) {
        w = width
        h = height
    }

    override fun onDrawFrame(gl: GL10) {
        val renderer = gpu ?: return
        if (w <= 0 || h <= 0 || disposed || paused || failed) return
        val now = System.nanoTime()
        val dt = if (last == 0L) .016f else ((now - last) / 1e9f).coerceIn(.001f, .15f)
        last = now
        try {
            scene.update(dt, w, h, bottomInset)
            renderer.draw(scene, w, h, dt)
            if (first) {
                val error = GLES30.glGetError()
                check(error == GLES30.GL_NO_ERROR) { "GL draw: 0x${error.toString(16)}" }
                first = false
            }
            val rect = scene.keyBounds(w, h)
            val old = previous
            if (old == null || abs(old.key.left - rect.left) > 2 || abs(old.key.top - rect.top) > 2 ||
                abs(old.key.right - rect.right) > 2 || abs(old.key.bottom - rect.bottom) > 2 ||
                old.display != scene.frame.display || old.finished != scene.finished) {
                val next = Controls(rect, scene.finished, scene.frame.display)
                previous = next
                send { controls(next) }
            }
            // Input also requests frames. Never build up multiple independent render loops.
            val idle = scene.idle
            if (!(scene.still && idle) && scheduled.compareAndSet(false, true)) {
                if (idle) postOnAnimationDelayed(renderNext, 22) else postOnAnimation(renderNext)
            }
        } catch (e: Exception) {
            failure(e)
        }
    }

    fun pauseDrawing() {
        paused = true
        onPause()
        removeCallbacks(renderNext)
        scheduled.set(false)
    }

    fun resumeDrawing() {
        paused = false
        onResume()
        queueEvent { last = 0 }
        requestRender()
    }

    fun dispose() {
        disposed = true
        removeCallbacks(renderNext)
    }

    fun input(block: PrinterScene.() -> Unit) {
        queueEvent { if (!disposed) scene.block() }
        requestRender()
    }
}
