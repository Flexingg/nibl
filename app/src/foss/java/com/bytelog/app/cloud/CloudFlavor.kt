package com.bytelog.app.cloud

import android.content.Context
import com.bytelog.app.cloud.sync.NoopSyncBackend
import com.bytelog.app.cloud.sync.SettingsSync
import com.bytelog.app.cloud.sync.SyncBackend
import com.bytelog.app.data.caffeine.LocalCaffeine
import com.bytelog.app.data.fasting.LocalFasting
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.remote.Remotes
import com.bytelog.app.data.remote.SparkyApiClient

/**
 * The open-source build (GitHub releases): no account, no server and no Google services. Room on the phone holds
 * everything, as in the Google Play build when signed out.
 */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = NoopAccountManager

    const val HAS_SERVER = false

    /** Every write is final in Room. Food search asks USDA and Open Food Facts directly; the AI uses the user's key. */
    fun remotes(
        context: Context, sparky: SparkyApiClient, db: () -> ByteLogDatabase,
        ai: suspend () -> com.bytelog.app.research.LlmProvider?,
    ): Remotes = Remotes.none(
        diary = com.bytelog.app.research.ByokDiaryAi(com.bytelog.app.data.remote.NoServerDiary, ai),
        search = com.bytelog.app.data.remote.DirectFoodSearch(
            com.bytelog.app.BuildConfig.USDA_API_KEY, userAgent = "Salt/${com.bytelog.app.BuildConfig.VERSION_NAME} (Android; https://github.com/Flexingg/nibl)"
        ),
        fasting = LocalFasting(db().fastDao(), db().userPrefDao()),
        caffeine = LocalCaffeine(db().foodEntryDao(), db().userPrefDao()),
    )

    /** No cloud mirror. */
    const val SYNC_TRIGGERS = false

    fun syncBackend(context: Context, accounts: AccountManager, db: () -> ByteLogDatabase, settings: () -> SettingsSync?): SyncBackend =
        NoopSyncBackend

    /** Family sharing needs the Cor925 account, which this build doesn't have. */
    fun familyBackend(accounts: AccountManager, sparky: SparkyApiClient, foods: com.bytelog.app.data.repository.FoodRepository): com.bytelog.app.data.family.FamilyBackend =
        com.bytelog.app.data.family.NoFamilyBackend
}
