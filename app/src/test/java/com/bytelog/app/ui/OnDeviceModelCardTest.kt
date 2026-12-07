package com.bytelog.app.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bytelog.app.assistant.ondevice.NanoSupport
import com.bytelog.app.assistant.ondevice.OnDeviceModels
import com.bytelog.app.ui.components.OnDeviceModelCard
import com.bytelog.app.ui.theme.ByteLogTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h2000dp")
class OnDeviceModelCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object ReadyNano : NanoSupport {
        override suspend fun status() = NanoSupport.Status.AVAILABLE
        override fun download(): Flow<Float?> = flowOf()
        override suspend fun generate(prompt: String) = """{"log":true,"items":[{"food":"eggs","quantity":2}]}"""
    }

    @Test fun choosesAModelAndTriesIt() {
        val models = OnDeviceModels(context, scope, nano = ReadyNano)
        File(models.dir.also { it.mkdirs() }, "mine.task").writeText("x")
        val withFile = OnDeviceModels(context, scope, nano = ReadyNano)
        compose.setContent { ByteLogTheme(darkTheme = true) { Column(Modifier.verticalScroll(rememberScrollState())) { OnDeviceModelCard(withFile) } } }
        compose.onNodeWithText("Balaam's Donkey — On-phone").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Built into this phone", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Gemma 3 1B · 555 MB").assertExists()
        compose.onNodeWithText("mine.task").assertExists()

        compose.onAllNodes(hasText("Gemini Nano"))[0].performClick()
        compose.waitForIdle()
        assertEquals(OnDeviceModels.Choice.NANO, withFile.state.value.choice)
        // The choice is kept
        assertEquals(OnDeviceModels.Choice.NANO, OnDeviceModels(context, scope, nano = ReadyNano).state.value.choice)

        withFile.delete("mine.task")
        assertEquals(emptyList<String>(), withFile.state.value.installed)
        models.choose(OnDeviceModels.Choice.RULES)
    }
}
