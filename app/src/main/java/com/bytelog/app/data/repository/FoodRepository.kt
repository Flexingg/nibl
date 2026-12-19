package com.bytelog.app.data.repository

import com.bytelog.app.data.local.db.FoodDao
import com.bytelog.app.data.local.db.FoodEntryDao
import com.bytelog.app.data.local.db.MealTypeDao
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.remote.FoodNutrients
import com.bytelog.app.data.remote.LibraryFood
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/** The diary and the food library, kept in Room on the phone. */
class FoodRepository(
    private val foodDao: FoodDao,
    private val foodEntryDao: FoodEntryDao,
    private val mealTypeDao: MealTypeDao,
    /** The AI features, with the user's own model and key. */
    private val ai: com.bytelog.app.data.remote.DiaryAi,
    /** Food search beyond the phone. */
    private val search: com.bytelog.app.data.remote.FoodSearchRemote,
    private val settingsRepository: SettingsRepository,
    private val appScope: CoroutineScope,
    private val prepBatchDao: com.bytelog.app.data.local.db.PrepBatchDao? = null,
    /** Replaces the AI providers' web address for photo estimates (tests). */
    private val providerBaseUrl: String? = null,
    private val providerHttp: com.bytelog.app.research.ProviderHttp = com.bytelog.app.research.ProviderHttp()
) {
    // Batch links of recently deleted entries, so the diary's Undo can re-attach them.
    private val deletedBatchLinks = java.util.concurrent.ConcurrentHashMap<String, com.bytelog.app.data.local.model.BatchConsumption>()

    private suspend fun detachBatchLinks(entryIds: List<String>) {
        prepBatchDao?.onEntriesDeleted(entryIds)?.forEach { deletedBatchLinks[it.foodEntryId] = it }
    }

    /** Called with an entry's date once a food with caffeine in it is logged, so the caffeine card can refresh. */
    @Volatile var afterCaffeineLogged: (suspend (date: String) -> Unit)? = null

    /** How settling the phone's changes went. */
    data class PushReport(val sent: Int, val failed: Int, val error: String?)

    private val pushLock = kotlinx.coroutines.sync.Mutex()

    /**
     * Older versions (which sent changes to a server) could leave entries marked as waiting: they are kept on
     * the phone for good, and removals are carried out.
     */
    suspend fun pushPendingEntries(): PushReport = withContext(Dispatchers.IO) {
        pushLock.withLock {
            val pending = foodEntryDao.getPendingSyncEntries()
            pending.forEach { e ->
                if (e.syncStatus == FoodEntry.SYNC_STATUS_PENDING_DELETE) foodEntryDao.deleteEntryById(e.id)
                else foodEntryDao.updateSyncStatus(e.id, FoodEntry.SYNC_STATUS_SYNCED)
            }
            PushReport(pending.size, 0, null)
        }
    }

    suspend fun countPendingSync(): Int = withContext(Dispatchers.IO) { foodEntryDao.countPendingSync() }

    // --- Food Queries ---

    /**
     * On-device search, updated as you log: matching foods you've logged (best match, then most logged) and saved
     * foods you haven't. Instant; no network.
     */
    fun searchOnDevice(query: String): Flow<Pair<List<SearchHit>, List<SearchHit>>> {
        val tokens = FoodSearch.tokens(query)
        if (tokens.isEmpty()) return kotlinx.coroutines.flow.flowOf(emptyList<SearchHit>() to emptyList())
        val (a, b, c) = FoodSearch.prefilterTokens(query)
        return kotlinx.coroutines.flow.combine(foodEntryDao.searchEntries(a, b, c), foodDao.searchFoodsByToken(a, b, c)) { entries, saved ->
            entries to saved
        }.mapLatest { (entries, saved) ->
            val byId = saved.associateBy { it.id }
            val missing = entries.mapNotNull { it.foodId }.distinct().filter { it !in byId }
            val foods = if (missing.isEmpty()) byId else byId + missing.chunked(500).flatMap { foodDao.getFoodsByIds(it) }.associateBy { it.id }
            val logged = FoodSearch.rankLogged(entries, foods, tokens)
            val exclude = HashSet<String>()
            logged.forEach { exclude += it.food.id; exclude += FoodSearch.identity(it.food.name, it.food.brand) }
            entries.forEach { e -> e.foodId?.let { exclude += it } }
            logged to FoodSearch.rankSaved(saved, tokens, exclude)
        }.flowOn(Dispatchers.Default)
    }

    /** Recent searches, so going back to a query (or deleting a letter) shows its results at once. */
    private val remoteCache = object : LinkedHashMap<String, List<FoodItem>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<FoodItem>>?) = size > 40
    }

    fun cachedRemoteResults(query: String): List<FoodItem>? = synchronized(remoteCache) { remoteCache[FoodSearch.normalize(query)] }

    /**
     * Searches USDA FoodData Central and Open Food Facts at the same time, sending results as each answers (USDA's
     * first in the list). Results aren't saved to the phone until you use one.
     */
    fun searchRemote(query: String): Flow<List<FoodItem>> = kotlinx.coroutines.flow.channelFlow {
        val key = FoodSearch.normalize(query)
        var usda: List<FoodItem>? = null
        var off: List<FoodItem>? = null
        val lock = kotlinx.coroutines.sync.Mutex()
        suspend fun publish() {
            val merged = com.bytelog.app.data.remote.FoodJson.mergeFoodResults(usda.orEmpty(), off.orEmpty())
            if (usda != null && off != null) synchronized(remoteCache) { remoteCache[key] = merged }
            send(merged)
        }
        launch(Dispatchers.IO) {
            val r = search.searchServerFoods(query).getOrNull().orEmpty()
            lock.withLock { usda = r; publish() }
        }
        launch(Dispatchers.IO) {
            val r = search.searchOpenFoodFacts(query, page = 1).getOrNull().orEmpty()
            lock.withLock { off = r; publish() }
        }
    }

    /**
     * Keeps a food on the phone once you use it (add, log or favourite it), without resetting how often you've
     * used it or whether it's a favourite.
     */
    /** Saved foods whose name or brand has any of [words] (up to three), for the assistant's on-phone matching. */
    suspend fun savedFoodsMatching(words: List<String>): List<FoodItem> {
        if (words.isEmpty()) return emptyList()
        return foodDao.searchFoodsByToken(words[0], words.getOrElse(1) { words[0] }, words.getOrElse(2) { words[0] }, 300).first()
    }

    /** The foods the user logs most (favourites first), for the assistant to know what's in the library. */
    suspend fun mostUsedFoods(limit: Int): List<FoodItem> = withContext(Dispatchers.IO) { foodDao.pageFoods(limit, 0) }

    /** Saved foods with these ids (those that exist). */
    suspend fun localFoodsByIds(ids: List<String>): List<FoodItem> = withContext(Dispatchers.IO) {
        ids.distinct().chunked(500).flatMap { foodDao.getFoodsByIds(it) }
    }

    /** Saved foods with exactly this name (any case). */
    suspend fun foodsNamed(name: String): List<FoodItem> = withContext(Dispatchers.IO) { foodDao.getFoodsNamed(name) }

    /** How many foods the library holds. */
    suspend fun libraryCount(): Int = withContext(Dispatchers.IO) { foodDao.getCount() }

    suspend fun rememberFood(food: FoodItem) = withContext(Dispatchers.IO) {
        cacheFoods(listOf(food))
    }

    /**
     * Foods you often eat in the same meal as [seeds] (what's in the tray), from your history, as foods ready to add,
     * leaving out what's already in [alreadyIn] (the meal being added to).
     */
    suspend fun foodsOftenWith(seeds: List<FoodEntry>, alreadyIn: List<FoodEntry> = emptyList()): List<FoodItem> = withContext(Dispatchers.Default) {
        if (seeds.isEmpty()) return@withContext emptyList()
        val history = foodEntryDao.entriesOnDaysWith(
            seeds.mapNotNull { it.foodId }.distinct(),
            seeds.map { it.foodName.trim().lowercase() }.distinct()
        )
        val found = CoLogging.suggest(history, seeds, alreadyIn)
        val saved = found.mapNotNull { it.entry.foodId }.distinct().chunked(500).flatMap { foodDao.getFoodsByIds(it) }.associateBy { it.id }
        // Two names can point at one saved food (renamed, re-saved); lists key suggestions by id, so each id once
        found.map { saved[it.entry.foodId] ?: FoodSearch.foodOf(it.entry) }.distinctBy { it.id }
    }

    private suspend fun cacheFoods(incoming: List<FoodItem>) {
        if (incoming.isEmpty()) return
        val existing = incoming.map { it.id }.distinct().chunked(500).flatMap { foodDao.getFoodsByIds(it) }.associateBy { it.id }
        foodDao.insertFoods(incoming.map { f ->
            val e = existing[f.id] ?: return@map f
            f.copy(
                isFavorite = e.isFavorite || f.isFavorite, useCount = e.useCount, lastUsedAt = e.lastUsedAt,
                mealTypeAffinity = e.mealTypeAffinity ?: f.mealTypeAffinity, householdServings = f.householdServings ?: e.householdServings
            )
        })
    }

    // --- Editing foods ---

    /**
     * A food opened for editing: [food] as it reads now. [owned] foods (made on this phone) are edited in place; a
     * product kept from search becomes the user's own copy. [aliases] are other ids the diary logged this food under
     * (an entry whose food isn't in the library any more, or never was): saving gathers those entries onto the food.
     * [logged] is how many diary entries a save can update.
     */
    data class EditableFood(
        val local: FoodItem?, val food: LibraryFood?, val owned: Boolean,
        val aliases: Set<String> = emptySet(), val logged: Int = 0
    ) {
        val name get() = food?.name ?: local?.name.orEmpty()
    }

    /**
     * Opens a food for editing. Diary entries can point at a food the library doesn't hold (logged from the fridge,
     * by family or the assistant, or kept from an old copy), so when the id isn't in the library this finds the
     * entry it came from: a library food of the same name and brand opens in its place, and failing that the food
     * is rebuilt from the entry (its amount as the serving) so it can be saved as the user's own.
     */
    suspend fun loadFoodForEditing(foodId: String): Result<EditableFood> = withContext(Dispatchers.IO) {
        foodDao.getFoodById(foodId)?.let { local ->
            return@withContext Result.success(EditableFood(local, local.toLibraryFood(), owned = isOwnFood(local.id), logged = instancesOf(local, emptySet()).size))
        }
        val entry = foodEntryDao.latestEntryOf(foodId)
            ?: return@withContext Result.failure(IllegalStateException("This food isn't in your library or diary any more"))
        val aliases = setOfNotNull(foodId, entry.foodId)
        val match = foodDao.getFoodsNamed(entry.foodName)
            .filter { (it.brand.orEmpty()).equals(entry.brandName.orEmpty(), ignoreCase = true) }
            .maxByOrNull { it.useCount }
        if (match != null) {
            return@withContext Result.success(
                EditableFood(match, match.toLibraryFood(), owned = isOwnFood(match.id), aliases = aliases, logged = instancesOf(match, aliases).size)
            )
        }
        val q = entry.quantity.takeIf { it > 0f } ?: 1f
        val rebuilt = FoodItem(
            id = foodId, name = entry.foodName, brand = entry.brandName,
            servingSize = q, servingUnit = entry.unit.ifBlank { "serving" },
            calories = entry.calories, protein = entry.protein, carbs = entry.carbs, fat = entry.fat
        )
        Result.success(
            EditableFood(null, rebuilt.toLibraryFood().copy(isCustom = true), owned = false, aliases = aliases, logged = instancesOf(rebuilt, aliases).size)
        )
    }

    suspend fun getLocalFood(id: String): FoodItem? = withContext(Dispatchers.IO) { foodDao.getFoodById(id) }

    /** The user's own foods, for the "My foods" library. */
    suspend fun myFoods(search: String = ""): Result<List<LibraryFood>> =
        withContext(Dispatchers.IO) { Result.success(foodDao.getOwnFoods(search.trim()).map { it.toLibraryFood() }) }

    /**
     * Every diary entry of [food]: those pointing at it or at one of its [aliases], plus those logged under its name
     * and brand whose own food is gone from the library (or that were logged without one). Entries of a different
     * food that happens to share the name are left alone.
     */
    private suspend fun instancesOf(food: FoodItem, aliases: Set<String>): List<FoodEntry> {
        val ids = aliases + food.id
        val linked = ids.flatMap { foodEntryDao.getEntriesForFood(it) }
        val named = foodEntryDao.getEntriesNamed(food.name).filter { e ->
            e.brandName.orEmpty().equals(food.brand.orEmpty(), ignoreCase = true) &&
                (e.foodId == null || e.foodId in ids || foodDao.getFoodById(e.foodId) == null)
        }
        return (linked + named).distinctBy { it.id }
    }

    /**
     * Saves an edit. The user's own food is changed in place; a product kept from search (Open Food Facts, USDA), or
     * a food rebuilt from a diary entry, becomes their own copy. Either way every diary entry of it (see
     * [instancesOf]) then points at the saved food, and with [updatePastEntries] takes its new name and nutrition at
     * the amount logged. Returns the food as now stored.
     */
    suspend fun saveFoodEdit(
        original: EditableFood, name: String, brand: String?, barcode: String?, nutrients: FoodNutrients, updatePastEntries: Boolean,
        /** Null keeps the food's servings, extra barcodes, notes and photo as they are. */
        details: FoodDetails? = null
    ): Result<FoodItem> = withContext(Dispatchers.IO) { runCatching {
        val base = original.local
        val inPlace = base != null && original.owned
        // Entries of the food as it was, found before the name changes
        val before = original.food?.toFoodItem(base) ?: base
        val instances = before?.let { instancesOf(it, original.aliases) }.orEmpty()
        val edited = (base ?: FoodItem(id = UUID.randomUUID().toString(), name = name)).copy(
            id = if (inPlace) base!!.id else UUID.randomUUID().toString(),
            name = name, brand = brand?.ifBlank { null }, barcode = barcode?.ifBlank { null },
            servingSize = nutrients.servingSize, servingUnit = nutrients.servingUnit,
            calories = nutrients.calories, protein = nutrients.protein, carbs = nutrients.carbs, fat = nutrients.fat,
            fiber = nutrients.fiber ?: 0f,
            sugars = nutrients.sugars, saturatedFat = nutrients.saturatedFat, sodium = nutrients.sodium,
            cholesterol = nutrients.cholesterol, potassium = nutrients.potassium
        ).let { f ->
            // A food rebuilt from the diary or kept from search has no row yet: take what was shown in the editor
            val shown = original.food
            val d = details ?: if (base != null) null else shown?.let { FoodDetails(it.households, it.extraBarcodes, it.notes, it.imagePath) }
            if (d == null) f
            else f.copy(
                householdServings = com.bytelog.app.recipes.HouseholdServings.encode(d.households),
                extraBarcodes = d.extraBarcodes.map { it.trim() }.filter { it.isNotEmpty() && it != f.barcode }.distinct()
                    .takeIf { it.isNotEmpty() }?.joinToString(","),
                notes = d.notes?.trim()?.ifBlank { null },
                imagePath = d.imagePath
            )
        }
        foodDao.insertFood(edited)
        if (base != null && base.id != edited.id) foodDao.deleteFood(base.id)
        // A photo replaced or removed: drop the old file
        base?.imagePath?.takeIf { it != edited.imagePath }?.let { runCatching { java.io.File(it).delete() } }
        instances.forEach { e ->
            val linked = e.copy(foodId = edited.id)
            foodEntryDao.updateEntry(
                if (!updatePastEntries) linked
                else linked.copy(
                    foodName = edited.name, brandName = edited.brand,
                    calories = edited.caloriesFor(e.quantity, e.unit), protein = edited.proteinFor(e.quantity, e.unit),
                    carbs = edited.carbsFor(e.quantity, e.unit), fat = edited.fatFor(e.quantity, e.unit)
                )
            )
        }
        edited
    } }

    /** A food made on this phone (not a product kept from Open Food Facts or USDA search). */
    private fun isOwnFood(id: String) = !id.startsWith("off_") && !id.startsWith("usda_")

    private fun FoodItem.toLibraryFood() = LibraryFood(
        id = id, name = name, brand = brand, barcode = barcode, isCustom = isOwnFood(id),
        nutrients = FoodNutrients(
            servingSize, servingUnit, calories, protein, carbs, fat, fiber?.takeIf { it > 0f },
            sugars = sugars, saturatedFat = saturatedFat, sodium = sodium, cholesterol = cholesterol, potassium = potassium
        ),
        households = com.bytelog.app.recipes.HouseholdServings.decode(householdServings),
        extraBarcodes = allBarcodes.drop(if (barcode.isNullOrBlank()) 0 else 1),
        notes = notes, imagePath = imagePath
    )

    /**
     * Everything about a food beyond its name and nutrition, as set in the food editor: its other servings
     * ("1 slice = 28 g"), more barcodes, notes and a photo.
     */
    data class FoodDetails(
        val households: List<com.bytelog.app.recipes.HouseholdServing> = emptyList(),
        val extraBarcodes: List<String> = emptyList(),
        val notes: String? = null,
        val imagePath: String? = null
    )

    /** Hides a food from search, or deletes it from the library (diary entries are kept either way). */
    suspend fun deleteFood(foodId: String, hideOnly: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        foodDao.getFoodById(foodId)?.imagePath?.let { runCatching { java.io.File(it).delete() } }
        Result.success(foodDao.deleteFood(foodId))
    }

    fun getRecentFoods(limit: Int = 25): Flow<List<FoodItem>> {
        return getRecentlyLoggedFoods(limit)
    }

    /** The amount last logged of each food (quantity, unit), keyed by food id. */
    suspend fun lastPortions(foodIds: List<String>): Map<String, Pair<Float, String>> = withContext(Dispatchers.IO) {
        if (foodIds.isEmpty()) return@withContext emptyMap()
        foodIds.distinct().chunked(500).flatMap { foodEntryDao.getLatestEntriesForFoods(it) }
            .filter { it.foodId != null && it.quantity > 0f }
            .associate { it.foodId!! to (it.quantity to it.unit) }
    }

    fun getRecentlyLoggedFoods(limit: Int = 30): Flow<List<FoodItem>> {
        return foodEntryDao.getRecentlyLoggedEntries(limit).map { entries ->
            entries.map { entry ->
                FoodItem(
                    id = entry.foodId ?: entry.id,
                    name = entry.foodName,
                    brand = entry.brandName,
                    servingSize = entry.quantity,
                    servingUnit = entry.unit,
                    calories = entry.calories,
                    protein = entry.protein,
                    carbs = entry.carbs,
                    fat = entry.fat,
                    fiber = 0f
                )
            }
        }
    }

    fun getFavoriteFoods(): Flow<List<FoodItem>> {
        return foodDao.getFavoriteFoods()
    }

    fun dailyNutrition() = foodEntryDao.dailyNutrition()

    fun getEntriesInRange(startDate: String, endDate: String): Flow<List<FoodEntry>> {
        return foodEntryDao.getEntriesInRange(startDate, endDate)
    }

    fun getAllEntries(): Flow<List<FoodEntry>> {
        return foodEntryDao.getAllEntries()
    }

    /** Diary entries from the [MealPatterns.HISTORY_DAYS] days before [date] (and [date] itself when asked). */
    fun mealHistory(date: java.time.LocalDate, includeDay: Boolean = false): Flow<List<FoodEntry>> =
        foodEntryDao.getEntriesInRange(
            date.minusDays(MealPatterns.HISTORY_DAYS).toString(),
            (if (includeDay) date else date.minusDays(1)).toString()
        )

    /**
     * Foods for this meal, best first: what is usually logged at it (recent days and the same weekday weigh more),
     * then the most used foods overall.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getMealSuggestions(mealName: String, today: java.time.LocalDate = java.time.LocalDate.now()): Flow<List<FoodItem>> {
        val affinity = when (mealName.lowercase()) {
            "breakfast" -> "breakfast"
            "lunch" -> "lunch"
            "dinner" -> "dinner"
            else -> "snacks"
        }
        return kotlinx.coroutines.flow.combine(
            mealHistory(today, includeDay = true), foodDao.getSuggestedFoodsForMeal(affinity, 40)
        ) { history, popular -> history to popular }
            .mapLatest { (history, popular) -> suggestionsFrom(history, popular, mealName, today) }
    }

    private suspend fun suggestionsFrom(history: List<FoodEntry>, popular: List<FoodItem>, mealName: String, today: java.time.LocalDate): List<FoodItem> {
        val ranked = MealPatterns.rankFoods(history, mealName, today).take(SUGGESTION_LIMIT)
        val latest = history.groupBy(MealPatterns::foodKey).mapValues { (_, v) -> v.maxBy { it.createdAt } }
        val libraryIds = ranked.filterNot { it.startsWith("name:") }
        val library = withContext(Dispatchers.IO) { libraryIds.chunked(500).flatMap { foodDao.getFoodsByIds(it) } }.associateBy { it.id }
        val out = LinkedHashMap<String, FoodItem>()
        ranked.forEach { key ->
            val food = library[key] ?: latest[key]?.let(::foodFromEntry) ?: return@forEach
            out.putIfAbsent(food.id, food)
        }
        popular.forEach { if (out.size < SUGGESTION_LIMIT) out.putIfAbsent(it.id, it) }
        return out.values.take(SUGGESTION_LIMIT)
    }

    /** A food rebuilt from a diary entry (for quick adds and foods no longer in the library). */
    fun foodFromEntry(entry: FoodEntry) = FoodItem(
        id = entry.foodId ?: entry.id, name = entry.foodName, brand = entry.brandName,
        servingSize = entry.quantity, servingUnit = entry.unit,
        calories = entry.calories, protein = entry.protein, carbs = entry.carbs, fat = entry.fat, fiber = 0f
    )

    /**
     * Estimates a meal photo, food by food, with the user's own model. With photo guesses turned on (Settings → Research
     * assistant) it gives a couple of guesses per food; otherwise one quick estimate per photo.
     */
    suspend fun estimateMealPhoto(images: List<Pair<String, String>>, note: String?): Result<com.bytelog.app.data.remote.PhotoMealEstimate> {
        val cfg = runCatching { settingsRepository.researchConfig.first() }.getOrNull()
        val provider = cfg?.takeIf { it.estimatesPhotos }?.let { com.bytelog.app.research.ResearchFactory.provider(it, providerHttp, providerBaseUrl) }
        if (provider == null || !provider.readsImages) return ai.estimateMealPhoto(images, note)
        return com.bytelog.app.research.MealPhotoGuesser(provider).estimate(images, note)
    }

    /** True once anything has ever been logged on this phone. */
    suspend fun hasAnyEntries(): Boolean = withContext(Dispatchers.IO) { foodEntryDao.hasAnyEntries() }

    suspend fun getEntry(id: String): FoodEntry? = withContext(Dispatchers.IO) { foodEntryDao.getEntryById(id) }

    /** Foods just logged from search, waiting for the diary to offer an undo. */
    val pendingUndo = kotlinx.coroutines.flow.MutableStateFlow<LoggedBatch?>(null)

    /**
     * Takes back entries just logged, found again by id or by day, name and creation time.
     */
    suspend fun undoLogged(entries: List<FoodEntry>) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        val current = entries.map { it.entryDate }.distinct().flatMap { foodEntryDao.getEntriesForDateOnce(it) }
        val wanted = entries.map { Triple(it.entryDate, it.foodName, it.createdAt) }.toSet()
        val found = current.filter { it.id in entries.map { e -> e.id } || Triple(it.entryDate, it.foodName, it.createdAt) in wanted }
            .filter { it.syncStatus != FoodEntry.SYNC_STATUS_PENDING_DELETE }
        deleteEntries(found)
    }

    suspend fun lookupBarcode(barcode: String): FoodItem? {
        val localMatch = foodDao.getFoodByBarcode(barcode)
        // Earlier versions saved unreadable lookups as a blank "Scanned Product"; those aren't real matches
        if (localMatch != null && localMatch.name == "Scanned Product" && localMatch.calories == 0f) {
            foodDao.deleteFood(localMatch.id)
        } else if (localMatch != null) return localMatch

        val remoteResult = search.getFoodByBarcode(barcode)
        val remoteFood = remoteResult.getOrNull()
        if (remoteFood != null) {
            cacheFoods(listOf(remoteFood))
            return remoteFood
        }
        return null
    }

    suspend fun toggleFavorite(foodId: String, currentStatus: Boolean) {
        foodDao.setFavorite(foodId, !currentStatus)
    }

    // --- Diary Entry Queries & Mutations ---

    fun getEntriesForDate(date: String): Flow<List<FoodEntry>> {
        return foodEntryDao.getEntriesForDate(date)
    }

    /** Saved foods by id (those on the phone). */
    suspend fun foodsByIds(ids: List<String>): List<FoodItem> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) emptyList() else ids.chunked(500).flatMap { foodDao.getFoodsByIds(it) }
    }

    /** The id of a saved food with this name and brand, if you have one. */
    suspend fun savedFoodId(name: String, brand: String?): String? = withContext(Dispatchers.IO) {
        val key = FoodSearch.identity(name, brand)
        runCatching { foodDao.searchFoods(name).first() }.getOrDefault(emptyList())
            .firstOrNull { FoodSearch.identity(it.name, it.brand) == key }?.id
    }

    fun getAllMealTypes(): Flow<List<MealType>> {
        // Meal types with server ids (older versions) come first, so a name kept twice shows once
        val uuidRegex = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        return mealTypeDao.getAllMealTypes().map { list ->
            list.sortedByDescending { uuidRegex.matches(it.id) }
                .distinctBy { it.name.trim().lowercase() }
                .sortedBy { it.sortOrder }
        }
    }

    /**
     * Commits a batch of entries (from Multi-Add Tray) atomically to local DB and updates usage counts.
     */
    suspend fun commitMultiAdd(entries: List<FoodEntry>) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext

        // 1. Saved straight away (undo restores too).
        // Food logged for today without a time of day is stamped with now, so the diary knows when it was eaten.
        val stampDay = java.time.LocalDate.now().toString()
        val stampTime = java.time.LocalTime.now().withNano(0).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
        val entries = entries.map {
            it.copy(syncStatus = FoodEntry.SYNC_STATUS_SYNCED, entryTime = it.entryTime ?: if (it.entryDate.take(10) == stampDay) stampTime else null)
        }
        foodEntryDao.insertEntries(entries)
        entries.forEach { entry ->
            deletedBatchLinks.remove(entry.id)?.let { link -> prepBatchDao?.insertConsumption(link) }
        }

        // 2. Update food usage statistics for intelligent ranking
        val now = System.currentTimeMillis()
        entries.forEach { entry ->
            entry.foodId?.let { fid ->
                foodDao.recordFoodUsage(fid, now)
            }
        }

    }

    /** Saves a change to an entry. */
    suspend fun updateEntry(entry: FoodEntry) = withContext(Dispatchers.IO) {
        foodEntryDao.updateEntry(entry.copy(syncStatus = FoodEntry.SYNC_STATUS_SYNCED))
        prepBatchDao?.onEntryQuantityChanged(entry.id, entry.quantity)
    }

    /**
     * Duplicate an existing entry to a new time/date/meal.
     */
    suspend fun duplicateEntry(
        source: FoodEntry,
        targetDate: String,
        targetMealTypeId: String,
        targetMealName: String
    ) = withContext(Dispatchers.IO) {
        val newEntry = source.copy(
            id = UUID.randomUUID().toString(),
            entryDate = targetDate,
            mealTypeId = targetMealTypeId,
            mealName = targetMealName,
            syncStatus = FoodEntry.SYNC_STATUS_SYNCED,
            createdAt = System.currentTimeMillis()
        )
        commitMultiAdd(listOf(newEntry))
    }

    /** Deletes an entry. */
    suspend fun deleteEntry(entry: FoodEntry) = withContext(Dispatchers.IO) { deleteEntries(listOf(entry)) }

    /** Deletes entries. */
    suspend fun deleteEntries(entries: List<FoodEntry>) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        val ids = entries.map { it.id }
        foodEntryDao.deleteEntriesByIds(ids)
        detachBatchLinks(ids)
    }

    /**
     * Delete an entire meal (all entries matching date and meal name).
     * Returns deleted entries so caller can perform Undo.
     */
    suspend fun deleteMeal(date: String, mealName: String): List<FoodEntry> = withContext(Dispatchers.IO) {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date
        val entries = foodEntryDao.getEntriesForDateOnce(cleanDate)
            .filter { it.mealName.trim().equals(mealName.trim(), ignoreCase = true) }
        if (entries.isNotEmpty()) {
            deleteEntries(entries)
        }
        entries
    }

    /**
     * Move entries to a new date and/or meal category.
     */
    suspend fun moveEntries(
        entries: List<FoodEntry>,
        targetDate: String,
        targetMealTypeId: String,
        targetMealName: String
    ) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        val cleanDate = if (targetDate.contains("T")) targetDate.substringBefore("T") else targetDate
        val cleanMealName = targetMealName.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        val updatedEntries = entries.map { entry ->
            entry.copy(
                entryDate = cleanDate,
                mealTypeId = targetMealTypeId,
                mealName = cleanMealName,
                syncStatus = FoodEntry.SYNC_STATUS_SYNCED
            )
        }
        foodEntryDao.insertEntries(updatedEntries)
    }

    /**
     * Copy entries to a new date and/or meal category.
     */
    suspend fun copyEntries(
        entries: List<FoodEntry>,
        targetDate: String,
        targetMealTypeId: String,
        targetMealName: String,
        /** How much of each food to copy: 1 = the same amount, 0.5 = half, 2 = double. */
        scale: Float = 1f
    ) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        val cleanDate = if (targetDate.contains("T")) targetDate.substringBefore("T") else targetDate
        val cleanMealName = targetMealName.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        val copiedEntries = entries.map { com.bytelog.app.data.repository.CopyAmount.scaled(it, scale) }.map { entry ->
            entry.copy(
                id = UUID.randomUUID().toString(),
                // A copy is eaten at its own time: today's copies get the time they're logged
                entryTime = null,
                entryDate = cleanDate,
                mealTypeId = targetMealTypeId,
                mealName = cleanMealName,
                syncStatus = FoodEntry.SYNC_STATUS_SYNCED,
                createdAt = System.currentTimeMillis()
            )
        }
        commitMultiAdd(copiedEntries)
    }

    /**
     * Move an entire meal to a new date and/or meal category.
     */
    suspend fun moveMeal(
        sourceDate: String,
        sourceMealName: String,
        targetDate: String,
        targetMealName: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        val sDate = if (sourceDate.contains("T")) sourceDate.substringBefore("T") else sourceDate
        val tDate = if (targetDate.contains("T")) targetDate.substringBefore("T") else targetDate
        val allTypes = mealTypeDao.getAllMealTypesList()
        val targetTypeObj = allTypes.find { it.name.trim().equals(targetMealName.trim(), ignoreCase = true) }
        val targetTypeId = targetTypeObj?.id ?: targetMealName.lowercase()
        val cleanTargetMealName = targetMealName.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        val entries = foodEntryDao.getEntriesForDateOnce(sDate)
            .filter { it.mealName.trim().equals(sourceMealName.trim(), ignoreCase = true) }

        if (entries.isEmpty()) {
            return@withContext Result.success(0)
        }

        moveEntries(entries, tDate, targetTypeId, cleanTargetMealName)
        syncDateWithServer(tDate)
        if (sDate != tDate) {
            syncDateWithServer(sDate)
        }
        Result.success(entries.size)
    }

    /**
     * Settles a day: any change older versions left waiting is kept on the phone. Returns how many foods the day has.
     */
    suspend fun syncDateWithServer(date: String): Result<Int> = withContext(Dispatchers.IO) {
        val cleanDate = if (date.contains("T")) date.substringBefore("T") else date
        try { pushPendingEntries() } catch (_: Exception) {}
        Result.success(foodEntryDao.getEntriesForDateOnce(cleanDate).count { it.syncStatus != FoodEntry.SYNC_STATUS_PENDING_DELETE })
    }

    suspend fun clearLocalFoodCache() = withContext(Dispatchers.IO) {
        foodDao.clearAllFoods()
    }

    suspend fun copyMealFromYesterday(mealType: String, targetDate: String): Result<Boolean> = withContext(Dispatchers.IO) {
        copyLocally(targetDate, mealType)
    }

    suspend fun copyMeal(
        sourceDate: String,
        sourceMealType: String,
        targetDate: String,
        targetMealType: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val sDate = if (sourceDate.contains("T")) sourceDate.substringBefore("T") else sourceDate
        val tDate = if (targetDate.contains("T")) targetDate.substringBefore("T") else targetDate

        val srcEntries = foodEntryDao.getEntriesForDateOnce(sDate)
            .filter { it.syncStatus != FoodEntry.SYNC_STATUS_PENDING_DELETE }
            .filter { it.mealName.equals(sourceMealType, ignoreCase = true) }
        if (srcEntries.isEmpty()) return@withContext Result.success(false)
        val allTypes = mealTypeDao.getAllMealTypesList()
        val targetTypeId = allTypes.find { it.name.equals(targetMealType, ignoreCase = true) }?.id ?: targetMealType.lowercase()
        commitMultiAdd(srcEntries.map { entry ->
            entry.copy(
                id = UUID.randomUUID().toString(),
                entryDate = tDate,
                mealName = targetMealType,
                mealTypeId = targetTypeId,
                createdAt = System.currentTimeMillis()
            )
        })
        Result.success(true)
    }

    suspend fun copyMultipleMeals(
        meals: List<Pair<String, List<FoodEntry>>>,
        targetDate: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        val tDate = if (targetDate.contains("T")) targetDate.substringBefore("T") else targetDate
        val allTypes = mealTypeDao.getAllMealTypesList()
        val allNewEntries = mutableListOf<FoodEntry>()
        for ((targetMeal, entries) in meals) {
            val targetTypeObj = allTypes.find { it.name.equals(targetMeal, ignoreCase = true) }
            val targetTypeId = targetTypeObj?.id ?: targetMeal.lowercase()
            for (entry in entries) {
                allNewEntries.add(
                    entry.copy(
                        id = UUID.randomUUID().toString(),
                        entryDate = tDate,
                        mealName = targetMeal,
                        mealTypeId = targetTypeId,
                        syncStatus = FoodEntry.SYNC_STATUS_SYNCED,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
        }
        if (allNewEntries.isNotEmpty()) {
            commitMultiAdd(allNewEntries)
        }
        Result.success(allNewEntries.size)
    }

    suspend fun copyAllFromYesterday(targetDate: String): Result<Boolean> = withContext(Dispatchers.IO) {
        copyLocally(targetDate, mealName = null)
    }

    /** Copies yesterday's [mealName] (or the whole day) to [targetDate], on the phone. */
    private suspend fun copyLocally(targetDate: String, mealName: String?): Result<Boolean> {
        val tDate = targetDate.substringBefore("T")
        val yesterday = runCatching { java.time.LocalDate.parse(tDate).minusDays(1).toString() }.getOrElse { return Result.failure(it) }
        val source = foodEntryDao.getEntriesForDateOnce(yesterday)
            .filter { it.syncStatus != FoodEntry.SYNC_STATUS_PENDING_DELETE }
            .filter { mealName == null || it.mealName.trim().equals(mealName.trim(), ignoreCase = true) || it.mealTypeId.equals(mealName, ignoreCase = true) }
        if (source.isEmpty()) return Result.success(false)
        commitMultiAdd(source.map {
            it.copy(id = UUID.randomUUID().toString(), entryDate = tDate, entryTime = null, createdAt = System.currentTimeMillis())
        })
        return Result.success(true)
    }

    suspend fun createCustomFood(
        name: String,
        brand: String? = null,
        servingSize: Float = 100f,
        servingUnit: String = "g",
        calories: Float,
        protein: Float,
        carbs: Float,
        fat: Float,
        fiber: Float? = 0f,
        /** "2 cookies" when the serving is a count of pieces. */
        household: com.bytelog.app.recipes.HouseholdServing? = null
    ): Result<FoodItem> = withContext(Dispatchers.IO) {
        val food = FoodItem(
            id = UUID.randomUUID().toString(), name = name, brand = brand, servingSize = servingSize, servingUnit = servingUnit,
            calories = calories, protein = protein, carbs = carbs, fat = fat, fiber = fiber,
            householdServings = household?.let { com.bytelog.app.recipes.HouseholdServings.encode(listOf(it)) }
        )
        foodDao.insertFood(food)
        Result.success(food)
    }

    /** Reads a nutrition label photo (base64 JPEG) with the user's own AI model. */
    suspend fun scanNutritionLabel(imageBase64: String) = ai.scanNutritionLabel(imageBase64)

    /**
     * Estimates a food's nutrition with the user's own AI model, from a photo or from its name and description, and
     * saves it as one of their foods.
     */
    suspend fun generateFoodWithAi(
        name: String,
        description: String = "",
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg"
    ): Result<FoodItem> = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifBlank { "Custom Food" }

        // Path 1: a photo
        if (!imageBase64.isNullOrBlank()) {
            val photoResult = ai.estimateFoodPhoto(
                base64 = imageBase64,
                mimeType = imageMimeType,
                description = if (description.isNotBlank()) "$cleanName: $description" else cleanName
            )
            if (photoResult.isSuccess) {
                val est = photoResult.getOrThrow()
                val finalName = if (cleanName != "Custom Food") cleanName else est.mealSummary
                return@withContext createCustomFood(
                    name = finalName,
                    brand = null,
                    servingSize = if (est.servingSize > 0f) est.servingSize else 100f,
                    servingUnit = est.servingUnit,
                    calories = est.calories,
                    protein = est.protein,
                    carbs = est.carbs,
                    fat = est.fat,
                    fiber = est.fiber
                )
            }
        }

        // Path 2: the name and description
        val prompt = buildString {
            append("Please analyze and estimate realistic nutritional values for 1 serving of: \"").append(cleanName).append("\"")
            if (description.isNotBlank()) {
                append(" (Details: ").append(description.trim()).append(")")
            }
            append(". Estimate realistic calories, protein, carbs, fat, fiber for 1 standard serving. ")
            append("Output the nutritional summary in this exact JSON format at the very end: ")
            append("```json\n{\"name\":\"").append(cleanName.replace("\"", "\\\"")).append("\",\"serving_size\":100,\"serving_unit\":\"g\",\"calories\":250,\"protein\":15,\"carbs\":30,\"fat\":8,\"fiber\":3}\n```")
        }

        val chatResult = ai.sendChatMessage(listOf(com.bytelog.app.data.remote.ChatMessageInput("user", prompt)))
        if (chatResult.isSuccess) {
            val output = chatResult.getOrThrow()
            val text = output.content

            // Extract JSON from output
            val jsonPattern = Regex("""```(?:json)?\s*(\{[\s\S]*?\})\s*```""")
            val rawJson = jsonPattern.find(text)?.groupValues?.get(1)
                ?: Regex("""(\{[\s\S]*?"calories"[\s\S]*?\})""").find(text)?.groupValues?.get(1)

            var calories = 0f
            var protein = 0f
            var carbs = 0f
            var fat = 0f
            var fiber = 0f
            var servingSize = 100f
            var servingUnit = "g"
            var parsedName = cleanName

            if (rawJson != null) {
                try {
                    val element = Json.parseToJsonElement(rawJson).jsonObject
                    calories = element["calories"]?.jsonPrimitive?.floatOrNull ?: 0f
                    protein = element["protein"]?.jsonPrimitive?.floatOrNull ?: 0f
                    carbs = element["carbs"]?.jsonPrimitive?.floatOrNull ?: 0f
                    fat = element["fat"]?.jsonPrimitive?.floatOrNull ?: 0f
                    fiber = element["fiber"]?.jsonPrimitive?.floatOrNull ?: 0f
                    servingSize = element["serving_size"]?.jsonPrimitive?.floatOrNull ?: 100f
                    servingUnit = element["serving_unit"]?.jsonPrimitive?.content ?: "g"
                    parsedName = element["name"]?.jsonPrimitive?.content ?: cleanName
                } catch (_: Exception) {}
            }

            // Fallback regex parsing if JSON block was absent or zeroed
            if (calories == 0f && protein == 0f && carbs == 0f && fat == 0f) {
                val calMatch = Regex("""(?:calories|kcal)[:\s]+(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE).find(text)
                val pMatch = Regex("""(?:protein)[:\s]+(\d+(?:\.\d+)?)\s*g?""", RegexOption.IGNORE_CASE).find(text)
                val cMatch = Regex("""(?:carbs|carbohydrates)[:\s]+(\d+(?:\.\d+)?)\s*g?""", RegexOption.IGNORE_CASE).find(text)
                val fMatch = Regex("""(?:fat)[:\s]+(\d+(?:\.\d+)?)\s*g?""", RegexOption.IGNORE_CASE).find(text)
                val fibMatch = Regex("""(?:fiber)[:\s]+(\d+(?:\.\d+)?)\s*g?""", RegexOption.IGNORE_CASE).find(text)

                calories = calMatch?.groupValues?.get(1)?.toFloatOrNull() ?: 180f
                protein = pMatch?.groupValues?.get(1)?.toFloatOrNull() ?: 12f
                carbs = cMatch?.groupValues?.get(1)?.toFloatOrNull() ?: 18f
                fat = fMatch?.groupValues?.get(1)?.toFloatOrNull() ?: 6f
                fiber = fibMatch?.groupValues?.get(1)?.toFloatOrNull() ?: 2f
            }

            return@withContext createCustomFood(
                name = parsedName,
                brand = null,
                servingSize = servingSize,
                servingUnit = servingUnit,
                calories = calories,
                protein = protein,
                carbs = carbs,
                fat = fat,
                fiber = fiber
            )
        }

        Result.failure(chatResult.exceptionOrNull() ?: java.io.IOException("AI food generation failed"))
    }

    private companion object {
        const val SUGGESTION_LIMIT = 25
    }
}
