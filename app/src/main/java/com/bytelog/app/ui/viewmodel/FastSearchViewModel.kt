package com.bytelog.app.ui.viewmodel

import com.bytelog.app.ui.logging.Portion
import com.bytelog.app.ui.logging.Portions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.repository.FoodRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import java.util.UUID

/** What one family member logged for the same day and meal currently open in search. */
data class FamilyMealEntries(
    val member: com.bytelog.app.data.remote.FamilyMember,
    val entries: List<FoodEntry>,
) {
    val calories: Float get() = entries.sumOf { it.calories.toDouble() }.toFloat()
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class FastSearchViewModel(
    private val foodRepository: FoodRepository,
    /** Your saved meals and recipes, searched alongside foods. */
    private val mealTemplates: kotlinx.coroutines.flow.Flow<List<com.bytelog.app.data.local.model.MealTemplate>> = flowOf(emptyList()),
    /** Where food added to a future day goes: planned, not logged. */
    private val plans: com.bytelog.app.data.repository.PlanRepository? = null,
    private val familyRepository: com.bytelog.app.data.family.FamilyRepository? = null,
    initialFamilyMembers: List<com.bytelog.app.data.remote.FamilyMember> = emptyList(),
    private val account: StateFlow<com.bytelog.app.cloud.Account?>? = null,
    recipient: com.bytelog.app.data.remote.FamilyMember? = null,
    ownerUid: String? = account?.value?.uid,
) : ViewModel() {

    private val _recipient = MutableStateFlow(recipient)
    val targetMember = _recipient.asStateFlow()
    private var targetOwner = ownerUid

    fun switchDiary(member: com.bytelog.app.data.remote.FamilyMember?) {
        if (_sending.value || isPlanning || (member != null && !member.canWriteDiary)) return
        targetOwner = account?.value?.uid
        _recipient.value = member
        _sendError.value = null
        sentDate = null
    }

    /**
     * Days to plan the tray on, all in one go ("the same breakfast Monday to Friday"). Empty: just the day being
     * added to.
     */
    private val _planDays = MutableStateFlow<Set<String>>(emptySet())
    val planDays: StateFlow<Set<String>> = _planDays.asStateFlow()
    fun setPlanDays(days: Set<String>) { _planDays.value = days }
    val canPlan: Boolean get() = plans != null && targetMember.value == null
    var sentDate: String? = null
        private set
    private val _sending = MutableStateFlow(false)
    val sending = _sending.asStateFlow()
    private val _sendError = MutableStateFlow<String?>(null)
    val sendError = _sendError.asStateFlow()
    fun dismissSendError() { _sendError.value = null }

    /** True when the tray plans instead of logging: adding to a day after today, or to days picked to plan. */
    val isPlanning: Boolean get() = canPlan && (_planDays.value.isNotEmpty() || com.bytelog.app.data.repository.PlanRepository.isFuture(targetDate))

    var targetMealTypeId: String = "breakfast"
    var targetMealName: String = "Breakfast"
    var targetDate: String = ""
    private val _targetDate = MutableStateFlow("")

    private val initialViewableMembers = initialFamilyMembers.filter { it.canViewDiary }
    private var viewableMembers: List<com.bytelog.app.data.remote.FamilyMember>? =
        initialViewableMembers.takeIf { it.isNotEmpty() }
    private var lastLoadedAccountUid: String? = account?.value?.uid
    private val familyDayCache = mutableMapOf<String, List<Pair<com.bytelog.app.data.remote.FamilyMember, List<FoodEntry>>>>()

    private val _hasFamilyMembers = MutableStateFlow(viewableMembers?.isNotEmpty() == true)
    val hasFamilyMembers: StateFlow<Boolean> = _hasFamilyMembers.asStateFlow()

    private val _familyMealLoading = MutableStateFlow(false)
    val familyMealLoading: StateFlow<Boolean> = _familyMealLoading.asStateFlow()

    private val _familyMealGroups = MutableStateFlow<List<FamilyMealEntries>>(emptyList())
    val familyMealGroups: StateFlow<List<FamilyMealEntries>> = _familyMealGroups.asStateFlow()

    private val stagedFamilySourceByEntryId = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val _stagedFamilySourceIds = MutableStateFlow<Set<String>>(emptySet())
    val stagedFamilySourceIds: StateFlow<Set<String>> = _stagedFamilySourceIds.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // Multi-Add Staging Tray (Active Basket)
    private val _stagedEntries = MutableStateFlow<List<FoodEntry>>(emptyList())
    val stagedEntries: StateFlow<List<FoodEntry>> = _stagedEntries.asStateFlow()

    /** Server results and the query they answer; kept while the next query loads, filtered to what still matches. */
    private val _remote = MutableStateFlow<Pair<String, List<FoodItem>>>("" to emptyList())

    /**
     * Search results as you type: foods you've logged first (instantly, from the phone), then saved foods, then new
     * ones from USDA and Open Food Facts as they arrive.
     */
    val searchResults: StateFlow<com.bytelog.app.data.repository.FoodSearchResults> = _searchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) flowOf(com.bytelog.app.data.repository.FoodSearchResults())
            else kotlinx.coroutines.flow.combine(foodRepository.searchOnDevice(query), _remote) { (logged, saved), (_, remote) ->
                com.bytelog.app.data.repository.FoodSearch.combine(logged, saved, remote, com.bytelog.app.data.repository.FoodSearch.tokens(query))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.bytelog.app.data.repository.FoodSearchResults())

    /** Saved meals and recipes matching the search (typos allowed), best match first. */
    val mealResults: StateFlow<List<com.bytelog.app.data.local.model.MealTemplate>> =
        kotlinx.coroutines.flow.combine(_searchQuery, mealTemplates) { q, templates ->
            val tokens = com.bytelog.app.data.repository.FoodSearch.tokens(q)
            if (tokens.isEmpty()) emptyList()
            else templates.mapNotNull { t -> com.bytelog.app.data.repository.FoodSearch.match(t.name, null, tokens)?.let { t to it } }
                .sortedWith(compareBy<Pair<com.bytelog.app.data.local.model.MealTemplate, Int>> { it.second }.thenBy { it.first.name.length })
                .take(8)
                .map { it.first }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Foods often eaten with what's in the tray, suggested as soon as something is picked. */
    data class Together(val label: String, val foods: List<FoodItem>)

    val together: StateFlow<Together?> = _stagedEntries
        .map { entries -> entries.distinctBy { com.bytelog.app.data.repository.CoLogging.identity(it) } }
        // Changing an amount doesn't change what goes with it
        .distinctUntilChangedBy { seeds -> seeds.map { com.bytelog.app.data.repository.CoLogging.identity(it) } }
        .mapLatest { seeds ->
            if (seeds.isEmpty()) return@mapLatest null
            // Only a suggestion: a failed lookup shows none rather than closing the screen
            val foods = try {
                // What's already in this meal today isn't suggested again
                val already = if (targetDate.isBlank()) emptyList()
                else foodRepository.getEntriesForDate(targetDate).first().filter { com.bytelog.app.data.repository.MealPatterns.sameMeal(it.mealName, targetMealName) }
                foodRepository.foodsOftenWith(seeds, already)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
            if (foods.isEmpty()) null
            else Together(if (seeds.size == 1) "Often with ${seeds.first().foodName}" else "Often with what you've picked", foods)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedMealName = MutableStateFlow("Breakfast")
    val selectedMealName: StateFlow<String> = _selectedMealName.asStateFlow()

    val availableMealTypes: StateFlow<List<com.bytelog.app.data.local.model.MealType>> = foodRepository.getAllMealTypes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Zero-query context tabs
    val recentFoods: StateFlow<List<FoodItem>> = foodRepository.getRecentlyLoggedFoods(30)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteFoods: StateFlow<List<FoodItem>> = foodRepository.getFavoriteFoods()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // What is usually logged at the meal being logged to; follows the meal picker
    val suggestedFoods: StateFlow<List<FoodItem>> = _selectedMealName
        .flatMapLatest { foodRepository.getMealSuggestions(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Opening the keyboard straight away only helps when there are no suggestions to tap instead. */
    // Online search status (USDA and Open Food Facts)
    private val _isSearchingRemote = MutableStateFlow(false)
    val isSearchingRemote: StateFlow<Boolean> = _isSearchingRemote.asStateFlow()

    init {
        viewModelScope.launch {
            _searchQuery.map { it.trim() }
                .distinctUntilChanged()
                .onEach { q ->
                    // A query seen recently shows its results at once; the request below refreshes them
                    if (q.length < 2) _remote.value = "" to emptyList()
                    else foodRepository.cachedRemoteResults(q)?.let { _remote.value = q to it }
                }
                .debounce(180)
                .collectLatest { q ->
                    if (q.length < 2) { _isSearchingRemote.value = false; return@collectLatest }
                    _isSearchingRemote.value = true
                    try {
                        foodRepository.searchRemote(q).collect { _remote.value = q to it }
                    } finally {
                        _isSearchingRemote.value = false
                    }
                }
        }
        val famRepo = familyRepository
        if (famRepo != null) {
            viewModelScope.launch {
                val uidFlow = account?.map { it?.uid }?.distinctUntilChanged() ?: flowOf("local")
                kotlinx.coroutines.flow.combine(_targetDate, _selectedMealName, uidFlow) { date, meal, uid ->
                    Triple(date.take(10), meal, uid)
                }
                    .distinctUntilChanged()
                    .collectLatest { (date, meal, uid) ->
                        if (uid == null || date.isBlank()) {
                            if (uid == null) {
                                lastLoadedAccountUid = null
                                familyDayCache.clear()
                                viewableMembers = null
                                _hasFamilyMembers.value = false
                            }
                            _familyMealGroups.value = emptyList()
                            _familyMealLoading.value = false
                            return@collectLatest
                        }
                        if (uid != lastLoadedAccountUid) {
                            lastLoadedAccountUid = uid
                            familyDayCache.clear()
                            viewableMembers = null
                        }
                        val members = viewableMembers
                            ?: famRepo.members().getOrNull()?.filter { it.canViewDiary }
                                ?.also { viewableMembers = it }
                                .orEmpty()
                        _hasFamilyMembers.value = members.isNotEmpty()
                        if (members.isEmpty()) {
                            _familyMealGroups.value = emptyList()
                            _familyMealLoading.value = false
                            return@collectLatest
                        }
                        val dayEntries = familyDayCache[date] ?: run {
                            _familyMealLoading.value = true
                            try {
                                coroutineScope {
                                    members.map { m ->
                                        async { m to famRepo.memberEntries(m, date).getOrNull().orEmpty() }
                                    }.map { it.await() }
                                }.also { familyDayCache[date] = it }
                            } finally {
                                _familyMealLoading.value = false
                            }
                        }
                        _familyMealGroups.value = dayEntries.mapNotNull { (member, entries) ->
                            val matching = entries.filter {
                                com.bytelog.app.data.repository.MealPatterns.sameMeal(it.mealName, meal)
                            }
                            if (matching.isEmpty()) null else FamilyMealEntries(member, matching)
                        }
                    }
            }
        }
    }

    /**
     * When the food in the tray was eaten: the day it's logged to, and a time of day if the user picked one. With no
     * time picked, food for today is stamped with the time it's logged (see [FoodRepository.commitMultiAdd]).
     */
    private val _eatenAt = MutableStateFlow(com.bytelog.app.ui.components.EatenAt(java.time.LocalDate.now(), null))
    val eatenAt: StateFlow<com.bytelog.app.ui.components.EatenAt> = _eatenAt.asStateFlow()

    /** Logs to another day and/or time. A day ahead turns the tray into planning, as opening the screen on it would. */
    fun setEatenAt(at: com.bytelog.app.ui.components.EatenAt) {
        targetDate = at.date.toString()
        _targetDate.value = targetDate
        _eatenAt.value = at
    }

    private fun stampedTime(): String? = com.bytelog.app.ui.components.EatenAtText.stored(_eatenAt.value.time)

    fun initContext(mealTypeId: String, mealName: String, date: String) {
        val cleanName = mealName.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        this.targetMealTypeId = mealTypeId
        this.targetMealName = cleanName
        this.targetDate = date
        _targetDate.value = date
        _eatenAt.value = com.bytelog.app.ui.components.EatenAt(runCatching { java.time.LocalDate.parse(date.take(10)) }.getOrDefault(java.time.LocalDate.now()), null)
        this._selectedMealName.value = cleanName
    }

    fun setTargetMeal(mealId: String, mealName: String) {
        val cleanName = mealName.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        this.targetMealTypeId = mealId
        this.targetMealName = cleanName
        this._selectedMealName.value = cleanName
        // The tray logs to the meal shown on its button, including foods added before the meal was picked
        _stagedEntries.value = _stagedEntries.value.map { it.copy(mealTypeId = mealId, mealName = cleanName) }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // ----- A whole meal typed in ("2 eggs and 2 slices of toast"): the saved foods it names, added in one tap -----

    private val typedReader = com.bytelog.app.assistant.QuickLogRouter(candidates = foodRepository::savedFoodsMatching)

    @OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val typedMeal: StateFlow<com.bytelog.app.assistant.QuickLogPlan?> = _searchQuery
        .debounce(200)
        .mapLatest { q ->
            // One word is a plain search; it takes an amount ("2 eggs") or a list to be a meal
            if (q.trim().split(' ').size < 2) null
            else runCatching { typedReader.plan(q, java.time.LocalDate.now(), java.time.LocalTime.now()) }.getOrNull()
                ?.takeIf { it.complete }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Adds every food of [plan] to the tray at the amounts typed, and clears the search. */
    fun stageTyped(plan: com.bytelog.app.assistant.QuickLogPlan) {
        plan.matches.forEach { m ->
            val (q, unit) = m.portion()
            stageFood(m.food, Portion(Portions.tidy(q, unit), unit))
        }
        _searchQuery.value = ""
    }

    // ----- Staging: one tap adds a food at a sensible amount; the amount and unit stay easy to change -----

    /** The food behind each staged entry, so a new amount or unit is recalculated from the food itself. */
    private val stagedFoods = java.util.concurrent.ConcurrentHashMap<String, FoodItem>()

    /** The staged entry whose amount is being adjusted (the one added last, unless another is picked). */
    private val _activeStagedId = MutableStateFlow<String?>(null)
    val activeStagedId: StateFlow<String?> = _activeStagedId.asStateFlow()

    /** Amount last logged of each food shown, so a tap repeats it. */
    private val _lastPortions = MutableStateFlow<Map<String, Portion>>(emptyMap())
    val lastPortions: StateFlow<Map<String, Portion>> = _lastPortions.asStateFlow()

    fun prefetchPortions(foods: List<FoodItem>) {
        val missing = foods.map { it.id }.filter { it !in _lastPortions.value }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            // Only a convenience: a failed lookup (the database going away as the screen closes) is no error
            val found = try { foodRepository.lastPortions(missing) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyMap() }
            if (found.isNotEmpty()) _lastPortions.value = _lastPortions.value + found.mapValues { (_, v) -> Portion(v.first, v.second) }
        }
    }

    /** What a tap logs: the amount last logged of this food when its unit still fits, else one serving. */
    fun portionFor(food: FoodItem): Portion = Portions.repeatOrDefault(food, _lastPortions.value[food.id])

    /** Staged entries backed by a library food (not quick add or voice), which can open the food editor. */
    private val libraryBacked = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    fun editableFoodId(entryId: String): String? = if (entryId in libraryBacked) stagedFoods[entryId]?.id else null

    /**
     * A food was edited (or saved as the user's copy, or deleted) in the food editor. Staged entries of it take the
     * new food and are recalculated at their current amount.
     */
    fun onFoodEdited(oldId: String, newId: String?) {
        viewModelScope.launch {
            val updated = newId?.let { foodRepository.getLocalFood(it) }
            val ids = stagedFoods.filterValues { it.id == oldId }.keys
            if (updated == null) return@launch
            ids.forEach { entryId ->
                stagedFoods[entryId] = updated
                val e = _stagedEntries.value.firstOrNull { it.id == entryId } ?: return@forEach
                _stagedEntries.value = _stagedEntries.value.map {
                    if (it.id == entryId) it.copy(foodId = updated.id, foodName = updated.name, brandName = updated.brand) else it
                }
                updateStagedPortion(entryId, Portion(e.quantity, e.unit))
            }
            _lastPortions.value = _lastPortions.value - oldId
        }
    }

    fun unitOptionsFor(entryId: String): List<String> = stagedFoods[entryId]?.let { Portions.unitOptions(it) } ?: emptyList()
    fun foodFor(entryId: String): FoodItem? = stagedFoods[entryId]

    fun stageFood(food: FoodItem, portion: Portion? = null): FoodEntry {
        // A server result becomes part of your foods once you use it (best effort: the food is in the tray either way)
        viewModelScope.launch {
            try { foodRepository.rememberFood(food) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {}
        }
        val p = portion ?: portionFor(food)
        val m = Portions.macros(food, p)
        val entry = FoodEntry(
            id = UUID.randomUUID().toString(),
            foodId = food.id,
            foodName = food.name,
            brandName = food.brand,
            mealTypeId = targetMealTypeId,
            mealName = targetMealName,
            quantity = p.quantity,
            unit = p.unit,
            calories = m.calories,
            protein = m.protein,
            carbs = m.carbs,
            fat = m.fat,
            entryDate = targetDate,
            syncStatus = FoodEntry.SYNC_STATUS_PENDING_INSERT
        )
        stagedFoods[entry.id] = food
        libraryBacked += entry.id
        _stagedEntries.value = _stagedEntries.value + entry
        _activeStagedId.value = entry.id

        return entry
    }

    fun stageFood(food: FoodItem, quantity: Float, unit: String = food.servingUnit) = stageFood(food, Portion(quantity, unit))

    /**
     * One tap on a result. A food not yet in the tray is added at [portionFor]; tapping a food that is already
     * there adds another portion of it to that entry (in the entry's unit) instead of a duplicate line.
     */
    fun tapFood(food: FoodItem) {
        val existing = _stagedEntries.value.lastOrNull { it.foodId == food.id && stagedFoods[it.id]?.id == food.id }
        if (existing == null) { stageFood(food); return }
        val more = Portions.convert(food, portionFor(food), existing.unit).quantity
        updateStagedPortion(existing.id, Portion(Portions.tidy(existing.quantity + more, existing.unit), existing.unit))
        _activeStagedId.value = existing.id
    }

    /**
     * Puts one serving of a saved meal or recipe in the tray as its foods, each still adjustable (a recipe for
     * six adds a sixth of each ingredient). Returns how many foods were added; rows without nutrition, or that
     * are themselves meals, are left out.
     */
    fun stageTemplate(template: com.bytelog.app.data.local.model.MealTemplate): Int {
        val scale = if (template.totalServings > 0f) 1f / template.totalServings else 1f
        var added = 0
        com.bytelog.app.recipes.TemplateNutrition.parseRows(template.foodsJson).forEach { row ->
            val per = row.per ?: return@forEach
            val foodId = row.foodId ?: return@forEach
            val food = FoodItem(
                id = foodId, name = row.name,
                servingSize = row.servingSize ?: 1f, servingUnit = row.servingUnit ?: row.unit,
                calories = per.calories, protein = per.protein, carbs = per.carbs, fat = per.fat
            )
            stageFood(food, Portion(Portions.tidy(row.quantity * scale, row.unit), row.unit))
            added++
        }
        return added
    }

    /** Entries made elsewhere (quick add, voice): their own amount becomes "1 serving" for later changes. */
    fun stageEntries(entries: List<FoodEntry>) {
        entries.forEach { e ->
            stagedFoods[e.id] = FoodItem(
                id = e.foodId ?: e.id, name = e.foodName, brand = e.brandName,
                servingSize = e.quantity, servingUnit = e.unit,
                calories = e.calories, protein = e.protein, carbs = e.carbs, fat = e.fat
            )
        }
        _stagedEntries.value = _stagedEntries.value + entries
        entries.lastOrNull()?.let { _activeStagedId.value = it.id }
    }

    private fun copyFamilyEntryForTray(source: FoodEntry): FoodEntry {
        val newId = UUID.randomUUID().toString()
        val entry = source.copy(
            id = newId,
            foodId = null,
            mealTypeId = targetMealTypeId,
            mealName = targetMealName,
            entryDate = targetDate.ifBlank { source.entryDate },
            entryTime = null,
            syncStatus = FoodEntry.SYNC_STATUS_PENDING_INSERT,
            createdAt = System.currentTimeMillis(),
        )
        stagedFoods[newId] = FoodItem(
            id = newId,
            name = source.foodName,
            brand = source.brandName,
            servingSize = source.quantity.takeIf { it > 0f } ?: 1f,
            servingUnit = source.unit,
            calories = source.calories,
            protein = source.protein,
            carbs = source.carbs,
            fat = source.fat,
        )
        stagedFamilySourceByEntryId[newId] = source.id
        return entry
    }

    /** Copies one family member's logged entry into the tray for the current meal and day. */
    fun stageFamilyEntry(source: FoodEntry) {
        val entry = copyFamilyEntryForTray(source)
        _stagedEntries.value = _stagedEntries.value + entry
        _stagedFamilySourceIds.value = stagedFamilySourceByEntryId.values.toSet()
        _activeStagedId.value = entry.id
    }

    /** Copies all of [sources] into the tray (skipping ones already staged unless all of them are). */
    fun stageFamilyEntries(sources: List<FoodEntry>) {
        if (sources.isEmpty()) return
        val stagedIds = _stagedFamilySourceIds.value
        val fresh = sources.filter { it.id !in stagedIds }.ifEmpty { sources }
        val entries = fresh.map { copyFamilyEntryForTray(it) }
        _stagedEntries.value = _stagedEntries.value + entries
        _stagedFamilySourceIds.value = stagedFamilySourceByEntryId.values.toSet()
        _activeStagedId.value = null
    }

    fun selectStagedEntry(entryId: String) { _activeStagedId.value = entryId }

    /** "Add": the food stays in the tray and its amount editor closes, so the next food is a tap away. */
    fun closeStagedEditor() { _activeStagedId.value = null }

    fun removeStagedEntry(entry: FoodEntry) {
        stagedFoods.remove(entry.id)
        libraryBacked -= entry.id
        stagedFamilySourceByEntryId.remove(entry.id)
        _stagedFamilySourceIds.value = stagedFamilySourceByEntryId.values.toSet()
        _stagedEntries.value = _stagedEntries.value.filter { it.id != entry.id }
        // Removing the food being edited closes the editor rather than opening another
        if (_activeStagedId.value == entry.id) _activeStagedId.value = null
    }

    /** New amount and/or unit for a staged entry; nutrition is recalculated from its food, converting units. */
    fun updateStagedPortion(entryId: String, portion: Portion) {
        val food = stagedFoods[entryId] ?: return
        val m = Portions.macros(food, portion)
        _stagedEntries.value = _stagedEntries.value.map { current ->
            if (current.id == entryId) current.copy(
                quantity = portion.quantity, unit = portion.unit,
                calories = m.calories, protein = m.protein, carbs = m.carbs, fat = m.fat
            ) else current
        }
    }

    /** Kept for callers that edit by entry: same as [updateStagedPortion]. */
    fun updateStagedEntry(entry: FoodEntry, newQuantity: Float, newUnit: String) = updateStagedPortion(entry.id, Portion(newQuantity, newUnit))

    /**
     * Capture the destination before starting a write. Leave the tray intact on remote failure.
     */
    fun commitStagedTray(onSuccess: () -> Unit) {
        // Always the meal and day this screen is logging to (the ones on the Log button)
        val entriesToCommit = _stagedEntries.value.map {
            it.copy(mealTypeId = targetMealTypeId, mealName = targetMealName, entryDate = targetDate.ifBlank { it.entryDate },
                entryTime = stampedTime() ?: it.entryTime)
        }
        if (entriesToCommit.isEmpty()) return

        val recipient = targetMember.value
        val ownerUid = targetOwner
        if (recipient != null && !_sending.compareAndSet(false, true)) return
        viewModelScope.launch {
            val planner = plans
            val days = _planDays.value
            if (recipient != null) {
                val result = try {
                    familyRepository?.logTray(recipient.userId, entriesToCommit) {
                        ownerUid != null && account?.value?.uid == ownerUid
                    }
                } finally {
                    _sending.value = false
                }
                if (result == null || result.isFailure) {
                    _sendError.value = result?.exceptionOrNull()?.message ?: "Could not send to ${recipient.displayName}"
                    return@launch
                }
                sentDate = entriesToCommit.first().entryDate
            } else if (planner != null && days.isNotEmpty()) planner.planOn(entriesToCommit, days)
            else if (planner != null && isPlanning) planner.plan(entriesToCommit)
            else {
                foodRepository.commitMultiAdd(entriesToCommit)
                // The diary offers to undo this once it is back on screen
                foodRepository.pendingUndo.value = com.bytelog.app.data.repository.LoggedBatch(entriesToCommit, targetMealName)
            }
            _stagedEntries.value = emptyList()
            _planDays.value = emptySet()
            stagedFoods.clear()
            libraryBacked.clear()
            stagedFamilySourceByEntryId.clear()
            _stagedFamilySourceIds.value = emptySet()
            _activeStagedId.value = null
            onSuccess()
        }
    }

    /**
     * Swipe on a result: logged straight away at its usual amount to the meal being logged to, skipping the tray.
     * Returns what was logged, for an undo.
     */
    fun logNow(food: FoodItem, onLogged: (List<FoodEntry>) -> Unit) {
        // Family writes are remote. Stage swipes for review instead of offering a local undo.
        if (targetMember.value != null) {
            stageFood(food)
            return
        }
        val p = portionFor(food)
        val m = Portions.macros(food, p)
        val entry = FoodEntry(
            id = UUID.randomUUID().toString(), foodId = food.id, foodName = food.name, brandName = food.brand,
            mealTypeId = targetMealTypeId, mealName = targetMealName, quantity = p.quantity, unit = p.unit,
            calories = m.calories, protein = m.protein, carbs = m.carbs, fat = m.fat,
            entryDate = targetDate.ifBlank { java.time.LocalDate.now().toString() },
            entryTime = stampedTime(),
            syncStatus = FoodEntry.SYNC_STATUS_PENDING_INSERT
        )
        viewModelScope.launch {
            foodRepository.rememberFood(food)
            val planner = plans
            // A swipe adds to the day being added to; picked plan days are for the tray
            if (planner != null && com.bytelog.app.data.repository.PlanRepository.isFuture(targetDate)) planner.plan(listOf(entry)) else foodRepository.commitMultiAdd(listOf(entry))
            _lastPortions.value = _lastPortions.value + (food.id to p)
            onLogged(listOf(entry))
        }
    }

    fun undoLogged(entries: List<FoodEntry>) {
        viewModelScope.launch {
            val planner = plans
            if (planner != null && entries.all { com.bytelog.app.data.repository.PlanRepository.isFuture(it.entryDate) }) {
                planner.remove(entries.map { com.bytelog.app.data.local.model.PlannedEntry.from(it) })
            } else foodRepository.undoLogged(entries)
        }
    }

    // ----- Photo logging: snap the plate, the AI lists each food, the chosen ones go in the tray -----

    sealed interface PhotoState {
        data object Idle : PhotoState
        data class Estimating(val photo: android.graphics.Bitmap?) : PhotoState
        data class Ready(val photo: android.graphics.Bitmap?, val estimate: com.bytelog.app.data.remote.PhotoMealEstimate) : PhotoState
        data class Failed(val photo: android.graphics.Bitmap?, val message: String) : PhotoState
    }

    private val _photoState = MutableStateFlow<PhotoState>(PhotoState.Idle)
    val photoState: StateFlow<PhotoState> = _photoState.asStateFlow()
    private var photoBase64: String? = null
    private var photoBitmap: android.graphics.Bitmap? = null
    private var photoJob: Job? = null

    /** Sends a photo for an estimate; [note] is anything the photo can't show ("cooked in butter"). */
    fun estimatePhoto(photo: android.graphics.Bitmap, note: String = "") {
        photoBitmap = photo
        photoBase64 = null
        reestimatePhoto(note)
    }

    fun reestimatePhoto(note: String = "") {
        val bmp = photoBitmap ?: return
        photoJob?.cancel()
        _photoState.value = PhotoState.Estimating(bmp)
        photoJob = viewModelScope.launch {
            val b64 = photoBase64 ?: kotlinx.coroutines.withContext(Dispatchers.Default) {
                com.bytelog.app.util.ImageUtils.convertBitmapToBase64(bmp, maxDim = 1280, quality = 85)
            }.also { photoBase64 = it }
            foodRepository.estimateMealPhoto(listOf(b64 to "image/jpeg"), note.trim().ifBlank { null })
                .onSuccess { est ->
                    _photoState.value = if (est.items.isEmpty()) PhotoState.Failed(bmp, "No food found in that photo. Try again closer up, or in better light.")
                    else PhotoState.Ready(bmp, est)
                }
                .onFailure { _photoState.value = PhotoState.Failed(bmp, it.message ?: "Couldn't estimate that photo") }
        }
    }

    fun dismissPhoto() {
        photoJob?.cancel()
        _photoState.value = PhotoState.Idle
        photoBitmap = null
        photoBase64 = null
    }

    /** The picked foods from a photo go in the tray at the estimated weight, ready to adjust and log. */
    fun stagePhotoItems(items: List<com.bytelog.app.data.remote.PhotoMealItem>) {
        if (items.isEmpty()) return
        stageEntries(items.map { photoEntry(it) })
        dismissPhoto()
    }

    private fun photoEntry(item: com.bytelog.app.data.remote.PhotoMealItem): FoodEntry {
        val grams = item.grams.takeIf { it > 0f }
        return FoodEntry(
            id = UUID.randomUUID().toString(),
            foodId = null,
            foodName = item.name.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() },
            brandName = "Photo estimate",
            mealTypeId = targetMealTypeId,
            mealName = targetMealName,
            quantity = grams ?: 1f,
            unit = if (grams != null) "g" else "serving",
            calories = item.calories, protein = item.protein, carbs = item.carbs, fat = item.fat,
            entryDate = targetDate.ifBlank { java.time.LocalDate.now().toString() },
            syncStatus = FoodEntry.SYNC_STATUS_PENDING_INSERT
        )
    }

    /**
     * Continuous burst barcode scanner handler.
     */
    suspend fun handleScannedBarcode(barcode: String): FoodItem? {
        val food = foodRepository.lookupBarcode(barcode)
        if (food != null) {
            // A code scanned again after leaving the frame adds another portion rather than a duplicate line
            tapFood(food)
        }
        return food
    }

    fun toggleFavorite(food: FoodItem) {
        viewModelScope.launch {
            foodRepository.rememberFood(food)
            foodRepository.toggleFavorite(food.id, food.isFavorite)
        }
    }

    fun createCustomFood(
        name: String,
        brand: String?,
        servingSize: Float,
        servingUnit: String,
        calories: Float,
        protein: Float,
        carbs: Float,
        fat: Float,
        fiber: Float?,
        autoStage: Boolean = true,
        household: com.bytelog.app.recipes.HouseholdServing? = null
    ) {
        viewModelScope.launch {
            val result = foodRepository.createCustomFood(
                name = name,
                brand = brand,
                servingSize = servingSize,
                servingUnit = servingUnit,
                calories = calories,
                protein = protein,
                carbs = carbs,
                fat = fat,
                fiber = fiber,
                household = household
            )
            if (result.isSuccess && autoStage) {
                val item = result.getOrNull()
                if (item != null) {
                    stageFood(item, household?.let { Portion(it.quantity, it.unit) } ?: Portion(servingSize, servingUnit))
                }
            }
            _labelScan.value = LabelScanState.Idle
        }
    }

    // ----- Reading a nutrition label from a photo -----

    sealed interface LabelScanState {
        data object Idle : LabelScanState
        data object Reading : LabelScanState
        data class Read(val scan: com.bytelog.app.data.remote.LabelScan) : LabelScanState
        data class Failed(val message: String) : LabelScanState
    }

    private val _labelScan = MutableStateFlow<LabelScanState>(LabelScanState.Idle)
    val labelScan: StateFlow<LabelScanState> = _labelScan.asStateFlow()
    private var labelJob: Job? = null

    /** Sends the label photo to the user's AI model; the custom food form fills in from what it reads. */
    fun scanLabel(photo: android.graphics.Bitmap) {
        labelJob?.cancel()
        _labelScan.value = LabelScanState.Reading
        labelJob = viewModelScope.launch {
            val b64 = kotlinx.coroutines.withContext(Dispatchers.Default) {
                // Small print needs more pixels than a meal photo
                com.bytelog.app.util.ImageUtils.convertBitmapToBase64(photo, maxDim = 1600, quality = 90)
            }
            foodRepository.scanNutritionLabel(b64)
                .onSuccess { _labelScan.value = LabelScanState.Read(it) }
                .onFailure { _labelScan.value = LabelScanState.Failed(it.message ?: "Couldn't read that label") }
        }
    }

    fun clearLabelScan() {
        labelJob?.cancel()
        _labelScan.value = LabelScanState.Idle
    }

    private val _isGeneratingAi = MutableStateFlow(false)
    val isGeneratingAi: StateFlow<Boolean> = _isGeneratingAi.asStateFlow()

    private val _aiGenerationError = MutableStateFlow<String?>(null)
    val aiGenerationError: StateFlow<String?> = _aiGenerationError.asStateFlow()

    fun generateFoodWithAi(
        name: String,
        description: String = "",
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg",
        autoStage: Boolean = true,
        onSuccess: (FoodItem) -> Unit
    ) {
        viewModelScope.launch {
            _isGeneratingAi.value = true
            _aiGenerationError.value = null
            try {
                val result = foodRepository.generateFoodWithAi(
                    name = name,
                    description = description,
                    imageBase64 = imageBase64,
                    imageMimeType = imageMimeType
                )
                if (result.isSuccess) {
                    val item = result.getOrNull()
                    if (item != null) {
                        if (autoStage) {
                            stageFood(item)
                        }
                        onSuccess(item)
                    }
                } else {
                    _aiGenerationError.value = result.exceptionOrNull()?.message ?: "AI food generation failed"
                }
            } finally {
                _isGeneratingAi.value = false
            }
        }
    }
}
