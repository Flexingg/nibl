package com.bytelog.app.data.family

import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.UserMacroGoals

/** Builds without the Cor925 account (the open-source build): family sharing needs the account, so it is off. */
object NoFamilyBackend : FamilyBackend {
    private const val WHY = "Family sharing needs the Cor925 account, which is only in the Google Play build of Salt"

    override val howToJoin = "$WHY."
    override suspend fun members(): Result<List<FamilyMember>> = Result.success(emptyList())
    override suspend fun entries(member: FamilyMember, date: String): Result<List<FoodEntry>> = Result.failure(UnsupportedOperationException(WHY))
    override suspend fun goals(member: FamilyMember, date: String): Result<UserMacroGoals?> = Result.success(null)
    override suspend fun sendMeal(entries: List<FoodEntry>, shares: List<Share>): List<ShareOutcome> =
        shares.map { ShareOutcome(it.member, it.percent, 0, WHY) }
}
