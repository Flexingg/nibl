package com.bytelog.app.ui.diary

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.bytelog.app.data.analytics.Flame
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun StreakCard(viewModel: DiaryViewModel, onReports: () -> Unit) {
    val state by viewModel.streak.collectAsState()
    val streak = state ?: return
    val colors = MaterialTheme.colorScheme
    val dark = colors.surfaceContainer.luminance() < 0.4f
    val goal = if (dark) Color(0xFF5DDBAD) else Color(0xFF00815C)
    val logged = if (dark) Color(0xFFFFA065) else Color(0xFFBF5000)
    Surface(onClick = onReports, shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${streak.count}-day streak", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text("Logged", color = logged, style = MaterialTheme.typography.labelSmall)
                Text("  •  ", color = colors.outline)
                Text("On goal", color = goal, style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                streak.week.forEach { (day, flame) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val status = when (flame) {
                            Flame.EMPTY -> "No food logged"
                            Flame.LOGGED -> "Food logged"
                            Flame.GOAL -> "Calorie goal met"
                        }
                        Icon(
                            if (flame == Flame.EMPTY) Icons.Outlined.LocalFireDepartment else Icons.Filled.LocalFireDepartment,
                            "$day, $status", Modifier.size(24.dp),
                            tint = when (flame) {
                                Flame.EMPTY -> colors.outline
                                Flame.LOGGED -> logged
                                Flame.GOAL -> goal
                            }
                        )
                        Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
