package com.bytelog.app.ui.skin

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.repository.LoggedBatch
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import com.bytelog.app.ui.viewmodel.RecipesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "Today", "Yesterday", "Tomorrow" or "Tue, Dec 8" for a yyyy-MM-dd date. */
fun dayLabel(date: String, today: LocalDate = LocalDate.now()): String {
    val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> d.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
    }
}

/** A friendly picture for a food, from its name (the skins show one beside each logged food). */
fun foodEmoji(name: String): String {
    val n = name.lowercase()
    val table = listOf(
        listOf("egg") to "🥚", listOf("oat", "porridge", "granola", "cereal") to "🥣", listOf("chicken", "turkey") to "🍗",
        listOf("whey", "shake", "smoothie", "protein powder") to "🥤", listOf("yogurt", "yoghurt", "skyr") to "🫐",
        listOf("salmon", "tuna", "fish", "cod", "tilapia", "shrimp", "prawn") to "🐟", listOf("sushi", "sashimi", "roll") to "🍣",
        listOf("steak", "beef", "ribeye", "sirloin", "brisket") to "🥩", listOf("pork", "bacon", "ham", "sausage") to "🥓",
        listOf("avocado", "guac") to "🥑", listOf("rice") to "🍚", listOf("cheese", "cottage") to "🧀", listOf("bread", "toast", "bagel") to "🍞",
        listOf("pasta", "spaghetti", "noodle", "ramen") to "🍝", listOf("pizza") to "🍕", listOf("burger") to "🍔", listOf("taco", "burrito") to "🌮",
        listOf("salad", "lettuce", "spinach", "kale") to "🥗", listOf("apple") to "🍎", listOf("banana") to "🍌", listOf("berry", "berries", "strawberr", "blueberr") to "🍓",
        listOf("orange", "citrus") to "🍊", listOf("grape") to "🍇", listOf("potato", "fries") to "🥔", listOf("broccoli", "vegetable", "veggie") to "🥦",
        listOf("carrot") to "🥕", listOf("corn") to "🌽", listOf("nut", "almond", "peanut", "cashew", "walnut") to "🥜", listOf("milk") to "🥛",
        listOf("coffee", "espresso", "latte", "americano") to "☕", listOf("tea") to "🍵", listOf("beer") to "🍺", listOf("wine") to "🍷",
        listOf("cookie", "biscuit") to "🍪", listOf("cake", "muffin", "brownie") to "🍰", listOf("chocolate", "candy") to "🍫",
        listOf("ice cream", "gelato") to "🍨", listOf("soup", "stew", "chili") to "🍲", listOf("sandwich", "wrap", "sub") to "🥪",
        listOf("bar") to "🍫", listOf("bean", "lentil", "chickpea", "hummus") to "🫘", listOf("tofu", "tempeh") to "🧊", listOf("honey") to "🍯"
    )
    return table.firstOrNull { (keys, _) -> keys.any { n.contains(it) } }?.second ?: "🍽️"
}

/** The first couple of words of a food's name, for tight spaces. */
fun shortFoodName(name: String): String {
    val words = name.replace(Regex("\\(.*?\\)"), "").split(' ', ',').filter { it.isNotBlank() }
    return words.take(2).joinToString(" ").ifBlank { name }
}

fun fmtInt(v: Float): String = "%,d".format(Locale.getDefault(), kotlin.math.round(v).toInt())

/** The meal the skins log to: the one picked, or the meal for this time of day. */
fun mealForLogging(picked: MealType?, mealTypes: List<MealType>): Pair<String, String> {
    val m = picked ?: RecipesViewModel.mealForNow(mealTypes)
    return (m?.id ?: "snacks") to (m?.name ?: "Snacks")
}

/**
 * Undo for the skins: food logged from another page (search, scanner...) arrives here as the view model's pending
 * undo; [announceLogged] and [removeWithUndo] cover what the skin does itself.
 */
class SkinUndo(private val vm: DiaryViewModel, private val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun announceLogged(batch: LoggedBatch) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            if (host.showSnackbar(batch.label, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.undoLogged(batch.entries)
        }
    }

    fun removeWithUndo(entries: List<FoodEntry>) {
        if (entries.isEmpty()) return
        vm.deleteEntries(entries) { deleted ->
            scope.launch {
                host.currentSnackbarData?.dismiss()
                val label = if (deleted.size == 1) "Removed ${deleted[0].foodName}" else "Removed ${deleted.size} foods"
                if (host.showSnackbar(label, "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.restoreEntries(deleted)
            }
        }
    }

    /** Puts logged food on the Family Table for 12 hours, with Undo. */
    fun putOnTable(table: com.bytelog.app.data.family.FamilyTableRepository, entries: List<FoodEntry>) {
        if (entries.isEmpty()) return
        scope.launch {
            host.currentSnackbarData?.dismiss()
            table.postEntries(entries)
                .onSuccess { dish ->
                    if (host.showSnackbar("${dish.name} is on the Family Table for 12 hours", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) table.removeDish(dish)
                }
                .onFailure { host.showSnackbar("Couldn't put that on the Family Table", duration = SnackbarDuration.Short) }
        }
    }
}

@Composable
fun rememberSkinUndo(vm: DiaryViewModel, host: SnackbarHostState): SkinUndo {
    val scope = rememberCoroutineScope()
    val undo = remember(vm, host) { SkinUndo(vm, host, scope) }
    val pending by vm.pendingUndo.collectAsState()
    LaunchedEffect(pending) {
        val batch = pending ?: return@LaunchedEffect
        vm.consumePendingUndo(batch)
        undo.announceLogged(batch)
    }
    return undo
}

/** The sheets every skin opens the same way: edit an entry, copy an entry, water details, weight. */
class SkinSheets {
    var editing by mutableStateOf<FoodEntry?>(null)
    var copying by mutableStateOf<FoodEntry?>(null)
    var water by mutableStateOf(false)
    var weight by mutableStateOf(false)
}

@Composable
fun SharedSkinSheets(
    sheets: SkinSheets,
    vm: DiaryViewModel,
    actions: HomeActions,
    undo: SkinUndo,
    entryPhotos: com.bytelog.app.data.remote.EntryPhotos?,
    familyViewModel: com.bytelog.app.ui.viewmodel.FamilyViewModel? = null,
    snackbarHostState: SnackbarHostState? = null,
) {
    val mealTypes by vm.mealTypes.collectAsState()
    val date by vm.selectedDate.collectAsState()
    val scope = rememberCoroutineScope()
    val familyState = (familyViewModel?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(com.bytelog.app.ui.viewmodel.FamilyState(loading = false)) }).collectAsState()
    sheets.editing?.let { e ->
        com.bytelog.app.ui.components.EditFoodEntrySheet(
            entry = e,
            availableMealTypes = mealTypes,
            onSave = { vm.updateEntry(it); sheets.editing = null },
            onDelete = { undo.removeWithUndo(listOf(it)); sheets.editing = null },
            onCopy = { sheets.copying = it; sheets.editing = null },
            entryPhotos = entryPhotos,
            onEditFood = { id -> sheets.editing = null; actions.editFood(id) },
            onDismiss = { sheets.editing = null }
        )
    }
    sheets.copying?.let { e ->
        com.bytelog.app.ui.components.MoveCopyItemsDialog(
            initialMode = com.bytelog.app.ui.components.MoveCopyMode.COPY,
            title = e.foodName,
            subtitle = "${kotlin.math.round(e.quantity).toInt()}${e.unit} • ${kotlin.math.round(e.calories).toInt()} kcal",
            sourceDate = date,
            defaultMealName = e.mealName,
            mealTypes = mealTypes,
            entries = listOf(e),
            familyMembers = familyState.value.members,
            onDismiss = { sheets.copying = null },
            onConfirm = { mode, targetDate, targetTypeId, targetMealName, scale ->
                if (mode == com.bytelog.app.ui.components.MoveCopyMode.MOVE) {
                    vm.moveEntries(listOf(e), targetDate, targetTypeId, targetMealName)
                } else {
                    vm.copyEntries(listOf(e), targetDate, targetTypeId, targetMealName, scale)
                }
                sheets.copying = null
            },
            onCopyToMember = familyViewModel?.let { fvm ->
                { member, targetDate, targetTypeId, targetMealName, scale ->
                    fvm.copyEntriesToMember(member, listOf(e), targetDate, targetTypeId, targetMealName, scale) { outcome ->
                        snackbarHostState?.let { host ->
                            scope.launch {
                                val msg = if (outcome.ok) {
                                    "Copied ${outcome.sent} item${if (outcome.sent == 1) "" else "s"} to ${member.displayName}'s $targetMealName"
                                } else {
                                    "Couldn't copy to ${member.displayName}: ${outcome.error?.take(90) ?: "Error"}"
                                }
                                host.showSnackbar(msg)
                            }
                        }
                    }
                    sheets.copying = null
                }
            }
        )
    }
    if (sheets.water) {
        val logs by vm.waterLogsForDate.collectAsState()
        val total by vm.waterTotalOz.collectAsState()
        val target by vm.targetWaterOz.collectAsState()
        val cOz by vm.defaultContainerOz.collectAsState()
        val cName by vm.defaultContainerName.collectAsState()
        com.bytelog.app.ui.components.HydrationSheet(
            todayLogs = logs, currentTotalOz = total, targetOz = target, defaultContainerOz = cOz, defaultContainerName = cName,
            onLogWaterOz = { oz, id, name -> vm.quickAddWaterOz(oz, id, name) },
            onSetDefaultContainer = { oz, name -> vm.setDefaultContainer(oz, name) },
            onDeleteLog = { vm.deleteWaterLog(it) },
            onDismiss = { sheets.water = false }
        )
    }
    if (sheets.weight) {
        val current by vm.currentWeight.collectAsState()
        val unit by vm.weightUnit.collectAsState()
        com.bytelog.app.ui.components.WeightLogDialog(
            onReports = actions.weightReports,
            initialWeight = current?.weight,
            currentUnit = unit,
            dateString = date,
            onDismiss = { sheets.weight = false },
            onSaveWeight = { w, u -> vm.logWeight(w, u); sheets.weight = false }
        )
    }
}
