package com.bytelog.app.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.SnackbarHostState
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.repository.HomeTile
import com.bytelog.app.ui.dashboard.TileHoldAction
import com.bytelog.app.ui.theme.ByteCreamMuted
import com.bytelog.app.ui.theme.ByteTomato
import com.bytelog.app.ui.theme.MacroCarbs
import com.bytelog.app.ui.theme.MacroProtein
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * What a held home tile can do, for every skin: the same quick actions whether the Classic diary or the Expressive
 * Today tab shows the tile. Sheets and dialogs open through [overlays]; the rest goes where the callbacks say.
 */
internal class TileHoldEnv(
    val viewModel: DiaryViewModel,
    val overlays: DiaryOverlayState,
    val currentMeal: MealType,
    val selectedDate: String,
    val weeklyReview: com.bytelog.app.data.repository.WeeklyReview?,
    val fastingRepository: com.bytelog.app.data.fasting.FastingRepository?,
    val caffeineRepository: com.bytelog.app.data.caffeine.CaffeineRepository?,
    val activeBatches: List<com.bytelog.app.data.repository.BatchStatus>,
    val familyViewModel: com.bytelog.app.ui.viewmodel.FamilyViewModel?,
    val scope: CoroutineScope,
    val snackbarHostState: SnackbarHostState,
    val ctx: android.content.Context,
    val onNavigateToSearch: (mealTypeId: String, mealName: String, date: String) -> Unit,
    val onNavigateToChat: () -> Unit,
    val onOpenReports: () -> Unit,
    val onWeightReports: () -> Unit,
    val onOpenFasting: () -> Unit,
    val onOpenCaffeine: () -> Unit,
    val onOpenProgressPhotos: () -> Unit,
    val onOpenHealthConnect: () -> Unit,
    val onOpenFamily: () -> Unit,
    val onOpenPlanner: () -> Unit,
    val onOpenShoppingList: () -> Unit,
)

/** The quick actions for holding [tile]; empty for a tile with none (the sheet still offers to arrange home). */
@androidx.compose.runtime.Composable
internal fun TileHoldEnv.holdActions(tile: HomeTile): List<TileHoldAction> = when (tile) {
    HomeTile.CALORIES -> listOf(
        TileHoldAction("Add food to ${currentMeal.name}", "Jump straight to search", Icons.Default.Add, ByteTomato) {
            onNavigateToSearch(currentMeal.id, currentMeal.name, selectedDate)
        },
        TileHoldAction("Adjust daily goals", "Calories & macro targets", Icons.Default.Tune, MacroProtein) {
            overlays.showGoalAdjustDialog = true
        },
        TileHoldAction("Ask ${com.bytelog.app.Brand.ASSISTANT} what fits", "Suggestions for remaining macros", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroCarbs) {
            com.bytelog.app.quick.ChatDraft.pending.value = "What should I eat to hit my remaining calories and protein today?"
            onNavigateToChat()
        }
    )
    HomeTile.WEIGHT -> listOf(
        TileHoldAction("Log weight now", "Record today's scale reading", Icons.Default.Add, ByteTomato) {
            overlays.showWeightDialog = true
        },
        TileHoldAction("Open weight reports", "Trends & adaptive TDEE", Icons.Default.Star, MacroProtein) {
            onWeightReports()
        }
    )
    HomeTile.WEEKLY_REVIEW -> listOf(
        TileHoldAction("Ask ${com.bytelog.app.Brand.ASSISTANT} to review my week", "Get a coaching recap", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroProtein) {
            com.bytelog.app.quick.ChatDraft.pending.value = "Review my last 7 days of calories, protein, and weight."
            onNavigateToChat()
        },
        TileHoldAction("Dismiss for this week", "Hide until next Sunday", Icons.Default.Delete, ByteCreamMuted) {
            weeklyReview?.let { viewModel.dismissWeeklyReview(it) }
        }
    )
    HomeTile.FASTING -> {
        val activeFast = fastingRepository?.activeFast?.value
        val fastPrefs = fastingRepository?.preferences?.value
        buildList {
            if (fastingRepository != null) {
                if (activeFast == null) {
                    add(TileHoldAction("Start fast now", "Begins your default fasting protocol", Icons.Default.Add, ByteTomato) {
                        val proto = com.bytelog.app.data.fasting.FastingProtocol.fromCode(fastPrefs?.defaultProtocol ?: "16:8")
                        val now = java.time.Instant.now()
                        val target = now.plusSeconds(((fastPrefs?.targetFastingHours ?: 16f) * 3600f).toLong())
                        scope.launch {
                            fastingRepository.startFast(now.toString(), target.toString(), proto.code)
                            snackbarHostState.showSnackbar("Started ${proto.code} fast")
                        }
                    })
                } else {
                    add(TileHoldAction("End fast now", "Finish current fast", Icons.Default.Check, MacroProtein) {
                        scope.launch {
                            fastingRepository.endFast(activeFast.id, java.time.Instant.now().toString(), activeFast.startTime, activeFast.targetEndTime, activeFast.fastingType)
                            snackbarHostState.showSnackbar("Fast completed")
                        }
                    })
                }
            }
            add(TileHoldAction("Open Fasting", "Timer, history & presets", Icons.Default.History, MacroCarbs) { onOpenFasting() })
        }
    }
    HomeTile.CAFFEINE -> buildList {
        if (caffeineRepository != null) {
            val latest = caffeineRepository.latestItem.value
            val drinkName = latest?.name ?: "Drip Coffee"
            val drinkMg = latest?.mg ?: 95f
            add(TileHoldAction("Quick-log $drinkName", "${drinkMg.roundToInt()} mg caffeine", Icons.Default.Add, ByteTomato) {
                val nowHHmm = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                scope.launch {
                    caffeineRepository.logCaffeine(drinkName, drinkMg, nowHHmm, selectedDate, currentMeal.id)
                    snackbarHostState.showSnackbar("Logged $drinkName (${drinkMg.roundToInt()} mg)")
                }
            })
        }
        add(TileHoldAction("Open Caffeine", "Decay curve & bedtime target", Icons.Default.Star, MacroCarbs) { onOpenCaffeine() })
    }
    HomeTile.REPORTS -> listOf(
        TileHoldAction("Open Reports", "Nutrition, exercise & body charts", Icons.Default.Star, ByteTomato) { onOpenReports() },
        TileHoldAction("Ask ${com.bytelog.app.Brand.ASSISTANT} for insights", "Summarize recent trends", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroProtein) {
            com.bytelog.app.quick.ChatDraft.pending.value = "Summarize my nutrition and weight trends over the last 2 weeks."
            onNavigateToChat()
        }
    )
    HomeTile.PROGRESS_PHOTOS -> listOf(
        TileHoldAction("Open Progress Photos", "Take or compare photos", Icons.Default.Add, ByteTomato) { onOpenProgressPhotos() }
    )
    HomeTile.HEALTH_CONNECT -> listOf(
        TileHoldAction("Sync Health Connect now", "Pull & push nutrition, water & weight", Icons.Default.Sync, MacroProtein) {
            val app = ctx.applicationContext as? com.bytelog.app.ByteLogApplication
            scope.launch {
                app?.healthConnectExtendedSync?.syncRecent(days = 7)
                snackbarHostState.showSnackbar("Health Connect synced")
            }
        },
        TileHoldAction("Open Health Connect", "Permissions & metric toggles", Icons.Default.Settings, ByteCreamMuted) { onOpenHealthConnect() }
    )
    HomeTile.LEFTOVERS -> buildList {
        activeBatches.firstOrNull()?.let { firstBatch ->
            add(TileHoldAction("Open ${firstBatch.batch.name}", "Log a portion from the fridge", Icons.Default.RestaurantMenu, ByteTomato) {
                overlays.openBatch = firstBatch
            })
        }
        add(TileHoldAction("Create recipe / batch", "Build a new meal prep batch", Icons.Default.Add, MacroProtein) {
            overlays.showRecipeBuilderSheet = true
        })
    }
    HomeTile.FAMILY -> listOf(
        TileHoldAction("Open Friends & Family", "Manage Cor925 friends & sharing", Icons.Default.Groups, ByteTomato) { onOpenFamily() },
        TileHoldAction("Refresh family diaries", "Fetch latest shared entries", Icons.Default.Sync, MacroProtein) {
            familyViewModel?.refresh()
            scope.launch { snackbarHostState.showSnackbar("Refreshing Friends & Family…") }
        }
    )
    HomeTile.PLANNED -> listOf(
        TileHoldAction("Open Meal Planner", "Edit planned foods for today", Icons.Default.Edit, ByteTomato) { onOpenPlanner() },
        TileHoldAction("Open Shopping List", "Groceries for your planned meals", Icons.Default.CheckCircle, MacroProtein) { onOpenShoppingList() }
    )
    HomeTile.MEAL_PLAN -> listOf(
        TileHoldAction("Open Meal Planner", "View & edit the week ahead", Icons.Default.Edit, ByteTomato) { onOpenPlanner() },
        TileHoldAction("Plan week with ${com.bytelog.app.Brand.ASSISTANT}", "Generate a macro-fitted meal plan", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroProtein) {
            com.bytelog.app.quick.ChatDraft.pending.value = "Build me a 5-day high-protein meal plan matching my goals."
            onNavigateToChat()
        },
        TileHoldAction("Open Shopping List", "See ingredients to buy", Icons.Default.CheckCircle, MacroCarbs) { onOpenShoppingList() }
    )
    HomeTile.SHOPPING -> listOf(
        TileHoldAction("Open Shopping List", "Add or check off groceries", Icons.Default.CheckCircle, ByteTomato) { onOpenShoppingList() },
        TileHoldAction("Open Meal Planner", "Update meals feeding this list", Icons.Default.Edit, MacroProtein) { onOpenPlanner() }
    )
    HomeTile.WHAT_FITS -> listOf(
        TileHoldAction("Ask ${com.bytelog.app.Brand.ASSISTANT} for ideas", "Custom snack or meal for remaining macros", com.bytelog.app.ui.components.DonkeyIcons.Donkey, MacroProtein) {
            com.bytelog.app.quick.ChatDraft.pending.value = "Give me 3 quick high-protein ideas that fit my remaining macros today."
            onNavigateToChat()
        },
        TileHoldAction("Search foods", "Log to ${currentMeal.name}", Icons.Default.Search, ByteTomato) {
            onNavigateToSearch(currentMeal.id, currentMeal.name, selectedDate)
        }
    )
    HomeTile.QUICK_LOG -> listOf(
        TileHoldAction("Copy yesterday's ${currentMeal.name}", "One-tap repeat from yesterday", Icons.Default.History, ByteTomato) {
            viewModel.copyMealFromYesterday(currentMeal.name)
        },
        TileHoldAction("Open Meal Templates", "Log or manage saved meals", Icons.Default.BookmarkAdd, MacroProtein) {
            overlays.templateTargetMeal = DisplayMealGroup(currentMeal.id, currentMeal.name, 0f, emptyList(), currentMeal.defaultHour)
            overlays.showTemplatesSheet = true
        }
    )
    HomeTile.TRENDS -> listOf(
        TileHoldAction("Switch to 7 / 30 / 90 days", "Cycle chart window", Icons.Default.History, MacroCarbs) {
            val next = when (viewModel.selectedChartRangeDays.value) { 7 -> 30; 30 -> 90; else -> 7 }
            viewModel.setChartRange(next)
            scope.launch { snackbarHostState.showSnackbar("Trends range: $next days") }
        },
        TileHoldAction("Adjust calorie goals", "Review adaptive TDEE & target", Icons.Default.Tune, MacroProtein) {
            overlays.showGoalAdjustDialog = true
        }
    )
    else -> emptyList()
}
