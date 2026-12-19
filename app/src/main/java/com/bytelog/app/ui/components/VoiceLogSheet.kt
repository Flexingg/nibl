package com.bytelog.app.ui.components

import com.bytelog.app.ui.theme.FlowerShape
import com.bytelog.app.ui.theme.SaltSheet
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.bytelog.app.Brand
import com.bytelog.app.ByteLogApplication
import com.bytelog.app.assistant.QuickLogPlan
import com.bytelog.app.ui.recipes.byteFieldColors
import com.bytelog.app.ui.theme.ByteCream
import com.bytelog.app.ui.theme.ByteCreamMuted
import com.bytelog.app.ui.theme.ByteOnTomato
import com.bytelog.app.ui.theme.ByteSurfaceDark
import com.bytelog.app.ui.theme.ByteTomato
import com.bytelog.app.ui.theme.MacroProtein
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * Triggered by holding down the Diary FAB: records speech on-device and parses it with
 * Balaam's Donkey local AI (QuickLogRouter / OnDeviceModels) for one-tap logging.
 *
 * The user decides when they're done, never a pause: while [held] (finger still on the +) it records and sends on
 * release; a short hold leaves it recording until the stop button is tapped. The mic button starts and stops too.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceLogSheet(
    selectedDate: String,
    onDismiss: () -> Unit,
    onLogged: (String) -> Unit,
    onAskDonkey: (String) -> Unit,
    held: Boolean = false,
) {
    val context = LocalContext.current
    val app = context.applicationContext as? ByteLogApplication
    val scope = rememberCoroutineScope()

    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var listening by remember { mutableStateOf(false) }
    var parsing by remember { mutableStateOf(false) }
    var transcript by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var plan by remember { mutableStateOf<QuickLogPlan?>(null) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var session by remember { mutableStateOf<VoiceSession?>(null) }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }

    fun parseTranscript(spoken: String) {
        val clean = spoken.trim()
        if (clean.isBlank() || app == null) return
        parsing = true
        errorMsg = null
        scope.launch {
            val day = runCatching { LocalDate.parse(selectedDate.take(10)) }.getOrElse { LocalDate.now() }
            val result = runCatching { app.quickLogRouter.plan(clean, day, LocalTime.now()) }.getOrNull()
            parsing = false
            if (result != null && result.complete) {
                plan = result
            } else {
                // No exact / very close local match: immediately hand off to Claude with all its tools
                plan = null
                app.applicationScope.launch { app.chatRepository.sendMessage(clean) }
                onAskDonkey(clean)
            }
        }
    }

    /** One recognizer turn; the session starts another after each pause until the user stops. */
    fun turn(sr: SpeechRecognizer, t: VoiceSession.Turn): VoiceSession.Handle {
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                // Silence, nothing recognised or a busy recognizer: just listen again. Anything else ends it.
                val again = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                t.failed(fatal = !again)
            }
            override fun onResults(results: Bundle?) {
                t.finished(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { t.partial(it) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            // Ask for long pauses; where the recognizer ignores this, the session simply listens again
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 15_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 15_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60_000L)
        }
        // Started from the recognizer's own callback, so begin on the next main-thread turn
        main.post { runCatching { sr.startListening(intent) }.onFailure { t.failed(fatal = true) } }
        return object : VoiceSession.Handle {
            override fun stop() = sr.stopListening()
            override fun cancel() = sr.cancel()
        }
    }

    fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            errorMsg = "Speech recognition isn't available on this phone. Type what you ate below."
            listening = false
            return
        }
        errorMsg = null
        plan = null
        session?.cancel()
        val sr = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        val s = VoiceSession(
            startTurn = { t -> turn(sr, t) },
            onFinished = { said ->
                listening = false
                transcript = said
                if (said.isBlank()) errorMsg = "Didn't catch that. Tap the mic to try again or type below."
                else parseTranscript(said)
            },
            onText = { transcript = it },
        )
        session = s
        transcript = ""
        listening = true
        s.start()
    }

    /** The user is done: the last words come in, then it's read. */
    fun stopListening() {
        val s = session ?: return
        if (!s.recording) return
        s.stop()
        listening = false
        main.postDelayed({ s.stopTimedOut() }, 2_500)
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAudioPerm = granted
        if (granted) startListening() else errorMsg = "Microphone permission is needed for voice logging."
    }

    LaunchedEffect(Unit) {
        if (hasAudioPerm) startListening() else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    // Hold to talk: lifting the finger sends. A quick hold (a press that only opened this) switches to tap-to-stop.
    val openedAt = remember { System.currentTimeMillis() }
    var tapMode by remember { mutableStateOf(!held) }
    LaunchedEffect(held) {
        if (!held && !tapMode) {
            if (System.currentTimeMillis() - openedAt >= HOLD_TO_SEND_MS) stopListening() else tapMode = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            session?.cancel()
            main.removeCallbacksAndMessages(null)
            recognizer?.destroy()
        }
    }

    val pulse = rememberInfiniteTransition(label = "micPulse")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "scale"
    )

    SaltSheet(
        onDismissRequest = {
            session?.cancel()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(DonkeyIcons.Donkey, contentDescription = null, tint = ByteTomato, modifier = Modifier.size(22.dp))
                Text(
                    text = if (listening) "Listening for ${Brand.ASSISTANT}…" else "${Brand.ASSISTANT} Voice Log",
                    color = ByteCream,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .scale(if (listening) scale else 1f)
                    .clip(if (listening) FlowerShape else CircleShape)
                    .background(if (listening) ByteTomato else ByteTomato.copy(alpha = 0.2f))
                    .clickable {
                        if (listening) stopListening()
                        else if (hasAudioPerm) startListening() else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                    .testTag("voice-mic"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (listening) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = if (listening) "Stop recording" else "Record",
                    tint = if (listening) ByteOnTomato else ByteTomato,
                    modifier = Modifier.size(28.dp)
                )
            }

            Text(
                when {
                    listening && held && !tapMode -> "Keep holding while you talk · let go to send"
                    listening -> "Take your time · tap ■ when you're done"
                    else -> "Tap the mic to talk, or type below"
                },
                color = ByteCreamMuted, fontSize = 12.5.sp,
            )

            OutlinedTextField(
                value = transcript,
                onValueChange = { transcript = it },
                label = { Text("e.g. 2 eggs and toast for breakfast") },
                colors = byteFieldColors(),
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3
            )

            errorMsg?.let { Text(it, color = ByteTomato, fontSize = 12.sp) }

            if (parsing) {
                Text("Reading on this phone…", color = ByteCreamMuted, fontSize = 13.sp)
            }

            plan?.let { p ->
                if (p.matches.isNotEmpty()) {
                    val totalKcal = p.matches.sumOf { it.calories }.roundToInt()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MacroProtein.copy(alpha = 0.12f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Ready for ${p.meal} · $totalKcal kcal",
                            color = MacroProtein,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        p.matches.forEach { m ->
                            Text("• ${p.line(m)}", color = ByteCream, fontSize = 12.sp)
                        }
                        if (p.misses.isNotEmpty()) {
                            Text(
                                "Not in your foods yet: ${p.misses.joinToString(", ") { it.food }}",
                                color = ByteCreamMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (listening) {
                    Button(
                        onClick = { stopListening() },
                        colors = ButtonDefaults.buttonColors(containerColor = ByteTomato),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Done speaking", color = ByteOnTomato, fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedButton(
                        onClick = { if (hasAudioPerm) startListening() else permLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Speak again", color = ByteCream)
                    }
                    val currentPlan = plan
                    if (currentPlan != null && currentPlan.matches.isNotEmpty() && app != null) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val meal = currentPlan.meal.replaceFirstChar { it.titlecase() }
                                    val dateStr = currentPlan.date.toString()
                                    val entries = currentPlan.matches.map { m ->
                                        val s = m.servings.toFloat()
                                        com.bytelog.app.data.local.model.FoodEntry(
                                            id = java.util.UUID.randomUUID().toString(),
                                            foodId = m.food.id,
                                            foodName = m.food.name,
                                            brandName = m.food.brand,
                                            mealTypeId = meal.lowercase(),
                                            mealName = meal,
                                            quantity = s * m.food.servingSize,
                                            unit = m.food.servingUnit,
                                            calories = m.food.calories * s,
                                            protein = m.food.protein * s,
                                            carbs = m.food.carbs * s,
                                            fat = m.food.fat * s,
                                            entryDate = dateStr
                                        )
                                    }
                                    app.foodRepository.commitMultiAdd(entries)
                                    onLogged("Logged ${entries.size} item${if (entries.size == 1) "" else "s"} to $meal")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MacroProtein),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Log to ${currentPlan.meal}", color = ByteOnTomato, fontWeight = FontWeight.Bold)
                        }
                    } else if (transcript.isNotBlank()) {
                        Button(
                            onClick = { parseTranscript(transcript) },
                            colors = ButtonDefaults.buttonColors(containerColor = ByteTomato),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Parse on phone", color = ByteOnTomato, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (transcript.isNotBlank() && !listening) {
                OutlinedButton(
                    onClick = {
                        com.bytelog.app.quick.ChatDraft.pending.value = transcript
                        onAskDonkey(transcript)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Send to ${Brand.ASSISTANT} chat instead", color = ByteCreamMuted, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Holding the + at least this long after the sheet opens means "send when I let go"; shorter is a tap. */
internal const val HOLD_TO_SEND_MS = 700L
