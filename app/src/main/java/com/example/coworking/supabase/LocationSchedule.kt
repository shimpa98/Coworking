package com.example.coworking.supabase

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Расписание слотов по настройкам локации. Ручные закрытия — записи в bookings (is_admin_block). */
object LocationSchedule {

    fun parseTimeOrDefault(raw: String?, default: LocalTime): LocalTime {
        if (raw.isNullOrBlank()) return default
        val s = raw.trim().take(8)
        val parts = s.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: default.hour
        val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: default.minute
        return LocalTime.of(h, m)
    }

    fun effectiveSlotMinutes(row: LocationRow): Int =
        row.slotDurationMinutes.coerceIn(15, 480)

    fun workStart(row: LocationRow): LocalTime =
        parseTimeOrDefault(row.workTimeStart, LocalTime.of(8, 0))

    fun workEnd(row: LocationRow): LocalTime =
        parseTimeOrDefault(row.workTimeEnd, LocalTime.of(22, 0))

    fun effectiveSlotMinutesUi(slotMinutes: Int): Int =
        slotMinutes.coerceIn(15, 480)

    fun workStartUi(workTimeStart: String?): LocalTime =
        parseTimeOrDefault(workTimeStart, LocalTime.of(8, 0))

    fun workEndUi(workTimeEnd: String?): LocalTime =
        parseTimeOrDefault(workTimeEnd, LocalTime.of(22, 0))

    /** «HH:mm–HH:mm» для подписи в UI; null если конец не позже начала. */
    fun formatWorkHoursLine(workTimeStart: String?, workTimeEnd: String?): String? {
        val ws = workStartUi(workTimeStart)
        val we = workEndUi(workTimeEnd)
        if (!we.isAfter(ws)) return null
        fun fmt(t: LocalTime): String = String.format("%02d:%02d", t.hour, t.minute)
        return "${fmt(ws)}–${fmt(we)}"
    }

    /**
     * Слоты [start, end) внутри [workStart, workEnd), шаг [slotMinutes] минут.
     * Соседние слоты стыкуются без зазора: 14:00–15:00 и 15:00–16:00 не пересекаются.
     * Последний слот не выходит за workEnd (полуинтервал [workStart, workEnd)).
     * Останавливаемся при переходе LocalTime через полночь — иначе `isAfter(workEnd)` не срабатывает.
     */
    fun buildDaySlots(workStart: LocalTime, workEnd: LocalTime, slotMinutes: Int): List<Pair<LocalTime, LocalTime>> {
        val step = slotMinutes.coerceIn(15, 480)
        if (!workEnd.isAfter(workStart)) return emptyList()
        val out = mutableListOf<Pair<LocalTime, LocalTime>>()
        var cur = workStart
        var guard = 0
        while (guard < 96) {
            guard++
            val nxt = cur.plusMinutes(step.toLong())
            if (!nxt.isAfter(cur)) break
            if (nxt.isAfter(workEnd)) break
            out.add(cur to nxt)
            cur = nxt
        }
        return out
    }

    fun buildDaySlotsForDate(row: LocationRow, date: LocalDate): List<Pair<LocalTime, LocalTime>> {
        if (!LocationWorkDays.isOpenOn(row.workDaysMask, date)) return emptyList()
        return buildDaySlots(workStart(row), workEnd(row), effectiveSlotMinutes(row))
    }

    fun buildDaySlotsForDateUi(
        workTimeStart: String?,
        workTimeEnd: String?,
        slotMinutes: Int,
        workDaysMask: Int,
        date: LocalDate
    ): List<Pair<LocalTime, LocalTime>> {
        if (!LocationWorkDays.isOpenOn(workDaysMask, date)) return emptyList()
        return buildDaySlots(
            workStartUi(workTimeStart),
            workEndUi(workTimeEnd),
            effectiveSlotMinutesUi(slotMinutes)
        )
    }

    fun formatWorkScheduleLine(
        workTimeStart: String?,
        workTimeEnd: String?,
        workDaysMask: Int
    ): String? {
        val hours = formatWorkHoursLine(workTimeStart, workTimeEnd) ?: return null
        val days = LocationWorkDays.formatShort(workDaysMask)
        return "$days · $hours"
    }

    /** Пересечение полуинтервалов [aStart,aEnd) и [bStart,bEnd). */
    fun rangesOverlapHalfOpen(
        aStart: LocalTime,
        aEnd: LocalTime,
        bStart: LocalTime,
        bEnd: LocalTime
    ): Boolean =
        aStart.isBefore(bEnd) && aEnd.isAfter(bStart)

    /**
     * Пересечение брони (ISO instant start/end) со слотом [slotStart, slotEnd) в указанный день.
     * Не зависит от шага сетки: любая бронь закрывает все слоты, с которыми пересекается по времени.
     */
    /** Слот [slotStart, slotEnd) на [day] уже начался или полностью в прошлом — бронировать нельзя. */
    fun isSlotPast(
        day: LocalDate,
        zone: ZoneId,
        slotStart: LocalTime,
        slotEnd: LocalTime,
        now: Instant = Instant.now()
    ): Boolean {
        val slotStartInstant = day.atTime(slotStart).atZone(zone).toInstant()
        return !slotStartInstant.isAfter(now)
    }

    fun bookingOverlapsSlotHalfOpen(
        day: LocalDate,
        zone: ZoneId,
        bookingStartsAtIso: String,
        bookingEndsAtIso: String,
        slotStart: LocalTime,
        slotEnd: LocalTime
    ): Boolean {
        val bStart = runCatching { Instant.parse(bookingStartsAtIso) }.getOrNull() ?: return false
        val bEnd = runCatching { Instant.parse(bookingEndsAtIso) }.getOrNull() ?: return false
        val sStart = day.atTime(slotStart).atZone(zone).toInstant()
        val sEnd = day.atTime(slotEnd).atZone(zone).toInstant()
        return bStart < sEnd && bEnd > sStart
    }

}
