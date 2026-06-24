package com.example.coworking.supabase

import io.ktor.client.HttpClient
import io.ktor.client.call.body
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
import java.time.Instant

@Serializable
private data class RecentRow(
    @SerialName("location_id") val locationId: String,
    @SerialName("last_visited_at") val lastVisitedAt: String
)

@Serializable
private data class RecentUpsert(
    @SerialName("user_id") val userId: String,
    @SerialName("location_id") val locationId: String,
    @SerialName("last_visited_at") val lastVisitedAt: String
)

object LocationRecentRepository {

    private val json = Json { ignoreUnknownKeys = true }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    /** Обновить «недавно открыто». */
    suspend fun touch(userId: String, locationId: String, accessToken: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/location_recent"
        val body = RecentUpsert(
            userId = userId,
            locationId = locationId,
            lastVisitedAt = Instant.now().toString()
        )
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "resolution=merge-duplicates")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(body))
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка сохранения недавних: ${response.status}")
        }
    }

    suspend fun listRecentLocationIds(userId: String, accessToken: String, limit: Int = 4): Result<List<String>> =
        runCatching {
            val url =
                "${SupabaseClient.SUPABASE_URL}/rest/v1/location_recent?user_id=eq.$userId" +
                    "&select=location_id,last_visited_at&order=last_visited_at.desc&limit=$limit"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) {
                throw Exception("Ошибка загрузки недавних: ${response.status}")
            }
            json.decodeFromString<List<RecentRow>>(response.body()).map { it.locationId }
        }
}
