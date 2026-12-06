package com.bytelog.app.cloud

import android.content.Context
import com.bytelog.app.cloud.sync.NoopSyncBackend
import com.bytelog.app.cloud.sync.SettingsSync
import com.bytelog.app.cloud.sync.SyncBackend
import com.bytelog.app.data.local.db.ByteLogDatabase

/**
 * The open-source build (GitHub releases): no account, no server and no Google services. Room on the phone holds
 * everything, as in the Google Play build when signed out.
 */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = NoopAccountManager

    /** No cloud mirror. */
    const val SYNC_TRIGGERS = false

    fun syncBackend(context: Context, accounts: AccountManager, db: () -> ByteLogDatabase, settings: () -> SettingsSync?): SyncBackend =
        NoopSyncBackend

    /** Family sharing needs the Cor925 account, which this build doesn't have. */
    fun familyBackend(accounts: AccountManager): com.bytelog.app.data.family.FamilyBackend =
        com.bytelog.app.data.family.NoFamilyBackend
}
