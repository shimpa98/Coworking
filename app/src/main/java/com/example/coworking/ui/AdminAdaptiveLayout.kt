package com.example.coworking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.coworking.supabase.LocationRow

/** Минимальная ширина для планшета в альбомной ориентации (master-detail + rail). */
val AdminTabletBreakpoint = 840.dp

val AdminMasterPaneWidth = 380.dp

val AdminLocationScreens = setOf("list", "detail", "edit", "rooms", "room_new", "room_edit")

/** На планшете эти экраны занимают всю область справа от rail (без master-списка). */
val AdminLocationEditorScreens = setOf("create", "edit", "room_new", "room_edit")

fun adminShowLocationMasterList(screen: String): Boolean =
    screen in AdminLocationScreens && screen !in AdminLocationEditorScreens

enum class AdminNavSection {
    Locations, Stats, Payments, Settings
}

fun adminNavSectionForScreen(screen: String): AdminNavSection = when (screen) {
    "stats" -> AdminNavSection.Stats
    "payments" -> AdminNavSection.Payments
    "settings" -> AdminNavSection.Settings
    else -> AdminNavSection.Locations
}

fun Modifier.adminPaneWidth(isWide: Boolean): Modifier =
    if (isWide) fillMaxWidth() else fillMaxWidth(0.95f)

@Composable
fun AdminAdaptiveShell(
    screen: String,
    onNavigateLocations: () -> Unit,
    onNavigateStats: () -> Unit,
    onNavigatePayments: () -> Unit,
    onNavigateSettings: () -> Unit,
    showMasterList: Boolean,
    masterList: @Composable () -> Unit,
    content: @Composable (isWide: Boolean) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= AdminTabletBreakpoint

        if (isWide) {
            Row(Modifier.fillMaxSize()) {
                AdminNavigationRail(
                    selected = adminNavSectionForScreen(screen),
                    onLocations = onNavigateLocations,
                    onStats = onNavigateStats,
                    onPayments = onNavigatePayments,
                    onSettings = onNavigateSettings
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (showMasterList) {
                        Surface(
                            modifier = Modifier
                                .width(AdminMasterPaneWidth)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(16.dp),
                            tonalElevation = 1.dp
                        ) {
                            masterList()
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(
                                if (showMasterList) {
                                    Modifier.widthIn(max = 920.dp)
                                } else {
                                    Modifier.fillMaxWidth()
                                }
                            )
                    ) {
                        content(true)
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    content(false)
                }
                AdminPhoneBottomBar(
                    selected = adminNavSectionForScreen(screen),
                    onLocations = onNavigateLocations,
                    onStats = onNavigateStats,
                    onPayments = onNavigatePayments,
                    onSettings = onNavigateSettings
                )
            }
        }
    }
}

@Composable
fun AdminNavigationRail(
    selected: AdminNavSection,
    onLocations: () -> Unit,
    onStats: () -> Unit,
    onPayments: () -> Unit,
    onSettings: () -> Unit
) {
    NavigationRail(modifier = Modifier.fillMaxHeight()) {
        NavigationRailItem(
            selected = selected == AdminNavSection.Locations,
            onClick = onLocations,
            icon = { Icon(Icons.Outlined.LocationOn, contentDescription = "Локации") },
            label = { Text("Локации") }
        )
        NavigationRailItem(
            selected = selected == AdminNavSection.Stats,
            onClick = onStats,
            icon = { Icon(Icons.Outlined.BarChart, contentDescription = "Статистика") },
            label = { Text("Статистика") }
        )
        NavigationRailItem(
            selected = selected == AdminNavSection.Payments,
            onClick = onPayments,
            icon = { Icon(Icons.Outlined.Payments, contentDescription = "Оплаты") },
            label = { Text("Оплаты") }
        )
        NavigationRailItem(
            selected = selected == AdminNavSection.Settings,
            onClick = onSettings,
            icon = { Icon(Icons.Outlined.Settings, contentDescription = "Настройки") },
            label = { Text("Настройки") }
        )
    }
}

@Composable
fun AdminPhoneBottomBar(
    selected: AdminNavSection,
    onLocations: () -> Unit,
    onStats: () -> Unit,
    onPayments: () -> Unit,
    onSettings: () -> Unit
) {
    NavigationBar {
        NavigationBarItem(
            selected = selected == AdminNavSection.Locations,
            onClick = onLocations,
            icon = { Icon(Icons.Outlined.LocationOn, contentDescription = "Локации") },
            label = { Text("Локации") }
        )
        NavigationBarItem(
            selected = selected == AdminNavSection.Stats,
            onClick = onStats,
            icon = { Icon(Icons.Outlined.BarChart, contentDescription = "Статистика") },
            label = { Text("Статистика") }
        )
        NavigationBarItem(
            selected = selected == AdminNavSection.Payments,
            onClick = onPayments,
            icon = { Icon(Icons.Outlined.Payments, contentDescription = "Оплаты") },
            label = { Text("Оплаты") }
        )
        NavigationBarItem(
            selected = selected == AdminNavSection.Settings,
            onClick = onSettings,
            icon = { Icon(Icons.Outlined.Settings, contentDescription = "Настройки") },
            label = { Text("Настройки") }
        )
    }
}

@Composable
fun AdminScreenTitle(
    isWide: Boolean,
    modifier: Modifier = Modifier
) {
    if (!isWide) {
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Панель администратора локаций",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Text(
                text = "Локации, статистика, оплаты и настройки",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Панель администратора",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Локации, статистика, оплаты и настройки",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AdminLocationsMasterPane(
    locations: List<LocationRow>,
    selectedLocationId: String?,
    isLoading: Boolean,
    loadError: String?,
    onSelect: (LocationRow) -> Unit,
    onCreate: () -> Unit,
    locationCard: @Composable (LocationRow, Boolean, () -> Unit) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Мои локации", style = MaterialTheme.typography.titleMedium)
            if (!isLoading && locations.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(percent = 50),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = locations.size.toString(),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        if (loadError != null) {
            Text(
                text = loadError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                locations.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Нет локаций",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(locations, key = { it.id }) { loc ->
                        locationCard(loc, loc.id == selectedLocationId) { onSelect(loc) }
                    }
                }
            }
        }
        Button(
            onClick = onCreate,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text("Новая локация")
        }
    }
}

/** Две колонки на широком экране, одна на телефоне. */
@Composable
fun AdminWideTwoColumns(
    isWide: Boolean,
    modifier: Modifier = Modifier,
    spacing: Dp = 12.dp,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit
) {
    if (isWide) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing)
        ) {
            Column(Modifier.weight(1f)) { left() }
            Column(Modifier.weight(1f)) { right() }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) {
            left()
            right()
        }
    }
}
