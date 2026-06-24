package com.example.coworking

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.coworking.supabase.BookingPricing
import com.example.coworking.supabase.BookingsRepository
import com.example.coworking.supabase.BookingRow
import com.example.coworking.supabase.RoomTypes
import com.example.coworking.supabase.FavoriteLocationsRepository
import com.example.coworking.supabase.LocationRecentRepository
import com.example.coworking.supabase.LocationSchedule
import com.example.coworking.supabase.LocationWorkDays
import com.example.coworking.supabase.LocationsRepository
import com.example.coworking.supabase.RoomsRepository
import com.example.coworking.supabase.SeatsRepository
import com.example.coworking.supabase.SupabaseClient
import com.example.coworking.supabase.AuthHelper
import com.example.coworking.supabase.TeamRow
import com.example.coworking.supabase.TeamMemberRow
import com.example.coworking.notifications.NotificationPrefs
import com.example.coworking.notifications.ReminderScheduler
import com.example.coworking.supabase.TeamsRepository
import com.example.coworking.supabase.UserProfileRow
import com.example.coworking.supabase.UsersRepository
import com.example.coworking.ui.theme.ThemeMode
import com.example.coworking.ui.theme.ThemeModePicker
import com.example.coworking.ui.components.AppCard
import com.example.coworking.ui.components.AppCardDefaults
import com.example.coworking.ui.components.AppPhotoBanner
import com.example.coworking.ui.components.AppPhotoThumb
import com.example.coworking.ui.RoomPlanView
import com.example.coworking.ui.RoomPlanSpace
import com.example.coworking.ui.SeatInfo
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.rememberCoroutineScope

private data class BottomNavItem(
    val route: String,
    val label: String
)

private fun emptySlotsMessage(
    workDaysMask: Int,
    date: LocalDate,
    workTimeStart: String?,
    workTimeEnd: String?
): String {
    if (!LocationWorkDays.isOpenOn(workDaysMask, date)) {
        return "В этот день локация не работает (${LocationWorkDays.formatShort(workDaysMask)})."
    }
    val ws = LocationSchedule.workStartUi(workTimeStart)
    val we = LocationSchedule.workEndUi(workTimeEnd)
    if (!we.isAfter(ws)) {
        return "Для локации не задано рабочее время или шаг слотов."
    }
    return "Нет доступных слотов на выбранную дату."
}

private fun seatNumberFromLabel(label: String?): String? =
    label?.let { Regex("(\\d+)").find(it)?.groupValues?.getOrNull(1) }

private fun showBookingDatePicker(
    context: android.content.Context,
    initial: LocalDate,
    onDate: (LocalDate) -> Unit
) {
    val picker = DatePickerDialog(
        context,
        { _, y, m, d -> onDate(LocalDate.of(y, m + 1, d)) },
        initial.year,
        initial.monthValue - 1,
        initial.dayOfMonth
    )
    picker.datePicker.minDate = LocalDate.now()
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
    picker.show()
}

private fun bookingRangeInPast(
    day: LocalDate,
    zone: ZoneId,
    slotStart: java.time.LocalTime,
    slotEnd: java.time.LocalTime
): Boolean = LocationSchedule.isSlotPast(day, zone, slotStart, slotEnd)

@Composable
fun MainScreen(
    onSignOut: () -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {}
) {
    val items = listOf(
        BottomNavItem("home", "Главная"),
        BottomNavItem("locations", "Локации"),
        BottomNavItem("bookings", "Брони"),
        BottomNavItem("teams", "Команды"),
        BottomNavItem("profile", "Профиль")
    )

    var selectedRoute by remember { mutableStateOf(items.first().route) }
    var pendingOpenLocationId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                items.forEach { item ->
                    val selected = item.route == selectedRoute
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedRoute = item.route },
                        icon = {
                            when (item.route) {
                                "home" -> Icon(
                                    imageVector = Icons.Filled.Home,
                                    contentDescription = item.label
                                )
                                "locations" -> Icon(
                                    imageVector = Icons.Filled.Place,
                                    contentDescription = item.label
                                )
                                "bookings" -> Icon(
                                    imageVector = Icons.Filled.Event,
                                    contentDescription = item.label
                                )
                                "teams" -> Icon(
                                    imageVector = Icons.Filled.Group,
                                    contentDescription = item.label
                                )
                                "profile" -> Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = item.label
                                )
                            }
                        },
                        label = {
                            Text(text = item.label)
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            when (selectedRoute) {
                "home" -> HomeTabContent(
                    onOpenLocation = { locationId ->
                        pendingOpenLocationId = locationId
                        selectedRoute = "locations"
                    },
                    onNavigate = { route -> selectedRoute = route }
                )
                "locations" -> LocationsTabContent(
                    initialLocationId = pendingOpenLocationId,
                    onInitialLocationConsumed = { pendingOpenLocationId = null }
                )
                "bookings" -> BookingsTabContent()
                "teams" -> TeamsTabContent()
                "profile" -> ProfileTabContent(
                    onSignOut = onSignOut,
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange
                )
            }
        }
    }
}

private fun homePaymentLabel(status: String): String? = when (status) {
    "pending" -> "Ожидает подтверждения оплаты"
    "paid" -> "Оплата подтверждена"
    "rejected" -> "Оплата отклонена"
    else -> null
}

private data class HomeBookingCard(
    val booking: BookingRow,
    val locationName: String,
    val roomName: String?,
    val seatLabel: String?
)

private fun bookingOverlapsToday(b: BookingRow, today: LocalDate, zone: ZoneId): Boolean {
    val dayStart = today.atStartOfDay(zone).toInstant()
    val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant()
    return runCatching {
        val s = Instant.parse(b.startsAt)
        val e = Instant.parse(b.endsAt)
        s < dayEnd && e > dayStart
    }.getOrDefault(false)
}

private fun bookingIsNow(b: BookingRow, now: Instant = Instant.now()): Boolean =
    runCatching {
        val s = Instant.parse(b.startsAt)
        val e = Instant.parse(b.endsAt)
        !s.isAfter(now) && e.isAfter(now)
    }.getOrDefault(false)

private data class HomeTeamTaskItem(
    val teamId: String,
    val teamName: String,
    val booking: BookingRow
)

@Composable
private fun HomeTabContent(
    onOpenLocation: (String) -> Unit,
    onNavigate: (String) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val timeFmt = DateTimeFormatter.ofPattern("dd.MM HH:mm")

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var todayBookingsCount by remember { mutableStateOf(0) }
    var teamTasksTodayCount by remember { mutableStateOf(0) }
    var nearestBooking by remember { mutableStateOf<HomeBookingCard?>(null) }
    var teamTasks by remember { mutableStateOf<List<HomeTeamTaskItem>>(emptyList()) }
    var recentLocations by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    LaunchedEffect(Unit) {
        loading = true
        error = null

        val session = SupabaseClient.client.auth.currentSessionOrNull()
        if (session == null) {
            loading = false
            error = "Нет сессии. Войдите в аккаунт."
            return@LaunchedEffect
        }
        val token = session.accessToken
        val userId = AuthHelper.extractUserIdFromAccessToken(token)
        if (userId == null) {
            loading = false
            error = "Не удалось определить пользователя. Войдите заново."
            return@LaunchedEffect
        }

        val teamNameById = mutableMapOf<String, String>()
        TeamsRepository.getTeamsForUser(userId, token)
            .onSuccess { teams ->
                teams.forEach { teamNameById[it.id] = it.name }
            }
        val locationNameById = mutableMapOf<String, String>()
        suspend fun resolveNames(bookings: List<BookingRow>): List<HomeBookingCard> {
            val locIds = bookings.map { it.locationId }.distinct().filter { it !in locationNameById }
            if (locIds.isNotEmpty()) {
                LocationsRepository.getByIds(locIds, token)
                    .onSuccess { locs -> locs.forEach { locationNameById[it.id] = it.name } }
            }
            val roomIds = bookings.mapNotNull { it.roomId }.distinct()
            val roomNames = if (roomIds.isNotEmpty()) {
                RoomsRepository.getByIds(roomIds, token).getOrElse { emptyList() }
                    .associate { it.id to it.name }
            } else emptyMap()
            val seatIds = bookings.mapNotNull { it.seatId }.distinct()
            val seatLabels = if (seatIds.isNotEmpty()) {
                SeatsRepository.getByIds(seatIds, token).getOrElse { emptyList() }
                    .associate { it.id to it.label }
            } else emptyMap()
            return bookings.map { b ->
                HomeBookingCard(
                    booking = b,
                    locationName = locationNameById[b.locationId] ?: b.locationId,
                    roomName = b.roomId?.let { roomNames[it] },
                    seatLabel = b.seatId?.let { seatLabels[it] }
                )
            }
        }

        BookingsRepository.getVisibleForUser(userId, token)
            .onSuccess { list ->
                val now = Instant.now()
                val active = list.filter { b ->
                    b.status == "active" &&
                        b.cancelledAt == null &&
                        !b.isAdminBlock
                }

                todayBookingsCount = active.count { bookingOverlapsToday(it, today, zone) }

                teamTasksTodayCount = active.count { b ->
                    !b.teamId.isNullOrBlank() && bookingOverlapsToday(b, today, zone)
                }

                val futureTeam = active.filter { b ->
                    !b.teamId.isNullOrBlank() &&
                        runCatching { Instant.parse(b.startsAt) > now }.getOrDefault(false)
                }
                teamTasks = futureTeam.mapNotNull { b ->
                    val tid = b.teamId ?: return@mapNotNull null
                    val name = teamNameById[tid] ?: return@mapNotNull null
                    HomeTeamTaskItem(tid, name, b)
                }.sortedBy { Instant.parse(it.booking.startsAt) }

                val future = active.filter {
                    runCatching { Instant.parse(it.startsAt) > now }.getOrDefault(false)
                }
                nearestBooking = resolveNames(
                    listOfNotNull(future.minByOrNull { Instant.parse(it.startsAt) })
                ).firstOrNull()
            }
            .onFailure { e ->
                error = e.message ?: "Ошибка загрузки бронирований"
            }

        val locNameMap = mutableMapOf<String, String>()
        LocationsRepository.getPublishedLocations(token)
            .onSuccess { published ->
                published.forEach { locNameMap[it.id] = it.name }
                LocationRecentRepository.listRecentLocationIds(userId, token, limit = 4)
                    .onSuccess { ids ->
                        recentLocations = ids.mapNotNull { id ->
                            locNameMap[id]?.let { name -> id to name }
                        }
                    }
            }

        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Главная",
            style = MaterialTheme.typography.headlineMedium
        )

        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }

        if (error != null) {
            Text(
                text = error!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Сегодня", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Бронирований: $todayBookingsCount",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Задач с дедлайном сегодня: $teamTasksTodayCount",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Ближайшая бронь", style = MaterialTheme.typography.titleMedium)
                val card = nearestBooking
                if (card == null) {
                    Text(
                        text = "Нет активных будущих бронирований.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    HomeBookingSummary(
                        title = null,
                        card = card,
                        zone = zone,
                        timeFmt = timeFmt,
                        highlightNow = false
                    )
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Мои задачи", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { onNavigate("teams") }) {
                        Text("Команды →")
                    }
                }
                if (teamTasks.isEmpty()) {
                    Text(
                        text = "Нет предстоящих командных броней.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val previewTasks = teamTasks.take(6)
                    previewTasks.forEachIndexed { index, task ->
                        Text(
                            text = task.teamName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Статус: todo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (index < previewTasks.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Быстрые действия", style = MaterialTheme.typography.titleMedium)
                HomeQuickActionsGrid(
                    recentLocations = recentLocations,
                    onOpenLocation = onOpenLocation,
                    onNavigate = onNavigate
                )
            }
        }
    }
}

@Composable
private fun HomeQuickActionsGrid(
    recentLocations: List<Pair<String, String>>,
    onOpenLocation: (String) -> Unit,
    onNavigate: (String) -> Unit
) {
    val actions: List<Pair<String, () -> Unit>> = if (recentLocations.isNotEmpty()) {
        recentLocations.take(4).map { (id, name) -> name to { onOpenLocation(id) } }
    } else {
        listOf(
            "Локации" to { onNavigate("locations") },
            "Брони" to { onNavigate("bookings") },
            "Команды" to { onNavigate("teams") },
            "Профиль" to { onNavigate("profile") }
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { (label, onClick) ->
                    HomeQuickActionButton(
                        label = label,
                        onClick = onClick,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HomeQuickActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Text(label, maxLines = 1, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun HomeBookingSummary(
    title: String?,
    card: HomeBookingCard,
    zone: ZoneId,
    timeFmt: DateTimeFormatter,
    highlightNow: Boolean
) {
    val b = card.booking
    val start = Instant.parse(b.startsAt).atZone(zone)
    val end = Instant.parse(b.endsAt).atZone(zone)
    val minutesLeft = runCatching {
        Duration.between(Instant.now(), Instant.parse(b.startsAt)).toMinutes()
    }.getOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        title?.let {
            Text(it, style = MaterialTheme.typography.titleMedium)
        }
        Text(
            text = if (start.toLocalDate() == end.toLocalDate()) {
                "${start.format(timeFmt)} – ${end.toLocalTime().toString().take(5)}"
            } else {
                "${start.format(timeFmt)} – ${end.format(timeFmt)}"
            },
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            text = card.locationName,
            style = MaterialTheme.typography.bodyMedium
        )
        val details = buildList {
            card.roomName?.let { add("Комната: $it") }
            card.seatLabel?.let { add("Место: $it") }
            if (!b.teamId.isNullOrBlank()) add("Командная бронь")
        }
        if (details.isNotEmpty()) {
            Text(
                text = details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        homePaymentLabel(b.paymentStatus)?.let { pay ->
            Text(
                text = pay,
                style = MaterialTheme.typography.labelMedium,
                color = if (b.paymentStatus == "pending") {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        if (!highlightNow && minutesLeft != null && minutesLeft in 0..24 * 60) {
            val leftText = when {
                minutesLeft < 60 -> "До начала: $minutesLeft мин."
                minutesLeft < 24 * 60 -> "До начала: ${minutesLeft / 60} ч."
                else -> "До начала: ${minutesLeft / (24 * 60)} д."
            }
            Text(
                text = leftText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (highlightNow) {
            val minsLeft = runCatching {
                Duration.between(Instant.now(), Instant.parse(b.endsAt)).toMinutes()
            }.getOrNull()
            if (minsLeft != null && minsLeft > 0) {
                Text(
                    text = "Осталось около $minsLeft мин.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun TeamsTabContent() {
    var teams by remember { mutableStateOf<List<TeamRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var newTeamName by remember { mutableStateOf("") }
    var selectedTeam by remember { mutableStateOf<TeamRow?>(null) }
    var ownersById by remember { mutableStateOf<Map<String, UserProfileRow>>(emptyMap()) }

    LaunchedEffect(Unit) {
        loading = true
        error = null
        val session = SupabaseClient.client.auth.currentSessionOrNull()
        if (session == null) {
            loading = false
            error = "Нет сессии. Войдите в аккаунт."
            return@LaunchedEffect
        }
        val token = session.accessToken
        val userId = AuthHelper.extractUserIdFromAccessToken(token)
        if (userId == null) {
            loading = false
            error = "Не удалось определить пользователя из токена. Войдите заново."
            return@LaunchedEffect
        }
        TeamsRepository.getTeamsForUser(userId, token)
            .onSuccess { list ->
                teams = list.sortedBy { it.name }
                val ownerIds = list.map { it.ownerId }.distinct()
                UsersRepository.getByIds(ownerIds, token)
                    .onSuccess { users -> ownersById = users.associateBy { it.id } }
                    .onFailure { ownersById = emptyMap() }
                loading = false
            }
            .onFailure { e ->
                loading = false
                error = e.message ?: "Ошибка загрузки команд"
            }
    }

    val scope = rememberCoroutineScope()

    BackHandler(selectedTeam != null) {
        selectedTeam = null
    }

    if (selectedTeam != null) {
        TeamDetailContent(
            team = selectedTeam!!,
            onBack = { selectedTeam = null },
            onTeamDeleted = {
                val removedId = selectedTeam!!.id
                selectedTeam = null
                teams = teams.filter { it.id != removedId }
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Команды",
            style = MaterialTheme.typography.headlineMedium
        )

        OutlinedTextField(
            value = newTeamName,
            onValueChange = { newTeamName = it },
            label = { Text("Название новой команды") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                if (newTeamName.isBlank()) return@Button
                scope.launch {
                    val session = SupabaseClient.client.auth.currentSessionOrNull()
                    if (session == null) {
                        error = "Нет сессии. Войдите в аккаунт."
                        return@launch
                    }
                    val token = session.accessToken
                    val userId = AuthHelper.extractUserIdFromAccessToken(token)
                    if (userId == null) {
                        error = "Не удалось определить пользователя из токена. Войдите заново."
                        return@launch
                    }
                    TeamsRepository.createTeam(newTeamName, userId, token)
                        .onSuccess { team ->
                            teams = (teams + team).sortedBy { it.name }
                            UsersRepository.getByIds(listOf(team.ownerId), token)
                                .onSuccess { users ->
                                    ownersById = ownersById + users.associateBy { it.id }
                                }
                            newTeamName = ""
                        }
                        .onFailure { e ->
                            error = e.message ?: "Ошибка создания команды"
                        }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Создать команду")
        }

        if (loading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (error != null) {
            Text(
                text = error!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        } else if (teams.isEmpty()) {
            Text(
                text = "Вы ещё не состоите ни в одной команде.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(teams) { team ->
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTeam = team }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = team.name,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Создана: ${team.createdAt.take(10)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val owner = ownersById[team.ownerId]
                            val ownerLabel = when {
                                owner == null -> team.ownerId
                                !owner.fullName.isNullOrBlank() && owner.email.isNotBlank() -> "${owner.fullName} (${owner.email})"
                                owner.email.isNotBlank() -> owner.email
                                !owner.fullName.isNullOrBlank() -> owner.fullName
                                else -> owner.id
                            }
                            Text(
                                text = "Владелец: $ownerLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Нажмите на команду, чтобы просмотреть участников и добавить новых.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Секция экрана команды: заголовок, опциональная подсказка, разделитель, контент. */
@Composable
private fun TeamScreenSection(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    AppCard(
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

@Composable
private fun TeamMemberPermissionBadges(m: TeamMemberRow) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val shape = RoundedCornerShape(8.dp)
        @Composable
        fun Badge(label: String, on: Boolean) {
            Surface(
                shape = shape,
                color = if (on) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                }
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (on) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
        Badge("Участники", m.canManageMembers)
        Badge("Бронь", m.canBookForTeam)
    }
}

@Composable
private fun TeamDetailContent(
    team: TeamRow,
    onBack: () -> Unit,
    onTeamDeleted: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var members by remember { mutableStateOf<List<TeamMemberRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteTeamConfirm by remember { mutableStateOf(false) }
    var deleteTeamLoading by remember { mutableStateOf(false) }
    var newMemberEmail by remember { mutableStateOf("") }
    var showTeamBooking by remember { mutableStateOf(false) }
    var currentUserId by remember { mutableStateOf<String?>(null) }
    var isOwner by remember { mutableStateOf(false) }
    var usersById by remember { mutableStateOf<Map<String, UserProfileRow>>(emptyMap()) }
    var newInviteRole by remember { mutableStateOf("member") }
    var teamMeetings by remember { mutableStateOf<List<BookingRow>>(emptyList()) }
    var teamMeetingsReloadKey by remember { mutableStateOf(0) }
    var meetingLocById by remember { mutableStateOf<Map<String, com.example.coworking.supabase.LocationRow>>(emptyMap()) }
    var meetingRoomById by remember { mutableStateOf<Map<String, com.example.coworking.supabase.RoomRow>>(emptyMap()) }
    var teamMeetCancelTarget by remember { mutableStateOf<BookingRow?>(null) }
    var teamMeetCancelReason by remember { mutableStateOf("") }
    var removeMemberTarget by remember { mutableStateOf<TeamMemberRow?>(null) }
    var removeMemberLoading by remember { mutableStateOf(false) }

    val myMembership = members.find { it.userId == currentUserId }
    val canManageMembers = isOwner || myMembership?.canManageMembers == true
    val canBookForTeam = isOwner || myMembership?.canBookForTeam == true
    val canModerateTeamBookings = isOwner ||
        myMembership?.role?.lowercase() in setOf("owner", "admin")

    BackHandler(teamMeetCancelTarget != null || removeMemberTarget != null) {
        teamMeetCancelTarget = null
        teamMeetCancelReason = ""
        removeMemberTarget = null
    }

    suspend fun loadUsersForMembers(token: String, memberList: List<TeamMemberRow>) {
        val idsToLoad = buildList {
            add(team.ownerId)
            addAll(memberList.map { it.userId })
        }.distinct()
        UsersRepository.getByIds(idsToLoad, token)
            .onSuccess { users -> usersById = users.associateBy { it.id } }
            .onFailure { usersById = emptyMap() }
    }

    suspend fun reloadMembers(token: String) {
        TeamsRepository.getMembers(team.id, token)
            .onSuccess { list ->
                members = list.sortedBy { it.joinedAt }
                loadUsersForMembers(token, list)
            }
            .onFailure { e ->
                throw e
            }
    }

    LaunchedEffect(team.id) {
        loading = true
        error = null
        val session = SupabaseClient.client.auth.currentSessionOrNull()
        if (session == null) {
            loading = false
            error = "Нет сессии. Войдите в аккаунт."
            return@LaunchedEffect
        }
        val token = session.accessToken
        val uid = AuthHelper.extractUserIdFromAccessToken(token)
        currentUserId = uid
        isOwner = uid != null && uid == team.ownerId
        runCatching { reloadMembers(token) }
            .onSuccess { loading = false }
            .onFailure { e ->
                loading = false
                error = e.message ?: "Ошибка загрузки участников"
                members = emptyList()
                usersById = emptyMap()
            }
    }

    LaunchedEffect(team.id, teamMeetingsReloadKey) {
        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
        val token = session.accessToken
        val from = Instant.now().minus(1, ChronoUnit.DAYS)
        val to = Instant.now().plus(120, ChronoUnit.DAYS)
        BookingsRepository.getByTeam(team.id, from, to, token)
            .onSuccess { list ->
                teamMeetings = list.filter {
                    it.status != "cancelled" && it.cancelledAt == null
                }
                val locIds = teamMeetings.map { it.locationId }.distinct()
                val roomIds = teamMeetings.mapNotNull { it.roomId }.distinct()
                if (locIds.isNotEmpty()) {
                    LocationsRepository.getByIds(locIds, token)
                        .onSuccess { meetingLocById = it.associateBy { loc -> loc.id } }
                } else {
                    meetingLocById = emptyMap()
                }
                if (roomIds.isNotEmpty()) {
                    RoomsRepository.getByIds(roomIds, token)
                        .onSuccess { meetingRoomById = it.associateBy { r -> r.id } }
                } else {
                    meetingRoomById = emptyMap()
                }
            }
            .onFailure {
                teamMeetings = emptyList()
                meetingLocById = emptyMap()
                meetingRoomById = emptyMap()
            }
    }

    if (removeMemberTarget != null) {
        val target = removeMemberTarget!!
        val targetUser = usersById[target.userId]
        val targetLabel = when {
            targetUser == null -> target.userId
            !targetUser.fullName.isNullOrBlank() && !targetUser.email.isNullOrBlank() ->
                "${targetUser.fullName} (${targetUser.email})"
            !targetUser.email.isNullOrBlank() -> targetUser.email
            !targetUser.fullName.isNullOrBlank() -> targetUser.fullName
            else -> targetUser.id
        }
        AlertDialog(
            onDismissRequest = {
                if (!removeMemberLoading) removeMemberTarget = null
            },
            title = { Text("Удалить из команды?") },
            text = { Text("Участник $targetLabel будет исключён из «${team.name}».") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val session = SupabaseClient.client.auth.currentSessionOrNull()
                                ?: return@launch
                            removeMemberLoading = true
                            TeamsRepository.removeMember(team.id, target.userId, session.accessToken)
                                .onSuccess {
                                    removeMemberTarget = null
                                    runCatching { reloadMembers(session.accessToken) }
                                        .onFailure { e ->
                                            error = e.message ?: "Участник удалён, но список не обновился"
                                        }
                                }
                                .onFailure { e ->
                                    error = e.message ?: "Не удалось удалить участника"
                                }
                            removeMemberLoading = false
                        }
                    },
                    enabled = !removeMemberLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    if (removeMemberLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        Text("Удалить")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { removeMemberTarget = null },
                    enabled = !removeMemberLoading
                ) { Text("Отмена") }
            }
        )
    }

    if (teamMeetCancelTarget != null) {
        AlertDialog(
            onDismissRequest = {
                teamMeetCancelTarget = null
                teamMeetCancelReason = ""
            },
            title = { Text("Отмена командной брони") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Доступно владельцу и админам команды до начала встречи.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = teamMeetCancelReason,
                        onValueChange = { teamMeetCancelReason = it },
                        label = { Text("Причина (необязательно)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val b = teamMeetCancelTarget ?: return@Button
                        scope.launch {
                            val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@launch
                            BookingsRepository.cancel(b.id, teamMeetCancelReason.ifBlank { null }, session.accessToken)
                                .onSuccess {
                                    teamMeetings = teamMeetings.filter { it.id != b.id }
                                    teamMeetCancelTarget = null
                                    teamMeetCancelReason = ""
                                }
                                .onFailure { e ->
                                    error = e.message ?: "Не удалось отменить бронь"
                                }
                        }
                    }
                ) { Text("Отменить") }
            },
            dismissButton = {
                TextButton(onClick = {
                    teamMeetCancelTarget = null
                    teamMeetCancelReason = ""
                }) { Text("Назад") }
            }
        )
    }

    if (showTeamBooking) {
        TeamBookingDialog(
            teamId = team.id,
            teamName = team.name,
            onDismiss = { showTeamBooking = false },
            onBookingCreated = { teamMeetingsReloadKey++ }
        )
    }

    if (showDeleteTeamConfirm) {
        AlertDialog(
            onDismissRequest = {
                if (!deleteTeamLoading) showDeleteTeamConfirm = false
            },
            title = { Text("Удалить команду?") },
            text = {
                Text(
                    "Команда «${team.name}» и все участники будут удалены безвозвратно. " +
                        "Командные брони останутся в системе, но перестанут быть привязаны к команде."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val session = SupabaseClient.client.auth.currentSessionOrNull()
                            if (session == null) {
                                error = "Нет сессии. Войдите в аккаунт."
                                showDeleteTeamConfirm = false
                                return@launch
                            }
                            deleteTeamLoading = true
                            TeamsRepository.deleteTeam(team.id, session.accessToken)
                                .onSuccess {
                                    deleteTeamLoading = false
                                    showDeleteTeamConfirm = false
                                    onTeamDeleted()
                                }
                                .onFailure { e ->
                                    deleteTeamLoading = false
                                    error = e.message ?: "Не удалось удалить команду"
                                    showDeleteTeamConfirm = false
                                }
                        }
                    },
                    enabled = !deleteTeamLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    if (deleteTeamLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Удалить")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteTeamConfirm = false },
                    enabled = !deleteTeamLoading
                ) { Text("Отмена") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("← Назад к списку команд")
        }

        val owner = usersById[team.ownerId]
        val ownerLabel = when {
            owner == null && loading -> "Загрузка…"
            owner == null -> team.ownerId
            !owner.fullName.isNullOrBlank() && !owner.email.isNullOrBlank() -> "${owner.fullName} (${owner.email})"
            !owner.email.isNullOrBlank() -> owner.email
            !owner.fullName.isNullOrBlank() -> owner.fullName
            else -> owner.id
        }

        TeamScreenSection(
            title = "О команде",
            subtitle = "Название, дата создания и владелец"
        ) {
            Text(
                text = team.name,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Создана: ${team.createdAt.take(10)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Владелец: $ownerLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isOwner) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showDeleteTeamConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Удалить команду")
                }
            }
        }

        TeamScreenSection(
            title = "Бронирование",
            subtitle = "Комната на всех участников команды"
        ) {
            if (canBookForTeam) {
                Button(
                    onClick = { showTeamBooking = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Забронировать комнату для команды")
                }
            } else {
                Text(
                    text = "Доступно при праве «бронь для команды» (владелец или администратор с соответствующими правами).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (canManageMembers) {
            TeamScreenSection(
                title = "Приглашение участника",
                subtitle = "Укажите email пользователя, уже зарегистрированного в приложении"
            ) {
                Text("Роль нового участника", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = newInviteRole == "member",
                        onClick = { newInviteRole = "member" },
                        label = { Text("Участник") }
                    )
                    FilterChip(
                        selected = newInviteRole == "admin",
                        onClick = { newInviteRole = "admin" },
                        label = { Text("Админ") }
                    )
                }
                OutlinedTextField(
                    value = newMemberEmail,
                    onValueChange = { newMemberEmail = it },
                    label = { Text("Email участника") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Button(
                    onClick = {
                        if (newMemberEmail.isBlank()) return@Button
                        scope.launch {
                            val session = SupabaseClient.client.auth.currentSessionOrNull()
                            if (session == null) {
                                error = "Нет сессии. Войдите в аккаунт."
                                return@launch
                            }
                            val token = session.accessToken
                            TeamsRepository.addMemberByEmail(team.id, newMemberEmail.trim(), newInviteRole, token)
                                .onSuccess {
                                    newMemberEmail = ""
                                    runCatching { reloadMembers(token) }
                                        .onFailure { e ->
                                            error = e.message ?: "Участник добавлен, но список не обновился"
                                        }
                                }
                                .onFailure { e ->
                                    error = e.message ?: "Ошибка добавления участника"
                                }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Добавить участника")
                }
            }
        }

        if (error != null) {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                colors = AppCardDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                )
            ) {
                Text(
                    text = error!!,
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        TeamScreenSection(
            title = "Участники",
            subtitle = when {
                members.isEmpty() && !loading -> "Пока никого нет"
                loading -> "Загрузка списка…"
                else -> "В команде: ${members.size} чел."
            }
        ) {
            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (members.isEmpty()) {
                Text(
                    text = "Добавьте участника по email в блоке выше (если у вас есть право приглашать).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(members) { m ->
                        val user = usersById[m.userId]
                        val userLabel = when {
                            user == null -> m.userId
                            !user.fullName.isNullOrBlank() && !user.email.isNullOrBlank() -> "${user.fullName} (${user.email})"
                            !user.email.isNullOrBlank() -> user.email
                            !user.fullName.isNullOrBlank() -> user.fullName
                            else -> user.id
                        }
                        AppCard(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = userLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    ) {
                                        Text(
                                            text = m.role,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Text(
                                        text = "с ${m.joinedAt.take(10)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "Права",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TeamMemberPermissionBadges(m)
                                if (canManageMembers && m.role != "owner" && m.userId != currentUserId) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = {
                                                scope.launch {
                                                    val session = SupabaseClient.client.auth.currentSessionOrNull()
                                                        ?: return@launch
                                                    TeamsRepository.updateMemberRole(
                                                        team.id, m.userId, "admin", session.accessToken
                                                    ).onSuccess {
                                                        TeamsRepository.getMembers(team.id, session.accessToken)
                                                            .onSuccess { list ->
                                                                members = list.sortedBy { it.joinedAt }
                                                            }
                                                    }.onFailure { e ->
                                                        error = e.message
                                                    }
                                                }
                                            },
                                            enabled = m.role != "admin"
                                        ) { Text("Админ", style = MaterialTheme.typography.labelSmall) }
                                        TextButton(
                                            onClick = {
                                                scope.launch {
                                                    val session = SupabaseClient.client.auth.currentSessionOrNull()
                                                        ?: return@launch
                                                    TeamsRepository.updateMemberRole(
                                                        team.id, m.userId, "member", session.accessToken
                                                    ).onSuccess {
                                                        TeamsRepository.getMembers(team.id, session.accessToken)
                                                            .onSuccess { list ->
                                                                members = list.sortedBy { it.joinedAt }
                                                            }
                                                    }.onFailure { e ->
                                                        error = e.message
                                                    }
                                                }
                                            },
                                            enabled = m.role != "member"
                                        ) { Text("Участник", style = MaterialTheme.typography.labelSmall) }
                                        TextButton(
                                            onClick = { removeMemberTarget = m },
                                            colors = ButtonDefaults.textButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error
                                            )
                                        ) { Text("Удалить", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        TeamScreenSection(
            title = "Встречи и брони",
            subtitle = "Командные бронирования по расписанию"
        ) {
            if (teamMeetings.isEmpty()) {
                Text(
                    text = "Нет запланированных встреч с привязкой к команде. Создайте бронь через кнопку выше.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val zoneMeet = ZoneId.systemDefault()
                val fmtMeet = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
                teamMeetings.forEach { meet ->
                    val locName = meetingLocById[meet.locationId]?.name ?: meet.locationId
                    val roomName = meet.roomId?.let { meetingRoomById[it]?.name } ?: "комната"
                    val start = runCatching {
                        Instant.parse(meet.startsAt).atZone(zoneMeet).toLocalDateTime().format(fmtMeet)
                    }.getOrElse { meet.startsAt.take(16) }
                    val end = runCatching {
                        Instant.parse(meet.endsAt).atZone(zoneMeet).toLocalDateTime().format(fmtMeet)
                    }.getOrElse { meet.endsAt.take(16) }
                    val meetEnd = runCatching { Instant.parse(meet.endsAt) }.getOrNull()
                    val meetPast = meetEnd?.isBefore(Instant.now()) == true
                    val meetCancelled = meet.status == "cancelled" || meet.cancelledAt != null
                    val meetStarts = runCatching { Instant.parse(meet.startsAt) }.getOrNull()
                    val canCancelThisMeeting = canModerateTeamBookings &&
                        !meetPast && !meetCancelled &&
                        meetStarts != null && Instant.now().isBefore(meetStarts)
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "$start — $end",
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (!meet.teamId.isNullOrBlank()) {
                                Text(
                                    text = "Командная бронь",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Text(
                                "$locName · $roomName",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (meet.totalPriceMinor != null) {
                                Text(
                                    text = "Сумма: ${BookingPricing.formatMinor(meet.totalPriceMinor, meet.currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            if (canCancelThisMeeting) {
                                OutlinedButton(onClick = { teamMeetCancelTarget = meet }) {
                                    Text("Отменить бронь")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamBookingDialog(
    teamId: String,
    teamName: String,
    onDismiss: () -> Unit,
    onBookingCreated: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()

    var locations by remember { mutableStateOf<List<com.example.coworking.supabase.LocationRow>>(emptyList()) }
    var rooms by remember { mutableStateOf<List<com.example.coworking.supabase.RoomRow>>(emptyList()) }
    var selectedLocation by remember { mutableStateOf<com.example.coworking.supabase.LocationRow?>(null) }
    var selectedRoom by remember { mutableStateOf<com.example.coworking.supabase.RoomRow?>(null) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    val locForSlots = selectedLocation
    val slots = remember(
        locForSlots?.id,
        locForSlots?.slotDurationMinutes,
        locForSlots?.workTimeStart,
        locForSlots?.workTimeEnd,
        locForSlots?.workDaysMask,
        selectedDate
    ) {
        val l = locForSlots ?: return@remember emptyList()
        LocationSchedule.buildDaySlotsForDate(l, selectedDate)
    }
    val slotStepLabel = remember(locForSlots?.slotDurationMinutes) {
        formatSlotStepRu(locForSlots?.slotDurationMinutes ?: 120)
    }
    var selectedSlotRange by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var roomBookingsForDay by remember { mutableStateOf<List<BookingRow>>(emptyList()) }
    var roomBookingsLoading by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showLocationPicker by remember { mutableStateOf(false) }
    var locationSearch by remember { mutableStateOf("") }
    var showRoomPicker by remember { mutableStateOf(false) }
    var roomSearch by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        error = null
        val session = SupabaseClient.client.auth.currentSessionOrNull()
        if (session == null) {
            loading = false
            error = "Нет сессии. Войдите в аккаунт."
            return@LaunchedEffect
        }
        val token = session.accessToken
        LocationsRepository.getPublishedLocations(token)
            .onSuccess { list ->
                locations = list
                selectedLocation = list.firstOrNull()
            }
            .onFailure { e ->
                error = e.message ?: "Ошибка загрузки локаций"
            }
        selectedLocation?.let { loc ->
            RoomsRepository.getRoomsByLocation(loc.id, token)
                .onSuccess { r -> rooms = r; selectedRoom = r.firstOrNull() }
                .onFailure { rooms = emptyList() }
        }
        loading = false
    }

    // загрузка бронирований комнаты на выбранный день
    LaunchedEffect(selectedRoom?.id, selectedDate) {
        val room = selectedRoom ?: return@LaunchedEffect
        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
        roomBookingsLoading = true
        val token = session.accessToken
        val dayStart = selectedDate.atStartOfDay(zone).toInstant()
        val dayEnd = selectedDate.plusDays(1).atStartOfDay(zone).toInstant()
        BookingsRepository.getRoomOverlapping(room.id, dayStart, dayEnd, token)
            .onSuccess { list -> roomBookingsForDay = list }
            .onFailure { roomBookingsForDay = emptyList() }
        roomBookingsLoading = false
    }

    LaunchedEffect(
        selectedLocation?.id,
        selectedLocation?.slotDurationMinutes,
        selectedLocation?.workTimeStart,
        selectedLocation?.workTimeEnd,
        selectedLocation?.workDaysMask,
        selectedDate
    ) {
        selectedSlotRange = null
    }

    fun isRoomSlotOccupied(index: Int): Boolean {
        if (index !in slots.indices) return true
        val room = selectedRoom ?: return true
        val (slotStart, slotEnd) = slots[index]
        if (LocationSchedule.isSlotPast(selectedDate, zone, slotStart, slotEnd)) return true
        // любая бронь комнаты, пересекающая слот по времени (сетка могла смениться — индексы не важны)
        return roomBookingsForDay.any { b ->
            b.roomId == room.id &&
                LocationSchedule.bookingOverlapsSlotHalfOpen(
                    selectedDate, zone, b.startsAt, b.endsAt, slotStart, slotEnd
                )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Бронирование для команды $teamName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (error != null) {
                    Text(
                        text = error!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text("Локация", style = MaterialTheme.typography.labelMedium)
                if (locations.isEmpty()) {
                    Text("Нет доступных локаций", style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedButton(onClick = { showLocationPicker = true }) {
                        Text(selectedLocation?.name ?: "Выбрать")
                    }
                }
                selectedLocation?.let { loc ->
                    LocationSchedule.formatWorkScheduleLine(
                        loc.workTimeStart,
                        loc.workTimeEnd,
                        loc.workDaysMask
                    )?.let { wh ->
                        Text(
                            text = "График: $wh · слоты по ${formatSlotStepRu(loc.slotDurationMinutes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text("Комната", style = MaterialTheme.typography.labelMedium)
                if (rooms.isEmpty()) {
                    Text("Нет комнат для выбранной локации", style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedButton(onClick = { showRoomPicker = true }) {
                        Text(selectedRoom?.name ?: "Выбрать")
                    }
                }
                selectedRoom?.let { r ->
                    if (RoomTypes.isOpenSpace(r.roomType)) {
                        Text(
                            text = "Опенспейс: оценка суммы — тариф × время × ${r.capacity} мест (вместимость комнаты).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text("Дата", style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = {
                    showBookingDatePicker(context, selectedDate) { d ->
                        selectedDate = d
                        selectedSlotRange = null
                    }
                }) {
                    Text(selectedDate.format(dateFormat))
                }

                Text("Окна по $slotStepLabel", style = MaterialTheme.typography.labelMedium)
                if (slots.isEmpty()) {
                    Text(
                        emptySlotsMessage(
                            locForSlots?.workDaysMask ?: LocationWorkDays.ALL_DAYS_MASK,
                            selectedDate,
                            locForSlots?.workTimeStart,
                            locForSlots?.workTimeEnd
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (roomBookingsLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                } else {
                    val (rangeStart, rangeEnd) = selectedSlotRange ?: (null to null)
                    SlotTimesGrid(slots = slots) { index, start, end ->
                        val s = rangeStart
                        val e = rangeEnd
                        val occupied = isRoomSlotOccupied(index)
                        val selected = !occupied && slotIndexInInclusiveRange(index, s, e)
                        FilterChip(
                            selected = selected,
                            enabled = !occupied,
                            onClick = {
                                if (occupied) return@FilterChip
                                when {
                                    s == null || e == null -> selectedSlotRange = index to index
                                    slotIndexInInclusiveRange(index, s, e) -> selectedSlotRange = index to index
                                    s != null && e != null && index == minOf(s, e) - 1 ->
                                        selectedSlotRange = index to maxOf(s, e)
                                    s != null && e != null && index == maxOf(s, e) + 1 ->
                                        selectedSlotRange = minOf(s, e) to index
                                    else -> selectedSlotRange = index to index
                                }
                            },
                            label = { Text("${start.toString().take(5)}–${end.toString().take(5)}") },
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
                val estimateLine = remember(
                    selectedSlotRange,
                    selectedRoom,
                    selectedLocation,
                    slots,
                    selectedDate,
                    zone
                ) {
                    teamBookingSelectionEstimateText(
                        zone,
                        selectedDate,
                        slots,
                        selectedSlotRange,
                        selectedRoom,
                        selectedLocation
                    )
                }
                if (!estimateLine.isNullOrBlank()) {
                    Text(
                        text = estimateLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    error = null
                    val room = selectedRoom ?: run {
                        error = "Выберите комнату"
                        return@Button
                    }
                    val range = selectedSlotRange ?: run {
                        error = "Выберите хотя бы одно окно"
                        return@Button
                    }
                    scope.launch {
                        val session = SupabaseClient.client.auth.currentSessionOrNull()
                        if (session == null) {
                            error = "Нет сессии. Войдите в аккаунт."
                            return@launch
                        }
                        val token = session.accessToken
                        val userId = AuthHelper.extractUserIdFromAccessToken(token)
                        if (userId == null) {
                            error = "Не удалось определить пользователя. Войдите заново."
                            return@launch
                        }
                        val (lo, hi) = normalizedSlotRangeIndices(range) ?: run {
                            error = "Некорректный выбор окон."
                            return@launch
                        }
                        if (lo !in slots.indices || hi !in slots.indices) {
                            error = "Некорректный выбор окон. Обновите дату или локацию."
                            return@launch
                        }
                        val (slotStart, _) = slots[lo]
                        val (_, slotEnd) = slots[hi]
                        if (bookingRangeInPast(selectedDate, zone, slotStart, slotEnd)) {
                            error = "Нельзя забронировать прошедшее время."
                            return@launch
                        }
                        val startInstant =
                            selectedDate.atTime(slotStart).atZone(zone).toInstant()
                        val endInstant =
                            selectedDate.atTime(slotEnd).atZone(zone).toInstant()

                        val overlapping = withContext(Dispatchers.IO) {
                            BookingsRepository.getRoomOverlapping(
                                roomId = room.id,
                                start = startInstant,
                                end = endInstant,
                                accessToken = token
                            )
                        }
                        overlapping.onSuccess { list ->
                            if (list.isNotEmpty()) {
                                error = "На выбранное время комната уже забронирована."
                                return@launch
                            }
                        }.onFailure { e ->
                            error = e.message ?: "Ошибка проверки занятости комнаты"
                            return@launch
                        }

                        val loc = selectedLocation ?: return@launch
                        val hourly = BookingPricing.hourlyMinor(room, loc.priceHourMinor)
                        val bookingCurrency = BookingPricing.currency(room, loc.currency)
                        var totalMinor = BookingPricing.totalMinorFromHourly(
                            hourly,
                            startInstant,
                            endInstant
                        )
                        if (RoomTypes.isOpenSpace(room.roomType) && totalMinor != null) {
                            val seatCount = room.capacity.coerceAtLeast(1)
                            totalMinor = totalMinor * seatCount
                        }
                        val createResult = withContext(Dispatchers.IO) {
                            BookingsRepository.create(
                                userId = userId,
                                locationId = room.locationId,
                                roomId = room.id,
                                seatId = null,
                                startsAt = startInstant,
                                endsAt = endInstant,
                                accessToken = token,
                                teamId = teamId,
                                totalPriceMinor = totalMinor,
                                currency = bookingCurrency
                            )
                        }
                        createResult.onSuccess { booking ->
                            NotificationPrefs.addKnownTeamBookings(
                                context.applicationContext,
                                listOf(booking.id)
                            )
                            ReminderScheduler.runOnce(context.applicationContext)
                            onBookingCreated()
                            onDismiss()
                        }.onFailure { e ->
                            error = e.message ?: "Ошибка создания брони"
                        }
                    }
                }
            ) {
                Text("Забронировать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )

    if (showLocationPicker) {
        val filteredLocations = locations.filter { loc ->
            val query = locationSearch.trim()
            if (query.isEmpty()) {
                true
            } else {
                loc.name.contains(query, ignoreCase = true) ||
                    loc.city.contains(query, ignoreCase = true) ||
                    loc.address.contains(query, ignoreCase = true)
            }
        }

        AlertDialog(
            onDismissRequest = { showLocationPicker = false },
            title = { Text("Выбор локации") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = locationSearch,
                        onValueChange = { locationSearch = it },
                        label = { Text("Поиск по названию, городу или адресу") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (filteredLocations.isEmpty()) {
                        Text(
                            text = "Ничего не найдено",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredLocations) { loc ->
                                AppCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedLocation = loc
                                            selectedRoom = null
                                            selectedSlotRange = null
                                            roomBookingsForDay = emptyList()
                                            scope.launch {
                                                val session = SupabaseClient.client.auth.currentSessionOrNull()
                                                val token = session?.accessToken ?: return@launch
                                                RoomsRepository.getRoomsByLocation(loc.id, token)
                                                    .onSuccess { r ->
                                                        rooms = r
                                                        selectedRoom = r.firstOrNull()
                                                    }
                                                    .onFailure { rooms = emptyList() }
                                            }
                                            showLocationPicker = false
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = loc.name,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "${loc.city}, ${loc.address}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLocationPicker = false }) {
                    Text("Закрыть")
                }
            },
            dismissButton = {}
        )
    }

    if (showRoomPicker) {
        val filteredRooms = rooms.filter { room ->
            val query = roomSearch.trim()
            if (query.isEmpty()) {
                true
            } else {
                room.name.contains(query, ignoreCase = true) ||
                    room.roomType.contains(query, ignoreCase = true)
            }
        }

        AlertDialog(
            onDismissRequest = { showRoomPicker = false },
            title = { Text("Выбор комнаты") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = roomSearch,
                        onValueChange = { roomSearch = it },
                        label = { Text("Поиск по названию или типу") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (filteredRooms.isEmpty()) {
                        Text(
                            text = "Ничего не найдено",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredRooms) { room ->
                                AppCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedRoom = room
                                            selectedSlotRange = null
                                            roomBookingsForDay = emptyList()
                                            showRoomPicker = false
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppPhotoThumb(
                                            url = room.photoUrl,
                                            modifier = Modifier.size(48.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                        Text(
                                            text = room.name,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "${room.roomType}, мест: ${room.capacity}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRoomPicker = false }) {
                    Text("Закрыть")
                }
            },
            dismissButton = {}
        )
    }
}

@Composable
private fun ProfileTabContent(
    onSignOut: () -> Unit,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    var profile by remember { mutableStateOf<UserProfileRow?>(null) }
    var fullNameInput by remember { mutableStateOf("") }
    var saveMessage by remember { mutableStateOf<String?>(null) }

    var teamsCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        loading = true
        error = null
        saveMessage = null

        val session = SupabaseClient.client.auth.currentSessionOrNull()
        if (session == null) {
            loading = false
            error = "Нет сессии. Войдите в аккаунт."
            return@LaunchedEffect
        }
        val token = session.accessToken
        val userId = AuthHelper.extractUserIdFromAccessToken(token)
        if (userId == null) {
            loading = false
            error = "Не удалось определить пользователя. Войдите заново."
            return@LaunchedEffect
        }

        UsersRepository.getById(userId, token)
            .onSuccess { row ->
                profile = row
                fullNameInput = row?.fullName.orEmpty()
            }
            .onFailure { e ->
                error = e.message ?: "Ошибка загрузки профиля"
            }

        TeamsRepository.getTeamsForUser(userId, token)
            .onSuccess { list -> teamsCount = list.size }
            .onFailure { teamsCount = null }

        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Профиль",
            style = MaterialTheme.typography.headlineMedium
        )

        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }

        if (error != null) {
        Text(
                text = error!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Оформление", style = MaterialTheme.typography.titleMedium)
                ThemeModePicker(
                    selected = themeMode,
                    onSelect = onThemeModeChange
                )
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Аккаунт", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Email: ${profile?.email ?: "-"}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Роль: ${profile?.role ?: "-"}",
                    style = MaterialTheme.typography.bodyMedium
                )
                profile?.createdAt?.takeIf { it.length >= 10 }?.let { created ->
                    Text(
                        text = "Создан: ${created.take(10)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Профиль", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = fullNameInput,
                    onValueChange = { fullNameInput = it },
                    label = { Text("Имя (full_name)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (saveMessage != null) {
                    Text(
                        text = saveMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Button(
                    onClick = {
                        saveMessage = null
                        error = null
                        scope.launch {
                            val session = SupabaseClient.client.auth.currentSessionOrNull()
                            if (session == null) {
                                error = "Нет сессии. Войдите в аккаунт."
                                return@launch
                            }
                            val token = session.accessToken
                            val userId = AuthHelper.extractUserIdFromAccessToken(token)
                            if (userId == null) {
                                error = "Не удалось определить пользователя. Войдите заново."
                                return@launch
                            }
                            UsersRepository.updateFullName(userId, fullNameInput, token)
                                .onSuccess {
                                    profile = profile?.copy(fullName = fullNameInput.trim())
                                    saveMessage = "Сохранено"
                                }
                                .onFailure { e ->
                                    error = e.message ?: "Ошибка сохранения"
                                }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Сохранить")
                }
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Статистика", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Команд: ${teamsCount?.toString() ?: "-"}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Выйти из аккаунта")
        }
    }
}

@Composable
internal fun LocationDetailsContent(
    location: LocationUi,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var rooms by remember { mutableStateOf<List<com.example.coworking.supabase.RoomRow>>(emptyList()) }
    var selectedRoom by remember { mutableStateOf<com.example.coworking.supabase.RoomRow?>(null) }
    var roomSeats by remember { mutableStateOf<List<SeatInfo>>(emptyList()) }

    BackHandler(selectedRoom == null) { onBack() }
    BackHandler(selectedRoom != null) { selectedRoom = null }

    LaunchedEffect(location.id) {
        selectedRoom = null
        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
        val uid = AuthHelper.extractUserIdFromAccessToken(session.accessToken)
        if (uid != null) {
            LocationRecentRepository.touch(uid, location.id, session.accessToken)
        }
        RoomsRepository.getRoomsByLocation(location.id, session.accessToken)
            .onSuccess { rooms = it }
            .onFailure { rooms = emptyList() }
    }

    LaunchedEffect(selectedRoom?.id) {
        if (selectedRoom == null) {
            roomSeats = emptyList()
            return@LaunchedEffect
        }
        if (!RoomTypes.isOpenSpace(selectedRoom!!.roomType)) {
            roomSeats = emptyList()
            return@LaunchedEffect
        }
        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
        SeatsRepository.getByRoomId(selectedRoom!!.id, session.accessToken)
            .onSuccess { list ->
                roomSeats = list.map { s ->
                    SeatInfo(s.id, s.x, s.y, s.rotation.coerceIn(0, 3), s.isDoor, s.label)
                }
            }
            .onFailure { roomSeats = emptyList() }
    }

    if (selectedRoom != null) {
        RoomDetailContent(
            room = selectedRoom!!,
            location = location,
            seats = roomSeats,
            onBack = { selectedRoom = null }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("← Назад к списку")
        }
        AppPhotoBanner(url = location.photoUrl, height = 180.dp)
        Text(
            text = location.name,
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = location.city,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = location.address,
            style = MaterialTheme.typography.bodyMedium
        )
        LocationSchedule.formatWorkScheduleLine(
            location.workTimeStart,
            location.workTimeEnd,
            location.workDaysMask
        )?.let { wh ->
            Text(
                text = "График: $wh",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!location.priceDisplay.isNullOrBlank()) {
            Text(
                text = location.priceDisplay!!,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        Text(
            text = location.fullDescription,
            style = MaterialTheme.typography.bodyLarge
        )
        OutlinedButton(
            onClick = {
                val query = Uri.encode("${location.address}, ${location.city}")
                val geoUri = Uri.parse("geo:0,0?q=$query")
                val mapIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                    setPackage("com.google.android.apps.maps")
                }
                if (mapIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(mapIntent)
                } else {
                    val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$query")
                    context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
                }
            }
        ) {
            Text("Открыть на карте")
        }

        Text(
            text = "Комнаты",
            style = MaterialTheme.typography.titleMedium
        )
        if (rooms.isEmpty()) {
            Text(
                text = "Нет доступных комнат",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            rooms.forEach { room ->
                AppCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedRoom = room }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!room.photoUrl.isNullOrBlank()) {
                            AppPhotoThumb(
                                url = room.photoUrl,
                                modifier = Modifier.size(72.dp)
                            )
                        } else {
                            Surface(
                                modifier = Modifier.size(72.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.Image,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = room.name,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Вместимость: ${room.capacity} · ${RoomTypes.labelRu(room.roomType)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "План →",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private fun formatSlotStepRu(slotMinutes: Int): String {
    val m = slotMinutes.coerceIn(15, 480)
    return if (m % 60 == 0) "${m / 60} ч" else "$m мин"
}

/** Безопасно: в Kotlin `a..b` при a > b бросает исключение. */
private fun slotIndexInInclusiveRange(index: Int, rangeStart: Int?, rangeEnd: Int?): Boolean {
    if (rangeStart == null || rangeEnd == null) return false
    val lo = minOf(rangeStart, rangeEnd)
    val hi = maxOf(rangeStart, rangeEnd)
    return index in lo..hi
}

private fun normalizedSlotRangeIndices(range: Pair<Int, Int>?): Pair<Int, Int>? {
    if (range == null) return null
    val (a, b) = range
    val lo = minOf(a, b)
    val hi = maxOf(a, b)
    return lo to hi
}

private fun teamBookingSelectionEstimateText(
    zone: ZoneId,
    selectedDate: LocalDate,
    slots: List<Pair<LocalTime, LocalTime>>,
    selectedSlotRange: Pair<Int, Int>?,
    room: com.example.coworking.supabase.RoomRow?,
    loc: com.example.coworking.supabase.LocationRow?
): String? {
    if (room == null || loc == null || selectedSlotRange == null || slots.isEmpty()) return null
    val (lo, hi) = normalizedSlotRangeIndices(selectedSlotRange) ?: return null
    if (lo !in slots.indices || hi !in slots.indices) return null
    val (slotStart, _) = slots[lo]
    val (_, slotEnd) = slots[hi]
    val startInstant = selectedDate.atTime(slotStart).atZone(zone).toInstant()
    val endInstant = selectedDate.atTime(slotEnd).atZone(zone).toInstant()
    val hourly = BookingPricing.hourlyMinor(room, loc.priceHourMinor) ?: return "Тариф не задан — укажите цену у локации или комнаты."
    var total = BookingPricing.totalMinorFromHourly(hourly, startInstant, endInstant) ?: return null
    if (RoomTypes.isOpenSpace(room.roomType)) {
        total *= room.capacity.coerceAtLeast(1)
    }
    val cur = BookingPricing.currency(room, loc.currency)
    return "К оплате (оценка): ${BookingPricing.formatMinor(total, cur)}"
}

@Composable
private fun SlotTimesGrid(
    slots: List<Pair<LocalTime, LocalTime>>,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int, start: LocalTime, end: LocalTime) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 102.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(300.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(
            count = slots.size,
            key = { i -> i }
        ) { index ->
            val (start, end) = slots[index]
            itemContent(index, start, end)
        }
    }
}

private fun wholeRoomDescriptionRu(roomType: String): String =
    when (RoomTypes.normalize(roomType)) {
        RoomTypes.MEETING_ROOM ->
            "Переговорная комната: без выбора места на плане. Выберите дату и один или несколько подряд идущих слотов времени — комната резервируется целиком на этот интервал."
        else ->
            "Комната резервируется целиком: выберите дату и один или несколько подряд идущих слотов времени."
    }

@Composable
private fun RoomDetailContent(
    room: com.example.coworking.supabase.RoomRow,
    location: LocationUi,
    seats: List<SeatInfo>,
    onBack: () -> Unit
) {
    val locationId = location.id
    val isOpen = RoomTypes.isOpenSpace(room.roomType)
    val hourly = BookingPricing.hourlyMinor(room, location.priceHourMinor)
    val bookingCurrency = BookingPricing.currency(room, location.currency)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val displayShape = remember(room.id, room.shape, room.lengthM, room.widthM) {
        val raw = room.shape?.takeIf { it.size >= 2 }
        if (raw == null) RoomPlanSpace.defaultRectangleShapeMeters(room.lengthM, room.widthM)
        else RoomPlanSpace.migratePolygonToMetersIfNeeded(raw, room.lengthM, room.widthM)
    }
    val displaySeats = remember(room.id, seats, room.lengthM, room.widthM) {
        RoomPlanSpace.migrateSeatsToMetersIfNeeded(seats, room.lengthM, room.widthM)
    }
    val zone = ZoneId.systemDefault()
    var selectedSeatId by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now()
    var selectedDate by remember(selectedSeatId) { mutableStateOf(today) }
    var bookingsForDay by remember { mutableStateOf<List<BookingRow>>(emptyList()) }
    var roomBookingsForDay by remember { mutableStateOf<List<BookingRow>>(emptyList()) }
    var bookingsLoading by remember { mutableStateOf(false) }
    var selectedSlotRange by remember(selectedSeatId, selectedDate) { mutableStateOf<Pair<Int, Int>?>(null) }
    var bookingError by remember { mutableStateOf<String?>(null) }
    var bookingSuccess by remember { mutableStateOf(false) }

    var showWholeRoomDialog by remember { mutableStateOf(false) }
    var wholeRoomDate by remember { mutableStateOf(today) }
    var wholeRoomSlotRange by remember(wholeRoomDate) { mutableStateOf<Pair<Int, Int>?>(null) }
    var roomBookingsWhole by remember { mutableStateOf<List<BookingRow>>(emptyList()) }
    var wholeRoomLoading by remember { mutableStateOf(false) }
    var wholeRoomError by remember { mutableStateOf<String?>(null) }
    var wholeRoomSuccess by remember { mutableStateOf(false) }
    BackHandler(showWholeRoomDialog) {
        showWholeRoomDialog = false
        wholeRoomError = null
        wholeRoomSuccess = false
    }
    BackHandler(selectedSeatId != null) {
        selectedSeatId = null
        bookingError = null
        bookingSuccess = false
    }

    LaunchedEffect(
        location.id,
        location.slotDurationMinutes,
        location.workTimeStart,
        location.workTimeEnd,
        location.workDaysMask,
        selectedDate,
        wholeRoomDate
    ) {
        selectedSlotRange = null
        wholeRoomSlotRange = null
    }

    val slotStepLabel = remember(location.slotDurationMinutes) { formatSlotStepRu(location.slotDurationMinutes) }
    val seatSlots = remember(
        location.id,
        location.slotDurationMinutes,
        location.workTimeStart,
        location.workTimeEnd,
        location.workDaysMask,
        selectedDate
    ) {
        LocationSchedule.buildDaySlotsForDateUi(
            location.workTimeStart,
            location.workTimeEnd,
            location.slotDurationMinutes,
            location.workDaysMask,
            selectedDate
        )
    }
    val wholeRoomSlots = remember(
        location.id,
        location.slotDurationMinutes,
        location.workTimeStart,
        location.workTimeEnd,
        location.workDaysMask,
        wholeRoomDate
    ) {
        LocationSchedule.buildDaySlotsForDateUi(
            location.workTimeStart,
            location.workTimeEnd,
            location.slotDurationMinutes,
            location.workDaysMask,
            wholeRoomDate
        )
    }

    LaunchedEffect(wholeRoomDate, showWholeRoomDialog) {
        if (!showWholeRoomDialog) return@LaunchedEffect
        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
        wholeRoomLoading = true
        val dayStart = wholeRoomDate.atStartOfDay(zone).toInstant()
        val dayEnd = wholeRoomDate.plusDays(1).atStartOfDay(zone).toInstant()
        val token = session.accessToken
        BookingsRepository.getRoomOverlapping(room.id, dayStart, dayEnd, token)
            .onSuccess { roomBookingsWhole = it }
            .onFailure { roomBookingsWhole = emptyList() }
        wholeRoomLoading = false
    }

    LaunchedEffect(selectedSeatId, selectedDate, isOpen) {
        if (!isOpen) return@LaunchedEffect
        val seatId = selectedSeatId ?: return@LaunchedEffect
        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
        bookingsLoading = true
        val dayStart = selectedDate.atStartOfDay(zone).toInstant()
        val dayEnd = selectedDate.plusDays(1).atStartOfDay(zone).toInstant()
        val token = session.accessToken
        BookingsRepository.getOverlapping(seatId, dayStart, dayEnd, token)
            .onSuccess { bookingsForDay = it }
            .onFailure { bookingsForDay = emptyList() }
        BookingsRepository.getRoomOverlapping(room.id, dayStart, dayEnd, token)
            .onSuccess { list -> roomBookingsForDay = list.filter { it.seatId == null } }
            .onFailure { roomBookingsForDay = emptyList() }
        bookingsLoading = false
    }

    fun isSlotOccupied(slotIndex: Int): Boolean {
        if (slotIndex !in seatSlots.indices) return true
        val (slotStart, slotEnd) = seatSlots[slotIndex]
        if (LocationSchedule.isSlotPast(selectedDate, zone, slotStart, slotEnd)) return true
        val seatOccupied = bookingsForDay.any { b ->
            LocationSchedule.bookingOverlapsSlotHalfOpen(
                selectedDate, zone, b.startsAt, b.endsAt, slotStart, slotEnd
            )
        }
        val roomOccupied = roomBookingsForDay.any { b ->
            LocationSchedule.bookingOverlapsSlotHalfOpen(
                selectedDate, zone, b.startsAt, b.endsAt, slotStart, slotEnd
            )
        }
        return seatOccupied || roomOccupied
    }

    fun isWholeRoomSlotOccupied(index: Int): Boolean {
        if (index !in wholeRoomSlots.indices) return true
        val (slotStart, slotEnd) = wholeRoomSlots[index]
        if (LocationSchedule.isSlotPast(wholeRoomDate, zone, slotStart, slotEnd)) return true
        return roomBookingsWhole.any { b ->
            b.roomId == room.id &&
                LocationSchedule.bookingOverlapsSlotHalfOpen(
                    wholeRoomDate, zone, b.startsAt, b.endsAt, slotStart, slotEnd
                )
        }
    }

    if (showWholeRoomDialog) {
        AlertDialog(
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(horizontal = 8.dp),
            onDismissRequest = {
                showWholeRoomDialog = false
                wholeRoomError = null
                wholeRoomSuccess = false
            },
            title = { Text("Резервирование комнаты") },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "${RoomTypes.labelRu(room.roomType)} · вместимость до ${room.capacity} чел. Стоимость — оценка по тарифу комнаты или локации; оплата может подтверждаться администратором.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (wholeRoomError != null) {
                        Text(
                            text = wholeRoomError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (wholeRoomSuccess) {
                        Text(
                            text = "Бронь создана.",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text("Дата", style = MaterialTheme.typography.labelMedium)
                        OutlinedButton(
                            onClick = {
                                showBookingDatePicker(context, wholeRoomDate) { d ->
                                    wholeRoomDate = d
                                    wholeRoomSlotRange = null
                                }
                            }
                        ) {
                            Text(wholeRoomDate.format(dateFormat))
                        }
                        Text("Окна по $slotStepLabel", style = MaterialTheme.typography.labelMedium)
                        if (wholeRoomSlots.isEmpty()) {
                            Text(
                                emptySlotsMessage(
                                    location.workDaysMask,
                                    wholeRoomDate,
                                    location.workTimeStart,
                                    location.workTimeEnd
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (wholeRoomLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        } else {
                            val (rangeStart, rangeEnd) = wholeRoomSlotRange ?: (null to null)
                            SlotTimesGrid(slots = wholeRoomSlots) { index, start, end ->
                                val occupied = isWholeRoomSlotOccupied(index)
                                val selected = slotIndexInInclusiveRange(index, rangeStart, rangeEnd)
                                val lo = if (rangeStart != null && rangeEnd != null) minOf(rangeStart, rangeEnd) else null
                                val hi = if (rangeStart != null && rangeEnd != null) maxOf(rangeStart, rangeEnd) else null
                                val canExtend = when {
                                    occupied -> false
                                    rangeStart == null || rangeEnd == null -> true
                                    lo != null && hi != null && (
                                        index == lo - 1 || index == hi + 1 || index in lo..hi
                                        ) -> true
                                    else -> false
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        if (occupied) return@FilterChip
                                        val s = rangeStart
                                        val e = rangeEnd
                                        when {
                                            s == null || e == null -> wholeRoomSlotRange = index to index
                                            slotIndexInInclusiveRange(index, s, e) -> wholeRoomSlotRange = index to index
                                            s != null && e != null && index == minOf(s, e) - 1 ->
                                                wholeRoomSlotRange = index to maxOf(s, e)
                                            s != null && e != null && index == maxOf(s, e) + 1 ->
                                                wholeRoomSlotRange = minOf(s, e) to index
                                            else -> wholeRoomSlotRange = index to index
                                        }
                                    },
                                    enabled = canExtend,
                                    label = { Text("${start.toString().take(5)}–${end.toString().take(5)}") },
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                        val wrRange = wholeRoomSlotRange?.let { normalizedSlotRangeIndices(it) }
                        if (wrRange != null) {
                            val (si, ei) = wrRange
                            if (si in wholeRoomSlots.indices && ei in wholeRoomSlots.indices) {
                                val (ws, _) = wholeRoomSlots[si]
                                val (_, we) = wholeRoomSlots[ei]
                                val st = wholeRoomDate.atTime(ws).atZone(zone).toInstant()
                                val en = wholeRoomDate.atTime(we).atZone(zone).toInstant()
                                val total = BookingPricing.totalMinorFromHourly(hourly, st, en)
                                Text(
                                    text = "К оплате (оценка): ${BookingPricing.formatMinor(total, bookingCurrency)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (wholeRoomSuccess) {
                    TextButton(onClick = {
                        showWholeRoomDialog = false
                        wholeRoomSuccess = false
                    }) { Text("Закрыть") }
                } else {
                    Button(
                        onClick = {
                            wholeRoomError = null
                            val range = wholeRoomSlotRange ?: run {
                                wholeRoomError = "Выберите хотя бы одно окно"
                                return@Button
                            }
                            val session = SupabaseClient.client.auth.currentSessionOrNull()
                            if (session == null) {
                                wholeRoomError = "Нет сессии. Войдите в аккаунт."
                                return@Button
                            }
                            val token = session.accessToken
                            val userId = AuthHelper.extractUserIdFromAccessToken(token)
                            if (userId == null) {
                                wholeRoomError = "Не удалось определить пользователя. Войдите заново."
                                return@Button
                            }
                            val (lo, hi) = normalizedSlotRangeIndices(range) ?: run {
                                wholeRoomError = "Некорректный выбор окон."
                                return@Button
                            }
                            if (lo !in wholeRoomSlots.indices || hi !in wholeRoomSlots.indices) {
                                wholeRoomError = "Некорректный выбор окон."
                                return@Button
                            }
                            val (slotStart, _) = wholeRoomSlots[lo]
                            val (_, slotEnd) = wholeRoomSlots[hi]
                            if (bookingRangeInPast(wholeRoomDate, zone, slotStart, slotEnd)) {
                                wholeRoomError = "Нельзя забронировать прошедшее время."
                                return@Button
                            }
                            val startInstant = wholeRoomDate.atTime(slotStart).atZone(zone).toInstant()
                            val endInstant = wholeRoomDate.atTime(slotEnd).atZone(zone).toInstant()
                            val totalMinor = BookingPricing.totalMinorFromHourly(hourly, startInstant, endInstant)
                            scope.launch {
                                val overlap = withContext(Dispatchers.IO) {
                                    BookingsRepository.getRoomOverlapping(room.id, startInstant, endInstant, token)
                                }
                                overlap.onSuccess { list ->
                                    if (list.isNotEmpty()) {
                                        wholeRoomError = "На это время комната уже занята."
                                        return@launch
                                    }
                                }.onFailure { e ->
                                    wholeRoomError = e.message ?: "Ошибка проверки"
                                    return@launch
                                }
                                val createResult = withContext(Dispatchers.IO) {
                                    BookingsRepository.create(
                                        userId = userId,
                                        locationId = locationId,
                                        roomId = room.id,
                                        seatId = null,
                                        startsAt = startInstant,
                                        endsAt = endInstant,
                                        accessToken = token,
                                        teamId = null,
                                        totalPriceMinor = totalMinor,
                                        currency = bookingCurrency
                                    )
                                }
                                createResult.onSuccess {
                                    wholeRoomSuccess = true
                                }.onFailure { e ->
                                    wholeRoomError = e.message ?: "Ошибка создания брони"
                                }
                            }
                        }
                    ) {
                        Text("Зарезервировать")
                    }
                }
            },
            dismissButton = if (wholeRoomSuccess) {
                null
            } else {
                {
                    TextButton(onClick = {
                        showWholeRoomDialog = false
                        wholeRoomError = null
                        wholeRoomSuccess = false
                    }) { Text("Отмена") }
                }
            }
        )
    }

    if (isOpen && selectedSeatId != null) {
        AlertDialog(
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(horizontal = 8.dp),
            onDismissRequest = {
                selectedSeatId = null
                bookingError = null
            },
            title = {
                val idx = displaySeats.filter { !it.isDoor }.indexOfFirst { it.id == selectedSeatId }
                val num = if (idx >= 0) idx + 1 else null
                Text(num?.let { "Резервирование места №$it" } ?: "Резервирование места")
            },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Комната: ${room.name}", style = MaterialTheme.typography.bodyMedium)
                    if (bookingError != null) {
                        Text(
                            text = bookingError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (bookingSuccess) {
                        Text(
                            text = "Место успешно зарезервировано.",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text("Дата", style = MaterialTheme.typography.labelMedium)
                        OutlinedButton(
                            onClick = {
                                showBookingDatePicker(context, selectedDate) { d ->
                                    selectedDate = d
                                    selectedSlotRange = null
                                }
                            }
                        ) {
                            Text(selectedDate.format(dateFormat))
                        }
                        Text("Окна по $slotStepLabel (выберите одно или несколько подряд)", style = MaterialTheme.typography.labelMedium)
                        if (seatSlots.isEmpty()) {
                            Text(
                                emptySlotsMessage(
                                    location.workDaysMask,
                                    selectedDate,
                                    location.workTimeStart,
                                    location.workTimeEnd
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (bookingsLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        } else {
                            val (rangeStart, rangeEnd) = selectedSlotRange ?: (null to null)
                            SlotTimesGrid(slots = seatSlots) { index, start, end ->
                                val occupied = isSlotOccupied(index)
                                val selected = slotIndexInInclusiveRange(index, rangeStart, rangeEnd)
                                val lo = if (rangeStart != null && rangeEnd != null) minOf(rangeStart, rangeEnd) else null
                                val hi = if (rangeStart != null && rangeEnd != null) maxOf(rangeStart, rangeEnd) else null
                                val canExtend = when {
                                    occupied -> false
                                    rangeStart == null || rangeEnd == null -> true
                                    lo != null && hi != null && (
                                        index == lo - 1 || index == hi + 1 || index in lo..hi
                                        ) -> true
                                    else -> false
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        if (occupied) return@FilterChip
                                        val s = rangeStart
                                        val e = rangeEnd
                                        when {
                                            s == null || e == null -> selectedSlotRange = index to index
                                            slotIndexInInclusiveRange(index, s, e) -> selectedSlotRange = index to index
                                            s != null && e != null && index == minOf(s, e) - 1 ->
                                                selectedSlotRange = index to maxOf(s, e)
                                            s != null && e != null && index == maxOf(s, e) + 1 ->
                                                selectedSlotRange = minOf(s, e) to index
                                            else -> selectedSlotRange = index to index
                                        }
                                    },
                                    enabled = canExtend,
                                    label = { Text("${start.toString().take(5)}–${end.toString().take(5)}") },
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                            val sr = selectedSlotRange?.let { normalizedSlotRangeIndices(it) }
                            if (sr != null) {
                                val (si, ei) = sr
                                if (si in seatSlots.indices && ei in seatSlots.indices) {
                                    val (slotStartFirst, _) = seatSlots[si]
                                    val (_, slotEndLast) = seatSlots[ei]
                                    val st = selectedDate.atTime(slotStartFirst).atZone(zone).toInstant()
                                    val en = selectedDate.atTime(slotEndLast).atZone(zone).toInstant()
                                    val total = BookingPricing.totalMinorFromHourly(hourly, st, en)
                                    Text(
                                        text = "К оплате (оценка): ${BookingPricing.formatMinor(total, bookingCurrency)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (bookingSuccess) {
                    TextButton(onClick = { selectedSeatId = null; bookingSuccess = false }) {
                        Text("Закрыть")
                    }
                } else {
                    Button(
                        onClick = {
                            bookingError = null
                            val range = selectedSlotRange ?: run {
                                bookingError = "Выберите хотя бы одно окно"
                                return@Button
                            }
                            val seatId = selectedSeatId!!
                            val session = SupabaseClient.client.auth.currentSessionOrNull()
                            if (session == null) {
                                bookingError = "Нет сессии. Войдите в аккаунт."
                                return@Button
                            }
                            val token = session.accessToken
                            val userId = AuthHelper.extractUserIdFromAccessToken(token)
                            if (userId == null) {
                                bookingError = "Не удалось определить пользователя из токена. Войдите заново."
                                return@Button
                            }
                            val (lo, hi) = normalizedSlotRangeIndices(range) ?: run {
                                bookingError = "Некорректный выбор окон."
                                return@Button
                            }
                            if (lo !in seatSlots.indices || hi !in seatSlots.indices) {
                                bookingError = "Некорректный выбор окон."
                                return@Button
                            }
                            val (slotStart, _) = seatSlots[lo]
                            val (_, slotEnd) = seatSlots[hi]
                            if (bookingRangeInPast(selectedDate, zone, slotStart, slotEnd)) {
                                bookingError = "Нельзя забронировать прошедшее время."
                                return@Button
                            }
                            val startInstant = selectedDate.atTime(slotStart).atZone(zone).toInstant()
                            val endInstant = selectedDate.atTime(slotEnd).atZone(zone).toInstant()
                            scope.launch {
                                val roomOverlap = withContext(Dispatchers.IO) {
                                    BookingsRepository.getRoomOverlapping(room.id, startInstant, endInstant, token)
                                }
                                roomOverlap.onSuccess { list ->
                                    val roomReserved = list.any { it.seatId == null }
                                    if (roomReserved) {
                                        bookingError = "На выбранное время комната забронирована целиком. Выберите другие окна или дату."
                                        return@launch
                                    }
                                }.onFailure { e ->
                                    bookingError = e.message ?: "Ошибка проверки занятости"
                                    return@launch
                                }
                                val overlapping = withContext(Dispatchers.IO) {
                                    BookingsRepository.getOverlapping(seatId, startInstant, endInstant, token)
                                }
                                overlapping.onSuccess { list ->
                                    if (list.isNotEmpty()) {
                                        bookingError = "Часть выбранного времени уже занята. Обновите дату или выберите другие окна."
                                    } else {
                                        val totalMinor = BookingPricing.totalMinorFromHourly(
                                            hourly,
                                            startInstant,
                                            endInstant
                                        )
                                        val createResult = withContext(Dispatchers.IO) {
                                            BookingsRepository.create(
                                                userId = userId,
                                                locationId = locationId,
                                                roomId = room.id,
                                                seatId = seatId,
                                                startsAt = startInstant,
                                                endsAt = endInstant,
                                                accessToken = token,
                                                totalPriceMinor = totalMinor,
                                                currency = bookingCurrency
                                            )
                                        }
                                        createResult.onSuccess { booking ->
                                            bookingSuccess = true
                                            // сразу помечаем слоты как занятые, добавив бронь в локальный список
                                            bookingsForDay = bookingsForDay + booking
                                        }.onFailure { e ->
                                            bookingError = e.message ?: "Ошибка создания брони"
                                        }
                                    }
                                }.onFailure { e ->
                                    bookingError = e.message ?: "Ошибка проверки занятости"
                                }
                            }
                        }
                    ) {
                        Text("Зарезервировать")
                    }
                }
            },
            dismissButton = if (bookingSuccess) {
                null
            } else {
                {
                    TextButton(onClick = { selectedSeatId = null; bookingError = null; bookingSuccess = false }) {
                        Text("Отмена")
                    }
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("← Назад к комнатам")
        }
        AppPhotoBanner(url = room.photoUrl, height = 200.dp)
        Text(
            text = room.name,
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = if (isOpen) {
                "Вместимость: ${room.capacity} · ${RoomTypes.labelRu(room.roomType)}. Нажмите на место на плане."
            } else {
                "${RoomTypes.labelRu(room.roomType)} · до ${room.capacity} чел."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LocationSchedule.formatWorkScheduleLine(
            location.workTimeStart,
            location.workTimeEnd,
            location.workDaysMask
        )?.let { wh ->
            Text(
                text = "Рабочие часы локации: $wh · окна брони по $slotStepLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isOpen) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "План зала",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val lm = room.lengthM.coerceAtLeast(0.1)
                        val wm = room.widthM.coerceAtLeast(0.1)
                        val ratio = (wm / lm).toFloat().coerceIn(0.28f, 3.2f)
                        val planHeight = (maxWidth * ratio).coerceIn(220.dp, 440.dp)
                        RoomPlanView(
                            lengthM = room.lengthM,
                            widthM = room.widthM,
                            seatWidthM = room.seatWidthM,
                            seatDepthM = room.seatDepthM,
                            doorWidthM = room.doorWidthM,
                            shape = displayShape,
                            seats = displaySeats,
                            selectedSeatId = selectedSeatId,
                            onSeatClick = { seatId -> selectedSeatId = seatId },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(planHeight),
                            minHeight = 180.dp
                        )
                    }
                    Text(
                        text = "Выберите место на схеме. Масштаб — щипок, сдвиг — перетаскивание двумя пальцами.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Text(
                text = wholeRoomDescriptionRu(room.roomType),
                style = MaterialTheme.typography.bodyLarge
            )
            Button(
                onClick = {
                    wholeRoomSlotRange = null
                    wholeRoomError = null
                    wholeRoomSuccess = false
                    showWholeRoomDialog = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Зарезервировать")
            }
        }
    }
}


