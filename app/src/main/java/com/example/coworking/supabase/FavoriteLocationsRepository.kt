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

@Serializable
private data class FavoriteRow(@SerialName("location_id") val locationId: String)

@Serializable
private data class FavoriteInsert(
    @SerialName("user_id") val userId: String,
    @SerialName("location_id") val locationId: String
)

object FavoriteLocationsRepository {

    private val json = Json { ignoreUnknownKeys = true }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    suspend fun listLocationIds(userId: String, accessToken: String): Result<Set<String>> = runCatching {
        val url =
            "${SupabaseClient.SUPABASE_URL}/rest/v1/location_favorites?user_id=eq.$userId&select=location_id"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка избранного: ${response.status}")
        }
        json.decodeFromString<List<FavoriteRow>>(response.body()).map { it.locationId }.toSet()
    }

    suspend fun add(userId: String, locationId: String, accessToken: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/location_favorites"
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=minimal")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(FavoriteInsert(userId, locationId)))
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка добавления в избранное: ${response.status}")
        }
    }

    suspend fun remove(userId: String, locationId: String, accessToken: String): Result<Unit> = runCatching {
        val url =
            "${SupabaseClient.SUPABASE_URL}/rest/v1/location_favorites?user_id=eq.$userId&location_id=eq.$locationId"
        val response = httpClient.delete(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка удаления из избранного: ${response.status}")
        }
    }
}
