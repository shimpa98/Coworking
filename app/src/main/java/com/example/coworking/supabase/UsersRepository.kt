package com.example.coworking.supabase

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.patch
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class UserProfileRow(
    val id: String,
    val email: String,
    @SerialName("full_name") val fullName: String? = null,
    val role: String = "client",
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
private data class UpdateUserProfileBody(
    @SerialName("full_name") val fullName: String
)

object UsersRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    suspend fun getById(
        userId: String,
        accessToken: String
    ): Result<UserProfileRow?> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/users?id=eq.$userId&select=id,email,full_name,role,created_at"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка загрузки профиля: ${response.status}")
        }
        val list = json.decodeFromString<List<UserProfileRow>>(response.body())
        list.firstOrNull()
    }

    suspend fun getByIds(
        userIds: List<String>,
        accessToken: String
    ): Result<List<UserProfileRow>> = runCatching {
        val ids = userIds.distinct().filter { it.isNotBlank() }
        if (ids.isEmpty()) return@runCatching emptyList()

        val inFilter = ids.joinToString(separator = ",", prefix = "in.(", postfix = ")")
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/users?id=$inFilter&select=id,email,full_name,role,created_at"
        val response = httpClient.get(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (response.status.value !in 200..299) {
            throw Exception("Ошибка загрузки пользователей: ${response.status}")
        }
        json.decodeFromString<List<UserProfileRow>>(response.body())
    }

    suspend fun updateFullName(
        userId: String,
        fullName: String,
        accessToken: String
    ): Result<Unit> = runCatching {
        val safe = fullName.trim()
        if (safe.isBlank()) throw Exception("Имя не может быть пустым")

        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/users?id=eq.$userId"
        val response = httpClient.patch(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=minimal")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateUserProfileBody(fullName = safe)))
        }
        if (response.status.value !in 200..299) {
            val err = runCatching { response.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка сохранения профиля: ${response.status} $err")
        }
    }
}

