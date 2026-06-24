package com.example.coworking.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Единый стиль карточек: фон [ColorScheme.surfaceContainerLow], скругление 12dp, лёгкая тень.
 */
object AppCardDefaults {
    val cornerRadius = 12.dp

    val shape: Shape
        @Composable get() = RoundedCornerShape(cornerRadius)

    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow
    ): CardColors {
        val scheme = MaterialTheme.colorScheme
        return CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = scheme.onSurface
        )
    }

    @Composable
    fun elevation(defaultElevation: Dp = 1.dp): CardElevation =
        CardDefaults.cardElevation(defaultElevation = defaultElevation)
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    shape: Shape = AppCardDefaults.shape,
    colors: CardColors = AppCardDefaults.colors(),
    elevation: CardElevation = AppCardDefaults.elevation(),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = shape,
        colors = colors,
        elevation = elevation,
        content = content
    )
}
