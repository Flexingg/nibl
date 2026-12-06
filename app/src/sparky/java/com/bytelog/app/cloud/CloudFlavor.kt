package com.bytelog.app.cloud

import android.content.Context
import com.bytelog.app.data.remote.Remotes
import com.bytelog.app.data.remote.SparkyApiClient

/** The self-hosted Sparky Fitness build: no Cor925 account, data lives on the user's own Sparky server. */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = NoopAccountManager

    /** Every area talks to the user's Sparky server, as before. */
    fun remotes(context: Context, sparky: SparkyApiClient): Remotes = Remotes.sparky(sparky)
}
