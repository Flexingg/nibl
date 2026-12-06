package com.bytelog.app.data.family

import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.SparkyApiClient
import com.bytelog.app.data.remote.UserMacroGoals
import com.bytelog.app.data.remote.fetchFamilyMembers
import com.bytelog.app.data.repository.FoodRepository
import java.util.UUID

/** Family Access on the user's Sparky server (granted on Sparky's site, Settings › Family Access). */
class SparkyFamilyBackend(
    private val api: SparkyApiClient,
    private val foodRepository: FoodRepository,
) : FamilyBackend {
    override val howToJoin = "Family members appear here once they give you access in Sparky (Settings › Family Access). " +
        "Then you can see their day, copy their meals, and split meals with them."

    override suspend fun members(): Result<List<FamilyMember>> = api.fetchFamilyMembers()

    // Without the SparkyFitness app's Health Connect copies of food logged in Nibl (they'd count twice)
    override suspend fun entries(member: FamilyMember, date: String): Result<List<FoodEntry>> =
        api.fetchEntriesForDate(date, member.userId).map { com.bytelog.app.health.HealthConnectEcho.dropFoodEchoes(it) }

    override suspend fun goals(member: FamilyMember, date: String): Result<UserMacroGoals?> =
        api.fetchGoalsForDate(date, actingAs = member.userId).map { it }

    override suspend fun sendMeal(entries: List<FoodEntry>, shares: List<Share>): List<ShareOutcome> {
        // Link each item to a Sparky food once (not once per person), so nothing is created twice
        val links = entries.associate { it.id to foodRepository.sparkyLinkFor(it) }
        val mealName = entries.first().mealName
        val results = mutableListOf<ShareOutcome>()
        for (share in shares) {
            val member = share.member ?: continue
            val theirMealType = api.fetchMealTypes(actingAs = member.userId).getOrNull()
                ?.firstOrNull { it.name.trim().equals(mealName.trim(), ignoreCase = true) }?.id
            var sent = 0
            var error: String? = null
            for (entry in entries) {
                val link = links[entry.id]?.getOrNull()
                if (link == null) { error = links[entry.id]?.exceptionOrNull()?.message ?: "Couldn't prepare ${entry.foodName}"; break }
                val scaled = FamilySplit.scale(entry, share.percent).copy(
                    id = UUID.randomUUID().toString(),
                    foodId = link.first,
                    mealTypeId = theirMealType ?: "",         // blank: Sparky looks the meal up by its name
                    syncStatus = FoodEntry.SYNC_STATUS_SYNCED
                )
                val res = api.createFoodEntry(scaled, link.first, link.second, forUserId = member.userId)
                if (res.isFailure) { error = res.exceptionOrNull()?.message; break }
                sent++
            }
            results += ShareOutcome(member, share.percent, sent, error)
        }
        return results
    }
}
