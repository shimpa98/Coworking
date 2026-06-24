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
 * Таблицы:
 * teams(id, name, owner_id, created_at)
 * team_members(team_id, user_id, role, joined_at,
 *   can_manage_members, can_manage_tasks, can_book_for_team)
 *
 * Роли: owner | admin | member. Права задают флаги; для admin по умолчанию все три true.
 */
@Serializable
data class TeamRow(
    val id: String,
    val name: String,
    @SerialName("owner_id") val ownerId: String,
    @SerialName("created_at") val createdAt: String
)

@Serializable
private data class CreateTeamBody(
    val name: String,
    @SerialName("owner_id") val ownerId: String
)

@Serializable
private data class CreateTeamMemberBody(
    @SerialName("team_id") val teamId: String,
    @SerialName("user_id") val userId: String,
    val role: String = "owner",
    @SerialName("can_manage_members") val canManageMembers: Boolean = false,
    @SerialName("can_manage_tasks") val canManageTasks: Boolean = false,
    @SerialName("can_book_for_team") val canBookForTeam: Boolean = false
)

@Serializable
private data class UpdateTeamMemberBody(
    val role: String,
    @SerialName("can_manage_members") val canManageMembers: Boolean,
    @SerialName("can_manage_tasks") val canManageTasks: Boolean,
    @SerialName("can_book_for_team") val canBookForTeam: Boolean
)

@Serializable
data class TeamMemberRow(
    @SerialName("team_id") val teamId: String,
    @SerialName("user_id") val userId: String,
    val role: String = "member",
    @SerialName("joined_at") val joinedAt: String,
    @SerialName("can_manage_members") val canManageMembers: Boolean = false,
    @SerialName("can_manage_tasks") val canManageTasks: Boolean = false,
    @SerialName("can_book_for_team") val canBookForTeam: Boolean = false
)

/** Упрощённая строка для списка «мои команды — роль» (отмена командных броней и т.п.). */
@Serializable
data class TeamMemberRoleRow(
    @SerialName("team_id") val teamId: String,
    val role: String
)

@Serializable
private data class TeamIdRow(
    @SerialName("team_id") val teamId: String
)

@Serializable
private data class UserBriefRow(
    val id: String,
    val email: String? = null
)

object TeamsRepository {

    /** Права для новых участников: admin — полный доступ к операциям команды (кроме смены владельца). */
    fun permissionFlagsForRole(role: String): Triple<Boolean, Boolean, Boolean> =
        when (role.lowercase()) {
            "owner" -> Triple(true, true, true)
            "admin" -> Triple(true, true, true)
            else -> Triple(false, false, false)
        }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = HttpClient(io.ktor.client.engine.android.Android) {
        expectSuccess = false
    }

    /**
     * Возвращает команды, в которых состоит пользователь (через team_members).
     */
    suspend fun getTeamsForUser(userId: String, accessToken: String): Result<List<TeamRow>> =
        runCatching {
            // 1) team_members по user_id
            val tmUrl = "${SupabaseClient.SUPABASE_URL}/rest/v1/team_members?user_id=eq.$userId&select=team_id"
            val tmResponse = httpClient.get(tmUrl) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (tmResponse.status.value !in 200..299) {
                throw Exception("Ошибка загрузки команд: ${tmResponse.status}")
            }
            val tmRows = json.decodeFromString<List<TeamIdRow>>(tmResponse.body())
            val teamIds = tmRows.map { it.teamId }.distinct()
            if (teamIds.isEmpty()) return@runCatching emptyList()

            // 2) сами команды по списку id
            val inFilter = teamIds.joinToString(separator = ",", prefix = "in.(" , postfix = ")")
            val teamsUrl = "${SupabaseClient.SUPABASE_URL}/rest/v1/teams?id=$inFilter&select=*"
            val teamsResponse = httpClient.get(teamsUrl) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (teamsResponse.status.value !in 200..299) {
                throw Exception("Ошибка загрузки команд: ${teamsResponse.status}")
            }
            json.decodeFromString<List<TeamRow>>(teamsResponse.body())
        }

    /**
     * Создаёт команду и сразу добавляет владельца в team_members с ролью owner.
     */
    suspend fun createTeam(
        name: String,
        ownerId: String,
        accessToken: String
    ): Result<TeamRow> = runCatching {
        val teamBody = CreateTeamBody(name = name.trim(), ownerId = ownerId)
        val createTeamUrl = "${SupabaseClient.SUPABASE_URL}/rest/v1/teams"
        val teamResponse = httpClient.post(createTeamUrl) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=representation")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(teamBody))
        }
        if (teamResponse.status.value !in 200..299) {
            val err = runCatching { teamResponse.body<String>() }.getOrNull().orEmpty()
            throw Exception("Ошибка создания команды: ${teamResponse.status} $err")
        }
        val team = json.decodeFromString<List<TeamRow>>(teamResponse.body()).first()

        // Добавляем владельца как участника
        val (o1, o2, o3) = permissionFlagsForRole("owner")
        val memberBody = CreateTeamMemberBody(
            teamId = team.id,
            userId = ownerId,
            role = "owner",
            canManageMembers = o1,
            canManageTasks = o2,
            canBookForTeam = o3
        )
        val memberUrl = "${SupabaseClient.SUPABASE_URL}/rest/v1/team_members"
        val memberResp = httpClient.post(memberUrl) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=minimal")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(memberBody))
        }
        if (memberResp.status.value !in 200..299) {
            val err = runCatching { memberResp.body<String>() }.getOrNull().orEmpty()
            throw Exception("Команда создана, но не удалось сохранить владельца: ${memberResp.status} $err")
        }
        team
    }

    /**
     * Участники команды (team_members по team_id).
     */
    suspend fun getMembers(teamId: String, accessToken: String): Result<List<TeamMemberRow>> =
        runCatching {
            val url =
                "${SupabaseClient.SUPABASE_URL}/rest/v1/team_members" +
                    "?team_id=eq.$teamId" +
                    "&select=team_id,user_id,role,joined_at,can_manage_members,can_manage_tasks,can_book_for_team"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) {
                throw Exception("Ошибка загрузки участников: ${response.status}")
            }
            json.decodeFromString<List<TeamMemberRow>>(response.body())
        }

    /**
     * Все членства текущего пользователя: team_id и role (owner | admin | member).
     */
    suspend fun listMyMembershipRoles(userId: String, accessToken: String): Result<List<TeamMemberRoleRow>> =
        runCatching {
            val url =
                "${SupabaseClient.SUPABASE_URL}/rest/v1/team_members" +
                    "?user_id=eq.$userId" +
                    "&select=team_id,role"
            val response = httpClient.get(url) {
                headers {
                    append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                    append("Authorization", "Bearer $accessToken")
                    append("Accept-Profile", "public")
                }
            }
            if (response.status.value !in 200..299) {
                throw Exception("Ошибка загрузки ролей в командах: ${response.status}")
            }
            json.decodeFromString<List<TeamMemberRoleRow>>(response.body())
        }

    /**
     * Добавляет участника по email. Пользователь должен существовать в таблице users.
     */
    suspend fun addMemberByEmail(
        teamId: String,
        email: String,
        role: String,
        accessToken: String
    ): Result<Unit> = runCatching {
        val r = role.lowercase()
        if (r !in setOf("admin", "member")) {
            throw Exception("Роль участника: admin или member")
        }
        // 1) находим пользователя по email
        val encodedEmail = email.trim()
        val usersUrl =
            "${SupabaseClient.SUPABASE_URL}/rest/v1/users?email=eq.$encodedEmail&select=id,email"
        val usersResp = httpClient.get(usersUrl) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (usersResp.status.value !in 200..299) {
            throw Exception("Ошибка поиска пользователя: ${usersResp.status}")
        }
        val list = json.decodeFromString<List<UserBriefRow>>(usersResp.body())
        val user = list.firstOrNull() ?: throw Exception("Пользователь с таким email не найден")

        // 2) создаём запись в team_members
        val (cm, ct, cb) = permissionFlagsForRole(r)
        val body = CreateTeamMemberBody(
            teamId = teamId,
            userId = user.id,
            role = r,
            canManageMembers = cm,
            canManageTasks = ct,
            canBookForTeam = cb
        )
        val url = "${SupabaseClient.SUPABASE_URL}/rest/v1/team_members"
        val resp = httpClient.post(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=minimal")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(body))
        }
        if (resp.status.value !in 200..299) {
            throw Exception("Ошибка добавления участника: ${resp.status}")
        }
    }

    /**
     * Смена роли участника (только admin/member). Владелец вручную в БД / отдельный сценарий.
     */
    suspend fun updateMemberRole(
        teamId: String,
        userId: String,
        newRole: String,
        accessToken: String
    ): Result<Unit> = runCatching {
        val r = newRole.lowercase()
        if (r !in setOf("admin", "member")) {
            throw Exception("Можно назначить только admin или member")
        }
        val (cm, ct, cb) = permissionFlagsForRole(r)
        val body = UpdateTeamMemberBody(
            role = r,
            canManageMembers = cm,
            canManageTasks = ct,
            canBookForTeam = cb
        )
        val url =
            "${SupabaseClient.SUPABASE_URL}/rest/v1/team_members" +
                "?team_id=eq.$teamId&user_id=eq.$userId"
        val resp = httpClient.patch(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
                append("Prefer", "return=minimal")
            }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(body))
        }
        if (resp.status.value !in 200..299) {
            val err = runCatching { resp.body<String>() }.getOrNull() ?: ""
            throw Exception("Ошибка обновления роли: ${resp.status} $err")
        }
    }

    /** Удаляет участника из команды (кроме владельца — проверка на стороне UI). */
    suspend fun removeMember(
        teamId: String,
        userId: String,
        accessToken: String
    ): Result<Unit> = runCatching {
        val url =
            "${SupabaseClient.SUPABASE_URL}/rest/v1/team_members" +
                "?team_id=eq.$teamId&user_id=eq.$userId"
        val resp = httpClient.delete(url) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (resp.status.value !in 200..299) {
            val err = runCatching { resp.body<String>() }.getOrNull().orEmpty()
            throw Exception("Ошибка удаления участника: ${resp.status} $err")
        }
    }

    /**
     * Удаляет команду и всех участников. Доступно владельцу (RLS teams_delete_owner).
     * Командные брони остаются, но team_id обнуляется (ON DELETE SET NULL).
     */
    suspend fun deleteTeam(teamId: String, accessToken: String): Result<Unit> = runCatching {
        val membersUrl = "${SupabaseClient.SUPABASE_URL}/rest/v1/team_members?team_id=eq.$teamId"
        val membersResp = httpClient.delete(membersUrl) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (membersResp.status.value !in 200..299) {
            val err = runCatching { membersResp.body<String>() }.getOrNull().orEmpty()
            throw Exception("Ошибка удаления участников: ${membersResp.status} $err")
        }

        val teamUrl = "${SupabaseClient.SUPABASE_URL}/rest/v1/teams?id=eq.$teamId"
        val teamResp = httpClient.delete(teamUrl) {
            headers {
                append("apikey", SupabaseClient.SUPABASE_ANON_KEY)
                append("Authorization", "Bearer $accessToken")
                append("Accept-Profile", "public")
            }
        }
        if (teamResp.status.value !in 200..299) {
            val err = runCatching { teamResp.body<String>() }.getOrNull().orEmpty()
            throw Exception("Ошибка удаления команды: ${teamResp.status} $err")
        }
    }
}

