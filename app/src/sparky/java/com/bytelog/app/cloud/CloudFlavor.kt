package com.bytelog.app.cloud

import android.content.Context

/** The self-hosted Sparky Fitness build: no Cor925 account, data lives on the user's own Sparky server. */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = NoopAccountManager
}
