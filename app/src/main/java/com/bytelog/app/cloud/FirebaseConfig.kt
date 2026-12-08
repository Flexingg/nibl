package com.bytelog.app.cloud

/**
 * Firebase project `cor-1-9-25` (Cor925), the same project as Word, so one Google sign-in is one account across
 * every Cor925 app. These are public identifiers (they ship in every APK), so they are plain constants and no
 * google-services Gradle plugin is needed.
 */
internal object FirebaseConfig {
    const val PROJECT_ID = "cor-1-9-25"
    const val API_KEY = "AIzaSyD8ueK7mQ3ayu3yOiunLRHPOBoFy4qfmwc"
    const val STORAGE_BUCKET = "cor-1-9-25.firebasestorage.app"

    /**
     * The Android app `com.cor925.salt` in the Firebase project (Project settings > Your apps > App ID,
     * registered for Salt). An empty value makes sign-in show as not available rather than fail. See docs/cor925.md.
     */
    const val APP_ID = "1:83345790157:android:991a8c51100356ad208584"

    /** The project's web OAuth client (client_type 3): the `serverClientId` of Sign in with Google. Shared with Word. */
    const val WEB_CLIENT_ID = "83345790157-6ogmjulner6bk7g85mu2q0h96h69fg4f.apps.googleusercontent.com"

    val isConfigured: Boolean get() = APP_ID.isNotBlank()
}
