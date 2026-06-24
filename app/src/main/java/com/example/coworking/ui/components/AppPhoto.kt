package com.example.coworking.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/** Широкое фото: пропорции сохраняются, без растягивания (вписывание в рамку). */
@Composable
fun AppPhotoBanner(
    url: String?,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    shape: Shape = RoundedCornerShape(12.dp)
) {
    if (url.isNullOrBlank()) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = url,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
    }
}

/** Миниатюра в фиксированной рамке: обрезка по краям, без искажения пропорций. */
@Composable
fun AppPhotoThumb(
    url: String?,
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    contentDescription: String? = null
) {
    if (url.isNullOrBlank()) return
    Box(
        modifier = modifier.clip(shape),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = url,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}
