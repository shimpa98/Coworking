package com.example.coworking.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Элемент плана: место или дверь. Центр (x,y) в метрах, поворот 0/1/2/3 (шаг 90°). */
data class SeatInfo(
    val id: String? = null,
    val x: Double,
    val y: Double,
    val rotation: Int = 0,
    val isDoor: Boolean = false,
    val label: String? = null
)

private const val PADDING_PX = 32f
/** Радиус попадания по углу (пальцем), px */
private const val VERTEX_HIT_RADIUS_PX = 56f
/** Видимый маркер угла */
private const val VERTEX_CORE_RADIUS_PX = 16f
private const val VERTEX_RING_RADIUS_PX = 30f
private const val SEAT_HIT_RADIUS_PX = 56f
private const val ZOOM_MIN = 0.35f
private const val ZOOM_MAX = 6f

private fun seatNumberFromLabel(label: String?): String? =
    label?.let { Regex("(\\d+)").find(it)?.groupValues?.getOrNull(1) }

private fun DrawScope.drawSnapGridOverlay(
    lengthM: Double,
    widthM: Double,
    gridStepM: Double,
    toPx: (Double, Double) -> Offset,
    roomScheme: androidx.compose.material3.ColorScheme
) {
    val L = lengthM
    val W = widthM
    val step = gridStepM.coerceAtLeast(0.05)
    val roomTopLeft = toPx(0.0, 0.0)
    val roomBottomRight = toPx(L, W)
    val roomLeft = min(roomTopLeft.x, roomBottomRight.x)
    val roomTop = min(roomTopLeft.y, roomBottomRight.y)
    val roomW = abs(roomBottomRight.x - roomTopLeft.x)
    val roomH = abs(roomBottomRight.y - roomTopLeft.y)
    if (roomW < 4f || roomH < 4f) return

    val darkBg = roomScheme.background.luminance() < 0.45f
    val minorColor = if (darkBg) {
        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.42f)
    } else {
        androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.28f)
    }
    val majorColor = if (darkBg) {
        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.72f)
    } else {
        androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.48f)
    }
    val minorStroke = 2f
    val majorStroke = 3f
    val majorEvery = max(1, (1.0 / step).roundToInt())

    fun gridLineIndex(value: Double): Int = (value / step).roundToInt()

    var gx = 0.0
    while (gx <= L + 1e-9) {
        val major = gridLineIndex(gx) % majorEvery == 0
        val xPx = toPx(gx, 0.0).x
        drawLine(
            color = if (major) majorColor else minorColor,
            start = Offset(xPx, roomTop),
            end = Offset(xPx, roomTop + roomH),
            strokeWidth = if (major) majorStroke else minorStroke
        )
        gx += step
    }
    var gy = 0.0
    while (gy <= W + 1e-9) {
        val major = gridLineIndex(gy) % majorEvery == 0
        val yPx = toPx(0.0, gy).y
        drawLine(
            color = if (major) majorColor else minorColor,
            start = Offset(roomLeft, yPx),
            end = Offset(roomLeft + roomW, yPx),
            strokeWidth = if (major) majorStroke else minorStroke
        )
        gy += step
    }
}

private fun seatHalfDimsM(seatWidthM: Double, seatDepthM: Double, doorWidthM: Double, isDoor: Boolean): Pair<Double, Double> {
    if (isDoor) {
        val w = kotlin.math.max(doorWidthM, RoomPlanSpace.MIN_SEAT_DIM_M)
        return w * 0.5 to RoomPlanSpace.MIN_SEAT_DIM_M * 0.25
    }
    return seatWidthM * 0.5 to seatDepthM * 0.5
}

/**
 * Редактор плана в метрах: полигон, перетаскивание углов и мест, опциональный snap,
 * при включённом snap — сетка с шагом [snapStepM]; pinch + pan для масштаба. Координаты как в [RoomPlanView].
 */
@Composable
fun PolygonShapeEditor(
    lengthM: Double,
    widthM: Double,
    seatWidthM: Double,
    seatDepthM: Double,
    doorWidthM: Double,
    snapEnabled: Boolean,
    snapStepM: Double,
    shape: List<List<Double>>,
    onShapeChange: (List<List<Double>>) -> Unit,
    seats: List<SeatInfo>,
    onSeatsChange: (List<SeatInfo>) -> Unit,
    selectedSeatIndex: Int?,
    onSeatSelected: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val L = RoomPlanSpace.clampDimensionM(lengthM)
    val W = RoomPlanSpace.clampDimensionM(widthM)
    val sw = RoomPlanSpace.clampSeatDimM(seatWidthM)
    val sd = RoomPlanSpace.clampSeatDimM(seatDepthM)
    val dw = RoomPlanSpace.clampDoorWidthM(doorWidthM)

    var currentShape by remember(shape, L, W) { mutableStateOf(shape) }
    if (shape != currentShape && shape.isNotEmpty()) currentShape = shape

    val shapeRef = remember { mutableStateOf(currentShape) }
    shapeRef.value = currentShape
    val seatsRef = remember { mutableStateOf(seats) }
    seatsRef.value = seats

    var layoutSize by remember { mutableStateOf(Size.Zero) }
    var draggedVertexIndex by remember { mutableStateOf<Int?>(null) }
    var draggedSeatIndex by remember { mutableStateOf<Int?>(null) }
    var zoom by remember(L, W) { mutableFloatStateOf(1f) }
    var pan by remember(L, W) { mutableStateOf(Offset.Zero) }

    val points = currentShape
    val scheme = MaterialTheme.colorScheme
    val strokeColor = scheme.outline
    val vertexColor = scheme.primary
    val seatColor = scheme.primary.copy(alpha = 0.4f)
    val seatFrontEdgeColor = scheme.tertiary

    fun basePxPerM(): Float {
        if (layoutSize.width <= 0f || layoutSize.height <= 0f) return 1f
        val cw = layoutSize.width - 2 * PADDING_PX
        val ch = layoutSize.height - 2 * PADDING_PX
        if (cw <= 0f || ch <= 0f) return 1f
        return min(cw / L.toFloat(), ch / W.toFloat()).coerceAtLeast(1e-4f)
    }

    fun pxPerM(): Float = basePxPerM() * zoom

    fun toPx(mx: Double, my: Double): Offset {
        if (layoutSize.width <= 0f) return Offset.Zero
        val s = pxPerM()
        return Offset(
            PADDING_PX + pan.x + (mx.toFloat() * s),
            PADDING_PX + pan.y + (my.toFloat() * s)
        )
    }

    fun toMeters(offset: Offset): Pair<Double, Double> {
        val s = pxPerM().toDouble().coerceAtLeast(1e-9)
        val mx = ((offset.x - PADDING_PX - pan.x) / s).coerceIn(0.0, L)
        val my = ((offset.y - PADDING_PX - pan.y) / s).coerceIn(0.0, W)
        return mx to my
    }

    fun snapPair(mx: Double, my: Double): Pair<Double, Double> {
        if (!snapEnabled || snapStepM <= 0.0) return mx to my
        return RoomPlanSpace.snapMeters(mx, snapStepM).coerceIn(0.0, L) to
            RoomPlanSpace.snapMeters(my, snapStepM).coerceIn(0.0, W)
    }

    fun hitTestSeat(offset: Offset): Int? {
        val list = seatsRef.value
        var best = -1
        var bestD = Float.MAX_VALUE
        val sPx = pxPerM()
        list.forEachIndexed { i, seat ->
            val (hw, hd) = seatHalfDimsM(sw, sd, dw, seat.isDoor)
            val centerPx = toPx(seat.x, seat.y)
            val diagPx = hypot((hw * 2.0 * sPx).toFloat(), (hd * 2.0 * sPx).toFloat()) * 0.5f + 12f
            val hitR = max(SEAT_HIT_RADIUS_PX, diagPx)
            val d = hypot(offset.x - centerPx.x, offset.y - centerPx.y)
            if (d < hitR && d < bestD) {
                best = i
                bestD = d
            }
        }
        return if (best >= 0) best else null
    }

    fun hitTestVertex(offset: Offset): Int? {
        val pts = shapeRef.value
        var best = -1
        var bestD = Float.MAX_VALUE
        pts.forEachIndexed { i, p ->
            if (p.size < 2) return@forEachIndexed
            val px = toPx(p[0], p[1])
            val d = hypot(offset.x - px.x, offset.y - px.y)
            if (d < VERTEX_HIT_RADIUS_PX && d < bestD) {
                best = i
                bestD = d
            }
        }
        return if (best >= 0) best else null
    }

    fun placeSeatAt(offset: Offset, idx: Int) {
        val raw = toMeters(offset)
        var (mx, my) = snapPair(raw.first, raw.second)
        val list = seatsRef.value
        if (idx !in list.indices) return
        val item = list[idx]
        val (hw, hd) = seatHalfDimsM(sw, sd, dw, item.isDoor)
        val probe = SeatInfo(item.id, mx, my, item.rotation, item.isDoor, item.label)
        if (!RoomPlanSpace.seatFullyInsidePolygon(probe, shapeRef.value, hw, hd)) return
        val others = list.filterIndexed { i, _ -> i != idx }
        if (RoomPlanSpace.seatOverlapsOthers(probe, others, sw * 0.5, sd * 0.5, dw * 0.5, RoomPlanSpace.MIN_SEAT_DIM_M * 0.25)) return
        val newList = list.mapIndexed { i, it -> if (i == idx) probe else it }
        seatsRef.value = newList
        onSeatsChange(newList)
    }

    Box(
        modifier = modifier
            .heightIn(min = 280.dp)
            .onSizeChanged { layoutSize = Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(L, W, zoom, pan, layoutSize.width, layoutSize.height) {
                if (layoutSize.width <= 0f || layoutSize.height <= 0f) return@pointerInput
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    zoom = (zoom * zoomChange).coerceIn(ZOOM_MIN, ZOOM_MAX)
                    pan += panChange
                }
            }
            .pointerInput(L, W, zoom, pan, layoutSize.width, layoutSize.height, seats, selectedSeatIndex, currentShape, dw) {
                if (layoutSize.width <= 0f || layoutSize.height <= 0f) return@pointerInput
                detectTapGestures(
                    onTap = { offset ->
                        val seatHit = hitTestSeat(offset)
                        if (seatHit != null) {
                            onSeatSelected(seatHit)
                            return@detectTapGestures
                        }
                        val idx = selectedSeatIndex
                        if (idx != null && idx in seatsRef.value.indices) {
                            placeSeatAt(offset, idx)
                            onSeatSelected(null)
                        } else {
                            onSeatSelected(null)
                        }
                    }
                )
            }
            .pointerInput(L, W, zoom, pan, layoutSize.width, layoutSize.height, currentShape) {
                if (layoutSize.width <= 0f || layoutSize.height <= 0f) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        val vi = hitTestVertex(offset)
                        if (vi != null) {
                            draggedVertexIndex = vi
                            draggedSeatIndex = null
                        } else {
                            val si = hitTestSeat(offset)
                            draggedSeatIndex = si
                            draggedVertexIndex = null
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val pos = change.position
                        val vIdx = draggedVertexIndex
                        if (vIdx != null) {
                            val raw = toMeters(pos)
                            val (mx, my) = if (snapEnabled && snapStepM > 0.0) snapPair(raw.first, raw.second) else raw
                            val latest = shapeRef.value.toMutableList()
                            if (vIdx < latest.size && latest[vIdx].size >= 2) {
                                latest[vIdx] = listOf(mx, my)
                                currentShape = latest
                                shapeRef.value = latest
                                onShapeChange(latest)
                            }
                            return@detectDragGestures
                        }
                        val sIdx = draggedSeatIndex
                        if (sIdx != null) {
                            placeSeatAt(pos, sIdx)
                        }
                    },
                    onDragEnd = {
                        draggedVertexIndex = null
                        draggedSeatIndex = null
                    },
                    onDragCancel = {
                        draggedVertexIndex = null
                        draggedSeatIndex = null
                    }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (points.size < 2) return@Canvas
            val w = size.width - 2 * PADDING_PX
            val h = size.height - 2 * PADDING_PX
            if (w > 0f && h > 0f) {
                val roomTopLeft = toPx(0.0, 0.0)
                val roomBottomRight = toPx(L, W)
                val roomLeft = min(roomTopLeft.x, roomBottomRight.x)
                val roomTop = min(roomTopLeft.y, roomBottomRight.y)
                val roomW = abs(roomBottomRight.x - roomTopLeft.x)
                val roomH = abs(roomBottomRight.y - roomTopLeft.y)
                drawRect(
                    color = scheme.surfaceContainerHigh.copy(alpha = 0.55f),
                    topLeft = Offset(roomLeft, roomTop),
                    size = Size(roomW, roomH)
                )
            }

            val ppm = pxPerM()
            val halfPxW = (sw.toFloat() * ppm * 0.5f).coerceAtLeast(4f)
            val halfPxD = (sd.toFloat() * ppm * 0.5f).coerceAtLeast(4f)
            val doorColor = scheme.secondary
            val textPaint = Paint().apply {
                color = scheme.onSurface.toArgb()
                textAlign = Paint.Align.CENTER
                textSize = (min(halfPxW, halfPxD) * 0.85f).coerceAtLeast(12f)
                isAntiAlias = true
                isFakeBoldText = true
            }
            seats.forEachIndexed { idx, seat ->
                val centerPx = toPx(seat.x, seat.y)
                val (hwPx, hdPx) = if (seat.isDoor) {
                    val halfDoorPx = (dw.toFloat() * ppm * 0.5f).coerceAtLeast(6f)
                    kotlin.math.max(halfDoorPx, 8f) to 6f
                } else {
                    halfPxW to halfPxD
                }
                val r = (seat.rotation and 3).coerceIn(0, 3)
                val angleRad = r * (kotlin.math.PI / 2.0)
                val c = cos(angleRad).toFloat()
                val s = sin(angleRad).toFloat()
                fun rot(px: Float, py: Float) = Offset(
                    centerPx.x + px * c - py * s,
                    centerPx.y + px * s + py * c
                )
                val corners = listOf(
                    rot(-hwPx, -hdPx),
                    rot(hwPx, -hdPx),
                    rot(hwPx, hdPx),
                    rot(-hwPx, hdPx)
                )
                val frontStart = corners[0]
                val frontEnd = corners[1]
                if (seat.isDoor) {
                    val strokeW = (dw.toFloat() * ppm).coerceIn(8f, 36f)
                    drawLine(color = doorColor, start = frontStart, end = frontEnd, strokeWidth = strokeW)
                    drawLine(color = doorColor.copy(alpha = 0.5f), start = frontStart, end = frontEnd, strokeWidth = strokeW * 0.55f)
                } else {
                    val path = Path().apply {
                        moveTo(corners[0].x, corners[0].y)
                        corners.drop(1).forEach { lineTo(it.x, it.y) }
                        close()
                    }
                    drawPath(path, color = seatColor, style = Stroke(width = 3f))
                    drawPath(path, color = seatColor.copy(alpha = 0.2f))
                    drawLine(color = seatFrontEdgeColor, start = frontStart, end = frontEnd, strokeWidth = 5f)
                    val fallbackNumber = seats.filter { !it.isDoor }.indexOf(seat) + 1
                    val label = seatNumberFromLabel(seat.label) ?: fallbackNumber.toString()
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        centerPx.x,
                        centerPx.y + (textPaint.textSize * 0.35f),
                        textPaint
                    )
                }
                if (selectedSeatIndex == idx) {
                    val path = Path().apply {
                        moveTo(corners[0].x, corners[0].y)
                        corners.drop(1).forEach { lineTo(it.x, it.y) }
                        close()
                    }
                    drawPath(path, color = seatFrontEdgeColor.copy(alpha = 0.35f))
                }
            }

            val path = Path().apply {
                val first = toPx(points[0][0], points[0].getOrElse(1) { 0.0 })
                moveTo(first.x, first.y)
                points.drop(1).forEach { p ->
                    val pt = toPx(p[0], p.getOrElse(1) { 0.0 })
                    lineTo(pt.x, pt.y)
                }
                if (points.size > 2) close()
            }
            drawPath(path, color = strokeColor, style = Stroke(width = 4f))

            if (snapEnabled && snapStepM > 0.0) {
                drawSnapGridOverlay(L, W, snapStepM, ::toPx, scheme)
            }

            val vertexRing = vertexColor.copy(alpha = 0.28f)
            val vertexStroke = scheme.surface
            points.forEachIndexed { vi, p ->
                if (p.size >= 2) {
                    val pt = toPx(p[0], p[1])
                    val active = draggedVertexIndex == vi
                    val ringR = if (active) VERTEX_RING_RADIUS_PX * 1.15f else VERTEX_RING_RADIUS_PX
                    val coreR = if (active) VERTEX_CORE_RADIUS_PX * 1.2f else VERTEX_CORE_RADIUS_PX
                    drawCircle(color = vertexRing, radius = ringR, center = pt)
                    drawCircle(color = vertexStroke, radius = coreR + 2f, center = pt)
                    drawCircle(color = vertexColor, radius = coreR, center = pt)
                    drawCircle(
                        color = vertexColor,
                        radius = coreR,
                        center = pt,
                        style = Stroke(width = 3f)
                    )
                }
            }
        }
    }
}
