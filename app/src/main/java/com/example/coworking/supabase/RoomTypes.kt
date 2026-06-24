package com.example.coworking.supabase

/**
 * Типы комнат в БД ([rooms.room_type]) и правила бронирования.
 *
 * - [OPENSPACE] — план с местами, бронь по отдельному месту (или при необходимости целиком комнату в других сценариях).
 * - [MEETING_ROOM] — только целиком комната, без брони отдельных мест.
 */
object RoomTypes {
    const val MEETING_ROOM = "meeting_room"
    const val OPENSPACE = "openspace"

    fun normalize(raw: String): String {
        val t = raw.lowercase().trim()
        return when (t) {
            "open_space", "openspace", "open-space" -> OPENSPACE
            // Историческое значение: раньше был тип "office". Теперь считаем его переговорной.
            "office" -> MEETING_ROOM
            "meeting_room", "meeting", "meeting-room", "переговорная" -> MEETING_ROOM
            else -> t
        }
    }

    /** Только для опенспейса показываем план и бронируем отдельные места. */
    fun isOpenSpace(roomType: String): Boolean = normalize(roomType) == OPENSPACE

    fun labelRu(roomType: String): String = when (normalize(roomType)) {
        OPENSPACE -> "Опенспейс"
        MEETING_ROOM -> "Переговорная"
        else -> roomType
    }

    val optionsForAdmin: List<Pair<String, String>> = listOf(
        MEETING_ROOM to "Переговорная",
        OPENSPACE to "Опенспейс (места на плане)"
    )
}
