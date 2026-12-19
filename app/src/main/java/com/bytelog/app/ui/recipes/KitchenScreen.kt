package com.bytelog.app.ui.recipes

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DinnerDining
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.discipline.DisciplineConfig
import com.bytelog.app.data.family.FamilyTableDish
import com.bytelog.app.data.family.FamilyTableRepository
import com.bytelog.app.data.local.model.MealTemplate
import com.bytelog.app.data.local.model.RecipeDetails
import com.bytelog.app.data.local.model.TemplateIngredient
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.ui.components.ScreenHeader
import com.bytelog.app.ui.components.rememberScrollFraction
import com.bytelog.app.ui.theme.ByteOnTomato
import com.bytelog.app.ui.theme.ByteTomato
import com.bytelog.app.ui.theme.LocalByteExtraColors
import com.bytelog.app.ui.theme.fluidBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.URL
import java.time.LocalDate
import kotlin.math.roundToInt

private val kitchenJson = Json { ignoreUnknownKeys = true }

/**
 * Kitchen Mode: shows the live 12-hour "Family Table" (1-tap portion logging for any household member)
 * and a rich recipe gallery with images, macro/ingredient overviews, recipe detail links, and "Log to Family Table".
 */
@Composable
fun KitchenScreen(
    templates: List<MealTemplate>,
    detailsByTemplateId: Map<String, RecipeDetails>,
    familyTable: FamilyTableRepository,
    settingsRepository: SettingsRepository,
    eatenTodayCalories: Float,
    onOpenRecipe: (String) -> Unit,
    onImportRecipe: () -> Unit,
    onOpenShoppingList: () -> Unit,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val extra = LocalByteExtraColors.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }

    val kitchenDishes by familyTable.dishes.collectAsState()
    val now = com.bytelog.app.ui.kitchen.rememberNowMs()
    val tableDishes = remember(kitchenDishes, now) { kitchenDishes.filter { it.onTable(now) } }
    val fridgeDishes = remember(kitchenDishes, now) { kitchenDishes.filter { it.inFridge(now) }.sortedBy { it.fridgeUntilMs } }
    fun remove(dish: FamilyTableDish) {
        scope.launch {
            val onTable = dish.onTable()
            familyTable.removeDish(dish)
            val r = snackbar.showSnackbar(
                if (onTable) "Cleared ${dish.name} off the table" else "${dish.name} is out of the fridge",
                actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short
            )
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) familyTable.restoreDish(dish)
        }
    }
    val discipline by settingsRepository.disciplineConfig.collectAsState(initial = DisciplineConfig())
    val kitchenClosed = discipline.isKitchenClosed(eatenTodayCalories = eatenTodayCalories)

    LaunchedEffect(Unit) {
        familyTable.refresh()
    }

    Scaffold(
        modifier = Modifier.fluidBackdrop(),
        containerColor = Color.Transparent,
        snackbarHost = { com.bytelog.app.ui.components.SwipeableSnackbarHost(snackbar) },
        topBar = {
            ScreenHeader(
                title = "Kitchen",
                subtitle = if (kitchenClosed) "Kitchen closed until midnight" else "${templates.size} recipes · ${tableDishes.size} on the table · ${fridgeDishes.size} in the fridge",
                onBack = onBack,
                fraction = rememberScrollFraction(listState),
                actions = {
                    IconButton(onClick = {
                        val todayStr = LocalDate.now().toString()
                        scope.launch {
                            settingsRepository.updateDisciplineConfig { cur ->
                                if (kitchenClosed) {
                                    cur.copy(kitchenClosedManualDate = null, kitchenReopenedDate = todayStr)
                                } else {
                                    cur.copy(kitchenClosedManualDate = todayStr, kitchenReopenedDate = null)
                                }
                            }
                            snackbar.showSnackbar(if (kitchenClosed) "Kitchen reopened" else "Kitchen closed until midnight")
                        }
                    }) {
                        Icon(
                            imageVector = if (kitchenClosed) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (kitchenClosed) "Reopen kitchen" else "Close kitchen",
                            tint = if (kitchenClosed) ByteTomato else cs.onSurface
                        )
                    }
                    IconButton(onClick = onImportRecipe) {
                        Icon(Icons.Default.Add, contentDescription = "Import recipe", tint = cs.onSurface)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Live 12-hour Family Table
            item(key = "family_table_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.DinnerDining, contentDescription = null, tint = ByteTomato, modifier = Modifier.size(20.dp))
                        Text("ON THE FAMILY TABLE (12H)", color = cs.primary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    }
                    OutlinedButton(onClick = onOpenShoppingList, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                        Text("Shopping List", fontSize = 12.sp)
                    }
                }
            }

            if (tableDishes.isEmpty()) {
                item(key = "family_table_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(cs.surfaceContainer)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Nothing on the table right now", color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Tap \"Family Table\" on any recipe below to put it out for the next 12 hours so anyone in your family can log a plate in one tap. After that the leftovers move to the fridge for 10 days.",
                            color = cs.onSurfaceVariant,
                            fontSize = 12.5.sp
                        )
                    }
                }
            } else {
                items(tableDishes, key = { "table_${it.id}" }) { dish ->
                    FamilyTableDishCard(
                        dish = dish,
                        onLogPortion = { servings ->
                            scope.launch {
                                val logged = familyTable.logFromTable(dish, servings)
                                snackbar.showSnackbar("Logged ${servings}× ${logged.foodName} (${logged.calories.roundToInt()} kcal)")
                            }
                        },
                        onOpenRecipe = dish.recipeId?.let { id -> { onOpenRecipe(id) } },
                        onRemove = { remove(dish) },
                        nowMs = now,
                    )
                }
            }

            // 2. The fridge: table dishes move here after 12 hours and stay 10 days, or until marked gone
            if (fridgeDishes.isNotEmpty()) {
                item(key = "fridge_header") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Default.Kitchen, contentDescription = null, tint = cs.primary, modifier = Modifier.size(20.dp))
                        Text("IN THE FRIDGE (10 DAYS)", color = cs.primary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    }
                }
                items(fridgeDishes, key = { "fridge_${it.id}" }) { dish ->
                    FamilyTableDishCard(
                        dish = dish,
                        onLogPortion = { servings ->
                            scope.launch {
                                val logged = familyTable.logFromTable(dish, servings)
                                snackbar.showSnackbar("Logged ${servings}× ${logged.foodName} (${logged.calories.roundToInt()} kcal)")
                            }
                        },
                        onOpenRecipe = dish.recipeId?.let { id -> { onOpenRecipe(id) } },
                        onRemove = { remove(dish) },
                        nowMs = now,
                    )
                }
            }

            // 3. Recipes Gallery
            item(key = "recipes_header") {
                Spacer(Modifier.height(4.dp))
                Text(
                    "YOUR RECIPES (${templates.size})",
                    color = cs.primary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }

            if (templates.isEmpty()) {
                item(key = "recipes_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(cs.surfaceContainer)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.RestaurantMenu, contentDescription = null, tint = cs.primary, modifier = Modifier.size(32.dp))
                        Text("No recipes yet", color = cs.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Import a recipe URL, ask Balaam's Donkey to build one, or pull your recipes from Sparky Fitness in Settings.",
                            color = cs.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                        Button(onClick = onImportRecipe, colors = ButtonDefaults.buttonColors(containerColor = ByteTomato)) {
                            Text("Import a Recipe", color = ByteOnTomato, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                items(templates, key = { "rec_${it.id}" }) { template ->
                    val details = detailsByTemplateId[template.id]
                    KitchenRecipeCard(
                        template = template,
                        details = details,
                        proteinColor = extra.protein,
                        carbsColor = extra.carbs,
                        fatColor = extra.fat,
                        onOpen = { onOpenRecipe(template.id) },
                        onPutOnTable = {
                            scope.launch {
                                familyTable.postRecipe(template, details?.imageUrl).fold(
                                    onSuccess = { snackbar.showSnackbar("Put \"${template.name}\" on the Family Table for 12 hours!") },
                                    onFailure = { snackbar.showSnackbar("Couldn't post: ${it.message}") }
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun FamilyTableDishCard(
    dish: FamilyTableDish,
    onLogPortion: (Float) -> Unit,
    onOpenRecipe: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    nowMs: Long = System.currentTimeMillis(),
) {
    val cs = MaterialTheme.colorScheme
    val extra = LocalByteExtraColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(cs.surfaceContainerHigh)
            .let { if (onOpenRecipe != null) it.clickable(onClick = onOpenRecipe) else it }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(ByteTomato.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Restaurant, contentDescription = null, tint = ByteTomato, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(dish.name, color = cs.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Cooked by ${dish.cookedByName} · ${dish.whereLabel(nowMs)}",
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Text(
                "${dish.caloriesPerServing.roundToInt()} kcal",
                color = cs.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("P ${dish.proteinPerServing.roundToInt()}g", color = extra.protein, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("C ${dish.carbsPerServing.roundToInt()}g", color = extra.carbs, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("F ${dish.fatPerServing.roundToInt()}g", color = extra.fat, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("per serving", color = cs.onSurfaceVariant, fontSize = 12.sp)
            if (onRemove != null) {
                Spacer(Modifier.weight(1f))
                Text(
                    if (dish.onTable(nowMs)) "Clear" else "Not in fridge",
                    color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onRemove).padding(horizontal = 6.dp)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f to "½×", 1f to "1×", 1.5f to "1.5×", 2f to "2×").forEach { (mult, label) ->
                FilledTonalButton(
                    onClick = { onLogPortion(mult) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Log $label", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun KitchenRecipeCard(
    template: MealTemplate,
    details: RecipeDetails?,
    proteinColor: Color,
    carbsColor: Color,
    fatColor: Color,
    onOpen: () -> Unit,
    onPutOnTable: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val servings = template.totalServings.coerceAtLeast(1f)
    val kcal = (template.calories / servings).roundToInt()
    val pro = (template.protein / servings).roundToInt()
    val carb = (template.carbs / servings).roundToInt()
    val fat = (template.fat / servings).roundToInt()
    val ingredients = remember(template.foodsJson) {
        runCatching { kitchenJson.decodeFromString<List<TemplateIngredient>>(template.foodsJson) }.getOrDefault(emptyList())
    }
    val heroImage by rememberRemoteImage(details?.imageUrl)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(cs.surfaceContainer)
            .clickable(onClick = onOpen)
    ) {
        if (heroImage != null) {
            Box(Modifier.fillMaxWidth().height(150.dp)) {
                Image(
                    bitmap = heroImage!!,
                    contentDescription = template.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                )
                Text(
                    "$kcal kcal / serving",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(template.name, color = cs.onSurface, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(
                        "${servings.roundToInt()} servings",
                        details?.prepTimeMinutes?.let { "prep ${it}m" },
                        details?.cookTimeMinutes?.let { "cook ${it}m" },
                        ingredients.takeIf { it.isNotEmpty() }?.let { "${it.size} ingredients" },
                    ).joinToString(" · ")
                    Text(meta, color = cs.onSurfaceVariant, fontSize = 12.sp)
                }
                if (heroImage == null) {
                    Text("$kcal kcal", color = cs.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("P ${pro}g", color = proteinColor, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text("C ${carb}g", color = carbsColor, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text("F ${fat}g", color = fatColor, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }

            if (ingredients.isNotEmpty()) {
                Text(
                    ingredients.take(4).joinToString(", ") { it.foodName } + if (ingredients.size > 4) " +${ingredients.size - 4} more" else "",
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpen,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Recipe Details", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onPutOnTable,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ByteTomato, contentColor = ByteOnTomato)
                ) {
                    Icon(Icons.Default.DinnerDining, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Family Table", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun rememberRemoteImage(url: String?) = produceState<ImageBitmap?>(initialValue = null, key1 = url) {
    val clean = url?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return@produceState
    value = withContext(Dispatchers.IO) {
        runCatching {
            URL(clean).openStream().use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()
    }
}
