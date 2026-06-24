package com.example.coworking.ui.theme

import android.content.Context

enum class ThemeMode {
    /** Как в настройках Android */
    SYSTEM,
    LIGHT,
    DARK;

    fun storageValue(): String = name.lowercase()

    companion object {
        fun fromStorage(value: String?): ThemeMode = when (value?.lowercase()) {
            "light" -> LIGHT
            "dark" -> DARK
            else -> SYSTEM
        }
    }
}

object ThemePreference {
    private const val PREFS = "coworking_settings"
    private const val KEY_THEME = "theme_mode"

    fun get(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_THEME, null)
        return ThemeMode.fromStorage(raw)
    }

    fun set(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_THEME, mode.storageValue())
            .apply()
    }
}
