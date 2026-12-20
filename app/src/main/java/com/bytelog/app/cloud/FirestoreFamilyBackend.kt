package com.bytelog.app.cloud

import com.bytelog.app.data.family.Cor925Friend
import com.bytelog.app.data.family.Cor925FriendRequest
import com.bytelog.app.data.family.FamilyBackend
import com.bytelog.app.data.family.FamilyShare
import com.bytelog.app.data.family.FamilySplit
import com.bytelog.app.data.family.SaltFriendGrants
import com.bytelog.app.data.family.Share
import com.bytelog.app.data.family.ShareOutcome
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.UserMacroGoals
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.security.SecureRandom
import java.util.Date
import java.util.UUID

/**
 * Family & shared Cor925 Friends over Firestore (Google Play build).
 *
 * Uses the exact same Cor925 Friends collections as Word & Gauntlet:
 * - `profiles/{uid}` (`displayName`, `photoURL`, `friendCode`, `updated`)
 * - `friendCodes/{code}` (`uid`, `created`)
 * - `friendRequests/{from}_{to}` (`from`, `to`, `fromName`, `fromPhoto`, `created`)
 * - `users/{uid}/friends/{fid}` (`since`, `name`, `photoURL`, `grants: { word?, gauntlet?, salt? }`)
 *
 * Also stays backwards-compatible with legacy email-based `users/{owner}/apps/salt/family/{email}` shares.
 */
internal class FirestoreFamilyBackend(
    private val accounts: AccountManager,
    private val firestore: () -> FirebaseFirestore = { PlayFirebase.firestore },
) : FamilyBackend {
    override val managesShares = true
    override val howToJoin = "Add friends with their Cor925 Friend Code (shared with Word!) or share by email below. " +
        "Each friend chooses what to share: view diary, edit diary, split meals, or use foods & recipes."

    private fun me() = accounts.account.value ?: throw IllegalStateException("Sign in to your Cor925 account (Settings) to use Friends & Family")

    private fun appDoc(uid: String): DocumentReference =
        firestore().collection("users").document(uid).collection("apps").document(Cor925.APP_KEY)

    private fun friendsCol(uid: String) =
        firestore().collection("users").document(uid).collection("friends")

    private suspend fun <T> io(block: suspend () -> T): Result<T> = runCatching {
        if (!accounts.isAvailable) throw IllegalStateException("Cor925 accounts aren't set up in this build yet")
        withTimeout(TIMEOUT_MS) { block() }
    }

    override suspend fun badge(uid: String) = io {
        val doc = appDoc(uid).get().await()
        doc.getLong("familyColor")?.let { com.bytelog.app.data.family.FamilyBadge.from(doc.getString("familyAvatar"), it) }
    }.getOrNull()

    override suspend fun saveBadge(uid: String, badge: com.bytelog.app.data.family.FamilyBadge) = io {
        check(me().uid == uid) { "Sign in again to save your profile" }
        appDoc(uid).set(mapOf("familyAvatar" to badge.avatar, "familyColor" to badge.color),
            com.google.firebase.firestore.SetOptions.merge()).await()
        Unit
    }

    override suspend fun members(): Result<List<FamilyMember>> = io {
        val current = me()
        val byUid = linkedMapOf<String, FamilyMember>()

        // 1. Legacy email-based family shares
        current.email?.lowercase()?.let { email ->
            runCatching {
                firestore().collectionGroup(FAMILY).whereEqualTo("email", email).get().await().documents
                    .filter { it.getBoolean("deleted") != true }
                    .forEach { d ->
                        val owner = d.getString("ownerUid") ?: d.reference.parent.parent?.parent?.parent?.id ?: return@forEach
                        val canWrite = d.getBoolean("canWrite") == true
                        byUid[owner] = FamilyMember(
                            userId = owner,
                            name = d.getString("ownerName").orEmpty(),
                            email = d.getString("ownerEmail"),
                            permissions = mapOf(
                                "can_manage_diary" to canWrite,
                                "can_view_reports" to true,
                                "can_use_foods" to true,
                                "is_family" to true,
                            ),
                        )
                    }
            }
        }

        // 2. Shared Cor925 Friends who granted Salt permissions (family, viewDiary, editDiary, splitMeals, foods)
        runCatching {
            val myFriends = friendsCol(current.uid).get().await().documents
            for (doc in myFriends) {
                val fid = doc.id
                val theirSide = runCatching { friendsCol(fid).document(current.uid).get().await() }.getOrNull()
                // Family means everything: their whole library, their diary, and logging food for them
                val theirGrants = (theirSide?.saltGrants() ?: SaltFriendGrants()).let { if (it.family) SaltFriendGrants.ALL_FAMILY else it }
                // A family flag I set before it meant everything (or set from Word / Gauntlet) is brought up to date
                val mine = doc.saltGrants()
                if (mine.family && mine != SaltFriendGrants.ALL_FAMILY) runCatching { writeSaltGrants(current.uid, fid, SaltFriendGrants.ALL_FAMILY) }
                if (theirGrants.family || theirGrants.viewDiary || theirGrants.editDiary || theirGrants.splitMeals || theirGrants.foods) {
                    val name = doc.getString("name").orEmpty().ifBlank {
                        runCatching { firestore().collection("profiles").document(fid).get().await().getString("displayName") }.getOrNull().orEmpty()
                    }
                    val existing = byUid[fid]
                    val canWrite = theirGrants.editDiary || theirGrants.splitMeals || (existing?.canWriteDiary == true)
                    val canView = theirGrants.viewDiary || theirGrants.editDiary || (existing?.canViewDiary == true)
                    byUid[fid] = FamilyMember(
                        userId = fid,
                        name = name.ifBlank { existing?.name.orEmpty() },
                        email = existing?.email,
                        permissions = mapOf(
                            "can_manage_diary" to canWrite,
                            "can_view_reports" to canView,
                            "can_edit_diary" to theirGrants.editDiary,
                            "can_use_foods" to theirGrants.foods,
                            "is_family" to (theirGrants.family || (existing?.permissions?.get("is_family") == true)),
                            "can_split_meals" to (theirGrants.splitMeals || theirGrants.editDiary),
                        ),
                    )
                }
            }
        }

        byUid.values.sortedBy { it.displayName.lowercase() }
    }

    override suspend fun entries(member: FamilyMember, date: String): Result<List<FoodEntry>> = io {
        appDoc(member.userId).collection("entries").whereEqualTo("entryDate", date).get().await().documents
            .filter { it.getBoolean("deleted") != true }
            .mapNotNull { it.toEntry() }
            .sortedBy { it.createdAt }
    }

    override suspend fun goals(member: FamilyMember, date: String): Result<UserMacroGoals?> = io {
        val snap = appDoc(member.userId).get().await()
        @Suppress("UNCHECKED_CAST")
        val values = ((snap.get("settings") as? Map<String, Any?>)?.get("goals") as? Map<String, Any?>)?.get("values") as? Map<String, Any?>
        fun f(k: String) = (values?.get(k) as? Number)?.toFloat()
        val kcal = f("target_calories") ?: return@io null
        UserMacroGoals(
            calories = kcal, protein = f("target_protein") ?: 0f, carbs = f("target_carbs") ?: 0f, fat = f("target_fat") ?: 0f,
            waterGoalMl = (f("target_water_oz") ?: 64f) * 29.5735f,
        )
    }

    override suspend fun sendMeal(entries: List<FoodEntry>, shares: List<Share>): List<ShareOutcome> = shares.mapNotNull { share ->
        val member = share.member ?: return@mapNotNull null
        if (!member.canWriteDiary) return@mapNotNull ShareOutcome(member, share.percent, 0, "${member.displayName} hasn't allowed you to split or add meals")
        val sent = io {
            val col = appDoc(member.userId).collection("entries")
            val batch = firestore().batch()
            for (e in entries) {
                val scaled = FamilySplit.scale(e, share.percent)
                val id = UUID.randomUUID().toString()
                batch.set(col.document(id), scaled.toFields() + mapOf(
                    "created" to Timestamp(Date()), "updated" to FieldValue.serverTimestamp(), "deleted" to false,
                ))
            }
            batch.commit().await()
            entries.size
        }
        ShareOutcome(member, share.percent, sent.getOrDefault(0), sent.exceptionOrNull()?.let { it.message ?: "Couldn't send" })
    }

    override suspend fun myShares(): Result<List<FamilyShare>> = io {
        appDoc(me().uid).collection(FAMILY).get().await().documents
            .filter { it.getBoolean("deleted") != true }
            .map { FamilyShare(it.getString("email") ?: it.id, it.getBoolean("canWrite") == true) }
            .sortedBy { it.email }
    }

    override suspend fun share(email: String, canWrite: Boolean): Result<Unit> = io {
        val me = me()
        val key = email.trim().lowercase()
        require(EMAIL.matches(key)) { "That doesn't look like an email address" }
        require(key != me.email?.lowercase()) { "That's your own email" }
        appDoc(me.uid).collection(FAMILY).document(key).set(mapOf(
            "email" to key, "canWrite" to canWrite, "ownerUid" to me.uid,
            "ownerName" to (me.displayName ?: ""), "ownerEmail" to (me.email ?: ""),
            "updated" to FieldValue.serverTimestamp(),
        )).await()
        Unit
    }

    override suspend fun unshare(email: String): Result<Unit> = io {
        appDoc(me().uid).collection(FAMILY).document(email.trim().lowercase()).delete().await()
        Unit
    }

    // ---- Shared Cor925 Friends (same collections & rules as Word) ----

    override suspend fun myFriendCode(): Result<String?> = io {
        val u = me()
        val profileRef = firestore().collection("profiles").document(u.uid)
        val snap = profileRef.get().await()
        val existing = snap.getString("friendCode")
        if (!existing.isNullOrBlank() && existing.length == 8) return@io existing

        // Generate an 8-character unambiguous code and publish profile + friendCodes/{code} atomically
        val code = generateFriendCode()
        val batch = firestore().batch()
        batch.set(
            profileRef,
            mapOf(
                "displayName" to (u.displayName ?: u.email?.substringBefore('@') ?: "Salt user"),
                "photoURL" to "",
                "friendCode" to code,
                "updated" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            firestore().collection("friendCodes").document(code),
            mapOf("uid" to u.uid, "created" to FieldValue.serverTimestamp()),
        )
        batch.commit().await()
        code
    }

    override suspend fun friends(): Result<List<Cor925Friend>> = io {
        val u = me()
        val docs = friendsCol(u.uid).get().await().documents
        docs.map { doc ->
            val fid = doc.id
            val theirSide = runCatching { friendsCol(fid).document(u.uid).get().await() }.getOrNull()
            Cor925Friend(
                uid = fid,
                displayName = doc.getString("name").orEmpty().ifBlank { fid.take(8) },
                myGrants = doc.saltGrants(),
                theirGrants = theirSide?.saltGrants() ?: SaltFriendGrants(),
            )
        }.sortedBy { it.displayName.lowercase() }
    }

    override suspend fun incomingRequests(): Result<List<Cor925FriendRequest>> = io {
        val u = me()
        firestore().collection("friendRequests")
            .whereEqualTo("to", u.uid)
            .get().await().documents
            .mapNotNull { d ->
                val from = d.getString("from") ?: return@mapNotNull null
                Cor925FriendRequest(
                    id = d.id,
                    fromUid = from,
                    fromName = d.getString("fromName").orEmpty().ifBlank { from.take(8) },
                )
            }
    }

    override suspend fun sendFriendRequest(code: String): Result<Unit> = io {
        val u = me()
        val clean = code.trim().uppercase()
        require(clean.length == 8) { "Friend codes are 8 characters (e.g. from Word or Salt)" }
        val codeDoc = firestore().collection("friendCodes").document(clean).get().await()
        val targetUid = codeDoc.getString("uid") ?: error("No Cor925 user found for code $clean")
        require(targetUid != u.uid) { "That's your own friend code" }
        val reqId = "${u.uid}_$targetUid"
        firestore().collection("friendRequests").document(reqId).set(
            mapOf(
                "from" to u.uid,
                "to" to targetUid,
                "fromName" to (u.displayName ?: u.email?.substringBefore('@') ?: "Friend"),
                "fromPhoto" to "",
                "created" to FieldValue.serverTimestamp(),
            ),
        ).await()
        Unit
    }

    override suspend fun acceptFriendRequest(request: Cor925FriendRequest): Result<Unit> = io {
        val u = me()
        val myName = u.displayName ?: u.email?.substringBefore('@') ?: "Friend"
        val now = Timestamp(Date())
        val emptyGrants = emptyMap<String, Any>()
        val batch = firestore().batch()
        batch.set(
            friendsCol(u.uid).document(request.fromUid),
            mapOf("since" to now, "name" to request.fromName, "photoURL" to "", "grants" to emptyGrants),
        )
        batch.set(
            friendsCol(request.fromUid).document(u.uid),
            mapOf("since" to now, "name" to myName, "photoURL" to "", "grants" to emptyGrants),
        )
        batch.delete(firestore().collection("friendRequests").document(request.id))
        batch.commit().await()
        Unit
    }

    override suspend fun declineFriendRequest(request: Cor925FriendRequest): Result<Unit> = io {
        firestore().collection("friendRequests").document(request.id).delete().await()
        Unit
    }

    override suspend fun updateSaltGrants(friendUid: String, grants: SaltFriendGrants): Result<Unit> = io {
        // Being in the family always carries every permission
        writeSaltGrants(me().uid, friendUid, if (grants.family) SaltFriendGrants.ALL_FAMILY else grants)
    }

    private suspend fun writeSaltGrants(myUid: String, friendUid: String, grants: SaltFriendGrants) {
        val docRef = friendsCol(myUid).document(friendUid)
        val snap = docRef.get().await()
        @Suppress("UNCHECKED_CAST")
        val existingGrants = (snap.get("grants") as? Map<String, Any?>)?.toMutableMap() ?: mutableMapOf()
        existingGrants["salt"] = mapOf(
            "family" to grants.family,
            "viewDiary" to grants.viewDiary,
            "editDiary" to grants.editDiary,
            "foods" to grants.foods,
            "splitMeals" to grants.splitMeals,
        )
        docRef.update("grants", existingGrants).await()
    }

    override suspend fun removeFriend(friendUid: String): Result<Unit> = io {
        val u = me()
        val batch = firestore().batch()
        batch.delete(friendsCol(u.uid).document(friendUid))
        batch.delete(friendsCol(friendUid).document(u.uid))
        batch.commit().await()
        Unit
    }

    override suspend fun sharedFoods(member: FamilyMember): Result<List<FoodItem>> = io {
        appDoc(member.userId).collection("foods").get().await().documents
            .filter { it.getBoolean("deleted") != true }
            .mapNotNull { it.toFoodItem() }
    }

    override suspend fun sharedTemplates(member: FamilyMember): Result<List<MealTemplate>> = io {
        appDoc(member.userId).collection("mealTemplates").get().await().documents
            .filter { it.getBoolean("deleted") != true }
            .mapNotNull { it.toTemplate() }
    }

    override suspend fun deleteMemberEntry(member: FamilyMember, entryId: String): Result<Unit> = io {
        appDoc(member.userId).collection("entries").document(entryId).update(
            mapOf("deleted" to true, "updated" to FieldValue.serverTimestamp()),
        ).await()
        Unit
    }

    companion object {
        const val FAMILY = "family"
        private const val TIMEOUT_MS = 20_000L
        private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
        private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val rng = SecureRandom()

        private fun generateFriendCode(): String =
            (1..8).map { CODE_ALPHABET[rng.nextInt(CODE_ALPHABET.length)] }.joinToString("")

        @Suppress("UNCHECKED_CAST")
        private fun DocumentSnapshot.saltGrants(): SaltFriendGrants {
            val grants = get("grants") as? Map<String, Any?> ?: return SaltFriendGrants()
            val s = grants["salt"] as? Map<String, Any?> ?: return SaltFriendGrants()
            return SaltFriendGrants(
                family = s["family"] == true,
                viewDiary = s["viewDiary"] == true,
                editDiary = s["editDiary"] == true,
                foods = s["foods"] == true,
                splitMeals = s["splitMeals"] == true,
            )
        }

        /** A diary entry as a document (the synced `entries` shape: Room column names, no local-only `syncStatus`). */
        fun FoodEntry.toFields(): Map<String, Any?> = mapOf(
            "foodId" to null, // their own foods differ: the entry stands on its own numbers
            "foodName" to foodName, "brandName" to brandName, "mealTypeId" to mealTypeId, "mealName" to mealName,
            "quantity" to quantity.toDouble(), "unit" to unit, "calories" to calories.toDouble(),
            "protein" to protein.toDouble(), "carbs" to carbs.toDouble(), "fat" to fat.toDouble(),
            "entryDate" to entryDate, "entryTime" to entryTime, "createdAt" to System.currentTimeMillis(),
            "source" to source, "sourceId" to sourceId, "caffeineMg" to caffeineMg?.toDouble(),
        ).filterValues { it != null }

        private fun DocumentSnapshot.toEntry(): FoodEntry? {
            fun f(k: String) = (get(k) as? Number)?.toFloat()
            return FoodEntry(
                id = id, foodId = getString("foodId"), foodName = getString("foodName") ?: return null,
                brandName = getString("brandName"), mealTypeId = getString("mealTypeId").orEmpty(),
                mealName = getString("mealName").orEmpty(), quantity = f("quantity") ?: 1f, unit = getString("unit") ?: "g",
                calories = f("calories") ?: 0f, protein = f("protein") ?: 0f, carbs = f("carbs") ?: 0f, fat = f("fat") ?: 0f,
                entryDate = getString("entryDate") ?: return null, entryTime = getString("entryTime"),
                syncStatus = FoodEntry.SYNC_STATUS_SYNCED, createdAt = getLong("createdAt") ?: 0L,
                source = getString("source"), sourceId = getString("sourceId"), caffeineMg = f("caffeineMg"),
            )
        }

        private fun DocumentSnapshot.toTemplate(): MealTemplate? {
            fun f(k: String) = (get(k) as? Number)?.toFloat()
            val name = getString("name") ?: return null
            return MealTemplate(
                id = id, name = name, description = getString("description"),
                servingSize = f("servingSize") ?: 1f, servingUnit = getString("servingUnit") ?: "serving",
                totalServings = f("totalServings") ?: 1f, calories = f("calories") ?: 0f, protein = f("protein") ?: 0f,
                carbs = f("carbs") ?: 0f, fat = f("fat") ?: 0f, foodsJson = getString("foodsJson") ?: "[]",
                createdAt = getString("createdAt"),
            )
        }

        private fun DocumentSnapshot.toFoodItem(): FoodItem? {
            fun f(k: String) = (get(k) as? Number)?.toFloat()
            val name = getString("name") ?: return null
            return FoodItem(
                id = id,
                name = name,
                brand = getString("brand"),
                barcode = getString("barcode"),
                servingSize = f("servingSize") ?: 100f,
                servingUnit = getString("servingUnit") ?: "g",
                calories = f("calories") ?: 0f,
                protein = f("protein") ?: 0f,
                carbs = f("carbs") ?: 0f,
                fat = f("fat") ?: 0f,
                fiber = f("fiber"),
            )
        }
    }
}
