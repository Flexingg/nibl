package com.bytelog.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.material.icons.rounded.SearchOff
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.bytelog.wear.shared.WearFoodMatch
import com.bytelog.wear.shared.WearMacros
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
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = onSearchAgain,
                enabled = !state.isLoading,
                buttonSize = EdgeButtonSize.Small
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = "Search again")
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = if (state.query.isNotBlank()) "“${state.query}”" else "Search food",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            when {
                state.isLoading -> item { LoadingBlock("Finding foods…") }
                state.error != null -> item {
                    StatusMessage(
                        icon = Icons.Rounded.Close,
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer,
                        text = state.error
                    )
                }
                state.matches.isEmpty() -> item {
                    StatusMessage(
                        icon = Icons.Rounded.SearchOff,
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = "No matches found"
                    )
                }
                else -> items(state.matches, key = { it.id }) { food ->
                    val macros = food.macrosFor(food.defaultQuantity, food.defaultUnit)
                    val subtitle = buildString {
                        append(formatWearPortion(food.defaultQuantity, food.defaultUnit))
                        if (!food.brand.isNullOrBlank()) append(" · ${food.brand}")
                    }
                    FilledTonalButton(
                        onClick = { onSelectFood(food) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        icon = { CalorieBadge(macros.calories) },
                        label = {
                            Text(food.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                        secondaryLabel = {
                            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    )
                }
            }
        }
    }
}

/** Round badge with the calorie count, used as the leading "avatar" of a food result. */
@Composable
private fun CalorieBadge(calories: Int) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(scheme.primaryContainer),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (calories >= 1000) "${calories / 1000}k" else "$calories",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onPrimaryContainer,
            maxLines = 1
        )
        Text(
            text = "kcal",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize * 0.8f),
            color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
            maxLines = 1
        )
    }
}

@Composable
private fun StatusMessage(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    text: String
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconBadge(icon = icon, container = container, content = content, size = 40.dp, iconSize = 22.dp)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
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
    val quickAmounts = food.unitOption(state.unit)?.quickAmounts.orEmpty().take(4)
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    fun step(delta: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onStepQuantity(delta)
    }

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = onLog,
                enabled = !state.isLogging,
                buttonSize = EdgeButtonSize.Medium
            ) {
                if (state.isLogging) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp))
                } else {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("Log ${macros.calories}", modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    ) { contentPadding ->
        // The crown adjusts the portion (like a system picker); touch still scrolls the list.
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            rotaryScrollableBehavior = null,
            modifier = Modifier
                .onRotaryScrollEvent { event ->
                    rotaryAccum += event.verticalScrollPixels
                    val threshold = 48f
                    if (rotaryAccum >= threshold) {
                        rotaryAccum = 0f
                        step(+1)
                    } else if (rotaryAccum <= -threshold) {
                        rotaryAccum = 0f
                        step(-1)
                    }
                    true
                }
                .focusRequester(focusRequester)
                .focusable()
        ) {
            // Food name
            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = food.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        if (!food.brand.isNullOrBlank()) {
                            Text(
                                text = food.brand.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Stepper with a big live numeral: [-]  1.5 cup  [+]
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FilledTonalIconButton(
                        onClick = { step(-1) },
                        modifier = Modifier.size(IconButtonDefaults.SmallButtonSize)
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease")
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = formatWearQuantity(state.quantity),
                            style = MaterialTheme.typography.numeralMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                        Text(
                            text = wearUnitLabel(state.unit, state.quantity),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { step(+1) },
                        modifier = Modifier.size(IconButtonDefaults.SmallButtonSize)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase")
                    }
                }
            }

            // Live macro readout as tonal pills
            item {
                MacroPills(macros = macros, modifier = Modifier.transformedHeight(this, spec))
            }

            // Quick amounts
            if (quickAmounts.isNotEmpty()) {
                item {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                    ) {
                        quickAmounts.forEach { amt ->
                            val selected = kotlin.math.abs(amt - state.quantity) < 0.01f
                            CompactButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onQuickQuantity(amt)
                                },
                                colors = if (selected) {
                                    ButtonDefaults.buttonColors()
                                } else {
                                    ButtonDefaults.filledTonalButtonColors()
                                },
                                label = { Text(formatWearQuantity(amt)) }
                            )
                        }
                    }
                }
            }

            if (food.units.size > 1) {
                item {
                    FilledTonalButton(
                        onClick = onPickUnit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Scale, contentDescription = null) },
                        label = { Text("Unit") },
                        secondaryLabel = { Text(state.unit, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }

            item {
                FilledTonalButton(
                    onClick = onPickMeal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.Restaurant, contentDescription = null) },
                    label = { Text("Meal") },
                    secondaryLabel = { Text(state.meal.name, maxLines = 1) }
                )
            }
        }
    }
}

@Composable
private fun MacroPills(macros: WearMacros, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
    ) {
        MacroPill("P", macros.protein, NiblTones.Protein)
        MacroPill("C", macros.carbs, NiblTones.Carbs)
        MacroPill("F", macros.fat, NiblTones.Fat)
    }
}

@Composable
private fun MacroPill(letter: String, grams: Int, tone: MetricTone) {
    Text(
        text = "$letter ${grams}g",
        style = MaterialTheme.typography.labelMedium,
        color = tone.content,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(tone.container)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
fun UnitPickerScreen(
    units: List<String>,
    selectedUnit: String,
    onSelect: (String) -> Unit
) {
    OptionPickerScreen(
        title = "Unit",
        options = units,
        key = { it },
        label = { it },
        isSelected = { it.equals(selectedUnit, ignoreCase = true) },
        onSelect = onSelect
    )
}

@Composable
fun MealPickerScreen(
    meals: List<WearMealOption>,
    selectedMealId: String,
    onSelect: (WearMealOption) -> Unit
) {
    OptionPickerScreen(
        title = "Meal",
        options = meals,
        key = { it.id },
        label = { it.name },
        isSelected = { it.id == selectedMealId },
        onSelect = onSelect
    )
}

/** Single-choice list built from Material 3 radio buttons. */
@Composable
private fun <T> OptionPickerScreen(
    title: String,
    options: List<T>,
    key: (T) -> Any,
    label: (T) -> String,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec)
                ) { Text(title) }
            }
            items(options, key = key) { option ->
                RadioButton(
                    selected = isSelected(option),
                    onSelect = { onSelect(option) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(label(option), maxLines = 2, overflow = TextOverflow.Ellipsis) }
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
    val scheme = MaterialTheme.colorScheme
    val success = res?.success == true && !state.undone

    // A fixed, glanceable result screen: no scrolling, "Done" always hugging the bottom edge.
    ScreenScaffold {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 50.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
            ) {
                when {
                    state.undone -> IconBadge(
                        icon = Icons.AutoMirrored.Rounded.Undo,
                        container = scheme.surfaceContainerHigh,
                        content = scheme.onSurfaceVariant,
                        size = 40.dp,
                        iconSize = 22.dp
                    )
                    success -> IconBadge(
                        icon = Icons.Rounded.Check,
                        container = NiblSuccessContainer,
                        content = NiblSuccess,
                        size = 40.dp,
                        iconSize = 24.dp
                    )
                    else -> IconBadge(
                        icon = Icons.Rounded.Close,
                        container = scheme.errorContainer,
                        content = scheme.onErrorContainer,
                        size = 40.dp,
                        iconSize = 22.dp
                    )
                }
                Text(
                    text = when {
                        state.undone -> "Removed"
                        success -> "Logged"
                        else -> "Couldn't log"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = when {
                        state.undone -> scheme.onSurfaceVariant
                        success -> NiblSuccess
                        else -> scheme.error
                    }
                )
                Text(
                    text = if (success || state.undone) res?.foodName.orEmpty() else res?.error ?: "Try again.",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (success && res != null) {
                    Text(
                        text = "${res.portionLabel} · ${res.calories} kcal · ${res.mealName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                    CompactButton(
                        onClick = onUndo,
                        enabled = !state.isUndoing && !res.entryId.isNullOrBlank(),
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        icon = {
                            Icon(
                                Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.ExtraSmallIconSize)
                            )
                        },
                        label = { Text(if (state.isUndoing) "Undoing…" else "Undo") }
                    )
                }
            }
            EdgeButton(
                onClick = onDone,
                buttonSize = EdgeButtonSize.Small,
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Text(if (res?.success == true || state.undone) "Done" else "Back")
            }
        }
    }
}
