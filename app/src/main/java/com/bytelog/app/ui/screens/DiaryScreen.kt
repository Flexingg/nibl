package com.bytelog.app.ui.screens

import com.bytelog.app.ui.kitchen.foldAway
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryScreen(
    viewModel: DiaryViewModel,
    recipesViewModel: com.bytelog.app.ui.viewmodel.RecipesViewModel,
    onOpenRecipe: (templateId: String) -> Unit,
    onImportRecipe: () -> Unit,
    onNavigateToSearch: (mealTypeId: String, mealName: String, date: String) -> Unit,
    onNavigateToBarcode: (mealTypeId: String, mealName: String, date: String) -> Unit,
    onNavigateToPhoto: (mealTypeId: String, mealName: String, date: String) -> Unit = { _, _, _ -> },
    onNavigateToChat: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onOpenRecentMeals: () -> Unit,
    familyViewModel: com.bytelog.app.ui.viewmodel.FamilyViewModel? = null,
    onOpenFamily: () -> Unit = {},
    onOpenFamilyMember: (String) -> Unit = {},
    openShareFor: String? = null,
    onShareRequestHandled: () -> Unit = {},
    /** Opens the shopping list for planned food. */
    onOpenShoppingList: () -> Unit = {},
    /** Opens the meal planner. */
    onOpenPlanner: () -> Unit = {},
    /** Opens Kitchen Mode (recipes + 12-hour Family Table). */
    onOpenKitchen: () -> Unit = {},
    /** Prices from a receipt. */
    onScanReceipt: () -> Unit = {},
    /** Foods ranked by what a dollar buys. */
    onBestValue: () -> Unit = {},
    fastingRepository: com.bytelog.app.data.fasting.FastingRepository? = null,
    caffeineRepository: com.bytelog.app.data.caffeine.CaffeineRepository? = null,
    entryPhotos: com.bytelog.app.data.remote.EntryPhotos? = null,
    /** Shown at the top when a new version of the app is available. */
    updateBanner: (@Composable (Modifier) -> Unit)? = null,
    onOpenFasting: () -> Unit = {},
    onOpenCaffeine: () -> Unit = {},
    onOpenReports: () -> Unit = {},
    onOpenProgressPhotos: () -> Unit = {},
    onOpenHealthConnect: () -> Unit = {},
    /** Opens a food in the food editor (from an entry's edit sheet). */
    onEditFood: ((foodId: String) -> Unit)? = null,
    /** Progress photos for the photos tile, newest first, and a way to load a small picture of one. */
    progressPhotos: kotlinx.coroutines.flow.StateFlow<List<com.bytelog.app.data.photos.ProgressPhotoItem>>? = null,
    loadPhoto: (suspend (com.bytelog.app.data.photos.ProgressPhotoItem) -> android.graphics.Bitmap?)? = null,
    /** Health Connect writing, for its tile. */
    healthSummary: kotlinx.coroutines.flow.Flow<com.bytelog.app.ui.dashboard.HealthSummary>? = null
) {
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.bytelog.app.ByteLogApplication
    val disciplineConfig by appCtx.settingsRepository.disciplineConfig.collectAsState(initial = com.bytelog.app.data.discipline.DisciplineConfig())
    val familyTableDishes by appCtx.familyTableRepository.dishes.collectAsState()
    LaunchedEffect(Unit) { appCtx.familyTableRepository.refresh() }

    var copyPlanFrom by remember { mutableStateOf<List<com.bytelog.app.data.local.model.PlannedEntry>?>(null) }
    val family by (familyViewModel?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(com.bytelog.app.ui.viewmodel.FamilyState(loading = false)) }).collectAsState()
    val selectedDate by viewModel.selectedDate.collectAsState()
    val dailySummary by viewModel.dailySummary.collectAsState()
    val entries by viewModel.entriesForDate.collectAsState()
    val mealTypes by viewModel.mealTypes.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()

    val todayDate = remember { LocalDate.now() }
    val weekStartStr = remember(todayDate) { todayDate.minusDays(6).toString() }
    val weekEndStr = remember(todayDate) { todayDate.toString() }
    val weekEntries by remember(weekStartStr, weekEndStr) {
        appCtx.foodRepository.getEntriesInRange(weekStartStr, weekEndStr)
    }.collectAsState(initial = emptyList())
    val weeklyBank = remember(disciplineConfig.weeklyCalorieBankEnabled, weekEntries, dailySummary.targetCalories, todayDate) {
        if (!disciplineConfig.weeklyCalorieBankEnabled) null
        else {
            val dailyTotals = weekEntries.groupBy { it.entryDate }
                .mapValues { (_, list) -> list.sumOf { it.calories.toDouble() }.toFloat() }
            com.bytelog.app.data.discipline.WeeklyCalorieBank.compute(
                dailyTotals = dailyTotals,
                dailyGoal = dailySummary.targetCalories,
                today = todayDate
            )
        }
    }
    val eatenTodayCalories = remember(weekEntries, weekEndStr, selectedDate, dailySummary.totalCalories) {
        if (selectedDate == weekEndStr) dailySummary.totalCalories
        else weekEntries.filter { it.entryDate == weekEndStr }.sumOf { it.calories.toDouble() }.toFloat()
    }
    val kitchenClosedNow = remember(disciplineConfig, eatenTodayCalories) {
        disciplineConfig.isKitchenClosed(eatenTodayCalories = eatenTodayCalories)
    }

    val waterTotalOz by viewModel.waterTotalOz.collectAsState()
    val waterGoalOz by viewModel.targetWaterOz.collectAsState()
    val defaultContainerOz by viewModel.defaultContainerOz.collectAsState()
    val defaultContainerName by viewModel.defaultContainerName.collectAsState()
    val waterLogs by viewModel.waterLogsForDate.collectAsState()
    val waterWeekOz by viewModel.waterWeek.collectAsState()

    val currentWeight by viewModel.currentWeight.collectAsState()
    val previousWeight by viewModel.previousWeight.collectAsState()
    val weightUnit by viewModel.weightUnit.collectAsState()
    val mealTemplates by viewModel.mealTemplates.collectAsState()
    val availableFoods by viewModel.availableFoods.collectAsState()

    val chartPoints by viewModel.weightVsCaloriesChartData.collectAsState()
    val adaptiveCalc by viewModel.adaptiveTdeeCalculation.collectAsState()
    val selectedChartDays by viewModel.selectedChartRangeDays.collectAsState()
    val autoAdjustEnabled by viewModel.autoAdjustCalories.collectAsState()
    val calorieGoalMode by viewModel.calorieGoalMode.collectAsState()
    val calorieGoalOffset by viewModel.calorieGoalOffset.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    copyPlanFrom?.let { from ->
        val fromDate = from.firstOrNull()?.entryDate
        com.bytelog.app.ui.components.PlanDaysDialog(
            title = "Copy this plan to…",
            note = "${from.size} planned food${if (from.size == 1) "" else "s"}, same meals and amounts, go on each day you pick.",
            initial = emptySet(),
            exclude = fromDate,
            confirmLabel = { n -> "Copy to $n day${if (n == 1) "" else "s"}" },
            onConfirm = { days ->
                copyPlanFrom = null
                if (days.isNotEmpty()) viewModel.copyPlanned(from, days) { n ->
                    scope.launch { snackbarHostState.showSnackbar("Copied $n food${if (n == 1) "" else "s"} to ${days.size} day${if (days.size == 1) "" else "s"}") }
                }
            },
            onDismiss = { copyPlanFrom = null }
        )
    }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(Unit) {
        viewModel.syncMessage.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
    LaunchedEffect(Unit) {
        recipesViewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // "Logged 3 to Lunch · Undo" after coming back from search, so a mis-tap is one tap to take back
    val pendingUndo by viewModel.pendingUndo.collectAsState()
    LaunchedEffect(pendingUndo) {
        val batch = pendingUndo ?: return@LaunchedEffect
        viewModel.consumePendingUndo(batch)
        snackbarHostState.currentSnackbarData?.dismiss()
        val r = snackbarHostState.showSnackbar(batch.label, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Long)
        if (r == SnackbarResult.ActionPerformed) viewModel.undoLogged(batch.entries)
    }
    val showLogged: (com.bytelog.app.data.repository.LoggedBatch) -> Unit = { batch ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val r = snackbarHostState.showSnackbar(batch.label, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) viewModel.undoLogged(batch.entries)
        }
    }
    val mealShortcuts by viewModel.mealShortcuts.collectAsState()
    val whatFits by viewModel.whatFits.collectAsState()
    val weeklyReview by viewModel.weeklyReview.collectAsState()
    val weekPlan by viewModel.weekPlan.collectAsState()
    val weekShopping by viewModel.weekShopping.collectAsState()
    val plannedEntries by viewModel.plannedEntries.collectAsState()
    val homeTiles by viewModel.homeTiles.collectAsState()
    val (kitchenShelf, allKitchenItems) = com.bytelog.app.ui.kitchen.rememberKitchenShelf(
        table = appCtx.familyTableRepository, recipes = recipesViewModel,
        onLogged = { entry -> showLogged(com.bytelog.app.data.repository.LoggedBatch(listOf(entry), entry.mealName)) },
        onMessage = { msg, action ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, actionLabel = action, duration = androidx.compose.material3.SnackbarDuration.Short) == SnackbarResult.ActionPerformed
        },
        onOpenKitchen = onOpenKitchen
    )
    val leftoversTileShown = homeTiles.visible.any { it.tile == com.bytelog.app.data.repository.HomeTile.LEFTOVERS }
    val kitchenItems = if (leftoversTileShown) allKitchenItems.filter { it is com.bytelog.app.ui.kitchen.ShelfItem.Dish } else allKitchenItems
    val fabMenuLayout by viewModel.fabMenuLayout.collectAsState()

    // Fasting timer: time since food was last eaten, shown on today's diary once it's over an hour
    val lastMealAt by viewModel.lastMealAt.collectAsState()
    var clock by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { clock = System.currentTimeMillis(); kotlinx.coroutines.delay(30_000) } }
    val fastText = lastMealAt?.let { clock - it }?.takeIf { selectedDate == LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) && it >= com.bytelog.app.data.repository.Fasting.SHOW_AFTER_MS }
        ?.let { "Fasting " + com.bytelog.app.data.repository.Fasting.format(it) }
    val waterSizes = remember(defaultContainerOz, defaultContainerName) {
        val out = LinkedHashMap<String, Float>()
        listOf("Small glass" to 8f, "Glass" to 12f, "Pint" to 16f, "Large bottle" to 24f, "Quart" to 32f).forEach { (name, oz) ->
            if (kotlin.math.abs(oz - defaultContainerOz) >= 0.5f && out.values.none { kotlin.math.abs(it - oz) < 0.5f }) out[name] = oz
        }
        out["2 × $defaultContainerName"] = defaultContainerOz * 2f
        out.entries.sortedBy { it.value }.map { it.key to it.value }
    }

    val activeBatches by recipesViewModel.activeBatches.collectAsState()
    val recipeViews by recipesViewModel.recipes.collectAsState()
    // Not remembered: the right meal changes with the time of day while the app stays open.
    val quickLogMeal = com.bytelog.app.ui.viewmodel.RecipesViewModel.mealForNow(mealTypes)

    val isToday = remember(selectedDate) {
        selectedDate == LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
    }

    // The sheets and dialogs over the diary (see DiaryOverlays.kt) and what each is showing
    val overlays = rememberDiaryOverlayState()
    var openBatch by overlays::openBatch
    var editingEntry by overlays::editingEntry
    var activeMoveCopy by overlays::activeMoveCopy
    var mealToClear by overlays::mealToClear
    var showHydrationSheet by overlays::showHydrationSheet
    var showWeightDialog by overlays::showWeightDialog
    var showGoalAdjustDialog by overlays::showGoalAdjustDialog
    var copyingMealName by overlays::copyingMealName
    var savingTemplateMealName by overlays::savingTemplateMealName
    var showTemplatesSheet by overlays::showTemplatesSheet
    var templateTargetMeal by overlays::templateTargetMeal
    var shareTarget by overlays::shareTarget
    var showRecipeBuilderSheet by overlays::showRecipeBuilderSheet

    // Changing day: the new day's cards slide in from the side you moved towards and settle with a bounce.
    val reduceMotion = com.bytelog.app.ui.theme.LocalReduceMotion.current
    val dayShift = remember { androidx.compose.animation.core.Animatable(0f) }
    var shownDate by remember { mutableStateOf(selectedDate) }
    LaunchedEffect(selectedDate) {
        if (selectedDate != shownDate) {
            val direction = if (selectedDate > shownDate) 1f else -1f   // ISO dates sort as text
            shownDate = selectedDate
            if (!reduceMotion) {
                dayShift.snapTo(direction)
                dayShift.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 380f))
            }
        }
    }
    // Swiping sideways between days; the cards follow the finger before the day changes.
    val daySwipe = remember { com.bytelog.app.ui.diary.DaySwipeState() }
    val dayMotion = Modifier.graphicsLayer {
        val d = dayShift.value
        translationX = d * 64.dp.toPx() + daySwipe.offset.value
        alpha = 1f - kotlin.math.abs(d).coerceAtMost(1f) * 0.7f -
            (kotlin.math.abs(daySwipe.offset.value) / size.width.coerceAtLeast(1f)).coerceAtMost(0.4f)
    }
    val toolbarScroll = remember { com.bytelog.app.ui.diary.ToolbarScrollState() }
    var fabMenuOpen by remember { mutableStateOf(false) }
    var showVoiceLog by remember { mutableStateOf(false) }
    var voiceHeld by remember { mutableStateOf(false) }
    var heldTile by remember { mutableStateOf<com.bytelog.app.data.repository.HomeTile?>(null) }
    androidx.activity.compose.BackHandler(enabled = fabMenuOpen) { fabMenuOpen = false }
    val allWeights by viewModel.allWeights.collectAsState()
    val recentWeights = remember(allWeights, selectedDate, weightUnit) {
        allWeights.filter { it.entryDate <= selectedDate }.sortedBy { it.entryDate }.takeLast(7)
            .map { com.bytelog.app.ui.components.displayWeight(it, weightUnit) }
    }
    val dayDate = remember(selectedDate) { runCatching { LocalDate.parse(selectedDate) }.getOrElse { LocalDate.now() } }
    val heroShape = com.bytelog.app.ui.diary.BlobShape.forDay(dayDate.toEpochDay())
    val weightShape = com.bytelog.app.ui.diary.BlobShape.CIRCLE

    val headerState = com.bytelog.app.ui.components.rememberHeaderCollapseState()
    // ----- Home tiles: which show (a tile with nothing to show stays out of the way), and which fold at the top -----
    var editingHome by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = editingHome) { editingHome = false }
    // A small tile tapped opens its full version in a panel under its row, until tapped again, "Show less", another day or editing
    var expandedTile by remember { mutableStateOf<com.bytelog.app.data.repository.HomeTile?>(null) }
    LaunchedEffect(selectedDate, editingHome) { expandedTile = null }
    androidx.activity.compose.BackHandler(enabled = expandedTile != null && !editingHome) { expandedTile = null }
    val shownTiles = homeTiles.visible.filter { placed ->
        when (placed.tile) {
            com.bytelog.app.data.repository.HomeTile.WEEKLY_REVIEW -> weeklyReview != null
            com.bytelog.app.data.repository.HomeTile.FASTING -> fastingRepository != null
            com.bytelog.app.data.repository.HomeTile.CAFFEINE -> caffeineRepository != null
            com.bytelog.app.data.repository.HomeTile.LEFTOVERS -> activeBatches.isNotEmpty()
            com.bytelog.app.data.repository.HomeTile.FAMILY -> family.members.isNotEmpty()
            com.bytelog.app.data.repository.HomeTile.PLANNED -> plannedEntries.isNotEmpty()
            com.bytelog.app.data.repository.HomeTile.WHAT_FITS -> whatFits.isNotEmpty()
            else -> true
        }
    }
    val foldCount = com.bytelog.app.data.repository.TileGrid.foldCount(shownTiles)
    val headerTiles = shownTiles.take(foldCount)
    val listTiles = shownTiles.drop(foldCount)
    // With nothing at the top to fold, scrolling goes straight to the list
    val foldScroll: Modifier = if (headerTiles.isNotEmpty() || kitchenItems.isNotEmpty()) Modifier.nestedScroll(headerState.connection) else Modifier

    val headerFraction = com.bytelog.app.ui.components.rememberHeaderFraction(headerState)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Whenever the list comes to rest, however it was scrolled (a finger, or the list moving by itself after
    // logging), the header settles to full cards or slim strips: it never stays half folded
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress }.collect { scrolling -> if (!scrolling) headerState.settle() }
    }
    // The title and the header cards sit above the list; a drag that starts on them scrolls the list too (folding
    // the header first, like a drag on the list), so the home screen scrolls wherever you touch it.
    val scrollsList = Modifier
        .nestedScroll(toolbarScroll.connection)
        .then(foldScroll)
        .scrollable(listState, androidx.compose.foundation.gestures.Orientation.Vertical, reverseDirection = true)
    val poppedKeys = remember { mutableSetOf<Any>() }


    // The clock, to the minute, so meals fold away on their own once their time has passed
    val nowTime by androidx.compose.runtime.produceState(java.time.LocalTime.now()) {
        while (true) { kotlinx.coroutines.delay(60_000); value = java.time.LocalTime.now() }
    }
    val loggedMealGroups: List<DisplayMealGroup> = remember(entries, mealTypes) {
        if (entries.isEmpty()) return@remember emptyList()

        // Each entry's meal: the meal type with its name, else the one with its id. The name wins, so an entry whose
        // id and name disagree is never listed under another meal's name; and one group per meal keeps the list's
        // keys unique (a repeated key crashes it).
        fun mealOf(e: com.bytelog.app.data.local.model.FoodEntry) =
            mealTypes.find { it.name.trim().equals(e.mealName.trim(), ignoreCase = true) }
                ?: mealTypes.find { it.id.equals(e.mealTypeId, ignoreCase = true) }
        val grouped = entries.groupBy { e -> (mealOf(e)?.name ?: e.mealName).trim().lowercase() }
        grouped.map { (_, mealEntries) ->
            val matchedMealType = mealOf(mealEntries.first())
            val displayName = matchedMealType?.name?.trim()?.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                ?: mealEntries.first().mealName.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            val mealId = matchedMealType?.id ?: mealEntries.first().mealTypeId

            DisplayMealGroup(
                mealTypeId = mealId,
                mealName = displayName,
                calories = mealEntries.sumOf { it.calories.toDouble() }.toFloat(),
                entries = mealEntries,
                defaultHour = matchedMealType?.defaultHour
            )
        }.sortedBy { group ->
            val sortIdx = mealTypes.indexOfFirst { it.name.trim().equals(group.mealName, ignoreCase = true) }
            if (sortIdx >= 0) sortIdx else 999
        }
    }

    // The calorie, water and weight cards, shared by the folding top and the list
    val calorieHero: @Composable (fraction: () -> Float) -> Unit = { fraction ->
                    com.bytelog.app.ui.diary.CalorieHero(
                        eaten = dailySummary.totalCalories.roundToInt(),
                        goal = dailySummary.targetCalories.roundToInt(),
                        progress = dailySummary.calorieProgress,
                        shape = heroShape,
                        fraction = fraction,
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    )
                }
    val waterExpanded: @Composable () -> Unit = {
                    com.bytelog.app.ui.diary.WaterExpanded(
                        currentOz = waterTotalOz,
                        targetOz = waterGoalOz,
                        defaultOz = defaultContainerOz,
                        containerName = defaultContainerName,
                        onLogDefault = { viewModel.logDefaultDrink() },
                        onLogDouble = {
                            viewModel.quickAddWaterOz(amountOz = defaultContainerOz * 2f, containerName = "${defaultContainerName} x2")
                        },
                        onCustom = { showHydrationSheet = true },
                        onUndo = { viewModel.undoLastDrink() },
                        sizes = waterSizes,
                        onLogAmount = { oz, label -> viewModel.quickAddWaterOz(amountOz = oz, containerName = label) }
                    )
                }
    val waterPill: @Composable () -> Unit = {
                    com.bytelog.app.ui.diary.WaterPill(
                        currentOz = waterTotalOz,
                        targetOz = waterGoalOz,
                        defaultOz = defaultContainerOz,
                        onLogDefault = { viewModel.logDefaultDrink() },
                        sizes = waterSizes,
                        onLogAmount = { oz, label -> viewModel.quickAddWaterOz(amountOz = oz, containerName = label) },
                        onCustom = { showHydrationSheet = true }
                    )
                }
    val weightExpanded: @Composable () -> Unit = {
                    com.bytelog.app.ui.diary.WeightExpanded(
                        weight = currentWeight?.let { com.bytelog.app.ui.components.displayWeight(it, weightUnit) },
                        unit = weightUnit,
                        delta = com.bytelog.app.ui.components.weightChange(currentWeight, previousWeight, weightUnit),
                        recent = recentWeights,
                        shape = weightShape,
                        onOpen = { showWeightDialog = true }
                    )
                }
    val weightPill: @Composable () -> Unit = {
                    com.bytelog.app.ui.diary.WeightPill(
                        weight = (currentWeight ?: previousWeight)?.let { com.bytelog.app.ui.components.displayWeight(it, weightUnit) },
                        unit = weightUnit,
                        delta = com.bytelog.app.ui.components.weightChange(currentWeight, previousWeight, weightUnit),
                        shape = weightShape
                    )
                }

    val startEditing: () -> Unit = {
        if (!editingHome) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            fabMenuOpen = false
            editingHome = true
        }
    }
    val activeFastNow by (fastingRepository?.activeFast ?: remember { kotlinx.coroutines.flow.MutableStateFlow<com.bytelog.app.data.fasting.FastingLog?>(null) }).collectAsState()
    val caffeineNow by (caffeineRepository?.status ?: remember { kotlinx.coroutines.flow.MutableStateFlow<com.bytelog.app.data.caffeine.CaffeineStatus?>(null) }).collectAsState()
    val tilesOnScreen = shownTiles.map { it.tile }.toSet()
    val progressPhotoList by (progressPhotos ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<com.bytelog.app.data.photos.ProgressPhotoItem>()) }).collectAsState()
    val healthNow by (healthSummary ?: remember { kotlinx.coroutines.flow.flowOf<com.bytelog.app.ui.dashboard.HealthSummary?>(null) }).collectAsState(initial = null)
    val fastingShown = com.bytelog.app.data.repository.HomeTile.FASTING in tilesOnScreen
    val caffeineShown = com.bytelog.app.data.repository.HomeTile.CAFFEINE in tilesOnScreen
    LaunchedEffect(fastingRepository, fastingShown) { if (fastingShown) fastingRepository?.refresh() }
    LaunchedEffect(caffeineRepository, selectedDate, caffeineShown) { if (caffeineShown) runCatching { caffeineRepository?.refresh(selectedDate) } }
    val logFoodNow: () -> Unit = {
        val m = quickLogMeal ?: mealTypes.firstOrNull() ?: com.bytelog.app.data.local.model.MealType.DEFAULT_MEAL_TYPES.first()
        onNavigateToSearch(m.id, m.name.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }, selectedDate)
    }
    val faceOf = com.bytelog.app.ui.dashboard.rememberTileFaces(
        com.bytelog.app.ui.dashboard.DashboardData(
            summary = dailySummary,
            waterOz = waterTotalOz,
            waterGoalOz = waterGoalOz,
            drinkOz = defaultContainerOz,
            drinks = waterLogs.size,
            waterWeek = waterWeekOz,
            weight = (currentWeight ?: previousWeight)?.let { com.bytelog.app.ui.components.displayWeight(it, weightUnit) },
            weightUnit = weightUnit,
            weightDelta = com.bytelog.app.ui.components.weightChange(currentWeight, previousWeight, weightUnit),
            recentWeights = recentWeights,
            weeklyReview = weeklyReview,
            activeFast = activeFastNow,
            sinceLastMealMs = lastMealAt?.let { clock - it }?.takeIf { isToday },
            nowMs = clock,
            caffeine = caffeineNow,
            batches = activeBatches,
            family = family.members.map { m -> family.today[m.userId].let { t -> Triple(m.displayName, t?.calories ?: 0f, t?.goal) } },
            planned = plannedEntries,
            weekPlan = weekPlan,
            shopping = weekShopping.first,
            shoppingChecked = weekShopping.second,
            fits = whatFits,
            days = chartPoints,
            tdee = adaptiveCalc.takeIf { it.tdee > 0f },
            meals = loggedMealGroups.map { it.mealName to it.calories },
            mealNow = (quickLogMeal ?: mealTypes.firstOrNull())?.name?.trim()?.replaceFirstChar { it.titlecase() } ?: "Breakfast",
            mealShortcuts = mealShortcuts.values.flatMap { sc -> listOfNotNull(sc.yesterday.takeIf { it.isNotEmpty() }) }
                .map { foods -> foods.first().mealName.trim().replaceFirstChar { it.titlecase() } to foods.joinToString(", ") { it.foodName } },
            photos = progressPhotoList.map { item -> item.date to suspend { loadPhoto?.invoke(item)?.asImageBitmap() } },
            health = healthNow
        ),
        com.bytelog.app.ui.dashboard.DashboardActions(
            calories = onOpenReports,
            water = { showHydrationSheet = true },
            logDrink = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); viewModel.logDefaultDrink() },
            weight = { showWeightDialog = true },
            week = onOpenReports,
            fasting = onOpenFasting,
            caffeine = onOpenCaffeine,
            reports = onOpenReports,
            photos = onOpenProgressPhotos,
            health = onOpenHealthConnect,
            leftovers = { openBatch = activeBatches.firstOrNull() },
            family = onOpenFamily,
            planner = onOpenPlanner,
            shopping = onOpenShoppingList,
            whatFits = logFoodNow,
            quickLog = logFoodNow,
            trends = onOpenReports,
            meals = {}
        )
    )

    // Each tile as a full-width card (the meals are their own list items)
    val fullTile: @Composable (com.bytelog.app.data.repository.HomeTile) -> Unit = { tile ->
        when (tile) {
            com.bytelog.app.data.repository.HomeTile.CALORIES -> {
                Box(Modifier.fillMaxWidth().tileCard(), contentAlignment = Alignment.CenterStart) {
                    com.bytelog.app.ui.diary.HeroMacros(dailySummary, weeklyBank)
                    Box(Modifier.padding(start = 14.dp)) { calorieHero { 0f } }
                }
            }
            com.bytelog.app.data.repository.HomeTile.WATER -> Box(Modifier.fillMaxWidth().tileCard()) { waterExpanded() }
            com.bytelog.app.data.repository.HomeTile.WEIGHT -> Box(Modifier.fillMaxWidth().tileCard()) { weightExpanded() }
            com.bytelog.app.data.repository.HomeTile.WEEKLY_REVIEW -> weeklyReview?.let { review ->
                              Box(Modifier) {
                                com.bytelog.app.ui.diary.WeeklyReviewCard(review, weightUnit, onDismiss = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.dismissWeeklyReview(review)
                                })
                              }
                            }
            com.bytelog.app.data.repository.HomeTile.FASTING -> if (fastingRepository != null) {
                                    val activeFast by fastingRepository.activeFast.collectAsState()
                                    val fastPrefs by fastingRepository.preferences.collectAsState()
                                                                        Box(Modifier) {
                                        com.bytelog.app.ui.fasting.FastingCard(
                                            activeFast = activeFast,
                                            defaultProtocolCode = fastPrefs.defaultProtocol,
                                            onStartFast = {
                                                val protocol = com.bytelog.app.data.fasting.FastingProtocol.fromCode(fastPrefs.defaultProtocol)
                                                val now = java.time.Instant.now()
                                                val target = now.plusSeconds((fastPrefs.targetFastingHours * 3600f).toLong())
                                                scope.launch {
                                                    fastingRepository.startFast(
                                                        startTimeIso = now.toString(),
                                                        targetEndTimeIso = target.toString(),
                                                        fastingType = protocol.code
                                                    )
                                                }
                                            },
                                            onEndFast = {
                                                activeFast?.let { fast ->
                                                    scope.launch {
                                                        fastingRepository.endFast(
                                                            id = fast.id,
                                                            endTimeIso = java.time.Instant.now().toString(),
                                                            startTimeIso = fast.startTime,
                                                            targetEndTimeIso = fast.targetEndTime,
                                                            fastingType = fast.fastingType
                                                        )
                                                    }
                                                }
                                            },
                                            onOpenDetails = onOpenFasting
                                        )
                                    }
                                }
            com.bytelog.app.data.repository.HomeTile.CAFFEINE -> if (caffeineRepository != null) {
                                    val caffeineStatus by caffeineRepository.status.collectAsState()
                                    val latestCaffeine by caffeineRepository.latestItem.collectAsState()
                                                                        Box(Modifier) {
                                        com.bytelog.app.ui.caffeine.CaffeineCard(
                                            status = caffeineStatus,
                                            latestItem = latestCaffeine,
                                            onQuickLogItem = { itemName, itemMg ->
                                                val nowHHmm = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                                                // The meal for this time of day (a morning coffee goes with breakfast)
                                                val mealId = com.bytelog.app.ui.viewmodel.RecipesViewModel.mealForNow(mealTypes)?.id.orEmpty()
                                                scope.launch {
                                                    val logged = runCatching { caffeineRepository.logCaffeine(itemName, itemMg, nowHHmm, selectedDate, mealId).getOrThrow() }
                                                    snackbarHostState.showSnackbar(
                                                        if (logged.isSuccess) "Logged $itemName (${itemMg.roundToInt()} mg caffeine)" else "Couldn't log $itemName"
                                                    )
                                                }
                                            },
                                            onOpenDetail = onOpenCaffeine
                                        )
                                    }
                                }
            com.bytelog.app.data.repository.HomeTile.LEFTOVERS -> Box(Modifier.fillMaxWidth().tileCard().padding(vertical = 12.dp)) {
                              Box(Modifier) {
                                com.bytelog.app.ui.recipes.FridgeStrip(
                                    batches = activeBatches,
                                    targetMealName = quickLogMeal?.name ?: "your diary",
                                    onQuickLog = { status ->
                                        quickLogMeal?.let { meal ->
                                            recipesViewModel.logFromBatch(status, selectedDate, meal, portions = 1f)
                                        }
                                    },
                                    onOpen = { openBatch = it }
                                )
                              }
                            }
            com.bytelog.app.data.repository.HomeTile.FAMILY -> {
                              Box(Modifier) {
                                com.bytelog.app.ui.family.FamilyStrip(family.members, family.today, onOpenFamilyMember, onOpenFamily)
                              }
                            }
            com.bytelog.app.data.repository.HomeTile.PLANNED -> {
                                    com.bytelog.app.ui.diary.PlannedCard(
                                        planned = plannedEntries,
                                        loggedCalories = dailySummary.totalCalories,
                                        calorieGoal = dailySummary.targetCalories,
                                        ahead = com.bytelog.app.data.repository.PlanRepository.isFuture(selectedDate),
                                        onEat = { items ->
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.eatPlanned(items)
                                        },
                                        onRemove = { p ->
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.removePlanned(listOf(p))
                                            scope.launch {
                                                val r = snackbarHostState.showSnackbar("Removed ${p.foodName} from the plan", actionLabel = "Undo")
                                                if (r == SnackbarResult.ActionPerformed) viewModel.restorePlanned(listOf(p))
                                            }
                                        },
                                        modifier = Modifier,
                                        onCopyToDays = { copyPlanFrom = plannedEntries },
                                        onShoppingList = onOpenShoppingList,
                                        onOpenPlanner = onOpenPlanner
                                    )
                                }
            com.bytelog.app.data.repository.HomeTile.MEAL_PLAN -> {
                                com.bytelog.app.ui.diary.MealPlanHomeCard(
                                    days = weekPlan, calorieGoal = dailySummary.targetCalories, onOpen = onOpenPlanner,
                                    modifier = Modifier
                                )
                            }
            com.bytelog.app.data.repository.HomeTile.SHOPPING -> {
                                com.bytelog.app.ui.diary.ShoppingHomeCard(
                                    list = weekShopping.first, checked = weekShopping.second, onOpen = onOpenShoppingList, onScanReceipt = onScanReceipt, onBestValue = onBestValue,
                                    modifier = Modifier
                                )
                            }
            com.bytelog.app.data.repository.HomeTile.WHAT_FITS -> {
                                val fitMeal = quickLogMeal ?: mealTypes.firstOrNull() ?: com.bytelog.app.data.local.model.MealType.DEFAULT_MEAL_TYPES.first()
                                val fitMealName = fitMeal.name.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                                com.bytelog.app.ui.diary.WhatFitsCard(
                                    caloriesLeft = (dailySummary.targetCalories - dailySummary.totalCalories).roundToInt(),
                                    proteinLeft = (dailySummary.targetProtein - dailySummary.totalProtein).roundToInt(),
                                    options = whatFits,
                                    mealName = fitMealName,
                                    onLog = { option ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.logFit(option, fitMeal.id, fitMealName, showLogged)
                                    },
                                    modifier = Modifier
                                )
                            }
            com.bytelog.app.data.repository.HomeTile.QUICK_LOG -> {
                            val candidateMeals = remember(mealTypes) {
                                (if (mealTypes.isNotEmpty()) mealTypes else com.bytelog.app.data.local.model.MealType.DEFAULT_MEAL_TYPES)
                                    .distinctBy { it.name.trim().lowercase() }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tileCard()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (loggedMealGroups.isEmpty()) "START LOGGING" else "LOG TO ANOTHER MEAL",
                                    color = ByteCreamMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp
                                )

                                // One tap logs a whole meal: what you had yesterday, or your usual
                                val loggedKeys = loggedMealGroups.map { com.bytelog.app.data.repository.MealPatterns.mealKey(it.mealName) }.toSet()
                                candidateMeals.forEach { mt ->
                                    val key = com.bytelog.app.data.repository.MealPatterns.mealKey(mt.name)
                                    val sc = mealShortcuts[key]
                                    if (sc != null && key !in loggedKeys) {
                                        val cleanName = mt.name.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                                        MealShortcutRow(
                                            mealName = cleanName,
                                            shortcuts = sc,
                                            onLog = { source ->
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                viewModel.logShortcut(source, mt.id, cleanName, showLogged)
                                            }
                                        )
                                    }
                                }

                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MacroProtein.copy(alpha = 0.15f))
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    templateTargetMeal = null
                                                    showTemplatesSheet = true
                                                }
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                         ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.RestaurantMenu,
                                                    contentDescription = null,
                                                    tint = MacroProtein,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Templates",
                                                    color = MacroProtein,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    items(candidateMeals, key = { it.id }) { mt ->
                                        val cleanName = mt.name.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(ByteSurfaceDark)
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onNavigateToSearch(mt.id, cleanName, selectedDate)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = null,
                                                    tint = ByteTomato,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = cleanName,
                                                    color = ByteCream,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
            com.bytelog.app.data.repository.HomeTile.TRENDS -> {
                            WeightVsCaloriesCard(
                                modifier = Modifier,
                                chartPoints = chartPoints,
                                calculation = adaptiveCalc,
                                selectedDaysRange = selectedChartDays,
                                weightUnit = weightUnit,
                                onSelectDaysRange = { days ->
                                    viewModel.setChartRange(days)
                                },
                                onOpenGoalAdjuster = {
                                    showGoalAdjustDialog = true
                                }
                            )
                        }
            com.bytelog.app.data.repository.HomeTile.REPORTS, com.bytelog.app.data.repository.HomeTile.PROGRESS_PHOTOS,
            com.bytelog.app.data.repository.HomeTile.HEALTH_CONNECT ->
                com.bytelog.app.ui.dashboard.SummaryTile(faceOf(tile), com.bytelog.app.data.repository.TileSize.FULL, onLongClick = startEditing)
            com.bytelog.app.data.repository.HomeTile.MEALS -> {}
        }
    }

    // A small tile's tap opens it out; other sizes go where the tile goes
    val tileFaceFor: (com.bytelog.app.data.repository.PlacedTile) -> com.bytelog.app.ui.dashboard.TileFace = { placed ->
        val f = faceOf(placed.tile)
        if (placed.size != com.bytelog.app.data.repository.TileSize.SMALL) f
        else f.copy(onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            expandedTile = if (expandedTile == placed.tile) null else placed.tile
        })
    }
    // The panel under a row: the opened small tile's full version, growing down out of the row, and "Show less"
    val openPanel: @Composable (com.bytelog.app.data.repository.HomeTile) -> Unit = { tile ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.then(com.bytelog.app.ui.dashboard.growIn())) { fullTile(tile) }
            com.bytelog.app.ui.dashboard.ShowLessButton { expandedTile = null }
        }
    }
    // A tile at the top: its full or tile version, and the strip it folds into
    val foldSpec: (com.bytelog.app.data.repository.PlacedTile, Int, Boolean, androidx.compose.ui.unit.Dp) -> com.bytelog.app.ui.dashboard.FoldTileSpec = { placed, foldedSpan, isHero, tileHeight ->
        val tile = placed.tile
        val face = faceOf(tile)
        val full = placed.size == com.bytelog.app.data.repository.TileSize.FULL
        val bare = full && (tile == com.bytelog.app.data.repository.HomeTile.CALORIES || tile == com.bytelog.app.data.repository.HomeTile.WATER || tile == com.bytelog.app.data.repository.HomeTile.WEIGHT)
        com.bytelog.app.ui.dashboard.FoldTileSpec(
            key = tile.key,
            span = placed.size.span,
            ownCard = !bare,
            stripHeight = if (isHero && foldedSpan == 4) 64.dp else 54.dp,
            // Half and small tiles take a long press themselves; water's drink button has its own
            onLongPress = if (!full || tile == com.bytelog.app.data.repository.HomeTile.WATER) null else ({ haptic.performHapticFeedback(HapticFeedbackType.LongPress); heldTile = tile }),
            expanded = {
                when {
                    !full -> com.bytelog.app.ui.dashboard.SummaryTile(tileFaceFor(placed), placed.size, onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); heldTile = tile }, height = tileHeight, selected = tile == expandedTile)
                    tile == com.bytelog.app.data.repository.HomeTile.CALORIES -> com.bytelog.app.ui.diary.HeroMacros(dailySummary, weeklyBank)
                    tile == com.bytelog.app.data.repository.HomeTile.WATER -> waterExpanded()
                    tile == com.bytelog.app.data.repository.HomeTile.WEIGHT -> weightExpanded()
                    else -> fullTile(tile)
                }
            },
            compact = { span ->
                when {
                    isHero -> com.bytelog.app.ui.diary.HeroStrip(dailySummary, narrow = span < 4)
                    tile == com.bytelog.app.data.repository.HomeTile.WATER && span >= 2 -> waterPill()
                    tile == com.bytelog.app.data.repository.HomeTile.WEIGHT && span >= 2 -> weightPill()
                    else -> com.bytelog.app.ui.dashboard.TileStrip(face, span)
                }
            }
        )
    }

    Scaffold(
        modifier = Modifier.fluidBackdrop(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = Color.Transparent
    ) { paddingValues ->
      // The diary is the backdrop the floating toolbar and add button blur
      val haze = remember { dev.chrisbanes.haze.HazeState() }
      Box(Modifier.fillMaxSize().padding(paddingValues)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(Modifier.blurSource(haze))
                .padding(horizontal = 16.dp)
        ) {
            // The day, small, so the cards start near the top. Settings, Family and the assistant are in the + menu.
            Box(scrollsList) {
                com.bytelog.app.ui.diary.CompactDayLine(
                    date = selectedDate,
                    title = describeDay(selectedDate),
                    subtitle = dayDate.format(DateTimeFormatter.ofPattern("EEE, MMM d")),
                    badge = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            fastText?.let { t -> com.bytelog.app.ui.diary.FastingPill(t) }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (familyTableDishes.isNotEmpty()) ByteTomato.copy(alpha = 0.16f)
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    )
                                    .clickable(onClick = onOpenKitchen)
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (familyTableDishes.isNotEmpty()) "Kitchen · ${familyTableDishes.size}" else "Kitchen",
                                    color = if (familyTableDishes.isNotEmpty()) ByteTomato else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                )
            }
            updateBanner?.invoke(Modifier.padding(top = 6.dp))
            if (kitchenClosedNow) {
                val reason = disciplineConfig.closedReason(eatenTodayCalories = eatenTodayCalories)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Kitchen Closed",
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (reason != null) {
                            Text(
                                "$reason · Reopens at midnight",
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                fontSize = 11.sp
                            )
                        }
                    }
                    androidx.compose.material3.TextButton(onClick = {
                        scope.launch {
                            val todayStr = LocalDate.now().toString()
                            appCtx.settingsRepository.updateDisciplineConfig {
                                it.copy(kitchenClosedManualDate = null, kitchenReopenedDate = todayStr)
                            }
                            com.bytelog.app.wear.WearSync.pushToday(appCtx)
                        }
                    }) {
                        Text("Reopen", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            // The kitchen: dishes on the Family Table, leftovers in the fridge (and meal prep, when its own tile
            // isn't on the home screen). Tap one to log a serving to the meal for now; hold for more.
            if (kitchenItems.isNotEmpty() && quickLogMeal != null) {
                com.bytelog.app.ui.kitchen.KitchenShelfRow(
                    items = kitchenItems,
                    mealName = quickLogMeal.name,
                    onLog = { item, n -> kitchenShelf.log(item, n, selectedDate, quickLogMeal.id, quickLogMeal.name) },
                    onRemove = { kitchenShelf.remove(it) },
                    onOpen = { item ->
                        when (item) {
                            is com.bytelog.app.ui.kitchen.ShelfItem.Prep -> openBatch = item.status
                            is com.bytelog.app.ui.kitchen.ShelfItem.Dish -> item.dish.recipeId?.let { onOpenRecipe(it) } ?: onOpenKitchen()
                        }
                    },
                    // Folds away with the header as the diary scrolls down; back at the top it opens again
                    modifier = Modifier.foldAway(headerFraction).padding(top = 6.dp),
                    cardColor = MaterialTheme.colorScheme.surfaceContainer,
                )
            }
            Spacer(Modifier.height(8.dp))

          // Header and list: swipe sideways here to change day
          androidx.compose.animation.Crossfade(editingHome, label = "edit_home") { editing ->
          if (editing) {
              com.bytelog.app.ui.dashboard.HomeTilesEditor(
                  saved = homeTiles,
                  faceOf = faceOf,
                  onChange = { viewModel.saveHomeTiles(it) },
                  onDone = { editingHome = false },
                  modifier = Modifier.fillMaxSize()
              )
          } else {
          Column(
              Modifier
                  .fillMaxSize()
                  .daySwipe(daySwipe, enabled = !fabMenuOpen) { direction ->
                      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                      viewModel.changeDay(direction.toLong())
                  }
          ) {
            // The first tiles (up to three, above Meals) fold into slim strips as the list scrolls
            if (headerTiles.isNotEmpty()) {
                val folded = com.bytelog.app.ui.dashboard.foldedSpans(headerTiles.map { it.size.span })
                val heroIndex = headerTiles.indexOfFirst { it.tile == com.bytelog.app.data.repository.HomeTile.CALORIES && it.size == com.bytelog.app.data.repository.TileSize.FULL }
                com.bytelog.app.ui.dashboard.DashboardHeader(
                    fraction = headerFraction,
                    tiles = com.bytelog.app.ui.dashboard.rowHeights(headerTiles.map { it.size }).let { heights ->
                        headerTiles.mapIndexed { i, placed -> foldSpec(placed, folded[i], i == heroIndex, heights[i]) }
                    },
                    heroIndex = heroIndex,
                    hero = if (heroIndex >= 0) ({ calorieHero(headerFraction) }) else null,
                    modifier = dayMotion.then(scrollsList)
                )
                Spacer(modifier = Modifier.height(12.dp))
            }


            // Meal Categories List (Shows only logged meals, plus quick meal chips to add new ones)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(dayMotion)
                    .nestedScroll(toolbarScroll.connection)
                    .then(foldScroll),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // A small tile at the top opened: its panel comes first, just under the top
                headerTiles.firstOrNull { it.tile == expandedTile && it.size == com.bytelog.app.data.repository.TileSize.SMALL }?.let { open ->
                    item(key = "open_${open.tile.key}") {
                        Box(Modifier.homeItem(this, listState, "open_${open.tile.key}")) { openPanel(open.tile) }
                    }
                }
                com.bytelog.app.data.repository.TileGrid.rows(listTiles).forEach { row ->
                    val first = row.first()
                    when {
                        first.tile == com.bytelog.app.data.repository.HomeTile.MEALS -> {
                        if (loggedMealGroups.isEmpty()) {
                            item(key = "meals_empty") {
                                Column(
                                    modifier = Modifier
                                        .homeItem(this, listState, "meals_empty")
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(ByteSurfaceDark.copy(alpha = 0.5f))
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "No foods logged for this date",
                                        color = ByteCream,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Choose a meal below to start logging.",
                                        color = ByteCreamMuted,
                                        fontSize = 13.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MacroProtein.copy(alpha = 0.15f))
                                                .clickable {
                                                    templateTargetMeal = null
                                                    showTemplatesSheet = true
                                                }
                                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = "Templates & Recipes",
                                                color = MacroProtein,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(ByteTomato.copy(alpha = 0.15f))
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onOpenRecentMeals()
                                                }
                                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = "Copy Recent Meals",
                                                color = ByteTomato,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            items(loggedMealGroups, key = { it.mealName }) { group ->
                              Box(Modifier.homeItem(this, listState, group.mealName).popIn(group.mealName, poppedKeys)) {
                                DiaryMealItem(
                                    group = group, collapsedByDefault = mealTimePassed(selectedDate, group.defaultHour, nowTime),
                                    selectedDate = selectedDate, overlays = overlays, viewModel = viewModel,
                                    canShare = family.members.any { it.canWriteDiary }, snackbarHostState = snackbarHostState, scope = scope,
                                    onNavigateToSearch = onNavigateToSearch, onNavigateToBarcode = onNavigateToBarcode,
                                    onEditFood = onEditFood
                                )
                              }
                            }
                        }
                        }
                        row.size == 1 && first.size == com.bytelog.app.data.repository.TileSize.FULL -> {
                            item(key = first.tile.key) {
                                Box(
                                    Modifier.homeItem(this, listState, first.tile.key)
                                        .longPressToEdit(first.tile != com.bytelog.app.data.repository.HomeTile.WATER) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            heldTile = first.tile
                                        }
                                ) { fullTile(first.tile) }
                            }
                        }
                        else -> {
                            // Half and small tiles side by side
                            val rowKey = "row_" + row.joinToString("_") { it.tile.key }
                            item(key = rowKey) {
                                com.bytelog.app.ui.dashboard.TileRow(row.map { it.size.span }, Modifier.homeItem(this, listState, rowKey)) {
                                    val h = com.bytelog.app.ui.dashboard.rowHeight(row.map { it.size })
                                    row.forEach { t ->
                                        com.bytelog.app.ui.dashboard.SummaryTile(tileFaceFor(t), t.size, onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            heldTile = t.tile
                                        }, height = h, selected = t.tile == expandedTile)
                                    }
                                }
                            }
                            // A small tile in this row opened: its panel goes under the row
                            row.firstOrNull { it.tile == expandedTile && it.size == com.bytelog.app.data.repository.TileSize.SMALL }?.let { open ->
                                item(key = "open_${open.tile.key}") {
                                    Box(Modifier.homeItem(this, listState, "open_${open.tile.key}")) { openPanel(open.tile) }
                                }
                            }
                        }
                    }
                }

                // Arrange the tiles above
                item(key = "customize_home") {
                    Box(Modifier.fillMaxWidth().animateItem(fadeInSpec = null, fadeOutSpec = null), contentAlignment = Alignment.Center) {
                        Row(
                            Modifier
                                .pressBounce()
                                .glass(com.bytelog.app.ui.theme.GlassLevel.Thin, RoundedCornerShape(50))
                                .clickable {
                                    startEditing()
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = ByteCreamMuted, modifier = Modifier.size(16.dp))
                            Text("Edit home", color = ByteCreamMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(112.dp))
                }
            }
          }
          }
          }
        }

        // Which day a sideways swipe would open
        com.bytelog.app.ui.diary.DaySwipeHint(
            state = daySwipe,
            previousLabel = describeDay(dayDate.minusDays(1).toString()),
            nextLabel = describeDay(dayDate.plusDays(1).toString())
        )

        // Floating day toolbar (hides while scrolling down) and the add menu
        androidx.compose.runtime.CompositionLocalProvider(com.bytelog.app.ui.theme.LocalHazeState provides haze) {
        com.bytelog.app.ui.diary.DayToolbar(
            hidden = (toolbarScroll.hidden && !fabMenuOpen) || editingHome,
            dayLabel = describeDay(selectedDate),
            onPrev = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.changeDay(-1)
            },
            onToday = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.setDate(LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")))
            },
            onNext = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.changeDay(1)
            },
            onRecent = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onOpenRecentMeals()
            },
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 18.dp)
        )
        if (!editingHome) com.bytelog.app.ui.diary.DiaryFabMenu(
            expanded = fabMenuOpen,
            onExpandedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                fabMenuOpen = it
            },
            onLongPress = { voiceHeld = true; showVoiceLog = true },
            onLongPressEnd = { voiceHeld = false },
            items = com.bytelog.app.ui.diary.diaryMenuItems(
                layout = fabMenuLayout,
                handlers = buildMap {
                    val meal = { quickLogMeal ?: mealTypes.firstOrNull() ?: com.bytelog.app.data.local.model.MealType.DEFAULT_MEAL_TYPES.first() }
                    put(com.bytelog.app.data.repository.FabAction.SEARCH) { meal().let { onNavigateToSearch(it.id, it.name, selectedDate) } }
                    put(com.bytelog.app.data.repository.FabAction.SCAN) { meal().let { onNavigateToBarcode(it.id, it.name, selectedDate) } }
                    put(com.bytelog.app.data.repository.FabAction.PHOTO) { meal().let { onNavigateToPhoto(it.id, it.name, selectedDate) } }
                    put(com.bytelog.app.data.repository.FabAction.IMPORT, onImportRecipe)
                    put(com.bytelog.app.data.repository.FabAction.ASK, onNavigateToChat)
                    put(com.bytelog.app.data.repository.FabAction.SETTINGS, onNavigateToSettings)
                    if (familyViewModel != null) put(com.bytelog.app.data.repository.FabAction.FAMILY, onOpenFamily)
                }
            )
        )
        }
      }
    }

    DiaryOverlays(
        state = overlays, viewModel = viewModel, recipesViewModel = recipesViewModel, familyViewModel = familyViewModel,
        family = family, selectedDate = selectedDate, mealTypes = mealTypes, quickLogMeal = quickLogMeal,
        snackbarHostState = snackbarHostState, scope = scope, entryPhotos = entryPhotos, onEditFood = onEditFood,
        onOpenRecipe = onOpenRecipe, onImportRecipe = onImportRecipe
    )

    if (showVoiceLog) {
        com.bytelog.app.ui.components.VoiceLogSheet(
            selectedDate = selectedDate,
            held = voiceHeld,
            onDismiss = { showVoiceLog = false; voiceHeld = false },
            onLogged = { msg ->
                showVoiceLog = false
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            onAskDonkey = {
                showVoiceLog = false
                onNavigateToChat()
            }
        )
    }

    heldTile?.let { tile ->
        val currentMeal = quickLogMeal ?: mealTypes.firstOrNull() ?: com.bytelog.app.data.local.model.MealType.DEFAULT_MEAL_TYPES.first()
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val actions: List<com.bytelog.app.ui.dashboard.TileHoldAction> = when (tile) {
            com.bytelog.app.data.repository.HomeTile.CALORIES -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Add food to ${currentMeal.name}", "Jump straight to search", Icons.Default.Add, ByteTomato) {
                    onNavigateToSearch(currentMeal.id, currentMeal.name, selectedDate)
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Adjust daily goals", "Calories & macro targets", Icons.Default.Tune, MacroProtein) {
                    showGoalAdjustDialog = true
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Ask ${com.bytelog.app.Brand.ASSISTANT} what fits", "Suggestions for remaining macros", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroCarbs) {
                    com.bytelog.app.quick.ChatDraft.pending.value = "What should I eat to hit my remaining calories and protein today?"
                    onNavigateToChat()
                }
            )
            com.bytelog.app.data.repository.HomeTile.WEIGHT -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Log weight now", "Record today's scale reading", Icons.Default.Add, ByteTomato) {
                    showWeightDialog = true
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Open weight reports", "Trends & adaptive TDEE", Icons.Default.Star, MacroProtein) {
                    onOpenReports()
                }
            )
            com.bytelog.app.data.repository.HomeTile.WEEKLY_REVIEW -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Ask ${com.bytelog.app.Brand.ASSISTANT} to review my week", "Get a coaching recap", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroProtein) {
                    com.bytelog.app.quick.ChatDraft.pending.value = "Review my last 7 days of calories, protein, and weight."
                    onNavigateToChat()
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Dismiss for this week", "Hide until next Sunday", Icons.Default.Delete, ByteCreamMuted) {
                    weeklyReview?.let { viewModel.dismissWeeklyReview(it) }
                }
            )
            com.bytelog.app.data.repository.HomeTile.FASTING -> {
                val activeFast = fastingRepository?.activeFast?.value
                val fastPrefs = fastingRepository?.preferences?.value
                buildList {
                    if (fastingRepository != null) {
                        if (activeFast == null) {
                            add(com.bytelog.app.ui.dashboard.TileHoldAction("Start fast now", "Begins your default fasting protocol", Icons.Default.Add, ByteTomato) {
                                val proto = com.bytelog.app.data.fasting.FastingProtocol.fromCode(fastPrefs?.defaultProtocol ?: "16:8")
                                val now = java.time.Instant.now()
                                val target = now.plusSeconds(((fastPrefs?.targetFastingHours ?: 16f) * 3600f).toLong())
                                scope.launch {
                                    fastingRepository.startFast(now.toString(), target.toString(), proto.code)
                                    snackbarHostState.showSnackbar("Started ${proto.code} fast")
                                }
                            })
                        } else {
                            add(com.bytelog.app.ui.dashboard.TileHoldAction("End fast now", "Finish current fast", Icons.Default.Check, MacroProtein) {
                                scope.launch {
                                    fastingRepository.endFast(activeFast.id, java.time.Instant.now().toString(), activeFast.startTime, activeFast.targetEndTime, activeFast.fastingType)
                                    snackbarHostState.showSnackbar("Fast completed")
                                }
                            })
                        }
                    }
                    add(com.bytelog.app.ui.dashboard.TileHoldAction("Open Fasting", "Timer, history & presets", Icons.Default.History, MacroCarbs) { onOpenFasting() })
                }
            }
            com.bytelog.app.data.repository.HomeTile.CAFFEINE -> buildList {
                if (caffeineRepository != null) {
                    val latest = caffeineRepository.latestItem.value
                    val drinkName = latest?.name ?: "Drip Coffee"
                    val drinkMg = latest?.mg ?: 95f
                    add(com.bytelog.app.ui.dashboard.TileHoldAction("Quick-log $drinkName", "${drinkMg.roundToInt()} mg caffeine", Icons.Default.Add, ByteTomato) {
                        val nowHHmm = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                        scope.launch {
                            caffeineRepository.logCaffeine(drinkName, drinkMg, nowHHmm, selectedDate, currentMeal.id)
                            snackbarHostState.showSnackbar("Logged $drinkName (${drinkMg.roundToInt()} mg)")
                        }
                    })
                }
                add(com.bytelog.app.ui.dashboard.TileHoldAction("Open Caffeine", "Decay curve & bedtime target", Icons.Default.Star, MacroCarbs) { onOpenCaffeine() })
            }
            com.bytelog.app.data.repository.HomeTile.REPORTS -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Reports", "Nutrition, exercise & body charts", Icons.Default.Star, ByteTomato) { onOpenReports() },
                com.bytelog.app.ui.dashboard.TileHoldAction("Ask ${com.bytelog.app.Brand.ASSISTANT} for insights", "Summarize recent trends", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroProtein) {
                    com.bytelog.app.quick.ChatDraft.pending.value = "Summarize my nutrition and weight trends over the last 2 weeks."
                    onNavigateToChat()
                }
            )
            com.bytelog.app.data.repository.HomeTile.PROGRESS_PHOTOS -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Progress Photos", "Take or compare photos", Icons.Default.Add, ByteTomato) { onOpenProgressPhotos() }
            )
            com.bytelog.app.data.repository.HomeTile.HEALTH_CONNECT -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Sync Health Connect now", "Pull & push nutrition, water & weight", Icons.Default.Sync, MacroProtein) {
                    val app = ctx.applicationContext as? com.bytelog.app.ByteLogApplication
                    scope.launch {
                        app?.healthConnectExtendedSync?.syncRecent(days = 7)
                        snackbarHostState.showSnackbar("Health Connect synced")
                    }
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Health Connect", "Permissions & metric toggles", Icons.Default.Settings, ByteCreamMuted) { onOpenHealthConnect() }
            )
            com.bytelog.app.data.repository.HomeTile.LEFTOVERS -> buildList {
                activeBatches.firstOrNull()?.let { firstBatch ->
                    add(com.bytelog.app.ui.dashboard.TileHoldAction("Open ${firstBatch.batch.name}", "Log a portion from the fridge", Icons.Default.RestaurantMenu, ByteTomato) {
                        overlays.openBatch = firstBatch
                    })
                }
                add(com.bytelog.app.ui.dashboard.TileHoldAction("Create recipe / batch", "Build a new meal prep batch", Icons.Default.Add, MacroProtein) {
                    showRecipeBuilderSheet = true
                })
            }
            com.bytelog.app.data.repository.HomeTile.FAMILY -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Friends & Family", "Manage Cor925 friends & sharing", Icons.Default.Groups, ByteTomato) { onOpenFamily() },
                com.bytelog.app.ui.dashboard.TileHoldAction("Refresh family diaries", "Fetch latest shared entries", Icons.Default.Sync, MacroProtein) {
                    familyViewModel?.refresh()
                    scope.launch { snackbarHostState.showSnackbar("Refreshing Friends & Family…") }
                }
            )
            com.bytelog.app.data.repository.HomeTile.PLANNED -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Meal Planner", "Edit planned foods for today", Icons.Default.Edit, ByteTomato) { onOpenPlanner() },
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Shopping List", "Groceries for your planned meals", Icons.Default.CheckCircle, MacroProtein) { onOpenShoppingList() }
            )
            com.bytelog.app.data.repository.HomeTile.MEAL_PLAN -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Meal Planner", "View & edit the week ahead", Icons.Default.Edit, ByteTomato) { onOpenPlanner() },
                com.bytelog.app.ui.dashboard.TileHoldAction("Plan week with ${com.bytelog.app.Brand.ASSISTANT}", "Generate a macro-fitted meal plan", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroProtein) {
                    com.bytelog.app.quick.ChatDraft.pending.value = "Build me a 5-day high-protein meal plan matching my goals."
                    onNavigateToChat()
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Shopping List", "See ingredients to buy", Icons.Default.CheckCircle, MacroCarbs) { onOpenShoppingList() }
            )
            com.bytelog.app.data.repository.HomeTile.SHOPPING -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Shopping List", "Add or check off groceries", Icons.Default.CheckCircle, ByteTomato) { onOpenShoppingList() },
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Meal Planner", "Update meals feeding this list", Icons.Default.Edit, MacroProtein) { onOpenPlanner() }
            )
            com.bytelog.app.data.repository.HomeTile.WHAT_FITS -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Ask ${com.bytelog.app.Brand.ASSISTANT} for ideas", "Custom snack or meal for remaining macros", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroProtein) {
                    com.bytelog.app.quick.ChatDraft.pending.value = "Give me 3 quick high-protein ideas that fit my remaining macros today."
                    onNavigateToChat()
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Search foods", "Log to ${currentMeal.name}", Icons.Default.Search, ByteTomato) {
                    onNavigateToSearch(currentMeal.id, currentMeal.name, selectedDate)
                }
            )
            com.bytelog.app.data.repository.HomeTile.QUICK_LOG -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Copy yesterday's ${currentMeal.name}", "One-tap repeat from yesterday", Icons.Default.History, ByteTomato) {
                    viewModel.copyMealFromYesterday(currentMeal.name)
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Open Meal Templates", "Log or manage saved meals", Icons.Default.BookmarkAdd, MacroProtein) {
                    templateTargetMeal = DisplayMealGroup(currentMeal.id, currentMeal.name, 0f, emptyList(), currentMeal.defaultHour)
                    showTemplatesSheet = true
                }
            )
            com.bytelog.app.data.repository.HomeTile.TRENDS -> listOf(
                com.bytelog.app.ui.dashboard.TileHoldAction("Switch to 7 / 30 / 90 days", "Cycle chart window", Icons.Default.History, MacroCarbs) {
                    val next = when (viewModel.selectedChartRangeDays.value) { 7 -> 30; 30 -> 90; else -> 7 }
                    viewModel.setChartRange(next)
                    scope.launch { snackbarHostState.showSnackbar("Trends range: $next days") }
                },
                com.bytelog.app.ui.dashboard.TileHoldAction("Adjust calorie goals", "Review adaptive TDEE & target", Icons.Default.Tune, MacroProtein) {
                    showGoalAdjustDialog = true
                }
            )
            else -> emptyList()
        }
        com.bytelog.app.ui.dashboard.HomeTileHoldSheet(
            tile = tile,
            actions = actions,
            onCustomizeHome = startEditing,
            onDismiss = { heldTile = null }
        )
    }

    // A widget asked to share a meal: open the sheet for it once that meal shows up in the day
    LaunchedEffect(openShareFor, loggedMealGroups) {
        val wanted = openShareFor ?: return@LaunchedEffect
        val group = loggedMealGroups.firstOrNull { it.mealName.equals(wanted, ignoreCase = true) }
        if (group != null) {
            shareTarget = group
            onShareRequestHandled()
        } else {
            kotlinx.coroutines.delay(2500)   // the day may still be loading; if the meal never appears there's nothing to share
            onShareRequestHandled()
            snackbarHostState.showSnackbar("Log $wanted first, then share it with family")
        }
    }

}

/** How long after a meal's usual hour it stays open on the diary before folding away. */
private const val MEAL_OPEN_HOURS = 3

/**
 * Whether a meal's time has gone by: on an earlier day always; today once [MEAL_OPEN_HOURS] have passed since its
 * usual hour (Breakfast at 8 folds at 11); never on a later day or for a meal without a usual hour.
 */
internal fun mealTimePassed(date: String, defaultHour: Int?, now: java.time.LocalTime, today: java.time.LocalDate = java.time.LocalDate.now()): Boolean {
    if (defaultHour == null) return false
    val day = runCatching { java.time.LocalDate.parse(date.take(10)) }.getOrNull() ?: return false
    return when {
        day.isBefore(today) -> true
        day.isAfter(today) -> false
        else -> now.hour >= defaultHour + MEAL_OPEN_HOURS
    }
}
