package com.bytelog.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import com.bytelog.app.ui.theme.fluidBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.togetherWith
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.bytelog.app.ui.diary.daySwipe
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import com.bytelog.app.ui.components.homeItem
import com.bytelog.app.ui.dashboard.longPressToEdit
import com.bytelog.app.ui.dashboard.tileCard
import com.bytelog.app.ui.components.popIn
import com.bytelog.app.ui.components.pressBounce
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.ui.components.BodyweightCard
import com.bytelog.app.ui.components.CopyMealDialog
import com.bytelog.app.ui.components.DailyMacroHeader
import com.bytelog.app.ui.components.DeleteMealConfirmDialog
import com.bytelog.app.ui.components.EditFoodEntrySheet
import com.bytelog.app.ui.components.GoalAdjustDialog
import com.bytelog.app.ui.components.HydrationCard
import com.bytelog.app.ui.components.HydrationSheet
import com.bytelog.app.ui.components.MealTemplatesSheet
import com.bytelog.app.ui.components.MoveCopyItemsDialog
import com.bytelog.app.ui.components.MoveCopyMode
import com.bytelog.app.ui.components.RecipeBuilderSheet
import com.bytelog.app.ui.components.SaveMealTemplateDialog
import com.bytelog.app.ui.components.WeightLogDialog
import com.bytelog.app.ui.components.WeightVsCaloriesCard
import com.bytelog.app.ui.theme.ByteCream
import com.bytelog.app.ui.theme.blurSource
import com.bytelog.app.ui.theme.glass
import androidx.compose.material.icons.filled.Tune
import com.bytelog.app.ui.theme.ByteCreamMuted
import com.bytelog.app.ui.theme.ByteInkDark
import com.bytelog.app.ui.theme.ByteSurfaceDark
import com.bytelog.app.ui.theme.ByteSurfaceVariantDark
import com.bytelog.app.ui.theme.ByteTomato
import com.bytelog.app.ui.theme.ByteOnTomato
import com.bytelog.app.ui.theme.MacroCarbs
import com.bytelog.app.ui.theme.MacroFat
import com.bytelog.app.ui.theme.MacroProtein
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// The sheets and dialogs that open over the diary, kept apart from the screen's layout (DiaryScreen.kt).

/** A meal on the diary: its foods and totals. */
internal data class DisplayMealGroup(
    val mealTypeId: String,
    val mealName: String,
    val calories: Float,
    val entries: List<FoodEntry>,
    /** The meal's usual hour (Breakfast 8, Lunch 12…); null when it isn't one of the meal types. */
    val defaultHour: Int? = null
)

/** What the move/copy dialog is moving or copying. */
internal data class MoveCopyTarget(
    val mode: MoveCopyMode,
    val title: String,
    val subtitle: String? = null,
    val defaultMealName: String,
    val entries: List<FoodEntry>,
    val isEntireMeal: Boolean = false,
    val sourceMealName: String = defaultMealName
)

/** Which sheet or dialog is open over the diary, and for what. Only one usually is. */
@androidx.compose.runtime.Stable
internal class DiaryOverlayState {
    var editingEntry by mutableStateOf<FoodEntry?>(null)
    var activeMoveCopy by mutableStateOf<MoveCopyTarget?>(null)
    var mealToClear by mutableStateOf<DisplayMealGroup?>(null)
    var showHydrationSheet by mutableStateOf<Boolean>(false)
    var showWeightDialog by mutableStateOf<Boolean>(false)
    var showGoalAdjustDialog by mutableStateOf<Boolean>(false)
    var copyingMealName by mutableStateOf<String?>(null)
    var savingTemplateMealName by mutableStateOf<String?>(null)
    var showTemplatesSheet by mutableStateOf<Boolean>(false)
    var templateTargetMeal by mutableStateOf<DisplayMealGroup?>(null)
    var shareTarget by mutableStateOf<DisplayMealGroup?>(null)
    var showRecipeBuilderSheet by mutableStateOf<Boolean>(false)
    var openBatch by mutableStateOf<com.bytelog.app.data.repository.BatchStatus?>(null)
}

@Composable
internal fun rememberDiaryOverlayState(): DiaryOverlayState = remember { DiaryOverlayState() }

/** Every sheet and dialog of the diary, each shown while [state] says so. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiaryOverlays(
    onWeightReports: () -> Unit,
    state: DiaryOverlayState,
    viewModel: DiaryViewModel,
    recipesViewModel: com.bytelog.app.ui.viewmodel.RecipesViewModel,
    familyViewModel: com.bytelog.app.ui.viewmodel.FamilyViewModel?,
    family: com.bytelog.app.ui.viewmodel.FamilyState,
    selectedDate: String,
    mealTypes: List<com.bytelog.app.data.local.model.MealType>,
    quickLogMeal: com.bytelog.app.data.local.model.MealType?,
    snackbarHostState: SnackbarHostState,
    scope: kotlinx.coroutines.CoroutineScope,
    entryPhotos: com.bytelog.app.data.remote.EntryPhotos?,
    onEditFood: ((foodId: String) -> Unit)?,
    onOpenRecipe: (templateId: String) -> Unit,
    onImportRecipe: () -> Unit
) {
    var editingEntry by state::editingEntry
    var activeMoveCopy by state::activeMoveCopy
    var mealToClear by state::mealToClear
    var showHydrationSheet by state::showHydrationSheet
    var showWeightDialog by state::showWeightDialog
    var showGoalAdjustDialog by state::showGoalAdjustDialog
    var copyingMealName by state::copyingMealName
    var savingTemplateMealName by state::savingTemplateMealName
    var showTemplatesSheet by state::showTemplatesSheet
    var templateTargetMeal by state::templateTargetMeal
    var shareTarget by state::shareTarget
    var showRecipeBuilderSheet by state::showRecipeBuilderSheet
    var openBatch by state::openBatch

    val waterTotalOz by viewModel.waterTotalOz.collectAsState()
    val waterGoalOz by viewModel.targetWaterOz.collectAsState()
    val defaultContainerOz by viewModel.defaultContainerOz.collectAsState()
    val defaultContainerName by viewModel.defaultContainerName.collectAsState()
    val waterLogs by viewModel.waterLogsForDate.collectAsState()
    val currentWeight by viewModel.currentWeight.collectAsState()
    val previousWeight by viewModel.previousWeight.collectAsState()
    val weightUnit by viewModel.weightUnit.collectAsState()
    val mealTemplates by viewModel.mealTemplates.collectAsState()
    val adaptiveCalc by viewModel.adaptiveTdeeCalculation.collectAsState()
    val autoAdjustEnabled by viewModel.autoAdjustCalories.collectAsState()
    val calorieGoalMode by viewModel.calorieGoalMode.collectAsState()
    val calorieGoalOffset by viewModel.calorieGoalOffset.collectAsState()
    val activeBatches by recipesViewModel.activeBatches.collectAsState()
    val recipeViews by recipesViewModel.recipes.collectAsState()
    val templatesSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val recipeBuilderSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Edit Food Entry Modal Bottom Sheet
    editingEntry?.let { entry ->
        ModalBottomSheet(
            onDismissRequest = { editingEntry = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ByteSurfaceDark
        ) {
            EditFoodEntrySheet(
                entry = entry,
                availableMealTypes = mealTypes,
                entryPhotos = entryPhotos,
                onEditFood = onEditFood?.let { open -> { foodId -> editingEntry = null; open(foodId) } },
                onSave = { updatedEntry ->
                    viewModel.updateEntry(updatedEntry)
                    editingEntry = null
                    scope.launch {
                        snackbarHostState.showSnackbar("Updated ${updatedEntry.foodName}")
                    }
                },
                onDelete = { entryToDelete ->
                    viewModel.deleteEntry(entryToDelete)
                    editingEntry = null
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = "Deleted ${entryToDelete.foodName}",
                            actionLabel = "Undo"
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.duplicateEntryToNow(entryToDelete)
                        }
                    }
                },
                onCopy = { entryToCopy ->
                    activeMoveCopy = MoveCopyTarget(
                        mode = MoveCopyMode.COPY,
                        title = entryToCopy.foodName,
                        subtitle = "${entryToCopy.quantity.roundToInt()}${entryToCopy.unit} • ${entryToCopy.calories.roundToInt()} kcal",
                        defaultMealName = entryToCopy.mealName,
                        entries = listOf(entryToCopy),
                        isEntireMeal = false,
                        sourceMealName = entryToCopy.mealName
                    )
                    editingEntry = null
                },
                onDismiss = { editingEntry = null }
            )
        }
    }

    // Move / Copy Dialog (For Meals, Single Items, or Batch Selected Items)
    activeMoveCopy?.let { target ->
        MoveCopyItemsDialog(
            initialMode = target.mode,
            title = target.title,
            subtitle = target.subtitle,
            sourceDate = selectedDate,
            defaultMealName = target.defaultMealName,
            mealTypes = mealTypes,
            entries = target.entries,
            familyMembers = family.members,
            onDismiss = { activeMoveCopy = null },
            onConfirm = { chosenMode, targetDate, targetTypeId, targetMealName, scale ->
                if (chosenMode == MoveCopyMode.MOVE) {
                    if (target.isEntireMeal) {
                        viewModel.moveMeal(selectedDate, target.sourceMealName, targetDate, targetMealName)
                    } else {
                        viewModel.moveEntries(target.entries, targetDate, targetTypeId, targetMealName)
                    }
                } else {
                    // A whole meal at its own amount is copied as it is; at another amount, food by food
                    if (target.isEntireMeal && scale == 1f) {
                        viewModel.copyMeal(selectedDate, target.sourceMealName, targetDate, targetMealName)
                    } else {
                        viewModel.copyEntries(target.entries, targetDate, targetTypeId, targetMealName, scale)
                    }
                }
                activeMoveCopy = null
            },
            onCopyToMember = familyViewModel?.let { fvm ->
                { member, targetDate, targetTypeId, targetMealName, scale ->
                    fvm.copyEntriesToMember(member, target.entries, targetDate, targetTypeId, targetMealName, scale) { outcome ->
                        scope.launch {
                            val msg = if (outcome.ok) {
                                "Copied ${outcome.sent} item${if (outcome.sent == 1) "" else "s"} to ${member.displayName}'s $targetMealName"
                            } else {
                                "Couldn't copy to ${member.displayName}: ${outcome.error?.take(90) ?: "Error"}"
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                    activeMoveCopy = null
                }
            }
        )
    }

    // Delete / Clear Meal Confirmation Dialog
    mealToClear?.let { group ->
        DeleteMealConfirmDialog(
            mealName = group.mealName,
            itemCount = group.entries.size,
            calories = group.calories,
            onDismiss = { mealToClear = null },
            onConfirmDelete = {
                val groupEntries = group.entries
                viewModel.deleteMeal(selectedDate, group.mealName) {
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = "Cleared ${group.mealName} (${groupEntries.size} items)",
                            actionLabel = "Undo"
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.restoreEntries(groupEntries)
                        }
                    }
                }
                mealToClear = null
            }
        )
    }

    // Hydration Modal Bottom Sheet
    if (showHydrationSheet) {
        ModalBottomSheet(
            onDismissRequest = { showHydrationSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ByteSurfaceDark
        ) {
            HydrationSheet(
                todayLogs = waterLogs,
                currentTotalOz = waterTotalOz,
                targetOz = waterGoalOz,
                defaultContainerOz = defaultContainerOz,
                defaultContainerName = defaultContainerName,
                onLogWaterOz = { amount, containerId, containerName ->
                    viewModel.quickAddWaterOz(amount, containerId, containerName)
                },
                onSetDefaultContainer = { oz, name ->
                    viewModel.setDefaultContainer(oz, name)
                },
                onDeleteLog = { log ->
                    viewModel.deleteWaterLog(log)
                },
                onDismiss = { showHydrationSheet = false }
            )
        }
    }

    // Bodyweight Log Dialog
    if (showWeightDialog) {
        WeightLogDialog(
            onReports = onWeightReports,
            initialWeight = currentWeight?.weight ?: previousWeight?.weight,
            currentUnit = weightUnit,
            dateString = selectedDate,
            onDismiss = { showWeightDialog = false },
            onSaveWeight = { weight, unit ->
                viewModel.logWeight(weight = weight, unit = unit)
                viewModel.saveWeightUnit(unit)
                showWeightDialog = false
            }
        )
    }

    // Share a meal with family: split by percent or copy
    shareTarget?.let { group ->
        com.bytelog.app.ui.family.ShareMealSheet(
            mealName = group.mealName,
            entries = group.entries,
            members = family.members,
            onDismiss = { shareTarget = null },
            onConfirm = { shares, mode ->
                shareTarget = null
                familyViewModel?.share(group.entries, shares, mode) { outcomes ->
                    scope.launch {
                        val msg = if (outcomes.all { it.ok }) {
                            outcomes.joinToString("; ") { "${it.member?.displayName}: ${it.sent} item${if (it.sent == 1) "" else "s"}" }.let { "Shared ${group.mealName} — $it" }
                        } else {
                            outcomes.filter { !it.ok }.joinToString("; ") { "${it.member?.displayName}: ${it.error?.take(90)}" }.let { "Couldn't share with $it" }
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                }
            }
        )
    }

    if (showGoalAdjustDialog) {
        GoalAdjustDialog(
            currentTdee = adaptiveCalc.tdee,
            isAutoAdjustEnabled = autoAdjustEnabled,
            currentGoalMode = calorieGoalMode,
            currentGoalOffset = calorieGoalOffset,
            confidence = adaptiveCalc.confidence,
            onDismiss = { showGoalAdjustDialog = false },
            onSaveGoal = { enabled, mode, offset ->
                viewModel.saveGoalSettings(enabled, mode, offset)
                showGoalAdjustDialog = false
            }
        )
    }

    // Copy Meal Dialog (Per-meal copy)
    copyingMealName?.let { mealName ->
        CopyMealDialog(
            sourceMealName = mealName,
            sourceDate = selectedDate,
            mealTypes = mealTypes,
            familyMembers = family.members,
            onDismiss = { copyingMealName = null },
            onCopyMeal = { targetDate, targetMeal ->
                viewModel.copyMeal(
                    sourceDate = selectedDate,
                    sourceMeal = mealName,
                    targetDate = targetDate,
                    targetMeal = targetMeal
                )
                copyingMealName = null
            },
            onCopyToMember = familyViewModel?.let { fvm ->
                { member, targetDate, targetTypeId, targetMeal ->
                    val mealEntries = viewModel.entriesForDate.value.filter {
                        it.mealName.trim().equals(mealName.trim(), ignoreCase = true)
                    }
                    fvm.copyEntriesToMember(member, mealEntries, targetDate, targetTypeId, targetMeal) { outcome ->
                        scope.launch {
                            val msg = if (outcome.ok) {
                                "Copied ${outcome.sent} item${if (outcome.sent == 1) "" else "s"} to ${member.displayName}'s $targetMeal"
                            } else {
                                "Couldn't copy to ${member.displayName}: ${outcome.error?.take(90) ?: "Error"}"
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                    copyingMealName = null
                }
            }
        )
    }

    // Save Meal Template Dialog
    savingTemplateMealName?.let { mealName ->
        SaveMealTemplateDialog(
            mealName = mealName,
            dateString = selectedDate,
            onDismiss = { savingTemplateMealName = null },
            onSaveTemplate = { tName, desc ->
                viewModel.saveMealAsTemplate(mealName, desc)
                savingTemplateMealName = null
            }
        )
    }

    openBatch?.let { opened ->
        // Show live numbers: the batch may change while the sheet is open.
        val status = activeBatches.firstOrNull { it.batch.id == opened.batch.id } ?: opened
        com.bytelog.app.ui.recipes.BatchSheet(
            status = status,
            mealTypes = mealTypes,
            defaultMeal = quickLogMeal,
            onLog = { meal, portions, grams ->
                recipesViewModel.logFromBatch(status, selectedDate, meal, portions, grams)
                openBatch = null
            },
            onMove = { location, days -> recipesViewModel.moveBatch(status.batch.id, location, days); openBatch = null },
            onDiscard = { recipesViewModel.discardBatch(status.batch.id); openBatch = null },
            onArchive = { recipesViewModel.archiveBatch(status.batch.id); openBatch = null },
            onDelete = { recipesViewModel.deleteBatch(status.batch.id); openBatch = null },
            onDismiss = { openBatch = null }
        )
    }

    // Meal Templates & Recipes Sheet
    if (showTemplatesSheet) {
        val targetName = templateTargetMeal?.mealName ?: mealTypes.firstOrNull()?.name ?: "Meal"
        val targetId = templateTargetMeal?.mealTypeId ?: mealTypes.firstOrNull()?.id
        MealTemplatesSheet(
            sheetState = templatesSheetState,
            templates = mealTemplates,
            targetMealName = targetName,
            onDismiss = { showTemplatesSheet = false },
            onLogTemplate = { template ->
                viewModel.logTemplateToDiary(template, targetName, targetId)
                showTemplatesSheet = false
            },
            onDeleteTemplate = { templateId ->
                viewModel.deleteTemplate(templateId)
            },
            onOpenRecipeBuilder = {
                showTemplatesSheet = false
                showRecipeBuilderSheet = true
            },
            perServing = remember(recipeViews) { recipeViews.associate { it.template.id to it.perServing } },
            onOpenRecipe = { id ->
                showTemplatesSheet = false
                onOpenRecipe(id)
            },
            onImportRecipe = {
                showTemplatesSheet = false
                onImportRecipe()
            }
        )
    }

    // Recipe Builder Sheet
    if (showRecipeBuilderSheet) {
        RecipeBuilderSheet(
            sheetState = recipeBuilderSheetState,
            searchFoods = recipesViewModel::searchFoods,
            onDismiss = { showRecipeBuilderSheet = false },
            onSaveRecipe = { built ->
                recipesViewModel.saveBuiltRecipe(built)
                showRecipeBuilderSheet = false
            }
        )
    }
}
