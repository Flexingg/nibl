package com.bytelog.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.cloud.AccountManager
import com.bytelog.app.cloud.Cor925
import com.bytelog.app.cloud.SignInResult
import com.bytelog.app.cloud.sync.SyncBackend
import androidx.compose.ui.res.stringResource
import com.bytelog.app.R
import kotlinx.coroutines.launch

/**
 * Settings > Cor925 account (Google Play build): the same Google sign-in as Word and the other Cor925 apps, with
 * the privacy policy and account deletion reachable from inside the app as Google Play requires. While signed in,
 * [sync] mirrors the phone's data to the account; the card shows its state and offers "Sync now".
 */
@Composable
fun Cor925AccountCard(accounts: AccountManager, sync: SyncBackend? = null) {
    val appName = stringResource(R.string.app_name)
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val account by accounts.account.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    val summary = account?.let { it.email ?: it.displayName ?: "Signed in" } ?: "Not signed in"
    CollapsibleCard("Cor925 account", Icons.Default.AccountCircle, summary = summary) {
        val a = account
        if (a == null) {
            Text("One account for $appName, Word and every Cor925 app.", color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Sign-in is optional. Everything on this phone works without it. Signed in, your diary, foods, meals, " +
                    "water and weight are backed up to your account and kept the same on your other devices.",
                color = cs.onSurfaceVariant, fontSize = 13.sp
            )
            if (!accounts.isAvailable) {
                Text("Sign-in isn't available in this build yet.", color = cs.error, fontSize = 13.sp)
            }
            Button(
                onClick = {
                    busy = true; message = null
                    scope.launch {
                        message = when (val r = accounts.signInWithGoogle(context)) {
                            SignInResult.Success, SignInResult.Cancelled -> null
                            is SignInResult.Failed -> r.message
                        }
                        busy = false
                    }
                },
                enabled = accounts.isAvailable && !busy
            ) { Text(if (busy) "Signing in…" else "Sign in with Google") }
        } else {
            Text(a.displayName ?: a.email ?: "Signed in", color = cs.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            a.email?.let { Text(it, color = cs.onSurfaceVariant, fontSize = 13.sp) }
            if (sync != null && sync.isAvailable) SyncStatusRow(sync)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { scope.launch { accounts.signOut() } }) { Text("Sign out") }
                TextButton(onClick = { confirmDelete = true }) { Text("Delete account…", color = cs.error) }
            }
        }
        message?.let { Text(it, color = cs.error, fontSize = 13.sp) }
        Column(Modifier.fillMaxWidth()) {
            TextButton(onClick = { open(Cor925.PRIVACY_URL) }) { Text("Privacy policy") }
            TextButton(onClick = { open(Cor925.SITE_URL) }) { Text("cor925.com") }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete your Cor925 account?") },
            text = {
                Text(
                    "Deleting removes the account and the cloud data of every Cor925 app ($appName, Word, …). " +
                        "It opens cor925.com, where you confirm with the same Google account. Data kept only on this phone stays."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; open(accounts.deleteAccountUrl) }) { Text("Continue", color = cs.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SyncStatusRow(sync: SyncBackend) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val st by sync.status.collectAsState()
    val line = when {
        st.syncing -> "Syncing…"
        st.error != null -> "Couldn't sync: ${st.error}"
        st.lastSyncedAt != null -> "Last synced " + android.text.format.DateUtils.getRelativeTimeSpanString(
            st.lastSyncedAt!!, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS
        )
        else -> "Not synced yet"
    }
    Text(line, color = if (st.error != null && !st.syncing) cs.error else cs.onSurfaceVariant, fontSize = 13.sp)
    if (st.pending > 0) {
        Text(
            "${st.pending} change${if (st.pending == 1) "" else "s"} waiting to upload",
            color = cs.onSurfaceVariant, fontSize = 13.sp
        )
    }
    TextButton(onClick = { scope.launch { sync.syncNow() } }, enabled = !st.syncing) { Text("Sync now") }
}
