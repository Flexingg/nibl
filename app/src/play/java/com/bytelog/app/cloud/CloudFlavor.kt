package com.bytelog.app.cloud

import android.content.Context

/** The Google Play build: the Cor925 account (Firebase Auth) in project `cor-1-9-25`. */
object CloudFlavor {
    fun accountManager(context: Context): AccountManager = PlayAccountManager(context.applicationContext)
}
