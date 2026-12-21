package com.bytelog.app.util

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class FabStallCheckTest {
    @Test fun stalledMainLooperLeavesAClearableLocalStack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CrashLog.clear(context)
        // Deliberately hold the main thread until the independent probe completes.
        runBlocking { FabStallCheck(context, this).arm() }
        val report = requireNotNull(CrashLog.pending(context))
        assertTrue(report.startsWith(CrashLog.STALL_PREFIX))
        assertTrue(report.contains("thread " + Looper.getMainLooper().thread.name))
        assertTrue(report.contains("stalledMainLooperLeavesAClearableLocalStack"))
        CrashLog.clear(context)
        assertNull(CrashLog.pending(context))
    }
}
