package com.bytelog.app.cloud

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Cor925: the one account shared by every Cor925 app (Word, Salt, ...). It is a Firebase Auth user in the shared
 * project `cor-1-9-25`; each app keeps its data under `users/{uid}/apps/{app}` in Firestore (see docs/cor925.md).
 *
 * Flavor-neutral: the `play` flavor provides a Firebase + Credential Manager [AccountManager], the `sparky` flavor
 * (self-hosted Sparky Fitness) [NoopAccountManager]. Both come from `CloudFlavor.accountManager` in their source set.
 */
object Cor925 {
    /** The `apps.{key}` flag on `users/{uid}` and the `users/{uid}/apps/{key}` namespace. */
    const val APP_KEY = "salt"

    const val SITE_URL = "https://cor925.com"
    const val APP_URL = "https://salt.cor925.com"
    const val PRIVACY_URL = "https://cor925.com/salt/privacy"
    const val DELETE_ACCOUNT_URL = "https://cor925.com/delete-account"
    const val SUPPORT_EMAIL = "support@cor925.com"
}

/** The signed-in Cor925 account. */
data class Account(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
)

sealed interface SignInResult {
    data object Success : SignInResult
    data object Cancelled : SignInResult
    data class Failed(val message: String) : SignInResult
}

/** Sign-in state and actions for the Cor925 account. */
interface AccountManager {
    /** False when this build has no Cor925 account (the self-hosted Sparky build), or it isn't configured yet. */
    val isAvailable: Boolean

    /** The signed-in account, or null. */
    val account: StateFlow<Account?>

    /** Starts following the sign-in state. Called once from Application.onCreate; cheap, never blocks. */
    fun start() = Unit

    /** Shows the Google account chooser over [activityContext] and signs in to the Cor925 account. */
    suspend fun signInWithGoogle(activityContext: Context): SignInResult

    /** Signs out. Data on the phone stays. */
    suspend fun signOut()

    /** Where the user deletes the account and its cloud data (Play requires it to be reachable from the app). */
    val deleteAccountUrl: String get() = Cor925.DELETE_ACCOUNT_URL
}

object NoopAccountManager : AccountManager {
    override val isAvailable = false
    override val account: StateFlow<Account?> = MutableStateFlow(null)
    override suspend fun signInWithGoogle(activityContext: Context): SignInResult =
        SignInResult.Failed("Cor925 accounts are not part of this build")
    override suspend fun signOut() = Unit
}
