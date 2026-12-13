package com.bytelog.app.ui.screens

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.ui.components.MoveCopyMode
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * One meal on the diary: its [MealCard] wired to the diary's actions. What a gesture opens (the move/copy dialog,
 * the edit sheet, templates...) goes through [overlays]; changes go straight to the [viewModel].
 */
@Composable
internal fun DiaryMealItem(
    group: DisplayMealGroup,
    collapsedByDefault: Boolean,
    selectedDate: String,
    overlays: DiaryOverlayState,
    viewModel: DiaryViewModel,
    canShare: Boolean,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    onNavigateToSearch: (mealTypeId: String, mealName: String, date: String) -> Unit,
    onNavigateToBarcode: (mealTypeId: String, mealName: String, date: String) -> Unit,
    onEditFood: ((foodId: String) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    fun tick() = haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    fun thud() = haptic.performHapticFeedback(HapticFeedbackType.LongPress)

    fun wholeMeal(mode: MoveCopyMode) = MoveCopyTarget(
        mode = mode, title = "Meal: ${group.mealName}",
        subtitle = "${group.entries.size} items • ${group.calories.roundToInt()} kcal",
        defaultMealName = group.mealName, entries = group.entries, isEntireMeal = true, sourceMealName = group.mealName
    )
    fun oneFood(entry: FoodEntry, mode: MoveCopyMode) = MoveCopyTarget(
        mode = mode, title = entry.foodName,
        subtitle = "${entry.quantity.roundToInt()}${entry.unit} • ${entry.calories.roundToInt()} kcal",
        defaultMealName = entry.mealName, entries = listOf(entry), isEntireMeal = false, sourceMealName = entry.mealName
    )
    fun someFoods(entries: List<FoodEntry>, mode: MoveCopyMode) = MoveCopyTarget(
        mode = mode, title = "${entries.size} Items",
        subtitle = "${entries.sumOf { it.calories.toDouble() }.roundToInt()} kcal from ${group.mealName}",
        defaultMealName = group.mealName, entries = entries, isEntireMeal = false, sourceMealName = group.mealName
    )
    /** Shows [message] with Undo, and runs [undo] if it's tapped. */
    fun undoable(message: String, undo: () -> Unit) {
        scope.launch {
            if (snackbarHostState.showSnackbar(message = message, actionLabel = "Undo") == SnackbarResult.ActionPerformed) undo()
        }
    }

    val table = (androidx.compose.ui.platform.LocalContext.current.applicationContext as com.bytelog.app.ByteLogApplication).familyTableRepository
    /** Puts [entries] on the Family Table for 12 hours, with Undo. */
    fun putOnTable(entries: List<FoodEntry>) {
        if (entries.isEmpty()) return
        thud()
        scope.launch {
            table.postEntries(entries)
                .onSuccess { dish -> undoable("${dish.name} is on the Family Table for 12 hours") { scope.launch { table.removeDish(dish) } } }
                .onFailure { snackbarHostState.showSnackbar("Couldn't put that on the Family Table") }
        }
    }

    MealCard(
        mealName = group.mealName,
        mealCalories = group.calories,
        entries = group.entries,
        collapsedByDefault = collapsedByDefault,
        onAddFood = { tick(); onNavigateToSearch(group.mealTypeId, group.mealName, selectedDate) },
        onAddFoodLongClick = { thud(); onNavigateToBarcode(group.mealTypeId, group.mealName, selectedDate) },
        onHeaderDoubleClick = { viewModel.copyMealFromYesterday(group.mealName) },
        onCopyMeal = { tick(); overlays.activeMoveCopy = wholeMeal(MoveCopyMode.COPY) },
        onMoveMeal = { tick(); overlays.activeMoveCopy = wholeMeal(MoveCopyMode.MOVE) },
        onClearMeal = { thud(); overlays.mealToClear = group },
        onSaveTemplate = { tick(); overlays.savingTemplateMealName = group.mealName },
        onShare = if (canShare) ({ tick(); overlays.shareTarget = group }) else null,
        onOpenTemplates = { tick(); overlays.templateTargetMeal = group; overlays.showTemplatesSheet = true },
        onEditEntry = { entry ->
            tick()
            val fid = entry.foodId?.takeIf { it.isNotBlank() }
            if (fid != null && onEditFood != null) onEditFood(fid) else overlays.editingEntry = entry
        },
        inlineEditor = { entry, onClose, onDelete ->
            InlineEntryEditor(
                entry = entry,
                viewModel = viewModel,
                onDelete = onDelete,
                onMore = { onClose(); overlays.editingEntry = entry },
                onDone = onClose
            )
        },
        onMoveEntry = { entry -> tick(); overlays.activeMoveCopy = oneFood(entry, MoveCopyMode.MOVE) },
        onCopyEntry = { entry -> tick(); overlays.activeMoveCopy = oneFood(entry, MoveCopyMode.COPY) },
        onDuplicateEntry = { entry ->
            tick()
            viewModel.duplicateEntryToNow(entry)
            scope.launch { snackbarHostState.showSnackbar("Duplicated ${entry.foodName}") }
        },
        onQuickIncrementEntry = { entry -> viewModel.quickIncrementServing(entry) },
        onDeleteEntry = { entry ->
            thud()
            viewModel.deleteEntry(entry)
            undoable("Deleted ${entry.foodName}") { viewModel.duplicateEntryToNow(entry) }
        },
        onFamilyTable = ::putOnTable,
        onBatchMove = { selected -> overlays.activeMoveCopy = someFoods(selected, MoveCopyMode.MOVE) },
        onBatchCopy = { selected -> overlays.activeMoveCopy = someFoods(selected, MoveCopyMode.COPY) },
        onBatchDelete = { selected ->
            viewModel.deleteEntries(selected) { deleted ->
                undoable("Deleted ${deleted.size} items from ${group.mealName}") { viewModel.restoreEntries(deleted) }
            }
        }
    )
}
