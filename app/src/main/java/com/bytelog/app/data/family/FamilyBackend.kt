package com.bytelog.app.data.family

import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.UserMacroGoals

/** Someone the signed-in user shares their own diary with ([canWrite]: they may also add food to it). */
data class FamilyShare(val email: String, val canWrite: Boolean)

/**
 * Opt-in Salt permissions on a shared Cor925 friendship (`users/{owner}/friends/{viewer}.grants.salt`).
 * All false by default so adding a friend on Word or Salt never exposes diary or food data until opted in.
 */
data class SaltFriendGrants(
    val family: Boolean = false,
    val viewDiary: Boolean = false,
    val editDiary: Boolean = false,
    val foods: Boolean = false,
    val splitMeals: Boolean = false,
) {
    /** Full family preset: family member who can view/edit diary, split meals, and use foods & recipes. */
    companion object {
        val ALL_FAMILY = SaltFriendGrants(family = true, viewDiary = true, editDiary = true, foods = true, splitMeals = true)
    }
}

/** A Cor925 friend shared across Word, Salt, and Gauntlet, with what I grant them and what they grant me. */
data class Cor925Friend(
    val uid: String,
    val displayName: String,
    val myGrants: SaltFriendGrants = SaltFriendGrants(),
    val theirGrants: SaltFriendGrants = SaltFriendGrants(),
)

/** An incoming Cor925 friend request (`friendRequests/{from}_{to}`). */
data class Cor925FriendRequest(
    val id: String,
    val fromUid: String,
    val fromName: String,
)

/**
 * Where family & shared Cor925 friends access lives: the Cor925 account (Firestore) in the Google Play build;
 * none in the open source build ([NoFamilyBackend]).
 */
interface FamilyBackend {
    /** True when the user grants access from this app ([myShares], [share], [unshare], Cor925 friends). */
    val managesShares: Boolean get() = false

    /** Short help for an empty family page: how someone gives the user access. */
    val howToJoin: String

    suspend fun badge(uid: String): FamilyBadge? = null
    suspend fun saveBadge(uid: String, badge: FamilyBadge): Result<Unit> = Result.failure(UnsupportedOperationException())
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

    // ---- Shared Cor925 Friends (same Firestore collections as Word & Gauntlet) ----
    suspend fun myFriendCode(): Result<String?> = Result.success(null)
    suspend fun friends(): Result<List<Cor925Friend>> = Result.success(emptyList())
    suspend fun incomingRequests(): Result<List<Cor925FriendRequest>> = Result.success(emptyList())
    suspend fun sendFriendRequest(code: String): Result<Unit> = Result.failure(UnsupportedOperationException())
    suspend fun acceptFriendRequest(request: Cor925FriendRequest): Result<Unit> = Result.failure(UnsupportedOperationException())
    suspend fun declineFriendRequest(request: Cor925FriendRequest): Result<Unit> = Result.failure(UnsupportedOperationException())
    suspend fun updateSaltGrants(friendUid: String, grants: SaltFriendGrants): Result<Unit> = Result.failure(UnsupportedOperationException())
    suspend fun removeFriend(friendUid: String): Result<Unit> = Result.failure(UnsupportedOperationException())
    suspend fun sharedFoods(member: FamilyMember): Result<List<FoodItem>> = Result.success(emptyList())
    /** Their saved recipes & meal templates (when they let the user use their foods). */
    suspend fun sharedTemplates(member: FamilyMember): Result<List<com.bytelog.app.data.local.model.MealTemplate>> = Result.success(emptyList())
    suspend fun deleteMemberEntry(member: FamilyMember, entryId: String): Result<Unit> = Result.failure(UnsupportedOperationException())
}
