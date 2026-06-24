package com.example.coworking.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val PADDING_PX = 32f
private const val SEAT_HIT_RADIUS_PX = 40f
private const val ZOOM_MIN = 0.35f
private const val ZOOM_MAX = 6f

private fun seatNumberFromLabel(label: String?): String? =
    label?.let { Regex("(\\d+)").find(it)?.groupValues?.getOrNull(1) }

/**
 * Только отображение плана в метрах: тот же масштаб, что и в редакторе (fit + pinch/pan).
 */
@Composable
fun RoomPlanView(
    lengthM: Double,
    widthM: Double,
    seatWidthM: Double,
    seatDepthM: Double,
    doorWidthM: Double,
    shape: List<List<Double>>,
    seats: List<SeatInfo>,
    /** Подсветка выбранного места (например при бронировании). */
    selectedSeatId: String? = null,
    onSeatClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Минимальная высота, если родитель не задаёт высоту явно. */
    minHeight: Dp = 200.dp
) {
    val L = RoomPlanSpace.clampDimensionM(lengthM)
    val W = RoomPlanSpace.clampDimensionM(widthM)
    val sw = RoomPlanSpace.clampSeatDimM(seatWidthM)
    val sd = RoomPlanSpace.clampSeatDimM(seatDepthM)
    val dw = RoomPlanSpace.clampDoorWidthM(doorWidthM)

    var layoutSize by remember { mutableStateOf(Size.Zero) }
    var zoom by remember(L, W) { mutableFloatStateOf(1f) }
    var pan by remember(L, W) { mutableStateOf(Offset.Zero) }

    val scheme = MaterialTheme.colorScheme
    val strokeColor = scheme.outline
    val fillColor = scheme.surfaceContainerHighest.copy(alpha = 0.5f)
    val seatColor = scheme.primary.copy(alpha = 0.5f)
    val seatFrontColor = scheme.primary
    val seatLabelColor = scheme.onSurface
    val selectedRingColor = scheme.tertiary
    val doorColor = Color(0xFF2E7D32)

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

    Box(
        modifier = modifier
            .heightIn(min = minHeight)
            .onSizeChanged { layoutSize = Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(L, W, zoom, pan, layoutSize.width, layoutSize.height) {
                if (layoutSize.width <= 0f || layoutSize.height <= 0f) return@pointerInput
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    zoom = (zoom * zoomChange).coerceIn(ZOOM_MIN, ZOOM_MAX)
                    pan += panChange
                }
            }
            .then(
                onSeatClick?.let { handler ->
                    Modifier.pointerInput(seats, L, W, zoom, pan, layoutSize.width, layoutSize.height, sw, sd) {
                        detectTapGestures { offset ->
                            val sPx = pxPerM()
                            val hit = seats.firstOrNull { seat ->
                                if (seat.isDoor || seat.id == null) return@firstOrNull false
                                val hw = sw * 0.5
                                val hd = sd * 0.5
                                val diagPx = hypot((hw * 2.0 * sPx).toFloat(), (hd * 2.0 * sPx).toFloat()) * 0.5f + 10f
                                val hitR = max(SEAT_HIT_RADIUS_PX, diagPx)
                                val c = toPx(seat.x, seat.y)
                                hypot(offset.x - c.x, offset.y - c.y) < hitR
                            }
                            hit?.id?.let { id -> handler(id) }
                        }
                    }
                } ?: Modifier
            )
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (shape.size < 2 || shape.any { it.size < 2 }) return@Canvas
            val w = size.width - 2 * PADDING_PX
            val h = size.height - 2 * PADDING_PX
            if (w <= 0f || h <= 0f) return@Canvas

            val points = shape
            val ppm = pxPerM()
            val halfPxW = (sw.toFloat() * ppm * 0.5f).coerceAtLeast(4f)
            val halfPxD = (sd.toFloat() * ppm * 0.5f).coerceAtLeast(4f)
            val textPaint = Paint().apply {
                color = seatLabelColor.toArgb()
                textAlign = Paint.Align.CENTER
                textSize = (min(halfPxW, halfPxD) * 0.8f).coerceAtLeast(12f)
                isAntiAlias = true
                isFakeBoldText = true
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
            drawPath(path, fillColor)
            drawPath(path, strokeColor, style = Stroke(width = 3f))

            seats.forEach { seat ->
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
                    val seatPath = Path().apply {
                        moveTo(corners[0].x, corners[0].y)
                        corners.drop(1).forEach { lineTo(it.x, it.y) }
                        close()
                    }
                    val isSelected = selectedSeatId != null && seat.id == selectedSeatId
                    if (isSelected) {
                        drawPath(seatPath, color = selectedRingColor.copy(alpha = 0.35f))
                        drawPath(seatPath, color = selectedRingColor, style = Stroke(width = 5f))
                    }
                    drawPath(seatPath, seatColor, style = Stroke(width = 2.5f))
                    drawPath(seatPath, seatColor.copy(alpha = 0.25f))
                    drawLine(color = seatFrontColor, start = frontStart, end = frontEnd, strokeWidth = 4f)
                    val fallbackNumber = seats.filter { !it.isDoor }.indexOf(seat) + 1
                    val label = seatNumberFromLabel(seat.label) ?: fallbackNumber.toString()
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        centerPx.x,
                        centerPx.y + (textPaint.textSize * 0.35f),
                        textPaint
                    )
                }
            }
        }
    }
}
