package com.example.coworking.supabase

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.postgrest.Postgrest

/**
 * Supabase: [SUPABASE_URL], [SUPABASE_ANON_KEY].
 *
 * Вход через Google:
 * 1) Web Client ID (здесь) — OAuth 2.0 Client ID типа "Web application".
 * 2) В том же проекте создай OAuth 2.0 Client ID типа "Android": package name
 *    com.example.coworking и SHA-1 отпечаток (Gradle → signingReport).
 *    Без Android-клиента с правильным SHA-1 будет "Unknown calling package".
 */
object SupabaseClient {

    const val SUPABASE_URL = "https://kiwikbovdphughrydyol.supabase.co"
    const val SUPABASE_ANON_KEY = "sb_publishable_ZLO-8jbcfTzowoyp2yZ3EQ_eZSbz10M"

    /** Web Client ID из Google Cloud Console (OAuth 2.0 Web client). */
    const val GOOGLE_WEB_CLIENT_ID = "239626556449-1teeuajjolnkkguinfieuukv4111r1ad.apps.googleusercontent.com"

    /** Deep link для писем Auth (сброс пароля, подтверждение email). */
    const val AUTH_REDIRECT_SCHEME = "com.example.coworking"
    const val AUTH_REDIRECT_HOST = "login-callback"
    const val AUTH_REDIRECT_URL = "$AUTH_REDIRECT_SCHEME://$AUTH_REDIRECT_HOST"

    val client = createSupabaseClient(
        supabaseUrl = SUPABASE_URL,
        supabaseKey = SUPABASE_ANON_KEY
    ) {
        install(Auth) {
            scheme = AUTH_REDIRECT_SCHEME
            host = AUTH_REDIRECT_HOST
            autoLoadFromStorage = true
            autoSaveToStorage = true
            // Периодически обновлять JWT, пока приложение активно (supabase-kt 2.x).
            alwaysAutoRefresh = true
        }
        install(Postgrest)
    }
}
