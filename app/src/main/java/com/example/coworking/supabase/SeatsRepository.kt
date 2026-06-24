package com.example.coworking.supabase

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Таблица public.seats: id, location_id, room_id, label, plan_x, plan_y, type ('seat'|'door'), rotation (0..3).
 * Миграция: ALTER TABLE seats ADD COLUMN IF NOT EXISTS type text NOT NULL DEFAULT 'seat';
 *           ALTER TABLE seats ADD COLUMN IF NOT EXISTS rotation int NOT NULL DEFAULT 0;
 */
@Serializable
private data class SeatInsert(
    @SerialName("location_id") val locationId: String,
    @SerialName("room_id") val roomId: String?,
    val label: String,
    @SerialName("plan_x") val planX: Double?,
    @SerialName("plan_y") val planY: Double?,
    val type: String = "seat",
    val rotation: Int = 0
)

@Serializable
data class SeatRow(
    val id: String? = null,
    @SerialName("location_id") val locationId: String,
    @SerialName("room_id") val roomId: String? = null,
    val label: String = "",
    @SerialName("plan_x") val planX: Double? = null,
    @SerialName("plan_y") val planY: Double? = null,
    val type: String = "seat",
    val rotation: Int = 0
) {
    val x: Double get() = planX ?: 0.5
    val y: Double get() = planY ?: 0.5
    val isDoor: Boolean get() = type == "door"
}

/** Элемент для сохранения: координаты, поворот, тип (место/дверь). */
data class SeatSave(val x: Double, val y: Double, val rotation: Int, val isDoor: Boolean)

object SeatsRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    suspend fun getByRoomId(roomId: String, accessToken: String): Result<List<SeatRow>> =
        runCatching {
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/seats?room_id=eq.$roomId&select=id,location_id,room_id,label,plan_x,plan_y,type,rotation"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) throw Exception("Ошибка загрузки мест: ${response.status}")
            json.decodeFromString<List<SeatRow>>(response.body())
        }

    suspend fun getByIds(seatIds: List<String>, accessToken: String): Result<List<SeatRow>> =
        runCatching {
            val ids = seatIds.distinct().filter { it.isNotBlank() }
            if (ids.isEmpty()) return@runCatching emptyList()
            val inFilter = ids.joinToString(separator = ",", prefix = "in.(", postfix = ")")
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/seats?id=$inFilter&select=id,location_id,room_id,label,plan_x,plan_y,type,rotation"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) throw Exception("Ошибка загрузки мест: ${response.status}")
            json.decodeFromString<List<SeatRow>>(response.body())
        }

    suspend fun saveSeats(
        locationId: String,
        roomId: String,
        accessToken: String,
        seats: List<SeatSave>
    ): Result<Unit> = runCatching {
        deleteByRoomId(roomId, accessToken).getOrThrow()

        // Нумеруем только обычные места (не двери), label сохраняем как цифру: "1", "2", ...
        val seatOnlyIndices = seats.mapIndexedNotNull { index, s -> if (!s.isDoor) index else null }
        val seatNumberByIndex = seatOnlyIndices.withIndex().associate { it.value to (it.index + 1) }

        seats.forEachIndexed { index, s ->
            val label = if (s.isDoor) {
                "door_${index + 1}"
            } else {
                (seatNumberByIndex[index] ?: (index + 1)).toString()
            }
            val insert = SeatInsert(
                locationId = locationId,
                roomId = roomId,
                label = label,
                planX = s.x,
                planY = s.y,
                type = if (s.isDoor) "door" else "seat",
                rotation = s.rotation.coerceIn(0, 3)
            )
            val postResponse = httpClient.post("${SupabaseClient.SUPABASE_URL}/rest/v1/seats") {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                    append("Prefer", "return=minimal")
                }
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(insert))
            }
            if (postResponse.status.value !in 200..299) throw Exception("Ошибка сохранения: ${postResponse.status} ${postResponse.body<String>()}")
        }
    }

    suspend fun deleteByRoomId(roomId: String, accessToken: String): Result<Unit> = runCatching {
        val deleteUrl = "${SupabaseClient.SUPABASE_URL}/rest/v1/seats?room_id=eq.$roomId"
        val deleteResponse = httpClient.delete(deleteUrl) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (deleteResponse.status.value !in 200..299) {
            throw Exception("Ошибка удаления мест: ${deleteResponse.status} ${deleteResponse.body<String>()}")
        }
    }

    suspend fun deleteByLocationId(locationId: String, accessToken: String): Result<Unit> = runCatching {
        val deleteUrl = "${SupabaseClient.SUPABASE_URL}/rest/v1/seats?location_id=eq.$locationId"
        val deleteResponse = httpClient.delete(deleteUrl) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (deleteResponse.status.value !in 200..299) {
            throw Exception("Ошибка удаления мест локации: ${deleteResponse.status} ${deleteResponse.body<String>()}")
        }
    }
}
