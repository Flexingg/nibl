package com.bytelog.app.assistant.ondevice

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** A model file (Gemma and others in MediaPipe's .task format) run on the phone with MediaPipe. */
class MediaPipeModel(private val context: Context, val file: File) : OnDeviceModel {
    private val lock = Mutex()
    private var engine: LlmInference? = null

    override suspend fun generate(prompt: String): String = lock.withLock {
        withContext(Dispatchers.Default) {
            val e = engine ?: LlmInference.createFromOptions(
                context.applicationContext,
                LlmInference.LlmInferenceOptions.builder().setModelPath(file.path).setMaxTokens(1024).build()
            ).also { engine = it }
            val session = LlmInferenceSession.createFromOptions(
                e, LlmInferenceSession.LlmInferenceSessionOptions.builder().setTemperature(0.1f).setTopK(1).build()
            )
            try {
                session.addQueryChunk(prompt)
                session.generateResponse()
            } finally {
                runCatching { session.close() }
            }
        }
    }

    override fun close() {
        val e = engine
        engine = null
        runCatching { e?.close() }
    }

    companion object {
        /** False on phones the runtime isn't shipped for (it's 64-bit ARM only). */
        fun supported(): Boolean = android.os.Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")
    }
}
