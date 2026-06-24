package com.example.coworking

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.coworking.supabase.AuthHelper
import com.example.coworking.supabase.BookingPricing
import com.example.coworking.supabase.BookingRow
import com.example.coworking.supabase.BookingsRepository
import com.example.coworking.supabase.LocationsRepository
import com.example.coworking.supabase.RoomsRepository
import com.example.coworking.supabase.SeatsRepository
import com.example.coworking.supabase.SupabaseClient
import com.example.coworking.supabase.TeamsRepository
import com.example.coworking.ui.components.AppCard
import com.example.coworking.ui.components.AppCardDefaults
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val bookingDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private fun seatNumberFromLabel(label: String?): String? =
    label?.let { Regex("(\\d+)").find(it)?.groupValues?.getOrNull(1) }

private fun seatLabelFromId(seatNames: Map<String, String>, seatId: String?): String =
    seatId?.let { seatNames[it] ?: it } ?: "-"

internal enum class BookingStatusFilter {
    UPCOMING,
    COMPLETED,
    CANCELLED,
    ALL
}

internal data class BookingCatalogFilters(
    val locationId: String? = null,
    val statusFilter: BookingStatusFilter = BookingStatusFilter.UPCOMING,
    val dateFrom: LocalDate? = null,
    val dateTo: LocalDate? = null,
    val paymentStatus: String? = null,
    val teamBookings: Boolean? = null,
    val includePast: Boolean = false
) {
    fun hasActive(): Boolean =
        locationId != null ||
            statusFilter != BookingStatusFilter.UPCOMING ||
            dateFrom != null ||
            dateTo != null ||
            paymentStatus != null ||
            teamBookings != null ||
            includePast

    fun activeCount(): Int = listOf(
        locationId != null,
        statusFilter != BookingStatusFilter.UPCOMING,
        dateFrom != null,
        dateTo != null,
        paymentStatus != null,
        teamBookings != null,
        includePast
    ).count { it }
}

internal fun bookingIsCancelled(b: BookingRow): Boolean =
    b.status == "cancelled" || b.cancelledAt != null

internal fun bookingIsPast(b: BookingRow, zone: ZoneId, now: LocalDateTime = LocalDateTime.now()): Boolean =
    Instant.parse(b.endsAt).atZone(zone).toLocalDateTime().isBefore(now)

internal fun bookingMatchesFilters(
    b: BookingRow,
    filters: BookingCatalogFilters,
    zone: ZoneId,
    now: LocalDate = LocalDate.now(),
    nowDt: LocalDateTime = LocalDateTime.now()
): Boolean {
    if (filters.locationId != null && b.locationId != filters.locationId) return false

    val startDay = Instant.parse(b.startsAt).atZone(zone).toLocalDate()
    if (filters.dateFrom != null && startDay.isBefore(filters.dateFrom)) return false
    if (filters.dateTo != null && startDay.isAfter(filters.dateTo)) return false

    when (filters.teamBookings) {
        true -> if (b.teamId.isNullOrBlank()) return false
        false -> if (!b.teamId.isNullOrBlank()) return false
        null -> Unit
    }

    if (filters.paymentStatus != null && b.paymentStatus != filters.paymentStatus) return false

    val cancelled = bookingIsCancelled(b)
    val past = bookingIsPast(b, zone, nowDt)

    val showPast = filters.includePast ||
        filters.statusFilter == BookingStatusFilter.COMPLETED ||
        filters.statusFilter == BookingStatusFilter.CANCELLED ||
        filters.dateFrom != null ||
        filters.dateTo != null

    return when (filters.statusFilter) {
        BookingStatusFilter.UPCOMING -> !cancelled && (!past || showPast)
        BookingStatusFilter.COMPLETED -> !cancelled && past
        BookingStatusFilter.CANCELLED -> cancelled
        BookingStatusFilter.ALL -> {
            when {
                cancelled -> true
                past -> showPast
                else -> true
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookingFiltersSheet(
    draft: BookingCatalogFilters,
    locationOptions: List<Pair<String, String>>,
    onDraftChange: (BookingCatalogFilters) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Фильтры", style = MaterialTheme.typography.titleLarge)

        Text("Локация", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = draft.locationId == null,
                onClick = { onDraftChange(draft.copy(locationId = null)) },
                label = { Text("Все") }
            )
            locationOptions.forEach { (id, name) ->
                FilterChip(
                    selected = draft.locationId == id,
                    onClick = {
                        onDraftChange(
                            draft.copy(locationId = if (draft.locationId == id) null else id)
                        )
                    },
                    label = { Text(name, maxLines = 1) }
                )
            }
        }

        Text("Статус брони", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                BookingStatusFilter.UPCOMING to "Активные",
                BookingStatusFilter.COMPLETED to "Завершённые",
                BookingStatusFilter.CANCELLED to "Отменённые",
                BookingStatusFilter.ALL to "Все"
            ).forEach { (value, label) ->
                FilterChip(
                    selected = draft.statusFilter == value,
                    onClick = { onDraftChange(draft.copy(statusFilter = value)) },
                    label = { Text(label) }
                )
            }
        }

        Text("Оплата", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = draft.paymentStatus == null,
                onClick = { onDraftChange(draft.copy(paymentStatus = null)) },
                label = { Text("Все") }
            )
            listOf(
                "pending" to "Ожидает",
                "paid" to "Подтверждена",
                "rejected" to "Отклонена"
            ).forEach { (value, label) ->
                FilterChip(
                    selected = draft.paymentStatus == value,
                    onClick = {
                        onDraftChange(
                            draft.copy(paymentStatus = if (draft.paymentStatus == value) null else value)
                        )
                    },
                    label = { Text(label) }
                )
            }
        }

        Text("Тип", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = draft.teamBookings == null,
                onClick = { onDraftChange(draft.copy(teamBookings = null)) },
                label = { Text("Все") }
            )
            FilterChip(
                selected = draft.teamBookings == false,
                onClick = {
                    onDraftChange(draft.copy(teamBookings = if (draft.teamBookings == false) null else false))
                },
                label = { Text("Личные") }
            )
            FilterChip(
                selected = draft.teamBookings == true,
                onClick = {
                    onDraftChange(draft.copy(teamBookings = if (draft.teamBookings == true) null else true))
                },
                label = { Text("Командные") }
            )
        }

        Text("Дата брони", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val initial = draft.dateFrom ?: LocalDate.now()
                    DatePickerDialog(
                        context,
                        { _, y, m, d -> onDraftChange(draft.copy(dateFrom = LocalDate.of(y, m + 1, d))) },
                        initial.year,
                        initial.monthValue - 1,
                        initial.dayOfMonth
                    ).show()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("С ${draft.dateFrom?.format(bookingDateFormat) ?: "—"}", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    val initial = draft.dateTo ?: draft.dateFrom ?: LocalDate.now()
                    DatePickerDialog(
                        context,
                        { _, y, m, d -> onDraftChange(draft.copy(dateTo = LocalDate.of(y, m + 1, d))) },
                        initial.year,
                        initial.monthValue - 1,
                        initial.dayOfMonth
                    ).show()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("По ${draft.dateTo?.format(bookingDateFormat) ?: "—"}", maxLines = 1)
            }
        }

        FilterChip(
            selected = draft.includePast,
            onClick = { onDraftChange(draft.copy(includePast = !draft.includePast)) },
            label = { Text("Показать прошедшие") }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                Text("Сбросить")
            }
            TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text("Отмена")
            }
        }
        Button(onClick = onApply, modifier = Modifier.fillMaxWidth()) {
            Text("Применить")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookingsTabContent() {
    val zone = ZoneId.systemDefault()
    val scope = rememberCoroutineScope()
    var bookings by remember { mutableStateOf<List<BookingRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var locationNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var roomNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var seatNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var appliedFilters by remember { mutableStateOf(BookingCatalogFilters()) }
    var draftFilters by remember { mutableStateOf(BookingCatalogFilters()) }
    var showFiltersSheet by remember { mutableStateOf(false) }
    val filtersSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var cancelTarget by remember { mutableStateOf<BookingRow?>(null) }
    var cancelReason by remember { mutableStateOf("") }
    var currentUserId by remember { mutableStateOf<String?>(null) }
    var teamIdsWhereAdminCanCancel by remember { mutableStateOf<Set<String>>(emptySet()) }

    BackHandler(cancelTarget != null) {
        cancelTarget = null
        cancelReason = ""
    }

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
        currentUserId = userId
        TeamsRepository.listMyMembershipRoles(userId, token)
            .onSuccess { rows ->
                teamIdsWhereAdminCanCancel = rows
                    .filter { it.role.lowercase() in setOf("owner", "admin") }
                    .map { it.teamId }
                    .toSet()
            }
            .onFailure { teamIdsWhereAdminCanCancel = emptySet() }

        BookingsRepository.getVisibleForUser(userId, token)
            .onSuccess { list ->
                bookings = list.sortedBy { Instant.parse(it.startsAt) }

                val locationIds = list.map { it.locationId }.distinct()
                val roomIds = list.mapNotNull { it.roomId }.distinct()
                val seatIds = list.mapNotNull { it.seatId }.distinct()

                LocationsRepository.getByIds(locationIds, token)
                    .onSuccess { rows -> locationNames = rows.associate { it.id to it.name } }
                RoomsRepository.getByIds(roomIds, token)
                    .onSuccess { rows -> roomNames = rows.associate { it.id to it.name } }
                SeatsRepository.getByIds(seatIds, token)
                    .onSuccess { rows ->
                        seatNames = rows.associate { (it.id ?: "") to (seatNumberFromLabel(it.label) ?: it.label.orEmpty()) }
                            .filterKeys { it.isNotBlank() }
                    }

                loading = false
            }
            .onFailure { e ->
                loading = false
                error = e.message ?: "Ошибка загрузки бронирований"
            }
    }

    val shown = remember(bookings, appliedFilters, zone) {
        val nowDt = LocalDateTime.now()
        val nowDate = LocalDate.now()
        bookings
            .filter { bookingMatchesFilters(it, appliedFilters, zone, nowDate, nowDt) }
            .sortedByDescending { Instant.parse(it.startsAt) }
    }

    val locationOptions = remember(bookings, locationNames) {
        bookings.map { it.locationId }.distinct().map { id -> id to (locationNames[id] ?: id) }
            .sortedBy { it.second }
    }

    if (cancelTarget != null) {
        AlertDialog(
            onDismissRequest = { cancelTarget = null; cancelReason = "" },
            title = { Text("Отмена бронирования") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Политика: отмена доступна до начала брони; после отмены слот освобождается для других.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = cancelReason,
                        onValueChange = { cancelReason = it },
                        label = { Text("Причина (необязательно)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val b = cancelTarget ?: return@Button
                        scope.launch {
                            val session = SupabaseClient.client.auth.currentSessionOrNull() ?: return@launch
                            BookingsRepository.cancel(b.id, cancelReason.ifBlank { null }, session.accessToken)
                                .onSuccess {
                                    bookings = bookings.map { row ->
                                        if (row.id == b.id) row.copy(
                                            status = "cancelled",
                                            cancellationReason = cancelReason.ifBlank { null },
                                            cancelledAt = Instant.now().toString()
                                        ) else row
                                    }
                                    cancelTarget = null
                                    cancelReason = ""
                                }
                        }
                    }
                ) { Text("Отменить") }
            },
            dismissButton = {
                TextButton(onClick = { cancelTarget = null; cancelReason = "" }) { Text("Назад") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Бронирования",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = "По умолчанию — только предстоящие. Прошедшие — через фильтры.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            BadgedBox(
                badge = {
                    if (appliedFilters.hasActive()) {
                        Badge { Text(appliedFilters.activeCount().toString()) }
                    }
                }
            ) {
                FilledTonalIconButton(
                    onClick = {
                        draftFilters = appliedFilters
                        showFiltersSheet = true
                    }
                ) {
                    Icon(Icons.Outlined.FilterList, contentDescription = "Фильтры")
                }
            }
        }

        if (appliedFilters.hasActive()) {
            Text(
                text = "Активно фильтров: ${appliedFilters.activeCount()}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (showFiltersSheet) {
            ModalBottomSheet(
                onDismissRequest = { showFiltersSheet = false },
                sheetState = filtersSheetState
            ) {
                BookingFiltersSheet(
                    draft = draftFilters,
                    locationOptions = locationOptions,
                    onDraftChange = { draftFilters = it },
                    onApply = {
                        appliedFilters = draftFilters
                        showFiltersSheet = false
                    },
                    onReset = { draftFilters = BookingCatalogFilters() },
                    onDismiss = { showFiltersSheet = false }
                )
            }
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
        } else if (bookings.isEmpty()) {
            Text(
                text = "У вас пока нет бронирований.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (shown.isEmpty()) {
            Text(
                text = if (appliedFilters.hasActive()) {
                    "Нет броней по выбранным фильтрам."
                } else {
                    "Нет предстоящих броней. Откройте фильтры, чтобы увидеть прошедшие."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown, key = { it.id }) { b ->
                    val start = Instant.parse(b.startsAt).atZone(zone).toLocalDateTime()
                    val end = Instant.parse(b.endsAt).atZone(zone).toLocalDateTime()
                    val isPast = bookingIsPast(b, zone)
                    val isCancelled = bookingIsCancelled(b)
                    val hasTeam = !b.teamId.isNullOrBlank()
                    val canCancelPersonal =
                        currentUserId != null && b.userId == currentUserId && !hasTeam
                    val canCancelTeamAsAdmin =
                        hasTeam && b.teamId!! in teamIdsWhereAdminCanCancel
                    val canCancel = !isCancelled && !isPast &&
                        Instant.now().isBefore(Instant.parse(b.startsAt)) &&
                        (canCancelPersonal || canCancelTeamAsAdmin)

                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = AppCardDefaults.colors(
                            containerColor = when {
                                isCancelled -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                                isPast -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = start.toLocalDate().format(bookingDateFormat),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${start.toLocalTime().toString().take(5)}–${end.toLocalTime().toString().take(5)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (hasTeam) {
                                Text(
                                    text = "Командная бронь",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Text(
                                text = buildString {
                                    append("Локация: ")
                                    append(locationNames[b.locationId] ?: b.locationId)
                                    append(", комната: ")
                                    append(b.roomId?.let { roomNames[it] ?: it } ?: "-")
                                    append(", место: ")
                                    append(seatLabelFromId(seatNames, b.seatId))
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (b.totalPriceMinor != null) {
                                Text(
                                    text = "Сумма: ${BookingPricing.formatMinor(b.totalPriceMinor, b.currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            when {
                                isCancelled -> {
                                    Text(
                                        text = "Отменено",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    if (!b.cancellationReason.isNullOrBlank()) {
                                        Text(
                                            text = "Причина: ${b.cancellationReason}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                isPast -> Text(
                                    text = "Завершено",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> Text(
                                    text = "Активно",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            if (!isCancelled) {
                                val payLabel = when (b.paymentStatus) {
                                    "pending" -> "Оплата: ожидает подтверждения"
                                    "paid" -> "Оплата: подтверждена"
                                    "rejected" -> "Оплата: отклонена"
                                    else -> null
                                }
                                if (payLabel != null) {
                                    Text(
                                        text = payLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (b.paymentStatus == "pending") {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                            if (canCancel) {
                                OutlinedButton(onClick = { cancelTarget = b }) {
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
