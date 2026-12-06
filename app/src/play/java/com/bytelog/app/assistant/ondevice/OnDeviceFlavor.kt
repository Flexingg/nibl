package com.bytelog.app.assistant.ondevice

import android.content.Context
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Gemini Nano through ML Kit GenAI, on phones whose system (AICore) has it. */
object OnDeviceFlavor {
    fun nano(context: Context): NanoSupport? = PlayNano
}

private object PlayNano : NanoSupport {
    private var client: GenerativeModel? = null
    private fun model(): GenerativeModel = client ?: Generation.getClient().also { client = it }

    override suspend fun status(): NanoSupport.Status = runCatching {
        when (model().checkStatus()) {
            FeatureStatus.AVAILABLE -> NanoSupport.Status.AVAILABLE
            FeatureStatus.DOWNLOADABLE -> NanoSupport.Status.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> NanoSupport.Status.DOWNLOADING
            else -> NanoSupport.Status.UNSUPPORTED
        }
    }.getOrDefault(NanoSupport.Status.UNSUPPORTED)

    override fun download(): Flow<Float?> = flow {
        var total = 0L
        model().download().collect { s ->
            when (s) {
                is DownloadStatus.DownloadStarted -> { total = s.bytesToDownload; emit(0f) }
                is DownloadStatus.DownloadProgress -> emit(if (total > 0) (s.totalBytesDownloaded.toFloat() / total).coerceIn(0f, 1f) else null)
                is DownloadStatus.DownloadFailed -> throw s.e
                else -> {}
            }
        }
    }

    override suspend fun generate(prompt: String): String {
        val request = generateContentRequest(TextPart(prompt)) {
            temperature = 0.1f
            topK = 1
            maxOutputTokens = 256
        }
        return model().generateContent(request).candidates.firstOrNull()?.text.orEmpty()
    }

    override fun close() {
        runCatching { client?.close() }
        client = null
    }
}
