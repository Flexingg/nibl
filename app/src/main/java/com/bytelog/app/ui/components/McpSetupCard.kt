package com.bytelog.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.cloud.AccountManager
import java.security.SecureRandom

private const val MCP_PREFS = "salt_mcp_setup"
private const val KEY_TOKEN = "mcp_token"
private const val KEY_URL = "mcp_url"

private fun generateMcpToken(): String {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
}

/**
 * In-app helper for Option B (Remote Streamable HTTP MCP on Cloud Run) so Claude.ai, ChatGPT, and Gemini can read and
 * write Salt recipes, meal plans, foods, and diary entries via Cor925 Firestore.
 */
@Composable
fun McpSetupCard(
    accountManager: AccountManager?,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val cs = MaterialTheme.colorScheme
    val prefs = remember { context.getSharedPreferences(MCP_PREFS, Context.MODE_PRIVATE) }

    val accountState = accountManager?.account?.collectAsState()
    val uid = accountState?.value?.uid

    var token by remember {
        mutableStateOf(
            prefs.getString(KEY_TOKEN, null)?.takeIf { it.length >= 32 } ?: generateMcpToken().also {
                prefs.edit().putString(KEY_TOKEN, it).apply()
            }
        )
    }
    var deployedUrl by remember { mutableStateOf(prefs.getString(KEY_URL, "").orEmpty()) }

    fun copy(label: String, value: String) {
        clipboard.setText(AnnotatedString(value))
        onCopied("Copied $label")
    }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    val deployCommand = buildString {
        append("git clone https://github.com/Flexingg/cor925.git && cd cor925 && ")
        append("gcloud run deploy salt-mcp --source ./mcp-salt --project cor-1-9-25 --region us-central1 --allow-unauthenticated ")
        append("--set-env-vars \"SALT_UID=${uid ?: "YOUR_FIREBASE_UID"},SALT_MCP_TOKEN=$token\"")
    }

    val normalizedEndpoint = deployedUrl.trim().trimEnd('/').let { base ->
        if (base.isEmpty()) "" else if (base.endsWith("/mcp")) base else "$base/mcp"
    }

    CollapsibleCard(
        title = "External AI (MCP)",
        icon = Icons.Default.Hub,
        modifier = modifier,
        summary = if (normalizedEndpoint.isNotEmpty()) "Endpoint saved · ready for Claude / ChatGPT / Gemini" else "Connect Claude.ai, ChatGPT & Gemini via Cloud Run",
        spacing = 10.dp
    ) {
        Text(
            "Deploy Salt's Firestore-backed MCP server to Cloud Run so Claude.ai, ChatGPT, and Gemini can create recipes, meal plans, and log food straight to your phone.",
            color = cs.onSurfaceVariant,
            fontSize = 12.sp
        )

        // 1. Firebase UID
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cs.surfaceContainerHigh)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("YOUR SALT_UID (FIREBASE)", color = cs.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                Text(
                    uid ?: "Sign in to Cor925 Account above to auto-fill",
                    color = if (uid != null) cs.onSurface else cs.error,
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (uid != null) {
                IconButton(onClick = { copy("SALT_UID", uid) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy UID", modifier = Modifier.size(18.dp))
                }
            }
        }

        // 2. Random Bearer Token Generator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cs.surfaceContainerHigh)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("MCP SECRET TOKEN", color = cs.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                Text(
                    token,
                    color = cs.primary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = {
                val fresh = generateMcpToken()
                token = fresh
                prefs.edit().putString(KEY_TOKEN, fresh).apply()
                onCopied("Generated new MCP secret token")
            }) {
                Icon(Icons.Default.Refresh, contentDescription = "Regenerate token", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { copy("Bearer header", "Bearer $token") }) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy Bearer header", modifier = Modifier.size(18.dp))
            }
        }

        // 3. One-tap Cloud Run Deploy Command
        Button(
            onClick = { copy("Cloud Run deploy command", deployCommand) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary)
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Copy Cloud Run Deploy Command", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }

        // 4. Optional saved Cloud Run URL for easy connector copy
        OutlinedTextField(
            value = deployedUrl,
            onValueChange = {
                deployedUrl = it
                prefs.edit().putString(KEY_URL, it.trim()).apply()
            },
            label = { Text("Deployed Cloud Run URL (optional)") },
            placeholder = { Text("https://salt-mcp-xxxxx-uc.a.run.app") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (normalizedEndpoint.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { copy("MCP endpoint URL", normalizedEndpoint) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Copy /mcp URL", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { copy("Authorization header", "Authorization: Bearer $token") },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Copy Auth Header", fontSize = 12.sp)
                }
            }
        }

        // 5. Direct Quick Links
        Spacer(Modifier.height(2.dp))
        Text("QUICK LINKS", color = cs.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { openUrl("https://shell.cloud.google.com/?project=cor-1-9-25&show=terminal") },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Cloud Shell", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { openUrl("https://console.cloud.google.com/run?project=cor-1-9-25") },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Cloud Run", fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { openUrl("https://claude.ai/settings/connectors") },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Claude.ai MCP", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { openUrl("https://github.com/Flexingg/cor925/tree/main/mcp-salt") },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("MCP Guide", fontSize = 12.sp)
            }
        }
    }
}
