package com.bytelog.app.data.family

import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.UserMacroGoals

/** Someone the signed-in user shares their own diary with ([canWrite]: they may also add food to it). */
data class FamilyShare(val email: String, val canWrite: Boolean)

/**
 * Where family access lives: Sparky's Family Access in the Sparky build ([SparkyFamilyBackend]), the Cor925 account
 * (Firestore) in the Google Play build. A "member" is someone who shares their diary with the signed-in user.
 */
interface FamilyBackend {
    /** True when the user grants access from this app ([myShares], [share], [unshare]); Sparky does it on its site. */
    val managesShares: Boolean get() = false

    /** Short help for an empty family page: how someone gives the user access. */
    val howToJoin: String

    suspend fun members(): Result<List<FamilyMember>>
    suspend fun entries(member: FamilyMember, date: String): Result<List<FoodEntry>>
    suspend fun goals(member: FamilyMember, date: String): Result<UserMacroGoals?>

    /**
     * Sends [entries] (one meal of the signed-in user) to each person of [shares] that has a member, scaled to their
     * percent, into their diary on the same day and meal.
     */
    suspend fun sendMeal(entries: List<FoodEntry>, shares: List<Share>): List<ShareOutcome>

    suspend fun myShares(): Result<List<FamilyShare>> = Result.success(emptyList())
    suspend fun share(email: String, canWrite: Boolean): Result<Unit> = Result.failure(UnsupportedOperationException())
    suspend fun unshare(email: String): Result<Unit> = Result.failure(UnsupportedOperationException())
}
