package com.example.coworking.supabase

import java.time.Instant
import kotlin.math.roundToInt

/** Расчёт стоимости брони из почасового тарифа (минимальные единицы валюты). Приоритет: комната → локация. */
object BookingPricing {

    fun hourlyMinor(room: RoomRow, locationPriceHourMinor: Int?): Int? =
        room.priceHourMinor ?: locationPriceHourMinor

    fun currency(room: RoomRow, locationCurrency: String?): String? =
        room.currency?.trim()?.takeIf { it.isNotEmpty() } ?: locationCurrency

    fun totalMinorFromHourly(priceHourMinor: Int?, start: Instant, end: Instant): Int? {
        if (priceHourMinor == null) return null
        val minutes = java.time.Duration.between(start, end).toMinutes().coerceAtLeast(1L)
        val hours = minutes / 60.0
        return (priceHourMinor * hours).roundToInt()
    }

    fun formatMinor(minor: Int?, currency: String?): String {
        if (minor == null) return "—"
        val amount = minor / 100.0
        val c = (currency ?: "UAH").ifBlank { "UAH" }
        return "%.2f %s".format(amount, c)
    }
}
