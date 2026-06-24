package com.example.coworking.supabase

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Дни работы локации: бит 0 = понедельник … бит 6 = воскресенье. */
object LocationWorkDays {

    const val ALL_DAYS_MASK = 127
    const val WEEKDAYS_MASK = 31

    val DAY_LABELS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    fun maskFromDayOfWeek(dow: DayOfWeek): Int = 1 shl (dow.value - 1)

    fun isOpenOn(mask: Int, dow: DayOfWeek): Boolean =
        (mask and maskFromDayOfWeek(dow)) != 0

    fun isOpenOn(mask: Int, date: LocalDate): Boolean = isOpenOn(mask, date.dayOfWeek)

    fun toggleDay(mask: Int, dow: DayOfWeek): Int = mask xor maskFromDayOfWeek(dow)

    fun setDay(mask: Int, dow: DayOfWeek, open: Boolean): Int {
        val bit = maskFromDayOfWeek(dow)
        return if (open) mask or bit else mask and bit.inv()
    }

    /** Локация открыта во все дни из filterMask (если filterMask = 0 — без ограничения). */
    fun matchesWeekdayFilter(locationMask: Int, filterMask: Int): Boolean {
        if (filterMask == 0) return true
        return (locationMask and filterMask) == filterMask
    }

    fun isOpenNow(
        mask: Int,
        workTimeStart: String?,
        workTimeEnd: String?,
        now: LocalTime = LocalTime.now(),
        today: LocalDate = LocalDate.now()
    ): Boolean {
        if (!isOpenOn(mask, today)) return false
        val ws = LocationSchedule.workStartUi(workTimeStart)
        val we = LocationSchedule.workEndUi(workTimeEnd)
        if (!we.isAfter(ws)) return false
        return !now.isBefore(ws) && now.isBefore(we)
    }

    /**
     * Фильтр по времени: локация открыта в выбранный момент или пересекается с интервалом.
     * [from]/[to] — полуинтервал [ws, we) локации.
     */
    fun matchesTimeFilter(
        workTimeStart: String?,
        workTimeEnd: String?,
        from: LocalTime?,
        to: LocalTime?
    ): Boolean {
        if (from == null && to == null) return true
        val ws = LocationSchedule.workStartUi(workTimeStart)
        val we = LocationSchedule.workEndUi(workTimeEnd)
        if (!we.isAfter(ws)) return false
        return when {
            from != null && to != null -> {
                val start = minOf(from, to)
                val end = maxOf(from, to)
                isOpenAt(ws, we, start) || isOpenAt(ws, we, end) ||
                    (ws.isBefore(end) && we.isAfter(start))
            }
            from != null -> isOpenAt(ws, we, from)
            else -> isOpenAt(ws, we, to!!)
        }
    }

    private fun isOpenAt(workStart: LocalTime, workEnd: LocalTime, moment: LocalTime): Boolean =
        !moment.isBefore(workStart) && moment.isBefore(workEnd)

    fun formatShort(mask: Int): String {
        if (mask == ALL_DAYS_MASK) return "Ежедневно"
        if (mask == WEEKDAYS_MASK) return "Пн–Пт"
        val open = DayOfWeek.entries.filter { isOpenOn(mask, it) }
        if (open.isEmpty()) return "Закрыто"
        if (open.size == 1) return DAY_LABELS[open.first().value - 1]
        val indices = open.map { it.value - 1 }.sorted()
        val runs = mutableListOf<Pair<Int, Int>>()
        var start = indices.first()
        var end = start
        for (i in 1 until indices.size) {
            if (indices[i] == end + 1) {
                end = indices[i]
            } else {
                runs.add(start to end)
                start = indices[i]
                end = start
            }
        }
        runs.add(start to end)
        return runs.joinToString(", ") { (a, b) ->
            if (a == b) DAY_LABELS[a]
            else "${DAY_LABELS[a]}–${DAY_LABELS[b]}"
        }
    }
}
