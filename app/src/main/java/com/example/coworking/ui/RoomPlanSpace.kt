package com.example.coworking.ui

import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * План комнаты в метрах: полигон и центры мест в одной системе координат.
 * Ось X — 0…length_m, ось Y — 0…width_m (вниз по экрану при отрисовке через flip).
 * Наследие: в БД могли быть координаты 0…1; при загрузке один раз умножаем на размеры комнаты (по умолчанию 10×10 м).
 */
object RoomPlanSpace {
    const val DEFAULT_LENGTH_M = 10.0
    const val DEFAULT_WIDTH_M = 10.0
    const val DEFAULT_SEAT_WIDTH_M = 0.5
    const val DEFAULT_SEAT_DEPTH_M = 0.5
    const val DEFAULT_DOOR_WIDTH_M = 0.9
    /** Шаг сетки для автозаполнения мест, м */
    const val DEFAULT_PLACE_GRID_STEP_M = 0.5
    /** Шаг привязки в редакторе по умолчанию, м */
    const val DEFAULT_SNAP_STEP_M = 0.5
    const val MIN_DIMENSION_M = 1.0
    const val MAX_DIMENSION_M = 200.0
    const val MIN_SEAT_DIM_M = 0.2
    const val MAX_SEAT_DIM_M = 5.0

    private const val LEGACY_HI = 1.0001

    fun clampDimensionM(v: Double): Double = v.coerceIn(MIN_DIMENSION_M, MAX_DIMENSION_M)
    fun clampSeatDimM(v: Double): Double = v.coerceIn(MIN_SEAT_DIM_M, MAX_SEAT_DIM_M)

    /** Ширина двери на плане (отрезок), м */
    fun clampDoorWidthM(v: Double): Double = v.coerceIn(0.15, 6.0)

    /**
     * Масштабирование полигона относительно центроида вершин; координаты ограничиваются прямоугольником комнаты.
     * [factor] > 1 — увеличить, < 1 — уменьшить.
     */
    fun scalePolygonInRoom(
        shape: List<List<Double>>,
        factor: Double,
        lengthM: Double,
        widthM: Double
    ): List<List<Double>> {
        if (shape.isEmpty() || factor <= 0.0) return shape
        val L = clampDimensionM(lengthM)
        val W = clampDimensionM(widthM)
        var sx = 0.0
        var sy = 0.0
        var n = 0
        for (p in shape) {
            if (p.size >= 2) {
                sx += p[0]
                sy += p[1]
                n++
            }
        }
        if (n == 0) return shape
        sx /= n
        sy /= n
        return shape.map { p ->
            if (p.size < 2) p
            else {
                val nx = sx + (p[0] - sx) * factor
                val ny = sy + (p[1] - sy) * factor
                listOf(nx.coerceIn(0.0, L), ny.coerceIn(0.0, W))
            }
        }
    }

    fun defaultRectangleShapeMeters(lengthM: Double, widthM: Double): List<List<Double>> {
        val L = clampDimensionM(lengthM)
        val W = clampDimensionM(widthM)
        return listOf(
            listOf(0.0, 0.0),
            listOf(L, 0.0),
            listOf(L, W),
            listOf(0.0, W)
        )
    }

    /** Все вершины в квадрате [0,1]² — считаем нормализованным контуром из старой версии. */
    fun isLegacyNormalizedPolygon(shape: List<List<Double>>): Boolean {
        if (shape.size < 2) return false
        return shape.all { p ->
            p.size >= 2 && p[0] in -1e-6..LEGACY_HI && p[1] in -1e-6..LEGACY_HI
        }
    }

    fun isLegacyNormalizedSeats(seats: List<SeatInfo>): Boolean {
        if (seats.isEmpty()) return false
        return seats.all { s ->
            s.x in -1e-6..LEGACY_HI && s.y in -1e-6..LEGACY_HI
        }
    }

    /**
     * Перевод вершин из старой нормализации 0…1 в метры.
     * Раньше на экране использовалось Y вверх (через 1−y); в метрах храним Y вниз: ym = (1−yn)·W.
     */
    fun normPolygonToMeters(shape: List<List<Double>>, lengthM: Double, widthM: Double): List<List<Double>> {
        val L = clampDimensionM(lengthM)
        val W = clampDimensionM(widthM)
        return shape.map { p ->
            if (p.size < 2) listOf(0.0, 0.0)
            else listOf(p[0] * L, (1.0 - p[1]) * W)
        }
    }

    fun normSeatToMeters(x: Double, y: Double, lengthM: Double, widthM: Double): Pair<Double, Double> {
        val L = clampDimensionM(lengthM)
        val W = clampDimensionM(widthM)
        return x * L to (1.0 - y) * W
    }

    fun migratePolygonToMetersIfNeeded(
        shape: List<List<Double>>,
        lengthM: Double,
        widthM: Double
    ): List<List<Double>> {
        if (shape.isEmpty()) return defaultRectangleShapeMeters(lengthM, widthM)
        return if (isLegacyNormalizedPolygon(shape)) normPolygonToMeters(shape, lengthM, widthM) else shape
    }

    fun migrateSeatToMetersIfNeeded(
        seat: SeatInfo,
        lengthM: Double,
        widthM: Double,
        seatsLookLegacy: Boolean
    ): SeatInfo {
        if (!seatsLookLegacy) return seat
        val (xm, ym) = normSeatToMeters(seat.x, seat.y, lengthM, widthM)
        return seat.copy(x = xm, y = ym)
    }

    fun migrateSeatsToMetersIfNeeded(
        seats: List<SeatInfo>,
        lengthM: Double,
        widthM: Double
    ): List<SeatInfo> {
        val legacy = isLegacyNormalizedSeats(seats)
        if (!legacy) return seats
        return seats.map { migrateSeatToMetersIfNeeded(it, lengthM, widthM, true) }
    }

    /** Точка (mx, my) в метрах внутри полигона (ray casting). */
    fun isPointInPolygonMeters(mx: Double, my: Double, polygon: List<List<Double>>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        val n = polygon.size
        var j = n - 1
        for (i in 0 until n) {
            val xi = polygon[i][0]
            val yi = polygon[i].getOrElse(1) { 0.0 }
            val xj = polygon[j][0]
            val yj = polygon[j].getOrElse(1) { 0.0 }
            if (((yi > my) != (yj > my)) && (mx < (xj - xi) * (my - yi) / (yj - yi + 1e-18) + xi)) inside = !inside
            j = i
        }
        return inside
    }

    private fun seatBoundarySamplePointsMeters(
        cx: Double,
        cy: Double,
        rotation: Int,
        halfWidthM: Double,
        halfDepthM: Double
    ): List<Pair<Double, Double>> {
        val r = (rotation and 3).coerceIn(0, 3)
        val angleRad = r * (kotlin.math.PI / 2.0)
        val c = cos(angleRad)
        val s = sin(angleRad)
        fun rot(px: Double, py: Double): Pair<Double, Double> =
            Pair(cx + px * c - py * s, cy + px * s + py * c)
        val corners = listOf(
            rot(-halfWidthM, -halfDepthM),
            rot(halfWidthM, -halfDepthM),
            rot(halfWidthM, halfDepthM),
            rot(-halfWidthM, halfDepthM)
        )
        val out = ArrayList<Pair<Double, Double>>(40)
        for (i in corners.indices) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            for (k in 0..8) {
                val t = k / 8.0
                out.add(Pair(a.first + (b.first - a.first) * t, a.second + (b.second - a.second) * t))
            }
        }
        out.add(Pair(cx, cy))
        return out
    }

    fun seatFullyInsidePolygon(
        seat: SeatInfo,
        polygon: List<List<Double>>,
        seatHalfWidthM: Double,
        seatHalfDepthM: Double
    ): Boolean {
        if (polygon.size < 3) return true
        return seatBoundarySamplePointsMeters(seat.x, seat.y, seat.rotation, seatHalfWidthM, seatHalfDepthM)
            .all { (px, py) -> isPointInPolygonMeters(px, py, polygon) }
    }

    fun sanitizeSeatsToFitPolygon(
        seats: List<SeatInfo>,
        polygon: List<List<Double>>,
        seatHalfWidthM: Double,
        seatHalfDepthM: Double,
        doorHalfWidthM: Double = seatHalfWidthM,
        doorHalfDepthM: Double = MIN_SEAT_DIM_M * 0.25
    ): List<SeatInfo> =
        seats.filter { s ->
            val hw = if (s.isDoor) doorHalfWidthM else seatHalfWidthM
            val hd = if (s.isDoor) doorHalfDepthM else seatHalfDepthM
            seatFullyInsidePolygon(s, polygon, hw, hd)
        }

    fun snapMeters(value: Double, step: Double): Double {
        if (step <= 0.0) return value
        return (round(value / step) * step).coerceAtLeast(0.0)
    }

    /** Минимальный зазор: касание по сетке не считается пересечением. */
    private const val OVERLAP_TOLERANCE_M = 0.003

    private fun seatHalfExtents(
        seat: SeatInfo,
        seatHalfWidthM: Double,
        seatHalfDepthM: Double,
        doorHalfWidthM: Double,
        doorHalfDepthM: Double
    ): Pair<Double, Double> =
        if (seat.isDoor) doorHalfWidthM to doorHalfDepthM else seatHalfWidthM to seatHalfDepthM

    private fun seatCornersMeters(seat: SeatInfo, halfW: Double, halfD: Double): List<Pair<Double, Double>> {
        val r = (seat.rotation and 3).coerceIn(0, 3)
        val angleRad = r * (kotlin.math.PI / 2.0)
        val c = cos(angleRad)
        val s = sin(angleRad)
        fun rot(px: Double, py: Double): Pair<Double, Double> =
            Pair(seat.x + px * c - py * s, seat.y + px * s + py * c)
        return listOf(
            rot(-halfW, -halfD),
            rot(halfW, -halfD),
            rot(halfW, halfD),
            rot(-halfW, halfD)
        )
    }

    private fun pointInsideRotatedSeatInterior(
        px: Double,
        py: Double,
        seat: SeatInfo,
        halfW: Double,
        halfD: Double
    ): Boolean {
        val r = (seat.rotation and 3).coerceIn(0, 3)
        val angleRad = -r * (kotlin.math.PI / 2.0)
        val dx = px - seat.x
        val dy = py - seat.y
        val c = cos(angleRad)
        val s = sin(angleRad)
        val lx = dx * c - dy * s
        val ly = dx * s + dy * c
        val tol = OVERLAP_TOLERANCE_M
        return lx > -halfW + tol && lx < halfW - tol &&
            ly > -halfD + tol && ly < halfD - tol
    }

    /** true, если два объекта на плане (место или дверь) реально пересекаются (не просто касаются). */
    fun seatsOverlapMeters(
        a: SeatInfo,
        b: SeatInfo,
        seatHalfWidthM: Double,
        seatHalfDepthM: Double,
        doorHalfWidthM: Double,
        doorHalfDepthM: Double
    ): Boolean {
        val (hwA, hdA) = seatHalfExtents(a, seatHalfWidthM, seatHalfDepthM, doorHalfWidthM, doorHalfDepthM)
        val (hwB, hdB) = seatHalfExtents(b, seatHalfWidthM, seatHalfDepthM, doorHalfWidthM, doorHalfDepthM)
        val cornersA = seatCornersMeters(a, hwA, hdA)
        val cornersB = seatCornersMeters(b, hwB, hdB)
        if (cornersA.any { (px, py) -> pointInsideRotatedSeatInterior(px, py, b, hwB, hdB) }) return true
        if (cornersB.any { (px, py) -> pointInsideRotatedSeatInterior(px, py, a, hwA, hdA) }) return true
        return false
    }

    /** Пересечение одного места с любым другим в списке (для перетаскивания). */
    fun seatOverlapsOthers(
        seat: SeatInfo,
        others: List<SeatInfo>,
        seatHalfWidthM: Double,
        seatHalfDepthM: Double,
        doorHalfWidthM: Double,
        doorHalfDepthM: Double
    ): Boolean =
        others.any {
            seatsOverlapMeters(seat, it, seatHalfWidthM, seatHalfDepthM, doorHalfWidthM, doorHalfDepthM)
        }

    fun hasOverlappingSeats(
        seats: List<SeatInfo>,
        seatHalfWidthM: Double,
        seatHalfDepthM: Double,
        doorHalfWidthM: Double,
        doorHalfDepthM: Double
    ): Boolean {
        for (i in seats.indices) {
            for (j in i + 1 until seats.size) {
                if (seatsOverlapMeters(seats[i], seats[j], seatHalfWidthM, seatHalfDepthM, doorHalfWidthM, doorHalfDepthM)) {
                    return true
                }
            }
        }
        return false
    }

    fun seatsOverlapErrorMessage(): String =
        "Места на плане накладываются друг на друга. Разведите их перед сохранением."
}
