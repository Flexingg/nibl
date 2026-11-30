package com.bytelog.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.bytelog.wear.shared.WearFoodMatch
import com.bytelog.wear.shared.WearMealOption
import com.bytelog.wear.shared.formatWearPortion
import com.bytelog.wear.shared.formatWearQuantity
import com.bytelog.wear.shared.wearUnitLabel

@Composable
fun SearchResultsScreen(
    state: FoodSearchUiState,
    onSelectFood: (WearFoodMatch) -> Unit,
    onSearchAgain: () -> Unit
) {
    val listState = rememberScalingLazyListState()

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Text(
                    text = if (state.query.isNotBlank()) "“${state.query}”" else "Search Food",
                    color = NiblWearColors.TomatoSoft,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (state.isLoading) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 14.dp)
                    ) {
                        CircularProgressIndicator(
                            indicatorColor = NiblWearColors.Tomato,
                            trackColor = NiblWearColors.SurfaceHigh,
                            modifier = Modifier.size(30.dp)
                        )
                        Text("Finding foods…", color = NiblWearColors.Cream, fontSize = 13.sp)
                    }
                }
            } else if (state.error != null) {
                item {
                    Text(
                        text = state.error,
                        color = NiblWearColors.Error,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else if (state.matches.isEmpty()) {
                item {
                    Text(
                        text = "No matches found.",
                        color = NiblWearColors.Muted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            } else {
                items(state.matches, key = { it.id }) { food ->
                    val defaultMacros = food.macrosFor(food.defaultQuantity, food.defaultUnit)
                    val subtitle = buildString {
                        append("${defaultMacros.calories} kcal · ")
                        append(formatWearPortion(food.defaultQuantity, food.defaultUnit))
                        if (!food.brand.isNullOrBlank()) {
                            append(" · ${food.brand}")
                        }
                    }
                    Chip(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectFood(food) },
                        label = {
                            Text(
                                text = food.name,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = subtitle,
                                fontSize = 11.sp,
                                color = NiblWearColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = ChipDefaults.secondaryChipColors(
                            backgroundColor = NiblWearColors.SurfaceHigh,
                            contentColor = NiblWearColors.Cream
                        )
                    )
                }
            }

            if (!state.isLoading) {
                item {
                    CompactChip(
                        onClick = onSearchAgain,
                        label = { Text("Search Again", fontSize = 12.sp) },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Search again",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = ChipDefaults.secondaryChipColors(
                            backgroundColor = NiblWearColors.Surface,
                            contentColor = NiblWearColors.TomatoSoft
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortionEditorScreen(
    state: PortionEditorUiState,
    onStepQuantity: (Int) -> Unit,
    onQuickQuantity: (Float) -> Unit,
    onPickUnit: () -> Unit,
    onPickMeal: () -> Unit,
    onLog: () -> Unit
) {
    val food = state.food ?: return
    val macros = food.macrosFor(state.quantity, state.unit)
    val unitOpt = food.unitOption(state.unit)
    val quickAmounts = unitOpt?.quickAmounts.orEmpty().take(4)
    val listState = rememberScalingLazyListState()
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable(),
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 1. Food name + live macro readout
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = food.name,
                        color = NiblWearColors.Cream,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (!food.brand.isNullOrBlank()) {
                        Text(
                            text = food.brand.orEmpty(),
                            color = NiblWearColors.Muted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${macros.calories} kcal",
                        color = NiblWearColors.TomatoSoft,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("P ${macros.protein}g", color = NiblWearColors.Protein, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text("C ${macros.carbs}g", color = NiblWearColors.Carbs, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text("F ${macros.fat}g", color = NiblWearColors.Fat, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 2. Quantity Stepper (-  [1.5 cup]  +) with rotary crown support
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(NiblWearColors.Surface)
                        .onRotaryScrollEvent { event ->
                            rotaryAccum += event.verticalScrollPixels
                            val threshold = 48f
                            if (rotaryAccum >= threshold) {
                                rotaryAccum = 0f
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStepQuantity(+1)
                            } else if (rotaryAccum <= -threshold) {
                                rotaryAccum = 0f
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStepQuantity(-1)
                            }
                            true
                        }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStepQuantity(-1)
                        },
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.secondaryButtonColors(
                            backgroundColor = NiblWearColors.SurfaceHigh
                        )
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease", modifier = Modifier.size(18.dp))
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = formatWearQuantity(state.quantity),
                            color = NiblWearColors.Cream,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = wearUnitLabel(state.unit, state.quantity),
                            color = NiblWearColors.Muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStepQuantity(+1)
                        },
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.secondaryButtonColors(
                            backgroundColor = NiblWearColors.SurfaceHigh
                        )
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase", modifier = Modifier.size(18.dp))
                    }
                }
            }

            // 3. Quick-amount chips
            if (quickAmounts.isNotEmpty()) {
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        quickAmounts.forEach { amt ->
                            val selected = kotlin.math.abs(amt - state.quantity) < 0.01f
                            CompactChip(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onQuickQuantity(amt)
                                },
                                label = {
                                    Text(
                                        text = formatWearQuantity(amt),
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = if (selected) {
                                    ChipDefaults.primaryChipColors(
                                        backgroundColor = NiblWearColors.Tomato,
                                        contentColor = NiblWearColors.OnTomato
                                    )
                                } else {
                                    ChipDefaults.secondaryChipColors(
                                        backgroundColor = NiblWearColors.SurfaceHigh,
                                        contentColor = NiblWearColors.Cream
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // 4. Unit Selector
            if (food.units.size > 1) {
                item {
                    Chip(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onPickUnit,
                        label = { Text("Unit: ${state.unit}", fontSize = 12.sp) },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Scale,
                                contentDescription = "Unit",
                                tint = NiblWearColors.TomatoSoft,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = ChipDefaults.secondaryChipColors(
                            backgroundColor = NiblWearColors.Surface,
                            contentColor = NiblWearColors.Cream
                        )
                    )
                }
            }

            // 5. Meal Selector
            item {
                Chip(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onPickMeal,
                    label = { Text("Meal: ${state.meal.name}", fontSize = 12.sp) },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Restaurant,
                            contentDescription = "Meal",
                            tint = NiblWearColors.Carbs,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(
                        backgroundColor = NiblWearColors.Surface,
                        contentColor = NiblWearColors.Cream
                    )
                )
            }

            // 6. Primary Log Button
            item {
                Chip(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isLogging,
                    onClick = onLog,
                    label = {
                        Text(
                            text = if (state.isLogging) "Logging…" else "Log ${macros.calories} kcal",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    icon = {
                        if (state.isLogging) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                indicatorColor = NiblWearColors.OnTomato
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Log food",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    colors = ChipDefaults.primaryChipColors(
                        backgroundColor = NiblWearColors.Tomato,
                        contentColor = NiblWearColors.OnTomato
                    )
                )
            }
        }
    }
}

@Composable
fun UnitPickerScreen(
    units: List<String>,
    selectedUnit: String,
    onSelect: (String) -> Unit
) {
    val listState = rememberScalingLazyListState()
    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Text("Select Unit", color = NiblWearColors.TomatoSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            items(units) { unit ->
                val isSelected = unit.equals(selectedUnit, ignoreCase = true)
                Chip(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onSelect(unit) },
                    label = { Text(unit, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                    colors = if (isSelected) {
                        ChipDefaults.primaryChipColors(backgroundColor = NiblWearColors.Tomato, contentColor = NiblWearColors.OnTomato)
                    } else {
                        ChipDefaults.secondaryChipColors(backgroundColor = NiblWearColors.SurfaceHigh, contentColor = NiblWearColors.Cream)
                    }
                )
            }
        }
    }
}

@Composable
fun MealPickerScreen(
    meals: List<WearMealOption>,
    selectedMealId: String,
    onSelect: (WearMealOption) -> Unit
) {
    val listState = rememberScalingLazyListState()
    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Text("Select Meal", color = NiblWearColors.Carbs, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            items(meals, key = { it.id }) { meal ->
                val isSelected = meal.id == selectedMealId
                Chip(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onSelect(meal) },
                    label = { Text(meal.name, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                    colors = if (isSelected) {
                        ChipDefaults.primaryChipColors(backgroundColor = NiblWearColors.Tomato, contentColor = NiblWearColors.OnTomato)
                    } else {
                        ChipDefaults.secondaryChipColors(backgroundColor = NiblWearColors.SurfaceHigh, contentColor = NiblWearColors.Cream)
                    }
                )
            }
        }
    }
}

@Composable
fun LogConfirmationScreen(
    state: PortionEditorUiState,
    onUndo: () -> Unit,
    onDone: () -> Unit
) {
    val res = state.logResult
    Scaffold(timeText = { TimeText() }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (state.undone) {
                Text("Removed", color = NiblWearColors.Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(res?.foodName.orEmpty(), color = NiblWearColors.Cream, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                CompactChip(
                    onClick = onDone,
                    label = { Text("Done") },
                    colors = ChipDefaults.primaryChipColors(backgroundColor = NiblWearColors.Tomato, contentColor = NiblWearColors.OnTomato)
                )
            } else if (res?.success == true) {
                Text("Logged ✓", color = NiblWearColors.Success, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = res.foodName,
                    color = NiblWearColors.Cream,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "${res.portionLabel} · ${res.calories} kcal",
                    color = NiblWearColors.Muted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = res.mealName,
                    color = NiblWearColors.Carbs,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactChip(
                        enabled = !state.isUndoing && !res.entryId.isNullOrBlank(),
                        onClick = onUndo,
                        label = { Text(if (state.isUndoing) "…" else "Undo", fontSize = 11.sp) },
                        icon = { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", modifier = Modifier.size(14.dp)) },
                        colors = ChipDefaults.secondaryChipColors(backgroundColor = NiblWearColors.SurfaceHigh, contentColor = NiblWearColors.Cream)
                    )
                    CompactChip(
                        onClick = onDone,
                        label = { Text("Done", fontSize = 11.sp) },
                        colors = ChipDefaults.primaryChipColors(backgroundColor = NiblWearColors.Tomato, contentColor = NiblWearColors.OnTomato)
                    )
                }
            } else {
                Text("Couldn't log", color = NiblWearColors.Error, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(res?.error ?: "Try again.", color = NiblWearColors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                CompactChip(
                    onClick = onDone,
                    label = { Text("Back") },
                    colors = ChipDefaults.secondaryChipColors(backgroundColor = NiblWearColors.SurfaceHigh, contentColor = NiblWearColors.Cream)
                )
            }
        }
    }
}
