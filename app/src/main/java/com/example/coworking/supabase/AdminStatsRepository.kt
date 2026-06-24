package com.example.coworking.supabase

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

/**
 * RPC Supabase для панели владельца (см. schema_admin_rls_triggers.sql).
 */
@Serializable
data class AdminRoomLoadStatRow(
    @SerialName("stat_date") val statDate: String,
    @SerialName("room_id") val roomId: String,
    @SerialName("room_name") val roomName: String,
    @SerialName("location_id") val locationId: String,
    @SerialName("location_name") val locationName: String,
    @SerialName("booking_count") val bookingCount: Long = 0,
    @SerialName("total_hours") val totalHours: Double = 0.0
)

@Serializable
data class AdminTopLocationRow(
    @SerialName("location_id") val locationId: String,
    @SerialName("location_name") val locationName: String,
    @SerialName("booking_count") val bookingCount: Long = 0
)

@Serializable
private data class RpcDateRange(
    @SerialName("p_from") val pFrom: String,
    @SerialName("p_to") val pTo: String
)

@Serializable
private data class RpcTopLimit(
    @SerialName("p_limit") val pLimit: Int
)

object AdminStatsRepository {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    suspend fun roomLoadByDay(
        from: LocalDate,
        to: LocalDate,
        accessToken: String
    ): Result<List<AdminRoomLoadStatRow>> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rpc/admin_stats_room_load"
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RpcDateRange(pFrom = from.toString(), pTo = to.toString())))
        }
        if (response.status.value !in 200..299) {
            throw Exception("Статистика загрузки: ${response.status}")
        }
        json.decodeFromString<List<AdminRoomLoadStatRow>>(response.body())
    }

    suspend fun topLocations(
        limit: Int = 10,
        accessToken: String
    ): Result<List<AdminTopLocationRow>> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rpc/admin_stats_top_locations"
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RpcTopLimit(pLimit = limit.coerceIn(1, 100))))
        }
        if (response.status.value !in 200..299) {
            throw Exception("Топ локаций: ${response.status}")
        }
        json.decodeFromString<List<AdminTopLocationRow>>(response.body())
    }
}
