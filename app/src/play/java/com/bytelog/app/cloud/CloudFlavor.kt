package com.bytelog.app.cloud

import android.content.Context
import com.bytelog.app.cloud.sync.SettingsSync
import com.bytelog.app.cloud.sync.SyncBackend
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.caffeine.LocalCaffeine
import com.bytelog.app.data.fasting.LocalFasting
import com.bytelog.app.data.remote.Remotes
import com.bytelog.app.data.remote.SparkyApiClient

/**
 * The Google Play build (Salt): the Cor925 account (Firebase Auth) in project `cor-1-9-25`, and no server. Room
 * holds everything; the Cor925 account mirrors it to Firestore.
 */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = PlayAccountManager(context.applicationContext)

    /** No Sparky server: every write is final in Room. */
    const val HAS_SERVER = false

    /** No Sparky server: every write is final in Room, fasting and caffeine included. [sparky] is never called. */
    fun remotes(
        context: Context, sparky: SparkyApiClient, db: () -> ByteLogDatabase,
        ai: suspend () -> com.bytelog.app.research.LlmProvider?,
    ): Remotes = Remotes.none(
        // The AI features use the user's own model and key (Settings > Research assistant)
        diary = com.bytelog.app.research.ByokDiaryAi(com.bytelog.app.data.remote.NoServerDiary, ai),
        search = com.bytelog.app.data.remote.DirectFoodSearch(
            com.bytelog.app.BuildConfig.USDA_API_KEY, userAgent = "Salt/${com.bytelog.app.BuildConfig.VERSION_NAME} (Android; https://cor925.com)"
        ),
        fasting = LocalFasting(db().fastDao(), db().userPrefDao()),
        caffeine = LocalCaffeine(db().foodEntryDao(), db().userPrefDao()),
    )

    /** Room is mirrored to Firestore under the signed-in Cor925 account. */
    const val SYNC_TRIGGERS = true

    fun syncBackend(context: Context, accounts: AccountManager, db: () -> ByteLogDatabase, settings: () -> SettingsSync?): SyncBackend =
        PlaySyncBackend(context.applicationContext, accounts, db, settings)

    /** Family sharing through the Cor925 account (Firestore). [sparky] is never called. */
    fun familyBackend(accounts: AccountManager, sparky: SparkyApiClient, foods: com.bytelog.app.data.repository.FoodRepository): com.bytelog.app.data.family.FamilyBackend =
        FirestoreFamilyBackend(accounts)
}
