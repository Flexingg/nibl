package com.bytelog.app.ui.components

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import com.bytelog.app.ByteLogApplication
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.health.HealthConnectStore
import kotlinx.coroutines.launch

/**
 * Settings: write the diary's food and water to Health Connect.
 */
@Composable
fun HealthConnectCard(settings: SettingsRepository) {
    val context = LocalContext.current
    val app = context.applicationContext as? ByteLogApplication
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val enabled by settings.healthConnectWrite.collectAsState(initial = false)
    val available = remember { runCatching { HealthConnectStore.isAvailable(context) }.getOrDefault(false) }
    var granted by remember { mutableStateOf(false) }
    LaunchedEffect(available) { if (available) granted = runCatching { HealthConnectStore.hasPermissions(context) }.getOrDefault(false) }
    val status = app?.healthConnectSync?.status?.collectAsState()?.value
    val readFood by settings.healthConnectReadFood.collectAsState(initial = true)
    var canReadFood by remember { mutableStateOf(false) }
    LaunchedEffect(available) { if (available) canReadFood = HealthConnectStore.canReadFood(context) }
    val recent = app?.healthConnectFoodImport?.recent?.collectAsState()?.value
    val askRead = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { got ->
        canReadFood = HealthConnectStore.READ_FOOD in got
        if (canReadFood) scope.launch { settings.saveHealthConnectReadFood(true); app?.readOtherAppsFood(force = true) }
    }

    fun turnRead(on: Boolean) {
        when {
            !on -> scope.launch { settings.saveHealthConnectReadFood(false) }
            !available -> runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            !canReadFood -> askRead.launch(setOf(HealthConnectStore.READ_FOOD))
            else -> scope.launch { settings.saveHealthConnectReadFood(true); app?.readOtherAppsFood(force = true) }
        }
    }

    val askPermission = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { got ->
        granted = got.containsAll(HealthConnectStore.PERMISSIONS)
        if (granted) scope.launch { settings.saveHealthConnectWrite(true); app?.requestHealthSync(0) }
    }

    fun turn(on: Boolean) {
        if (!on) {
            scope.launch {
                settings.saveHealthConnectWrite(false)
                // Takes back what the app wrote
                app?.healthConnectSync?.removeAll()
            }
        } else if (!available) {
            val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))
            runCatching { context.startActivity(market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } else if (!granted) {
            askPermission.launch(HealthConnectStore.PERMISSIONS)
        } else scope.launch { settings.saveHealthConnectWrite(true); app?.requestHealthSync(0) }
    }

    CollapsibleCard("Health Connect", Icons.Default.FavoriteBorder,
        summary = when {
            !available -> "Not installed"
            enabled && granted && readFood && canReadFood -> "On · sharing and reading meals"
            enabled && granted -> "On · sharing food and water"
            readFood && canReadFood -> "Reading meals from other apps"
            else -> "Off"
        }, spacing = 8.dp) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { turn(!(enabled && granted)) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(16.dp)).background(cs.tertiaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.FavoriteBorder, contentDescription = null, tint = cs.onTertiaryContainer)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Health Connect", color = cs.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (available) "Write food and water to Health Connect" else "Install Health Connect to share food and water",
                    color = cs.onSurfaceVariant, fontSize = 13.sp
                )
            }
            Switch(checked = enabled && granted, onCheckedChange = { turn(it) })
        }
        Text(
            "${com.bytelog.app.Brand.APP} writes while it's open, a few seconds after the diary changes.",
            color = cs.onSurfaceVariant, fontSize = 12.sp
        )
        // Reading: meals other apps log, added to the diary
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { turnRead(!(readFood && canReadFood)) }.padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Add meals from other apps", color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Food that MyFitnessPal, Samsung Health or any other app logs in Health Connect shows up in your diary. " +
                        "Changes and deletes there follow here; entries you delete here stay deleted.",
                    color = cs.onSurfaceVariant, fontSize = 12.sp
                )
            }
            Switch(checked = readFood && canReadFood, onCheckedChange = { turnRead(it) })
        }
        if (readFood && canReadFood && recent != null) {
            val ago = DateUtils.getRelativeTimeSpanString(recent.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            val r = recent.result
            Text(
                when {
                    recent.error != null -> "Last check $ago: ${recent.error}"
                    r == null -> "Checked $ago"
                    r.imported + r.updated + r.removed == 0 -> "Checked $ago · nothing new from other apps"
                    else -> "Checked $ago · " + listOfNotNull(
                        r.imported.takeIf { it > 0 }?.let { "$it added" + (r.apps.takeIf { a -> a.isNotEmpty() }?.let { a -> " from ${a.joinToString(", ")}" } ?: "") },
                        r.updated.takeIf { it > 0 }?.let { "$it updated" },
                        r.removed.takeIf { it > 0 }?.let { "$it removed" },
                    ).joinToString(" · ")
                },
                color = if (recent.error != null) cs.error else cs.onSurfaceVariant, fontSize = 12.sp
            )
        }
        if (enabled && granted && status != null && status.lastRun > 0L) {
            val ago = DateUtils.getRelativeTimeSpanString(status.lastRun, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            Text(
                status.error?.let { "Last try $ago: $it" }
                    ?: "Written $ago · ${status.written} from ${com.bytelog.app.Brand.APP}",
                color = if (status.error != null) cs.error else cs.onSurfaceVariant, fontSize = 12.sp
            )
        }
    }
}
