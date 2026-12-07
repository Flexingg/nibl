package com.bytelog.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.assistant.donkey.DonkeyBridgePrefs
import com.bytelog.app.assistant.ondevice.MediaPipeModel
import com.bytelog.app.assistant.ondevice.ModelReader
import com.bytelog.app.assistant.ondevice.NanoSupport
import com.bytelog.app.assistant.ondevice.OnDeviceModels
import com.bytelog.app.assistant.ondevice.OnDeviceModels.Choice
import com.bytelog.app.ui.recipes.Pill
import com.bytelog.app.ui.recipes.byteFieldColors
import com.bytelog.app.ui.theme.ByteCream
import com.bytelog.app.ui.theme.ByteCreamMuted
import com.bytelog.app.ui.theme.ByteTomato
import com.bytelog.app.ui.theme.MacroCarbs
import com.bytelog.app.ui.theme.MacroProtein
import kotlinx.coroutines.launch

/**
 * Settings card for Balaam's Donkey on-phone reading: rules only, Gemini Nano (built into some phones), or a model the
 * user downloads (Gemma, Qwen) or imports. Whatever it reads stays on the phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnDeviceModelCard(models: OnDeviceModels, modifier: Modifier = Modifier) {
    val state by models.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var nanoStatus by remember { mutableStateOf<NanoSupport.Status?>(null) }
    var nanoProgress by remember { mutableStateOf<Float?>(null) }
    var nanoMessage by remember { mutableStateOf<String?>(null) }
    var token by remember { mutableStateOf("") }
    var importMessage by remember { mutableStateOf<String?>(null) }
    var tryText by remember { mutableStateOf("") }
    var tryResult by remember { mutableStateOf<String?>(null) }
    var trying by remember { mutableStateOf(false) }
    var bridgeSharing by remember { mutableStateOf(DonkeyBridgePrefs.isSharingEnabled(context)) }

    LaunchedEffect(models.nano) { nanoStatus = models.nano?.status() }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            importMessage = "Copying…"
            importMessage = models.import(uri).fold({ "Imported $it" }, { it.message ?: "Couldn't import that file." })
        }
    }

    val summary = when (state.choice) {
        Choice.RULES -> "Rules only"
        Choice.NANO -> "Gemini Nano"
        Choice.FILE -> state.file?.substringBeforeLast('.') ?: "Model file"
    }
    CollapsibleCard("Balaam's Donkey — On-phone", DonkeyIcons.Donkey, modifier, summary = summary) {
        Text(
            "Simple requests like \"2 eggs and toast for breakfast\" are logged on this phone from foods you've logged before, " +
                "without a cloud AI provider. A model on the phone also understands looser wording. What it reads never leaves the phone; " +
                "anything it can't find goes to Balaam's Donkey Cloud if you've configured a key.",
            color = ByteCreamMuted, fontSize = 12.sp
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Rules only", MacroProtein, filled = state.choice == Choice.RULES) { models.choose(Choice.RULES) }
            if (models.nano != null) {
                Pill("Gemini Nano", MacroProtein, filled = state.choice == Choice.NANO) {
                    if (nanoStatus == NanoSupport.Status.AVAILABLE) models.choose(Choice.NANO)
                    else nanoMessage = "Gemini Nano isn't ready on this phone yet."
                }
            }
            if (state.installed.isNotEmpty()) {
                Pill("Downloaded model", MacroProtein, filled = state.choice == Choice.FILE) { models.choose(Choice.FILE, state.file) }
            }
        }

        // Gemini Nano (Google Play build)
        models.nano?.let { nano ->
            Text("Gemini Nano", color = ByteCream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            val line = when (nanoStatus) {
                null -> "Checking this phone…"
                NanoSupport.Status.AVAILABLE -> "Built into this phone and ready. No download needed."
                NanoSupport.Status.DOWNLOADABLE -> "This phone supports it. Android downloads it once (Wi-Fi recommended)."
                NanoSupport.Status.DOWNLOADING -> "Android is downloading it…"
                NanoSupport.Status.UNSUPPORTED -> "Not available on this phone. Download a model below instead."
            }
            Text(line, color = ByteCreamMuted, fontSize = 12.sp)
            if (nanoStatus == NanoSupport.Status.DOWNLOADABLE || nanoStatus == NanoSupport.Status.DOWNLOADING) {
                Pill(if (nanoProgress != null) "Downloading…" else "Get Gemini Nano", ByteTomato, filled = true) {
                    if (nanoProgress != null) return@Pill
                    nanoProgress = 0f
                    scope.launch {
                        runCatching { nano.download().collect { nanoProgress = it ?: nanoProgress } }
                            .onFailure { nanoMessage = it.message ?: "The download failed." }
                        nanoProgress = null
                        nanoStatus = nano.status()
                        if (nanoStatus == NanoSupport.Status.AVAILABLE) models.choose(Choice.NANO)
                    }
                }
                nanoProgress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
            }
            nanoMessage?.let { Text(it, color = ByteTomato, fontSize = 12.sp) }
        }

        // Downloadable models
        Text("Download a model", color = ByteCream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        if (!MediaPipeModel.supported()) {
            Text("Downloaded models need a 64-bit ARM phone.", color = ByteTomato, fontSize = 12.sp)
        }
        state.download?.let { d ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    d.error != null -> {
                        Text("${d.title}: ${d.error}", color = ByteTomato, fontSize = 12.sp)
                        Pill("OK", MacroCarbs) { models.dismissDownload() }
                    }
                    d.done -> {
                        Text("${d.title} is ready and in use.", color = MacroProtein, fontSize = 12.sp)
                        Pill("OK", MacroCarbs) { models.dismissDownload() }
                    }
                    else -> {
                        Text("Downloading ${d.title}… ${d.fraction?.let { "${(it * 100).toInt()}%" } ?: ""}", color = ByteCream, fontSize = 12.sp)
                        if (d.fraction != null) LinearProgressIndicator(progress = { d.fraction }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Pill("Cancel", MacroCarbs) { models.cancelDownload() }
                    }
                }
            }
        }
        OnDeviceModels.OFFERS.forEach { offer ->
            val have = offer.fileName in state.installed
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${offer.title} · ${offer.sizeMb} MB", color = ByteCream, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(offer.description, color = ByteCreamMuted, fontSize = 12.sp)
                if (offer.needsToken && !have) {
                    OutlinedTextField(
                        value = token, onValueChange = { token = it.trim() },
                        label = { Text("Hugging Face access token") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = byteFieldColors(), modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        have && state.choice == Choice.FILE && state.file == offer.fileName -> Text("In use", color = MacroProtein, fontSize = 12.sp)
                        have -> Pill("Use", MacroProtein, filled = true) { models.choose(Choice.FILE, offer.fileName) }
                        else -> Pill("Download", ByteTomato, filled = !offer.needsToken || token.isNotBlank()) {
                            if (state.download == null || state.download?.error != null || state.download?.done == true) {
                                models.dismissDownload(); models.download(offer, token.takeIf { offer.needsToken })
                            }
                        }
                    }
                    if (have) Pill("Delete", MacroCarbs) { models.delete(offer.fileName) }
                    Pill("Model page", MacroCarbs) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(offer.page))) }
                    }
                }
            }
        }

        // Model files the user brought (or older downloads)
        val others = state.installed.filter { name -> OnDeviceModels.OFFERS.none { it.fileName == name } }
        others.forEach { name ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = ByteCream, fontSize = 12.sp, modifier = Modifier.weight(1f))
                if (state.choice == Choice.FILE && state.file == name) Text("In use", color = MacroProtein, fontSize = 12.sp)
                else Pill("Use", MacroProtein, filled = true) { models.choose(Choice.FILE, name) }
                Pill("Delete", MacroCarbs) { models.delete(name) }
            }
        }
        Pill("Import a .task model file", MacroCarbs) { importer.launch(arrayOf("*/*")) }
        importMessage?.let { Text(it, color = ByteCreamMuted, fontSize = 12.sp) }

        // Try it
        Text("Try it", color = ByteCream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        OutlinedTextField(
            value = tryText, onValueChange = { tryText = it },
            label = { Text("e.g. grabbed a couple eggs and some toast this morning") },
            colors = byteFieldColors(), modifier = Modifier.fillMaxWidth()
        )
        Pill(if (trying) "Reading…" else "Read it", MacroProtein, filled = tryText.isNotBlank()) {
            if (trying || tryText.isBlank()) return@Pill
            trying = true
            scope.launch {
                val started = System.currentTimeMillis()
                val parsed = runCatching { ModelReader({ models.current() }).read(tryText) }
                val ms = System.currentTimeMillis() - started
                tryResult = parsed.fold(
                    onSuccess = { p ->
                        if (p == null) "Not a food log (it would go to the research assistant). ${ms} ms"
                        else buildString {
                            append(p.items.joinToString("\n") { i ->
                                "• " + listOfNotNull(i.quantity?.let { q -> if (q % 1.0 == 0.0) q.toInt().toString() else q.toString() }, i.unit, i.food).joinToString(" ")
                            })
                            p.meal?.let { append("\nMeal: $it") }
                            if (p.dayOffset == -1) append("\nYesterday")
                            append("\n$ms ms")
                        }
                    },
                    onFailure = { "The model failed: ${it.message}" }
                )
                trying = false
            }
        }
        tryResult?.let { Text(it, color = ByteCream, fontSize = 12.sp) }

        // Cross-app Balaam's Donkey bridge
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Share summaries with other Cor925 apps", color = ByteCream, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Off by default. Lets Balaam's Donkey in Word, Coins, or Gauntlet read your daily macros and recent meals on this phone.",
                    color = ByteCreamMuted, fontSize = 11.sp
                )
            }
            Switch(
                checked = bridgeSharing,
                onCheckedChange = {
                    bridgeSharing = it
                    DonkeyBridgePrefs.setSharingEnabled(context, it)
                },
                colors = SwitchDefaults.colors(checkedTrackColor = ByteTomato)
            )
        }
    }
}
