package com.example.coworking

import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.coworking.supabase.AuthHelper
import com.example.coworking.supabase.FavoriteLocationsRepository
import com.example.coworking.supabase.LocationRecentRepository
import com.example.coworking.supabase.LocationSchedule
import com.example.coworking.supabase.LocationWorkDays
import com.example.coworking.supabase.LocationsRepository
import com.example.coworking.supabase.RoomsRepository
import com.example.coworking.supabase.SupabaseClient
import com.example.coworking.ui.components.AppCard
import com.example.coworking.ui.components.AppPhotoThumb
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime
internal data class LocationUi(
    val id: String,
    val name: String,
    val city: String,
    val address: String,
    val shortDescription: String,
    val fullDescription: String,
    val photoUrl: String? = null,
    /** Макс. вместимость среди комнат локации (для фильтра). */
    val maxRoomCapacity: Int = 0,
    /** Строка цены/тарифа для карточки. */
    val priceDisplay: String? = null,
    /** Почасовая цена в минимальных единицах валюты (для расчёта брони). */
    val priceHourMinor: Int? = null,
    val currency: String? = null,
    val slotDurationMinutes: Int = 120,
    val workTimeStart: String? = null,
    val workTimeEnd: String? = null,
    val workDaysMask: Int = LocationWorkDays.ALL_DAYS_MASK
)

private fun formatFilterTime(time: LocalTime): String =
    String.format("%02d:%02d", time.hour, time.minute)

private data class LocationCatalogFilters(
    val minCapacityText: String = "",
    val onlyFavorites: Boolean = false,
    val weekdaysMask: Int = 0,
    val onlyOpenNow: Boolean = false,
    val timeFrom: LocalTime? = null,
    val timeTo: LocalTime? = null
) {
    fun hasActive(): Boolean =
        minCapacityText.isNotBlank() ||
            onlyFavorites ||
            weekdaysMask != 0 ||
            onlyOpenNow ||
            timeFrom != null ||
            timeTo != null

    fun activeCount(): Int = listOf(
        minCapacityText.isNotBlank(),
        onlyFavorites,
        weekdaysMask != 0,
        onlyOpenNow,
        timeFrom != null,
        timeTo != null
    ).count { it }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocationFiltersSheet(
    draft: LocationCatalogFilters,
    onDraftChange: (LocationCatalogFilters) -> Unit,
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
        OutlinedTextField(
            value = draft.minCapacityText,
            onValueChange = { onDraftChange(draft.copy(minCapacityText = it.filter { ch -> ch.isDigit() })) },
            label = { Text("Мин. вместимость комнаты") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.onlyFavorites,
                onClick = { onDraftChange(draft.copy(onlyFavorites = !draft.onlyFavorites)) },
                label = { Text("Только избранное") }
            )
            FilterChip(
                selected = draft.onlyOpenNow,
                onClick = { onDraftChange(draft.copy(onlyOpenNow = !draft.onlyOpenNow)) },
                label = { Text("Открыто сейчас") }
            )
        }
        Text("Дни работы", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DayOfWeek.entries.forEachIndexed { index, dow ->
                val bit = LocationWorkDays.maskFromDayOfWeek(dow)
                val selected = draft.weekdaysMask != 0 && (draft.weekdaysMask and bit) != 0
                FilterChip(
                    selected = selected,
                    onClick = {
                        val next = if (selected) draft.weekdaysMask and bit.inv() else draft.weekdaysMask or bit
                        onDraftChange(draft.copy(weekdaysMask = next))
                    },
                    label = { Text(LocationWorkDays.DAY_LABELS[index]) }
                )
            }
        }
        Text("Время работы", style = MaterialTheme.typography.labelMedium)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    val initial = draft.timeFrom ?: LocalTime.of(9, 0)
                    TimePickerDialog(
                        context,
                        { _, hour, minute -> onDraftChange(draft.copy(timeFrom = LocalTime.of(hour, minute))) },
                        initial.hour,
                        initial.minute,
                        true
                    ).show()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(draft.timeFrom?.let { formatFilterTime(it) } ?: "С (время)", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    val initial = draft.timeTo ?: draft.timeFrom ?: LocalTime.of(18, 0)
                    TimePickerDialog(
                        context,
                        { _, hour, minute -> onDraftChange(draft.copy(timeTo = LocalTime.of(hour, minute))) },
                        initial.hour,
                        initial.minute,
                        true
                    ).show()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(draft.timeTo?.let { formatFilterTime(it) } ?: "До (время)", maxLines = 1)
            }
        }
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

internal val mockLocations = listOf(
    LocationUi(
        id = "1",
        name = "City Center Coworking",
        city = "Минск",
        address = "ул. Независимости, 10",
        shortDescription = "Современный коворкинг в центре города.",
        fullDescription = "Современный коворкинг в центре Минска с гибкими рабочими местами, несколькими переговорными комнатами и зоной отдыха. Подходит для небольших команд и фрилансеров."
    ),
    LocationUi(
        id = "2",
        name = "Tech Hub",
        city = "Минск",
        address = "пр. Победителей, 5",
        shortDescription = "IT‑пространство рядом с метро.",
        fullDescription = "IT‑пространство рядом с метро с акцентом на команды разработки: быстрый интернет, переговорные, комната для митапов, кухня и лаундж‑зона."
    ),
    LocationUi(
        id = "3",
        name = "Creative Space",
        city = "Гродно",
        address = "ул. Советская, 25",
        shortDescription = "Тихое пространство для обучения и работы.",
        fullDescription = "Тихое пространство для обучения и проектной работы: рабочие места, небольшие переговорные, проектор и доски для брейнштормов."
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocationsTabContent(
    initialLocationId: String? = null,
    onInitialLocationConsumed: () -> Unit = {}
) {
    var locations by remember { mutableStateOf<List<LocationUi>>(emptyList()) }
    var selectedLocation by remember { mutableStateOf<LocationUi?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var cityQuery by remember { mutableStateOf("") }
    var appliedFilters by remember { mutableStateOf(LocationCatalogFilters()) }
    var draftFilters by remember { mutableStateOf(LocationCatalogFilters()) }
    var showFiltersSheet by remember { mutableStateOf(false) }
    val filtersSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var favoriteIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var recentIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var refreshKey by remember { mutableStateOf(0) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(refreshKey) {
        loading = true
        loadError = null
        val session = SupabaseClient.client.auth.currentSessionOrNull()
        if (session == null) {
            loading = false
            locations = mockLocations
            loadError = "Нет сессии — показаны тестовые данные."
            return@LaunchedEffect
        }
        val token = session.accessToken
        val userId = AuthHelper.extractUserIdFromAccessToken(token)
        LocationsRepository.getPublishedLocations(token)
            .onSuccess { list ->
                val locIds = list.map { it.id }
                val maxByLoc = RoomsRepository.getRoomsForLocations(locIds, token)
                    .getOrElse { emptyList() }
                    .groupBy { it.locationId }
                    .mapValues { (_, rooms) -> rooms.maxOfOrNull { it.capacity } ?: 0 }

                locations = list.map { loc ->
                    LocationUi(
                        id = loc.id,
                        name = loc.name,
                        city = loc.city,
                        address = loc.address,
                        shortDescription = loc.shortDescription,
                        fullDescription = loc.fullDescription ?: "",
                        photoUrl = loc.photoUrl,
                        maxRoomCapacity = maxByLoc[loc.id] ?: 0,
                        priceDisplay = loc.priceDisplayLine(),
                        priceHourMinor = loc.priceHourMinor,
                        currency = loc.currency,
                        slotDurationMinutes = loc.slotDurationMinutes,
                        workTimeStart = loc.workTimeStart,
                        workTimeEnd = loc.workTimeEnd,
                        workDaysMask = loc.workDaysMask
                    )
                }
                if (userId != null) {
                    FavoriteLocationsRepository.listLocationIds(userId, token)
                        .onSuccess { favoriteIds = it }
                    LocationRecentRepository.listRecentLocationIds(userId, token)
                        .onSuccess { recentIds = it }
                }
                loading = false
            }
            .onFailure { e ->
                locations = mockLocations
                loadError = e.message
                loading = false
            }
    }

    LaunchedEffect(locations, initialLocationId) {
        val id = initialLocationId ?: return@LaunchedEffect
        if (locations.isEmpty()) return@LaunchedEffect
        locations.find { it.id == id }?.let { loc ->
            selectedLocation = loc
            onInitialLocationConsumed()
        }
    }

    val minCap = appliedFilters.minCapacityText.toIntOrNull()
    val filtered = remember(
        locations, cityQuery, minCap, appliedFilters, favoriteIds, recentIds
    ) {
        val q = cityQuery.trim()
        val f = appliedFilters
        locations
            .asSequence()
            .filter { loc ->
                if (q.isEmpty()) true
                else loc.name.contains(q, ignoreCase = true) || loc.city.contains(q, ignoreCase = true)
            }
            .filter { loc -> minCap == null || loc.maxRoomCapacity >= minCap }
            .filter { loc -> !f.onlyFavorites || loc.id in favoriteIds }
            .filter { loc -> LocationWorkDays.matchesWeekdayFilter(loc.workDaysMask, f.weekdaysMask) }
            .filter { loc ->
                !f.onlyOpenNow || LocationWorkDays.isOpenNow(loc.workDaysMask, loc.workTimeStart, loc.workTimeEnd)
            }
            .filter { loc ->
                LocationWorkDays.matchesTimeFilter(
                    loc.workTimeStart,
                    loc.workTimeEnd,
                    f.timeFrom,
                    f.timeTo
                )
            }
            .sortedWith(
                compareBy<LocationUi> { loc ->
                    val r = recentIds.indexOf(loc.id)
                    if (r == -1) 10_000 else r
                }.thenBy { it.name }
            )
            .toList()
    }

    if (selectedLocation == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Локации",
                style = MaterialTheme.typography.headlineMedium
            )
            if (loadError != null) {
                Text(
                    text = loadError!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = cityQuery,
                    onValueChange = { cityQuery = it },
                    label = { Text("Поиск по городу или названию") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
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
                        Icon(
                            imageVector = Icons.Outlined.FilterList,
                            contentDescription = "Фильтры"
                        )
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
                    LocationFiltersSheet(
                        draft = draftFilters,
                        onDraftChange = { draftFilters = it },
                        onApply = {
                            appliedFilters = draftFilters
                            showFiltersSheet = false
                        },
                        onReset = { draftFilters = LocationCatalogFilters() },
                        onDismiss = { showFiltersSheet = false }
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                    items(filtered) { location ->
                        val session = SupabaseClient.client.auth.currentSessionOrNull()
                        val token = session?.accessToken
                        val userId = token?.let { AuthHelper.extractUserIdFromAccessToken(it) }
                        val fav = location.id in favoriteIds
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedLocation = location }
                    ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppPhotoThumb(
                                    url = location.photoUrl,
                                    modifier = Modifier
                                        .height(88.dp)
                                        .width(100.dp),
                                    shape = RoundedCornerShape(8.dp)
                                )
                        Column(
                                    modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = location.name,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = location.city,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                                    if (location.maxRoomCapacity > 0) {
                            Text(
                                            text = "Комнаты до ${location.maxRoomCapacity} чел.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!location.priceDisplay.isNullOrBlank()) {
                                        Text(
                                            text = location.priceDisplay!!,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                    LocationSchedule.formatWorkScheduleLine(
                                        location.workTimeStart,
                                        location.workTimeEnd,
                                        location.workDaysMask
                                    )?.let { wh ->
                                        Text(
                                            text = "График: $wh",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                            Text(
                                text = location.shortDescription,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2
                                    )
                                }
                                if (userId != null && token != null) {
                                    IconButton(onClick = {
                                        scope.launch {
                                            if (fav) {
                                                FavoriteLocationsRepository.remove(userId, location.id, token)
                                                    .onSuccess {
                                                        favoriteIds = favoriteIds - location.id
                                                    }
                                            } else {
                                                FavoriteLocationsRepository.add(userId, location.id, token)
                                                    .onSuccess {
                                                        favoriteIds = favoriteIds + location.id
                                                    }
                                            }
                                        }
                                    }) {
                                        Icon(
                                            imageVector = if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                            contentDescription = if (fav) "Убрать из избранного" else "В избранное",
                                            tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        LocationDetailsContent(
            location = selectedLocation!!,
            onBack = { selectedLocation = null }
        )
    }
}
