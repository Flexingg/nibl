package com.bytelog.app.ui.diary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
internal fun GoalBar(progress: Float, color: Color) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.11f)
    Canvas(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape)) {
        val fill = size.width * progress.coerceIn(0f, 1f)
        val end = fill.coerceAtLeast(size.height)
        val start = if (fill > 0f) end + 3.dp.toPx() else 0f
        val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        if (fill > 0f) drawRoundRect(color, size = size.copy(width = end), cornerRadius = radius)
        if (start < size.width) drawRoundRect(track, androidx.compose.ui.geometry.Offset(start, 0f),
            size.copy(width = size.width - start), radius)
    }
}
