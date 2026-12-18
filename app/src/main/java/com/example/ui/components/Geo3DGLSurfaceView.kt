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
import com.example.domain.calc.OreBlock3D
import com.example.domain.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun Geo3DViewer(
    layers: List<GeoLayerItem>,
    structures: List<GeoStructureItem>,
    boreholes: List<BoreholeData>,
    oreBlocks: List<OreBlock3D> = emptyList(),
    showLayers: Boolean = true,
    showFaults: Boolean = true,
    showBoreholes: Boolean = true,
    showOreBody: Boolean = false,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            Geo3DGLSurfaceView(ctx).apply {
                updateSceneData(layers, structures, boreholes, oreBlocks, showLayers, showFaults, showBoreholes, showOreBody)
            }
        },
        update = { view ->
            view.updateSceneData(layers, structures, boreholes, oreBlocks, showLayers, showFaults, showBoreholes, showOreBody)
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
        boreholes: List<BoreholeData>,
        oreBlocks: List<OreBlock3D>,
        showLayers: Boolean,
        showFaults: Boolean,
        showBoreholes: Boolean,
        showOreBody: Boolean
    ) {
        queueEvent {
            renderer.setData(layers, structures, boreholes, oreBlocks, showLayers, showFaults, showBoreholes, showOreBody)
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
    private var oreBlocks: List<OreBlock3D> = emptyList()
    private var showLayers = true
    private var showFaults = true
    private var showBoreholes = true
    private var showOreBody = false

    private var program = 0
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    fun setData(
        l: List<GeoLayerItem>,
        s: List<GeoStructureItem>,
        b: List<BoreholeData>,
        o: List<OreBlock3D>,
        showL: Boolean,
        showF: Boolean,
        showB: Boolean,
        showOre: Boolean
    ) {
        layers = l
        structures = s
        boreholes = b
        oreBlocks = o
        showLayers = showL
        showFaults = showF
        showBoreholes = showB
        showOreBody = showOre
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
        drawCompassAxes()

        if (showLayers) {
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
                    a = 0.55f
                )
            }
        }

        if (showFaults) {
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
        }

        if (showBoreholes && boreholes.isNotEmpty()) {
            drawRealBoreholes()
        }

        if (showOreBody && oreBlocks.isNotEmpty()) {
            drawOreBlocks3D()
        }
    }

    private fun drawOreBlocks3D() {
        applyModelRotation()
        GLES20.glDepthMask(false)
        oreBlocks.forEach { blk ->
            val t = blk.normalizedGrade.coerceIn(0f, 1f)
            // Amber-Yellow (cutoff) -> Deep Orange -> Crimson-Red (high grade)
            val r = 1.0f - t * 0.06f
            val g = (0.78f - t * 0.62f).coerceIn(0.12f, 0.85f)
            val b = (0.18f - t * 0.10f).coerceIn(0.05f, 0.25f)
            val a = 0.18f + t * 0.20f
            drawBoxAt(
                cx = blk.glX,
                cy = blk.glY,
                cz = blk.glZ,
                hx = blk.halfSizeX,
                hy = blk.halfSizeY,
                hz = blk.halfSizeZ,
                r = r,
                g = g,
                b = b,
                a = a
            )
        }
        GLES20.glDepthMask(true)
    }

    private fun drawRealBoreholes() {
        val minX = boreholes.minOf { it.eastingX }
        val maxX = boreholes.maxOf { it.eastingX }
        val minY = boreholes.minOf { it.northingY }
        val maxY = boreholes.maxOf { it.northingY }
        val minZ = boreholes.minOf { it.elevationZ }
        val maxZ = boreholes.maxOf { it.elevationZ }
        val maxDepth = boreholes.maxOf { it.totalDepthM }.coerceAtLeast(10f)

        val spanHoriz = max(maxX - minX, maxY - minY).coerceAtLeast(1.0)
        val spanZ = (maxZ - minZ).coerceAtLeast(1.0)

        boreholes.forEach { bh ->
            val sx = if (boreholes.size == 1 || (maxX - minX) < 0.01) 0f
            else (((bh.eastingX - (minX + maxX) / 2.0) / spanHoriz) * 1.8).toFloat()

            // Northing increases toward North (-Z in OpenGL world)
            val sz = if (boreholes.size == 1 || (maxY - minY) < 0.01) 0f
            else (-((bh.northingY - (minY + maxY) / 2.0) / spanHoriz) * 1.8).toFloat()

            val sy = if (boreholes.size == 1 || (maxZ - minZ) < 0.01) 1.05f
            else (0.75f + ((bh.elevationZ - minZ) / spanZ) * 0.45f).toFloat()

            val incRad = Math.toRadians(bh.inclinationDeg.toDouble())
            val azRad = Math.toRadians(bh.azimuthDeg.toDouble())

            // Unit direction vector pointing downhole
            val dirX = (cos(incRad) * sin(azRad)).toFloat()
            val dirZ = (-cos(incRad) * cos(azRad)).toFloat()
            val dirY = (-sin(incRad)).toFloat()

            val worldLen = (bh.totalDepthM / maxDepth) * 2.0f

            // Collar cube marker at borehole mouth
            applyModelRotation()
            drawCubeAt(sx, sy, sz, 0.055f, 1f, 1f, 1f, 0.95f)

            val sortedIntervals = bh.intervals.sortedBy { it.fromDepthM }
            if (sortedIntervals.isEmpty()) {
                // Unlogged borehole core shown in clean metallic blue-gray
                val ex = sx + dirX * worldLen
                val ey = sy + dirY * worldLen
                val ez = sz + dirZ * worldLen
                drawCylinderSegment(sx, sy, sz, ex, ey, ez, 0.045f, 0.56f, 0.64f, 0.72f, 1f)
            } else {
                var cursorM = 0f
                sortedIntervals.forEach { iv ->
                    val startM = iv.fromDepthM.coerceIn(0f, bh.totalDepthM)
                    val endM = iv.toDepthM.coerceIn(startM, bh.totalDepthM)
                    if (startM > cursorM + 0.05f) {
                        val f0 = (cursorM / bh.totalDepthM) * worldLen
                        val f1 = (startM / bh.totalDepthM) * worldLen
                        drawCylinderSegment(
                            sx + dirX * f0, sy + dirY * f0, sz + dirZ * f0,
                            sx + dirX * f1, sy + dirY * f1, sz + dirZ * f1,
                            0.036f, 0.5f, 0.55f, 0.62f, 0.85f
                        )
                    }
                    if (endM > startM) {
                        val f0 = (startM / bh.totalDepthM) * worldLen
                        val f1 = (endM / bh.totalDepthM) * worldLen
                        val c = iv.colorHex.toInt()
                        drawCylinderSegment(
                            sx + dirX * f0, sy + dirY * f0, sz + dirZ * f0,
                            sx + dirX * f1, sy + dirY * f1, sz + dirZ * f1,
                            0.055f,
                            Color.red(c) / 255f,
                            Color.green(c) / 255f,
                            Color.blue(c) / 255f,
                            1f
                        )
                    }
                    cursorM = max(cursorM, endM)
                }
                if (cursorM < bh.totalDepthM - 0.05f) {
                    val f0 = (cursorM / bh.totalDepthM) * worldLen
                    drawCylinderSegment(
                        sx + dirX * f0, sy + dirY * f0, sz + dirZ * f0,
                        sx + dirX * worldLen, sy + dirY * worldLen, sz + dirZ * worldLen,
                        0.036f, 0.5f, 0.55f, 0.62f, 0.85f
                    )
                }
            }

            // Highlight assay sample intervals with a translucent golden outer sleeve
            bh.samples.forEach { sample ->
                val startM = sample.fromDepthM.coerceIn(0f, bh.totalDepthM)
                val endM = sample.toDepthM.coerceIn(startM, bh.totalDepthM)
                if (endM > startM) {
                    val f0 = (startM / bh.totalDepthM) * worldLen
                    val f1 = (endM / bh.totalDepthM) * worldLen
                    drawCylinderSegment(
                        sx + dirX * f0, sy + dirY * f0, sz + dirZ * f0,
                        sx + dirX * f1, sy + dirY * f1, sz + dirZ * f1,
                        0.074f, 1f, 0.72f, 0.05f, 0.42f
                    )
                }
            }
        }
    }

    private fun drawCylinderSegment(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        radius: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        applyModelRotation()
        val dx = x2 - x1
        val dy = y2 - y1
        val dz = z2 - z1
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-4f) return
        val ax = dx / len
        val ay = dy / len
        val az = dz / len

        // Pick an arbitrary vector not parallel to axis (ax, ay, az)
        val upX = if (kotlin.math.abs(ay) < 0.9f) 0f else 1f
        val upY = if (kotlin.math.abs(ay) < 0.9f) 1f else 0f
        val upZ = 0f

        // u = normalize(axis x up)
        var ux = ay * upZ - az * upY
        var uy = az * upX - ax * upZ
        var uz = ax * upY - ay * upX
        val uLen = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-5f)
        ux /= uLen; uy /= uLen; uz /= uLen

        // v = axis x u
        val vx = ay * uz - az * uy
        val vy = az * ux - ax * uz
        val vz = ax * uy - ay * ux

        val sides = 8
        val verts = FloatArray(sides * 6 * 3)
        var idx = 0
        for (i in 0 until sides) {
            val a0 = (2.0 * PI * i / sides).toFloat()
            val a1 = (2.0 * PI * ((i + 1) % sides) / sides).toFloat()
            val c0 = cos(a0) * radius; val s0 = sin(a0) * radius
            val c1 = cos(a1) * radius; val s1 = sin(a1) * radius

            val ox0 = ux * c0 + vx * s0; val oy0 = uy * c0 + vy * s0; val oz0 = uz * c0 + vz * s0
            val ox1 = ux * c1 + vx * s1; val oy1 = uy * c1 + vy * s1; val oz1 = uz * c1 + vz * s1

            val p1x = x1 + ox0; val p1y = y1 + oy0; val p1z = z1 + oz0
            val p2x = x1 + ox1; val p2y = y1 + oy1; val p2z = z1 + oz1
            val q1x = x2 + ox0; val q1y = y2 + oy0; val q1z = z2 + oz0
            val q2x = x2 + ox1; val q2y = y2 + oy1; val q2z = z2 + oz1

            verts[idx++] = p1x; verts[idx++] = p1y; verts[idx++] = p1z
            verts[idx++] = p2x; verts[idx++] = p2y; verts[idx++] = p2z
            verts[idx++] = q2x; verts[idx++] = q2y; verts[idx++] = q2z

            verts[idx++] = p1x; verts[idx++] = p1y; verts[idx++] = p1z
            verts[idx++] = q2x; verts[idx++] = q2y; verts[idx++] = q2z
            verts[idx++] = q1x; verts[idx++] = q1y; verts[idx++] = q1z
        }
        drawTriangles(verts, r, g, b, a)
    }

    private fun drawBoxAt(
        cx: Float, cy: Float, cz: Float,
        hx: Float, hy: Float, hz: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        val verts = floatArrayOf(
            // Top
            cx - hx, cy + hy, cz - hz, cx + hx, cy + hy, cz - hz, cx + hx, cy + hy, cz + hz,
            cx - hx, cy + hy, cz - hz, cx + hx, cy + hy, cz + hz, cx - hx, cy + hy, cz + hz,
            // Bottom
            cx - hx, cy - hy, cz - hz, cx + hx, cy - hy, cz + hz, cx + hx, cy - hy, cz - hz,
            cx - hx, cy - hy, cz - hz, cx - hx, cy - hy, cz + hz, cx + hx, cy - hy, cz + hz,
            // Front
            cx - hx, cy - hy, cz + hz, cx + hx, cy - hy, cz + hz, cx + hx, cy + hy, cz + hz,
            cx - hx, cy - hy, cz + hz, cx + hx, cy + hy, cz + hz, cx - hx, cy + hy, cz + hz,
            // Back
            cx - hx, cy - hy, cz - hz, cx + hx, cy + hy, cz - hz, cx + hx, cy - hy, cz - hz,
            cx - hx, cy - hy, cz - hz, cx - hx, cy + hy, cz - hz, cx + hx, cy + hy, cz - hz,
            // Left
            cx - hx, cy - hy, cz - hz, cx - hx, cy - hy, cz + hz, cx - hx, cy + hy, cz + hz,
            cx - hx, cy - hy, cz - hz, cx - hx, cy + hy, cz + hz, cx - hx, cy + hy, cz - hz,
            // Right
            cx + hx, cy - hy, cz - hz, cx + hx, cy + hy, cz + hz, cx + hx, cy - hy, cz + hz,
            cx + hx, cy - hy, cz - hz, cx + hx, cy + hy, cz - hz, cx + hx, cy + hy, cz + hz
        )
        drawTriangles(verts, r, g, b, a)
    }

    private fun drawCubeAt(cx: Float, cy: Float, cz: Float, s: Float, r: Float, g: Float, b: Float, a: Float) {
        drawBoxAt(cx, cy, cz, s, s, s, r, g, b, a)
    }

    private fun drawCompassAxes() {
        applyModelRotation()
        // North indicator (-Z) in bright cyan
        drawLinesArray(floatArrayOf(0f, -1.5f, 0f, 0f, -1.5f, -1.65f), 0.2f, 0.85f, 1f, 0.9f, 4f)
        // East indicator (+X) in warm orange
        drawLinesArray(floatArrayOf(0f, -1.5f, 0f, 1.65f, -1.5f, 0f), 1f, 0.6f, 0.2f, 0.9f, 4f)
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
