package com.bytelog.app.ui.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.reports.*
import com.bytelog.app.ui.theme.*
import kotlin.math.roundToInt

internal enum class ProgressTab(val title: String) {
    OVERVIEW("Overview"), CALORIES("Calories"), MACROS("Macros"), WEIGHT("Weight"),
    WATER("Water"), ACTIVITY("Activity"), COMPARE("Compare")
}

internal val summarySections = setOf(
    ReportSectionId.NUTRITION_MACROS, ReportSectionId.WEIGHT_TDEE, ReportSectionId.HYDRATION
)

@Composable
internal fun ProgressTabs(selected: ProgressTab, select: (ProgressTab) -> Unit) {
    val tabs = ProgressTab.entries.filter {
        it != ProgressTab.ACTIVITY || ReportSectionId.ACTIVITY_SLEEP in ReportSectionId.AVAILABLE
    }
    ScrollableTabRow(
        selectedTabIndex = tabs.indexOf(selected), edgePadding = 8.dp,
        containerColor = ByteInkDark, contentColor = ByteTomato
    ) {
        tabs.forEach { tab ->
            Tab(selected == tab, onClick = { select(tab) }, unselectedContentColor = ByteTextSecondary,
                text = { Text(tab.title, fontWeight = FontWeight.SemiBold) })
        }
    }
}

@Composable
internal fun ProgressSummary(section: ReportSectionId, snap: ReportsSnapshot, open: (ProgressTab) -> Unit) {
    val nutrition = snap.nutrition
    when (section) {
        ReportSectionId.NUTRITION_MACROS -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ReportCard("Calories", "${nutrition.daysLogged} days logged · daily average",
                Icons.Default.LocalFireDepartment, ByteTomato, { open(ProgressTab.CALORIES) }) {
                MiniBars("${nutrition.avgCalories.roundToInt()} kcal", nutrition.days.map { it.calories },
                    ByteTomato, nutrition.targetCalories)
                DateLabels(nutrition)
            }
            MacroTrends(nutrition) { open(ProgressTab.MACROS) }
        }
        ReportSectionId.WEIGHT_TDEE -> {
            val weight = snap.weightTdee
            val count = weight.points.count { it.actualWeight != null }
            ReportCard("Weight", "$count weigh-ins · ${weight.weightUnit}",
                Icons.Default.MonitorWeight, MacroCarbs, { open(ProgressTab.WEIGHT) }) {
                WeightStats(weight)
                WeightPlot(weight, detailed = false)
            }
        }
        ReportSectionId.HYDRATION -> {
            val water = snap.hydration
            ReportCard("Water", "${water.daysMetGoal} days on goal · daily average",
                Icons.Default.WaterDrop, MacroCarbs, { open(ProgressTab.WATER) }) {
                MiniBars("${water.avgMl.roundToInt()} ml", water.dailyWaterMl.map { it.second }, MacroCarbs, water.goalMl)
                DateLabels(nutrition)
            }
        }
        else -> Unit
    }
}

@Composable
internal fun WeightStats(data: WeightTdeeReportData) {
    val readings = data.points.filter { it.actualWeight != null }
    if (readings.isEmpty()) {
        Text("No weigh-ins in this range", color = ByteTextSecondary)
        return
    }
    val first = readings.first()
    val last = readings.last()
    val start = requireNotNull(first.actualWeight)
    val current = requireNotNull(last.actualWeight)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StatChip("Start · ${first.label}", "%.1f".format(start), ByteCream, Modifier.weight(1f))
        StatChip("Latest · ${last.label}", "%.1f".format(current), MacroCarbs, Modifier.weight(1f))
        StatChip("Change (${data.weightUnit})", if (readings.size > 1) "%+.1f".format(current - start) else "—",
            ByteCream, Modifier.weight(1f))
    }
}

@Composable
internal fun MacroTrends(data: NutritionReportData, onOpen: (() -> Unit)? = null) {
    ReportCard("Macros", "Daily averages on logged days", Icons.Default.BarChart, MacroProtein, onOpen) {
        MiniBars("Protein\n${data.avgProtein.roundToInt()} g", data.days.map { it.protein }, MacroProtein)
        MiniBars("Carbs\n${data.avgCarbs.roundToInt()} g", data.days.map { it.carbs }, MacroCarbs)
        MiniBars("Fat\n${data.avgFat.roundToInt()} g", data.days.map { it.fat }, MacroFat)
        DateLabels(data)
    }
}

@Composable
private fun MiniBars(label: String, values: List<Double>, color: Color, goal: Double? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(100.dp), color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        BarChartCanvas(values, color, goal, Modifier.weight(1f).height(62.dp))
    }
}

@Composable
private fun DateLabels(data: NutritionReportData) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(data.days.firstOrNull()?.label.orEmpty(), color = ByteTextSecondary, fontSize = 11.sp)
        Text(data.days.lastOrNull()?.label.orEmpty(), color = ByteTextSecondary, fontSize = 11.sp)
    }
}

@Composable
internal fun HistoryRow(date: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(date, color = ByteTextSecondary, fontSize = 13.sp)
        Text(value, color = ByteCream, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    }
}

/** Both reports use the full date range as the x-axis and the same scale for dots and averages. */
@Composable
internal fun WeightPlot(data: WeightTdeeReportData, detailed: Boolean) {
    val days = data.points
    val readings = days.withIndex().filter { it.value.actualWeight != null }
    if (readings.isEmpty()) return
    val values = readings.flatMap { listOfNotNull(it.value.actualWeight, it.value.smoothedWeight) }
    val low = kotlin.math.floor(values.min() - 0.5f)
    val high = kotlin.math.ceil(values.max() + 0.5f)
    val cs = MaterialTheme.colorScheme
    val dot = cs.primary
    val line = MacroCarbs
    val ticks = listOf(high, (high + low) / 2, low)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.padding(end = 10.dp).height(if (detailed) 158.dp else 102.dp),
            verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            ticks.forEach { Text("%.1f".format(it), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant) }
        }
        Canvas(Modifier.weight(1f).height(if (detailed) 142.dp else 86.dp).padding(horizontal = 5.dp)) {
            fun at(i: Int, weight: Float) = Offset(
                if (days.size == 1) size.width / 2 else size.width * i / days.lastIndex,
                size.height * (high - weight) / (high - low)
            )
            ticks.forEach { drawLine(cs.outlineVariant, at(0, it), at(days.lastIndex, it), 1.dp.toPx()) }
            if (readings.size > 1) {
                val points = readings.map { (i, day) -> at(i, day.smoothedWeight ?: requireNotNull(day.actualWeight)) }
                points.zipWithNext { a, b -> drawLine(line, a, b, 2.dp.toPx()) }
                points.forEach { drawCircle(line, 2.5.dp.toPx(), it) }
            }
            readings.forEach { (i, day) ->
                val center = at(i, requireNotNull(day.actualWeight))
                drawCircle(cs.surfaceContainer, 5.dp.toPx(), center)
                drawCircle(dot, 3.5.dp.toPx(), center)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(days.first().label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        Text(data.weightUnit, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        Text(days.last().label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
    }
    if (readings.size == 1) {
        Text("Log another weigh-in to see your trend.", style = MaterialTheme.typography.bodySmall)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("●  Weigh-ins", color = dot, style = MaterialTheme.typography.labelMedium)
            Text("━  7-day average", color = line, style = MaterialTheme.typography.labelMedium)
        }
    }
}
