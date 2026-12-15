package com.bytelog.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.ui.components.EatenAtText
import com.bytelog.app.ui.components.MoveCopyMode
import com.bytelog.app.ui.diary.FoodTimeline
import com.bytelog.app.ui.theme.ByteCream
import com.bytelog.app.ui.theme.ByteCreamMuted
import com.bytelog.app.ui.theme.ByteOnTomato
import com.bytelog.app.ui.theme.ByteTomato
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * The Classic diary's Timeline view: the day's food in the order it was eaten, on a rail with the time beside each
 * moment and the gaps between them. The other view (by meal) is DiaryMealItem; "By meal | Timeline" switches.
 */

private val TIME_COLUMN = 64.dp
private val RAIL = 22.dp
/** Where the dot sits on a moment: level with the middle of its first food. */
private val DOT_Y = 24.dp

/** "By meal | Timeline": how the diary lists the day's food. The choice is kept (Settings: diary_view). */
@Composable
internal fun DiaryViewToggle(timeline: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(false to "By meal", true to "Timeline").forEach { (isTimeline, label) ->
            val on = timeline == isTimeline
            Text(
                label,
                color = if (on) ByteOnTomato else ByteCreamMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) ByteTomato else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable(role = Role.Tab) {
                        if (!on) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onChange(isTimeline)
                        }
                    }
                    .semantics { selected = on }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

/** The line next to the toggle: when the day's eating started and ended ("8:15 AM to 7:40 PM"). */
internal fun timelineWindowText(day: FoodTimeline.Day, use24h: Boolean): String? =
    FoodTimeline.window(day)?.let { (first, last) -> "${EatenAtText.time(first, use24h)} to ${EatenAtText.time(last, use24h)}" }

/**
 * The day's [day] food as a timeline. A tap on a food opens its edit sheet (where its time can be set), and the
 * swipes and item menu work as on the meal cards: duplicate, delete with undo, move, copy, the Family Table.
 * [mealLabel] names an entry's meal, shown on each food's second line.
 */
@Composable
internal fun DiaryTimeline(
    day: FoodTimeline.Day,
    mealLabel: (FoodEntry) -> String,
    overlays: DiaryOverlayState,
    viewModel: DiaryViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    onEditFood: ((foodId: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val use24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val table = (LocalContext.current.applicationContext as com.bytelog.app.ByteLogApplication).familyTableRepository
    val haptic = LocalHapticFeedback.current

    fun undoable(message: String, undo: () -> Unit) {
        scope.launch {
            if (snackbarHostState.showSnackbar(message = message, actionLabel = "Undo") == SnackbarResult.ActionPerformed) undo()
        }
    }
    fun oneFood(entry: FoodEntry, mode: MoveCopyMode) = MoveCopyTarget(
        mode = mode, title = entry.foodName,
        subtitle = "${entry.quantity.roundToInt()}${entry.unit} • ${entry.calories.roundToInt()} kcal",
        defaultMealName = entry.mealName, entries = listOf(entry), isEntireMeal = false, sourceMealName = entry.mealName
    )

    val food: @Composable (FoodEntry) -> Unit = { entry ->
        SwipeableFoodEntryRow(
            entry = entry,
            subtitleLead = mealLabel(entry) + " • ",
            canSelect = false,
            onEdit = { overlays.editingEntry = entry },
            onEditFull = {
                val fid = entry.foodId?.takeIf { it.isNotBlank() }
                if (fid != null && onEditFood != null) onEditFood(fid) else overlays.editingEntry = entry
            },
            onMove = { overlays.activeMoveCopy = oneFood(entry, MoveCopyMode.MOVE) },
            onCopy = { overlays.activeMoveCopy = oneFood(entry, MoveCopyMode.COPY) },
            onDuplicate = {
                viewModel.duplicateEntryToNow(entry)
                scope.launch { snackbarHostState.showSnackbar("Duplicated ${entry.foodName}") }
            },
            onQuickIncrement = { viewModel.quickIncrementServing(entry) },
            onDelete = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.deleteEntry(entry)
                undoable("Deleted ${entry.foodName}") { viewModel.duplicateEntryToNow(entry) }
            },
            onFamilyTable = {
                scope.launch {
                    table.postEntries(listOf(entry))
                        .onSuccess { dish -> undoable("${dish.name} is on the Family Table for 12 hours") { scope.launch { table.removeDish(dish) } } }
                        .onFailure { snackbarHostState.showSnackbar("Couldn't put that on the Family Table") }
                }
            }
        )
    }

    val railColor = ByteCreamMuted.copy(alpha = 0.35f)
    val dotColor = ByteTomato
    val ringColor = MaterialTheme.colorScheme.surface
    val lastTimed = day.moments.lastIndex

    Column(modifier.fillMaxWidth()) {
        day.moments.forEachIndexed { i, moment ->
            // A long gap since the moment before: the rail goes on dashed, with how long it was
            val gap = moment.sinceLast?.takeIf { it >= FoodTimeline.NOTED_GAP }
            if (gap != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .drawBehind {
                            val x = (TIME_COLUMN + RAIL / 2).toPx()
                            drawLine(
                                railColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(Modifier.width(TIME_COLUMN + RAIL + 6.dp))
                    Text("${FoodTimeline.gapText(gap)} later", color = ByteCreamMuted, fontSize = 11.sp)
                }
            }
            val time = EatenAtText.time(moment.time, use24h)
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val x = (TIME_COLUMN + RAIL / 2).toPx()
                        val dotY = DOT_Y.toPx()
                        val top = if (i == 0) dotY else 0f
                        val bottom = if (i == lastTimed) dotY else size.height
                        if (bottom > top) drawLine(railColor, Offset(x, top), Offset(x, bottom), strokeWidth = 2.dp.toPx())
                        drawCircle(ringColor, radius = 7.dp.toPx(), center = Offset(x, dotY))
                        drawCircle(dotColor, radius = 5.dp.toPx(), center = Offset(x, dotY))
                    }
                    .padding(bottom = if (i == lastTimed) 0.dp else 10.dp)
            ) {
                Column(Modifier.width(TIME_COLUMN).padding(top = DOT_Y - 9.dp), horizontalAlignment = Alignment.End) {
                    Text(time, color = ByteCream, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    if (moment.entries.size > 1) {
                        Text("${moment.calories.roundToInt()} kcal", color = ByteCreamMuted, fontSize = 10.sp, maxLines = 1)
                    }
                }
                Spacer(Modifier.width(RAIL))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    moment.entries.forEach { entry -> androidx.compose.runtime.key(entry.id) { food(entry) } }
                }
            }
        }

        // Foods with no time eaten (copied meals, templates, older entries): not guessed into place
        if (day.untimed.isNotEmpty()) {
            Column(
                Modifier.padding(top = if (day.moments.isEmpty()) 0.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("No time set", color = ByteCream, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text("Tap a food to say when you ate it", color = ByteCreamMuted, fontSize = 11.sp)
                }
                day.untimed.forEach { entry -> androidx.compose.runtime.key(entry.id) { food(entry) } }
            }
        }
    }
}
