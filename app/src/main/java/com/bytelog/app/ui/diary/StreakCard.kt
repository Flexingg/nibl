package com.bytelog.app.ui.diary

import com.bytelog.app.ui.theme.SaltDisplay
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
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
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (open) ProgressSheet(viewModel, onReports) { open = false }
    val goal = flameColor(Flame.GOAL)
    val logged = flameColor(Flame.LOGGED)
    Surface(onClick = { open = true }, contentColor = colors.onSurface, shape = MaterialTheme.shapes.extraLarge, color = androidx.compose.ui.graphics.lerp(colors.surfaceContainer.copy(alpha = 1f), colors.primary, 0.085f)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${streak.count}-day streak", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontFamily = SaltDisplay)
                Text("Logged", color = logged, style = MaterialTheme.typography.labelSmall)
                Text("  •  ", color = colors.outline)
                Text("On goal", color = goal, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Default.CalendarMonth, "Open progress calendar and weekly rewind",
                    Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                streak.week.forEach { (day, flame) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val tint = flameColor(flame)
                        Box(Modifier.size(33.dp).background(tint.copy(alpha = if (flame == Flame.EMPTY) 0.08f else 0.16f), CircleShape),
                            contentAlignment = Alignment.Center) {
                            DayFlame(day, flame, Modifier.size(23.dp))
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun flameColor(flame: Flame): Color {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surfaceContainer.luminance() < 0.4f
    return when (flame) {
        Flame.EMPTY -> colors.outline
        Flame.GOAL -> if (dark) Color(0xFF5DDBAD) else Color(0xFF00815C)
        Flame.LOGGED -> if (dark) Color(0xFFFFA065) else Color(0xFFBF5000)
    }
}

@Composable
internal fun DayFlame(day: java.time.LocalDate, flame: Flame, modifier: Modifier) {
    val status = when (flame) {
        Flame.EMPTY -> "No food logged"
        Flame.LOGGED -> "Food logged"
        Flame.GOAL -> "Calorie goal met"
    }
    Icon(
        if (flame == Flame.EMPTY) Icons.Outlined.LocalFireDepartment else Icons.Filled.LocalFireDepartment,
        "$day, $status", modifier, tint = flameColor(flame)
    )
}
