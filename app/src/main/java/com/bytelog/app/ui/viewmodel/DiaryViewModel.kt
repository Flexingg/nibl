package com.bytelog.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bytelog.app.data.local.model.DailySummary
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.local.model.WaterLogEntry
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.local.model.TemplateIngredient
import com.bytelog.app.data.local.model.WeightEntry
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.LoggedBatch
import com.bytelog.app.data.repository.MealPatterns
import com.bytelog.app.data.repository.MealShortcuts
import com.bytelog.app.data.repository.FitOption
import com.bytelog.app.data.repository.Fasting
import com.bytelog.app.data.repository.Remaining
import com.bytelog.app.data.repository.WeeklyReview
import com.bytelog.app.data.repository.WhatFits
import com.bytelog.app.data.repository.asDayWeights
import com.bytelog.app.data.repository.MealTemplateRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import com.bytelog.app.data.analytics.AdaptiveTdeeCalculation
import com.bytelog.app.data.analytics.AdaptiveTdeeEngine
import com.bytelog.app.data.analytics.DayChartPoint
import com.bytelog.app.ui.components.RecentMealItem
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private data class GoalSettingsData(
    val autoAdjust: Boolean,
    val goalMode: String,
    val goalOffset: Float,
    val fallbackCalories: Float,
    val weightUnit: String
)

@OptIn(ExperimentalCoroutinesApi::class)
class DiaryViewModel(
    private val foodRepository: FoodRepository,
    private val waterRepository: WaterRepository,
    private val settingsRepository: SettingsRepository,
    private val weightRepository: WeightRepository,
    private val mealTemplateRepository: MealTemplateRepository,
    private val plans: com.bytelog.app.data.repository.PlanRepository? = null,
    private val prices: com.bytelog.app.data.repository.PriceRepository? = null
) : ViewModel() {

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    private val _selectedDate = MutableStateFlow(LocalDate.now().format(dateFormatter))
    val selectedDate: StateFlow<String> = _selectedDate.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncMessage = MutableSharedFlow<String>()
    val syncMessage: SharedFlow<String> = _syncMessage.asSharedFlow()

    /** Food, water and weight are sent and brought back through one engine, all three at once. */
    private val sync = com.bytelog.app.data.sync.SyncEngine(foodRepository, waterRepository, weightRepository)

    /** Syncs in flight; the spinner shows while any is running (days can be flicked through faster than they sync). */
    private var syncsRunning = 0

    private val _selectedChartRangeDays = MutableStateFlow(30)
    val selectedChartRangeDays: StateFlow<Int> = _selectedChartRangeDays.asStateFlow()

    val autoAdjustCalories: StateFlow<Boolean> = settingsRepository.autoAdjustCalories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val calorieGoalMode: StateFlow<String> = settingsRepository.calorieGoalMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "cut")

    val calorieGoalOffset: StateFlow<Float> = settingsRepository.calorieGoalOffset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -500f)

    val mealTypes: StateFlow<List<MealType>> = foodRepository.getAllMealTypes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MealType.DEFAULT_MEAL_TYPES)

    val entriesForDate: StateFlow<List<FoodEntry>> = _selectedDate
        .flatMapLatest { date -> foodRepository.getEntriesForDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * The food the calculations around the selected day need, not the whole history: the adaptive TDEE looks back
     * [TDEE_WINDOW_DAYS] days and the weight vs calories chart up to its range. Reading only this window keeps the
     * home screen quick however long the diary gets.
     */
    val allEntries: StateFlow<List<FoodEntry>> = combine(_selectedDate, _selectedChartRangeDays) { date, range ->
        val end = runCatching { LocalDate.parse(date, dateFormatter) }.getOrElse { LocalDate.now() }
        end.minusDays(maxOf(range, TDEE_WINDOW_DAYS).toLong()).format(dateFormatter) to end.format(dateFormatter)
    }.distinctUntilChanged()
        .flatMapLatest { (start, end) -> foodRepository.getEntriesInRange(start, end) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The last few weeks up to today, for the recent meals list (which is about now, whatever day is open). */
    private val recentEntries: StateFlow<List<FoodEntry>> = kotlinx.coroutines.flow.flow {
        val today = LocalDate.now()
        emitAll(foodRepository.getEntriesInRange(today.minusDays(RECENT_MEALS_DAYS.toLong()).format(dateFormatter), today.format(dateFormatter)))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allWeights: StateFlow<List<WeightEntry>> = weightRepository.getAllWeights()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val weightUnit: StateFlow<String> = weightRepository.weightUnit
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "lbs")

    private val goalSettingsFlow = combine(
        settingsRepository.autoAdjustCalories,
        settingsRepository.calorieGoalMode,
        settingsRepository.calorieGoalOffset,
        settingsRepository.targetCalories,
        weightUnit
    ) { autoAdjust, mode, offset, fallbackCal, unit ->
        GoalSettingsData(autoAdjust, mode, offset, fallbackCal, unit)
    }

    // Run history scans off Main so initial Room emissions can’t block dashboard input.
    val adaptiveTdeeCalculation: StateFlow<AdaptiveTdeeCalculation> = combine(
        allEntries,
        allWeights,
        _selectedDate,
        goalSettingsFlow
    ) { entries, weights, date, settings ->
        AdaptiveTdeeEngine.calculate(
            allEntries = entries,
            allWeights = weights,
            targetDateStr = date,
            goalOffset = settings.goalOffset,
            goalMode = settings.goalMode,
            weightUnit = settings.weightUnit,
            fallbackTdee = settings.fallbackCalories
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            AdaptiveTdeeEngine.calculate(emptyList(), emptyList(), LocalDate.now().format(dateFormatter))
        )

    val dailySummary: StateFlow<DailySummary> = combine(
        entriesForDate,
        adaptiveTdeeCalculation,
        goalSettingsFlow,
        combine(settingsRepository.targetProtein, settingsRepository.targetCarbs, settingsRepository.targetFat) { p, c, f -> Triple(p, c, f) }
    ) { entries, adaptiveCalc, settings, macroTargets ->
        val (targetP, targetC, targetF) = macroTargets
        val totalCal = entries.sumOf { it.calories.toDouble() }.toFloat()
        val totalP = entries.sumOf { it.protein.toDouble() }.toFloat()
        val totalC = entries.sumOf { it.carbs.toDouble() }.toFloat()
        val totalF = entries.sumOf { it.fat.toDouble() }.toFloat()

        val targetCal = if (settings.autoAdjust) adaptiveCalc.recommendedCalories else settings.fallbackCalories
        val autoMacros = if (settings.autoAdjust) {
            val isLbs = settings.weightUnit.equals("lbs", ignoreCase = true)
            val currentKg = if (adaptiveCalc.weightTrend != null) {
                if (isLbs) adaptiveCalc.weightTrend * 0.45359237f else adaptiveCalc.weightTrend
            } else 75f
            AdaptiveTdeeEngine.computeMacros(targetCal, currentKg)
        } else null

        DailySummary(
            date = _selectedDate.value,
            totalCalories = totalCal,
            targetCalories = targetCal,
            totalProtein = totalP,
            targetProtein = autoMacros?.protein ?: targetP,
            totalCarbs = totalC,
            targetCarbs = autoMacros?.carbs ?: targetC,
            totalFat = totalF,
            targetFat = autoMacros?.fat ?: targetF
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DailySummary(date = _selectedDate.value))

    val weightVsCaloriesChartData: StateFlow<List<DayChartPoint>> = combine(
        allEntries,
        allWeights,
        _selectedChartRangeDays,
        dailySummary,
        weightUnit
    ) { entries, weights, rangeDays, summary, unit ->
        AdaptiveTdeeEngine.buildChartPoints(
            allEntries = entries,
            allWeights = weights,
            rangeDays = rangeDays,
            targetDateStr = summary.date,
            targetCalories = summary.targetCalories,
            weightUnit = unit
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentMealsHistory: StateFlow<List<RecentMealItem>> = combine(
        recentEntries,
        _selectedDate,
        mealTypes
    ) { entries, _, mTypes ->
        val groups = entries
            .filter { it.entryDate.isNotBlank() }
            .groupBy { Pair(it.entryDate, it.mealName.trim().lowercase()) }

        val todayStr = LocalDate.now().format(dateFormatter)
        val yesterdayStr = LocalDate.now().minusDays(1).format(dateFormatter)

        groups.map { (key, groupEntries) ->
            val (date, lowerMeal) = key
            val matchedType = mTypes.find { it.name.trim().equals(lowerMeal, ignoreCase = true) }
            val displayName = matchedType?.name?.trim()?.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                ?: groupEntries.first().mealName.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            val mealId = matchedType?.id ?: groupEntries.first().mealTypeId

            val displayDate = when (date) {
                todayStr -> "Today"
                yesterdayStr -> "Yesterday"
                else -> try {
                    LocalDate.parse(date, dateFormatter).format(DateTimeFormatter.ofPattern("MMM d"))
                } catch (_: Exception) {
                    date
                }
            }

            val cal = groupEntries.sumOf { it.calories.toDouble() }.toFloat()
            val p = groupEntries.sumOf { it.protein.toDouble() }.toFloat()
            val c = groupEntries.sumOf { it.carbs.toDouble() }.toFloat()
            val f = groupEntries.sumOf { it.fat.toDouble() }.toFloat()

            val foodSummary = groupEntries.map { it.foodName }.distinct().take(3).joinToString(", ") +
                if (groupEntries.map { it.foodName }.distinct().size > 3) " +${groupEntries.size - 3} more" else ""

            RecentMealItem(
                date = date,
                displayDate = displayDate,
                mealName = displayName,
                mealTypeId = mealId,
                calories = cal,
                protein = p,
                carbs = c,
                fat = f,
                foodSummary = foodSummary,
                entries = groupEntries
            )
        }.sortedWith(compareByDescending<RecentMealItem> { it.date }.thenBy { it.mealName })
        .take(15)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val waterTotalOz: StateFlow<Float> = _selectedDate
        .flatMapLatest { date -> waterRepository.getTotalWaterOzForDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0f)

    /** The week of water up to the day shown, oldest first: date and ounces. */
    val waterWeek: StateFlow<List<Pair<String, Float>>> = _selectedDate
        .flatMapLatest { date ->
            val end = runCatching { java.time.LocalDate.parse(date.substringBefore('T')) }.getOrElse { java.time.LocalDate.now() }
            val days = (6 downTo 0).map { end.minusDays(it.toLong()).toString() }
            waterRepository.dailyTotalsOz(days.first(), days.last()).map { totals -> days.map { it to (totals[it] ?: 0f) } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val waterLogsForDate: StateFlow<List<WaterLogEntry>> = _selectedDate
        .flatMapLatest { date -> waterRepository.getLogsForDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())


    val targetWaterOz: StateFlow<Float> = waterRepository.targetWaterOz
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 64f)

    val defaultContainerOz: StateFlow<Float> = waterRepository.defaultContainerOz
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 8f)

    val defaultContainerName: StateFlow<String> = waterRepository.defaultContainerName
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Glass")

    val currentWeight: StateFlow<WeightEntry?> = _selectedDate
        .flatMapLatest { date -> weightRepository.getWeightForDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val previousWeight: StateFlow<WeightEntry?> = _selectedDate
        .flatMapLatest { date -> weightRepository.getLatestWeightOnOrBefore(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val mealTemplates: StateFlow<List<MealTemplate>> = mealTemplateRepository.templates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableFoods: StateFlow<List<FoodItem>> = foodRepository.getRecentFoods(30)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        syncSelectedDate()
        viewModelScope.launch {
            weightRepository.repairKgStoredAsLbs()
        }
    }

    // ----- One-tap logging: shortcuts for empty meals, undo, amounts changed in place -----

    /** For each meal (by [MealPatterns.mealKey]): yesterday's foods and the usual, for the day being shown. */
    val mealShortcuts: StateFlow<Map<String, MealShortcuts>> = combine(
        _selectedDate.flatMapLatest { d ->
            val day = runCatching { LocalDate.parse(d) }.getOrElse { LocalDate.now() }
            foodRepository.mealHistory(day).map { day to it }
        },
        mealTypes
    ) { (day, history), types ->
        (if (types.isNotEmpty()) types else MealType.DEFAULT_MEAL_TYPES)
            .associate { MealPatterns.mealKey(it.name) to MealShortcuts.of(history, it.name, day) }
            .filterValues { !it.isEmpty }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val logHistory = foodRepository.dailyNutrition().map { com.bytelog.app.data.analytics.LogHistory(it) }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val streak = combine(logHistory, selectedDate, dailySummary) { history, date, summary ->
        history?.streak(LocalDate.parse(date), summary.targetCalories.toDouble())
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // ----- Insights: what fits, the weekly review, the fast -----

    private fun todayIso() = LocalDate.now().format(dateFormatter)

    /** The day shown with the diary history before it (and the day itself). */
    private val historyWithDay = _selectedDate.flatMapLatest { d ->
        val day = runCatching { LocalDate.parse(d) }.getOrElse { LocalDate.now() }
        foodRepository.mealHistory(day, includeDay = true).map { day to it }
    }

    /** Foods you eat that fit what's left of today's goals (only for today). */
    val whatFits: StateFlow<List<FitOption>> = combine(historyWithDay, dailySummary) { (day, history), s ->
        if (day.toString() != todayIso()) return@combine emptyList()
        val left = Remaining(s.targetCalories - s.totalCalories, s.targetProtein - s.totalProtein, s.targetCarbs - s.totalCarbs, s.targetFat - s.totalFat)
        WhatFits.suggest(left, WhatFits.candidates(history.filter { it.entryDate != day.toString() }))
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun logFit(option: FitOption, mealTypeId: String, mealName: String, onLogged: (LoggedBatch) -> Unit) =
        logShortcut(option.foods, mealTypeId, mealName, onLogged)

    /** The same completed week stays available on Sunday and Monday until dismissed. */
    val weeklyReview: StateFlow<WeeklyReview?> = combine(
        logHistory, dailySummary, allWeights, weightUnit, settingsRepository.weeklyReviewDismissed
    ) { history, s, weights, unit, dismissed ->
        val day = LocalDate.parse(s.date)
        if (day.toString() != todayIso() || !WeeklyReview.isReviewDay(day)) return@combine null
        val review = WeeklyReview.ending(
            history ?: return@combine null, com.bytelog.app.data.analytics.lastWeekEnd(day),
            s.targetCalories, s.targetProtein,
            weights.asDayWeights { com.bytelog.app.ui.components.displayWeight(it, unit) })
        review.takeIf { it.end.toString() != dismissed && it.daysLogged > 0 }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Food planned for the day shown, not yet eaten. */
    val plannedEntries: StateFlow<List<com.bytelog.app.data.local.model.PlannedEntry>> = selectedDate
        .flatMapLatest { d -> plans?.forDate(d) ?: kotlinx.coroutines.flow.flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Food planned over the next seven days, for the home screen's meal plan and shopping list cards. */
    private val weekPlanned: kotlinx.coroutines.flow.Flow<List<com.bytelog.app.data.local.model.PlannedEntry>> =
        plans?.let { p -> kotlinx.coroutines.flow.flow { emit(LocalDate.now()) }.flatMapLatest { t -> p.between(t.toString(), t.plusDays(6).toString()) } }
            ?: kotlinx.coroutines.flow.flowOf(emptyList())

    /** Each of the next seven days: its date, planned calories and how many foods. */
    val weekPlan: StateFlow<List<com.bytelog.app.ui.diary.PlanDaySummary>> = weekPlanned.map { list ->
        val byDate = list.groupBy { it.entryDate }
        val t = LocalDate.now()
        (0..6).map { i ->
            val d = t.plusDays(i.toLong())
            val items = byDate[d.toString()].orEmpty()
            com.bytelog.app.ui.diary.PlanDaySummary(d, items.sumOf { it.calories.toDouble() }.toFloat(), items.size)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The shopping list for the next seven days, and which items are ticked. */
    val weekShopping: StateFlow<Pair<com.bytelog.app.data.repository.ShoppingListResult, Set<String>>> = kotlinx.coroutines.flow.combine(
        weekPlanned.mapLatest { list -> list to runCatching { foodRepository.foodsByIds(list.mapNotNull { it.foodId }.distinct()) }.getOrDefault(emptyList()).associateBy { it.id } },
        prices?.prices ?: kotlinx.coroutines.flow.flowOf(emptyList()),
        prices?.checks ?: kotlinx.coroutines.flow.flowOf(emptyList())
    ) { (list, foods), pr, ch ->
        val byKey = pr.associateBy { it.key }
        val (ticked, removed) = com.bytelog.app.data.repository.PriceRepository.split(ch)
        val built = com.bytelog.app.data.repository.ShoppingList.build(list, priceOf = { byKey[it] }, foodOf = { foods[it] })
        com.bytelog.app.data.repository.ShoppingListResult(built.items.filter { it.key !in removed }) to ticked
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.bytelog.app.data.repository.ShoppingListResult(emptyList()) to emptySet())

    /** Ticks planned food off: logged on its day. */
    fun eatPlanned(planned: List<com.bytelog.app.data.local.model.PlannedEntry>) {
        viewModelScope.launch { plans?.eat(planned) }
    }

    /** Copies a day's planned food onto other days. */
    fun copyPlanned(planned: List<com.bytelog.app.data.local.model.PlannedEntry>, dates: Set<String>, done: (Int) -> Unit = {}) {
        val repo = plans ?: return
        viewModelScope.launch { done(repo.copyTo(planned, dates).size) }
    }

    fun removePlanned(planned: List<com.bytelog.app.data.local.model.PlannedEntry>) {
        viewModelScope.launch { plans?.remove(planned) }
    }

    fun restorePlanned(planned: List<com.bytelog.app.data.local.model.PlannedEntry>) {
        viewModelScope.launch { plans?.restore(planned) }
    }

    /** The order of the home screen's + menu and what's in it. */
    val fabMenuLayout: StateFlow<com.bytelog.app.data.repository.FabMenuLayout> = settingsRepository.fabMenuLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.bytelog.app.data.repository.FabMenuLayout.DEFAULT)

    /** The home dashboard's tiles: order, sizes and which are hidden. */
    val homeTiles: StateFlow<com.bytelog.app.data.repository.HomeTiles> = settingsRepository.homeTiles
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.bytelog.app.data.repository.HomeTiles.DEFAULT)

    fun saveHomeTiles(tiles: com.bytelog.app.data.repository.HomeTiles) {
        viewModelScope.launch { settingsRepository.saveHomeTiles(tiles) }
    }

    fun dismissWeeklyReview(review: WeeklyReview) {
        viewModelScope.launch { settingsRepository.dismissWeeklyReview(review.end.toString()) }
    }

    /** When food was last eaten (today or yesterday), for the fasting timer. */
    val lastMealAt: StateFlow<Long?> = kotlinx.coroutines.flow.flow {
        while (true) { emit(LocalDate.now()); kotlinx.coroutines.delay(60_000) }
    }.distinctUntilChanged().flatMapLatest { today ->
        foodRepository.getEntriesInRange(today.minusDays(1).toString(), today.toString()).map { Fasting.lastMealAt(it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Foods logged from search that the diary should offer to undo. */
    val pendingUndo: StateFlow<LoggedBatch?> = foodRepository.pendingUndo.asStateFlow()

    fun consumePendingUndo(batch: LoggedBatch) { foodRepository.pendingUndo.compareAndSet(batch, null) }

    fun undoLogged(entries: List<FoodEntry>) {
        viewModelScope.launch { foodRepository.undoLogged(entries) }
    }

    /** Logs a shortcut's foods to [mealName] on the day shown, at the same amounts. */
    fun logShortcut(source: List<FoodEntry>, mealTypeId: String, mealName: String, onLogged: (LoggedBatch) -> Unit) {
        if (source.isEmpty()) return
        viewModelScope.launch {
            val copies = MealPatterns.copiesFor(source, _selectedDate.value, mealTypeId, mealName)
            foodRepository.commitMultiAdd(copies)
            onLogged(LoggedBatch(copies, mealName))
        }
    }

    /**
     * Foods on this phone matching [query] (ones you've logged first, then saved foods), for inline
     * search. Instant and offline; the full search page adds USDA and Open Food Facts.
     */
    fun searchFoods(query: String): kotlinx.coroutines.flow.Flow<List<FoodItem>> =
        foodRepository.searchOnDevice(query).map { (logged, saved) -> (logged + saved).map { it.food }.distinctBy { it.id } }

    /** Logs one [food] at its usual portion to [mealName] on the day shown. */
    fun logFood(food: FoodItem, mealTypeId: String, mealName: String, onLogged: (LoggedBatch) -> Unit = {}) {
        viewModelScope.launch {
            val p = com.bytelog.app.ui.logging.Portions.defaultFor(food)
            val m = com.bytelog.app.ui.logging.Portions.macros(food, p)
            val entry = FoodEntry(
                id = java.util.UUID.randomUUID().toString(), foodId = food.id, foodName = food.name, brandName = food.brand,
                mealTypeId = mealTypeId, mealName = mealName, quantity = p.quantity, unit = p.unit,
                calories = m.calories, protein = m.protein, carbs = m.carbs, fat = m.fat,
                entryDate = _selectedDate.value, syncStatus = FoodEntry.SYNC_STATUS_PENDING_INSERT
            )
            runCatching { foodRepository.rememberFood(food) }
            foodRepository.commitMultiAdd(listOf(entry))
            onLogged(LoggedBatch(listOf(entry), mealName))
        }
    }

    /** The food behind an entry, for changing its amount; rebuilt from the entry when it isn't in the library. */
    suspend fun foodForEntry(entry: FoodEntry): FoodItem =
        entry.foodId?.let { foodRepository.getLocalFood(it) }?.takeIf { it.servingSize > 0f } ?: foodRepository.foodFromEntry(entry)

    /** A new amount or unit for a logged entry, with nutrition worked out again from its food. */
    fun setEntryPortion(entry: FoodEntry, food: FoodItem, portion: com.bytelog.app.ui.logging.Portion) {
        viewModelScope.launch {
            // The stored entry, since it may have changed since it was shown
            val current = foodRepository.getEntry(entry.id)
                ?: foodRepository.getEntriesForDate(entry.entryDate).first().firstOrNull { it.createdAt == entry.createdAt && it.foodName == entry.foodName }
                ?: return@launch
            if (current.quantity == portion.quantity && current.unit == portion.unit) return@launch
            val m = com.bytelog.app.ui.logging.Portions.macros(food, portion)
            foodRepository.updateEntry(current.copy(quantity = portion.quantity, unit = portion.unit, calories = m.calories, protein = m.protein, carbs = m.carbs, fat = m.fat))
        }
    }

    fun changeDay(offsetDays: Long) {
        val current = LocalDate.parse(_selectedDate.value, dateFormatter)
        val newDate = current.plusDays(offsetDays).format(dateFormatter)
        _selectedDate.value = newDate
        syncSelectedDate()
    }

    fun setDate(date: String) {
        _selectedDate.value = date
        syncSelectedDate()
    }

    fun deleteEntry(entry: FoodEntry) {
        viewModelScope.launch {
            foodRepository.deleteEntry(entry)
        }
    }

    fun updateEntry(entry: FoodEntry) {
        viewModelScope.launch {
            foodRepository.updateEntry(entry)
        }
    }

    fun duplicateEntryToNow(entry: FoodEntry) {
        viewModelScope.launch {
            foodRepository.duplicateEntry(
                source = entry,
                targetDate = _selectedDate.value,
                targetMealTypeId = entry.mealTypeId,
                targetMealName = entry.mealName
            )
        }
    }

    // --- Hydration Actions (Always in oz) ---

    fun quickAddWaterOz(
        amountOz: Float,
        containerId: Int? = null,
        containerName: String? = null
    ) {
        waterRepository.quickAddWaterOz(
            date = _selectedDate.value,
            amountOz = amountOz,
            containerId = containerId,
            containerName = containerName
        )
    }

    fun logDefaultDrink() {
        quickAddWaterOz(
            amountOz = defaultContainerOz.value,
            containerId = null,
            containerName = defaultContainerName.value
        )
    }

    fun setDefaultContainer(oz: Float, name: String) {
        viewModelScope.launch {
            waterRepository.setDefaultContainer(oz, name)
        }
    }

    fun undoLastDrink() {
        waterRepository.undoLastDrink(_selectedDate.value)
    }

    fun deleteWaterLog(entry: WaterLogEntry) {
        waterRepository.deleteWaterLog(entry)
    }

    // --- Bodyweight Actions ---

    fun logWeight(weight: Float, unit: String? = null, bodyFat: Float? = null) {
        weightRepository.logWeight(_selectedDate.value, weight, unit, bodyFat)
    }

    fun saveWeightUnit(unit: String) {
        viewModelScope.launch {
            weightRepository.saveWeightUnit(unit)
        }
    }

    // --- Copy Meals Actions ---

    fun copyMealFromYesterday(mealType: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            val result = foodRepository.copyMealFromYesterday(mealType, _selectedDate.value)
            _isSyncing.value = false
            if (result.isSuccess) {
                _syncMessage.emit("Copied yesterday's $mealType!")
            } else {
                _syncMessage.emit("Failed to copy $mealType: ${result.exceptionOrNull()?.message ?: "Error"}")
            }
        }
    }

    fun copyMeal(sourceDate: String, sourceMeal: String, targetDate: String, targetMeal: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            val result = foodRepository.copyMeal(sourceDate, sourceMeal, targetDate, targetMeal)
            _isSyncing.value = false
            if (result.isSuccess) {
                _syncMessage.emit("Copied $sourceMeal into $targetMeal!")
            } else {
                _syncMessage.emit("Failed to copy meal: ${result.exceptionOrNull()?.message ?: "Error"}")
            }
        }
    }

    fun moveMeal(sourceDate: String, sourceMeal: String, targetDate: String, targetMeal: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            val res = foodRepository.moveMeal(sourceDate, sourceMeal, targetDate, targetMeal)
            _isSyncing.value = false
            if (res.isSuccess) {
                val count = res.getOrNull() ?: 0
                _syncMessage.emit("Moved $sourceMeal ($count foods) to $targetMeal on $targetDate")
            } else {
                _syncMessage.emit("Failed to move $sourceMeal: ${res.exceptionOrNull()?.message ?: "Error"}")
            }
        }
    }

    fun deleteMeal(date: String, mealName: String, onDeleted: ((List<FoodEntry>) -> Unit)? = null) {
        viewModelScope.launch {
            val deleted = foodRepository.deleteMeal(date, mealName)
            if (deleted.isNotEmpty()) {
                _syncMessage.emit("Cleared $mealName (${deleted.size} items)")
                onDeleted?.invoke(deleted)
            }
        }
    }

    fun moveEntries(entries: List<FoodEntry>, targetDate: String, targetMealTypeId: String, targetMealName: String) {
        viewModelScope.launch {
            foodRepository.moveEntries(entries, targetDate, targetMealTypeId, targetMealName)
            _syncMessage.emit("Moved ${entries.size} item(s) to $targetMealName")
        }
    }

    fun copyEntries(entries: List<FoodEntry>, targetDate: String, targetMealTypeId: String, targetMealName: String, scale: Float = 1f) {
        viewModelScope.launch {
            foodRepository.copyEntries(entries, targetDate, targetMealTypeId, targetMealName, scale)
            _syncMessage.emit("Copied ${entries.size} item(s) to $targetMealName")
        }
    }

    fun deleteEntries(entries: List<FoodEntry>, onDeleted: ((List<FoodEntry>) -> Unit)? = null) {
        viewModelScope.launch {
            foodRepository.deleteEntries(entries)
            _syncMessage.emit("Deleted ${entries.size} item(s)")
            onDeleted?.invoke(entries)
        }
    }

    fun restoreEntries(entries: List<FoodEntry>) {
        viewModelScope.launch {
            foodRepository.commitMultiAdd(entries)
            _syncMessage.emit("Restored ${entries.size} item(s)")
        }
    }

    fun copyAllFromYesterday() {
        viewModelScope.launch {
            _isSyncing.value = true
            val result = foodRepository.copyAllFromYesterday(_selectedDate.value)
            _isSyncing.value = false
            if (result.isSuccess) {
                _syncMessage.emit("Copied all yesterday's meals!")
            } else {
                _syncMessage.emit("Failed to copy yesterday: ${result.exceptionOrNull()?.message ?: "Error"}")
            }
        }
    }

    fun copyMultipleMeals(meals: List<RecentMealItem>, targetDate: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            val pairs = meals.map { Pair(it.mealName, it.entries) }
            val res = foodRepository.copyMultipleMeals(pairs, targetDate)
            _isSyncing.value = false
            if (res.isSuccess) {
                val count = res.getOrNull() ?: 0
                _syncMessage.emit("Copied ${meals.size} meal(s) ($count foods) to $targetDate!")
            } else {
                _syncMessage.emit("Failed to copy meals: ${res.exceptionOrNull()?.message ?: "Error"}")
            }
        }
    }

    // --- Meal Template & Recipe Actions ---

    fun saveMealAsTemplate(mealName: String, description: String?) {
        viewModelScope.launch {
            val result = mealTemplateRepository.createTemplateFromDiary(
                date = _selectedDate.value,
                mealType = mealName,
                mealName = "$mealName Template",
                description = description
            )
            if (result.isSuccess) {
                _syncMessage.emit("Saved $mealName as a template!")
            } else {
                _syncMessage.emit("Failed to save template: ${result.exceptionOrNull()?.message ?: "Error"}")
            }
        }
    }

    fun createRecipeTemplate(
        name: String,
        description: String?,
        servingSize: Float,
        servingUnit: String,
        totalServings: Float,
        foods: List<TemplateIngredient>
    ) {
        viewModelScope.launch {
            val result = mealTemplateRepository.createRecipeTemplate(
                name = name,
                description = description,
                servingSize = servingSize,
                servingUnit = servingUnit,
                totalServings = totalServings,
                foods = foods
            )
            if (result.isSuccess) {
                _syncMessage.emit("Recipe '$name' created!")
            } else {
                _syncMessage.emit("Failed to create recipe: ${result.exceptionOrNull()?.message ?: "Error"}")
            }
        }
    }

    fun logTemplateToDiary(template: MealTemplate, mealName: String, mealId: String?) {
        viewModelScope.launch {
            _isSyncing.value = true
            val result = mealTemplateRepository.logTemplateToDiary(
                templateId = template.id,
                mealType = mealName,
                mealTypeId = mealId,
                date = _selectedDate.value
            )
            if (result.isSuccess) {
                foodRepository.syncDateWithServer(_selectedDate.value)
                _syncMessage.emit("Logged ${template.name} to $mealName!")
            } else {
                _syncMessage.emit("Failed to log template: ${result.exceptionOrNull()?.message ?: "Error"}")
            }
            _isSyncing.value = false
        }
    }

    fun deleteTemplate(templateId: String) {
        viewModelScope.launch {
            mealTemplateRepository.deleteTemplate(templateId)
        }
    }

    fun setChartRange(days: Int) {
        _selectedChartRangeDays.value = days
    }

    fun saveGoalSettings(enabled: Boolean, mode: String, offset: Float) {
        viewModelScope.launch {
            settingsRepository.saveAutoAdjustCalories(enabled)
            settingsRepository.saveCalorieGoal(mode, offset)
            _syncMessage.emit("Goal updated: $mode (${if (offset > 0) "+${offset.toInt()}" else offset.toInt()} kcal)")
        }
    }

    fun quickIncrementServing(entry: FoodEntry) {
        viewModelScope.launch {
            val addQty = if (entry.unit.contains("serving", ignoreCase = true)) 1f else entry.quantity
            val newQty = entry.quantity + addQty
            val ratio = if (entry.quantity > 0f) newQty / entry.quantity else 2f
            val updated = entry.copy(
                quantity = newQty,
                calories = entry.calories * ratio,
                protein = entry.protein * ratio,
                carbs = entry.carbs * ratio,
                fat = entry.fat * ratio,
                syncStatus = FoodEntry.SYNC_STATUS_PENDING_UPDATE
            )
            foodRepository.updateEntry(updated)
            _syncMessage.emit("+1 serving (${newQty.toInt()}${entry.unit}) to ${entry.foodName}")
        }
    }

    private inline fun syncing(block: () -> Unit) {
        syncsRunning++; _isSyncing.value = true
        try { block() } finally { syncsRunning--; if (syncsRunning == 0) _isSyncing.value = false }
    }

    /** Settles the day being shown: changes older versions left waiting for a server are kept on the phone. */
    fun syncSelectedDate() {
        val date = _selectedDate.value
        viewModelScope.launch { syncing { sync.syncDay(date) } }
    }

    fun manualSync() {
        val date = _selectedDate.value
        viewModelScope.launch {
            syncing {
                try {
                    val day = sync.syncDay(date)
                    day.food.fold(
                        onSuccess = { count ->
                            val waterInfo = day.waterOz.getOrNull()?.let { ", ${it.roundToInt()} oz water" } ?: ""
                            _syncMessage.emit("Up to date: $count foods$waterInfo")
                        },
                        onFailure = { err -> _syncMessage.emit("Couldn't refresh the diary (${err.message ?: "unknown error"}).") }
                    )
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _syncMessage.emit("Refresh error: ${e.message ?: "Unknown error"}")
                }
            }
        }
    }
}

/** Days of food the adaptive TDEE looks back over (matches [com.bytelog.app.data.analytics.AdaptiveTdeeEngine]). */
private const val TDEE_WINDOW_DAYS = 28

/** How far back the recent meals list looks. */
private const val RECENT_MEALS_DAYS = 45
