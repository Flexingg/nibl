package com.bytelog.app.assistant.ondevice

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * The on-phone model the assistant uses to read requests: none (rules only), Gemini Nano where the phone has it,
 * or a model file the user downloaded or imported. Model files live in the app's own storage.
 */
class OnDeviceModels(
    private val context: Context,
    private val scope: CoroutineScope,
    private val http: OkHttpClient = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build(),
    /** Gemini Nano, when this build and phone can have it. */
    val nano: NanoSupport? = OnDeviceFlavor.nano(context),
) {
    enum class Choice { RULES, NANO, FILE }

    /** A model the app offers to download. */
    data class Offer(
        val id: String,
        val title: String,
        val description: String,
        val url: String,
        val fileName: String,
        val sizeMb: Int,
        /** Hugging Face asks the user to accept the model's license, then download with their access token. */
        val needsToken: Boolean,
        val page: String,
    )

    data class Download(val title: String, val fraction: Float?, val error: String? = null, val done: Boolean = false)

    data class State(
        val choice: Choice = Choice.RULES,
        /** The model file in use when [choice] is FILE. */
        val file: String? = null,
        val installed: List<String> = emptyList(),
        val download: Download? = null,
    )

    private val prefs = context.getSharedPreferences("on_device_model", Context.MODE_PRIVATE)
    val dir: File = File(context.filesDir, "models")
    private val _state = MutableStateFlow(load())
    val state: StateFlow<State> = _state.asStateFlow()
    private var downloadJob: Job? = null

    private fun installed(): List<String> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".task") }.orEmpty().sortedBy { it.name }.map { it.name }

    private fun load(): State {
        val choice = runCatching { Choice.valueOf(prefs.getString("choice", null) ?: "RULES") }.getOrDefault(Choice.RULES)
        val files = installed()
        val file = prefs.getString("file", null)?.takeIf { it in files }
        return State(
            choice = if (choice == Choice.FILE && file == null) Choice.RULES else choice,
            file = file ?: files.firstOrNull(), installed = files,
        )
    }

    fun choose(choice: Choice, file: String? = null) {
        val edit = prefs.edit().putString("choice", choice.name)
        if (file != null) edit.putString("file", file)
        edit.apply()
        if (choice != Choice.FILE || (file != null && file != loaded?.file?.name)) closeLoaded()
        _state.update { it.copy(choice = choice, file = file ?: it.file) }
    }

    // ----- the model in use ------------------------------------------------------------------------------------------

    private var loaded: MediaPipeModel? = null
    private var idle: Job? = null

    /** The model to read requests with now, or null for rules only. It frees its memory after a few idle minutes. */
    fun current(): OnDeviceModel? {
        val s = _state.value
        val model: OnDeviceModel = when (s.choice) {
            Choice.RULES -> return null
            Choice.NANO -> nano ?: return null
            Choice.FILE -> {
                if (!MediaPipeModel.supported()) return null
                val f = File(dir, s.file ?: return null).takeIf { it.exists() } ?: return null
                loaded?.takeIf { it.file == f } ?: MediaPipeModel(context, f).also { closeLoaded(); loaded = it }
            }
        }
        return object : OnDeviceModel {
            override suspend fun generate(prompt: String): String {
                idle?.cancel()
                try {
                    return model.generate(prompt)
                } finally {
                    idle = scope.launch { delay(IDLE_MS); model.close() }
                }
            }
        }
    }

    private fun closeLoaded() {
        loaded?.close()
        loaded = null
    }

    // ----- getting model files ---------------------------------------------------------------------------------------

    /** Downloads [offer] (with the user's Hugging Face [token] when it needs one), then uses it. */
    fun download(offer: Offer, token: String?) {
        if (downloadJob?.isActive == true) return
        _state.update { it.copy(download = Download(offer.title, 0f)) }
        downloadJob = scope.launch(Dispatchers.IO) {
            val result = runCatching { fetch(offer, token?.trim()?.takeIf { it.isNotEmpty() }) }
            result.fold(
                onSuccess = {
                    _state.update { it.copy(installed = installed(), download = Download(offer.title, 1f, done = true)) }
                    choose(Choice.FILE, offer.fileName)
                },
                onFailure = { e ->
                    if (e is kotlinx.coroutines.CancellationException) _state.update { it.copy(download = null) }
                    else _state.update { it.copy(download = Download(offer.title, null, error = e.message ?: "The download failed.")) }
                }
            )
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        _state.update { it.copy(download = null) }
    }

    fun dismissDownload() = _state.update { it.copy(download = null) }

    private suspend fun fetch(offer: Offer, token: String?) {
        dir.mkdirs()
        val part = File(dir, offer.fileName + ".part")
        val have = if (part.exists()) part.length() else 0L
        val request = Request.Builder().url(offer.url)
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .apply { if (have > 0) header("Range", "bytes=$have-") }
            .build()
        http.newCall(request).execute().use { response ->
            when {
                response.code == 401 || response.code == 403 -> error(
                    if (offer.needsToken) "Hugging Face said no. Accept the license on the model's page, then use an access token (read) from your Hugging Face settings."
                    else "The download was refused (${response.code})."
                )
                response.code == 416 -> Unit // already complete
                !response.isSuccessful -> error("The download failed (${response.code}).")
            }
            val body = response.body ?: error("The download was empty.")
            val resumed = response.code == 206
            val total = body.contentLength().takeIf { it > 0 }?.let { if (resumed) it + have else it }
            var written = if (resumed) have else 0L
            FileOutputStream(part, resumed).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(256 * 1024)
                    var lastShown = 0L
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        if (written - lastShown > 2_000_000) {
                            lastShown = written
                            val fraction = total?.let { (written.toFloat() / it).coerceIn(0f, 1f) }
                            _state.update { it.copy(download = Download(offer.title, fraction)) }
                        }
                    }
                }
            }
            if (total != null && written < total) error("The download stopped early. Try again to continue it.")
        }
        val target = File(dir, offer.fileName)
        if (!part.renameTo(target)) error("Couldn't save the model.")
    }

    /** Copies a .task model file the user picked into the app, then uses it. */
    suspend fun import(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "imported.task"
            require(name.endsWith(".task", ignoreCase = true)) { "Pick a MediaPipe model file (its name ends in .task)." }
            val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            dir.mkdirs()
            val part = File(dir, "$safe.part")
            context.contentResolver.openInputStream(uri)?.use { input -> part.outputStream().use { input.copyTo(it, 256 * 1024) } }
                ?: error("Couldn't read that file.")
            check(part.renameTo(File(dir, safe))) { "Couldn't save the model." }
            _state.update { it.copy(installed = installed()) }
            choose(Choice.FILE, safe)
            safe
        }
    }

    fun delete(name: String) {
        if (loaded?.file?.name == name) closeLoaded()
        File(dir, name).delete()
        File(dir, "$name.part").delete()
        val files = installed()
        _state.update { s ->
            val gone = s.file == name
            s.copy(installed = files, file = if (gone) files.firstOrNull() else s.file,
                choice = if (gone && s.choice == Choice.FILE && files.isEmpty()) Choice.RULES else s.choice)
        }
        prefs.edit().putString("choice", _state.value.choice.name).putString("file", _state.value.file).apply()
    }

    companion object {
        const val IDLE_MS = 3 * 60_000L

        val OFFERS = listOf(
            Offer(
                id = "gemma3-1b", title = "Gemma 3 1B",
                description = "Google's small open model. Best at reading longer sentences. Needs a free Hugging Face account: accept the Gemma license there, then paste an access token.",
                url = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.task",
                fileName = "gemma3-1b-it-int4.task", sizeMb = 555, needsToken = true,
                page = "https://huggingface.co/litert-community/Gemma3-1B-IT",
            ),
            Offer(
                id = "qwen2.5-0.5b", title = "Qwen 2.5 0.5B",
                description = "A smaller open model (Apache 2.0). No account needed.",
                url = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
                fileName = "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task", sizeMb = 547, needsToken = false,
                page = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct",
            ),
        )
    }
}
