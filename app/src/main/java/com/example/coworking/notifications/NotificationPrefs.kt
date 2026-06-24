package com.example.coworking.notifications

import android.content.Context

/** Локальные флаги: какие уведомления уже показывали, какие командные брони уже видели. */
object NotificationPrefs {

    private const val PREFS = "coworking_notifications"
    private const val KEY_TEAM_WATCHER_INIT = "team_watcher_initialized"
    private const val KEY_KNOWN_TEAM_BOOKINGS = "known_team_booking_ids"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun wasSent(context: Context, key: String): Boolean =
        prefs(context).getBoolean(key, false)

    fun markSent(context: Context, key: String) {
        prefs(context).edit().putBoolean(key, true).apply()
    }

    fun isTeamWatcherInitialized(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TEAM_WATCHER_INIT, false)

    fun initTeamWatcher(context: Context, bookingIds: Collection<String>) {
        prefs(context).edit()
            .putStringSet(KEY_KNOWN_TEAM_BOOKINGS, bookingIds.toSet())
            .putBoolean(KEY_TEAM_WATCHER_INIT, true)
            .apply()
    }

    fun knownTeamBookingIds(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_KNOWN_TEAM_BOOKINGS, emptySet()) ?: emptySet()

    fun addKnownTeamBookings(context: Context, bookingIds: Collection<String>) {
        val merged = knownTeamBookingIds(context).toMutableSet()
        merged.addAll(bookingIds)
        prefs(context).edit()
            .putStringSet(KEY_KNOWN_TEAM_BOOKINGS, merged)
            .apply()
    }

    /** После выхода — иначе у следующего пользователя не сработают командные уведомления. */
    fun clearForSignOut(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
