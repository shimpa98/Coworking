package com.example.coworking.supabase

import android.util.Patterns
import io.github.jan.supabase.exceptions.BadRequestRestException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Переводит ответы GoTrue / сетевые ошибки в короткие сообщения для пользователя (RU).
 */
object AuthErrorMapper {

    private val json = Json { ignoreUnknownKeys = true }

    const val INVALID_EMAIL_MESSAGE =
        "Некорректный email. Укажите адрес в формате user@mail.ru"

    const val PASSWORD_RESET_SENT_MESSAGE =
        "Если аккаунт с таким email зарегистрирован, на почту отправлена ссылка для сброса пароля."

    /** local@domain.tld — доменная часть с точкой, TLD не короче 2 букв. */
    private val EMAIL_FORMAT = Regex(
        "^[A-Za-z0-9](?:[A-Za-z0-9._%+-]*[A-Za-z0-9])?@" +
            "[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?\\.[A-Za-z]{2,}$"
    )

    fun isValidEmail(email: String): Boolean {
        val trimmed = email.trim()
        if (trimmed.isEmpty()) return false
        if (!EMAIL_FORMAT.matches(trimmed)) return false
        return Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()
    }

    fun fromThrowable(t: Throwable?, isLogin: Boolean): String {
        val raw = buildString {
            t?.let { th ->
                (th as? BadRequestRestException)?.description?.let { append(it).append('\n') }
                th.message?.let { append(it) }
            }
        }.trim()
        return fromRaw(raw, isLogin)
    }

    fun fromRaw(raw: String, isLogin: Boolean): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return default(isLogin)

        val extracted = extractJsonText(trimmed)
        val haystack = (trimmed + "\n" + extracted).lowercase()

        val mapped = mapByKeywords(haystack, isLogin)
        if (mapped != null) return mapped

        // Короткое «человеческое» сообщение из JSON без сырого JSON целиком
        val display = extracted.takeIf { it.isNotBlank() && !it.trimStart().startsWith("{") }
            ?: trimmed.takeIf { !it.trimStart().startsWith("{") }
        return display?.takeIf { it.length <= 200 }?.trim() ?: default(isLogin)
    }

    private fun extractJsonText(s: String): String {
        val t = s.trim()
        if (!t.startsWith("{")) return ""
        return runCatching {
            val o = json.parseToJsonElement(t).jsonObject
            listOf("error_description", "msg", "message", "error_code", "error")
                .mapNotNull { key -> (o[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } }
                .joinToString(" ")
        }.getOrDefault("")
    }

    private fun mapByKeywords(haystack: String, isLogin: Boolean): String? {
        return when {
            haystack.contains("invalid login credentials") ||
                haystack.contains("invalid_credentials") ||
                haystack.contains("invalid_grant") && haystack.contains("credential") ||
                haystack.contains("invalid email or password") ||
                haystack.contains("wrong password") ||
                haystack.contains("email or password") && haystack.contains("invalid") ->
                "Неверный email или пароль. Проверьте раскладку и Caps Lock."

            haystack.contains("email_not_confirmed") ||
                haystack.contains("email not confirmed") ->
                "Подтвердите email: откройте письмо и перейдите по ссылке, затем войдите снова."

            haystack.contains("user_already_registered") ||
                haystack.contains("already registered") ||
                haystack.contains("already been registered") ->
                "Аккаунт с таким email уже существует. Войдите или восстановите пароль."

            haystack.contains("invalid email") ||
                haystack.contains("unable to validate email") ||
                haystack.contains("email format") ||
                (haystack.contains("email") && haystack.contains("invalid") && !haystack.contains("password")) ->
                INVALID_EMAIL_MESSAGE

            haystack.contains("signup_disabled") ||
                haystack.contains("signups not allowed") ->
                "Регистрация временно отключена. Обратитесь к администратору."

            haystack.contains("weak_password") ||
                haystack.contains("password") && (haystack.contains("too short") || haystack.contains("at least")) ->
                "Пароль слишком слабый или короткий. Используйте не менее 6 символов."

            haystack.contains("rate limit") ||
                haystack.contains("too many request") ||
                haystack.contains("429") ->
                "Слишком много попыток. Подождите минуту и попробуйте снова."

            haystack.contains("unable to resolve host") ||
                haystack.contains("network") && haystack.contains("unavailable") ||
                haystack.contains("connection") && haystack.contains("refused") ||
                haystack.contains("timeout") ||
                haystack.contains("failed to connect") ->
                "Нет соединения с сервером. Проверьте интернет и попробуйте снова."

            haystack.contains("недопустимая роль") ->
                "Недопустимая роль пользователя. Обратитесь к администратору."

            haystack.contains("сессия не найдена") ->
                "Сессия не найдена. Попробуйте войти ещё раз."

            haystack.contains("id_token") && haystack.contains("invalid") ||
                haystack.contains("google") && haystack.contains("invalid") ->
                "Не удалось войти через Google. Попробуйте ещё раз или используйте email."

            else -> null
        }
    }

    private fun default(isLogin: Boolean): String =
        if (isLogin) "Не удалось войти. Попробуйте позже."
        else "Не удалось зарегистрироваться. Попробуйте позже."
}
