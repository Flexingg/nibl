package com.bytelog.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.repository.ShoppingAmount
import com.bytelog.app.data.repository.ShoppingItem
import com.bytelog.app.data.repository.ShoppingList
import com.bytelog.app.data.repository.StorePrice
import com.bytelog.app.ui.components.PriceDialog
import com.bytelog.app.ui.components.ScreenHeader
import com.bytelog.app.ui.components.rememberScrollFraction
import com.bytelog.app.ui.theme.fluidBackdrop
import com.bytelog.app.ui.viewmodel.ShoppingListViewModel
import androidx.compose.ui.semantics.customActions
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What to buy for the food planned over the next few days: one line per food with the amount needed, grouped by
 * store, with what it should cost where you've saved a price. Tick things off as they go in the cart.
 */
@Composable
fun ShoppingListScreen(viewModel: ShoppingListViewModel, onBack: () -> Unit, onScanReceipt: () -> Unit = {}, onBestValue: () -> Unit = {}) {
    val s by viewModel.state.collectAsState()
    val message by viewModel.message.collectAsState()
    val sort by viewModel.sort.collectAsState()
    val groupByAisle by viewModel.groupByAisle.collectAsState()
    val shoppingMode by viewModel.shoppingMode.collectAsState()
    val customItems by viewModel.customItems.collectAsState()
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val list = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<ShoppingItem?>(null) }
    var showRemoved by remember { mutableStateOf(false) }
    var showInCart by remember { mutableStateOf(false) }
    var newItemText by remember { mutableStateOf("") }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // Keep screen awake while in-store Shopping Mode is active
    androidx.compose.runtime.DisposableEffect(shoppingMode) {
        val window = (context as? android.app.Activity)?.window
        if (shoppingMode) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (shoppingMode) window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun markInStockWithUndo(i: ShoppingItem) {
        viewModel.remove(i)
        scope.launch {
            val r = snackbar.showSnackbar("Marked ${i.name} as in stock", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short)
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) viewModel.remove(i, removed = false)
        }
    }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.messageShown() } }

    editing?.let { item ->
        PriceDialog(
            title = item.name,
            initial = item.price?.toStorePrice(),
            units = item.units,
            onSave = { viewModel.savePrice(item, it); editing = null },
            onDismiss = { editing = null }
        )
    }

    val activeCustom = customItems.filter { !it.inStock }
    val inStockCustom = customItems.filter { it.inStock }
    val totalActiveCount = s.list.items.size + activeCustom.size
    val totalCheckedCount = s.list.items.count { it.key in s.checked } + activeCustom.count { it.checked }

    Scaffold(
        modifier = Modifier.fluidBackdrop(),
        containerColor = Color.Transparent,
        snackbarHost = { com.bytelog.app.ui.components.SwipeableSnackbarHost(snackbar) },
        topBar = {
            ScreenHeader(
                title = if (shoppingMode) "In-Store Mode" else "Shopping list",
                subtitle = if (shoppingMode) "$totalCheckedCount of $totalActiveCount in cart · screen stays awake" else rangeLabel(s.from, s.to),
                onBack = onBack,
                fraction = rememberScrollFraction(list),
                actions = {
                    androidx.compose.material3.FilterChip(
                        selected = shoppingMode,
                        onClick = viewModel::toggleShoppingMode,
                        label = { Text(if (shoppingMode) "Exit Shop" else "Shop Mode", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                    )
                    if (!shoppingMode) {
                        IconButton(onClick = onBestValue) { Icon(Icons.Default.Savings, contentDescription = "Best value foods", tint = cs.onSurface) }
                        IconButton(onClick = onScanReceipt) { Icon(Icons.Default.ReceiptLong, contentDescription = "Prices from a receipt", tint = cs.onSurface) }
                        if (totalActiveCount > 0) IconButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, viewModel.shareText())
                            context.startActivity(Intent.createChooser(send, "Share shopping list").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) { Icon(Icons.Default.Share, contentDescription = "Share the list", tint = cs.onSurface) }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = list, modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (shoppingMode && totalActiveCount > 0) {
                item(key = "shop_progress") {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cs.primaryContainer).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Shopping Progress", color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("$totalCheckedCount / $totalActiveCount", color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (totalCheckedCount.toFloat() / totalActiveCount.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = cs.primary,
                            trackColor = cs.onPrimaryContainer.copy(alpha = 0.2f),
                        )
                    }
                }
            }

            if (!shoppingMode) {
                item(key = "range") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(3, 7, 14).forEach { n -> RangeChip("$n days", s.days == n) { viewModel.setDays(n) } }
                        Spacer(Modifier.weight(1f))
                        RangeChip(if (groupByAisle) "By aisle" else "By store", true) { viewModel.setGroupByAisle(!groupByAisle) }
                    }
                }
                item(key = "add_custom") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.OutlinedTextField(
                            value = newItemText,
                            onValueChange = { newItemText = it },
                            placeholder = { Text("Add random item (e.g. Paper towels, Milk)", fontSize = 13.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        androidx.compose.material3.Button(
                            onClick = {
                                viewModel.addCustomItem(newItemText)
                                newItemText = ""
                            },
                            enabled = newItemText.isNotBlank(),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Add", fontWeight = FontWeight.Bold) }
                    }
                }
            }

            if (!s.loading && totalActiveCount == 0) {
                item(key = "empty") {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ShoppingCart, contentDescription = null, tint = cs.primary, modifier = Modifier.size(32.dp))
                        val done = s.removed.isNotEmpty() || inStockCustom.isNotEmpty()
                        Text(if (done) "All stocked up" else "Nothing on your shopping list", color = cs.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (done) "Everything planned is marked in stock or already in your cart."
                            else "Plan meals for the days ahead or add random items above.",
                            color = cs.onSurfaceVariant, fontSize = 13.sp
                        )
                    }
                }
            }

            if (!shoppingMode && s.list.items.isNotEmpty()) {
                item(key = "summary") { Summary(s) { viewModel.clearChecks() } }
                item(key = "sort") { com.bytelog.app.ui.components.ValueMetricChips(sort, viewModel::setSort, noneLabel = if (groupByAisle) "By aisle" else "By store") }
            }

            val metric = if (shoppingMode) null else sort
            if (metric != null) {
                val ranked = s.list.items.sortedByDescending { it.value?.perDollar(metric) ?: -1f }
                val best = ranked.firstOrNull()?.value?.perDollar(metric)?.takeIf { it > 0f }
                items(ranked, key = { it.key }) { i ->
                    SwipeOff(i, onRemove = { markInStockWithUndo(i) }) {
                        ItemRow(i, i.key in s.checked, onToggle = { viewModel.toggle(i) }, onPrice = { editing = i }, metric = metric, best = best)
                    }
                }
            } else if (groupByAisle || shoppingMode) {
                // Group meal-plan items + custom items cleanly by grocery aisle
                val visiblePlanItems = if (shoppingMode) s.list.items.filter { it.key !in s.checked } else s.list.items
                val visibleCustomItems = if (shoppingMode) activeCustom.filter { !it.checked } else activeCustom
                val aisles = (visiblePlanItems.map { com.bytelog.app.data.repository.IngredientAisle.classify(it.name) } +
                    visibleCustomItems.map { it.aisle }).distinct().sortedBy { it.sortOrder }

                aisles.forEach { aisle ->
                    val planInAisle = visiblePlanItems.filter { com.bytelog.app.data.repository.IngredientAisle.classify(it.name) == aisle }
                    val customInAisle = visibleCustomItems.filter { it.aisle == aisle }
                    item(key = "aisle:${aisle.name}") {
                        Text(
                            aisle.label.uppercase(),
                            color = cs.primary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                        )
                    }
                    planInAisle.forEach { i ->
                        item(key = i.key) {
                            SwipeOff(i, onRemove = { markInStockWithUndo(i) }) {
                                Column {
                                    ItemRow(i, i.key in s.checked, onToggle = { viewModel.toggle(i) }, onPrice = { if (!shoppingMode) editing = i })
                                    if (!shoppingMode) {
                                        Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.End) {
                                            androidx.compose.material3.TextButton(
                                                onClick = { markInStockWithUndo(i) },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                            ) { Text("Mark In Stock", fontSize = 11.5.sp) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    customInAisle.forEach { c ->
                        item(key = "custom:${c.id}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(cs.surfaceContainer)
                                    .clickable { viewModel.toggleCustomChecked(c.id) }
                                    .padding(horizontal = 14.dp, vertical = if (shoppingMode) 16.dp else 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(if (shoppingMode) 28.dp else 24.dp)
                                        .clip(CircleShape)
                                        .background(if (c.checked) cs.primary else Color.Transparent)
                                        .border(2.dp, if (c.checked) cs.primary else cs.outline, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (c.checked) Icon(Icons.Default.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    c.name,
                                    color = cs.onSurface,
                                    fontSize = if (shoppingMode) 16.sp else 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    textDecoration = if (c.checked) TextDecoration.LineThrough else TextDecoration.None,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!shoppingMode) {
                                    androidx.compose.material3.TextButton(onClick = { viewModel.setCustomInStock(c.id, true) }) {
                                        Text("In stock", fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            } else s.list.byStore.forEach { (store, items) ->
                item(key = "store:${store ?: ""}") {
                    Row(Modifier.padding(start = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Storefront, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(store ?: "No store set", color = cs.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        val cost = items.sumOf { it.cost ?: 0.0 }
                        if (cost > 0) Text("  ·  ${ShoppingList.money(cost)}", color = cs.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
                items.forEach { i ->
                    item(key = i.key) {
                        SwipeOff(i, onRemove = { markInStockWithUndo(i) }) {
                            ItemRow(i, i.key in s.checked, onToggle = { viewModel.toggle(i) }, onPrice = { editing = i })
                        }
                    }
                }
            }

            // In Shopping Mode, show checked items cleanly in an "In Cart" drawer at the bottom
            if (shoppingMode && totalCheckedCount > 0) {
                item(key = "in_cart") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            (if (showInCart) "Hide" else "Show") + " $totalCheckedCount in cart",
                            color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { showInCart = !showInCart }.padding(horizontal = 4.dp, vertical = 10.dp)
                        )
                        if (showInCart) {
                            s.list.items.filter { it.key in s.checked }.forEach { i ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainer.copy(alpha = 0.55f)).clickable { viewModel.toggle(i) }.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(i.name, color = cs.onSurfaceVariant, fontSize = 14.sp, textDecoration = TextDecoration.LineThrough, modifier = Modifier.weight(1f))
                                    Text("Undo", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            activeCustom.filter { it.checked }.forEach { c ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainer.copy(alpha = 0.55f)).clickable { viewModel.toggleCustomChecked(c.id) }.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(c.name, color = cs.onSurfaceVariant, fontSize = 14.sp, textDecoration = TextDecoration.LineThrough, modifier = Modifier.weight(1f))
                                    Text("Undo", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            val totalInStock = s.removed.size + inStockCustom.size
            if (!shoppingMode && totalInStock > 0) {
                item(key = "removed") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            (if (showRemoved) "Hide" else "Show") + " $totalInStock in stock",
                            color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { showRemoved = !showRemoved }.padding(horizontal = 4.dp, vertical = 10.dp)
                        )
                        if (showRemoved) {
                            s.removed.forEach { r ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainer.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(r.name, color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, textDecoration = TextDecoration.LineThrough)
                                    Text(
                                        "Need to buy", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { viewModel.remove(r, removed = false) }.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            inStockCustom.forEach { c ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainer.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(c.name, color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, textDecoration = TextDecoration.LineThrough)
                                    Text(
                                        "Need to buy", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { viewModel.setCustomInStock(c.id, false) }.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Swipe an item either way to take it off the list: bought, or already in the cupboard. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SwipeOff(item: ShoppingItem, onRemove: () -> Unit, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val state = androidx.compose.material3.rememberSwipeToDismissBoxState(
        confirmValueChange = { v -> if (v != androidx.compose.material3.SwipeToDismissBoxValue.Settled) { onRemove(); true } else false },
        positionalThreshold = { it * 0.35f }
    )
    androidx.compose.material3.SwipeToDismissBox(
        state = state,
        modifier = Modifier.semantics {
            customActions = listOf(androidx.compose.ui.semantics.CustomAccessibilityAction("Take ${item.name} off the list") { onRemove(); true })
        },
        backgroundContent = {
            val toEnd = state.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd
            Row(
                Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(cs.tertiaryContainer).padding(horizontal = 20.dp),
                horizontalArrangement = if (toEnd) Arrangement.Start else Arrangement.End, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = cs.onTertiaryContainer)
                Spacer(Modifier.width(8.dp))
                Text(if (toEnd) "Bought it" else "Have it", color = cs.onTertiaryContainer, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    ) { content() }
}

private fun rangeLabel(from: String, to: String): String = runCatching {
    val f = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
    "${LocalDate.parse(from).format(f)} – ${LocalDate.parse(to).format(f)}"
}.getOrDefault("")

@Composable
private fun RangeChip(label: String, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Text(
        label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) cs.onPrimary else cs.onSurface,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) cs.primary else cs.surfaceContainerHigh)
            .clickable(role = Role.Tab, onClickLabel = "Show $label") { onClick() }
            .heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
private fun Summary(s: ShoppingListViewModel.State, onClearTicks: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${s.left} of ${s.list.items.size} to get", color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                val total = s.list.total
                Text(
                    when {
                        s.list.priced == 0 -> "Tap an item to add its store and price"
                        s.list.priced < s.list.items.size -> "About ${ShoppingList.money(total)} · ${s.list.items.size - s.list.priced} without a price"
                        else -> "About ${ShoppingList.money(total)}"
                    },
                    color = cs.onSurfaceVariant, fontSize = 13.sp
                )
            }
            if (s.checked.isNotEmpty() || s.removed.isNotEmpty()) {
                Text(
                    if (s.removed.isNotEmpty()) "Reset list" else "Clear ticks", color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClearTicks).padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ItemRow(
    i: ShoppingItem, checked: Boolean, onToggle: () -> Unit, onPrice: () -> Unit,
    metric: com.bytelog.app.data.repository.ValueMetric = com.bytelog.app.data.repository.ValueMetric.PROTEIN, best: Float? = null
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cs.surfaceContainer)
            .clickable(onClickLabel = "Store and price", onClick = onPrice)
            .padding(start = 4.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Checkbox, onClick = onToggle)
                .semantics { contentDescription = "Got ${i.name}"; stateDescription = if (checked) "Ticked" else "Not ticked" },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(24.dp).clip(CircleShape)
                    .background(if (checked) cs.primary else Color.Transparent)
                    .border(2.dp, if (checked) cs.primary else cs.outline, CircleShape),
                contentAlignment = Alignment.Center
            ) { if (checked) Icon(Icons.Default.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(16.dp)) }
        }
        Column(Modifier.weight(1f).alpha(if (checked) 0.55f else 1f)) {
            Text(
                i.name + (i.brand?.let { " · $it" } ?: ""),
                color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textDecoration = if (checked) TextDecoration.LineThrough else null
            )
            val days = i.days.size
            Text(
                "${i.amountLabel} · ${if (days == 1) "1 day" else "$days days"}",
                color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val p = i.price
            when {
                i.buyLabel != null ->
                    Text(i.buyLabel!!, color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                p?.price != null ->
                    Text("${ShoppingList.money(p.price.toDouble())}${p.quantity?.let { q -> " for ${ShoppingAmount.trim(q.toDouble())} ${p.unit.orEmpty()}" } ?: ""} · amounts don't convert", color = cs.onSurfaceVariant, fontSize = 12.sp)
                else -> Text("Add price", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            i.value?.let { v ->
                com.bytelog.app.ui.components.ValueLine(v, metric, Modifier.padding(top = 2.dp))
                if (best != null) com.bytelog.app.ui.components.ValueBar(v.perDollar(metric) / best, Modifier.padding(top = 4.dp, end = 8.dp))
            }
        }
        i.cost?.let { Text(ShoppingList.money(it), color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
    }
}
