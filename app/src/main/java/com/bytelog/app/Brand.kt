package com.bytelog.app

/** The app's name as users see it: "Salt" in the Google Play build, "${com.bytelog.app.Brand.APP}" in the Sparky build. */
object Brand {
    val APP: String get() = BuildConfig.APP_NAME
}
