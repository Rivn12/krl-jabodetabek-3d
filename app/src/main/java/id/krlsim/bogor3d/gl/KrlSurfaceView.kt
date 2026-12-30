package id.krlsim.bogor3d.gl

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import id.krlsim.bogor3d.model.CameraMode
import id.krlsim.bogor3d.simulation.TrainSimulation
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/**
 * Hardware-accelerated OpenGL ES 3.0 GLSurfaceView with 4x MSAA -> 2x MSAA -> standard fallback
 * anti-aliasing so steel rails, catenary wires, and cab gauges stay razor-crisp on Android GPUs.
 */
class KrlSurfaceView(
    context: Context,
    private val simulation: TrainSimulation,
    val renderer: KrlGlRenderer,
    private val onDoubleTap: () -> Unit
) : GLSurfaceView(context) {

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val snap = simulation.snapshot()
                if (snap.cameraMode == CameraMode.CAB) {
                    renderer.cameraZoomFovScale = (renderer.cameraZoomFovScale / detector.scaleFactor)
                        .coerceIn(0.62f, 1.25f)
                } else {
                    renderer.orbitDistance = (renderer.orbitDistance / detector.scaleFactor)
                        .coerceIn(10f, 65f)
                }
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                renderer.resetCameraLook()
                onDoubleTap()
                return true
            }
        }
    )

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(MsaaConfigChooser())
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        if (scaleDetector.isInProgress) {
            isDragging = false
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    val dx = event.x - lastTouchX
                    val dy = event.y - lastTouchY
                    lastTouchX = event.x
                    lastTouchY = event.y

                    val snap = simulation.snapshot()
                    if (snap.cameraMode == CameraMode.CAB) {
                        renderer.lookYawOffsetRad = (renderer.lookYawOffsetRad + dx * 0.0032f)
                            .coerceIn(-1.05f, 1.05f)
                        renderer.lookPitchOffsetRad = (renderer.lookPitchOffsetRad - dy * 0.0026f)
                            .coerceIn(-0.42f, 0.36f)
                    } else {
                        renderer.orbitYawRad += dx * 0.0055f
                        renderer.orbitPitchRad = (renderer.orbitPitchRad + dy * 0.0042f)
                            .coerceIn(0.06f, 1.15f)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
            }
        }
        return true
    }

    private class MsaaConfigChooser : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            val attempts = listOf(
                // 1. Preferred: 4x MSAA, RGBA8888, 24-bit depth
                intArrayOf(
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 24,
                    EGL10.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT
                    EGL10.EGL_SAMPLE_BUFFERS, 1,
                    EGL10.EGL_SAMPLES, 4,
                    EGL10.EGL_NONE
                ),
                // 2. Fallback: 2x MSAA
                intArrayOf(
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 24,
                    EGL10.EGL_RENDERABLE_TYPE, 0x0040,
                    EGL10.EGL_SAMPLE_BUFFERS, 1,
                    EGL10.EGL_SAMPLES, 2,
                    EGL10.EGL_NONE
                ),
                // 3. Universal fallback: standard RGBA8888 + 24-bit depth (no MSAA)
                intArrayOf(
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 24,
                    EGL10.EGL_RENDERABLE_TYPE, 0x0040,
                    EGL10.EGL_NONE
                ),
                // 4. Legacy 16-bit depth safety fallback
                intArrayOf(
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 16,
                    EGL10.EGL_NONE
                )
            )

            val numConfig = IntArray(1)
            val configs = arrayOfNulls<EGLConfig>(1)
            for (spec in attempts) {
                if (egl.eglChooseConfig(display, spec, configs, 1, numConfig) && numConfig[0] > 0 && configs[0] != null) {
                    return configs[0]!!
                }
            }
            throw IllegalStateException("No suitable OpenGL ES 3.0 EGLConfig found")
        }
    }
}
