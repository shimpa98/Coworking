package com.example.coworking.supabase

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.delete
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement

/**
 * Комната в локации. shape — полигон [[x,y], ...] в метрах (см. [com.example.coworking.ui.RoomPlanSpace]).
 * Места — в таблице seats (plan_x/plan_y в метрах).
 */
@Serializable
data class RoomRow(
    val id: String,
    @SerialName("location_id") val locationId: String,
    val name: String,
    @SerialName("room_type") val roomType: String = "meeting_room",
    val capacity: Int = 1,
    val shape: List<List<Double>>? = null,
    @SerialName("length_m") val lengthM: Double = 10.0,
    @SerialName("width_m") val widthM: Double = 10.0,
    @SerialName("seat_width_m") val seatWidthM: Double = 0.5,
    @SerialName("seat_depth_m") val seatDepthM: Double = 0.5,
    @SerialName("door_width_m") val doorWidthM: Double = 0.9,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("price_hour_minor") val priceHourMinor: Int? = null,
    val currency: String? = null
)

@Serializable
private data class CreateRoomBody(
    @SerialName("location_id") val locationId: String,
    val name: String,
    @SerialName("room_type") val roomType: String,
    val capacity: Int,
    val shape: List<List<Double>>,
    @SerialName("length_m") val lengthM: Double = 10.0,
    @SerialName("width_m") val widthM: Double = 10.0,
    @SerialName("seat_width_m") val seatWidthM: Double = 0.5,
    @SerialName("seat_depth_m") val seatDepthM: Double = 0.5,
    @SerialName("door_width_m") val doorWidthM: Double = 0.9,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("price_hour_minor") val priceHourMinor: Int? = null,
    val currency: String? = null
)

object RoomsRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    suspend fun getRoomsByLocation(locationId: String, accessToken: String): Result<List<RoomRow>> =
        runCatching {
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rooms?location_id=eq.$locationId&select=*"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) throw Exception("Ошибка загрузки комнат: ${response.status}")
            json.decodeFromString<List<RoomRow>>(response.body())
        }

    suspend fun getByIds(roomIds: List<String>, accessToken: String): Result<List<RoomRow>> =
        runCatching {
            val ids = roomIds.distinct().filter { it.isNotBlank() }
            if (ids.isEmpty()) return@runCatching emptyList()
            val inFilter = ids.joinToString(separator = ",", prefix = "in.(", postfix = ")")
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rooms?id=$inFilter&select=*"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) throw Exception("Ошибка загрузки комнат: ${response.status}")
            json.decodeFromString<List<RoomRow>>(response.body())
        }

    /** Все комнаты для списка локаций (макс. вместимость по комнатам). */
    suspend fun getRoomsForLocations(locationIds: List<String>, accessToken: String): Result<List<RoomRow>> =
        runCatching {
            val ids = locationIds.distinct().filter { it.isNotBlank() }
            if (ids.isEmpty()) return@runCatching emptyList()
            val inFilter = ids.joinToString(separator = ",", prefix = "in.(", postfix = ")")
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rooms?location_id=$inFilter&select=*"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) throw Exception("Ошибка загрузки комнат: ${response.status}")
            json.decodeFromString<List<RoomRow>>(response.body())
        }

    suspend fun createRoom(
        locationId: String,
        accessToken: String,
        name: String,
        roomType: String,
        capacity: Int,
        shape: List<List<Double>>,
        lengthM: Double = 10.0,
        widthM: Double = 10.0,
        seatWidthM: Double = 0.5,
        seatDepthM: Double = 0.5,
        doorWidthM: Double = 0.9,
        photoUrl: String? = null,
        priceHourMinor: Int? = null,
        currency: String? = null
    ): Result<RoomRow> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rooms"
        val L = lengthM.coerceIn(1.0, 200.0)
        val W = widthM.coerceIn(1.0, 200.0)
        val defaultShape = listOf(
            listOf(0.0, 0.0),
            listOf(L, 0.0),
            listOf(L, W),
            listOf(0.0, W)
        )
        val body = CreateRoomBody(
            locationId = locationId,
            name = name,
            roomType = roomType,
            capacity = capacity,
            shape = shape.ifEmpty { defaultShape },
            lengthM = L,
            widthM = W,
            seatWidthM = seatWidthM.coerceIn(0.2, 5.0),
            seatDepthM = seatDepthM.coerceIn(0.2, 5.0),
            doorWidthM = doorWidthM.coerceIn(0.15, 6.0),
            photoUrl = photoUrl?.trim()?.takeIf { it.isNotBlank() },
            priceHourMinor = priceHourMinor,
            currency = currency
        )
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=representation")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(body))
        }
        if (response.status.value !in 200..299) throw Exception("Ошибка создания комнаты: ${response.status}")
        json.decodeFromString<List<RoomRow>>(response.body()).first()
    }

    suspend fun updateRoom(
        roomId: String,
        accessToken: String,
        name: String,
        roomType: String,
        capacity: Int,
        shape: List<List<Double>>,
        lengthM: Double,
        widthM: Double,
        seatWidthM: Double,
        seatDepthM: Double,
        doorWidthM: Double,
        photoUrl: String? = null,
        priceHourMinor: Int? = null,
        currency: String? = null
    ): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rooms?id=eq.$roomId"
        val trimmedPhoto = photoUrl?.trim()?.takeIf { it.isNotBlank() }
        val L = lengthM.coerceIn(1.0, 200.0)
        val W = widthM.coerceIn(1.0, 200.0)
        val payload = buildJsonObject {
            put("name", JsonPrimitive(name))
            put("room_type", JsonPrimitive(roomType))
            put("capacity", JsonPrimitive(capacity))
            put("shape", json.encodeToJsonElement(shape))
            put("length_m", JsonPrimitive(L))
            put("width_m", JsonPrimitive(W))
            put("seat_width_m", JsonPrimitive(seatWidthM.coerceIn(0.2, 5.0)))
            put("seat_depth_m", JsonPrimitive(seatDepthM.coerceIn(0.2, 5.0)))
            put("door_width_m", JsonPrimitive(doorWidthM.coerceIn(0.15, 6.0)))
            put("photo_url", trimmedPhoto?.let { JsonPrimitive(it) } ?: JsonNull)
            priceHourMinor?.let { put("price_hour_minor", JsonPrimitive(it)) }
            currency?.let { put("currency", JsonPrimitive(it)) }
        }
        val response = httpClient.patch(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept", "application/json")
                append("Accept-Profile", "public")
                append("Prefer", "return=minimal")
            }
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        if (response.status.value !in 200..299) {
            val errBody = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка обновления комнаты: ${response.status} $errBody")
        }
    }

    suspend fun deleteRoom(roomId: String, accessToken: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rooms?id=eq.$roomId"
        val response = httpClient.delete(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            val errBody = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка удаления комнаты: ${response.status} $errBody")
        }
    }

    suspend fun deleteByLocationId(locationId: String, accessToken: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/rooms?location_id=eq.$locationId"
        val response = httpClient.delete(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            val errBody = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка удаления комнат локации: ${response.status} $errBody")
        }
    }
}
