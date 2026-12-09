package com.bytelog.app.ui.family

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.ui.viewmodel.PickerState
import java.time.LocalTime
import kotlin.math.roundToInt

/** The meal that fits [hour] among [meals] (id, name): breakfast in the morning, and so on; the first otherwise. */
internal fun mealForHour(meals: List<Pair<String, String>>, hour: Int): Pair<String, String>? {
    val word = when (hour) { in 4..10 -> "breakfast"; in 11..15 -> "lunch"; in 16..20 -> "dinner"; else -> "snack" }
    return meals.firstOrNull { it.second.lowercase().startsWith(word) } ?: meals.firstOrNull()
}

/**
 * Logs food from the user's library straight into a family member's diary: search (the keyboard opens), pick a food,
 * set the servings and meal, add.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogForMemberSheet(
    member: FamilyMember,
    picker: PickerState,
    onSearch: (String) -> Unit,
    onAdd: (FoodItem, Float, Pair<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var chosen by remember { mutableStateOf<FoodItem?>(null) }
    var servings by remember { mutableFloatStateOf(1f) }
    var meal by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(Unit) { onSearch(picker.query) }
    LaunchedEffect(picker.meals) { if (meal == null) meal = mealForHour(picker.meals, LocalTime.now().hour) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Add food for ${member.displayName}", color = cs.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val food = chosen
            if (food == null) {
                OutlinedTextField(
                    value = picker.query, onValueChange = onSearch, singleLine = true,
                    placeholder = { Text("Search your library") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("member-food-search"),
                )
                LaunchedEffect(Unit) { runCatching { focus.requestFocus(); keyboard?.show() } }
                if (picker.results.isEmpty()) {
                    Text(
                        if (picker.query.isBlank()) "Your library is empty." else "Nothing in your library matches \"${picker.query}\".",
                        color = cs.onSurfaceVariant, fontSize = 13.sp,
                    )
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(picker.results, key = { it.id }) { f ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh)
                                .clickable { chosen = f; servings = 1f; keyboard?.hide() }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(f.name, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(f.brand, "${num(f.servingSize)} ${f.servingUnit}").joinToString(" · "),
                                    color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text("${f.calories.roundToInt()} kcal", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(food.name, color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${num(food.servingSize * servings)} ${food.servingUnit} · ${(food.calories * servings).roundToInt()} kcal · " +
                                "P ${(food.protein * servings).roundToInt()} C ${(food.carbs * servings).roundToInt()} F ${(food.fat * servings).roundToInt()}",
                            color = cs.onSurfaceVariant, fontSize = 12.5.sp,
                        )
                    }
                    TextButton(onClick = { chosen = null }) { Text("Change") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Servings", color = cs.onSurface, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { servings = (servings - 0.5f).coerceAtLeast(0.5f) }) { Icon(Icons.Default.Remove, "Fewer servings") }
                    Text(num(servings), color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp).testTag("member-servings"))
                    IconButton(onClick = { servings += 0.5f }) { Icon(Icons.Default.Add, "More servings") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    picker.meals.forEach { m ->
                        FilterChip(selected = meal?.first == m.first, onClick = { meal = m }, label = { Text(m.second) })
                    }
                }
                Spacer(Modifier.padding(2.dp))
                val target = meal ?: (picker.meals.firstOrNull() ?: ("snacks" to "Snacks"))
                Button(onClick = { onAdd(food, servings, target) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Add to ${member.displayName}'s ${target.second}")
                }
            }
        }
    }
}

private fun num(v: Float): String = if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else "%.1f".format(v)
