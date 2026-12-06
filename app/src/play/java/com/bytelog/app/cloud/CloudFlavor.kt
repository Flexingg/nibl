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
    fun remotes(context: Context, sparky: SparkyApiClient, db: () -> ByteLogDatabase): Remotes = Remotes.none(
        fasting = LocalFasting(db().fastDao(), db().userPrefDao()),
        caffeine = LocalCaffeine(db().foodEntryDao(), db().userPrefDao()),
    )

    /** Room is mirrored to Firestore under the signed-in Cor925 account. */
    const val SYNC_TRIGGERS = true

    fun syncBackend(context: Context, accounts: AccountManager, db: () -> ByteLogDatabase, settings: () -> SettingsSync?): SyncBackend =
        PlaySyncBackend(context.applicationContext, accounts, db, settings)
}
