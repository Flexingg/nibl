package com.bytelog.app.cloud

import android.content.Context
import com.bytelog.app.data.remote.Remotes
import com.bytelog.app.data.remote.SparkyApiClient

/**
 * The Google Play build (Salt): the Cor925 account (Firebase Auth) in project `cor-1-9-25`, and no server. Room
 * holds everything; the Cor925 account mirrors it to Firestore.
 */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = PlayAccountManager(context.applicationContext)

    /** No Sparky server: every write is final in Room. [sparky] is never called. */
    fun remotes(context: Context, sparky: SparkyApiClient): Remotes = Remotes.none()
}
