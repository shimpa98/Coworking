package com.example.coworking.supabase

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.patch
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Таблица public.bookings: id, user_id, location_id, room_id, seat_id, starts_at, ends_at, status, created_at,
 * payment_status (pending | paid | rejected), подтверждение оплаты админом.
 */
@Serializable
data class BookingRow(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("location_id") val locationId: String,
    @SerialName("room_id") val roomId: String? = null,
    @SerialName("seat_id") val seatId: String? = null,
    @SerialName("team_id") val teamId: String? = null,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val status: String = "active",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("cancellation_reason") val cancellationReason: String? = null,
    @SerialName("cancelled_at") val cancelledAt: String? = null,
    @SerialName("payment_status") val paymentStatus: String = "paid",
    @SerialName("payment_confirmed_at") val paymentConfirmedAt: String? = null,
    @SerialName("payment_confirmed_by") val paymentConfirmedBy: String? = null,
    @SerialName("total_price_minor") val totalPriceMinor: Int? = null,
    val currency: String? = null,
    @SerialName("is_admin_block") val isAdminBlock: Boolean = false,
    @SerialName("admin_block_note") val adminBlockNote: String? = null
)

@Serializable
private data class CreateBookingBody(
    @SerialName("user_id") val userId: String,
    @SerialName("location_id") val locationId: String,
    @SerialName("room_id") val roomId: String?,
    @SerialName("seat_id") val seatId: String?,
    @SerialName("team_id") val teamId: String? = null,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val status: String = "active",
    @SerialName("payment_status") val paymentStatus: String = "pending",
    @SerialName("total_price_minor") val totalPriceMinor: Int? = null,
    val currency: String? = null
)

@Serializable
private data class CreateAdminBlockBody(
    @SerialName("user_id") val userId: String,
    @SerialName("location_id") val locationId: String,
    @SerialName("room_id") val roomId: String,
    @SerialName("seat_id") val seatId: String? = null,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val status: String = "active",
    @SerialName("is_admin_block") val isAdminBlock: Boolean = true,
    @SerialName("payment_status") val paymentStatus: String = "paid",
    @SerialName("admin_block_note") val adminBlockNote: String? = null
)

@Serializable
private data class RpcConfirmPaymentBody(
    @SerialName("p_booking_id") val pBookingId: String
)

@Serializable
private data class RpcRejectPaymentBody(
    @SerialName("p_booking_id") val pBookingId: String,
    @SerialName("p_reason") val pReason: String? = null
)

@Serializable
private data class CancelBookingBody(
    val status: String = "cancelled",
    @SerialName("cancellation_reason") val cancellationReason: String? = null,
    @SerialName("cancelled_at") val cancelledAt: String
)

object BookingsRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    /**
     * Все бронирования конкретного пользователя (по user_id), отсортированные по starts_at.
     */
    suspend fun getByUser(
        userId: String,
        accessToken: String
    ): Result<List<BookingRow>> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings" +
            "?user_id=eq.$userId" +
            "&is_admin_block=eq.false" +
            "&select=id,user_id,location_id,room_id,seat_id,team_id,starts_at,ends_at,status,created_at,cancellation_reason,cancelled_at,payment_status,payment_confirmed_at,payment_confirmed_by,total_price_minor,currency,is_admin_block,admin_block_note" +
            "&order=starts_at.asc"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) throw Exception("Ошибка загрузки бронирований: ${response.status}")
        json.decodeFromString<List<BookingRow>>(response.body())
    }

    /**
     * Брони по месту, пересекающиеся с полуинтервалом [start, end) — стык по времени не считается занятостью.
     * PostgREST: starts_at &lt; end AND ends_at &gt; start
     */
    suspend fun getOverlapping(
        seatId: String,
        start: Instant,
        end: Instant,
        accessToken: String
    ): Result<List<BookingRow>> = runCatching {
        val startEnc = URLEncoder.encode(start.toString(), StandardCharsets.UTF_8.toString())
        val endEnc = URLEncoder.encode(end.toString(), StandardCharsets.UTF_8.toString())
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings" +
            "?seat_id=eq.$seatId" +
            "&starts_at=lt.$endEnc" +
            "&ends_at=gt.$startEnc" +
            "&status=eq.active" +
            "&cancelled_at=is.null" +
            "&select=id,user_id,location_id,room_id,seat_id,team_id,starts_at,ends_at,status,created_at,is_admin_block"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) throw Exception("Ошибка загрузки бронирований: ${response.status}")
        json.decodeFromString<List<BookingRow>>(response.body())
    }

    /**
     * Брони, привязанные к команде (встречи), пересекающиеся с [rangeStart, rangeEnd).
     * Два параметра `starts_at=` в одном URL PostgREST не склеиваются в AND — используем пересечение интервалов.
     */
    suspend fun getByTeam(
        teamId: String,
        rangeStart: Instant,
        rangeEnd: Instant,
        accessToken: String
    ): Result<List<BookingRow>> = runCatching {
        val startEnc = URLEncoder.encode(rangeStart.toString(), StandardCharsets.UTF_8.toString())
        val endEnc = URLEncoder.encode(rangeEnd.toString(), StandardCharsets.UTF_8.toString())
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings" +
            "?team_id=eq.$teamId" +
            "&is_admin_block=eq.false" +
            "&starts_at=lt.$endEnc" +
            "&ends_at=gt.$startEnc" +
            "&select=id,user_id,location_id,room_id,seat_id,team_id,starts_at,ends_at,status,created_at,cancellation_reason,cancelled_at,payment_status,payment_confirmed_at,payment_confirmed_by,total_price_minor,currency,is_admin_block,admin_block_note" +
            "&order=starts_at.asc"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка загрузки броней команды: ${response.status}")
        }
        json.decodeFromString<List<BookingRow>>(response.body())
    }

    /**
     * Личные брони + брони команд, где пользователь в составе (RLS отсекает чужие team_id).
     */
    suspend fun getVisibleForUser(userId: String, accessToken: String): Result<List<BookingRow>> = runCatching {
        val own = getByUser(userId, accessToken).getOrThrow()
        val teams = TeamsRepository.getTeamsForUser(userId, accessToken).getOrElse { emptyList() }
        if (teams.isEmpty()) return@runCatching own
        val from = Instant.now().minus(7, ChronoUnit.DAYS)
        val to = Instant.now().plus(366, ChronoUnit.DAYS)
        val fromTeams = teams.flatMap { t ->
            getByTeam(t.id, from, to, accessToken).getOrElse { emptyList() }
        }
        (own + fromTeams)
            .distinctBy { it.id }
            .sortedBy { Instant.parse(it.startsAt) }
    }

    /**
     * Брони по комнате, пересекающиеся с полуинтервалом [start, end).
     */
    suspend fun getRoomOverlapping(
        roomId: String,
        start: Instant,
        end: Instant,
        accessToken: String
    ): Result<List<BookingRow>> = runCatching {
        val startEnc = URLEncoder.encode(start.toString(), StandardCharsets.UTF_8.toString())
        val endEnc = URLEncoder.encode(end.toString(), StandardCharsets.UTF_8.toString())
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings" +
            "?room_id=eq.$roomId" +
            "&starts_at=lt.$endEnc" +
            "&ends_at=gt.$startEnc" +
            "&status=eq.active" +
            "&cancelled_at=is.null" +
            "&select=id,user_id,location_id,room_id,seat_id,team_id,starts_at,ends_at,status,created_at,is_admin_block"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) throw Exception("Ошибка загрузки бронирований: ${response.status}")
        json.decodeFromString<List<BookingRow>>(response.body())
    }

    /** Закрытия комнаты (is_admin_block), начиная с [fromDay]. */
    suspend fun listAdminBlocksForRoom(
        roomId: String,
        fromDay: LocalDate,
        accessToken: String,
        zone: ZoneId = ZoneId.systemDefault(),
        limit: Int = 200
    ): Result<List<BookingRow>> = runCatching {
        val fromEnc = URLEncoder.encode(
            fromDay.atStartOfDay(zone).toInstant().toString(),
            StandardCharsets.UTF_8.toString()
        )
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings" +
            "?room_id=eq.$roomId" +
            "&is_admin_block=eq.true" +
            "&status=eq.active" +
            "&cancelled_at=is.null" +
            "&starts_at=gte.$fromEnc" +
            "&select=id,user_id,location_id,room_id,seat_id,starts_at,ends_at,status,is_admin_block,admin_block_note" +
            "&order=starts_at.asc" +
            "&limit=$limit"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка загрузки закрытий: ${response.status}")
        }
        json.decodeFromString<List<BookingRow>>(response.body())
    }

    /**
     * Ручное закрытие слота администратором: запись в bookings с is_admin_block = true.
     * [seatId] = null — вся комната на интервал; иначе — конкретное место.
     */
    suspend fun createAdminBlock(
        userId: String,
        locationId: String,
        roomId: String,
        seatId: String?,
        startsAt: Instant,
        endsAt: Instant,
        accessToken: String,
        note: String? = null
    ): Result<BookingRow> = runCatching {
        val body = CreateAdminBlockBody(
            userId = userId,
            locationId = locationId,
            roomId = roomId,
            seatId = seatId,
            startsAt = startsAt.toString(),
            endsAt = endsAt.toString(),
            adminBlockNote = note?.trim()?.takeIf { it.isNotBlank() }
        )
        val response = httpClient.post("${SupabaseClient.SUPABASE_URL}/rest/v1/bookings") {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=representation")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(body))
        }
        if (response.status.value !in 200..299) {
            val err = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка закрытия: ${response.status} $err")
        }
        json.decodeFromString<List<BookingRow>>(response.body()).first()
    }

    suspend fun deleteById(bookingId: String, accessToken: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings?id=eq.$bookingId"
        val response = httpClient.delete(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            val err = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка удаления: ${response.status} $err")
        }
    }

    suspend fun create(
        userId: String,
        locationId: String,
        roomId: String?,
        seatId: String?,
        startsAt: Instant,
        endsAt: Instant,
        accessToken: String,
        teamId: String? = null,
        totalPriceMinor: Int? = null,
        currency: String? = null
    ): Result<BookingRow> = runCatching {
        val body = CreateBookingBody(
            userId = userId,
            locationId = locationId,
            roomId = roomId,
            seatId = seatId,
            teamId = teamId,
            startsAt = startsAt.toString(),
            endsAt = endsAt.toString(),
            status = "active",
            totalPriceMinor = totalPriceMinor,
            currency = currency
        )
        val response = httpClient.post("${SupabaseClient.SUPABASE_URL}/rest/v1/bookings") {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=representation")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(body))
        }
        if (response.status.value !in 200..299) {
            val err = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка создания брони: ${response.status} $err")
        }
        json.decodeFromString<List<BookingRow>>(response.body()).first()
    }

    /**
     * Отмена брони: status = cancelled, фиксируется причина и время.
     * Нужны поля cancellation_reason, cancelled_at в таблице bookings.
     */
    suspend fun cancel(
        bookingId: String,
        reason: String?,
        accessToken: String
    ): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings?id=eq.$bookingId"
        val body = CancelBookingBody(
            cancellationReason = reason?.takeIf { it.isNotBlank() },
            cancelledAt = Instant.now().toString()
        )
        val response = httpClient.patch(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=minimal")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(body))
        }
        if (response.status.value !in 200..299) {
            val err = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка отмены брони: ${response.status} $err")
        }
    }

    /**
     * Брони со статусом оплаты «ожидает» по локациям владельца (для админ-панели).
     */
    suspend fun getPendingPaymentForOwner(
        locationIds: List<String>,
        accessToken: String
    ): Result<List<BookingRow>> = runCatching {
        val ids = locationIds.distinct().filter { it.isNotBlank() }
        if (ids.isEmpty()) return@runCatching emptyList()
        val inFilter = ids.joinToString(separator = ",", prefix = "in.(", postfix = ")")
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings" +
            "?location_id=$inFilter" +
            "&payment_status=eq.pending" +
            "&status=eq.active" +
            "&is_admin_block=eq.false" +
            "&select=id,user_id,location_id,room_id,seat_id,team_id,starts_at,ends_at,status,created_at,cancellation_reason,cancelled_at,payment_status,payment_confirmed_at,payment_confirmed_by,total_price_minor,currency,is_admin_block" +
            "&order=starts_at.asc"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка загрузки броней: ${response.status}")
        }
        json.decodeFromString<List<BookingRow>>(response.body())
    }

    /**
     * Оплаченные (paid) брони по локациям владельца за период (для админ-статистики).
     * Считаем по starts_at, чтобы не дублировать пересечения интервалов.
     */
    suspend fun getPaidForOwner(
        locationIds: List<String>,
        from: Instant,
        to: Instant,
        accessToken: String
    ): Result<List<BookingRow>> = runCatching {
        val ids = locationIds.distinct().filter { it.isNotBlank() }
        if (ids.isEmpty()) return@runCatching emptyList()
        val inFilter = ids.joinToString(separator = ",", prefix = "in.(", postfix = ")")
        val fromEnc = URLEncoder.encode(from.toString(), StandardCharsets.UTF_8.toString())
        val toEnc = URLEncoder.encode(to.toString(), StandardCharsets.UTF_8.toString())
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings" +
            "?location_id=$inFilter" +
            "&payment_status=eq.paid" +
            "&status=eq.active" +
            "&cancelled_at=is.null" +
            "&is_admin_block=eq.false" +
            "&starts_at=gte.$fromEnc" +
            "&starts_at=lt.$toEnc" +
            "&select=id,user_id,location_id,room_id,seat_id,team_id,starts_at,ends_at,status,created_at,payment_status,payment_confirmed_at,total_price_minor,currency,is_admin_block" +
            "&order=starts_at.asc"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка загрузки броней: ${response.status}")
        }
        json.decodeFromString<List<BookingRow>>(response.body())
    }

    suspend fun confirmPayment(bookingId: String, accessToken: String): Result<Unit> = runCatching {
        val response = httpClient.post("${SupabaseClient.SUPABASE_URL}/rest/v1/rpc/confirm_booking_payment") {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Content-Profile", "public")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RpcConfirmPaymentBody(pBookingId = bookingId)))
        }
        if (response.status.value !in 200..299) {
            val err = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Подтверждение оплаты: ${response.status} $err")
        }
    }

    suspend fun rejectPayment(
        bookingId: String,
        reason: String?,
        accessToken: String
    ): Result<Unit> = runCatching {
        val response = httpClient.post("${SupabaseClient.SUPABASE_URL}/rest/v1/rpc/reject_booking_payment") {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Content-Profile", "public")
            }
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    RpcRejectPaymentBody(
                        pBookingId = bookingId,
                        pReason = reason?.takeIf { it.isNotBlank() }
                    )
                )
            )
        }
        if (response.status.value !in 200..299) {
            val err = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Отклонение оплаты: ${response.status} $err")
        }
    }

    suspend fun deleteByRoomId(roomId: String, accessToken: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings?room_id=eq.$roomId"
        val response = httpClient.delete(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            val errBody = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка удаления броней комнаты: ${response.status} $errBody")
        }
    }

    suspend fun deleteByLocationId(locationId: String, accessToken: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/bookings?location_id=eq.$locationId"
        val response = httpClient.delete(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            val errBody = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка удаления броней локации: ${response.status} $errBody")
        }
    }
}
