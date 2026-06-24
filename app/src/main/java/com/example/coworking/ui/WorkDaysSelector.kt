package com.example.coworking.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.coworking.supabase.LocationWorkDays
import java.time.DayOfWeek

@Composable
fun WorkDaysSelector(
    mask: Int,
    onMaskChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DayOfWeek.entries.forEachIndexed { index, dow ->
            val selected = LocationWorkDays.isOpenOn(mask, dow)
            FilterChip(
                selected = selected,
                onClick = { onMaskChange(LocationWorkDays.toggleDay(mask, dow)) },
                label = { Text(LocationWorkDays.DAY_LABELS[index]) }
            )
        }
    }
}
