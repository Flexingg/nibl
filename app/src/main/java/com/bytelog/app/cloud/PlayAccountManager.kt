package com.bytelog.app.cloud

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestoreSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Lazy, single initialisation of Firebase from [FirebaseConfig]; nothing is touched until the first call. */
internal object PlayFirebase {
    private var app: FirebaseApp? = null
    lateinit var auth: FirebaseAuth
        private set
    lateinit var firestore: FirebaseFirestore
        private set

    @Synchronized
    fun init(context: Context) {
        if (app != null) return
        val options = FirebaseOptions.Builder()
            .setApplicationId(FirebaseConfig.APP_ID)
            .setApiKey(FirebaseConfig.API_KEY)
            .setProjectId(FirebaseConfig.PROJECT_ID)
            .setStorageBucket(FirebaseConfig.STORAGE_BUCKET)
            .build()
        val a = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context, options)!!
        auth = FirebaseAuth.getInstance(a)
        firestore = FirebaseFirestore.getInstance(a)
        // Offline persistence: reads and queued writes survive going offline and restarts.
        firestore.firestoreSettings = firestoreSettings { setLocalCacheSettings(PersistentCacheSettings.newBuilder().build()) }
        app = a
    }
}

/**
 * Sign in with Google through Credential Manager (`GetSignInWithGoogleOption`), exchanged for a Firebase credential,
 * exactly as Word does, so the same Google account is the same Cor925 user in both apps. On every sign-in the shared
 * `users/{uid}` profile is created or refreshed with `apps.salt = true` (same fields as Word writes).
 */
internal class PlayAccountManager(private val context: Context) : AccountManager {
    override val isAvailable: Boolean get() = FirebaseConfig.isConfigured
    private val _account = MutableStateFlow<Account?>(null)
    override val account: StateFlow<Account?> = _account
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    override fun start() {
        if (started || !isAvailable) return
        started = true
        scope.launch {
            runCatching { PlayFirebase.init(context) }.onFailure { Log.w(TAG, "Firebase init failed", it); return@launch }
            _account.value = PlayFirebase.auth.currentUser?.toAccount()
            PlayFirebase.auth.addAuthStateListener { auth ->
                val user = auth.currentUser
                _account.value = user?.toAccount()
                if (user != null) scope.launch { runCatching { ensureProfile(user) }.onFailure { Log.w(TAG, "profile", it) } }
            }
        }
    }

    override suspend fun signInWithGoogle(activityContext: Context): SignInResult {
        if (!isAvailable) return SignInResult.Failed("Cor925 sign-in isn't set up in this build yet")
        return withContext(Dispatchers.Main) {
            try {
                PlayFirebase.init(context)
                start()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(GetSignInWithGoogleOption.Builder(FirebaseConfig.WEB_CLIENT_ID).build())
                    .build()
                val cred = CredentialManager.create(activityContext).getCredential(activityContext, request).credential
                if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    PlayFirebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                    SignInResult.Success
                } else {
                    SignInResult.Failed("Unexpected credential type")
                }
            } catch (e: GetCredentialCancellationException) {
                SignInResult.Cancelled
            } catch (e: GetCredentialException) {
                SignInResult.Failed(e.message ?: "Sign-in failed")
            } catch (e: Exception) {
                SignInResult.Failed(e.message ?: "Sign-in failed")
            }
        }
    }

    override suspend fun signOut() {
        if (!isAvailable) return
        withContext(Dispatchers.IO) { PlayFirebase.init(context); PlayFirebase.auth.signOut() }
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }

    /** Creates `users/{uid}` (createdAt only on create) or refreshes the profile fields; sets `apps.salt = true`. */
    private suspend fun ensureProfile(user: FirebaseUser) {
        val ref = PlayFirebase.firestore.collection("users").document(user.uid)
        val fields = mapOf(
            "displayName" to (user.displayName ?: ""),
            "email" to (user.email ?: ""),
            "photoURL" to (user.photoUrl?.toString() ?: ""),
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "apps" to mapOf(Cor925.APP_KEY to true),
        )
        val exists = withTimeout(TIMEOUT_MS) { ref.get().await() }.exists()
        withTimeout(TIMEOUT_MS) {
            if (exists) ref.set(fields, SetOptions.merge()).await()
            else ref.set(fields + ("createdAt" to FieldValue.serverTimestamp())).await()
        }
    }

    private fun FirebaseUser.toAccount() = Account(uid, displayName, email, photoUrl?.toString())

    private companion object {
        const val TAG = "Cor925Account"
        const val TIMEOUT_MS = 60_000L
    }
}
