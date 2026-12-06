package com.bytelog.wear.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.bytelog.wear.MainActivity

private enum class VoiceTarget { ASK_ASSISTANT, LOG_FOOD }

private object WearRoutes {
    const val HOME = "home"
    const val ASK_ASSISTANT = "ask_assistant"
    const val SEARCH_RESULTS = "search_results"
    const val PORTION_EDITOR = "portion_editor"
    const val UNIT_PICKER = "unit_picker"
    const val MEAL_PICKER = "meal_picker"
    const val LOG_CONFIRM = "log_confirm"
}

@Composable
fun NiblWearApp(
    viewModel: WearViewModel,
    launchAction: String?,
    onLaunchActionConsumed: () -> Unit
) {
    val navController = rememberSwipeDismissableNavController()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val phoneConnected by viewModel.phoneConnected.collectAsStateWithLifecycle()
    val waterJustLogged by viewModel.waterJustLogged.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistant.collectAsStateWithLifecycle()
    val pendingApproval by viewModel.pendingApproval.collectAsStateWithLifecycle()
    val searchState by viewModel.search.collectAsStateWithLifecycle()
    val portionState by viewModel.portion.collectAsStateWithLifecycle()

    var pendingVoiceTarget by remember { mutableStateOf<VoiceTarget?>(null) }
    val askPrompt = androidx.compose.ui.res.stringResource(com.bytelog.wear.R.string.ask_assistant) + "…"

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val target = pendingVoiceTarget
        pendingVoiceTarget = null
        if (result.resultCode != Activity.RESULT_OK || target == null) return@rememberLauncherForActivityResult
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isEmpty()) return@rememberLauncherForActivityResult

        when (target) {
            VoiceTarget.ASK_ASSISTANT -> {
                viewModel.askAssistant(spoken)
                if (navController.currentDestination?.route != WearRoutes.ASK_ASSISTANT) {
                    navController.navigate(WearRoutes.ASK_ASSISTANT)
                }
            }
            VoiceTarget.LOG_FOOD -> {
                viewModel.searchFood(spoken)
                if (navController.currentDestination?.route != WearRoutes.SEARCH_RESULTS) {
                    navController.navigate(WearRoutes.SEARCH_RESULTS)
                }
            }
        }
    }

    fun startVoice(target: VoiceTarget) {
        pendingVoiceTarget = target
        val prompt = when (target) {
            VoiceTarget.ASK_ASSISTANT -> askPrompt
            VoiceTarget.LOG_FOOD -> "Say a food to log…"
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        }
        runCatching { voiceLauncher.launch(intent) }
    }

    // Handle direct deep-launch actions from the Wear OS Tile or watch face complication
    LaunchedEffect(launchAction) {
        when (launchAction) {
            MainActivity.ACTION_ASK_ASSISTANT -> {
                onLaunchActionConsumed()
                startVoice(VoiceTarget.ASK_ASSISTANT)
            }
            MainActivity.ACTION_LOG_FOOD -> {
                onLaunchActionConsumed()
                startVoice(VoiceTarget.LOG_FOOD)
            }
            MainActivity.ACTION_HOME -> {
                onLaunchActionConsumed()
                navController.popBackStack(WearRoutes.HOME, inclusive = false)
            }
        }
    }

    NiblWearTheme {
        AppScaffold {
            SwipeDismissableNavHost(
                navController = navController,
                startDestination = WearRoutes.HOME
            ) {
                composable(WearRoutes.HOME) {
                    HomeScreen(
                        summary = summary,
                        phoneConnected = phoneConnected,
                        waterJustLogged = waterJustLogged,
                        onAskAssistantVoice = { startVoice(VoiceTarget.ASK_ASSISTANT) },
                        onLogFoodVoice = { startVoice(VoiceTarget.LOG_FOOD) },
                        onAddWater = { viewModel.addWaterBottle() },
                        onRefresh = { viewModel.refreshToday() }
                    )
                }

                composable(WearRoutes.ASK_ASSISTANT) {
                    AskAssistantScreen(
                        state = assistantState,
                        pendingApproval = pendingApproval,
                        onVoiceReply = { startVoice(VoiceTarget.ASK_ASSISTANT) },
                        onSelectOption = { option -> viewModel.askAssistant(option) },
                        onResolveApproval = { id, approved -> viewModel.resolveApproval(id, approved) },
                        onDone = { navController.popBackStack(WearRoutes.HOME, inclusive = false) }
                    )
                }

                composable(WearRoutes.SEARCH_RESULTS) {
                    SearchResultsScreen(
                        state = searchState,
                        onSelectFood = { food ->
                            viewModel.selectFood(food)
                            navController.navigate(WearRoutes.PORTION_EDITOR)
                        },
                        onSearchAgain = { startVoice(VoiceTarget.LOG_FOOD) }
                    )
                }

                composable(WearRoutes.PORTION_EDITOR) {
                    PortionEditorScreen(
                        state = portionState,
                        onStepQuantity = { delta -> viewModel.stepQuantity(delta) },
                        onQuickQuantity = { qty -> viewModel.setQuickQuantity(qty) },
                        onPickUnit = { navController.navigate(WearRoutes.UNIT_PICKER) },
                        onPickMeal = { navController.navigate(WearRoutes.MEAL_PICKER) },
                        onLog = {
                            viewModel.logSelectedFood {
                                navController.navigate(WearRoutes.LOG_CONFIRM) {
                                    popUpTo(WearRoutes.HOME) { inclusive = false }
                                }
                            }
                        }
                    )
                }

                composable(WearRoutes.UNIT_PICKER) {
                    val units = portionState.food?.units?.map { it.unit }.orEmpty()
                    UnitPickerScreen(
                        units = units,
                        selectedUnit = portionState.unit,
                        onSelect = { unit ->
                            viewModel.setUnit(unit)
                            navController.popBackStack()
                        }
                    )
                }

                composable(WearRoutes.MEAL_PICKER) {
                    MealPickerScreen(
                        meals = portionState.meals,
                        selectedMealId = portionState.meal.id,
                        onSelect = { meal ->
                            viewModel.setMeal(meal)
                            navController.popBackStack()
                        }
                    )
                }

                composable(WearRoutes.LOG_CONFIRM) {
                    LogConfirmationScreen(
                        state = portionState,
                        onUndo = { viewModel.undoLastLog() },
                        onDone = { navController.popBackStack(WearRoutes.HOME, inclusive = false) }
                    )
                }
            }
        }
    }
}
