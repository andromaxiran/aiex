package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import com.example.domain.model.*
import kotlin.math.hypot

@Composable
fun GeoDrawingCanvas(
    layers: List<GeoLayerItem>,
    structures: List<GeoStructureItem>,
    selectedLayerId: String?,
    toolMode: ToolMode,
    activeColorHex: Long,
    activeScaleDenominator: Int,
    onAddLayerPoints: (List<GeoPoint2D>) -> Unit,
    onAddStructurePoints: (List<GeoPoint2D>, StructureKind) -> Unit,
    onBeginVertexDrag: () -> Unit,
    onUpdateVertex: (layerId: String, vertexIndex: Int, newPoint: GeoPoint2D) -> Unit,
    onSelectLayer: (String?) -> Unit,
    onMeasureDistanceMeters: (Double?) -> Unit,
    modifier: Modifier = Modifier
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var activeStroke by remember { mutableStateOf<List<GeoPoint2D>>(emptyList()) }
    var measureStart by remember { mutableStateOf<GeoPoint2D?>(null) }
    var measureEnd by remember { mutableStateOf<GeoPoint2D?>(null) }
    var draggingVertex by remember { mutableStateOf<Pair<String, Int>?>(null) }

    val latestLayers by rememberUpdatedState(layers)
    val latestToolMode by rememberUpdatedState(toolMode)
    val latestScaleDen by rememberUpdatedState(activeScaleDenominator)
    val latestOnAddLayer by rememberUpdatedState(onAddLayerPoints)
    val latestOnAddStructure by rememberUpdatedState(onAddStructurePoints)
    val latestOnBeginVertexDrag by rememberUpdatedState(onBeginVertexDrag)
    val latestOnUpdateVertex by rememberUpdatedState(onUpdateVertex)
    val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)
    val latestOnMeasure by rememberUpdatedState(onMeasureDistanceMeters)

    fun screenToWorld(screen: Offset): GeoPoint2D {
        return GeoPoint2D(
            x = (screen.x - panOffset.x) / scale,
            y = (screen.y - panOffset.y) / scale
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFFAFBFD))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val mode = latestToolMode
                    val startWorld = screenToWorld(firstDown.position)

                    if (mode == ToolMode.EDIT_VERTEX) {
                        var found: Pair<String, Int>? = null
                        var minDist = 38f / scale
                        latestLayers.filter { it.isVisible }.forEach { layer ->
                            layer.points.forEachIndexed { idx, pt ->
                                val d = hypot(pt.x - startWorld.x, pt.y - startWorld.y)
                                if (d < minDist) {
                                    minDist = d
                                    found = layer.id to idx
                                }
                            }
                        }
                        if (found != null) {
                            latestOnSelectLayer(found!!.first)
                            latestOnBeginVertexDrag()
                            draggingVertex = found
                        } else {
                            val near = latestLayers.firstOrNull { l ->
                                l.points.any { hypot(it.x - startWorld.x, it.y - startWorld.y) < 60f / scale }
                            }
                            latestOnSelectLayer(near?.id)
                        }
                    } else if (mode == ToolMode.DRAW_LAYER ||
                        mode == ToolMode.DRAW_FAULT ||
                        mode == ToolMode.DRAW_FOLD ||
                        mode == ToolMode.DRAW_ALTERATION
                    ) {
                        activeStroke = listOf(startWorld)
                    } else if (mode == ToolMode.MEASURE) {
                        measureStart = startWorld
                        measureEnd = startWorld
                    }

                    var multiTouchUsed = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2 || mode == ToolMode.PAN_ZOOM) {
                            if (pressed.size >= 2) multiTouchUsed = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)

                            val newScale = (scale * zoomChange).coerceIn(0.35f, 4.5f)
                            if (centroid != Offset.Unspecified) {
                                panOffset = centroid - ((centroid - panOffset) / scale) * newScale + panChange
                            } else {
                                panOffset += panChange
                            }
                            scale = newScale
                            event.changes.forEach { it.consume() }
                        } else if (!multiTouchUsed) {
                            val current = pressed.first()
                            val worldPt = screenToWorld(current.position)
                            when (mode) {
                                ToolMode.EDIT_VERTEX -> {
                                    draggingVertex?.let { (lid, vIdx) ->
                                        latestOnUpdateVertex(lid, vIdx, worldPt)
                                    }
                                }
                                ToolMode.DRAW_LAYER,
                                ToolMode.DRAW_FAULT,
                                ToolMode.DRAW_FOLD,
                                ToolMode.DRAW_ALTERATION -> {
                                    val last = activeStroke.lastOrNull()
                                    if (last == null || hypot(worldPt.x - last.x, worldPt.y - last.y) > 12f / scale) {
                                        activeStroke = activeStroke + worldPt
                                    }
                                }
                                ToolMode.MEASURE -> {
                                    measureEnd = worldPt
                                    measureStart?.let { s ->
                                        val pxDist = hypot(worldPt.x - s.x, worldPt.y - s.y).toDouble()
                                        val meters = (pxDist / 50.0) * (latestScaleDen / 100.0) * 10.0
                                        latestOnMeasure(meters)
                                    }
                                }
                                ToolMode.PAN_ZOOM -> Unit
                            }
                            current.consume()
                        }
                    }

                    draggingVertex = null
                    if (!multiTouchUsed) {
                        when (mode) {
                            ToolMode.DRAW_LAYER -> if (activeStroke.size >= 3) {
                                latestOnAddLayer(simplifyPolyline(activeStroke))
                            }
                            ToolMode.DRAW_FAULT -> if (activeStroke.size >= 2) {
                                latestOnAddStructure(simplifyPolyline(activeStroke), StructureKind.NORMAL_FAULT)
                            }
                            ToolMode.DRAW_FOLD -> if (activeStroke.size >= 2) {
                                latestOnAddStructure(simplifyPolyline(activeStroke), StructureKind.ANTICLINE)
                            }
                            ToolMode.DRAW_ALTERATION -> if (activeStroke.size >= 3) {
                                latestOnAddStructure(simplifyPolyline(activeStroke), StructureKind.MINERALIZATION_ZONE)
                            }
                            else -> Unit
                        }
                    }
                    activeStroke = emptyList()
                }
            }
    ) {
        val gridStep = 50f * scale
        val startX = (panOffset.x % gridStep)
        val startY = (panOffset.y % gridStep)
        var x = startX
        while (x < size.width) {
            drawLine(Color(0xFFE3E8EF), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            x += gridStep
        }
        var y = startY
        while (y < size.height) {
            drawLine(Color(0xFFE3E8EF), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            y += gridStep
        }

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.translate(panOffset.x, panOffset.y)
            nc.scale(scale, scale)
            GeoSectionRenderer.drawLayersAndStructures(
                canvas = nc,
                layers = layers,
                structures = structures,
                selectedLayerId = selectedLayerId,
                showNodes = toolMode == ToolMode.EDIT_VERTEX
            )
            nc.restore()
        }

        if (activeStroke.size >= 2) {
            val path = Path().apply {
                val first = activeStroke.first()
                moveTo(first.x * scale + panOffset.x, first.y * scale + panOffset.y)
                for (i in 1 until activeStroke.size) {
                    val p = activeStroke[i]
                    lineTo(p.x * scale + panOffset.x, p.y * scale + panOffset.y)
                }
            }
            drawPath(
                path = path,
                color = Color(activeColorHex),
                style = Stroke(width = 4f)
            )
        }

        if (toolMode == ToolMode.MEASURE && measureStart != null && measureEnd != null) {
            val p1 = Offset(measureStart!!.x * scale + panOffset.x, measureStart!!.y * scale + panOffset.y)
            val p2 = Offset(measureEnd!!.x * scale + panOffset.x, measureEnd!!.y * scale + panOffset.y)
            drawLine(Color(0xFFD84315), p1, p2, strokeWidth = 4f)
            drawCircle(Color(0xFFD84315), 8f, p1)
            drawCircle(Color(0xFFD84315), 8f, p2)
        }
    }
}

private fun simplifyPolyline(points: List<GeoPoint2D>, minGap: Float = 24f): List<GeoPoint2D> {
    if (points.size <= 3) return points
    val result = mutableListOf(points.first())
    for (i in 1 until points.lastIndex) {
        val prev = result.last()
        val cur = points[i]
        if (hypot(cur.x - prev.x, cur.y - prev.y) >= minGap) {
            result.add(cur)
        }
    }
    result.add(points.last())
    return result
}
