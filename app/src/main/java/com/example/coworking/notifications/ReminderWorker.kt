package com.example.coworking.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.coworking.supabase.AuthHelper
import com.example.coworking.supabase.BookingRow
import com.example.coworking.supabase.BookingsRepository
import com.example.coworking.supabase.SupabaseClient
import com.example.coworking.supabase.TeamsRepository
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Периодическая проверка (минимум ~15 мин между запусками WorkManager):
 * — напоминание ~за 24 ч и ~за 1 ч до начала брони (личные и командные);
 * — новая командная бронь, созданная другим участником.
 */
class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!NotificationHelper.canPost(applicationContext)) return Result.success()

        val session = withContext(Dispatchers.IO) {
            if (!AuthHelper.restoreSession()) return@withContext null
            SupabaseClient.client.auth.currentSessionOrNull()
        } ?: return Result.success()
        val token = session.accessToken
        val userId = AuthHelper.extractUserIdFromAccessToken(token) ?: return Result.success()
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val timeFmt = DateTimeFormatter.ofPattern("dd.MM HH:mm")

        val bookings = BookingsRepository.getVisibleForUser(userId, token).getOrElse { emptyList() }
        val active = bookings.filter { b ->
            b.status == "active" &&
                b.cancelledAt == null &&
                !b.isAdminBlock
        }

        val teamNames = TeamsRepository.getTeamsForUser(userId, token)
            .getOrElse { emptyList() }
            .associate { it.id to it.name }

        checkTeamBookings(active, userId, teamNames, zone, timeFmt)
        checkReminders(active, now, zone)

        return Result.success()
    }

    private fun checkTeamBookings(
        active: List<BookingRow>,
        userId: String,
        teamNames: Map<String, String>,
        zone: ZoneId,
        timeFmt: DateTimeFormatter
    ) {
        val teamBookings = active.filter { !it.teamId.isNullOrBlank() }
        val ids = teamBookings.map { it.id }.toSet()

        if (!NotificationPrefs.isTeamWatcherInitialized(applicationContext)) {
            NotificationPrefs.initTeamWatcher(applicationContext, ids)
            return
        }

        val known = NotificationPrefs.knownTeamBookingIds(applicationContext)
        val newFromOthers = teamBookings.filter { b ->
            b.userId != userId && b.id !in known
        }

        newFromOthers.forEach { b ->
            val teamName = b.teamId?.let { teamNames[it] } ?: "команда"
            val start = runCatching { Instant.parse(b.startsAt).atZone(zone) }.getOrNull()
            val whenStr = start?.format(timeFmt) ?: ""
            NotificationHelper.show(
                applicationContext,
                NotificationHelper.CHANNEL_TEAMS,
                "team_new_${b.id}".hashCode(),
                "Новая бронь в команде",
                "«$teamName»: бронь коллеги${if (whenStr.isNotEmpty()) " с $whenStr" else ""}."
            )
        }

        if (newFromOthers.isNotEmpty() || ids.isNotEmpty()) {
            NotificationPrefs.addKnownTeamBookings(applicationContext, ids)
        }
    }

    /**
     * Окно «за ~1 ч» шире 15 мин (минимальный интервал WorkManager), чтобы хотя бы одна
     * фоновая проверка попала в диапазон ~45–60 мин до начала.
     */
    private fun checkReminders(active: List<BookingRow>, now: Instant, zone: ZoneId) {
        active.forEach { b ->
            val start = runCatching { Instant.parse(b.startsAt) }.getOrNull() ?: return@forEach
            if (!start.isAfter(now)) return@forEach
            val minutes = java.time.Duration.between(now, start).toMinutes()
            val time = start.atZone(zone).toLocalTime().toString().take(5)
            val prefix = if (b.teamId != null) "Командная бронь" else "Бронирование"

            if (minutes in 20 * 60..28 * 60) {
                val key = "b24_${b.id}"
                if (!NotificationPrefs.wasSent(applicationContext, key)) {
                    NotificationHelper.show(
                        applicationContext,
                        NotificationHelper.CHANNEL_BOOKINGS,
                        key.hashCode(),
                        "$prefix завтра",
                        "Напоминание: начало примерно через сутки ($time)."
                    )
                    NotificationPrefs.markSent(applicationContext, key)
                }
            }

            // 35–80 мин: перекрывает 45–60 мин при опросе раз в ~15 мин; в тексте — точный остаток
            if (minutes in REMINDER_1H_MIN_MINUTES..REMINDER_1H_MAX_MINUTES) {
                val key = "b1_${b.id}"
                if (!NotificationPrefs.wasSent(applicationContext, key)) {
                    NotificationHelper.show(
                        applicationContext,
                        NotificationHelper.CHANNEL_BOOKINGS,
                        key.hashCode(),
                        "$prefix скоро",
                        "До начала осталось ${formatMinutesLeft(minutes)} (в $time)."
                    )
                    NotificationPrefs.markSent(applicationContext, key)
                }
            }
        }
    }

    private fun formatMinutesLeft(minutes: Long): String {
        val m = minutes.coerceAtLeast(1)
        val n = (m % 100).toInt()
        val n1 = n % 10
        val word = when {
            n1 == 1 && n != 11 -> "минута"
            n1 in 2..4 && n !in 12..14 -> "минуты"
            else -> "минут"
        }
        return "$m $word"
    }

    companion object {
        private const val REMINDER_1H_MIN_MINUTES = 35L
        private const val REMINDER_1H_MAX_MINUTES = 80L
    }
}
