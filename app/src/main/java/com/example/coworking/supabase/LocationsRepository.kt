package com.example.coworking.supabase

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Локация из таблицы public.locations (поля как в БД).
 */
@Serializable
data class LocationRow(
    val id: String,
    val name: String,
    val city: String,
    val address: String,
    @SerialName("short_description") val shortDescription: String,
    @SerialName("full_description") val fullDescription: String? = null,
    @SerialName("owner_id") val ownerId: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("is_published") val isPublished: Boolean = true,
    @SerialName("price_hour_minor") val priceHourMinor: Int? = null,
    val currency: String? = "UAH",
    @SerialName("tariff_name") val tariffName: String? = null,
    @SerialName("slot_duration_minutes") val slotDurationMinutes: Int = 120,
    @SerialName("work_time_start") val workTimeStart: String? = null,
    @SerialName("work_time_end") val workTimeEnd: String? = null,
    @SerialName("work_days_mask") val workDaysMask: Int = LocationWorkDays.ALL_DAYS_MASK
) {
    /** Строка для карточки клиента; null — не показывать блок цены. */
    fun priceDisplayLine(): String? {
        val t = tariffName?.trim()?.takeIf { it.isNotBlank() }
        val minor = priceHourMinor
        if (minor == null) return t
        val cur = (currency ?: "UAH").trim().ifBlank { "UAH" }
        val amount = minor / 100.0
        val base = "%.2f %s / ч".format(amount, cur)
        return if (t != null) "$base · $t" else base
    }
}

@Serializable
private data class CreateLocationBody(
    val name: String,
    val city: String,
    val address: String,
    @SerialName("short_description") val shortDescription: String,
    @SerialName("full_description") val fullDescription: String,
    @SerialName("owner_id") val ownerId: String,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("is_published") val isPublished: Boolean = true,
    @SerialName("price_hour_minor") val priceHourMinor: Int? = null,
    val currency: String? = "UAH",
    @SerialName("tariff_name") val tariffName: String? = null,
    @SerialName("slot_duration_minutes") val slotDurationMinutes: Int = 120,
    @SerialName("work_time_start") val workTimeStart: String = "08:00:00",
    @SerialName("work_time_end") val workTimeEnd: String = "22:00:00",
    @SerialName("work_days_mask") val workDaysMask: Int = LocationWorkDays.ALL_DAYS_MASK
)

@Serializable
private data class UpdateLocationBody(
    val name: String,
    val city: String,
    val address: String,
    @SerialName("short_description") val shortDescription: String,
    @SerialName("full_description") val fullDescription: String,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("is_published") val isPublished: Boolean,
    @SerialName("price_hour_minor") val priceHourMinor: Int? = null,
    val currency: String? = "UAH",
    @SerialName("tariff_name") val tariffName: String? = null,
    @SerialName("slot_duration_minutes") val slotDurationMinutes: Int,
    @SerialName("work_time_start") val workTimeStart: String,
    @SerialName("work_time_end") val workTimeEnd: String,
    @SerialName("work_days_mask") val workDaysMask: Int
)

object LocationsRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    /**
     * Загружает все локации (для клиента). Требует RLS, разрешающий SELECT для аутентифицированных.
     * @deprecated Используйте [getPublishedLocations] для каталога.
     */
    suspend fun getLocations(accessToken: String): Result<List<LocationRow>> =
        runCatching {
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/locations?select=*"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) throw Exception("Ошибка загрузки локаций: ${response.status}")
            json.decodeFromString<List<LocationRow>>(response.body())
        }

    /**
     * Каталог: только опубликованные локации (черновики скрыты).
     */
    suspend fun getPublishedLocations(accessToken: String): Result<List<LocationRow>> =
        runCatching {
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/locations?is_published=eq.true&select=*"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) {
                throw Exception("Ошибка загрузки локаций: ${response.status}")
            }
            json.decodeFromString<List<LocationRow>>(response.body())
        }

    suspend fun getByIds(
        locationIds: List<String>,
        accessToken: String
    ): Result<List<LocationRow>> = runCatching {
        val ids = locationIds.distinct().filter { it.isNotBlank() }
        if (ids.isEmpty()) return@runCatching emptyList()

        val inFilter = ids.joinToString(separator = ",", prefix = "in.(", postfix = ")")
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/locations?id=$inFilter&select=*"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка загрузки локаций: ${response.status}")
        }
        json.decodeFromString<List<LocationRow>>(response.body())
    }

    /**
     * Загружает локации текущего владельца (owner_id = ownerId).
     * accessToken — токен сессии пользователя (для RLS).
     */
    suspend fun getLocationsByOwner(ownerId: String, accessToken: String): Result<List<LocationRow>> =
        runCatching {
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/locations?owner_id=eq.$ownerId&select=*"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) {
                throw Exception("Ошибка загрузки: ${response.status}")
            }
            json.decodeFromString<List<LocationRow>>(response.body())
        }

    /**
     * Создаёт новую локацию с указанным владельцем.
     */
    suspend fun createLocation(
        ownerId: String,
        accessToken: String,
        name: String,
        city: String,
        address: String,
        shortDescription: String,
        fullDescription: String,
        photoUrl: String? = null,
        isPublished: Boolean = false,
        priceHourMinor: Int? = null,
        currency: String = "UAH",
        tariffName: String? = null,
        slotDurationMinutes: Int = 120,
        workTimeStart: String = "08:00:00",
        workTimeEnd: String = "22:00:00",
        workDaysMask: Int = LocationWorkDays.ALL_DAYS_MASK
    ): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/locations"
        val body = CreateLocationBody(
            name = name,
            city = city,
            address = address,
            shortDescription = shortDescription,
            fullDescription = fullDescription,
            ownerId = ownerId,
            photoUrl = photoUrl?.takeIf { it.isNotBlank() },
            isPublished = isPublished,
            priceHourMinor = priceHourMinor,
            currency = currency.ifBlank { "UAH" },
            tariffName = tariffName?.takeIf { it.isNotBlank() },
            slotDurationMinutes = slotDurationMinutes.coerceIn(15, 480),
            workTimeStart = workTimeStart.trim().ifBlank { "08:00:00" },
            workTimeEnd = workTimeEnd.trim().ifBlank { "22:00:00" },
            workDaysMask = workDaysMask.coerceIn(0, 127).let { if (it == 0) LocationWorkDays.ALL_DAYS_MASK else it }
        )
        val response = httpClient.post(url) {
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
            throw Exception("Ошибка создания: ${response.status}")
        }
    }

    /**
     * Обновляет локацию по id (только свои по RLS).
     */
    suspend fun updateLocation(
        locationId: String,
        accessToken: String,
        name: String,
        city: String,
        address: String,
        shortDescription: String,
        fullDescription: String,
        photoUrl: String? = null,
        isPublished: Boolean = true,
        priceHourMinor: Int? = null,
        currency: String = "UAH",
        tariffName: String? = null,
        slotDurationMinutes: Int = 120,
        workTimeStart: String = "08:00:00",
        workTimeEnd: String = "22:00:00",
        workDaysMask: Int = LocationWorkDays.ALL_DAYS_MASK
    ): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/locations?id=eq.$locationId"
        val body = UpdateLocationBody(
            name = name,
            city = city,
            address = address,
            shortDescription = shortDescription,
            fullDescription = fullDescription,
            photoUrl = photoUrl?.takeIf { it.isNotBlank() },
            isPublished = isPublished,
            priceHourMinor = priceHourMinor,
            currency = currency.ifBlank { "UAH" },
            tariffName = tariffName?.takeIf { it.isNotBlank() },
            slotDurationMinutes = slotDurationMinutes.coerceIn(15, 480),
            workTimeStart = workTimeStart.trim().ifBlank { "08:00:00" },
            workTimeEnd = workTimeEnd.trim().ifBlank { "22:00:00" },
            workDaysMask = workDaysMask.coerceIn(0, 127).let { if (it == 0) LocationWorkDays.ALL_DAYS_MASK else it }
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
            throw Exception("Ошибка обновления: ${response.status}")
        }
    }

    suspend fun deleteLocation(locationId: String, accessToken: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/locations?id=eq.$locationId"
        val response = httpClient.delete(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            val errBody = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка удаления локации: ${response.status} $errBody")
        }
    }
}
