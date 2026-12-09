package com.bytelog.app.ui.kitchen

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.family.FamilyTableDish
import com.bytelog.app.data.family.FamilyTableRepository
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.PrepBatch
import com.bytelog.app.data.repository.BatchStatus
import com.bytelog.app.ui.recipes.remainingLabel
import com.bytelog.app.ui.viewmodel.RecipesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * One thing in the kitchen that can be eaten now: a dish on the Family Table (its first 12 hours), the leftovers in
 * the fridge (the 10 days after), or a meal-prep batch. Every skin shows these as a strip that logs a serving in one
 * tap, so cooked food is the quickest thing to log.
 */
sealed interface ShelfItem {
    val key: String
    val name: String
    val calories: Float
    val protein: Float
    /** "TABLE", "FRIDGE" or "PREP". */
    val badge: String
    val emoji: String
    /** "5h left", "8 days left", "3 of 5 left". */
    val detail: String
    /** Nearly out of time. */
    val warn: Boolean
    /** A tap logs a serving (weighed batches open instead, to ask how much). */
    val quickLogs: Boolean

    data class Dish(val dish: FamilyTableDish, val now: Long) : ShelfItem {
        private val stage = dish.stage(now)
        override val key = "dish:" + dish.id
        override val name = dish.name
        override val calories = dish.caloriesPerServing
        override val protein = dish.proteinPerServing
        override val badge = if (stage == FamilyTableDish.Stage.TABLE) "TABLE" else "FRIDGE"
        override val emoji = if (stage == FamilyTableDish.Stage.TABLE) "🍽️" else "🧊"
        override val detail = if (stage == FamilyTableDish.Stage.TABLE) "${dish.hoursLeft(now)}h left" else dish.fridgeDaysLeft(now).let { "$it day${if (it == 1) "" else "s"} left" }
        override val warn = if (stage == FamilyTableDish.Stage.TABLE) false else dish.fridgeDaysLeft(now) <= 1
        override val quickLogs = true
        val onTable get() = stage == FamilyTableDish.Stage.TABLE
    }

    data class Prep(val status: BatchStatus, val now: Long) : ShelfItem {
        override val key = "prep:" + status.batch.id
        override val name = status.batch.name
        override val calories = status.perPortion.calories
        override val protein = status.perPortion.protein
        override val badge = if (status.batch.location == PrepBatch.LOCATION_FREEZER) "FREEZER" else "PREP"
        override val emoji = if (status.batch.location == PrepBatch.LOCATION_FREEZER) "❄️" else "🥡"
        override val detail = remainingLabel(status)
        override val warn = (status.daysLeft(now) ?: 99L) <= 0L && status.batch.location != PrepBatch.LOCATION_FREEZER
        override val quickLogs = status.batch.portions != null
    }
}

/** The wall clock, ticking each minute, so dishes move from the table to the fridge while the screen is open. */
@Composable
fun rememberNowMs(): Long = produceState(System.currentTimeMillis()) {
    while (true) { delay(60_000); value = System.currentTimeMillis() }
}.value

/** Table first (newest first), then fridge leftovers and prep, the ones to eat soonest first. */
fun shelfItems(dishes: List<FamilyTableDish>, batches: List<BatchStatus>, now: Long): List<ShelfItem> {
    val table = dishes.filter { it.onTable(now) }.sortedByDescending { it.postedAtMs }.map { ShelfItem.Dish(it, now) }
    val fridge = dishes.filter { it.inFridge(now) }.map { ShelfItem.Dish(it, now) to it.fridgeUntilMs }
    val prep = batches.filter { !it.isEmpty }.map { ShelfItem.Prep(it, now) to (it.daysLeft(now)?.let { d -> now + d * FamilyTableDish.DAY_MS } ?: Long.MAX_VALUE) }
    return table + (fridge + prep).sortedBy { it.second }.map { it.first }
}

/**
 * What the shelf can do: log a serving to a meal, or take a dish out of the kitchen ("not in the fridge anymore")
 * with an undo. [onMessage] shows a message with an optional action; it returns true when the action was tapped.
 */
class KitchenShelf(
    private val scope: CoroutineScope,
    val table: FamilyTableRepository?,
    private val recipes: RecipesViewModel?,
    private val onLogged: (FoodEntry) -> Unit,
    private val onMessage: suspend (String, String?) -> Boolean,
    private val onOpenKitchen: () -> Unit,
) {
    fun log(item: ShelfItem, servings: Float, date: String, mealId: String, mealName: String) {
        when (item) {
            is ShelfItem.Dish -> scope.launch {
                val table = table ?: return@launch
                onLogged(table.logFromTable(item.dish, servings, mealName, date, mealTypeId = mealId))
            }
            is ShelfItem.Prep ->
                if (item.status.batch.portions == null || recipes == null) onOpenKitchen()
                else recipes.logFromBatch(item.status, date, com.bytelog.app.data.local.model.MealType(mealId, mealName, 0), portions = servings)
        }
    }

    fun remove(item: ShelfItem) {
        when (item) {
            is ShelfItem.Dish -> scope.launch {
                val table = table ?: return@launch
                table.removeDish(item.dish)
                val msg = if (item.onTable) "Cleared ${item.name} off the table" else "${item.name} is out of the fridge"
                if (onMessage(msg, "Undo")) table.restoreDish(item.dish)
            }
            is ShelfItem.Prep -> recipes?.discardBatch(item.status.batch.id)
        }
    }
}

@Composable
fun rememberKitchenShelf(
    table: FamilyTableRepository?,
    recipes: RecipesViewModel?,
    onLogged: (FoodEntry) -> Unit,
    onMessage: suspend (String, String?) -> Boolean,
    onOpenKitchen: () -> Unit,
): Pair<KitchenShelf, List<ShelfItem>> {
    val scope = rememberCoroutineScope()
    val empty = remember { MutableStateFlow(emptyList<FamilyTableDish>()) }
    val dishes by (table?.dishes ?: empty).collectAsState()
    val noBatches = remember { MutableStateFlow(emptyList<BatchStatus>()) }
    val batches by (recipes?.activeBatches ?: noBatches).collectAsState()
    LaunchedEffect(table) { table?.refresh() }
    val now = rememberNowMs()
    val shelf = remember(table, recipes) { KitchenShelf(scope, table, recipes, onLogged, onMessage, onOpenKitchen) }
    val items = remember(dishes, batches, now) { shelfItems(dishes, batches, now) }
    return shelf to items
}

/**
 * The shelf as Material cards, for the Classic and Expressive homes: tap to log a serving to [mealName], hold for
 * half or double portions, the recipe, or to say it's gone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KitchenShelfRow(
    items: List<ShelfItem>,
    mealName: String,
    onLog: (ShelfItem, Float) -> Unit,
    onRemove: (ShelfItem) -> Unit,
    onOpen: (ShelfItem) -> Unit,
    modifier: Modifier = Modifier,
    cardColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    if (items.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = contentPadding) {
        items(items, key = { it.key }) { item ->
            var menu by remember { mutableStateOf(false) }
            Box {
                Column(
                    Modifier
                        .width(168.dp)
                        .clip(shape)
                        .background(cardColor)
                        .combinedClickable(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (item.quickLogs) onLog(item, 1f) else onOpen(item)
                            },
                            onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
                        )
                        .semantics { contentDescription = "${item.name}, ${item.badge.lowercase()}, ${item.detail}. Tap to log one to $mealName; hold for more" }
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${item.emoji} ${item.badge}", color = if (item.warn) cs.error else cs.primary, fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp
                        )
                        Spacer(Modifier.weight(1f))
                        Text(item.detail, color = if (item.warn) cs.error else cs.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 1)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.name, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2, lineHeight = 18.sp)
                    Text("${item.calories.roundToInt()} kcal · ${item.protein.roundToInt()}g P", color = cs.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (item.quickLogs) "+ Log 1" else "Log by weight",
                        color = cs.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(cs.primary).padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                ShelfMenu(menu, item, onDismiss = { menu = false }, onLog = { onLog(item, it) }, onRemove = { onRemove(item) }, onOpen = { onOpen(item) })
            }
        }
    }
}

/** Hold menu for a shelf item: other amounts, the recipe or batch, and taking it out of the kitchen. */
@Composable
fun ShelfMenu(expanded: Boolean, item: ShelfItem, onDismiss: () -> Unit, onLog: (Float) -> Unit, onRemove: () -> Unit, onOpen: () -> Unit) {
    DropdownMenu(expanded, onDismissRequest = onDismiss) {
        if (item.quickLogs) listOf(0.5f to "Log ½", 1.5f to "Log 1½", 2f to "Log 2").forEach { (n, label) ->
            DropdownMenuItem(text = { Text(label) }, onClick = { onDismiss(); onLog(n) })
        }
        val canOpen = item is ShelfItem.Prep || (item as? ShelfItem.Dish)?.dish?.recipeId != null
        if (canOpen) DropdownMenuItem(text = { Text(if (item is ShelfItem.Prep) "Open batch" else "Open recipe") }, onClick = { onDismiss(); onOpen() })
        DropdownMenuItem(
            text = {
                Text(
                    when {
                        item is ShelfItem.Dish && item.onTable -> "Clear off the table"
                        item is ShelfItem.Dish -> "Not in the fridge anymore"
                        else -> "Toss what's left"
                    }
                )
            },
            onClick = { onDismiss(); onRemove() }
        )
    }
}

/**
 * Folds whatever it's on away as the header folds: [fraction] 0 is shown in full, 1 is gone (no height, faded), so a
 * strip that sits above a list gets out of the way while scrolling down and comes back at the top.
 */
fun androidx.compose.ui.Modifier.foldAway(fraction: () -> Float): androidx.compose.ui.Modifier = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val shown = 1f - fraction().coerceIn(0f, 1f)
        val h = (placeable.height * shown).toInt()
        layout(placeable.width, h) { placeable.placeRelative(0, h - placeable.height) }
    }
    .graphicsLayer { alpha = (1f - fraction().coerceIn(0f, 1f) * 1.6f).coerceIn(0f, 1f) }
