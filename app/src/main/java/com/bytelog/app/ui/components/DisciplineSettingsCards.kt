package com.bytelog.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.discipline.DisciplineConfig
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.wear.shared.WearNudgeConfig
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

@Composable
fun DisciplineSettingsCard(
    settingsRepository: SettingsRepository,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val cfg by settingsRepository.disciplineConfig.collectAsState(initial = DisciplineConfig())
    val todayStr = LocalDate.now().toString()
    val closedManually = cfg.kitchenClosedManualDate == todayStr

    CollapsibleCard(
        title = "Discipline & Kitchen Closed",
        icon = Icons.Default.LockClock,
        modifier = modifier,
        summary = buildList {
            if (cfg.weeklyCalorieBankEnabled) add("Weekly Bank")
            if (cfg.preLogWarningEnabled) add("Overage Warning")
            if (cfg.kitchenAutoCloseEnabled) add("Auto-close ${formatHrMin(cfg.kitchenAutoCloseHour, cfg.kitchenAutoCloseMinute)}")
        }.joinToString(" · ").ifEmpty { "Calorie bank, overage warnings & auto kitchen close" },
        spacing = 10.dp
    ) {
        // 1. Weekly Calorie Bank
        ToggleSettingRow(
            title = "Weekly Calorie Bank",
            subtitle = "Roll unused calories across 7 days and show your banked balance on the main calorie card.",
            checked = cfg.weeklyCalorieBankEnabled,
            onCheckedChange = { on -> scope.launch { settingsRepository.updateDisciplineConfig { it.copy(weeklyCalorieBankEnabled = on) } } }
        )
        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))

        // 2. Pre-log Overage Warning
        ToggleSettingRow(
            title = "Pre-Log Overage Warning",
            subtitle = "Before logging anything over your daily goal, show the theorized weight gain (3,500 kcal ≈ 1 lb).",
            checked = cfg.preLogWarningEnabled,
            onCheckedChange = { on -> scope.launch { settingsRepository.updateDisciplineConfig { it.copy(preLogWarningEnabled = on) } } }
        )
        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))

        // 3. Kitchen Closed (Auto + Manual)
        ToggleSettingRow(
            title = "Auto-Close Kitchen at Night",
            subtitle = "Automatically closes the kitchen after cutoff once you've logged at least ${cfg.kitchenAutoCloseMinCalories} kcal. Reopens automatically at midnight.",
            checked = cfg.kitchenAutoCloseEnabled,
            onCheckedChange = { on -> scope.launch { settingsRepository.updateDisciplineConfig { it.copy(kitchenAutoCloseEnabled = on) } } }
        )

        if (cfg.kitchenAutoCloseEnabled) {
            Text("Cutoff time", color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(19 to 30, 20 to 0, 20 to 30, 21 to 0, 21 to 30).forEach { (h, m) ->
                    val selected = cfg.kitchenAutoCloseHour == h && cfg.kitchenAutoCloseMinute == m
                    FilterChip(
                        selected = selected,
                        onClick = { scope.launch { settingsRepository.updateDisciplineConfig { it.copy(kitchenAutoCloseHour = h, kitchenAutoCloseMinute = m) } } },
                        label = { Text(formatHrMin(h, m), fontSize = 11.sp) }
                    )
                }
            }
            Text("Minimum calories logged to auto-close", color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(500, 800, 1200, 1500).forEach { minCal ->
                    FilterChip(
                        selected = cfg.kitchenAutoCloseMinCalories == minCal,
                        onClick = { scope.launch { settingsRepository.updateDisciplineConfig { it.copy(kitchenAutoCloseMinCalories = minCal) } } },
                        label = { Text("$minCal kcal", fontSize = 11.sp) }
                    )
                }
            }
        }

        OutlinedButton(
            onClick = {
                scope.launch {
                    settingsRepository.updateDisciplineConfig { cur ->
                        if (closedManually) cur.copy(kitchenClosedManualDate = null, kitchenReopenedDate = todayStr)
                        else cur.copy(kitchenClosedManualDate = todayStr, kitchenReopenedDate = null)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                if (closedManually) "Reopen Kitchen Now" else "Close Kitchen Until Midnight",
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun WearNudgesSettingsCard(
    settingsRepository: SettingsRepository,
    onSyncWatch: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val cfg by settingsRepository.wearNudgeConfig.collectAsState(initial = WearNudgeConfig())

    fun save(next: WearNudgeConfig) {
        scope.launch {
            settingsRepository.saveWearNudgeConfig(next)
            onSyncWatch()
        }
    }

    CollapsibleCard(
        title = "Watch Nudges (Wear OS)",
        icon = Icons.Default.Watch,
        modifier = modifier,
        summary = if (cfg.enabled) "Water every ${cfg.waterIntervalHours}h · Meal check ${formatHrMin(cfg.mealCheckinHour, 0)}" else "Off",
        spacing = 10.dp
    ) {
        ToggleSettingRow(
            title = "Enable Watch Haptic Nudges",
            subtitle = "Gentle wrist reminders synced to your Wear OS watch if you haven't logged water or meals.",
            checked = cfg.enabled,
            onCheckedChange = { save(cfg.copy(enabled = it)) }
        )
        if (cfg.enabled) {
            Text("Water reminder interval", color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Off", 2 to "2h", 3 to "3h", 4 to "4h").forEach { (hrs, label) ->
                    FilterChip(
                        selected = cfg.waterIntervalHours == hrs,
                        onClick = { save(cfg.copy(waterIntervalHours = hrs)) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
            Text("Meal check-in nudge (if 0 kcal logged)", color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Off", 13 to "1 PM", 14 to "2 PM", 15 to "3 PM").forEach { (hr, label) ->
                    FilterChip(
                        selected = cfg.mealCheckinHour == hr,
                        onClick = { save(cfg.copy(mealCheckinHour = hr)) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
            Text(
                "Quiet hours: ${formatHrMin(cfg.quietStartHour, 0)} – ${formatHrMin(cfg.quietEndHour, 0)}",
                color = cs.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatHrMin(hour: Int, minute: Int): String {
    val h = if (hour == 0) 12 else if (hour > 12) hour - 12 else hour
    val ampm = if (hour >= 12) "PM" else "AM"
    return if (minute == 0) "$h $ampm" else String.format(Locale.US, "%d:%02d %s", h, minute, ampm)
}
