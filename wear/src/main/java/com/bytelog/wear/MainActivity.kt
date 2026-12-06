package com.bytelog.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.bytelog.wear.ui.NiblWearApp
import com.bytelog.wear.ui.WearViewModel

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_START_ACTION = "nibl_wear_start_action"
        const val ACTION_HOME = "home"
        const val ACTION_ASK_ASSISTANT = "ask_assistant"
        const val ACTION_LOG_FOOD = "log_food"
    }

    private val viewModel: WearViewModel by viewModels()
    private val launchActionState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launchActionState.value = intent?.getStringExtra(EXTRA_START_ACTION)

        setContent {
            NiblWearApp(
                viewModel = viewModel,
                launchAction = launchActionState.value,
                onLaunchActionConsumed = { launchActionState.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchActionState.value = intent.getStringExtra(EXTRA_START_ACTION)
        viewModel.refreshToday()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshToday()
    }
}
