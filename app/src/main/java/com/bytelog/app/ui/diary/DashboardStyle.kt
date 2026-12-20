package com.bytelog.app.ui.diary

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
internal fun GoalBar(progress: Float, color: Color) {
    WavyLinearProgress(progress, color, Modifier.fillMaxWidth(), height = 10.dp, amplitude = 2.6.dp)
}
