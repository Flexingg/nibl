package com.bytelog.app.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One bounded responsiveness check per Add gesture. Never wait or write files on the UI thread. */
internal class FabStallCheck(private val app: Context, private val scope: CoroutineScope) {
    private val main = Handler(Looper.getMainLooper())
    private var check: Job? = null

    fun arm() {
        check?.cancel()
        check = scope.launch(Dispatchers.IO) {
            // Probe after the usual tap/hold threshold, including the first render of the menu.
            delay(750)
            val answered = AtomicBoolean()
            main.post { answered.set(true) }
            delay(3000)
            if (!answered.get()) CrashLog.recordFabStall(app, main.looper.thread)
        }
    }
}
