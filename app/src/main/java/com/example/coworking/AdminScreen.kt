package com.example.coworking

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.coworking.supabase.AdminRoomLoadStatRow
import com.example.coworking.supabase.AdminStatsRepository
import com.example.coworking.supabase.AdminTopLocationRow
import com.example.coworking.supabase.BookingPricing
import com.example.coworking.supabase.BookingRow
import com.example.coworking.supabase.BookingsRepository
import com.example.coworking.supabase.LocationRow
import com.example.coworking.supabase.LocationSchedule
import com.example.coworking.supabase.LocationWorkDays
import com.example.coworking.ui.WorkDaysSelector
import com.example.coworking.supabase.AuthHelper
import com.example.coworking.supabase.LocationsRepository
import com.example.coworking.supabase.RoomRow
import com.example.coworking.supabase.RoomsRepository
import com.example.coworking.supabase.RoomTypes
import com.example.coworking.supabase.SeatRow
import com.example.coworking.supabase.SeatSave
import com.example.coworking.supabase.SeatsRepository
import com.example.coworking.supabase.SupabaseClient
import com.example.coworking.ui.PolygonShapeEditor
import com.example.coworking.ui.RoomPlanSpace
import com.example.coworking.ui.SeatInfo
import com.example.coworking.ui.SimpleBarChart
import com.example.coworking.ui.theme.ThemeMode
import com.example.coworking.ui.theme.ThemeModePicker
import com.example.coworking.ui.components.AppCard
import com.example.coworking.ui.components.AppCardDefaults
import com.example.coworking.ui.components.AppPhotoBanner
import com.example.coworking.ui.components.AppPhotoThumb
import com.example.coworking.ui.AdminAdaptiveShell
import com.example.coworking.ui.AdminLocationEditorScreens
import com.example.coworking.ui.adminShowLocationMasterList
import com.example.coworking.ui.AdminLocationsMasterPane
import com.example.coworking.ui.AdminScreenTitle
import com.example.coworking.ui.AdminWideTwoColumns
import com.example.coworking.ui.adminPaneWidth
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val MAX_ROOM_SEATS = 100

/** Высота области списка локаций: ~3 карточки (превью 72dp + текст + статус/цена + отступы). */
private val AdminLocationListViewportHeight = 408.dp

private val adminBookingTimeFmt: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

private val adminDayDisplayFmt: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy")

private fun adminTimeToPg(raw: String, default: LocalTime): String {
    val t = LocationSchedule.parseTimeOrDefault(raw, default)
    return String.format("%02d:%02d:00", t.hour, t.minute)
}

private fun defaultSeatsForShape(
    shape: List<List<Double>>,
    capacity: Int,
    lengthM: Double,
    widthM: Double,
    seatHalfW: Double,
    seatHalfD: Double
): List<SeatInfo> =
    allCellCentersInPolygon(shape, lengthM, widthM, seatHalfW, seatHalfD)
        .take(capacity.coerceAtLeast(0).coerceAtMost(MAX_ROOM_SEATS))

private fun allCellCentersInPolygon(
    shape: List<List<Double>>,
    lengthM: Double,
    widthM: Double,
    seatHalfW: Double,
    seatHalfD: Double
): List<SeatInfo> {
    if (shape.size < 3) return emptyList()
    val L = RoomPlanSpace.clampDimensionM(lengthM)
    val W = RoomPlanSpace.clampDimensionM(widthM)
    val cells = mutableListOf<SeatInfo>()
    val step = RoomPlanSpace.DEFAULT_PLACE_GRID_STEP_M
    var x = step * 0.5
    while (x < L) {
        var y = step * 0.5
        while (y < W) {
            val probe = SeatInfo(x = x, y = y, rotation = 0)
            if (RoomPlanSpace.seatFullyInsidePolygon(probe, shape, seatHalfW, seatHalfD)) cells.add(probe)
            y += step
        }
        x += step
    }
    return cells
}

/** Секция формы админки: заголовок, подсказка, разделитель, поля в [AppCard]. */
@Composable
private fun AdminFormSection(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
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
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminScreen(
    onSignOut: () -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {}
) {
    var screen by remember { mutableStateOf("list") } // list | detail | create | edit | rooms | room_new | room_edit
    var selectedLocation by remember { mutableStateOf<LocationRow?>(null) }
    var selectedRoom by remember { mutableStateOf<RoomRow?>(null) }
    var locations by remember { mutableStateOf<List<LocationRow>>(emptyList()) }
    var rooms by remember { mutableStateOf<List<RoomRow>>(emptyList()) }
    var roomsLoading by remember { mutableStateOf(false) }
    var roomsError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var createIsPublished by remember { mutableStateOf(false) }
    var createPriceMinor by remember { mutableStateOf("") }
    var createCurrency by remember { mutableStateOf("BYN") }
    var createTariff by remember { mutableStateOf("") }
    var createSlotMinutes by remember { mutableStateOf(120) }
    var createWorkStart by remember { mutableStateOf("08:00") }
    var createWorkEnd by remember { mutableStateOf("22:00") }
    var createWorkDaysMask by remember { mutableStateOf(LocationWorkDays.WEEKDAYS_MASK) }
    var statsReloadKey by remember { mutableStateOf(0) }
    var paymentsReloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(refreshKey) {
        val user = SupabaseClient.client.auth.currentUserOrNull()
        val session = SupabaseClient.client.auth.currentSessionOrNull()
        if (user == null || session == null) {
            loadError = "Нет сессии"
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        loadError = null
        LocationsRepository.getLocationsByOwner(user.id, session.accessToken)
            .onSuccess { locations = it }
            .onFailure {         loadError = it.message }
        isLoading = false
    }

    LaunchedEffect(screen, selectedLocation?.id) {
        if (screen != "rooms") return@LaunchedEffect
        val loc = selectedLocation ?: return@LaunchedEffect
        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
        roomsLoading = true
        roomsError = null
        RoomsRepository.getRoomsByLocation(loc.id, session.accessToken)
            .onSuccess { rooms = it }
            .onFailure { roomsError = it.message }
        roomsLoading = false
    }

    var name by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var shortDescription by remember { mutableStateOf("") }
    var fullDescription by remember { mutableStateOf("") }
    var photoUrlField by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = screen != "list") {
        when (screen) {
            "stats", "payments", "settings" -> screen = "list"
            "detail" -> {
                screen = "list"
                selectedLocation = null
            }
            "create" -> screen = "list"
            "edit" -> screen = "detail"
            "rooms" -> screen = "detail"
            "room_new" -> screen = "rooms"
            "room_edit" -> {
                screen = "rooms"
                selectedRoom = null
            }
            else -> screen = "list"
        }
    }

    AdminAdaptiveShell(
        screen = screen,
        onNavigateLocations = {
            screen = if (selectedLocation != null) "detail" else "list"
            selectedRoom = null
        },
        onNavigateStats = {
            screen = "stats"
            statsReloadKey++
        },
        onNavigatePayments = {
            screen = "payments"
            paymentsReloadKey++
        },
        onNavigateSettings = { screen = "settings" },
        showMasterList = adminShowLocationMasterList(screen),
        masterList = {
            AdminLocationsMasterPane(
                locations = locations,
                selectedLocationId = selectedLocation?.id,
                isLoading = isLoading,
                loadError = loadError,
                onSelect = { loc ->
                    selectedLocation = loc
                    screen = "detail"
                },
                onCreate = {
                    name = ""
                    city = ""
                    address = ""
                    shortDescription = ""
                    fullDescription = ""
                    photoUrlField = ""
                    createIsPublished = false
                    createPriceMinor = ""
                    createCurrency = "BYN"
                    createTariff = ""
                    error = null
                    screen = "create"
                },
                locationCard = { loc, selected, onClick ->
                    AdminLocationListCard(loc = loc, selected = selected, onClick = onClick)
                }
            )
        }
    ) { isWide ->
        val isEditorFullscreen = isWide && screen in AdminLocationEditorScreens
        val showPaneBack = (!isWide && screen in setOf(
            "detail", "edit", "create", "rooms", "room_new", "room_edit"
        )) || isEditorFullscreen

    Column(
        modifier = Modifier.fillMaxSize(),
            horizontalAlignment = if (isWide) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isEditorFullscreen) {
                AdminScreenTitle(isWide = isWide)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = if (isWide) Alignment.Start else Alignment.CenterHorizontally
            ) {
        when (screen) {
            "stats" -> {
                var daysBack by remember { mutableStateOf("14") }
                var roomLoadRows by remember { mutableStateOf<List<AdminRoomLoadStatRow>>(emptyList()) }
                var topLocs by remember { mutableStateOf<List<AdminTopLocationRow>>(emptyList()) }
                var paidBookings by remember { mutableStateOf<List<BookingRow>>(emptyList()) }
                var pendingPayCount by remember { mutableStateOf<Long>(0L) }
                var stLoading by remember { mutableStateOf(false) }
                var stErr by remember { mutableStateOf<String?>(null) }

                LaunchedEffect(daysBack, statsReloadKey) {
                    val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
                    stLoading = true
                    stErr = null
                    val d = daysBack.toIntOrNull()?.coerceIn(1, 120) ?: 14
                    val to = LocalDate.now()
                    val from = to.minusDays(d.toLong())
                    AdminStatsRepository.roomLoadByDay(from, to, session.accessToken)
                        .onSuccess { roomLoadRows = it }
                        .onFailure { e ->
                            stErr = e.message
                            roomLoadRows = emptyList()
                        }
                    AdminStatsRepository.topLocations(12, session.accessToken)
                        .onSuccess { topLocs = it }
                        .onFailure { topLocs = emptyList() }

                    val locIds = locations.map { it.id }
                    val fromInstant = from.atStartOfDay(ZoneId.systemDefault()).toInstant()
                    val toInstant = to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant()
                    BookingsRepository.getPaidForOwner(locIds, fromInstant, toInstant, session.accessToken)
                        .onSuccess { paidBookings = it }
                        .onFailure { paidBookings = emptyList() }
                    BookingsRepository.getPendingPaymentForOwner(locIds, session.accessToken)
                        .onSuccess { list -> pendingPayCount = list.size.toLong() }
                        .onFailure { pendingPayCount = 0L }
                    stLoading = false
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (showPaneBack) {
                        TextButton(onClick = { screen = "list" }) {
                            Text("← Назад к локациям")
                        }
                    }
                Text(
                        text = "Статистика бронирований",
                    style = MaterialTheme.typography.titleMedium
                )
                    Text(
                        text = "Данные только по вашим локациям (RPC + RLS на стороне БД).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = daysBack,
                            onValueChange = { daysBack = it.filter { c -> c.isDigit() }.take(3) },
                            label = { Text("Глубина, дней") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { statsReloadKey++ }) {
                            Text("Обновить")
                        }
                    }
                    if (stErr != null) {
                        Text(
                            text = stErr!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                    if (stLoading) {
                        CircularProgressIndicator(Modifier.height(28.dp))
                    }

                    val totalBookings = roomLoadRows.sumOf { it.bookingCount }
                    val totalHours = roomLoadRows.sumOf { it.totalHours }.toFloat()
                    val avgHours = if (totalBookings > 0) (totalHours / totalBookings.toFloat()) else 0f
                    val revenueByCurrency = paidBookings
                        .groupBy { (it.currency ?: "").ifBlank { "?" } }
                        .mapValues { (_, rows) -> rows.sumOf { (it.totalPriceMinor ?: 0).toLong() } }
                    val revenueLine = if (revenueByCurrency.isEmpty()) {
                        "—"
                    } else {
                        revenueByCurrency.entries.joinToString { (cur, minor) ->
                            "%.2f %s".format(minor / 100.0, cur)
                        }
                    }
                    val busiestDay = roomLoadRows
                        .groupBy { it.statDate }
                        .mapValues { (_, rows) -> rows.sumOf { it.totalHours } }
                        .maxByOrNull { it.value }
                        ?.let { (day, hrs) -> "$day (%.1f ч)".format(hrs) }
                        ?: "—"

                    AdminWideTwoColumns(
                        isWide = isWide,
                        left = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Сводка", style = MaterialTheme.typography.labelLarge)
                                AppCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("Брони: $totalBookings", style = MaterialTheme.typography.bodyMedium)
                                        Text("Часы: %.1f".format(totalHours), style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            text = "Средняя длительность: %.2f ч".format(avgHours),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Выручка (paid): $revenueLine",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Ожидают оплаты: $pendingPayCount",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Самый загруженный день: $busiestDay",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        },
                        right = {
                            val byRoomHours = roomLoadRows
                                .groupBy { it.roomName }
                                .mapValues { (_, rows) -> rows.sumOf { it.totalHours }.toFloat() }
                                .toList()
                                .sortedByDescending { it.second }
                                .take(10)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Топ комнат по часам", style = MaterialTheme.typography.labelLarge)
                                if (byRoomHours.isEmpty() && !stLoading) {
                                    Text(
                                        text = "Нет данных.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    SimpleBarChart(
                                        items = byRoomHours,
                                        modifier = Modifier.fillMaxWidth(),
                                        barColor = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    )

                    val byDay = roomLoadRows.groupBy { it.statDate }
                        .mapValues { (_, rows) -> rows.sumOf { it.totalHours }.toFloat() }
                        .toList()
                        .sortedBy { it.first }
                    val topPairs = topLocs.map { it.locationName to it.bookingCount.toFloat() }
                    AdminWideTwoColumns(
                        isWide = isWide,
                        left = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Загрузка комнат по дням (суммарные часы броней)",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                if (byDay.isEmpty() && !stLoading) {
                                    Text(
                                        text = "Нет данных за период.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                } else {
                                    SimpleBarChart(
                                        items = byDay.map { it.first to it.second },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        },
                        right = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Топ локаций по числу активных броней",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                if (topPairs.isEmpty() && !stLoading) {
                                    Text(
                                        text = "Нет данных.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    SimpleBarChart(
                                        items = topPairs,
                                        modifier = Modifier.fillMaxWidth(),
                                        barColor = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                    )
                }
            }
            "payments" -> {
                var pendingBookings by remember { mutableStateOf<List<BookingRow>>(emptyList()) }
                var payLoading by remember { mutableStateOf(false) }
                var payErr by remember { mutableStateOf<String?>(null) }
                var roomNamesPay by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
                var rejectTarget by remember { mutableStateOf<BookingRow?>(null) }
                var rejectReason by remember { mutableStateOf("") }

                LaunchedEffect(screen, paymentsReloadKey, locations) {
                    if (screen != "payments") return@LaunchedEffect
                    val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
                    payLoading = true
                    payErr = null
                    val locIds = locations.map { it.id }
                    BookingsRepository.getPendingPaymentForOwner(locIds, session.accessToken)
                        .onSuccess { list ->
                            pendingBookings = list
                            val roomIds = list.mapNotNull { it.roomId }.distinct()
                            if (roomIds.isNotEmpty()) {
                                RoomsRepository.getByIds(roomIds, session.accessToken)
                                    .onSuccess { rows ->
                                        roomNamesPay = rows.associate { it.id to it.name }
                                    }
                            } else {
                                roomNamesPay = emptyMap()
                            }
                        }
                        .onFailure { e ->
                            payErr = e.message
                            pendingBookings = emptyList()
                        }
                    payLoading = false
                }

                if (rejectTarget != null) {
                    AlertDialog(
                        onDismissRequest = { rejectTarget = null; rejectReason = "" },
                        title = { Text("Отклонить оплату") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Бронь будет отменена, слот освободится.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedTextField(
                                    value = rejectReason,
                                    onValueChange = { rejectReason = it },
                                    label = { Text("Причина (необязательно)") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    val b = rejectTarget ?: return@Button
                                    scope.launch {
                                        val session = SupabaseClient.client.auth.currentSessionOrNull()
                                            ?: return@launch
                                        BookingsRepository.rejectPayment(
                                            b.id,
                                            rejectReason.ifBlank { null },
                                            session.accessToken
                                        ).onSuccess {
                                            pendingBookings = pendingBookings.filter { it.id != b.id }
                                            rejectTarget = null
                                            rejectReason = ""
                                        }.onFailure { e ->
                                            payErr = e.message
                                        }
                                    }
                                }
                            ) { Text("Отклонить") }
                        },
                        dismissButton = {
                            TextButton(onClick = { rejectTarget = null; rejectReason = "" }) {
                                Text("Назад")
                            }
                        }
                    )
                }

                Column(
                        modifier = Modifier
                            .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (showPaneBack) {
                        TextButton(onClick = { screen = "list" }) {
                            Text("← Назад к локациям")
                        }
                    }
                    Text(
                        text = "Ожидают оплаты",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Клиент создаёт бронь со статусом «ожидает оплаты». После оплаты вне приложения подтвердите или отклоните.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { paymentsReloadKey++ }) {
                        Text("Обновить список")
                    }
                    if (payErr != null) {
                        Text(
                            text = payErr!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (payLoading) {
                        CircularProgressIndicator(Modifier.height(28.dp))
                    } else if (pendingBookings.isEmpty()) {
                        Text(
                            text = "Нет броней, ожидающих подтверждения оплаты.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        pendingBookings.forEach { b ->
                            val zone = ZoneId.systemDefault()
                            val start = Instant.parse(b.startsAt).atZone(zone).toLocalDateTime()
                            val end = Instant.parse(b.endsAt).atZone(zone).toLocalDateTime()
                            val locName = locations.find { it.id == b.locationId }?.name ?: b.locationId
                            AppCard(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = locName,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${start.format(adminBookingTimeFmt)} — ${end.format(adminBookingTimeFmt)}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (b.totalPriceMinor != null) {
                                        Text(
                                            text = "Сумма: ${BookingPricing.formatMinor(b.totalPriceMinor, b.currency)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                    Text(
                                        text = "Комната: ${b.roomId?.let { roomNamesPay[it] ?: it } ?: "—"} · пользователь: ${b.userId.take(8)}…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    val session = SupabaseClient.client.auth.currentSessionOrNull()
                                                        ?: return@launch
                                                    BookingsRepository.confirmPayment(b.id, session.accessToken)
                                                        .onSuccess {
                                                            pendingBookings =
                                                                pendingBookings.filter { it.id != b.id }
                                                        }
                                                        .onFailure { e -> payErr = e.message }
                                                }
                                            }
                                        ) {
                                            Text("Оплата получена")
                                        }
                                        OutlinedButton(onClick = { rejectTarget = b }) {
                                            Text("Отклонить")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "settings" -> {
                Column(
                                modifier = Modifier
                        .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Настройки",
                        style = MaterialTheme.typography.titleLarge
                    )
                    AdminFormSection(
                        title = "Оформление",
                        subtitle = "Тема интерфейса приложения"
                    ) {
                        ThemeModePicker(
                            selected = themeMode,
                            onSelect = onThemeModeChange,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    AdminFormSection(
                        title = "Аккаунт",
                        subtitle = "Выход из учётной записи администратора"
                    ) {
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text("Выйти из аккаунта")
                        }
                    }
                }
            }
            "list" -> {
                                Column(
                                    modifier = Modifier
                        .weight(1f)
                                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    if (isWide) {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                    Text(
                                    text = "Выберите локацию",
                                    style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                    text = "Список слева. Остальные разделы — в боковом меню.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (!isWide) {
                    if (loadError != null) {
                        AppCard(
                            modifier = Modifier.fillMaxWidth(),
                            colors = AppCardDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Text(
                                text = loadError!!,
                                modifier = Modifier.padding(12.dp),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Мои локации",
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (!isLoading && locations.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(percent = 50),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = locations.size.toString(),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }

                    if (isLoading) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.height(32.dp),
                                strokeWidth = 3.dp
                            )
                        }
                    } else if (locations.isEmpty()) {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    modifier = Modifier.height(40.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Пока нет локаций",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Создайте первую — клиенты увидят её в каталоге после публикации.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(AdminLocationListViewportHeight),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 4.dp)
                        ) {
                            items(
                                items = locations,
                                key = { it.id }
                            ) { loc ->
                                AdminLocationListCard(
                                    loc = loc,
                                    onClick = {
                                        selectedLocation = loc
                                        screen = "detail"
                                    }
                                )
                        }
                    }
                }

                Button(
                    onClick = {
                        name = ""
                        city = ""
                        address = ""
                        shortDescription = ""
                        fullDescription = ""
                            photoUrlField = ""
                            createIsPublished = false
                            createPriceMinor = ""
                            createCurrency = "BYN"
                            createTariff = ""
                        error = null
                        screen = "create"
                    },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    Text("Создать новую локацию")
                    }
                    }

                    if (!isWide) {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
            "detail" -> {
                val loc = selectedLocation!!
                var showDeleteLocationConfirm by remember(loc.id) { mutableStateOf(false) }
                var deleteLocationError by remember(loc.id) { mutableStateOf<String?>(null) }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (showPaneBack) {
                    TextButton(onClick = { screen = "list"; selectedLocation = null }) {
                        Text("← Назад к списку")
                    }
                    }
                    AdminFormSection(
                        title = "Карточка локации",
                        subtitle = "Так данные отображаются в каталоге для клиентов"
                    ) {
                        AppPhotoBanner(url = loc.photoUrl, height = 180.dp)
                    Text(
                        text = loc.name,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = loc.city,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = loc.address,
                        style = MaterialTheme.typography.bodyLarge
                    )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (loc.isPublished) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                            }
                        ) {
                    Text(
                                text = if (loc.isPublished) {
                                    "В каталоге (опубликовано)"
                                } else {
                                    "Черновик — скрыта от клиентов"
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (loc.isPublished) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                        }
                        loc.priceDisplayLine()?.let { line ->
                            Text(
                                text = "Тариф: $line",
                        style = MaterialTheme.typography.bodyMedium
                    )
                        }
                    Text(
                            text = loc.shortDescription,
                        style = MaterialTheme.typography.bodyMedium
                    )
                        if (!loc.fullDescription.isNullOrBlank()) {
                            Text(
                                text = loc.fullDescription!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AdminFormSection(
                        title = "Действия",
                        subtitle = "Редактирование данных, комнаты и места"
                    ) {
                    Button(
                        onClick = { screen = "edit" },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    ) {
                            Text("Редактировать локацию")
                    }
                    Button(
                        onClick = { screen = "rooms" },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Комнаты и места")
                    }
                    }

                    AdminFormSection(
                        title = "Опасная зона",
                        subtitle = "Удаление локации и всех связанных данных"
                    ) {
                        if (deleteLocationError != null) {
                            Text(
                                text = deleteLocationError!!,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(
                            onClick = { showDeleteLocationConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text("Удалить локацию и все комнаты")
                        }
                    }
                }

                if (showDeleteLocationConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDeleteLocationConfirm = false },
                        title = { Text("Удалить локацию?") },
                        text = {
                            Text("Будут удалены: локация, все её комнаты, места/двери и бронирования этой локации. Действие необратимо.")
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    scope.launch {
                                        deleteLocationError = null
                                        val session = SupabaseClient.client.auth.currentSessionOrNull()
                                        if (session == null) {
                                            deleteLocationError = "Нет сессии"
                                            return@launch
                                        }
                                        val token = session.accessToken
                                        // 1) удалить бронирования локации (и тем самым освободить FK на rooms/seats)
                                        BookingsRepository.deleteByLocationId(loc.id, token)
                                            .onFailure { e ->
                                                deleteLocationError = e.message ?: "Ошибка удаления броней"
                                                return@launch
                                            }
                                        // 2) удалить места локации (на случай FK seats -> rooms/locations)
                                        SeatsRepository.deleteByLocationId(loc.id, token)
                                            .onFailure { e ->
                                                deleteLocationError = e.message ?: "Ошибка удаления мест"
                                                return@launch
                                            }
                                        // 3) удалить комнаты локации
                                        RoomsRepository.deleteByLocationId(loc.id, token)
                                            .onFailure { e ->
                                                deleteLocationError = e.message ?: "Ошибка удаления комнат"
                                                return@launch
                                            }
                                        // 4) удалить саму локацию
                                        LocationsRepository.deleteLocation(loc.id, token)
                                            .onSuccess {
                                                // обновляем локальный список и уходим назад
                                                locations = locations.filterNot { it.id == loc.id }
                                                selectedLocation = null
                                                selectedRoom = null
                                                showDeleteLocationConfirm = false
                                                screen = "list"
                                            }
                                            .onFailure { e ->
                                                deleteLocationError = e.message ?: "Ошибка удаления локации"
                                            }
                                    }
                                }
                            ) { Text("Удалить") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDeleteLocationConfirm = false }) { Text("Отмена") }
                        }
                    )
                }
            }
            "rooms" -> {
                val loc = selectedLocation!!
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (showPaneBack) {
                    TextButton(onClick = { screen = "detail" }) {
                        Text("← Назад к локации")
                        }
                    }
                    Text(
                        text = "Комнаты",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = loc.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AdminFormSection(
                        title = "Список помещений",
                        subtitle = when {
                            roomsLoading -> "Загрузка…"
                            rooms.isEmpty() -> "Пока нет комнат"
                            else -> "${rooms.size} в этой локации"
                        }
                    ) {
                    if (roomsError != null) {
                        Text(
                            text = roomsError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (roomsLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(Modifier.height(28.dp))
                            }
                        } else if (rooms.isEmpty()) {
                            Text(
                                text = "Создайте комнату кнопкой ниже — затем настройте тип, вместимость и план (для опенспейса).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                    } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rooms.forEach { room ->
                                    AppCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedRoom = room
                                        screen = "room_edit"
                                    }
                            ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (!room.photoUrl.isNullOrBlank()) {
                                                AppPhotoThumb(
                                                    url = room.photoUrl,
                                                    modifier = Modifier.size(56.dp),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                            } else {
                                                Surface(
                                                    modifier = Modifier.size(56.dp),
                                                    shape = RoundedCornerShape(10.dp),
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
                                            Column(Modifier.weight(1f)) {
                                    Text(text = room.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                                text = "${RoomTypes.labelRu(room.roomType)}, мест: ${room.capacity}",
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

                    AdminFormSection(
                        title = "Добавить",
                        subtitle = "Новая комната и переход к редактированию плана"
                    ) {
                    Button(
                        onClick = { screen = "room_new" },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Добавить комнату")
                        }
                    }
                }
            }
            "room_new" -> {
                val loc = selectedLocation!!
                var roomName by remember { mutableStateOf("") }
                var roomType by remember { mutableStateOf(RoomTypes.MEETING_ROOM) }
                var roomCapacity by remember { mutableStateOf("4") }
                var roomPriceHourMinorStr by remember { mutableStateOf("") }
                var roomCurrencyStr by remember { mutableStateOf("") }
                var roomPhotoUrl by remember { mutableStateOf("") }
                var roomLengthMStr by remember { mutableStateOf("10") }
                var roomWidthMStr by remember { mutableStateOf("10") }
                var roomSeatWStr by remember { mutableStateOf("0.5") }
                var roomSeatDStr by remember { mutableStateOf("0.5") }
                var roomDoorWStr by remember { mutableStateOf("0.9") }
                var roomErr by remember { mutableStateOf<String?>(null) }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (showPaneBack) {
                    TextButton(onClick = { screen = "rooms" }) {
                            Text("← Назад к комнатам")
                        }
                    }
                    Text(
                        text = "Новая комната",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = loc.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AdminFormSection(
                        title = "Параметры",
                        subtitle = "Название, тип и вместимость"
                    ) {
                    OutlinedTextField(
                        value = roomName,
                        onValueChange = { roomName = it },
                        label = { Text("Название") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Text("Тип комнаты", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RoomTypes.optionsForAdmin.forEach { (key, title) ->
                                FilterChip(
                                    selected = roomType == key,
                                    onClick = { roomType = key },
                                    label = { Text(title) }
                                )
                            }
                        }
                    OutlinedTextField(
                        value = roomCapacity,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                roomCapacity = when {
                                    digits.isEmpty() -> ""
                                    else -> digits.toIntOrNull()?.coerceIn(1, MAX_ROOM_SEATS)?.toString() ?: digits
                                }
                            },
                            label = { Text("Вместимость (макс. $MAX_ROOM_SEATS)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Text("План (метры)", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = roomLengthMStr,
                                onValueChange = { roomLengthMStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(6) },
                                label = { Text("Длина, м") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = roomWidthMStr,
                                onValueChange = { roomWidthMStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(6) },
                                label = { Text("Ширина, м") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = roomSeatWStr,
                                onValueChange = { roomSeatWStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(6) },
                                label = { Text("Место: ширина, м") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = roomSeatDStr,
                                onValueChange = { roomSeatDStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(6) },
                                label = { Text("Место: глубина, м") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        OutlinedTextField(
                            value = roomDoorWStr,
                            onValueChange = { roomDoorWStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(6) },
                            label = { Text("Ширина двери на плане, м") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    AdminFormSection(
                        title = "Тариф (необязательно)",
                        subtitle = "Пусто — берётся цена и валюта локации"
                    ) {
                        OutlinedTextField(
                            value = roomPriceHourMinorStr,
                            onValueChange = { roomPriceHourMinorStr = it },
                            label = { Text("Цена за час (минорные единицы)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = roomCurrencyStr,
                            onValueChange = { roomCurrencyStr = it },
                            label = { Text("Валюта (ISO)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    AdminFormSection(
                        title = "Фото комнаты",
                        subtitle = "Необязательно: прямой HTTPS-URL изображения (Storage или внешняя ссылка)"
                    ) {
                        OutlinedTextField(
                            value = roomPhotoUrl,
                            onValueChange = { roomPhotoUrl = it },
                            label = { Text("URL фото") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Text(
                            text = "Загрузите файл в Supabase Storage и вставьте публичный URL.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (roomPhotoUrl.isNotBlank()) {
                            AppPhotoBanner(url = roomPhotoUrl.trim(), height = 160.dp)
                        }
                    }

                    AdminFormSection(
                        title = "Создание",
                        subtitle = "После создания откроется экран редактирования (план для опенспейса)"
                    ) {
                    if (roomErr != null) {
                        Text(
                            text = roomErr!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(
                        onClick = {
                            if (roomName.isBlank()) {
                                roomErr = "Введите название"
                                return@Button
                            }
                                val cap = roomCapacity.toIntOrNull()?.coerceIn(1, MAX_ROOM_SEATS) ?: 1
                                val priceMinor = roomPriceHourMinorStr.trim().toIntOrNull()
                                val curr = roomCurrencyStr.trim().takeIf { it.isNotBlank() }
                                val L = roomLengthMStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDimensionM(it) }
                                    ?: RoomPlanSpace.DEFAULT_LENGTH_M
                                val W = roomWidthMStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDimensionM(it) }
                                    ?: RoomPlanSpace.DEFAULT_WIDTH_M
                                val sw = roomSeatWStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampSeatDimM(it) }
                                    ?: RoomPlanSpace.DEFAULT_SEAT_WIDTH_M
                                val sd = roomSeatDStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampSeatDimM(it) }
                                    ?: RoomPlanSpace.DEFAULT_SEAT_DEPTH_M
                                val doorW = roomDoorWStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDoorWidthM(it) }
                                    ?: RoomPlanSpace.DEFAULT_DOOR_WIDTH_M
                            scope.launch {
                                val session = SupabaseClient.client.auth.currentSessionOrNull()
                                    ?: return@launch
                                RoomsRepository.createRoom(
                                    locationId = loc.id,
                                    accessToken = session.accessToken,
                                    name = roomName.trim(),
                                        roomType = roomType,
                                        capacity = cap,
                                        shape = emptyList(),
                                        lengthM = L,
                                        widthM = W,
                                        seatWidthM = sw,
                                        seatDepthM = sd,
                                        doorWidthM = doorW,
                                        priceHourMinor = priceMinor,
                                        currency = curr,
                                        photoUrl = roomPhotoUrl.trim().takeIf { it.isNotBlank() }
                                )
                                    .onSuccess { created ->
                                        selectedRoom = created
                                        rooms = rooms + created
                                        screen = "room_edit"
                                    }
                                    .onFailure { e ->
                                        roomErr = e.message ?: "Ошибка создания"
                                    }
                            }
                        },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    ) {
                            Text("Создать и перейти к редактированию")
                        }
                    }
                }
            }
            "room_edit" -> {
                val room = selectedRoom!!
                var editRoomName by remember(room.id) { mutableStateOf(room.name) }
                var editRoomType by remember(room.id) { mutableStateOf(RoomTypes.normalize(room.roomType)) }
                var editRoomCapacity by remember(room.id) { mutableStateOf(room.capacity.toString()) }
                var editRoomPriceHourMinor by remember(room.id) {
                    mutableStateOf(room.priceHourMinor?.toString() ?: "")
                }
                var editRoomCurrency by remember(room.id) { mutableStateOf(room.currency ?: "") }
                var editRoomPhotoUrl by remember(room.id) { mutableStateOf(room.photoUrl ?: "") }
                var editLengthMStr by remember(room.id) { mutableStateOf(room.lengthM.toString()) }
                var editWidthMStr by remember(room.id) { mutableStateOf(room.widthM.toString()) }
                var editSeatWStr by remember(room.id) { mutableStateOf(room.seatWidthM.toString()) }
                var editSeatDStr by remember(room.id) { mutableStateOf(room.seatDepthM.toString()) }
                var editDoorWStr by remember(room.id) { mutableStateOf(room.doorWidthM.toString()) }
                var editSnapEnabled by remember(room.id) { mutableStateOf(true) }

                val initialMigratedShape = remember(room.id) {
                    val raw = room.shape
                    when {
                        raw.isNullOrEmpty() || raw.size < 2 ->
                            RoomPlanSpace.defaultRectangleShapeMeters(room.lengthM, room.widthM)
                        else -> RoomPlanSpace.migratePolygonToMetersIfNeeded(raw, room.lengthM, room.widthM)
                    }
                }
                var editRoomShape by remember(room.id) { mutableStateOf(initialMigratedShape) }
                var editSelectedSeatIndex by remember { mutableStateOf<Int?>(null) }
                var editRoomErr by remember { mutableStateOf<String?>(null) }
                var editRoomSaved by remember(room.id) { mutableStateOf(false) }
                var showDeleteRoomConfirm by remember(room.id) { mutableStateOf(false) }

                val planLengthM = editLengthMStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDimensionM(it) } ?: room.lengthM
                val planWidthM = editWidthMStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDimensionM(it) } ?: room.widthM
                val planSeatW = editSeatWStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampSeatDimM(it) } ?: room.seatWidthM
                val planSeatD = editSeatDStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampSeatDimM(it) } ?: room.seatDepthM
                val planDoorW = editDoorWStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDoorWidthM(it) } ?: room.doorWidthM
                val seatHalfW = planSeatW * 0.5
                val seatHalfD = planSeatD * 0.5
                val doorHalfW = planDoorW * 0.5
                val doorHalfD = RoomPlanSpace.MIN_SEAT_DIM_M * 0.25

                val editRoomSeatsState = remember(room.id) {
                    val hw0 = room.seatWidthM * 0.5
                    val hd0 = room.seatDepthM * 0.5
                    mutableStateListOf<SeatInfo>().apply {
                        addAll(
                            defaultSeatsForShape(
                                initialMigratedShape,
                                room.capacity,
                                room.lengthM,
                                room.widthM,
                                hw0,
                                hd0
                            )
                        )
                    }
                }
                LaunchedEffect(room.id) {
                    val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
                    val Lm = room.lengthM
                    val Wm = room.widthM
                    SeatsRepository.getByRoomId(room.id, session.accessToken)
                        .onSuccess { list ->
                            if (list.isNotEmpty()) {
                                val poly = editRoomShape
                                val cap = (editRoomCapacity.toIntOrNull() ?: room.capacity).coerceIn(1, MAX_ROOM_SEATS)
                                val swR = room.seatWidthM
                                val sdR = room.seatDepthM
                                val mapped = list.map { SeatInfo(it.id, it.x, it.y, it.rotation.coerceIn(0, 3), it.isDoor, it.label) }
                                val migrated = RoomPlanSpace.migrateSeatsToMetersIfNeeded(mapped, Lm, Wm)
                                val cleaned = if (poly.size >= 3) {
                                    RoomPlanSpace.sanitizeSeatsToFitPolygon(
                                        migrated,
                                        poly,
                                        swR * 0.5,
                                        sdR * 0.5,
                                        room.doorWidthM * 0.5,
                                        RoomPlanSpace.MIN_SEAT_DIM_M * 0.25
                                    )
                                } else {
                                    migrated
                                }
                                val doors = cleaned.filter { it.isDoor }
                                val seatsOnly = cleaned.filter { !it.isDoor }.take(cap)
                                editRoomSeatsState.clear()
                                editRoomSeatsState.addAll(doors + seatsOnly)
                            }
                        }
                }
                LaunchedEffect(
                    editRoomCapacity.toIntOrNull() ?: 1,
                    editRoomShape,
                    planLengthM,
                    planWidthM,
                    seatHalfW,
                    seatHalfD
                ) {
                    val cap = (editRoomCapacity.toIntOrNull() ?: 1).coerceIn(1, MAX_ROOM_SEATS)
                    val seats = editRoomSeatsState.filter { !it.isDoor }
                    val doors = editRoomSeatsState.filter { it.isDoor }
                    if (seats.size > cap) {
                        editRoomSeatsState.clear()
                        editRoomSeatsState.addAll(doors + seats.take(cap))
                    } else if (seats.size < cap && editRoomShape.size >= 3) {
                        val occupied = editRoomSeatsState.map { it.x to it.y }.toSet()
                        val free = allCellCentersInPolygon(editRoomShape, planLengthM, planWidthM, seatHalfW, seatHalfD)
                            .filter { (it.x to it.y) !in occupied }
                            .map { SeatInfo(x = it.x, y = it.y, rotation = 0, isDoor = false) }
                            .take(cap - seats.size)
                        editRoomSeatsState.clear()
                        editRoomSeatsState.addAll(seats + free + doors)
                    }
                }
                val seatsLayoutKey = editRoomSeatsState.joinToString("|") {
                    "${it.x},${it.y},${it.rotation},${it.isDoor}"
                }
                LaunchedEffect(
                    editRoomName,
                    editRoomType,
                    editRoomCapacity,
                    editRoomPhotoUrl,
                    editRoomPriceHourMinor,
                    editRoomCurrency,
                    editLengthMStr,
                    editWidthMStr,
                    editSeatWStr,
                    editSeatDStr,
                    editDoorWStr,
                    editRoomShape,
                    seatsLayoutKey
                ) {
                    editRoomSaved = false
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (showPaneBack) {
                    TextButton(onClick = { screen = "rooms"; selectedRoom = null }) {
                        Text("← Назад к комнатам")
                    }
                    }
                    Text(
                        text = "Редактирование комнаты",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = room.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AdminFormSection(
                        title = "Основные свойства",
                        subtitle = "Название, тип, вместимость, URL обложки"
                    ) {
                    OutlinedTextField(
                        value = editRoomName,
                        onValueChange = { editRoomName = it },
                        label = { Text("Название") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Text("Тип комнаты", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RoomTypes.optionsForAdmin.forEach { (key, title) ->
                                FilterChip(
                                    selected = editRoomType == key,
                                    onClick = { editRoomType = key },
                                    label = { Text(title) }
                                )
                            }
                        }
                    OutlinedTextField(
                        value = editRoomCapacity,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                editRoomCapacity = when {
                                    digits.isEmpty() -> ""
                                    else -> digits.toIntOrNull()?.coerceIn(1, MAX_ROOM_SEATS)?.toString() ?: digits
                                }
                            },
                            label = { Text("Вместимость (макс. $MAX_ROOM_SEATS)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = editRoomPhotoUrl,
                            onValueChange = { editRoomPhotoUrl = it },
                            label = { Text("URL фото комнаты") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    )
                    Text(
                            text = "Прямой HTTPS-URL (Supabase Storage или внешняя ссылка). Пусто — без обложки.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (editRoomPhotoUrl.isNotBlank()) {
                            AppPhotoBanner(url = editRoomPhotoUrl.trim(), height = 160.dp)
                        }
                    }

                    AdminFormSection(
                        title = "Тариф комнаты",
                        subtitle = "Пустые поля — из настроек локации"
                    ) {
                        OutlinedTextField(
                            value = editRoomPriceHourMinor,
                            onValueChange = { editRoomPriceHourMinor = it },
                            label = { Text("Цена за час (минорные единицы)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = editRoomCurrency,
                            onValueChange = { editRoomCurrency = it },
                            label = { Text("Валюта (ISO)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    val locForBlocks = selectedLocation!!
                    val blockZone = ZoneId.systemDefault()
                    var roomAdminBlocks by remember(room.id) { mutableStateOf<List<BookingRow>>(emptyList()) }
                    var roomBlockAddError by remember { mutableStateOf<String?>(null) }
                    var roomBlockDay by remember(room.id) { mutableStateOf(LocalDate.now()) }
                    var roomBlockStart by remember(room.id) { mutableStateOf("12:00") }
                    var roomBlockEnd by remember(room.id) { mutableStateOf("14:00") }
                    var roomBlockWholeRoom by remember(room.id) { mutableStateOf(true) }
                    var roomBlockSeatId by remember(room.id) { mutableStateOf<String?>(null) }
                    val roomBlockSeatOptions = remember(editRoomSeatsState.toList()) {
                        editRoomSeatsState.filter { !it.isDoor && !it.id.isNullOrBlank() }
                    }
                    val roomBlockCtx = LocalContext.current

                    LaunchedEffect(room.id, refreshKey) {
                        val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@LaunchedEffect
                        BookingsRepository.listAdminBlocksForRoom(
                            room.id,
                            LocalDate.now(),
                            session.accessToken,
                            blockZone
                        )
                            .onSuccess { roomAdminBlocks = it }
                            .onFailure { roomAdminBlocks = emptyList() }
                    }

                    AdminFormSection(
                        title = "Закрытия комнаты",
                        subtitle = "Сохраняются в бронированиях с пометкой «создано администратором»"
                    ) {
                        Text(
                            text = "Клиенты не смогут забронировать пересекающиеся слоты. Запись не отображается в их списке броней.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = roomBlockWholeRoom,
                                onClick = { roomBlockWholeRoom = true },
                                label = { Text("Вся комната") }
                            )
                            if (roomBlockSeatOptions.isNotEmpty()) {
                                FilterChip(
                                    selected = !roomBlockWholeRoom,
                                    onClick = { roomBlockWholeRoom = false },
                                    label = { Text("Одно место") }
                                )
                            }
                        }
                        if (!roomBlockWholeRoom && roomBlockSeatOptions.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                roomBlockSeatOptions.forEach { seat ->
                                    val sid = seat.id ?: return@forEach
                                    FilterChip(
                                        selected = roomBlockSeatId == sid,
                                        onClick = { roomBlockSeatId = sid },
                                        label = { Text((seat.label ?: "").ifBlank { "Место" }) }
                                    )
                                }
                            }
                        }
                        Text("Дата", style = MaterialTheme.typography.labelLarge)
                        OutlinedButton(
                            onClick = {
                                DatePickerDialog(
                                    roomBlockCtx,
                                    { _, year, month, dayOfMonth ->
                                        roomBlockDay = LocalDate.of(year, month + 1, dayOfMonth)
                                    },
                                    roomBlockDay.year,
                                    roomBlockDay.monthValue - 1,
                                    roomBlockDay.dayOfMonth
                                ).show()
                            }
                        ) {
                            Text(roomBlockDay.format(adminDayDisplayFmt))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = roomBlockStart,
                                onValueChange = { roomBlockStart = it },
                                label = { Text("Начало (ЧЧ:ММ)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = roomBlockEnd,
                                onValueChange = { roomBlockEnd = it },
                                label = { Text("Конец (ЧЧ:ММ)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                        }
                        if (roomBlockAddError != null) {
                            Text(
                                text = roomBlockAddError!!,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                roomBlockAddError = null
                                scope.launch {
                                    val session = SupabaseClient.client.auth.currentSessionOrNull()
                                    if (session == null) {
                                        roomBlockAddError = "Нет сессии"
                                        return@launch
                                    }
                                    val token = session.accessToken
                                    val userId = AuthHelper.extractUserIdFromAccessToken(token)
                                    if (userId == null) {
                                        roomBlockAddError = "Не удалось определить пользователя"
                                        return@launch
                                    }
                                    val bs = LocationSchedule.parseTimeOrDefault(roomBlockStart, LocalTime.of(9, 0))
                                    val be = LocationSchedule.parseTimeOrDefault(roomBlockEnd, LocalTime.of(10, 0))
                                    if (!be.isAfter(bs)) {
                                        roomBlockAddError = "Конец должен быть позже начала"
                                        return@launch
                                    }
                                    val seatId = when {
                                        roomBlockWholeRoom -> null
                                        roomBlockSeatOptions.isEmpty() -> null
                                        else -> roomBlockSeatId ?: run {
                                            roomBlockAddError = "Выберите место"
                                            return@launch
                                        }
                                    }
                                    val startInstant = roomBlockDay.atTime(bs).atZone(blockZone).toInstant()
                                    val endInstant = roomBlockDay.atTime(be).atZone(blockZone).toInstant()
                                    BookingsRepository.createAdminBlock(
                                        userId = userId,
                                        locationId = locForBlocks.id,
                                        roomId = room.id,
                                        seatId = seatId,
                                        startsAt = startInstant,
                                        endsAt = endInstant,
                                        accessToken = token
                                    )
                                        .onSuccess {
                                            BookingsRepository.listAdminBlocksForRoom(
                                                room.id,
                                                LocalDate.now(),
                                                token,
                                                blockZone
                                            ).onSuccess { roomAdminBlocks = it }
                                        }
                                        .onFailure { e ->
                                            roomBlockAddError = e.message ?: "Не удалось добавить"
                                        }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Добавить закрытие")
                        }
                        if (roomAdminBlocks.isEmpty()) {
                            Text(
                                text = "Нет закрытий с сегодняшнего дня.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                roomAdminBlocks.take(40).forEach { b ->
                                    val s = runCatching { Instant.parse(b.startsAt).atZone(blockZone) }.getOrNull()
                                    val e = runCatching { Instant.parse(b.endsAt).atZone(blockZone) }.getOrNull()
                                    val line = if (s != null && e != null) {
                                        val scopeLabel = if (b.seatId != null) "место" else "вся комната"
                                        "${s.toLocalDate().format(adminDayDisplayFmt)} " +
                                            "${String.format("%02d:%02d", s.hour, s.minute)}–" +
                                            "${String.format("%02d:%02d", e.hour, e.minute)} ($scopeLabel)"
                                    } else {
                                        b.id
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(line, style = MaterialTheme.typography.bodySmall)
                                        TextButton(
                                            onClick = {
                                                scope.launch {
                                                    val session = SupabaseClient.client.auth.currentSessionOrNull()
                                                        ?: return@launch
                                                    val token = session.accessToken
                                                    BookingsRepository.deleteById(b.id, token)
                                                        .onSuccess {
                                                            BookingsRepository.listAdminBlocksForRoom(
                                                                room.id,
                                                                LocalDate.now(),
                                                                token,
                                                                blockZone
                                                            ).onSuccess { roomAdminBlocks = it }
                                                        }
                                                }
                                            }
                                        ) {
                                            Text("Удалить")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (RoomTypes.isOpenSpace(editRoomType)) {
                        AdminFormSection(
                            title = "Размеры плана и места",
                            subtitle = "В метрах; контур и места в одной системе координат"
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = editLengthMStr,
                                    onValueChange = { editLengthMStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(8) },
                                    label = { Text("Длина, м") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                OutlinedTextField(
                                    value = editWidthMStr,
                                    onValueChange = { editWidthMStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(8) },
                                    label = { Text("Ширина, м") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = editSeatWStr,
                                    onValueChange = { editSeatWStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(8) },
                                    label = { Text("Место: ширина, м") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                OutlinedTextField(
                                    value = editSeatDStr,
                                    onValueChange = { editSeatDStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(8) },
                                    label = { Text("Место: глубина, м") },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                            OutlinedTextField(
                                value = editDoorWStr,
                                onValueChange = { editDoorWStr = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.replace(',', '.').take(8) },
                                label = { Text("Ширина двери на плане, м") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Привязка к сетке и её отображение (${RoomPlanSpace.DEFAULT_SNAP_STEP_M} м)", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = editSnapEnabled, onCheckedChange = { editSnapEnabled = it })
                            }
                        }
                        AdminFormSection(
                            title = "План опенспейса",
                            subtitle = "Pinch и перетаскивание — масштаб и сдвиг; углы и места — в метрах"
                        ) {
                        Text(
                            text = "Перетащите углы контура и места. Тап по месту — выбор; тап по пустому месту — переместить выбранное. Два пальца — зум и панорама.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val idx = editSelectedSeatIndex ?: return@Button
                                if (idx !in editRoomSeatsState.indices) return@Button
                                val list = editRoomSeatsState.toList()
                                    val s = list[idx]
                                    val nextRot = ((s.rotation and 3) + 1) and 3
                                    val candidate = s.copy(rotation = nextRot)
                                    val hwR = if (s.isDoor) doorHalfW else seatHalfW
                                    val hdR = if (s.isDoor) doorHalfD else seatHalfD
                                    if (!RoomPlanSpace.seatFullyInsidePolygon(candidate, editRoomShape, hwR, hdR)) return@Button
                                    val others = list.filterIndexed { i, _ -> i != idx }
                                    if (RoomPlanSpace.hasOverlappingSeats(
                                            others + candidate,
                                            seatHalfW,
                                            seatHalfD,
                                            doorHalfW,
                                            doorHalfD
                                        )
                                    ) {
                                        editRoomErr = RoomPlanSpace.seatsOverlapErrorMessage()
                                        return@Button
                                    }
                                    editRoomErr = null
                                    val newList = list.mapIndexed { i, it ->
                                        if (i == idx) candidate else it
                                }
                                editRoomSeatsState.clear()
                                editRoomSeatsState.addAll(newList)
                            },
                            enabled = editSelectedSeatIndex != null && editSelectedSeatIndex in editRoomSeatsState.indices
                        ) {
                            Text("Повернуть на 90°")
                        }
                        if (editSelectedSeatIndex != null) {
                            TextButton(onClick = { editSelectedSeatIndex = null }) {
                                Text("Снять выбор")
                            }
                                OutlinedButton(
                                    onClick = {
                                        val idx = editSelectedSeatIndex ?: return@OutlinedButton
                                        if (idx !in editRoomSeatsState.indices) return@OutlinedButton
                                        editRoomSeatsState.removeAt(idx)
                                        editSelectedSeatIndex = null
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text("Удалить место или дверь")
                                }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (editRoomShape.size >= 3) {
                                val occupied = editRoomSeatsState.map { it.x to it.y }.toSet()
                                    val free = allCellCentersInPolygon(editRoomShape, planLengthM, planWidthM, seatHalfW, seatHalfD)
                                    .filter { (it.x to it.y) !in occupied }
                                    .firstOrNull()
                                if (free != null) {
                                    editRoomSeatsState.add(SeatInfo(x = free.x, y = free.y, rotation = 0, isDoor = true))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Добавить дверь")
                    }
                    OutlinedButton(
                        onClick = {
                            val pts = editRoomShape
                            if (pts.size >= 2) {
                                val mid = listOf(
                                    (pts[0][0] + pts[1][0]) / 2.0,
                                    (pts[0][1] + pts[1][1]) / 2.0
                                )
                                editRoomShape = pts.toMutableList().apply { add(1, mid) }
                            } else if (pts.isEmpty()) {
                                editRoomShape = listOf(
                                        listOf(planLengthM * 0.2, planWidthM * 0.2),
                                        listOf(planLengthM * 0.8, planWidthM * 0.2),
                                        listOf(planLengthM * 0.8, planWidthM * 0.8),
                                        listOf(planLengthM * 0.2, planWidthM * 0.8)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Добавить угол")
                    }
                        key(editRoomShape.size, planLengthM, planWidthM, planSeatW, planSeatD, planDoorW, editSnapEnabled) {
                        PolygonShapeEditor(
                                lengthM = planLengthM,
                                widthM = planWidthM,
                                seatWidthM = planSeatW,
                                seatDepthM = planSeatD,
                                doorWidthM = planDoorW,
                                snapEnabled = editSnapEnabled,
                                snapStepM = RoomPlanSpace.DEFAULT_SNAP_STEP_M,
                            shape = editRoomShape,
                                onShapeChange = { newShape ->
                                    editRoomShape = newShape
                                    val cap = (editRoomCapacity.toIntOrNull() ?: 1).coerceIn(1, MAX_ROOM_SEATS)
                                    val cleaned = if (newShape.size >= 3) {
                                        RoomPlanSpace.sanitizeSeatsToFitPolygon(
                                            editRoomSeatsState.toList(),
                                            newShape,
                                            seatHalfW,
                                            seatHalfD,
                                            doorHalfW,
                                            doorHalfD
                                        )
                                    } else {
                                        editRoomSeatsState.toList()
                                    }
                                    val doors = cleaned.filter { it.isDoor }
                                    val seatsOnly = cleaned.filter { !it.isDoor }.take(cap)
                                    val merged = doors + seatsOnly
                                    if (merged != editRoomSeatsState.toList()) {
                                        editRoomSeatsState.clear()
                                        editRoomSeatsState.addAll(merged)
                                    }
                                },
                            seats = editRoomSeatsState.toList(),
                                onSeatsChange = { newList: List<SeatInfo> ->
                                editRoomErr = null
                                editRoomSeatsState.clear()
                                editRoomSeatsState.addAll(newList)
                            },
                            selectedSeatIndex = editSelectedSeatIndex,
                            onSeatSelected = { editSelectedSeatIndex = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                        }
                    } else {
                        AdminFormSection(
                            title = "Переговорная",
                            subtitle = "План мест в каталоге не используется"
                        ) {
                        Text(
                            text = "Для переговорной план с местами не используется: бронь только на всю комнату. При сохранении места на плане будут очищены.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        }
                    }
                    AdminFormSection(
                        title = "Сохранение",
                        subtitle = "Применить изменения или удалить комнату"
                    ) {
                    if (editRoomErr != null) {
                        Text(
                            text = editRoomErr!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(
                        onClick = {
                            if (editRoomName.isBlank()) {
                                editRoomErr = "Введите название"
                                editRoomSaved = false
                                return@Button
                            }
                            val cap = (editRoomCapacity.toIntOrNull() ?: 1).coerceIn(1, MAX_ROOM_SEATS)
                            val priceMinor = editRoomPriceHourMinor.trim().toIntOrNull()
                            val curr = editRoomCurrency.trim().takeIf { it.isNotBlank() }
                            val saveL = editLengthMStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDimensionM(it) } ?: room.lengthM
                            val saveW = editWidthMStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDimensionM(it) } ?: room.widthM
                            val saveSw = editSeatWStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampSeatDimM(it) } ?: room.seatWidthM
                            val saveSd = editSeatDStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampSeatDimM(it) } ?: room.seatDepthM
                            val saveDw = editDoorWStr.replace(',', '.').toDoubleOrNull()?.let { RoomPlanSpace.clampDoorWidthM(it) } ?: room.doorWidthM
                            if (RoomTypes.isOpenSpace(editRoomType)) {
                                val saveSeatHalfW = saveSw * 0.5
                                val saveSeatHalfD = saveSd * 0.5
                                val saveDoorHalfW = saveDw * 0.5
                                val saveDoorHalfD = RoomPlanSpace.MIN_SEAT_DIM_M * 0.25
                                if (RoomPlanSpace.hasOverlappingSeats(
                                        editRoomSeatsState.toList(),
                                        saveSeatHalfW,
                                        saveSeatHalfD,
                                        saveDoorHalfW,
                                        saveDoorHalfD
                                    )
                                ) {
                                    editRoomErr = RoomPlanSpace.seatsOverlapErrorMessage()
                                    editRoomSaved = false
                                    return@Button
                                }
                            }
                            scope.launch {
                                val session = SupabaseClient.client.auth.currentSessionOrNull()
                                    ?: return@launch
                                RoomsRepository.updateRoom(
                                    roomId = room.id,
                                    accessToken = session.accessToken,
                                    name = editRoomName.trim(),
                                    roomType = editRoomType.ifBlank { "meeting_room" },
                                    capacity = cap,
                                    shape = editRoomShape,
                                    lengthM = saveL,
                                    widthM = saveW,
                                    seatWidthM = saveSw,
                                    seatDepthM = saveSd,
                                    doorWidthM = saveDw,
                                    photoUrl = editRoomPhotoUrl.trim().takeIf { it.isNotBlank() },
                                    priceHourMinor = priceMinor,
                                    currency = curr
                                )
                                    .onSuccess {
                                        val updated = room.copy(
                                            name = editRoomName.trim(),
                                            roomType = editRoomType,
                                            capacity = cap,
                                            shape = editRoomShape,
                                            lengthM = saveL,
                                            widthM = saveW,
                                            seatWidthM = saveSw,
                                            seatDepthM = saveSd,
                                            doorWidthM = saveDw,
                                            photoUrl = editRoomPhotoUrl.trim().takeIf { it.isNotBlank() },
                                            priceHourMinor = priceMinor,
                                            currency = curr
                                        )
                                        selectedRoom = updated
                                        rooms = rooms.map { if (it.id == updated.id) updated else it }
                                        val seatsData =
                                            if (RoomTypes.isOpenSpace(editRoomType)) {
                                                editRoomSeatsState.map { SeatSave(it.x, it.y, it.rotation.coerceIn(0, 3), it.isDoor) }
                                            } else {
                                                emptyList()
                                            }
                                        SeatsRepository.saveSeats(room.locationId, room.id, session.accessToken, seatsData)
                                            .onSuccess {
                                                editRoomErr = null
                                                editRoomSaved = true
                                            }
                                            .onFailure { e ->
                                                editRoomErr = e.message ?: "Ошибка сохранения мест"
                                                editRoomSaved = false
                                            }
                                    }
                                    .onFailure { e ->
                                        editRoomErr = e.message ?: "Ошибка сохранения"
                                        editRoomSaved = false
                                    }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = if (editRoomSaved) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        }
                    ) {
                        Text(if (editRoomSaved) "Сохранено" else "Сохранить изменения")
                    }

                    OutlinedButton(
                        onClick = { showDeleteRoomConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Удалить комнату")
                    }
                    }
                }

                if (showDeleteRoomConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDeleteRoomConfirm = false },
                        title = { Text("Удалить комнату?") },
                        text = { Text("Будут удалены: комната, её места/двери и бронирования этой комнаты. Действие необратимо.") },
                        confirmButton = {
                            Button(
                                onClick = {
                                    scope.launch {
                                        editRoomErr = null
                                        val session = SupabaseClient.client.auth.currentSessionOrNull()
                                        if (session == null) {
                                            editRoomErr = "Нет сессии"
                                            return@launch
                                        }
                                        val token = session.accessToken
                                        BookingsRepository.deleteByRoomId(room.id, token)
                                            .onFailure { e ->
                                                editRoomErr = e.message ?: "Ошибка удаления броней комнаты"
                                                return@launch
                                            }
                                        SeatsRepository.deleteByRoomId(room.id, token)
                                            .onFailure { e ->
                                                editRoomErr = e.message ?: "Ошибка удаления мест комнаты"
                                                return@launch
                                            }
                                        RoomsRepository.deleteRoom(room.id, token)
                                            .onSuccess {
                                                rooms = rooms.filterNot { it.id == room.id }
                                                selectedRoom = null
                                                showDeleteRoomConfirm = false
                                                screen = "rooms"
                                            }
                                            .onFailure { e ->
                                                editRoomErr = e.message ?: "Ошибка удаления комнаты"
                                            }
                                    }
                                }
                            ) { Text("Удалить") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDeleteRoomConfirm = false }) { Text("Отмена") }
                        }
                    )
                }
            }
            "create" -> {
                val fieldWidth = if (isWide) Modifier.fillMaxWidth() else Modifier.fillMaxWidth(0.9f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = if (isWide) Alignment.Start else Alignment.CenterHorizontally
                ) {
                    if (showPaneBack) {
                        TextButton(onClick = { screen = "list" }) {
                            Text("← Назад к локациям")
                        }
                    }
            Text(
                text = "Новая локация",
                style = MaterialTheme.typography.titleMedium
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Название") },
                        modifier = fieldWidth
            )
                    AdminWideTwoColumns(
                        isWide = isWide,
                        left = {
            OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                label = { Text("Город") },
                                modifier = Modifier.fillMaxWidth()
            )
                        },
                        right = {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("Адрес") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
            )
            OutlinedTextField(
                value = shortDescription,
                onValueChange = { shortDescription = it },
                label = { Text("Краткое описание") },
                        modifier = fieldWidth
            )
            OutlinedTextField(
                value = fullDescription,
                onValueChange = { fullDescription = it },
                label = { Text("Полное описание") },
                        modifier = fieldWidth,
                minLines = 2
            )
                    OutlinedTextField(
                        value = photoUrlField,
                        onValueChange = { photoUrlField = it },
                        label = { Text("URL фото (Supabase Storage / внешняя ссылка)") },
                        modifier = fieldWidth,
                        singleLine = true
                    )
                    Text(
                        text = "Загрузите файл в Storage и вставьте публичный URL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = fieldWidth
                    )
                    Row(
                        modifier = fieldWidth,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Публиковать в каталоге")
                        Switch(
                            checked = createIsPublished,
                            onCheckedChange = { createIsPublished = it }
                        )
                    }
                    OutlinedTextField(
                        value = createPriceMinor,
                        onValueChange = { createPriceMinor = it.filter { c -> c.isDigit() }.take(9) },
                        label = { Text("Цена за час (мин. ед., напр. копейки)") },
                        modifier = fieldWidth,
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = createCurrency,
                        onValueChange = { createCurrency = it.uppercase().take(8) },
                        label = { Text("Валюта (BYN, USD, …)") },
                        modifier = fieldWidth,
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = createTariff,
                        onValueChange = { createTariff = it },
                        label = { Text("Название тарифа (необязательно)") },
                        modifier = fieldWidth,
                        singleLine = true
                    )
                    Text(
                        text = "Расписание бронирования",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = fieldWidth
                    )
                    Text(
                        text = "Шаг слота",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = fieldWidth
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(30, 60, 90, 120, 180, 240).forEach { m ->
                            FilterChip(
                                selected = createSlotMinutes == m,
                                onClick = { createSlotMinutes = m },
                                label = { Text(if (m % 60 == 0) "${m / 60} ч" else "$m мин") }
                            )
                        }
                    }
                    Row(
                        modifier = fieldWidth,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = createWorkStart,
                            onValueChange = { createWorkStart = it },
                            label = { Text("Начало дня (ЧЧ:ММ)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = createWorkEnd,
                            onValueChange = { createWorkEnd = it },
                            label = { Text("Конец дня (ЧЧ:ММ)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    Text(
                        text = "Дни работы",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = fieldWidth
                    )
                    WorkDaysSelector(
                        mask = createWorkDaysMask,
                        onMaskChange = { createWorkDaysMask = it },
                        modifier = Modifier.fillMaxWidth(0.95f)
                    )
                    Text(
                        text = "Окна бронирования строятся внутри этого интервала с выбранным шагом.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = fieldWidth
                    )

            if (error != null) {
                Text(
                    text = error!!,
                    color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = fieldWidth
                )
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = {
                    if (name.isBlank() || city.isBlank() || address.isBlank()) {
                        error = "Заполните название, город и адрес"
                        return@Button
                    }
                    error = null
                    scope.launch {
                        val user = SupabaseClient.client.auth.currentUserOrNull()
                        val session = SupabaseClient.client.auth.currentSessionOrNull()
                        if (user == null || session == null) {
                            error = "Нет сессии"
                            return@launch
                        }
                        val short = shortDescription.ifBlank { "Без описания" }
                        val full = fullDescription.ifBlank { short }
                        val wsT = LocationSchedule.parseTimeOrDefault(createWorkStart, LocalTime.of(8, 0))
                        val weT = LocationSchedule.parseTimeOrDefault(createWorkEnd, LocalTime.of(22, 0))
                        if (!weT.isAfter(wsT)) {
                            error = "Конец рабочего дня должен быть позже начала"
                            return@launch
                        }
                        if (createWorkDaysMask == 0) {
                            error = "Выберите хотя бы один рабочий день"
                            return@launch
                        }
                        LocationsRepository.createLocation(
                            ownerId = user.id,
                            accessToken = session.accessToken,
                            name = name.trim(),
                            city = city.trim(),
                            address = address.trim(),
                            shortDescription = short,
                            fullDescription = full,
                            photoUrl = photoUrlField.ifBlank { null },
                            isPublished = createIsPublished,
                            priceHourMinor = createPriceMinor.toIntOrNull(),
                            currency = createCurrency.ifBlank { "BYN" },
                            tariffName = createTariff.ifBlank { null },
                            slotDurationMinutes = createSlotMinutes.coerceIn(15, 480),
                            workTimeStart = adminTimeToPg(createWorkStart, LocalTime.of(8, 0)),
                            workTimeEnd = adminTimeToPg(createWorkEnd, LocalTime.of(22, 0)),
                            workDaysMask = createWorkDaysMask
                        )
                            .onSuccess {
                                refreshKey++
                                screen = "list"
                            }
                            .onFailure { e ->
                                error = e.message ?: "Ошибка сохранения"
                            }
                    }
                },
                modifier = Modifier.fillMaxWidth(0.8f)
            ) {
                Text("Сохранить")
            }

            OutlinedButton(
                onClick = {
                    screen = "list"
                    error = null
                },
                modifier = Modifier.fillMaxWidth(0.8f)
            ) {
                Text("Отмена")
                    }
            }
            }
            "edit" -> {
                val loc = selectedLocation!!
                var editName by remember(loc.id) { mutableStateOf(loc.name) }
                var editCity by remember(loc.id) { mutableStateOf(loc.city) }
                var editAddress by remember(loc.id) { mutableStateOf(loc.address) }
                var editShort by remember(loc.id) { mutableStateOf(loc.shortDescription) }
                var editFull by remember(loc.id) { mutableStateOf(loc.fullDescription ?: "") }
                var editPhotoUrl by remember(loc.id) { mutableStateOf(loc.photoUrl ?: "") }
                var editPublished by remember(loc.id) { mutableStateOf(loc.isPublished) }
                var editPriceMinor by remember(loc.id) {
                    mutableStateOf(loc.priceHourMinor?.toString() ?: "")
                }
                var editCurrency by remember(loc.id) { mutableStateOf(loc.currency ?: "BYN") }
                var editTariff by remember(loc.id) { mutableStateOf(loc.tariffName ?: "") }
                var editSlotMinutes by remember(loc.id) { mutableStateOf(loc.slotDurationMinutes.coerceIn(15, 480)) }
                var editWorkStart by remember(loc.id) {
                    mutableStateOf((loc.workTimeStart ?: "08:00:00").trim().take(5))
                }
                var editWorkEnd by remember(loc.id) {
                    mutableStateOf((loc.workTimeEnd ?: "22:00:00").trim().take(5))
                }
                var editWorkDaysMask by remember(loc.id) {
                    mutableStateOf(loc.workDaysMask.coerceIn(0, 127).let { if (it == 0) LocationWorkDays.ALL_DAYS_MASK else it })
                }
                var editError by remember { mutableStateOf<String?>(null) }
                var editLocationSaved by remember(loc.id) { mutableStateOf(false) }
                val editCtx = LocalContext.current

                LaunchedEffect(
                    editName,
                    editCity,
                    editAddress,
                    editShort,
                    editFull,
                    editPhotoUrl,
                    editPublished,
                    editPriceMinor,
                    editCurrency,
                    editTariff,
                    editSlotMinutes,
                    editWorkStart,
                    editWorkEnd,
                    editWorkDaysMask
                ) {
                    editLocationSaved = false
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .adminPaneWidth(isWide)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (showPaneBack) {
                    TextButton(onClick = { screen = "detail" }) {
                        Text("← Назад к деталям")
                        }
                    }
                    Text(
                        text = "Редактирование локации",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = loc.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AdminFormSection(
                        title = "Контакты и описание",
                        subtitle = "Название, адрес и тексты в каталоге"
                    ) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Название") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = editCity,
                        onValueChange = { editCity = it },
                        label = { Text("Город") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = editAddress,
                        onValueChange = { editAddress = it },
                        label = { Text("Адрес") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = editShort,
                        onValueChange = { editShort = it },
                        label = { Text("Краткое описание") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = editFull,
                        onValueChange = { editFull = it },
                        label = { Text("Полное описание") },
                        modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = editPhotoUrl,
                            onValueChange = { editPhotoUrl = it },
                            label = { Text("URL фото") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    AdminFormSection(
                        title = "Публикация и тариф",
                        subtitle = "Видимость в каталоге и почасовая ставка по умолчанию"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "В каталоге (опубликовано)",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Switch(
                                checked = editPublished,
                                onCheckedChange = { editPublished = it }
                            )
                        }
                        OutlinedTextField(
                            value = editPriceMinor,
                            onValueChange = { editPriceMinor = it.filter { ch -> ch.isDigit() }.take(9) },
                            label = { Text("Цена за час (мин. ед.)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = editCurrency,
                            onValueChange = { editCurrency = it.uppercase().take(8) },
                            label = { Text("Валюта") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = editTariff,
                            onValueChange = { editTariff = it },
                            label = { Text("Название тарифа") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    AdminFormSection(
                        title = "График бронирования",
                        subtitle = "Шаг слота и рабочие часы для выбора времени клиентами"
                    ) {
                    Text("Шаг слота", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (m in listOf(30, 60, 90, 120, 180, 240)) {
                            FilterChip(
                                selected = editSlotMinutes == m,
                                onClick = { editSlotMinutes = m },
                                label = { Text(if (m % 60 == 0) "${m / 60} ч" else "$m мин") }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = editWorkStart,
                            onValueChange = { editWorkStart = it },
                            label = { Text("Начало дня (ЧЧ:ММ)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = editWorkEnd,
                            onValueChange = { editWorkEnd = it },
                            label = { Text("Конец дня (ЧЧ:ММ)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    Text("Дни работы", style = MaterialTheme.typography.labelLarge)
                    WorkDaysSelector(
                        mask = editWorkDaysMask,
                        onMaskChange = { editWorkDaysMask = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                    }
                    AdminFormSection(
                        title = "Сохранение",
                        subtitle = "Применить изменения или вернуться без записи"
                    ) {
                    if (editError != null) {
                        Text(
                            text = editError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(
                        onClick = {
                            if (editName.isBlank() || editCity.isBlank() || editAddress.isBlank()) {
                                editError = "Заполните название, город и адрес"
                                return@Button
                            }
                            editError = null
                            scope.launch {
                                val session = SupabaseClient.client.auth.currentSessionOrNull()
                                if (session == null) {
                                    editError = "Нет сессии"
                                    return@launch
                                }
                                val full = editFull.ifBlank { editShort }
                                val wsPg = adminTimeToPg(editWorkStart, LocalTime.of(8, 0))
                                val wePg = adminTimeToPg(editWorkEnd, LocalTime.of(22, 0))
                                val wsTime = LocationSchedule.parseTimeOrDefault(wsPg, LocalTime.MIDNIGHT)
                                val weTime = LocationSchedule.parseTimeOrDefault(wePg, LocalTime.MIDNIGHT)
                                if (!weTime.isAfter(wsTime)) {
                                    editError = "Конец рабочего дня должен быть позже начала"
                                    return@launch
                                }
                                if (editWorkDaysMask == 0) {
                                    editError = "Выберите хотя бы один рабочий день"
                                    return@launch
                                }
                                LocationsRepository.updateLocation(
                                    locationId = loc.id,
                                    accessToken = session.accessToken,
                                    name = editName.trim(),
                                    city = editCity.trim(),
                                    address = editAddress.trim(),
                                    shortDescription = editShort.trim(),
                                    fullDescription = full,
                                    photoUrl = editPhotoUrl.ifBlank { null },
                                    isPublished = editPublished,
                                    priceHourMinor = editPriceMinor.toIntOrNull(),
                                    currency = editCurrency.ifBlank { "BYN" },
                                    tariffName = editTariff.ifBlank { null },
                                    slotDurationMinutes = editSlotMinutes.coerceIn(15, 480),
                                    workTimeStart = wsPg,
                                    workTimeEnd = wePg,
                                    workDaysMask = editWorkDaysMask
                                )
                                    .onSuccess {
                                        refreshKey++
                                        selectedLocation = loc.copy(
                                            name = editName.trim(),
                                            city = editCity.trim(),
                                            address = editAddress.trim(),
                                            shortDescription = editShort.trim(),
                                            fullDescription = full,
                                            photoUrl = editPhotoUrl.ifBlank { null },
                                            isPublished = editPublished,
                                            priceHourMinor = editPriceMinor.toIntOrNull(),
                                            currency = editCurrency.ifBlank { "BYN" },
                                            tariffName = editTariff.ifBlank { null },
                                            slotDurationMinutes = editSlotMinutes.coerceIn(15, 480),
                                            workTimeStart = wsPg,
                                            workTimeEnd = wePg,
                                            workDaysMask = editWorkDaysMask
                                        )
                                        editError = null
                                        editLocationSaved = true
                                    }
                                    .onFailure { e ->
                                        editError = e.message ?: "Ошибка сохранения"
                                        editLocationSaved = false
                                    }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = if (editLocationSaved) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        }
                    ) {
                        Text(if (editLocationSaved) "Сохранено" else "Сохранить изменения")
                    }
                    OutlinedButton(
                        onClick = { screen = "detail" },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Отмена")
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
private fun AdminLocationListCard(
    loc: LocationRow,
    onClick: () -> Unit,
    selected: Boolean = false
) {
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = if (selected) {
            AppCardDefaults.colors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            )
        } else {
            AppCardDefaults.colors()
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(72.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                if (!loc.photoUrl.isNullOrBlank()) {
                    AppPhotoThumb(
                        url = loc.photoUrl,
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(12.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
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
                    text = loc.name,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${loc.city} · ${loc.address}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val desc = loc.shortDescription.trim().ifBlank { null }
                Text(
                    text = desc ?: "Без описания",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (desc == null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (loc.isPublished) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ) {
                        Text(
                            text = if (loc.isPublished) "В каталоге" else "Черновик",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (loc.isPublished) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                    }
                    val pl = loc.priceDisplayLine()
                    if (!pl.isNullOrBlank()) {
                        Text(
                            text = pl,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}
