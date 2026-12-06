package com.bytelog.app

/** The app's name as users see it: "Salt" in the Google Play build, "Nibl" in the Sparky build. */
object Brand {
    val APP: String get() = BuildConfig.APP_NAME

    /** True in the Sparky build (a Sparky Fitness server holds the data), false in the Google Play build. */
    val SERVER: Boolean get() = com.bytelog.app.cloud.CloudFlavor.HAS_SERVER

    /** User-facing text: [sparky] in the Sparky build, [play] in the Google Play build (no server, BYOK AI). */
    fun pick(sparky: String, play: String): String = if (SERVER) sparky else play

    /** Who answers in chat and quick commands. */
    val ASSISTANT: String get() = pick("Sparky", "$APP AI")
}
