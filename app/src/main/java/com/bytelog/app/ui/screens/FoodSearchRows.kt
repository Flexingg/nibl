package com.bytelog.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import com.bytelog.app.ui.theme.fluidBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import com.bytelog.app.ui.components.pressBounce
import com.bytelog.app.ui.components.popIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import com.bytelog.app.ui.logging.Portion
import com.bytelog.app.ui.logging.Portions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.ui.components.CustomFoodDialog
import com.bytelog.app.ui.components.GenerateFoodAiDialog
import com.bytelog.app.ui.components.MultiAddTray
import com.bytelog.app.ui.components.QuickAddDialog
import com.bytelog.app.ui.components.VoiceLogDialog
import com.bytelog.app.ui.theme.ByteCream
import com.bytelog.app.ui.theme.ByteOnTomato
import com.bytelog.app.ui.theme.ByteCreamMuted
import com.bytelog.app.ui.theme.ByteInkDark
import com.bytelog.app.ui.theme.ByteSurfaceDark
import com.bytelog.app.ui.theme.ByteSurfaceVariantDark
import com.bytelog.app.ui.theme.ByteTomato
import com.bytelog.app.ui.theme.MacroProtein
import com.bytelog.app.ui.viewmodel.FastSearchViewModel
import kotlin.math.roundToInt
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.DocumentScanner

// The rows of food search results (FastSearchScreen.kt): a food, a saved meal or recipe.

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FoodSearchRow(
    food: FoodItem,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp),
    modifier: Modifier = Modifier,
    portion: Portion = Portions.defaultFor(food),
    inTray: Boolean = false,
    onQuickAdd: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit = {},
    /** Swipe right: log it now at this amount, without the tray. */
    onSwipeLog: (() -> Unit)? = null,
    /** How many times you've logged it, shown while searching. */
    timesLogged: Int = 0,
    /** A tap on one of the food's other units under its name ("1 cup", "1 slice"): add that amount instead. */
    onPickPortion: ((Portion) -> Unit)? = null
) {
    if (onSwipeLog == null) {
        FoodSearchRowContent(food, shape, modifier, portion, inTray, onQuickAdd, onToggleFavorite, onEdit, timesLogged, onPickPortion)
        return
    }
    val cs = MaterialTheme.colorScheme
    val latestLog = androidx.compose.runtime.rememberUpdatedState(onSwipeLog)
    val state = androidx.compose.material3.rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            if (v == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd) latestLog.value()
            false // snaps back; the food is logged, not removed from the list
        },
        positionalThreshold = { it * 0.35f }
    )
    androidx.compose.material3.SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            // Only while swiping: rows in the tray are tinted see-through
            if (state.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd) Row(
                Modifier.fillMaxSize().clip(shape).background(cs.primary).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Log now · ${Portions.describe(food, portion)}", color = cs.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    ) {
        FoodSearchRowContent(food, shape, Modifier, portion, inTray, onQuickAdd, onToggleFavorite, onEdit, timesLogged, onPickPortion)
    }
}

/** A saved meal or recipe in search results: one tap puts a serving's foods in the tray. */
@Composable
internal fun MealSearchRow(template: com.bytelog.app.data.local.model.MealTemplate, shape: androidx.compose.ui.graphics.Shape, onAdd: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val rows = remember(template.foodsJson) { com.bytelog.app.recipes.TemplateNutrition.parseRows(template.foodsJson) }
    val servings = template.totalServings.takeIf { it > 0f } ?: 1f
    val kcal = remember(template.foodsJson, servings) {
        ((com.bytelog.app.recipes.TemplateNutrition.totals(template.foodsJson)?.calories ?: template.calories) / servings).roundToInt()
    }
    val recipe = servings > 1f
    Row(
        Modifier
            .fillMaxWidth()
            .pressBounce(0.98f)
            .clip(shape)
            .background(cs.surfaceContainer)
            .clickable(onClickLabel = "Add to tray", onClick = onAdd)
            .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(cs.tertiaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.RestaurantMenu, contentDescription = null, tint = cs.onTertiaryContainer, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(template.name, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(
                (if (recipe) "Recipe · 1 of ${servings.roundToInt()} servings" else "Meal") + " · ${rows.size} ${if (rows.size == 1) "food" else "foods"}",
                color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1
            )
        }
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(cs.primaryContainer).padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("$kcal kcal", color = cs.onPrimaryContainer, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.Add, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(16.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun FoodSearchRowContent(
    food: FoodItem,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier,
    portion: Portion,
    inTray: Boolean,
    onQuickAdd: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    timesLogged: Int = 0,
    onPickPortion: ((Portion) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val kcal = remember(food, portion) { Portions.macros(food, portion).calories.roundToInt() }
    // The food's other units ("1 cup", "1 slice", "100 g"), each with its calories, so one can be picked without the editor
    val otherPortions = remember(food, portion) {
        if (onPickPortion == null) emptyList()
        else Portions.rowPortions(food, portion).map { it to Portions.macros(food, it).calories.roundToInt() }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressBounce(0.98f)
            .clip(shape)
            .background(if (inTray) cs.secondaryContainer.copy(alpha = 0.55f) else cs.surfaceContainer)
            // No double-tap handler: a single tap adds instantly instead of waiting to rule out a second tap
            .combinedClickable(
                onClick = onQuickAdd,
                // Long press opens the food itself for editing; the heart handles favourites
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onEdit()
                },
                onLongClickLabel = "Edit food"
            )
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!food.imagePath.isNullOrBlank()) {
            com.bytelog.app.ui.foods.FoodThumb(food.imagePath, 40.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = food.name,
                    color = cs.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (food.id.startsWith("off_")) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(cs.primary.copy(alpha = 0.18f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(text = "DB", color = cs.primary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text(
                text = (if (timesLogged > 0) "Logged ${timesLogged}× • " else "") + "${food.brand ?: "Generic"} • ${Portions.describe(food, portion)}",
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            if (otherPortions.isNotEmpty() && onPickPortion != null) {
                // One line: units that don't fit are left off rather than wrapping the row taller
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    maxLines = 1
                ) {
                    otherPortions.forEach { (p, pKcal) ->
                        Text(
                            text = "${p.label} · $pKcal",
                            color = cs.onSecondaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(cs.secondaryContainer)
                                .clickable(onClickLabel = "Add ${p.label}") {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPickPortion(p)
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            // Calories for the amount a tap adds, with a + (or a check once it is in the tray)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (inTray) cs.primary else cs.primaryContainer)
                    .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$kcal kcal",
                    color = if (inTray) cs.onPrimary else cs.onPrimaryContainer,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (inTray) Icons.Default.Check else Icons.Default.Add,
                    contentDescription = if (inTray) "In tray" else null,
                    tint = if (inTray) cs.onPrimary else cs.onPrimaryContainer,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (food.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (food.isFavorite) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
