package com.bytelog.app.cloud

import com.bytelog.app.data.family.FamilyBackend
import com.bytelog.app.data.family.FamilyShare
import com.bytelog.app.data.family.FamilySplit
import com.bytelog.app.data.family.Share
import com.bytelog.app.data.family.ShareOutcome
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.remote.UserMacroGoals
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.Date
import java.util.UUID

/**
 * Family sharing over the Cor925 account (Google Play build). The owner of a diary lists who may see it:
 * `users/{owner}/apps/salt/family/{email}` = `{ email, canWrite, ownerUid, ownerName, ownerEmail, updated }`, the
 * document id being the person's email in lower case. The people it is shared with find those documents with a
 * collection-group query on `email`, and the Firestore rules (cor925 repo) let them read the owner's `entries` and
 * settings document, and add entries when `canWrite` is true. What they add reaches the owner through the normal sync.
 */
internal class FirestoreFamilyBackend(
    private val accounts: AccountManager,
    private val firestore: () -> FirebaseFirestore = { PlayFirebase.firestore },
) : FamilyBackend {
    override val managesShares = true
    override val howToJoin = "Family members appear here once they share their Salt diary with your email " +
        "(Family › Share my diary). Share yours the same way: they then see your day and can send you meals."

    private fun me() = accounts.account.value ?: throw IllegalStateException("Sign in to your Cor925 account (Settings) to use Family")

    private fun appDoc(uid: String): DocumentReference =
        firestore().collection("users").document(uid).collection("apps").document(Cor925.APP_KEY)

    private suspend fun <T> io(block: suspend () -> T): Result<T> = runCatching {
        if (!accounts.isAvailable) throw IllegalStateException("Cor925 accounts aren't set up in this build yet")
        withTimeout(TIMEOUT_MS) { block() }
    }

    override suspend fun members(): Result<List<FamilyMember>> = io {
        val email = me().email?.lowercase() ?: throw IllegalStateException("Your account has no email address")
        firestore().collectionGroup(FAMILY).whereEqualTo("email", email).get().await().documents
            .filter { it.getBoolean("deleted") != true }
            .mapNotNull { d ->
                val owner = d.getString("ownerUid") ?: d.reference.parent.parent?.parent?.parent?.id ?: return@mapNotNull null
                val canWrite = d.getBoolean("canWrite") == true
                FamilyMember(
                    userId = owner,
                    name = d.getString("ownerName").orEmpty(),
                    email = d.getString("ownerEmail"),
                    permissions = mapOf("can_manage_diary" to canWrite, "can_view_reports" to true),
                )
            }
            .distinctBy { it.userId }
            .sortedBy { it.displayName.lowercase() }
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
        if (!member.canWriteDiary) return@mapNotNull ShareOutcome(member, share.percent, 0, "${member.displayName} hasn't allowed you to add to their diary")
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

    companion object {
        const val FAMILY = "family"
        private const val TIMEOUT_MS = 20_000L
        private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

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
    }
}
