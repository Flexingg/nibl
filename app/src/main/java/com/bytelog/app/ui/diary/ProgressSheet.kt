package com.bytelog.app.ui.diary

import com.bytelog.app.ui.theme.SaltSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bytelog.app.data.analytics.*
import com.bytelog.app.data.repository.WeeklyReview
import com.bytelog.app.data.repository.asDayWeights
import com.bytelog.app.ui.components.displayWeight
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProgressSheet(vm: DiaryViewModel, onReports: () -> Unit, close: () -> Unit) {
    val data by vm.logHistory.collectAsState()
    val history = data ?: return
    val summary by vm.dailySummary.collectAsState()
    val today = LocalDate.now()
    val latest = lastWeekEnd(today)
    var day by rememberSaveable { mutableStateOf(minOf(today, LocalDate.parse(summary.date))) }
    var weekEnd by rememberSaveable { mutableStateOf(latest) }
    var rewind by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.from(day)
    val target = summary.targetCalories
    SaltSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Progress", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = { close(); onReports() }) { Text("All reports") }
            }
            TabRow(selectedTabIndex = if (rewind) 1 else 0, containerColor = Color.Transparent) {
                Tab(!rewind, onClick = { rewind = false }, text = { Text("Calendar") })
                Tab(rewind, onClick = {
                    if (!rewind) {
                        weekEnd = minOf(latest, day.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)))
                        rewind = true
                    }
                }, text = { Text("Weekly rewind") })
            }
            if (rewind) {
                val weights by vm.allWeights.collectAsState()
                val unit by vm.weightUnit.collectAsState()
                val readings = remember(weights, unit) { weights.asDayWeights { displayWeight(it, unit) } }
                val review = remember(history, weekEnd, target, summary.targetProtein, readings) {
                    WeeklyReview.ending(history, weekEnd, target, summary.targetProtein, readings)
                }
                val prior = remember(history, weekEnd, target, summary.targetProtein) {
                    WeeklyReview.ending(history, weekEnd.minusWeeks(1), target, summary.targetProtein)
                }
                PeriodPicker("week", if (weekEnd == latest) "Last week" else weekEnd.format(DateTimeFormatter.ofPattern("MMM d, yyyy")),
                    weekEnd < latest) { weekEnd = weekEnd.plusWeeks(it) }
                WeeklyReviewCard(review, unit, onDismiss = null)
                if (review.daysLogged == 0) {
                    Text("No food logged this week.")
                } else {
                    Text("Logged ${review.daysLogged}/7 days · Averages exclude gaps · Streak through Saturday",
                        style = MaterialTheme.typography.bodySmall)
                    if (prior.daysLogged > 0) {
                        Text("Compared with the previous week", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("%+d kcal/day".format(review.avgCalories - prior.avgCalories))
                            Text("%+d g protein/day".format(review.avgProtein - prior.avgProtein))
                        }
                    }
                }
                OutlinedButton(onClick = { day = weekEnd; rewind = false }, modifier = Modifier.fillMaxWidth()) {
                    Text("See in calendar")
                }
            } else {
                PeriodPicker("month", month.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                    month < YearMonth.from(today)) { offset ->
                    day = minOf(today, day.plusMonths(offset))
                }
                FlameCalendar(history, day, today, target.toDouble()) { day = it }
                val log = history[day]
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(day.format(DateTimeFormatter.ofPattern("EEE, MMM d")), fontWeight = FontWeight.Bold)
                            Text(if (log == null) "No food logged" else
                                "${log.calories.roundToInt()} kcal · ${log.protein.roundToInt()} g protein",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { close(); vm.setDate(day.toString()) }) { Text("Open diary") }
                    }
                }
            }
            Text("Green marks days within 12% of your current ${target.roundToInt()} kcal goal.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PeriodPicker(period: String, label: String, canAdvance: Boolean, move: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { move(-1) }) { Icon(Icons.Default.ChevronLeft, "Previous $period") }
        Text(label, style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { move(1) }, enabled = canAdvance) { Icon(Icons.Default.ChevronRight, "Next $period") }
    }
}

@Composable
private fun FlameCalendar(history: LogHistory, day: LocalDate, today: LocalDate, target: Double, select: (LocalDate) -> Unit) {
    val month = YearMonth.from(day)
    val weeks = remember(month) { calendarWeeks(month) }
    val flames = weeks.flatten().filterNotNull().filter { it <= today }.map { history[it].flame(target) }
    val colors = MaterialTheme.colorScheme
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Text("${flames.count { it != Flame.EMPTY }} logged", color = flameColor(Flame.LOGGED))
            Text("${flames.count { it == Flame.GOAL }} on goal", color = flameColor(Flame.GOAL))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            repeat(7) { index ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(DayOfWeek.SUNDAY.plus(index.toLong()).getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    if (date == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val active = date == day
                        Column(
                            Modifier.weight(1f).heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (active) colors.primaryContainer else Color.Transparent)
                                .semantics { selected = active }
                                .clickable(enabled = date <= today) { select(date) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium,
                                color = when {
                                    active -> colors.onPrimaryContainer
                                    date > today -> colors.outline
                                    else -> colors.onSurface
                                })
                            if (date <= today) DayFlame(date, history[date].flame(target), Modifier.size(22.dp))
                            else Spacer(Modifier.height(22.dp))
                        }
                    }
                }
            }
        }
    }
}
