package com.example.ui.spatial

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.math.Quat
import com.example.core.math.Vec3
import com.example.core.model.OrientationState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

data class SpatialRenderConfig(
    val showDeviceAxes: Boolean = true,
    val showGravityVector: Boolean = true,
    val showMagneticVector: Boolean = true,
    val showLinearAccelVector: Boolean = true,
    val showCompassRing: Boolean = true,
    val showMotionTrails: Boolean = true,
    val orthographicMode: Boolean = false,
    val freezeFrame: Boolean = false,
    val comparisonQuat: Quat? = null,
    val cameraResetToken: Int = 0
)

/**
 * Interactive OpenGL ES 2.0 3D Smartphone & Environmental Vector Observatory.
 * Renders an unmistakable 3D smartphone body (metallic frame, glowing glass screen,
 * camera island bump on rear), X/Y/Z axes, Gravity/Magnetic/LinearAccel vectors,
 * compass horizon ring, rotational trails, and optional comparison ghost pose.
 */
@Composable
fun SpatialPhone3DView(
    orientation: OrientationState,
    config: SpatialRenderConfig,
    modifier: Modifier = Modifier
) {
    var rendererRef = remember { arrayOfNulls<SpatialPhoneRenderer>(1) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val glView = InteractiveSpatialGLView(ctx)
            rendererRef[0] = glView.spatialRenderer
            glView
        },
        update = { glView ->
            if (!config.freezeFrame) {
                glView.spatialRenderer.updateState(orientation)
            }
            glView.spatialRenderer.updateConfig(config)
            glView.requestRender()
        }
    )

    LaunchedEffect(config.cameraResetToken) {
        if (config.cameraResetToken > 0) {
            rendererRef[0]?.resetCamera()
        }
    }
}

private class InteractiveSpatialGLView(context: Context) : GLSurfaceView(context) {
    val spatialRenderer = SpatialPhoneRenderer()

    private var prevX = 0f
    private var prevY = 0f
    private var isScaling = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isScaling = true
                return true
            }
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                spatialRenderer.zoomBy(1f / detector.scaleFactor)
                requestRender()
                return true
            }
            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isScaling = false
            }
        }
    )

    init {
        setEGLContextClientVersion(2)
        setRenderer(spatialRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                prevX = event.x
                prevY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isScaling && event.pointerCount == 1) {
                    val dx = event.x - prevX
                    val dy = event.y - prevY
                    spatialRenderer.orbitBy(dx * 0.45f, dy * 0.45f)
                    prevX = event.x
                    prevY = event.y
                } else if (event.pointerCount == 2) {
                    val dx = event.x - prevX
                    val dy = event.y - prevY
                    spatialRenderer.panBy(dx * 0.005f, -dy * 0.005f)
                    prevX = event.x
                    prevY = event.y
                }
            }
        }
        return true
    }
}

class SpatialPhoneRenderer : GLSurfaceView.Renderer {
    @Volatile private var currentOrientation = OrientationState()
    @Volatile private var renderConfig = SpatialRenderConfig()

    @Volatile private var camYawDeg = 35f
    @Volatile private var camPitchDeg = 25f
    @Volatile private var camDist = 4.2f
    @Volatile private var panX = 0f
    @Volatile private var panY = 0f

    private val trailPoints = ArrayDeque<FloatArray>(48)

    private var program = 0
    private var posHandle = 0
    private var colorHandle = 0
    private var mvpHandle = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private var aspectRatio = 1f

    fun updateState(state: OrientationState) {
        currentOrientation = state
        // Track tip of +Y (top edge of phone) in world space as rotational motion trail
        val tip = state.quaternion.rotate(Vec3(0f, 0.85f, 0f))
        synchronized(trailPoints) {
            if (trailPoints.size >= 45) trailPoints.removeFirst()
            trailPoints.addLast(floatArrayOf(tip.x, tip.y, tip.z))
        }
    }

    fun updateConfig(cfg: SpatialRenderConfig) {
        renderConfig = cfg
    }

    fun orbitBy(dYaw: Float, dPitch: Float) {
        camYawDeg = (camYawDeg - dYaw) % 360f
        camPitchDeg = (camPitchDeg + dPitch).coerceIn(-85f, 85f)
    }

    fun zoomBy(factor: Float) {
        camDist = (camDist * factor).coerceIn(2.0f, 9.0f)
    }

    fun panBy(dx: Float, dy: Float) {
        panX = (panX + dx).coerceIn(-1.5f, 1.5f)
        panY = (panY + dy).coerceIn(-1.5f, 1.5f)
    }

    fun resetCamera() {
        camYawDeg = 35f
        camPitchDeg = 25f
        camDist = 4.2f
        panX = 0f
        panY = 0f
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.027f, 0.047f, 0.071f, 1.0f) // VoidBlack #070C12
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glLineWidth(3.0f)

        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vs)
            GLES20.glAttachShader(it, fs)
            GLES20.glLinkProgram(it)
        }
        posHandle = GLES20.glGetAttribLocation(program, "aPosition")
        colorHandle = GLES20.glGetUniformLocation(program, "uColor")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMvpMatrix")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        aspectRatio = width.toFloat() / maxOf(1, height).toFloat()
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        val cfg = renderConfig
        val state = currentOrientation

        if (cfg.orthographicMode) {
            val scale = camDist * 0.42f
            Matrix.orthoM(projMatrix, 0, -scale * aspectRatio, scale * aspectRatio, -scale, scale, 0.2f, 30f)
        } else {
            Matrix.perspectiveM(projMatrix, 0, 45f, aspectRatio, 0.2f, 30f)
        }

        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val pitchRad = Math.toRadians(camPitchDeg.toDouble())
        val eyeX = (camDist * cos(pitchRad) * sin(yawRad)).toFloat() + panX
        val eyeZ = (camDist * sin(pitchRad)).toFloat() + panY
        val eyeY = -(camDist * cos(pitchRad) * cos(yawRad)).toFloat()
        // World Z is Up (ENU convention)
        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, panX, 0f, panY, 0f, 0f, 1f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // 1. Compass horizon ring & ground grid
        if (cfg.showCompassRing) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            drawCircleXY(1.55f, 48, floatArrayOf(0.14f, 0.23f, 0.34f, 1f))
            // North tick (+Y world)
            drawLine(0f, 1.45f, 0f, 0f, 1.85f, 0f, floatArrayOf(0.96f, 0.62f, 0.04f, 1f))
            // East tick (+X world)
            drawLine(1.45f, 0f, 0f, 1.70f, 0f, 0f, floatArrayOf(0.45f, 0.55f, 0.68f, 1f))
        }

        // 2. Motion trail in world frame
        if (cfg.showMotionTrails) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            val pts = synchronized(trailPoints) { trailPoints.toList() }
            if (pts.size >= 2) {
                val arr = FloatArray(pts.size * 3)
                pts.forEachIndexed { idx, p ->
                    arr[idx * 3] = p[0]; arr[idx * 3 + 1] = p[1]; arr[idx * 3 + 2] = p[2]
                }
                drawLineStrip(arr, floatArrayOf(0.13f, 0.83f, 0.93f, 0.8f))
            }
        }

        // 3. World-space physical vectors (originating at phone center)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        if (cfg.showGravityVector) {
            val g = state.gravityWorld.normalized() * 1.15f
            drawLine(0f, 0f, 0f, g.x, g.y, g.z, floatArrayOf(0.06f, 0.72f, 0.51f, 1f))
        }
        if (cfg.showMagneticVector && state.magneticWorldUt.magnitude() > 1f) {
            val m = state.magneticWorldUt.normalized() * 1.35f
            drawLine(0f, 0f, 0f, m.x, m.y, m.z, floatArrayOf(0.96f, 0.62f, 0.04f, 1f))
        }
        if (cfg.showLinearAccelVector && state.linearAccelWorld.magnitude() > 0.1f) {
            val a = state.linearAccelWorld * 0.25f
            val clamped = if (a.magnitude() > 1.5f) a.normalized() * 1.5f else a
            drawLine(0f, 0f, 0f, clamped.x, clamped.y, clamped.z, floatArrayOf(0.13f, 0.83f, 0.93f, 1f))
        }

        // 4. Optional Comparison Snapshot Ghost Wireframe
        cfg.comparisonQuat?.let { compQ ->
            val rotMat = compQ.toOpenGlMatrix4()
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, rotMat, 0)
            drawBoxWireframe(0.44f, 0.90f, 0.06f, floatArrayOf(0.65f, 0.55f, 0.98f, 1f))
        }

        // 5. Smartphone 3D Body in Device Orientation
        val phoneRot = state.quaternion.toOpenGlMatrix4()
        val offset = state.deadReckoningMeters
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(
            modelMatrix, 0,
            offset.x.coerceIn(-0.4f, 0.4f),
            offset.y.coerceIn(-0.4f, 0.4f),
            offset.z.coerceIn(-0.4f, 0.4f)
        )
        val combined = FloatArray(16)
        Matrix.multiplyMM(combined, 0, modelMatrix, 0, phoneRot, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, combined, 0)

        // Chassis body (width ~0.44, height ~0.90, thickness ~0.055)
        drawSolidBox(0.44f, 0.90f, 0.055f, floatArrayOf(0.10f, 0.16f, 0.23f, 1f))
        drawBoxWireframe(0.442f, 0.902f, 0.057f, floatArrayOf(0.13f, 0.83f, 0.93f, 1f))

        // Front glass screen (+Z face)
        drawQuadZ(0.39f, 0.82f, 0.030f, floatArrayOf(0.05f, 0.24f, 0.34f, 1f))
        // Top earpiece bezel marker (+Y)
        drawQuadZ(0.12f, 0.025f, 0.032f, floatArrayOf(0.13f, 0.83f, 0.93f, 1f), yOffset = 0.38f)

        // Rear camera island bump (-Z face)
        drawQuadZ(0.15f, 0.18f, -0.032f, floatArrayOf(0.96f, 0.62f, 0.04f, 1f), xOffset = -0.10f, yOffset = 0.26f)

        // Device-local X, Y, Z axes
        if (cfg.showDeviceAxes) {
            drawLine(0f, 0f, 0f, 0.85f, 0f, 0f, floatArrayOf(0.96f, 0.25f, 0.37f, 1f)) // +X Red
            drawLine(0f, 0f, 0f, 0f, 1.10f, 0f, floatArrayOf(0.06f, 0.72f, 0.51f, 1f)) // +Y Green
            drawLine(0f, 0f, 0f, 0f, 0f, 0.75f, floatArrayOf(0.22f, 0.74f, 0.97f, 1f)) // +Z Blue
        }
    }

    private fun drawSolidBox(w: Float, h: Float, d: Float, color: FloatArray) {
        val hw = w / 2f; val hh = h / 2f; val hd = d / 2f
        val verts = floatArrayOf(
            // Front
            -hw, -hh, hd, hw, -hh, hd, hw, hh, hd, -hw, -hh, hd, hw, hh, hd, -hw, hh, hd,
            // Back
            -hw, -hh, -hd, -hw, hh, -hd, hw, hh, -hd, -hw, -hh, -hd, hw, hh, -hd, hw, -hh, -hd,
            // Left
            -hw, -hh, -hd, -hw, -hh, hd, -hw, hh, hd, -hw, -hh, -hd, -hw, hh, hd, -hw, hh, -hd,
            // Right
            hw, -hh, -hd, hw, hh, hd, hw, -hh, hd, hw, -hh, -hd, hw, hh, -hd, hw, hh, hd,
            // Top
            -hw, hh, -hd, -hw, hh, hd, hw, hh, hd, -hw, hh, -hd, hw, hh, hd, hw, hh, -hd,
            // Bottom
            -hw, -hh, -hd, hw, -hh, hd, -hw, -hh, hd, -hw, -hh, -hd, hw, -hh, -hd, hw, -hh, hd
        )
        drawArrays(GLES20.GL_TRIANGLES, verts, color)
    }

    private fun drawBoxWireframe(w: Float, h: Float, d: Float, color: FloatArray) {
        val hw = w / 2f; val hh = h / 2f; val hd = d / 2f
        val lines = floatArrayOf(
            -hw, -hh, hd, hw, -hh, hd, hw, -hh, hd, hw, hh, hd, hw, hh, hd, -hw, hh, hd, -hw, hh, hd, -hw, -hh, hd,
            -hw, -hh, -hd, hw, -hh, -hd, hw, -hh, -hd, hw, hh, -hd, hw, hh, -hd, -hw, hh, -hd, -hw, hh, -hd, -hw, -hh, -hd,
            -hw, -hh, hd, -hw, -hh, -hd, hw, -hh, hd, hw, -hh, -hd, hw, hh, hd, hw, hh, -hd, -hw, hh, hd, -hw, hh, -hd
        )
        drawArrays(GLES20.GL_LINES, lines, color)
    }

    private fun drawQuadZ(w: Float, h: Float, z: Float, color: FloatArray, xOffset: Float = 0f, yOffset: Float = 0f) {
        val hw = w / 2f; val hh = h / 2f
        val verts = floatArrayOf(
            xOffset - hw, yOffset - hh, z, xOffset + hw, yOffset - hh, z, xOffset + hw, yOffset + hh, z,
            xOffset - hw, yOffset - hh, z, xOffset + hw, yOffset + hh, z, xOffset - hw, yOffset + hh, z
        )
        drawArrays(GLES20.GL_TRIANGLES, verts, color)
    }

    private fun drawCircleXY(radius: Float, segments: Int, color: FloatArray) {
        val verts = FloatArray(segments * 3)
        for (i in 0 until segments) {
            val a = 2.0 * Math.PI * i / segments
            verts[i * 3] = (radius * cos(a)).toFloat()
            verts[i * 3 + 1] = (radius * sin(a)).toFloat()
            verts[i * 3 + 2] = 0f
        }
        drawArrays(GLES20.GL_LINE_LOOP, verts, color)
    }

    private fun drawLine(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, color: FloatArray) {
        drawArrays(GLES20.GL_LINES, floatArrayOf(x1, y1, z1, x2, y2, z2), color)
    }

    private fun drawLineStrip(verts: FloatArray, color: FloatArray) {
        drawArrays(GLES20.GL_LINE_STRIP, verts, color)
    }

    private fun drawArrays(mode: Int, coords: FloatArray, color: FloatArray) {
        val bb: FloatBuffer = ByteBuffer.allocateDirect(coords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(coords)
        bb.position(0)

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 12, bb)
        GLES20.glUniform4fv(colorHandle, 1, color, 0)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glDrawArrays(mode, 0, coords.size / 3)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun compileShader(type: Int, code: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
        }
    }

    companion object {
        private const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            attribute vec4 aPosition;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
            }
        """
        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            void main() {
                gl_FragColor = uColor;
            }
        """
    }
}
