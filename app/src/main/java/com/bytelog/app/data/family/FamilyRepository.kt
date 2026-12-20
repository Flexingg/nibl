package com.bytelog.app.data.family

import com.bytelog.app.data.local.db.MealTemplateDao
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.UserMacroGoals
import com.bytelog.app.data.repository.FoodRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

/** One day of a family member's diary with their goals. */
data class MemberDay(
    val member: FamilyMember,
    val date: String,
    val entries: List<FoodEntry>,
    val goals: UserMacroGoals?
) {
    val calories get() = entries.sumOf { it.calories.toDouble() }.toFloat()
    val protein get() = entries.sumOf { it.protein.toDouble() }.toFloat()
    val carbs get() = entries.sumOf { it.carbs.toDouble() }.toFloat()
    val fat get() = entries.sumOf { it.fat.toDouble() }.toFloat()
}

/** Who gets what: [member] null is the signed-in user. */
data class Share(val member: FamilyMember?, val percent: Int)

/** What happened for one person when a meal was shared. */
data class ShareOutcome(val member: FamilyMember?, val percent: Int, val sent: Int, val error: String?) {
    val ok get() = error == null
}

enum class ShareMode { SPLIT, COPY }

/** Family access: who the user can see, their diaries, sending meals into their diaries, and (Play) who sees the user's. */
class FamilyRepository(
    private val backend: FamilyBackend,
    private val foodRepository: FoodRepository,
    private val mealTemplateDao: MealTemplateDao? = null,
    val relations: Relations? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var lastLibrarySyncMs: Long? = null
    private val librarySync = Mutex()
    val managesShares: Boolean get() = backend.managesShares
    val howToJoin: String get() = backend.howToJoin

    suspend fun members(): Result<List<FamilyMember>> = backend.members().map { list ->
        list.map { it.copy(relation = relations?.get(it.userId) ?: it.relation) }
    }

    private val _logged = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val logged: kotlinx.coroutines.flow.SharedFlow<Unit> = _logged

    suspend fun badge(uid: String) = backend.badge(uid)
    suspend fun saveBadge(uid: String, badge: FamilyBadge) = backend.saveBadge(uid, badge)

    /** Direct log. A missing or revoked grant must never become a personal diary write. */
    suspend fun logTray(uid: String, entries: List<FoodEntry>, accountStillActive: () -> Boolean): Result<Unit> = runCatching {
        require(entries.isNotEmpty())
        check(accountStillActive()) { "Account changed. Reopen Family." }
        val recipient = members().getOrThrow().singleOrNull { it.userId == uid && it.canWriteDiary }
            ?: error("No permission to log for this person. Check Family and try again.")
        check(accountStillActive()) { "Account changed. Reopen Family." }
        val result = backend.sendMeal(entries, listOf(Share(recipient, 100))).singleOrNull()
        check(result != null && result.ok && result.sent == entries.size) { result?.error ?: "Could not confirm the meal. Check their diary." }
        _logged.tryEmit(Unit)
        Unit
    }

    /** A member's day: their entries and their goals. */
    suspend fun memberDay(member: FamilyMember, date: String): Result<MemberDay> = coroutineScope {
        val entries = async { backend.entries(member, date) }
        val goals = async { backend.goals(member, date) }
        entries.await().map { MemberDay(member, date, it, goals.await().getOrNull()) }
    }

    /** One day's logged entries for a family member (without fetching their goals). */
    suspend fun memberEntries(member: FamilyMember, date: String): Result<List<FoodEntry>> =
        backend.entries(member, date)

    /** Calories for the [days] days ending on [endDate], oldest first (null where a day couldn't be loaded). */
    suspend fun memberCalories(member: FamilyMember, endDate: String, days: Int = 7): List<Pair<String, Float?>> = coroutineScope {
        val end = LocalDate.parse(endDate)
        (days - 1 downTo 0).map { back ->
            val d = end.minusDays(back.toLong()).toString()
            async { d to backend.entries(member, d).getOrNull()?.sumOf { it.calories.toDouble() }?.toFloat() }
        }.map { it.await() }
    }

    suspend fun myShares(): Result<List<FamilyShare>> = backend.myShares()
    suspend fun share(email: String, canWrite: Boolean): Result<Unit> = backend.share(email, canWrite)
    suspend fun unshare(email: String): Result<Unit> = backend.unshare(email)

    // ---- Shared Cor925 Friends ----
    suspend fun myFriendCode(): Result<String?> = backend.myFriendCode()
    suspend fun friends(): Result<List<Cor925Friend>> = backend.friends()
    suspend fun incomingRequests(): Result<List<Cor925FriendRequest>> = backend.incomingRequests()
    suspend fun sendFriendRequest(code: String): Result<Unit> = backend.sendFriendRequest(code)
    suspend fun acceptFriendRequest(request: Cor925FriendRequest): Result<Unit> = backend.acceptFriendRequest(request)
    suspend fun declineFriendRequest(request: Cor925FriendRequest): Result<Unit> = backend.declineFriendRequest(request)
    suspend fun updateSaltGrants(friendUid: String, grants: SaltFriendGrants): Result<Unit> = backend.updateSaltGrants(friendUid, grants)
    suspend fun removeFriend(friendUid: String): Result<Unit> = backend.removeFriend(friendUid)
    suspend fun deleteMemberEntry(member: FamilyMember, entryId: String): Result<Unit> = backend.deleteMemberEntry(member, entryId)

    /**
     * Brings a family member's foods, recipes and meals into the signed-in user's library (when they let the user use
     * their foods; family always does). Only what the user doesn't have yet comes in: a food already there by id, or by
     * the same name and brand, is left as the user keeps it, so nothing is duplicated or overwritten.
     */
    suspend fun importMemberFoods(member: FamilyMember): Result<Int> = withContext(Dispatchers.IO) {
        backend.sharedFoods(member).map { theirs ->
            val byId = foodRepository.localFoodsByIds(theirs.map { it.id }).map { it.id }.toSet()
            val fresh = theirs.filter { f ->
                f.id !in byId && foodRepository.foodsNamed(f.name).none { mine ->
                    (mine.brand.isNullOrBlank() && f.brand.isNullOrBlank()) || mine.brand.equals(f.brand, ignoreCase = true)
                }
            }.distinctBy { it.name.trim().lowercase() to it.brand?.trim()?.lowercase() }
            // Theirs come in fresh to this library: no use counts or favourites carried over
            fresh.forEach { foodRepository.rememberFood(it.copy(isFavorite = false, useCount = 0)) }
            var count = fresh.size
            val dao = mealTemplateDao
            if (dao != null) {
                backend.sharedTemplates(member).getOrNull()?.let { templates ->
                    val mine = dao.getAllTemplates().first()
                    val ids = mine.map { it.id }.toSet()
                    val names = mine.map { it.name.trim().lowercase() }.toSet()
                    val newOnes = templates.filter { it.id !in ids && it.name.trim().lowercase() !in names }
                    if (newOnes.isNotEmpty()) dao.insertTemplates(newOnes.map { it.copy(isPublic = false, syncStatus = MealTemplate.SYNC_STATUS_PENDING) })
                    count += newOnes.size
                }
            }
            count
        }
    }

    /**
     * Keeps the library holding every family member's foods and recipes: imports from each member who shares them, at
     * most once every [LIBRARY_SYNC_MS] unless [force]. Returns how many things came in.
     */
    suspend fun syncFamilyLibraries(members: List<FamilyMember>? = null, force: Boolean = false): Int = librarySync.withLock {
        val now = clock()
        val last = lastLibrarySyncMs
        if (!force && last != null && now - last < LIBRARY_SYNC_MS) return@withLock 0
        val list = members ?: backend.members().getOrNull() ?: return@withLock 0
        lastLibrarySyncMs = now
        list.filter { it.canUseFoods }.sumOf { importMemberFoods(it).getOrDefault(0) }
    }

    /**
     * Logs [servings] of [food] straight into [member]'s diary on [date] and meal (needs them to let the user add food).
     */
    suspend fun logForMember(
        member: FamilyMember, food: FoodItem, servings: Float, date: String, mealTypeId: String, mealName: String,
    ): ShareOutcome = withContext(Dispatchers.IO) {
        val entry = FoodEntry(
            id = UUID.randomUUID().toString(), foodId = food.id, foodName = food.name, brandName = food.brand,
            mealTypeId = mealTypeId, mealName = mealName, quantity = servings * food.servingSize, unit = food.servingUnit,
            calories = food.calories * servings, protein = food.protein * servings, carbs = food.carbs * servings,
            fat = food.fat * servings, entryDate = date,
        )
        backend.sendMeal(listOf(entry), listOf(Share(member, 100))).firstOrNull()?.also {
            if (it.ok) _logged.tryEmit(Unit)
        }
            ?: ShareOutcome(member, 100, 0, "Couldn't reach ${member.displayName}'s diary")
    }

    /**
     * Sends [entries] (one meal of the signed-in user) to people. Each person with a share gets every item scaled to
     * their percent in their own diary, on the same day and meal. In SPLIT mode the user's own items shrink to their
     * share (anything that couldn't be sent stays with the user); in COPY mode nothing of the user's changes.
     */
    suspend fun shareMeal(entries: List<FoodEntry>, shares: List<Share>, mode: ShareMode): List<ShareOutcome> = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext emptyList()
        val results = backend.sendMeal(entries, shares.filter { it.member != null && it.percent > 0 })
        if (mode == ShareMode.SPLIT) {
            val mine = shares.firstOrNull { it.member == null }?.percent ?: 0
            // What couldn't be sent stays with the user
            val failed = results.filter { !it.ok }.sumOf { it.percent }
            applyMyShare(entries, (mine + failed).coerceIn(0, 100))
        }
        results
    }

    private suspend fun applyMyShare(entries: List<FoodEntry>, percent: Int) {
        if (percent >= 100) return
        if (percent <= 0) { foodRepository.deleteEntries(entries); return }
        entries.forEach { foodRepository.updateEntry(FamilySplit.scale(it, percent)) }
    }

    /** Copies a family member's meal into the signed-in user's own diary (as new entries the app then uploads). */
    suspend fun copyToMe(entries: List<FoodEntry>, date: String, mealTypeId: String, mealName: String, percent: Int = 100) {
        val copies = entries.map {
            FamilySplit.scale(it, percent).copy(
                id = UUID.randomUUID().toString(), foodId = null,
                mealTypeId = mealTypeId, mealName = mealName, entryDate = date,
                syncStatus = FoodEntry.SYNC_STATUS_PENDING_INSERT
            )
        }
        foodRepository.commitMultiAdd(copies)
    }

    /**
     * Copies [entries] directly into [member]'s diary on [targetDate] and [targetMealName], scaled by [scale].
     * Leaves the signed-in user's own entries untouched.
     */
    suspend fun copyEntriesToMember(
        member: FamilyMember,
        entries: List<FoodEntry>,
        targetDate: String,
        targetMealTypeId: String,
        targetMealName: String,
        scale: Float = 1f,
    ): ShareOutcome = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext ShareOutcome(member, 100, 0, "Nothing to copy")
        val cleanDate = if (targetDate.contains("T")) targetDate.substringBefore("T") else targetDate
        val cleanMealName = targetMealName.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val prepared = entries.map { entry ->
            com.bytelog.app.data.repository.CopyAmount.scaled(entry, scale).copy(
                id = UUID.randomUUID().toString(),
                entryTime = null,
                entryDate = cleanDate,
                mealTypeId = targetMealTypeId,
                mealName = cleanMealName,
                createdAt = clock(),
            )
        }
        backend.sendMeal(prepared, listOf(Share(member, 100))).firstOrNull()
            ?: ShareOutcome(member, 100, 0, "Couldn't reach ${member.displayName}'s diary")
    }

    companion object {
        /** How often family libraries are pulled in on their own. */
        const val LIBRARY_SYNC_MS = 30 * 60 * 1000L
    }
}
