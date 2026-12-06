package com.bytelog.app.cloud

import android.content.Context
import com.bytelog.app.cloud.sync.NoopSyncBackend
import com.bytelog.app.cloud.sync.SettingsSync
import com.bytelog.app.cloud.sync.SyncBackend
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.remote.Remotes
import com.bytelog.app.data.remote.SparkyApiClient

/** The self-hosted Sparky Fitness build: no Cor925 account, data lives on the user's own Sparky server. */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = NoopAccountManager

    const val HAS_SERVER = true

    /** Every area talks to the user's Sparky server, as before. */
    fun remotes(
        context: Context, sparky: SparkyApiClient, db: () -> ByteLogDatabase,
        ai: suspend () -> com.bytelog.app.research.LlmProvider?,
    ): Remotes = Remotes.sparky(sparky)

    /** No cloud mirror: the Sparky server holds the data. */
    const val SYNC_TRIGGERS = false

    fun syncBackend(context: Context, accounts: AccountManager, db: () -> ByteLogDatabase, settings: () -> SettingsSync?): SyncBackend =
        NoopSyncBackend

    /** Family Access on the Sparky server. */
    fun familyBackend(accounts: AccountManager, sparky: SparkyApiClient, foods: com.bytelog.app.data.repository.FoodRepository): com.bytelog.app.data.family.FamilyBackend =
        com.bytelog.app.data.family.SparkyFamilyBackend(sparky, foods)
}
