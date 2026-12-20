package com.bytelog.app.testing

import com.bytelog.app.data.family.FamilyBackend
import com.bytelog.app.data.family.FamilySplit
import com.bytelog.app.data.family.Share
import com.bytelog.app.data.family.ShareOutcome
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.UserMacroGoals
import java.util.concurrent.CopyOnWriteArrayList

/** Family access held in memory: who shares with the user, their diaries, and what was sent to them. */
class FakeFamily(
    private val people: List<FamilyMember>,
    private val diaries: Map<String, List<FoodEntry>> = emptyMap(),
    private val goals: UserMacroGoals? = UserMacroGoals(2400f, 180f, 250f, 70f),
    /** Each member's food library and recipes, by user id. */
    private val libraries: Map<String, List<com.bytelog.app.data.local.model.FoodItem>> = emptyMap(),
    private val recipes: Map<String, List<com.bytelog.app.data.local.model.MealTemplate>> = emptyMap(),
) : FamilyBackend {
    /** How many times a member's library was read. */
    val libraryReads = java.util.concurrent.atomic.AtomicInteger()
    /** User id whose diary refuses what is sent. */
    @Volatile var refuseFor: String? = null
    /** Entries sent, by user id. */
    val sent = CopyOnWriteArrayList<Pair<String, FoodEntry>>()

    private val badges = mutableMapOf<String, com.bytelog.app.data.family.FamilyBadge>()
    override suspend fun badge(uid: String) = badges[uid]
    override suspend fun saveBadge(uid: String, badge: com.bytelog.app.data.family.FamilyBadge): Result<Unit> {
        badges[uid] = badge
        return Result.success(Unit)
    }

    override val howToJoin = "Ask them to share their diary with you."
    override suspend fun members() = Result.success(people)
    override suspend fun entries(member: FamilyMember, date: String) =
        Result.success(diaries[member.userId].orEmpty().filter { it.entryDate == date })
    override suspend fun goals(member: FamilyMember, date: String) = Result.success(goals)
    override suspend fun sendMeal(entries: List<FoodEntry>, shares: List<Share>): List<ShareOutcome> = shares.mapNotNull { share ->
        val m = share.member ?: return@mapNotNull null
        if (m.userId == refuseFor) return@mapNotNull ShareOutcome(m, share.percent, 0, "Forbidden: no diary access")
        entries.forEach { sent += m.userId to FamilySplit.scale(it, share.percent) }
        ShareOutcome(m, share.percent, entries.size, null)
    }

    override suspend fun sharedFoods(member: FamilyMember) =
        Result.success(libraries[member.userId].orEmpty()).also { libraryReads.incrementAndGet() }
    override suspend fun sharedTemplates(member: FamilyMember) = Result.success(recipes[member.userId].orEmpty())
}
