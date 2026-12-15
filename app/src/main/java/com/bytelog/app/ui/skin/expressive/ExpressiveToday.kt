package com.bytelog.app.ui.skin.expressive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoFood
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.local.model.PlannedEntry
import com.bytelog.app.data.repository.HomeTile
import com.bytelog.app.data.repository.HomeTiles
import com.bytelog.app.data.repository.MealPatterns
import com.bytelog.app.ui.components.MoveCopyMode
import com.bytelog.app.ui.dashboard.longPressToEdit
import com.bytelog.app.ui.diary.BlobShape
import com.bytelog.app.ui.diary.MorphingBlob
import com.bytelog.app.ui.diary.daySwipe
import androidx.compose.ui.graphics.graphicsLayer
import com.bytelog.app.ui.screens.DiaryOverlayState
import com.bytelog.app.ui.screens.DisplayMealGroup
import com.bytelog.app.ui.screens.MoveCopyTarget
import com.bytelog.app.ui.skin.HomeActions
import com.bytelog.app.ui.skin.SkinUndo
import com.bytelog.app.ui.skin.dayLabel
import com.bytelog.app.ui.skin.fmtInt
import com.bytelog.app.ui.skin.mealForLogging
import com.bytelog.app.ui.theme.LocalByteExtraColors
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import com.bytelog.app.ui.viewmodel.RecipesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

/** Foods picked on Today (hold one, then "Select"): the toolbar turns into move, copy, table and delete for them. */
@androidx.compose.runtime.Stable
internal class EntrySelection {
    var ids by mutableStateOf(emptySet<String>())
    val active: Boolean get() = ids.isNotEmpty()
    fun toggle(id: String) { ids = if (id in ids) ids - id else ids + id }
    fun clear() { ids = emptySet() }
}

/** Everything Today draws from and acts through. */
internal class TodayEnv(
    val viewModel: DiaryViewModel,
    val recipesViewModel: RecipesViewModel,
    val actions: HomeActions,
    val undo: SkinUndo,
    val overlays: DiaryOverlayState,
    val selection: EntrySelection,
    val family: FamilyUi?,
    val familyTable: com.bytelog.app.data.family.FamilyTableRepository?,
    /** Someone lets you add to their diary, so a meal can be shared with them. */
    val canShare: Boolean,
    val fastingRepository: com.bytelog.app.data.fasting.FastingRepository?,
    val caffeineRepository: com.bytelog.app.data.caffeine.CaffeineRepository?,
    val updateBanner: (@Composable (Modifier) -> Unit)?,
    val progressPhotos: kotlinx.coroutines.flow.StateFlow<List<com.bytelog.app.data.photos.ProgressPhotoItem>>?,
    val healthSummary: kotlinx.coroutines.flow.Flow<com.bytelog.app.ui.dashboard.HealthSummary>?,
    val snackbar: SnackbarHostState,
    val scope: CoroutineScope,
    val onHoldTile: (HomeTile) -> Unit,
    val onArrange: () -> Unit,
    val onCopyPlan: (List<PlannedEntry>) -> Unit,
)

internal fun mealGroup(id: String, name: String, foods: List<FoodEntry>, defaultHour: Int?) =
    DisplayMealGroup(id, name, foods.sumOf { it.calories.toDouble() }.toFloat(), foods, defaultHour)

internal fun someFoods(entries: List<FoodEntry>, mode: MoveCopyMode) = MoveCopyTarget(
    mode = mode, title = if (entries.size == 1) entries[0].foodName else "${entries.size} foods",
    subtitle = "${entries.sumOf { it.calories.toDouble() }.roundToInt()} kcal",
    defaultMealName = entries.first().mealName, entries = entries, isEntireMeal = false, sourceMealName = entries.first().mealName
)

/** One item of a meal's or a food's menu. */
internal class MenuAction(val label: String, val icon: ImageVector, val destructive: Boolean = false, val onClick: () -> Unit)

/** Whether a tile has anything to show today; one with nothing stays out of the way (as on the Classic diary). */
private fun HomeTile.hasContent(env: TodayEnv, review: Boolean, batches: Boolean, planned: Boolean, fits: Boolean): Boolean = when (this) {
    HomeTile.WEEKLY_REVIEW -> review
    HomeTile.FASTING -> env.fastingRepository != null
    HomeTile.CAFFEINE -> env.caffeineRepository != null
    HomeTile.LEFTOVERS -> batches
    HomeTile.FAMILY -> env.family != null
    HomeTile.PLANNED -> planned
    HomeTile.WHAT_FITS -> fits
    else -> true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodayTab(env: TodayEnv, list: LazyListState, kitchenShelf: KitchenShelfUi) {
    val viewModel = env.viewModel
    val actions = env.actions
    val overlays = env.overlays
    val cs = MaterialTheme.colorScheme
    val x = LocalByteExtraColors.current
    val haptic = LocalHapticFeedback.current
    val app = LocalContext.current.applicationContext as com.bytelog.app.ByteLogApplication
    val summary by viewModel.dailySummary.collectAsState()
    val entries by viewModel.entriesForDate.collectAsState()
    val date by viewModel.selectedDate.collectAsState()
    val mealTypes by viewModel.mealTypes.collectAsState()
    val water by viewModel.waterTotalOz.collectAsState()
    val waterTarget by viewModel.targetWaterOz.collectAsState()
    val cup by viewModel.defaultContainerOz.collectAsState()
    val fits by viewModel.whatFits.collectAsState()
    val planned by viewModel.plannedEntries.collectAsState()
    val homeTiles by viewModel.homeTiles.collectAsState()
    val weeklyReview by viewModel.weeklyReview.collectAsState()
    val weightUnit by viewModel.weightUnit.collectAsState()
    val weekPlan by viewModel.weekPlan.collectAsState()
    val weekShopping by viewModel.weekShopping.collectAsState()
    val mealShortcuts by viewModel.mealShortcuts.collectAsState()
    val chartPoints by viewModel.weightVsCaloriesChartData.collectAsState()
    val adaptiveCalc by viewModel.adaptiveTdeeCalculation.collectAsState()
    val chartDays by viewModel.selectedChartRangeDays.collectAsState()
    val lastMealAt by viewModel.lastMealAt.collectAsState()
    val activeBatches by env.recipesViewModel.activeBatches.collectAsState()
    val discipline by app.settingsRepository.disciplineConfig.collectAsState(initial = com.bytelog.app.data.discipline.DisciplineConfig())

    // The last seven days: the weekly calorie bank, and whether the kitchen has closed for today
    val today = remember { LocalDate.now() }
    val weekEntries by remember(today) { app.foodRepository.getEntriesInRange(today.minusDays(6).toString(), today.toString()) }
        .collectAsState(initial = emptyList())
    val bank = remember(discipline.weeklyCalorieBankEnabled, weekEntries, summary.targetCalories, today) {
        if (!discipline.weeklyCalorieBankEnabled) null
        else com.bytelog.app.data.discipline.WeeklyCalorieBank.compute(
            dailyTotals = weekEntries.groupBy { it.entryDate }.mapValues { (_, l) -> l.sumOf { it.calories.toDouble() }.toFloat() },
            dailyGoal = summary.targetCalories,
            today = today
        )
    }
    val eatenToday = if (date == today.toString()) summary.totalCalories
    else weekEntries.filter { it.entryDate == today.toString() }.sumOf { it.calories.toDouble() }.toFloat()
    val kitchenClosed = discipline.isKitchenClosed(eatenTodayCalories = eatenToday)

    // Time since the last meal, once it's over an hour, on today only
    val clock by produceState(System.currentTimeMillis()) { while (true) { kotlinx.coroutines.delay(30_000); value = System.currentTimeMillis() } }
    val isToday = date == LocalDate.now().toString()
    val fastText = lastMealAt?.let { clock - it }?.takeIf { isToday && it >= com.bytelog.app.data.repository.Fasting.SHOW_AFTER_MS }
        ?.let { "Fasting " + com.bytelog.app.data.repository.Fasting.format(it) }

    val quickMeal = RecipesViewModel.mealForNow(mealTypes)
    val logMeal = mealForLogging(null, mealTypes)
    val byMeal = remember(entries, mealTypes) {
        val known = mealTypes.associateBy { it.id }
        val groups = entries.groupBy { e -> mealTypes.firstOrNull { it.id == e.mealTypeId || it.name.equals(e.mealName, true) }?.id ?: e.mealName }
        mealTypes.map { it to groups[it.id].orEmpty() } + groups.filterKeys { it !in known }.map { (k, v) -> MealType(k, v.first().mealName, 99) to v }
    }
    // The Timeline view: the day's food in the order it was eaten, instead of by meal (kept, and shared with Classic)
    val timelineView by app.settingsRepository.diaryTimeline.collectAsState(initial = false)
    fun mealTypeOf(e: FoodEntry) = mealTypes.firstOrNull { it.id == e.mealTypeId || it.name.equals(e.mealName, true) }
    fun mealLabel(e: FoodEntry) = (mealTypeOf(e)?.name ?: e.mealName).trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    val timelineDay = remember(entries, mealTypes) {
        com.bytelog.app.ui.diary.FoodTimeline.build(entries) { e -> mealTypeOf(e)?.let { mealTypes.indexOf(it) } ?: 999 }
    }
    val use24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val shown = homeTiles.visible.map { it.tile }.filter {
        it.hasContent(env, weeklyReview != null, activeBatches.isNotEmpty(), planned.isNotEmpty(), fits.isNotEmpty())
    }
    LaunchedEffect(env.fastingRepository, HomeTile.FASTING in shown) { if (HomeTile.FASTING in shown) env.fastingRepository?.refresh() }
    LaunchedEffect(env.caffeineRepository, date, HomeTile.CAFFEINE in shown) { if (HomeTile.CAFFEINE in shown) runCatching { env.caffeineRepository?.refresh(date) } }
    // With leftovers on their own tile, the shelf at the top keeps to the Family Table (as on the Classic diary)
    val kitchen = if (HomeTile.LEFTOVERS in shown) KitchenShelfUi(
        kitchenShelf.shelf, kitchenShelf.items.filter { it is com.bytelog.app.ui.kitchen.ShelfItem.Dish },
        kitchenShelf.date, kitchenShelf.meal, kitchenShelf.actions
    ) else kitchenShelf

    fun say(msg: String) = env.scope.launch { env.snackbar.currentSnackbarData?.dismiss(); env.snackbar.showSnackbar(msg) }
    val table = env.familyTable

    // ----- Each tile, drawn the Expressive way -----
    val tileBody: @Composable (HomeTile) -> Unit = { tile ->
        when (tile) {
            HomeTile.CALORIES -> Column {
                CalorieHero(summary.totalCalories, summary.targetCalories, Modifier.clip(RoundedCornerShape(40.dp)).clickable(onClick = actions.reports))
                bank?.let { b -> BankStrip(b) }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MacroCard(Modifier.weight(1f), "Protein", summary.totalProtein, summary.targetProtein, x.protein)
                    MacroCard(Modifier.weight(1f), "Carbs", summary.totalCarbs, summary.targetCarbs, x.carbs)
                    MacroCard(Modifier.weight(1f), "Fat", summary.totalFat, summary.targetFat, x.fat)
                }
            }
            HomeTile.WATER -> WaterCard(
                water, waterTarget, cup.takeIf { it > 0f } ?: 8f,
                onAdd = { viewModel.logDefaultDrink() }, onUndo = { viewModel.undoLastDrink() }, onMore = { overlays.showHydrationSheet = true },
                top = 0.dp
            )
            HomeTile.WEIGHT -> WeightCard(viewModel, onWeight = { overlays.showWeightDialog = true })
            HomeTile.WEEKLY_REVIEW -> weeklyReview?.let { review ->
                com.bytelog.app.ui.diary.WeeklyReviewCard(review, weightUnit, onDismiss = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.dismissWeeklyReview(review)
                })
            }
            HomeTile.FASTING -> env.fastingRepository?.let { repo ->
                val activeFast by repo.activeFast.collectAsState()
                val prefs by repo.preferences.collectAsState()
                com.bytelog.app.ui.fasting.FastingCard(
                    activeFast = activeFast,
                    defaultProtocolCode = prefs.defaultProtocol,
                    onStartFast = {
                        val protocol = com.bytelog.app.data.fasting.FastingProtocol.fromCode(prefs.defaultProtocol)
                        val now = java.time.Instant.now()
                        val target = now.plusSeconds((prefs.targetFastingHours * 3600f).toLong())
                        env.scope.launch { repo.startFast(startTimeIso = now.toString(), targetEndTimeIso = target.toString(), fastingType = protocol.code) }
                    },
                    onEndFast = {
                        activeFast?.let { fast ->
                            env.scope.launch {
                                repo.endFast(id = fast.id, endTimeIso = java.time.Instant.now().toString(), startTimeIso = fast.startTime, targetEndTimeIso = fast.targetEndTime, fastingType = fast.fastingType)
                            }
                        }
                    },
                    onOpenDetails = actions.fasting
                )
            }
            HomeTile.CAFFEINE -> env.caffeineRepository?.let { repo ->
                val status by repo.status.collectAsState()
                val latest by repo.latestItem.collectAsState()
                com.bytelog.app.ui.caffeine.CaffeineCard(
                    status = status,
                    latestItem = latest,
                    onQuickLogItem = { name, mg ->
                        val now = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                        env.scope.launch {
                            val logged = runCatching { repo.logCaffeine(name, mg, now, date, quickMeal?.id.orEmpty()).getOrThrow() }
                            env.snackbar.showSnackbar(if (logged.isSuccess) "Logged $name (${mg.roundToInt()} mg caffeine)" else "Couldn't log $name")
                        }
                    },
                    onOpenDetail = actions.caffeine
                )
            }
            HomeTile.LEFTOVERS -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(cs.surfaceContainerHigh).padding(vertical = 14.dp)) {
                com.bytelog.app.ui.recipes.FridgeStrip(
                    batches = activeBatches,
                    targetMealName = quickMeal?.name ?: "your diary",
                    onQuickLog = { status -> quickMeal?.let { env.recipesViewModel.logFromBatch(status, date, it, portions = 1f) } },
                    onOpen = { overlays.openBatch = it }
                )
            }
            HomeTile.FAMILY -> env.family?.let { FamilyCard(it) }
            HomeTile.PLANNED -> com.bytelog.app.ui.diary.PlannedCard(
                planned = planned,
                loggedCalories = summary.totalCalories,
                calorieGoal = summary.targetCalories,
                ahead = com.bytelog.app.data.repository.PlanRepository.isFuture(date),
                onEat = { items -> haptic.performHapticFeedback(HapticFeedbackType.LongPress); viewModel.eatPlanned(items) },
                onRemove = { p ->
                    viewModel.removePlanned(listOf(p))
                    env.scope.launch {
                        env.snackbar.currentSnackbarData?.dismiss()
                        if (env.snackbar.showSnackbar("Removed ${p.foodName} from the plan", actionLabel = "Undo") == SnackbarResult.ActionPerformed) viewModel.restorePlanned(listOf(p))
                    }
                },
                onCopyToDays = { env.onCopyPlan(planned) },
                onShoppingList = actions.shopping,
                onOpenPlanner = actions.planner
            )
            HomeTile.MEAL_PLAN -> com.bytelog.app.ui.diary.MealPlanHomeCard(days = weekPlan, calorieGoal = summary.targetCalories, onOpen = actions.planner)
            HomeTile.SHOPPING -> com.bytelog.app.ui.diary.ShoppingHomeCard(
                list = weekShopping.first, checked = weekShopping.second, onOpen = actions.shopping, onScanReceipt = actions.receipt, onBestValue = actions.bestValue
            )
            HomeTile.WHAT_FITS -> Column {
                Text("Fits what's left", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(fits.take(5).withIndex().toList(), key = { "fit" + it.index }) { (_, f) ->
                        Column(
                            Modifier.width(180.dp).clip(RoundedCornerShape(20.dp)).background(cs.tertiaryContainer)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.logFit(f, logMeal.first, logMeal.second) { env.undo.announceLogged(it) }
                                }.padding(14.dp)
                        ) {
                            Text(f.label, style = MaterialTheme.typography.titleSmall, color = cs.onTertiaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            Text("${fmtInt(f.calories)} kcal · ${fmtInt(f.protein)}g protein", style = MaterialTheme.typography.labelMedium, color = cs.onTertiaryContainer.copy(alpha = 0.8f))
                        }
                    }
                }
            }
            HomeTile.QUICK_LOG -> QuickLogCard(
                mealTypes = mealTypes, entries = entries, shortcuts = mealShortcuts,
                onShortcut = { source, meal, name ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.logShortcut(source, meal.id, name) { env.undo.announceLogged(it) }
                },
                onTemplates = { overlays.templateTargetMeal = null; overlays.showTemplatesSheet = true },
                onMeal = { meal, name -> actions.search(meal.id, name, date, "") }
            )
            HomeTile.TRENDS -> com.bytelog.app.ui.components.WeightVsCaloriesCard(
                chartPoints = chartPoints,
                calculation = adaptiveCalc,
                selectedDaysRange = chartDays,
                weightUnit = weightUnit,
                onSelectDaysRange = { viewModel.setChartRange(it) },
                onOpenGoalAdjuster = { overlays.showGoalAdjustDialog = true }
            )
            HomeTile.REPORTS -> LinkCard(Icons.Default.BarChart, "Reports", "Nutrition, exercise and body charts", BlobShape.SUNNY12, actions.reports)
            HomeTile.PROGRESS_PHOTOS -> {
                val photos by (env.progressPhotos ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList()) }).collectAsState()
                val latest = photos.maxByOrNull { it.date }
                LinkCard(
                    Icons.Default.CameraAlt, "Progress photos",
                    if (latest == null) "Take your first to compare later" else "${photos.size} photo${if (photos.size == 1) "" else "s"} · latest ${dayLabel(latest.date)}",
                    BlobShape.FLOWER8, actions.progressPhotos
                )
            }
            HomeTile.HEALTH_CONNECT -> {
                val health by (env.healthSummary ?: remember { kotlinx.coroutines.flow.flowOf(null) }).collectAsState(initial = null)
                val h = health
                val line = when {
                    h == null || !h.on -> "Sync steps, sleep and nutrition"
                    h.error != null -> "Couldn't sync: ${h.error}"
                    h.hasToday -> listOfNotNull(
                        h.steps?.takeIf { it > 0 }?.let { "%,d steps".format(it) },
                        h.sleepMinutes?.takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}m sleep" },
                        h.activeKcal?.takeIf { it > 0 }?.let { "${it.roundToInt()} active kcal" }
                    ).joinToString(" · ")
                    else -> "Syncing nutrition, water and weight"
                }
                LinkCard(Icons.Default.Favorite, "Health Connect", line, BlobShape.CLOVER4, actions.healthConnect)
            }
            HomeTile.MEALS -> {}
        }
    }

    // ----- Meals: menus for a meal and for a food -----
    fun mealMenu(meal: MealType, foods: List<FoodEntry>): List<MenuAction> {
        val group = mealGroup(meal.id, meal.name, foods, meal.defaultHour)
        fun whole(mode: MoveCopyMode) = MoveCopyTarget(
            mode = mode, title = "Meal: ${meal.name}", subtitle = "${foods.size} items • ${group.calories.roundToInt()} kcal",
            defaultMealName = meal.name, entries = foods, isEntireMeal = true, sourceMealName = meal.name
        )
        return buildList {
            add(MenuAction("Copy yesterday's ${meal.name}", Icons.Default.History) { viewModel.copyMealFromYesterday(meal.name) })
            add(MenuAction("Templates", Icons.Default.RestaurantMenu) { overlays.templateTargetMeal = group; overlays.showTemplatesSheet = true })
            if (foods.isNotEmpty()) {
                add(MenuAction("Select foods", Icons.Default.SelectAll) { env.selection.ids = foods.map { it.id }.toSet() })
                add(MenuAction("Copy meal to…", Icons.Default.ContentCopy) { overlays.activeMoveCopy = whole(MoveCopyMode.COPY) })
                add(MenuAction("Move meal to…", Icons.AutoMirrored.Filled.DriveFileMove) { overlays.activeMoveCopy = whole(MoveCopyMode.MOVE) })
                add(MenuAction("Save as template", Icons.Default.BookmarkAdd) { overlays.savingTemplateMealName = meal.name })
                if (table != null) add(MenuAction("Put on the Family Table", Icons.Default.Restaurant) { env.undo.putOnTable(table, foods) })
                if (env.canShare) add(MenuAction("Share with family", Icons.Default.Groups) { overlays.shareTarget = group })
                add(MenuAction("Clear meal", Icons.Default.Delete, destructive = true) { overlays.mealToClear = group })
            }
        }
    }
    fun foodMenu(e: FoodEntry): List<MenuAction> = buildList {
        add(MenuAction("Select", Icons.Default.CheckCircle) { env.selection.toggle(e.id) })
        add(MenuAction("Add a serving", Icons.Default.Add) { viewModel.quickIncrementServing(e) })
        add(MenuAction("Duplicate", Icons.Default.ContentCopy) { viewModel.duplicateEntryToNow(e); say("Duplicated ${e.foodName}") })
        add(MenuAction("Move to…", Icons.AutoMirrored.Filled.DriveFileMove) { overlays.activeMoveCopy = someFoods(listOf(e), MoveCopyMode.MOVE) })
        add(MenuAction("Copy to…", Icons.Default.ContentCopy) { overlays.activeMoveCopy = someFoods(listOf(e), MoveCopyMode.COPY) })
        e.foodId?.takeIf { it.isNotBlank() }?.let { fid -> add(MenuAction("Edit food", Icons.Default.Edit) { actions.editFood(fid) }) }
        if (table != null) add(MenuAction("Put on the Family Table", Icons.Default.Restaurant) { env.undo.putOnTable(table, listOf(e)) })
        add(MenuAction("Remove", Icons.Default.Delete, destructive = true) { env.undo.removeWithUndo(listOf(e)) })
    }
    val meals = MealSectionActions(
        add = { meal -> actions.search(meal.id, meal.name, date, "") },
        scan = { meal -> actions.barcode(meal.id, meal.name, date) },
        open = { overlays.editingEntry = it },
        remove = { env.undo.removeWithUndo(listOf(it)) },
        mealMenu = ::mealMenu,
        foodMenu = ::foodMenu,
        selection = env.selection
    )

    // Swipe sideways for the day before or after (as on the Classic diary); the list follows the finger
    val daySwipe = remember { com.bytelog.app.ui.diary.DaySwipeState() }
    val dayDate = remember(date) { runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now() } }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize()
            .daySwipe(daySwipe, enabled = !env.selection.active) { dir -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); viewModel.changeDay(dir.toLong()) }
            .graphicsLayer { translationX = daySwipe.offset.value },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 200.dp)
    ) {
        item("head") {
            Column(Modifier.liftAway(list, "head").statusBarsPadding().padding(top = 20.dp, bottom = 16.dp)) {
                Text(dayLabel(date), style = MaterialTheme.typography.displayMedium, color = cs.onSurface)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        runCatching { LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d")) }.getOrDefault(date),
                        style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f)
                    )
                    ButtonGroup(
                        listOf(
                            GroupItem(icon = Icons.Default.ChevronLeft, label = "Previous day") { viewModel.changeDay(-1) },
                            GroupItem(text = "Today", selected = dayLabel(date) == "Today") { viewModel.setDate(LocalDate.now().toString()) },
                            GroupItem(icon = Icons.Default.ChevronRight, label = "Next day") { viewModel.changeDay(1) }
                        )
                    )
                }
                fastText?.let { t -> StatusChip(Icons.Default.Timer, t, cs.tertiaryContainer, cs.onTertiaryContainer, Modifier.padding(top = 12.dp), onClick = actions.fasting) }
            }
        }
        env.updateBanner?.let { banner -> item("update") { banner(Modifier.padding(bottom = 12.dp)) } }
        if (kitchenClosed) item("closed") {
            KitchenClosedCard(discipline.closedReason(eatenTodayCalories = eatenToday)) {
                env.scope.launch {
                    app.settingsRepository.updateDisciplineConfig { it.copy(kitchenClosedManualDate = null, kitchenReopenedDate = LocalDate.now().toString()) }
                    com.bytelog.app.wear.WearSync.pushToday(app)
                }
            }
        }
        if (kitchen.items.isNotEmpty()) item("kitchen") {
            Column(Modifier.liftAway(list, "kitchen").padding(bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("From the kitchen", style = MaterialTheme.typography.titleMedium, color = cs.onSurface, modifier = Modifier.weight(1f))
                    Text("Tap to log 1 to ${kitchen.meal.second}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                kitchen.Row()
            }
        }
        var first = true
        shown.forEach { tile ->
            if (tile == HomeTile.MEALS) {
                if (entries.isNotEmpty()) mealsViewSwitch(timelineView, com.bytelog.app.ui.screens.timelineWindowText(timelineDay, use24h)) { on ->
                    env.scope.launch { app.settingsRepository.saveDiaryTimeline(on) }
                }
                if (timelineView && entries.isNotEmpty()) timelineSection(timelineDay, { mealLabel(it) }, use24h, meals)
                else byMeal.forEach { (meal, foods) -> mealSection(meal, foods, meals) }
                first = false
            } else {
                val top = if (first) 0.dp else 16.dp
                first = false
                item(tile.key) {
                    Box(
                        Modifier.liftAway(list, tile.key).padding(top = top)
                            .longPressToEdit(tile != HomeTile.WATER) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); env.onHoldTile(tile) }
                    ) { tileBody(tile) }
                }
            }
        }
        item("arrange") {
            Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                StatusChip(Icons.Default.Tune, "Arrange Today", cs.surfaceContainerHigh, cs.onSurface, onClick = env.onArrange)
            }
        }
    }
    com.bytelog.app.ui.diary.DaySwipeHint(daySwipe, dayLabel(dayDate.minusDays(1).toString()), dayLabel(dayDate.plusDays(1).toString()))
    }
}

/** The weekly calorie bank under the hero: banked (or over) this week, and what today can take with it. */
@Composable
private fun BankStrip(bank: com.bytelog.app.data.discipline.WeeklyCalorieBank) {
    val cs = MaterialTheme.colorScheme
    val bg = if (bank.isAhead) cs.secondaryContainer else cs.errorContainer
    val fg = if (bank.isAhead) cs.onSecondaryContainer else cs.onErrorContainer
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(20.dp)).background(bg).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(bank.summaryLine(), style = MaterialTheme.typography.labelLarge, color = fg, modifier = Modifier.weight(1f))
        Text("Today ${fmtInt(bank.effectiveTodayBudget)} kcal", style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

/** A small pill: an icon and a line, on its own tonal colour. */
@Composable
private fun StatusChip(icon: ImageVector, text: String, bg: Color, fg: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier.clip(CircleShape).background(bg).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

/** Kitchen closed for the night: why, and a pill to reopen it for today. */
@Composable
private fun KitchenClosedCard(reason: String?, onReopen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(28.dp)).background(cs.secondaryContainer).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            MorphingBlob(BlobShape.COOKIE9, cs.secondary, Modifier.fillMaxSize())
            Icon(Icons.Default.NoFood, null, tint = cs.onSecondary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Kitchen closed", style = MaterialTheme.typography.titleMedium, color = cs.onSecondaryContainer)
            Text((reason?.let { "$it · " } ?: "") + "Reopens at midnight", style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer.copy(alpha = 0.8f))
        }
        Spacer(Modifier.width(8.dp))
        PillButton("Reopen", cs.secondary, cs.onSecondary, onReopen)
    }
}

/** A tile that goes somewhere: a morphing badge, a title and a line about what's there. */
@Composable
private fun LinkCard(icon: ImageVector, title: String, line: String, shape: BlobShape, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainerHigh).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            MorphingBlob(shape, cs.secondaryContainer, Modifier.fillMaxSize())
            Icon(icon, null, tint = cs.onSecondaryContainer, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.ChevronRight, null, tint = cs.onSurfaceVariant)
    }
}

/**
 * Log a whole meal: yesterday's or your usual for each meal not logged yet, then templates and a chip per meal to
 * search into it.
 */
@Composable
private fun QuickLogCard(
    mealTypes: List<MealType>,
    entries: List<FoodEntry>,
    shortcuts: Map<String, com.bytelog.app.data.repository.MealShortcuts>,
    onShortcut: (source: List<FoodEntry>, meal: MealType, name: String) -> Unit,
    onTemplates: () -> Unit,
    onMeal: (MealType, String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val meals = remember(mealTypes) { (mealTypes.ifEmpty { MealType.DEFAULT_MEAL_TYPES }).distinctBy { it.name.trim().lowercase() } }
    val logged = remember(entries) { entries.map { MealPatterns.mealKey(it.mealName) }.toSet() }
    fun clean(n: String) = n.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(cs.surfaceContainerHigh).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(if (entries.isEmpty()) "Start logging" else "Log another meal", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
        meals.forEach { mt ->
            val key = MealPatterns.mealKey(mt.name)
            val sc = shortcuts[key]
            if (sc != null && key !in logged) {
                val name = clean(mt.name)
                com.bytelog.app.ui.screens.MealShortcutRow(mealName = name, shortcuts = sc, onLog = { source -> onShortcut(source, mt, name) })
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item("templates") { StatusChip(Icons.Default.RestaurantMenu, "Templates", cs.tertiaryContainer, cs.onTertiaryContainer, onClick = onTemplates) }
            items(meals, key = { it.id }) { mt ->
                val name = clean(mt.name)
                StatusChip(Icons.Default.Add, name, cs.secondaryContainer, cs.onSecondaryContainer, onClick = { onMeal(mt, name) })
            }
        }
    }
}

/** What the meal lists do: add, open, swipe away, and the menus a hold brings up. */
internal class MealSectionActions(
    val add: (MealType) -> Unit,
    /** Hold the add button: straight to the barcode scanner. */
    val scan: (MealType) -> Unit,
    val open: (FoodEntry) -> Unit,
    val remove: (FoodEntry) -> Unit,
    val mealMenu: (MealType, List<FoodEntry>) -> List<MenuAction>,
    val foodMenu: (FoodEntry) -> List<MenuAction>,
    val selection: EntrySelection,
)

@Composable
private fun ActionMenu(expanded: Boolean, items: List<MenuAction>, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, shape = RoundedCornerShape(20.dp), containerColor = cs.surfaceContainerHigh) {
        items.forEach { a ->
            val tint = if (a.destructive) cs.error else cs.onSurface
            DropdownMenuItem(
                text = { Text(a.label, color = tint) },
                leadingIcon = { Icon(a.icon, null, tint = if (a.destructive) cs.error else cs.onSurfaceVariant) },
                onClick = { onDismiss(); a.onClick() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun LazyListScope.mealSection(meal: MealType, foods: List<FoodEntry>, act: MealSectionActions) {
    item("meal-" + meal.id) {
        val cs = MaterialTheme.colorScheme
        val haptic = LocalHapticFeedback.current
        val kcal = foods.sumOf { it.calories.toDouble() }.toFloat()
        val bottom = if (foods.isEmpty()) 28.dp else 6.dp
        var menu by remember { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().padding(top = 20.dp).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = bottom, bottomEnd = bottom))
                .background(cs.surfaceContainerHigh)
                .combinedClickable(onClick = { menu = true }, onLongClickLabel = "${meal.name} options", onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true })
                .padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(meal.name, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                Text(if (foods.isEmpty()) "Nothing yet" else "${fmtInt(kcal)} kcal · ${foods.size} ${if (foods.size == 1) "food" else "foods"}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "${meal.name} options", tint = cs.onSurfaceVariant) }
                ActionMenu(menu, act.mealMenu(meal, foods)) { menu = false }
            }
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.primaryContainer)
                    .combinedClickable(
                        onClick = { act.add(meal) },
                        onLongClickLabel = "Scan a barcode into ${meal.name}",
                        onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); act.scan(meal) }
                    )
                    .semantics { contentDescription = "Add to ${meal.name}" },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Add, null, tint = cs.onPrimaryContainer) }
        }
    }
    foods.forEachIndexed { i, e ->
        item("e-" + e.id) {
            val last = i == foods.lastIndex
            val shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = if (last) 28.dp else 6.dp, bottomEnd = if (last) 28.dp else 6.dp)
            Box(Modifier.padding(top = 3.dp).animateItem()) { FoodRow(e, shape, act) }
        }
    }
}

/**
 * One logged food: tap to open it, swipe to remove, hold for its menu (or to pick it while selecting). [lead] starts
 * the second line (the timeline puts the meal's name there).
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FoodRow(e: FoodEntry, shape: androidx.compose.ui.graphics.Shape, act: MealSectionActions, lead: String? = null) {
    val cs = MaterialTheme.colorScheme
    val selecting = act.selection.active
    val picked = e.id in act.selection.ids
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { if (it != SwipeToDismissBoxValue.Settled) { act.remove(e); true } else false })
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = !selecting,
        enableDismissFromEndToStart = !selecting,
        backgroundContent = {
            Box(Modifier.fillMaxSize().clip(shape).background(cs.errorContainer).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) {
                Icon(Icons.Default.Delete, "Remove", tint = cs.onErrorContainer)
            }
        }
    ) {
        var menu by remember { mutableStateOf(false) }
        val haptic = LocalHapticFeedback.current
        Row(
            Modifier.fillMaxWidth().clip(shape).background(if (picked) cs.secondaryContainer else cs.surfaceContainer)
                .combinedClickable(
                    onClick = { if (selecting) act.selection.toggle(e.id) else act.open(e) },
                    onLongClickLabel = "Food options",
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (selecting) act.selection.toggle(e.id) else menu = true
                    }
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionMenu(menu, if (menu) act.foodMenu(e) else emptyList()) { menu = false }
            if (selecting) {
                Icon(
                    if (picked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    if (picked) "Selected" else "Not selected",
                    tint = if (picked) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.padding(end = 14.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(e.foodName, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (lead?.let { "$it · " } ?: "") +
                        "${com.bytelog.app.ui.logging.formatQuantity(e.quantity)} ${e.unit} · P ${fmtInt(e.protein)} · C ${fmtInt(e.carbs)} · F ${fmtInt(e.fat)}",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text(fmtInt(e.calories), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        }
    }
}

/** "By meal | Timeline" over the day's food, with when eating started and ended on the timeline. */
private fun LazyListScope.mealsViewSwitch(timeline: Boolean, window: String?, onChange: (Boolean) -> Unit) {
    item("meals-view") {
        val cs = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (timeline) window.orEmpty() else "",
                style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f)
            )
            ButtonGroup(
                listOf(
                    GroupItem(text = "By meal", selected = !timeline) { if (timeline) onChange(false) },
                    GroupItem(text = "Timeline", selected = timeline) { if (!timeline) onChange(true) }
                )
            )
        }
    }
}

/**
 * The day's food in the order it was eaten (see [com.bytelog.app.ui.diary.FoodTimeline]): each moment's time beside a
 * rail, the gaps between moments, and the foods with no time at the end. The foods act as in the meal lists.
 */
private fun LazyListScope.timelineSection(
    day: com.bytelog.app.ui.diary.FoodTimeline.Day,
    mealLabel: (FoodEntry) -> String,
    use24h: Boolean,
    act: MealSectionActions
) {
    val timeColumn = 72.dp
    val rail = 24.dp
    val dotY = 26.dp
    val lastTimed = day.moments.lastIndex
    day.moments.forEachIndexed { i, moment ->
        val gap = moment.sinceLast?.takeIf { it >= com.bytelog.app.ui.diary.FoodTimeline.NOTED_GAP }
        if (gap != null) item("tl-gap-" + moment.time) {
            val line = MaterialTheme.colorScheme.outlineVariant
            Row(
                Modifier.fillMaxWidth().height(32.dp).drawBehind {
                    val x = (timeColumn + rail / 2).toPx()
                    drawLine(
                        line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
                    )
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.width(timeColumn + rail + 8.dp))
                Text(
                    "${com.bytelog.app.ui.diary.FoodTimeline.gapText(gap)} later",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item("tl-" + moment.time) {
            val cs = MaterialTheme.colorScheme
            val line = cs.outlineVariant
            val dot = cs.primary
            val ring = cs.surface
            val time = com.bytelog.app.ui.components.EatenAtText.time(moment.time, use24h)
            Row(
                Modifier.fillMaxWidth().padding(top = if (i == 0) 16.dp else 0.dp).animateItem()
                    .drawBehind {
                        val x = (timeColumn + rail / 2).toPx()
                        val y = dotY.toPx()
                        val top = if (i == 0) y else 0f
                        val bottom = if (i == lastTimed) y else size.height
                        if (bottom > top) drawLine(line, Offset(x, top), Offset(x, bottom), strokeWidth = 3.dp.toPx())
                        drawCircle(ring, radius = 9.dp.toPx(), center = Offset(x, y))
                        drawCircle(dot, radius = 6.dp.toPx(), center = Offset(x, y))
                    }
                    .padding(bottom = if (i == lastTimed) 0.dp else 12.dp)
            ) {
                Column(Modifier.width(timeColumn).padding(top = dotY - 11.dp), horizontalAlignment = Alignment.End) {
                    Text(time, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1)
                    if (moment.entries.size > 1) {
                        Text("${fmtInt(moment.calories)} kcal", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
                    }
                }
                Spacer(Modifier.width(rail))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    moment.entries.forEachIndexed { j, e ->
                        val shape = RoundedCornerShape(
                            topStart = if (j == 0) 24.dp else 6.dp, topEnd = if (j == 0) 24.dp else 6.dp,
                            bottomStart = if (j == moment.entries.lastIndex) 24.dp else 6.dp, bottomEnd = if (j == moment.entries.lastIndex) 24.dp else 6.dp
                        )
                        androidx.compose.runtime.key(e.id) { FoodRow(e, shape, act, lead = mealLabel(e)) }
                    }
                }
            }
        }
    }
    // Foods with no time eaten (copied meals, templates, older entries): not guessed into place
    if (day.untimed.isNotEmpty()) {
        item("tl-untimed") {
            val cs = MaterialTheme.colorScheme
            Column(Modifier.fillMaxWidth().padding(top = 24.dp, start = 4.dp, bottom = 8.dp)) {
                Text("No time set", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text("Tap a food to say when you ate it", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
        day.untimed.forEachIndexed { i, e ->
            item("tl-e-" + e.id) {
                val last = i == day.untimed.lastIndex
                val shape = RoundedCornerShape(
                    topStart = if (i == 0) 28.dp else 6.dp, topEnd = if (i == 0) 28.dp else 6.dp,
                    bottomStart = if (last) 28.dp else 6.dp, bottomEnd = if (last) 28.dp else 6.dp
                )
                Box(Modifier.padding(top = 3.dp).animateItem()) { FoodRow(e, shape, act, lead = mealLabel(e)) }
            }
        }
    }
}

/** The floating toolbar while foods are picked: how many, then move, copy, Family Table and delete. */
@Composable
internal fun SelectionToolbar(count: Int, onMove: () -> Unit, onCopy: () -> Unit, onTable: (() -> Unit)?, onDelete: () -> Unit, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(bottom = 12.dp, start = 12.dp, end = 12.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.shadow(6.dp, CircleShape).clip(CircleShape).background(cs.primaryContainer).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ToolbarButton(Icons.Default.Close, "Done selecting", onClose)
            Text("$count", style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer, modifier = Modifier.padding(horizontal = 8.dp).semantics { contentDescription = "$count selected" })
            ToolbarButton(Icons.AutoMirrored.Filled.DriveFileMove, "Move selected", onMove)
            ToolbarButton(Icons.Default.ContentCopy, "Copy selected", onCopy)
            if (onTable != null) ToolbarButton(Icons.Default.Restaurant, "Put selected on the Family Table", onTable)
            ToolbarButton(Icons.Default.Delete, "Delete selected", onDelete)
        }
    }
}

/**
 * Arrange Today: what shows, in what order. Move a card up or down, hide it, or bring a hidden one back. Meals stay
 * (they can move, not hide).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArrangeTodaySheet(tiles: HomeTiles, onChange: (HomeTiles) -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = cs.surfaceContainerLow) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            item("title") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Arrange Today", style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                        Text("Show, hide and reorder the cards", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                    if (!tiles.isDefault) TextButton(onClick = { onChange(HomeTiles.DEFAULT) }) { Text("Reset") }
                    PillButton("Done", cs.primary, cs.onPrimary, onDismiss)
                }
            }
            val visible = tiles.visible
            visible.forEachIndexed { i, placed ->
                val t = placed.tile
                item("v-" + t.key) {
                    val first = i == 0; val last = i == visible.lastIndex
                    val shape = RoundedCornerShape(
                        topStart = if (first) 24.dp else 6.dp, topEnd = if (first) 24.dp else 6.dp,
                        bottomStart = if (last) 24.dp else 6.dp, bottomEnd = if (last) 24.dp else 6.dp
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 3.dp).animateItem().clip(shape).background(cs.surfaceContainerHigh).padding(start = 18.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                            Text(t.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onChange(tiles.moveVisible(i, i - 1)) }, enabled = !first) { Icon(Icons.Default.KeyboardArrowUp, "Move ${t.title} up") }
                        IconButton(onClick = { onChange(tiles.moveVisible(i, i + 1)) }, enabled = !last) { Icon(Icons.Default.KeyboardArrowDown, "Move ${t.title} down") }
                        IconButton(onClick = { onChange(tiles.remove(t)) }, enabled = t.removable) { Icon(Icons.Default.VisibilityOff, "Hide ${t.title}") }
                    }
                }
            }
            val hidden = tiles.hiddenTiles
            if (hidden.isNotEmpty()) {
                item("hidden-title") {
                    Text("Hidden", style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp))
                }
                hidden.forEach { placed ->
                    val t = placed.tile
                    item("h-" + t.key) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 3.dp).animateItem().clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainer)
                                .clickable { onChange(tiles.add(t)) }.padding(start = 18.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(t.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
                                Text(t.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onChange(tiles.add(t)) }) { Icon(Icons.Default.Visibility, "Show ${t.title}", tint = cs.primary) }
                        }
                    }
                }
            }
        }
    }
}
