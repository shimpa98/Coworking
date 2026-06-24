package com.example.coworking.supabase

import android.content.Intent
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.handleDeeplinks
import io.github.jan.supabase.gotrue.providers.builtin.Email
import io.github.jan.supabase.gotrue.user.UserSession
import io.github.jan.supabase.postgrest.postgrest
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.util.Base64
import kotlinx.coroutines.delay

/**
 * Auth: signInWith(Email) / signUpWith(Email).
 * Google — через REST (id_token).
 */
object AuthHelper {

    private val json = Json { ignoreUnknownKeys = true }

    private fun escapeJson(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("\t", "\\t")

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    @Serializable
    private data class TokenUser(
        val id: String,
        val email: String? = null
    )

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String? = null,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long = 0L,
        @SerialName("token_type") val tokenType: String = "bearer",
        val user: TokenUser? = null
    )

    @Serializable
    private data class UserRow(
        val id: String,
        val email: String,
        @SerialName("full_name") val fullName: String? = null,
        val role: String = "client"
    )

    /** Допустимые роли для входа в приложение. */
    private val allowedRoles = setOf("client", "location_admin")

    @Serializable
    private data class UserRoleResponse(val role: String? = null)

    private suspend fun ensureUserRowExists(fallbackEmail: String?) {
        runCatching {
            val user = SupabaseClient.client.auth.currentUserOrNull() ?: return@runCatching
            val email = user.email ?: fallbackEmail ?: return@runCatching
            insertUserIfNeeded(user.id, email)
        }
    }

    private suspend fun insertUserIfNeeded(id: String, email: String?, role: String = "client") {
        if (email.isNullOrBlank()) return
        val accessToken = SupabaseClient.client.auth.currentSessionOrNull()?.accessToken
            ?: return

        val url =
            "${SupabaseClient.SUPABASE_URL}/rest/v1/users?on_conflict=id"
        val jsonBody = """{"id":"${escapeJson(id)}","email":"${escapeJson(email.trim())}","role":"${escapeJson(role)}"}"""
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Content-Profile", "public")
                append("Prefer", "resolution=merge-duplicates,return=minimal")
                contentType(ContentType.Application.Json)
            }
            setBody(jsonBody)
        }
        if (response.status.value !in 200..299) {
            val body = response.body<String>()
            throw Exception(
                body.ifBlank { "Не удалось создать профиль пользователя: ${response.status}" }
            )
        }
    }

    /** Загружает роль пользователя из public.users. Возвращает null при ошибке или отсутствии записи. */
    private suspend fun fetchUserRole(userId: String, accessToken: String): String? {
        return runCatching {
            val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/users?id=eq.$userId&select=role"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) return@runCatching null
            val body = response.body<String>()
            val list = json.decodeFromString<List<UserRoleResponse>>(body)
            list.firstOrNull()?.role
        }.getOrNull()
    }

    /**
     * Загружает сессию из памяти устройства и обновляет access_token по refresh_token.
     * Нужно вызывать при старте и после долгого простоя, иначе пользователя «выбрасывает» на экран входа.
     */
    suspend fun restoreSession(): Boolean {
        val auth = SupabaseClient.client.auth
        var waitMs = 60L
        repeat(12) {
            val session = auth.currentSessionOrNull()
            if (session != null) {
                return refreshStoredSession(session)
            }
            delay(waitMs)
            waitMs = (waitMs + 70).coerceAtMost(450)
        }
        return false
    }

    private suspend fun refreshStoredSession(session: UserSession): Boolean {
        val auth = SupabaseClient.client.auth
        val sdkOk = runCatching { auth.refreshCurrentSession() }
            .isSuccess && auth.currentSessionOrNull() != null
        if (sdkOk) return true

        val refreshToken = session.refreshToken?.takeIf { it.isNotBlank() } ?: return false
        val restOk = runCatching { refreshSessionViaRest(refreshToken) }.isSuccess
        if (restOk && auth.currentSessionOrNull() != null) return true

        val current = auth.currentSessionOrNull()
        return current != null && !isAccessTokenExpired(current.accessToken)
    }

    private fun isAccessTokenExpired(accessToken: String, skewSeconds: Long = 30): Boolean {
        return runCatching {
            val parts = accessToken.split(".")
            if (parts.size < 2) return true
            val payloadJson = String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
            val exp = json.parseToJsonElement(payloadJson).jsonObject["exp"]?.let {
                (it as? JsonPrimitive)?.content?.toLongOrNull()
            } ?: return true
            exp <= (System.currentTimeMillis() / 1000) + skewSeconds
        }.getOrDefault(true)
    }

    private suspend fun refreshSessionViaRest(refreshToken: String) {
        val url = "${SupabaseClient.SUPABASE_URL}/auth/v1/token?grant_type=refresh_token"
        val jsonBody = """{"refresh_token":"${escapeJson(refreshToken)}"}"""
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer ${SupabaseClient.SUPABASE_ANON_KEY}")
                contentType(ContentType.Application.Json)
            }
            setBody(jsonBody)
        }
        if (response.status.value !in 200..299) {
            val body = response.body<String>()
            throw Exception(body.ifBlank { "Ошибка обновления сессии: ${response.status}" })
        }
        val token = json.decodeFromString<TokenResponse>(response.body())
        val at = token.accessToken ?: throw Exception("Сервис не вернул access_token")
        val session = UserSession(
            accessToken = at,
            refreshToken = token.refreshToken?.takeIf { it.isNotBlank() } ?: refreshToken,
            expiresIn = token.expiresIn,
            tokenType = token.tokenType,
            user = null
        )
        SupabaseClient.client.auth.importSession(session)
    }

    /** Текущая роль пользователя из таблицы users (null, если нет или недопустима). */
    suspend fun getCurrentUserRole(): String? {
        val user = SupabaseClient.client.auth.currentUserOrNull() ?: return null
        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return null
        val role = fetchUserRole(user.id, session.accessToken)
        return role?.takeIf { it in allowedRoles }
    }

    /** Вход по email/паролю. После входа проверяется роль в таблице users. */
    suspend fun signIn(email: String, password: String): Result<Unit> {
        val clientResult = runCatching {
            SupabaseClient.client.auth.signInWith(Email) {
                this.email = email
                this.password = password
            }
        }
        if (clientResult.isFailure) {
            val e = clientResult.exceptionOrNull()!!
            return Result.failure(Exception(AuthErrorMapper.fromThrowable(e, isLogin = true)))
        }
        val user = SupabaseClient.client.auth.currentUserOrNull()
            ?: return Result.failure(Exception("Сессия не найдена"))
        val session = SupabaseClient.client.auth.currentSessionOrNull()
            ?: return Result.failure(Exception("Сессия не найдена"))
        runCatching {
            insertUserIfNeeded(user.id, user.email ?: email, "client")
        }.onFailure { e ->
            return Result.failure(
                Exception(
                    AuthErrorMapper.fromThrowable(e, isLogin = true) +
                        " Запустите supabase/schema_auth_users_sync.sql в Supabase."
                )
            )
        }
        val role = fetchUserRole(user.id, session.accessToken)
        if (role == null || role !in allowedRoles) {
            SupabaseClient.client.auth.clearSession()
            return Result.failure(Exception("Недопустимая роль пользователя. Обратитесь к администратору."))
        }
        return Result.success(Unit)
    }

    /** Обработка ссылки из письма (сброс пароля / подтверждение). Возвращает true для recovery. */
    suspend fun handleAuthDeeplink(intent: Intent?): Boolean {
        val uri = intent?.data ?: return false
        val haystack = uri.toString()
        val isRecovery = haystack.contains("type=recovery", ignoreCase = true)
        runCatching {
            SupabaseClient.client.handleDeeplinks(intent)
        }.getOrElse { throw it }
        return isRecovery
    }

    suspend fun updatePassword(newPassword: String): Result<Unit> {
        if (newPassword.length < 6) {
            return Result.failure(Exception("Пароль не короче 6 символов"))
        }
        val clientResult = runCatching {
            SupabaseClient.client.auth.modifyUser {
                password = newPassword
            }
        }
        return if (clientResult.isSuccess) {
            Result.success(Unit)
        } else {
            Result.failure(
                Exception(
                    AuthErrorMapper.fromThrowable(clientResult.exceptionOrNull(), isLogin = true)
                )
            )
        }
    }

    /** Письмо со ссылкой для сброса пароля (экран входа). */
    suspend fun resetPassword(email: String): Result<Unit> {
        val emailValue = email.trim()
        if (!AuthErrorMapper.isValidEmail(emailValue)) {
            return Result.failure(Exception(AuthErrorMapper.INVALID_EMAIL_MESSAGE))
        }
        val redirect = SupabaseClient.AUTH_REDIRECT_URL
        val clientResult = runCatching {
            SupabaseClient.client.auth.resetPasswordForEmail(emailValue, redirectUrl = redirect)
        }
        if (clientResult.isSuccess) return Result.success(Unit)

        return runCatching {
            resetPasswordViaRest(emailValue, redirect)
        }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { e ->
                Result.failure(
                    Exception(AuthErrorMapper.fromThrowable(e, isLogin = true))
                )
            }
        )
    }

    private suspend fun resetPasswordViaRest(email: String, redirectUrl: String) {
        val url = "${SupabaseClient.SUPABASE_URL}/auth/v1/recover"
        val jsonBody = """{"email":"${escapeJson(email)}","redirect_to":"${escapeJson(redirectUrl)}"}"""
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer ${SupabaseClient.SUPABASE_ANON_KEY}")
                contentType(ContentType.Application.Json)
            }
            setBody(jsonBody)
        }
        if (response.status.value !in 200..299) {
            val body = response.body<String>()
            val raw = body.ifBlank { "Ошибка восстановления пароля: ${response.status}" }
            throw Exception(AuthErrorMapper.fromRaw(raw, isLogin = true))
        }
    }

    /** Регистрация. Все новые пользователи — client; админов назначают вручную в БД. */
    suspend fun signUp(email: String, password: String): Result<Unit> {
        val clientResult = runCatching {
            SupabaseClient.client.auth.signUpWith(Email) {
                this.email = email
                this.password = password
            }
        }
        if (clientResult.isFailure) {
            val e = clientResult.exceptionOrNull()!!
            return Result.failure(Exception(AuthErrorMapper.fromThrowable(e, isLogin = false)))
        }

        // При «Confirm email» JWT часто нет — строку создаёт триггер handle_new_user в БД.
        runCatching {
            val auth = SupabaseClient.client.auth
            val user = auth.currentUserOrNull()
            val session = auth.currentSessionOrNull()
            val userId = user?.id
                ?: session?.user?.id
                ?: session?.accessToken?.let { extractUserIdFromAccessToken(it) }
            if (userId != null && auth.currentSessionOrNull()?.accessToken != null) {
                insertUserIfNeeded(userId, user?.email ?: email, "client")
            }
        }

        return Result.success(Unit)
    }

    private suspend fun signInViaRest(email: String, password: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/auth/v1/token?grant_type=password"
        val jsonBody = """{"email":"${escapeJson(email)}","password":"${escapeJson(password)}"}"""
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer ${SupabaseClient.SUPABASE_ANON_KEY}")
                contentType(ContentType.Application.Json)
            }
            setBody(jsonBody)
        }
        if (response.status.value !in 200..299) {
            val body = response.body<String>()
            val raw = body.ifBlank { "Ошибка входа: ${response.status}" }
            throw Exception(AuthErrorMapper.fromRaw(raw, isLogin = true))
        }
        val token = json.decodeFromString<TokenResponse>(response.body())
        val at = token.accessToken ?: throw Exception("Сервис вернул неполный ответ. Попробуйте позже.")
        val session = UserSession(
            accessToken = at,
            refreshToken = token.refreshToken ?: "",
            expiresIn = token.expiresIn,
            tokenType = token.tokenType,
            user = null
        )
        SupabaseClient.client.auth.importSession(session)
        token.user?.let { insertUserIfNeeded(it.id, it.email) } ?: ensureUserRowExists(null)
    }

    private suspend fun signUpViaRest(email: String, password: String): Result<Unit> = runCatching {
        val url = "${SupabaseClient.SUPABASE_URL}/auth/v1/signup"
        val response = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer ${SupabaseClient.SUPABASE_ANON_KEY}")
                contentType(ContentType.Application.Json)
            }
            setBody("""{"email":"${escapeJson(email)}","password":"${escapeJson(password)}"}""")
        }
        if (response.status.value !in 200..299) {
            val body = response.body<String>()
            val raw = body.ifBlank { "Ошибка регистрации: ${response.status}" }
            throw Exception(AuthErrorMapper.fromRaw(raw, isLogin = false))
        }
        val bodyStr = response.body<String>()
        val token = json.decodeFromString<TokenResponse>(bodyStr)
        if (!token.accessToken.isNullOrBlank()) {
            val session = UserSession(
                accessToken = token.accessToken!!,
                refreshToken = token.refreshToken ?: "",
                expiresIn = token.expiresIn,
                tokenType = token.tokenType,
                user = null
            )
            SupabaseClient.client.auth.importSession(session)
        }
    }

    suspend fun signInWithGoogle(idToken: String): Result<Unit> {
        val r = runCatching {
            val url = "${SupabaseClient.SUPABASE_URL}/auth/v1/token?grant_type=id_token"
            val jsonBody = """{"provider":"google","id_token":"${escapeJson(idToken)}"}"""
            val response = httpClient.post(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer ${SupabaseClient.SUPABASE_ANON_KEY}")
                    contentType(ContentType.Application.Json)
                }
                setBody(jsonBody)
            }
            if (response.status.value !in 200..299) {
                val body = response.body<String>()
                val raw = body.ifBlank { "Ошибка входа через Google" }
                throw Exception(AuthErrorMapper.fromRaw(raw, isLogin = true))
            }
            val token = json.decodeFromString<TokenResponse>(response.body())
            val at = token.accessToken ?: throw Exception("Сервис вернул неполный ответ. Попробуйте позже.")
            val session = UserSession(
                accessToken = at,
                refreshToken = token.refreshToken ?: "",
                expiresIn = token.expiresIn,
                tokenType = token.tokenType,
                user = null
            )
            SupabaseClient.client.auth.importSession(session)
            val userId = token.user?.id ?: throw Exception("Не удалось получить данные аккаунта. Попробуйте снова.")
            token.user?.let { insertUserIfNeeded(it.id, it.email) } ?: ensureUserRowExists(null)
            val role = fetchUserRole(userId, at)
            if (role == null || role !in allowedRoles) {
                SupabaseClient.client.auth.clearSession()
                throw Exception("Недопустимая роль пользователя. Обратитесь к администратору.")
            }
        }
        return if (r.isSuccess) Result.success(Unit)
        else Result.failure(Exception(AuthErrorMapper.fromThrowable(r.exceptionOrNull(), isLogin = true)))
    }

    /**
     * Извлекает user_id из access token (JWT), поле "sub".
     * Нужен для случаев, когда в UserSession.user = null (REST-вход).
     */
    fun extractUserIdFromAccessToken(accessToken: String): String? {
        return runCatching {
            val parts = accessToken.split(".")
            if (parts.size < 2) return null
            val payloadJson = String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
            // payload как JsonObject, ожидаем "sub" (или на всякий случай "user_id")
            val obj = json.parseToJsonElement(payloadJson).jsonObject
            ((obj["sub"] ?: obj["user_id"]) as? JsonPrimitive)?.content
        }.getOrNull()
    }

    suspend fun signOut() {
        // Если пользователь уже удалён в Supabase, signOut может кидать ошибку.
        // Для приложения достаточно локально очистить сессию и игнорировать эту ошибку.
        runCatching {
            SupabaseClient.client.auth.signOut()
        }
        SupabaseClient.client.auth.clearSession()
    }
}
