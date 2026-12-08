package com.bytelog.app.cloud

import android.content.Context
import com.bytelog.app.cloud.sync.SettingsSync
import com.bytelog.app.cloud.sync.SyncBackend
import com.bytelog.app.data.local.db.ByteLogDatabase

/**
 * The Google Play build (Salt): the Cor925 account (Firebase Auth) in project `cor-1-9-25`, and no server. Room
 * holds everything; the Cor925 account mirrors it to Firestore.
 */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = PlayAccountManager(context.applicationContext)

    /** Room is mirrored to Firestore under the signed-in Cor925 account. */
    const val SYNC_TRIGGERS = true

    fun syncBackend(context: Context, accounts: AccountManager, db: () -> ByteLogDatabase, settings: () -> SettingsSync?): SyncBackend =
        PlaySyncBackend(context.applicationContext, accounts, db, settings)

    /** Family sharing through the Cor925 account (Firestore). */
    fun familyBackend(accounts: AccountManager): com.bytelog.app.data.family.FamilyBackend =
        FirestoreFamilyBackend(accounts)
}
