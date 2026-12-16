package com.example.ui.components

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.domain.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun Geo3DViewer(
    layers: List<GeoLayerItem>,
    structures: List<GeoStructureItem>,
    boreholes: List<BoreholeData>,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            Geo3DGLSurfaceView(ctx).apply {
                updateSceneData(layers, structures, boreholes)
            }
        },
        update = { view ->
            view.updateSceneData(layers, structures, boreholes)
        }
    )
}

class Geo3DGLSurfaceView(context: Context) : GLSurfaceView(context) {
    private val renderer: Geo3DRenderer
    private var prevX = 0f
    private var prevY = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                renderer.cameraDistance = (renderer.cameraDistance / detector.scaleFactor).coerceIn(2.2f, 14f)
                requestRender()
                return true
            }
        }
    )

    init {
        setEGLContextClientVersion(2)
        renderer = Geo3DRenderer()
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun updateSceneData(
        layers: List<GeoLayerItem>,
        structures: List<GeoStructureItem>,
        boreholes: List<BoreholeData>
    ) {
        queueEvent {
            renderer.setData(layers, structures, boreholes)
        }
        requestRender()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                prevX = event.x
                prevY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && event.pointerCount == 1) {
                    val dx = event.x - prevX
                    val dy = event.y - prevY
                    renderer.rotY += dx * 0.45f
                    renderer.rotX = (renderer.rotX + dy * 0.45f).coerceIn(-85f, 85f)
                    prevX = event.x
                    prevY = event.y
                    requestRender()
                }
            }
        }
        return true
    }
}

private class Geo3DRenderer : GLSurfaceView.Renderer {
    @Volatile var rotX = 28f
    @Volatile var rotY = -38f
    @Volatile var cameraDistance = 5.5f

    private var layers: List<GeoLayerItem> = emptyList()
    private var structures: List<GeoStructureItem> = emptyList()
    private var boreholes: List<BoreholeData> = emptyList()

    private var program = 0
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    fun setData(l: List<GeoLayerItem>, s: List<GeoStructureItem>, b: List<BoreholeData>) {
        layers = l
        structures = s
        boreholes = b
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.08f, 0.11f, 0.16f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val vShader = """
            uniform mat4 uMVPMatrix;
            attribute vec4 vPosition;
            void main() {
                gl_Position = uMVPMatrix * vPosition;
            }
        """.trimIndent()

        val fShader = """
            precision mediump float;
            uniform vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """.trimIndent()

        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vShader)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fShader)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vs)
            GLES20.glAttachShader(it, fs)
            GLES20.glLinkProgram(it)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = width.toFloat() / height.coerceAtLeast(1)
        Matrix.perspectiveM(projMatrix, 0, 45f, ratio, 0.5f, 40f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, cameraDistance, 0f, 0f, 0f, 0f, 1f, 0f)

        drawWireBoundingBox()

        layers.filter { it.isVisible }.forEachIndexed { idx, layer ->
            val yCenter = 0.8f - (layer.topDepthMeters / 120f).coerceIn(0f, 2f) - idx * 0.25f
            val h = (layer.thicknessMeters / 160f).coerceIn(0.08f, 0.6f)
            val c = layer.colorHex.toInt()
            drawTiltedStratumSlab(
                centerY = yCenter,
                halfThickness = h / 2f,
                dipDeg = layer.dipAngleDeg,
                strikeDeg = layer.strikeAzimuthDeg,
                r = Color.red(c) / 255f,
                g = Color.green(c) / 255f,
                b = Color.blue(c) / 255f,
                a = 0.85f
            )
        }

        structures.filter { it.isVisible && it.kind.name.contains("FAULT") }.forEach { st ->
            val c = st.colorHex.toInt()
            drawTiltedStratumSlab(
                centerY = 0f,
                halfThickness = 0.015f,
                dipDeg = st.dipAngleDeg,
                strikeDeg = 20f,
                r = Color.red(c) / 255f,
                g = Color.green(c) / 255f,
                b = Color.blue(c) / 255f,
                a = 0.55f
            )
        }

        boreholes.forEachIndexed { idx, bh ->
            val startX = -0.9f + idx * 0.6f
            val inc = Math.toRadians(bh.inclinationDeg.toDouble())
            val az = Math.toRadians(bh.azimuthDeg.toDouble())
            val len = (bh.totalDepthM / 120f).coerceIn(0.5f, 2.2f)
            val dx = (len * cos(inc) * sin(az)).toFloat()
            val dz = (len * cos(inc) * cos(az)).toFloat()
            val dy = -(len * sin(inc)).toFloat()
            draw3DLine(startX, 1.0f, 0f, startX + dx, 1.0f + dy, dz, 0.2f, 1f, 0.4f, 1f)
        }
    }

    private fun applyModelRotation(extraStrike: Float = 0f, extraDip: Float = 0f, offsetY: Float = 0f) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.rotateM(modelMatrix, 0, rotX, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, offsetY, 0f)
        if (extraStrike != 0f) Matrix.rotateM(modelMatrix, 0, extraStrike, 0f, 1f, 0f)
        if (extraDip != 0f) Matrix.rotateM(modelMatrix, 0, extraDip, 0f, 0f, 1f)

        val mv = FloatArray(16)
        Matrix.multiplyMM(mv, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mv, 0)
    }

    private fun drawTiltedStratumSlab(
        centerY: Float,
        halfThickness: Float,
        dipDeg: Float,
        strikeDeg: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        applyModelRotation(extraStrike = strikeDeg, extraDip = dipDeg, offsetY = centerY)
        val w = 1.4f
        val d = 1.2f
        val h = halfThickness
        val verts = floatArrayOf(
            -w, h, -d,  w, h, -d,  w, h, d,
            -w, h, -d,  w, h, d,  -w, h, d,
            -w, -h, -d,  w, -h, d,  w, -h, -d,
            -w, -h, -d, -w, -h, d,  w, -h, d,
            -w, -h, d,  w, -h, d,  w, h, d,
            -w, -h, d,  w, h, d,  -w, h, d,
            -w, -h, -d, w, h, -d,  w, -h, -d,
            -w, -h, -d, -w, h, -d, w, h, -d
        )
        drawTriangles(verts, r, g, b, a)
    }

    private fun drawWireBoundingBox() {
        applyModelRotation()
        val s = 1.5f
        val lines = floatArrayOf(
            -s, -s, -s, s, -s, -s,  s, -s, -s, s, -s, s,  s, -s, s, -s, -s, s,  -s, -s, s, -s, -s, -s,
            -s, s, -s,  s, s, -s,   s, s, -s,  s, s, s,   s, s, s,  -s, s, s,   -s, s, s,  -s, s, -s
        )
        drawLinesArray(lines, 0.45f, 0.55f, 0.68f, 0.6f, 2f)
    }

    private fun draw3DLine(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        applyModelRotation()
        drawLinesArray(floatArrayOf(x1, y1, z1, x2, y2, z2), r, g, b, a, 6f)
    }

    private fun drawTriangles(verts: FloatArray, r: Float, g: Float, b: Float, a: Float) {
        val buf = toFloatBuffer(verts)
        val posHandle = GLES20.glGetAttribLocation(program, "vPosition")
        val colHandle = GLES20.glGetUniformLocation(program, "vColor")
        val mvpHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")

        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 12, buf)
        GLES20.glUniform4f(colHandle, r, g, b, a)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, verts.size / 3)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun drawLinesArray(verts: FloatArray, r: Float, g: Float, b: Float, a: Float, width: Float) {
        val buf = toFloatBuffer(verts)
        val posHandle = GLES20.glGetAttribLocation(program, "vPosition")
        val colHandle = GLES20.glGetUniformLocation(program, "vColor")
        val mvpHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")

        GLES20.glLineWidth(width)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 12, buf)
        GLES20.glUniform4f(colHandle, r, g, b, a)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, verts.size / 3)
        GLES20.glDisableVertexAttribArray(posHandle)
    }

    private fun toFloatBuffer(arr: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(arr)
            position(0)
        }

    private fun compileShader(type: Int, src: String): Int {
        return GLES20.glCreateShader(type).also {
            GLES20.glShaderSource(it, src)
            GLES20.glCompileShader(it)
        }
    }
}
