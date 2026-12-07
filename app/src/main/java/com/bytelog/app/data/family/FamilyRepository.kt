package com.bytelog.app.data.family

import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.UserMacroGoals
import com.bytelog.app.data.repository.FoodRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    private val foodRepository: FoodRepository
) {
    val managesShares: Boolean get() = backend.managesShares
    val howToJoin: String get() = backend.howToJoin

    suspend fun members(): Result<List<FamilyMember>> = backend.members()

    /** A member's day: their entries and their goals. */
    suspend fun memberDay(member: FamilyMember, date: String): Result<MemberDay> = coroutineScope {
        val entries = async { backend.entries(member, date) }
        val goals = async { backend.goals(member, date) }
        entries.await().map { MemberDay(member, date, it, goals.await().getOrNull()) }
    }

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

    /** Imports a family member's custom foods into the signed-in user's local food library (when they granted `foods`). */
    suspend fun importMemberFoods(member: FamilyMember): Result<Int> = withContext(Dispatchers.IO) {
        backend.sharedFoods(member).map { foods ->
            var imported = 0
            for (f in foods) {
                foodRepository.rememberFood(f)
                imported++
            }
            imported
        }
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
}
