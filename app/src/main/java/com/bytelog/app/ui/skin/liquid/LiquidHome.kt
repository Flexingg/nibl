package com.bytelog.app.ui.skin.liquid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.data.repository.FitOption
import com.bytelog.app.ui.skin.AppSkin
import com.bytelog.app.ui.skin.FeatureGroup
import com.bytelog.app.ui.skin.HomeActions
import com.bytelog.app.ui.skin.LocalLiquidPalette
import com.bytelog.app.ui.skin.LiquidPalette
import com.bytelog.app.ui.skin.SaltDisplay
import com.bytelog.app.ui.skin.SaltMono
import com.bytelog.app.ui.skin.SaltSans
import com.bytelog.app.ui.skin.SharedSkinSheets
import com.bytelog.app.ui.skin.SkinSheets
import com.bytelog.app.ui.skin.dayLabel
import com.bytelog.app.ui.skin.features
import com.bytelog.app.ui.skin.fmtInt
import com.bytelog.app.ui.skin.foodEmoji
import com.bytelog.app.ui.skin.mealForLogging
import com.bytelog.app.ui.skin.rememberSkinUndo
import com.bytelog.app.ui.skin.shortFoodName
import com.bytelog.app.ui.theme.LocalReduceMotion
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Looking inside the vessels: closed, peeking while held, or locked open (after a long hold) for editing. */
private enum class Xray { Closed, Peeking, Locked }

/** How long a hold takes to lock the vessels open: quick enough to feel snappy, long enough not to fire on a peek. */
internal const val LOCK_MS = 750

/**
 * The Liquid skin's home: calories and protein as two asymmetric vessels that fill with layered liquid (one layer
 * per food), a docked search pill that logs in one tap, carbs and fat as slim tubes, and a hydration tank you swipe
 * a bottle at a time. Hold a vessel to see the foods inside; keep holding a moment to lock it open, then swipe a food
 * away or tap it for its nutrition. Everything else the app does lives in a drawer pulled up from the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiquidHomeScreen(
    viewModel: DiaryViewModel,
    actions: HomeActions,
    entryPhotos: com.bytelog.app.data.remote.EntryPhotos?,
    recipesViewModel: com.bytelog.app.ui.viewmodel.RecipesViewModel? = null,
    familyTable: com.bytelog.app.data.family.FamilyTableRepository? = null,
    familyViewModel: com.bytelog.app.ui.viewmodel.FamilyViewModel? = null,
    onPickSkin: (AppSkin) -> Unit,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val p = LocalLiquidPalette.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current

    val summary by viewModel.dailySummary.collectAsState()
    val entries by viewModel.entriesForDate.collectAsState()
    val date by viewModel.selectedDate.collectAsState()
    val mealTypes by viewModel.mealTypes.collectAsState()
    val waterOz by viewModel.waterTotalOz.collectAsState()
    val waterTarget by viewModel.targetWaterOz.collectAsState()
    val containerOz by viewModel.defaultContainerOz.collectAsState()
    val containerName by viewModel.defaultContainerName.collectAsState()
    val waterLogs by viewModel.waterLogsForDate.collectAsState()

    val snackbar = remember { SnackbarHostState() }
    val undo = rememberSkinUndo(viewModel, snackbar)
    val sheets = remember { SkinSheets() }
    var pickedMeal by remember { mutableStateOf<MealType?>(null) }
    val logMeal = mealForLogging(pickedMeal, mealTypes)
    if (recipesViewModel != null) LaunchedEffect(recipesViewModel) { recipesViewModel.messages.collect { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } }
    LaunchedEffect(viewModel) { viewModel.syncMessage.collect { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } }
    // Family Table dishes, fridge leftovers and meal prep, as chips under the search pill
    val (shelf, shelfItems) = com.bytelog.app.ui.kitchen.rememberKitchenShelf(
        table = familyTable, recipes = recipesViewModel,
        onLogged = { undo.announceLogged(com.bytelog.app.data.repository.LoggedBatch(listOf(it), it.mealName)) },
        onMessage = { msg, action ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg, action, duration = androidx.compose.material3.SnackbarDuration.Short) == androidx.compose.material3.SnackbarResult.ActionPerformed
        },
        onOpenKitchen = actions.kitchen
    )

    var xray by remember { mutableStateOf(Xray.Closed) }
    val holdProgress = remember { Animatable(0f) }
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var detail by remember { mutableStateOf<FoodEntry?>(null) }
    // The last food shown, so the card keeps its content while it animates away
    var shownDetail by remember { mutableStateOf<FoodEntry?>(null) }
    if (detail != null && detail != shownDetail) shownDetail = detail
    var drawer by remember { mutableStateOf(false) }

    // One clock drives every wave; reading it only inside draw code redraws the canvases without recomposing
    val time: State<Float> = produceState(0f, reduceMotion) {
        if (reduceMotion) return@produceState
        val start = androidx.compose.animation.core.withInfiniteAnimationFrameNanos { it }
        while (true) androidx.compose.animation.core.withInfiniteAnimationFrameNanos { value = (it - start) / 1_000_000_000f }
    }
    // Adding or removing food sloshes the liquid
    val slosh = remember { Animatable(3f) }
    LaunchedEffect(summary.totalCalories, summary.totalProtein) {
        slosh.snapTo(min(13f, slosh.value + 6f))
        slosh.animateTo(2.8f, tween(1600))
    }

    fun startHold() {
        if (xray == Xray.Locked) return
        xray = Xray.Peeking
        holdJob?.cancel()
        holdJob = scope.launch {
            holdProgress.snapTo(0f)
            holdProgress.animateTo(1f, tween(LOCK_MS, easing = LinearEasing))
            xray = Xray.Locked
            holdProgress.snapTo(0f)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    fun endHold() {
        holdJob?.cancel()
        scope.launch { holdProgress.snapTo(0f) }
        if (xray == Xray.Peeking) xray = Xray.Closed
    }

    val calRatio = if (summary.targetCalories > 0) summary.totalCalories / summary.targetCalories else 0f
    val proRatio = if (summary.targetProtein > 0) summary.totalProtein / summary.targetProtein else 0f
    val calLevel by animateFloatAsState(calRatio.coerceIn(0f, 1f), spring(dampingRatio = 0.55f, stiffness = 40f), label = "cal")
    val proLevel by animateFloatAsState(proRatio.coerceIn(0f, 1f), spring(dampingRatio = 0.55f, stiffness = 40f), label = "pro")
    val ordered = remember(entries) { entries.sortedBy { it.createdAt } }

    Box(Modifier.fillMaxSize().background(p.paper)) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(top = 6.dp, bottom = 6.dp)
        ) {
            LiquidTopBar(
                p = p, date = date, locked = xray == Xray.Locked,
                onDone = { xray = Xray.Closed; detail = null },
                onPrev = { viewModel.changeDay(-1) }, onNext = { viewModel.changeDay(1) },
                onToday = { viewModel.setDate(java.time.LocalDate.now().toString()) }
            )
            Spacer(Modifier.height(12.dp))
            SearchPill(
                p = p, viewModel = viewModel, meal = logMeal.second, mealTypes = mealTypes,
                onPickMeal = { pickedMeal = it },
                onLog = { food -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); viewModel.logFood(food, logMeal.first, logMeal.second) { undo.announceLogged(it) } },
                onLogFit = { fit -> viewModel.logFit(fit, logMeal.first, logMeal.second) { undo.announceLogged(it) } },
                onSearchAll = { q -> actions.search(logMeal.first, logMeal.second, date, q) },
                onScan = { actions.barcode(logMeal.first, logMeal.second, date) },
                onPhoto = { actions.photo(logMeal.first, logMeal.second, date) },
                onAssistant = actions.chat
            )
            if (shelfItems.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                KitchenRow(
                    p = p, items = shelfItems, meal = logMeal.second,
                    onLog = { item, n -> shelf.log(item, n, date, logMeal.first, logMeal.second) },
                    onRemove = { shelf.remove(it) },
                    onOpen = { item ->
                        when (item) {
                            is com.bytelog.app.ui.kitchen.ShelfItem.Dish -> item.dish.recipeId?.let(actions.openRecipe) ?: actions.kitchen()
                            is com.bytelog.app.ui.kitchen.ShelfItem.Prep -> actions.kitchen()
                        }
                    }
                )
            }
            Spacer(Modifier.height(12.dp))
            com.bytelog.app.ui.diary.StreakCard(viewModel, actions.reports)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Vessel(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        title = "Calories", p = p, isCal = true,
                        shape = RoundedCornerShape(topStart = 40.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 40.dp),
                        level = calLevel, entries = ordered, valueOf = { it.calories },
                        valueText = fmtInt(summary.totalCalories), goalText = "/ ${fmtInt(summary.targetCalories)} kcal",
                        over = calRatio > 1f, xray = xray, holdProgress = holdProgress.value, time = time, slosh = slosh.value,
                        itemLabel = { fmtInt(it.calories) },
                        onPress = ::startHold, onRelease = ::endHold,
                        onTap = { detail = it }, onSwipeAway = { undo.removeWithUndo(listOf(it)) }
                    )
                    Vessel(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        title = "Protein", p = p, isCal = false,
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 40.dp, bottomStart = 40.dp, bottomEnd = 20.dp),
                        level = proLevel, entries = ordered, valueOf = { it.protein },
                        valueText = "${fmtInt(summary.totalProtein)}g", goalText = "/ ${fmtInt(summary.targetProtein)}g goal",
                        over = false, xray = xray, holdProgress = holdProgress.value, time = time, slosh = slosh.value,
                        itemLabel = { "${fmtInt(it.protein)}g" },
                        onPress = ::startHold, onRelease = ::endHold,
                        onTap = { detail = it }, onSwipeAway = { undo.removeWithUndo(listOf(it)) }
                    )
                }
                // Nutrition facts for one food, over the vessels (as the locked x-ray's tap target)
                androidx.compose.animation.AnimatedVisibility(
                    visible = detail != null,
                    enter = fadeIn() + scaleIn(initialScale = 0.92f, animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f)),
                    exit = fadeOut() + scaleOut(targetScale = 0.96f)
                ) {
                    val e = shownDetail ?: return@AnimatedVisibility
                    DetailCard(
                        p = p, entry = e, targetCal = summary.targetCalories, targetPro = summary.targetProtein,
                        onClose = { detail = null },
                        onRemove = { detail = null; undo.removeWithUndo(listOf(e)) },
                        onEdit = { detail = null; sheets.editing = e },
                        onAgain = { viewModel.duplicateEntryToNow(e); detail = null }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            MacroTubes(p = p, carbs = summary.totalCarbs, carbsTarget = summary.targetCarbs, fat = summary.totalFat, fatTarget = summary.targetFat, time = time)
            Spacer(Modifier.height(10.dp))
            HydrationTank(
                p = p, oz = waterOz, targetOz = waterTarget, containerOz = containerOz.takeIf { it > 0f } ?: 20f, containerName = containerName,
                time = time,
                onAdd = { n -> repeat(n) { viewModel.quickAddWaterOz(containerOz.takeIf { it > 0f } ?: 20f, null, containerName) } },
                onRemove = { n -> waterLogs.sortedByDescending { it.loggedAt ?: "" }.take(n).forEach { viewModel.deleteWaterLog(it) } },
                onOpen = { sheets.water = true }
            )
            DrawerHandle(p = p, onOpen = { drawer = true })
        }

        com.bytelog.app.ui.components.SwipeableSnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 140.dp, start = 18.dp, end = 18.dp)
        ) { data ->
            Snackbar(data, shape = RoundedCornerShape(24.dp), containerColor = p.ink, contentColor = p.paper, actionColor = if (dark) p.proInk else p.proEdge.copy(alpha = 1f))
        }
    }

    if (drawer) {
        EverythingDrawer(
            p = p, viewModel = viewModel, actions = actions, date = date,
            mealFor = { logMeal },
            onWeight = { drawer = false; sheets.weight = true },
            onWater = { drawer = false; sheets.water = true },
            onPickSkin = onPickSkin,
            onDismiss = { drawer = false }
        )
    }
    SharedSkinSheets(sheets, viewModel, actions, undo, entryPhotos, familyViewModel = familyViewModel, snackbarHostState = snackbar)
}

// -----------------------------------------------------------------------------------------------------------------
// Top bar
// -----------------------------------------------------------------------------------------------------------------

@Composable
private fun LiquidTopBar(p: LiquidPalette, date: String, locked: Boolean, onDone: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onToday: () -> Unit) {
    val label = dayLabel(date)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).rotate(-4f).shadow(2.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(p.primary),
            contentAlignment = Alignment.Center
        ) { Text("S", color = p.onPrimary, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 21.sp) }
        Spacer(Modifier.width(10.dp))
        Column(
            Modifier.weight(1f).pointerInput(Unit) {
                // Swipe the title sideways to move between days
                var dx = 0f
                detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = { if (dx > 80f) onPrev() else if (dx < -80f) onNext() }) { c, d -> c.consume(); dx += d }
            }.clickable(enabled = label != "Today", onClick = onToday)
        ) {
            Text(
                (if (locked) label else "Daily balance · $label").uppercase(), color = p.inkMuted, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold,
                fontSize = 10.sp, letterSpacing = 1.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Salt", color = p.ink, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 25.sp, letterSpacing = (-0.5).sp, lineHeight = 26.sp)
                Text(".", color = p.calDeep, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 25.sp, lineHeight = 26.sp)
            }
        }
        AnimatedVisibility(locked, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Text(
                "✓ Done", color = p.onPrimary, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp,
                modifier = Modifier.padding(end = 6.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(p.primary).clickable(onClick = onDone).padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        RoundIcon(p, Icons.Default.ChevronLeft, "Previous day", onPrev)
        Spacer(Modifier.width(4.dp))
        RoundIcon(p, Icons.Default.ChevronRight, "Next day", onNext)
    }
}

@Composable
private fun RoundIcon(p: LiquidPalette, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(p.chipStrong.copy(alpha = 0.7f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, tint = p.ink, modifier = Modifier.size(20.dp)) }
}

// -----------------------------------------------------------------------------------------------------------------
// Docked search pill + suggestion chips
// -----------------------------------------------------------------------------------------------------------------

@Composable
private fun SearchPill(
    p: LiquidPalette,
    viewModel: DiaryViewModel,
    meal: String,
    mealTypes: List<MealType>,
    onPickMeal: (MealType) -> Unit,
    onLog: (FoodItem) -> Unit,
    onLogFit: (FitOption) -> Unit,
    onSearchAll: (String) -> Unit,
    onScan: () -> Unit,
    onPhoto: () -> Unit,
    onAssistant: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun openSearch() { runCatching { focus.requestFocus() }; keyboard?.show() }
    val recent by viewModel.availableFoods.collectAsState()
    val fits by viewModel.whatFits.collectAsState()
    val results by remember(query) {
        if (query.isBlank()) kotlinx.coroutines.flow.flowOf(emptyList<FoodItem>()) else viewModel.searchFoods(query)
    }.collectAsState(initial = emptyList())

    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .shadow(if (focused) 0.dp else 6.dp, RoundedCornerShape(28.dp), ambientColor = p.primary, spotColor = p.primary.copy(alpha = 0.3f))
                .clip(RoundedCornerShape(28.dp))
                .background(if (focused) p.card else p.chip)
                .border(2.dp, if (focused) p.primary else Color.Transparent, RoundedCornerShape(28.dp))
                .clickable { openSearch() }
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(p.proTint.copy(alpha = 1f)), contentAlignment = Alignment.Center) {
                Text("+", color = p.proInk, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text(
                    "Add food to $meal…", color = p.inkMuted.copy(alpha = 0.8f), fontFamily = SaltSans,
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = p.ink, fontFamily = SaltSans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                    cursorBrush = SolidColor(p.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) onSearchAll(query.trim()) }),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).focusRequester(focus).onFocusChanged { focused = it.isFocused; if (it.isFocused) keyboard?.show() }
                )
            }
            if (query.isNotEmpty() || focused) {
                PillText(p, if (query.isNotEmpty()) "Clear" else "Close") { query = ""; focusManager.clearFocus() }
            } else {
                PillIcon(p, Icons.Default.QrCodeScanner, "Scan a barcode", onScan)
                PillIcon(p, Icons.Default.PhotoCamera, "Log from a photo", onPhoto)
                PillIcon(p, Icons.Default.AutoAwesome, "Ask the assistant", onAssistant)
            }
        }
        AnimatedVisibility(focused || query.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(top = 10.dp)) {
                // Which meal a tap adds to; tap to move through the day's meals
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Adding to", color = p.inkMuted, fontFamily = SaltSans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    Spacer(Modifier.width(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(mealTypes, key = { it.id }) { m ->
                            val on = m.name == meal
                            Text(
                                m.name, color = if (on) p.onPrimary else p.ink, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp,
                                modifier = Modifier.clip(CircleShape).background(if (on) p.primary else p.chipStrong).clickable { onPickMeal(m) }.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 2.dp)) {
                    if (query.isBlank()) {
                        items(fits.take(3).withIndex().toList(), key = { "fit" + it.index }) { (_, fit) ->
                            FoodChip(p, "✨", "Fits: " + shortFoodName(fit.foods.firstOrNull()?.foodName ?: fit.label) + if (fit.foods.size > 1) " +${fit.foods.size - 1}" else "", fit.calories, fit.protein) { onLogFit(fit) }
                        }
                        items(recent.take(12), key = { "r" + it.id }) { f -> FoodChip(p, foodEmoji(f.name), shortFoodName(f.name), servingCal(f), servingPro(f)) { onLog(f) } }
                    } else {
                        items(results.take(10), key = { "q" + it.id }) { f -> FoodChip(p, foodEmoji(f.name), shortFoodName(f.name), servingCal(f), servingPro(f)) { onLog(f) } }
                        item("all") {
                            Column(
                                Modifier.clip(RoundedCornerShape(20.dp)).background(p.primary).clickable { onSearchAll(query.trim()) }.padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text("Search everywhere ›", color = p.onPrimary, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                Text("USDA · Open Food Facts", color = p.onPrimary.copy(alpha = 0.75f), fontFamily = SaltMono, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun servingCal(f: FoodItem): Float = com.bytelog.app.ui.logging.Portions.macros(f, com.bytelog.app.ui.logging.Portions.defaultFor(f)).calories
private fun servingPro(f: FoodItem): Float = com.bytelog.app.ui.logging.Portions.macros(f, com.bytelog.app.ui.logging.Portions.defaultFor(f)).protein

@Composable
private fun PillIcon(p: LiquidPalette, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = p.inkMuted, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun PillText(p: LiquidPalette, text: String, onClick: () -> Unit) {
    Text(
        text.uppercase(), color = p.inkMuted, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, letterSpacing = 1.sp,
        modifier = Modifier.clip(CircleShape).background(p.chipStrong).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
private fun FoodChip(p: LiquidPalette, emoji: String, name: String, cal: Float, pro: Float, tag: String? = null, warn: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "chip")
    Row(
        Modifier
            .scale(s)
            .shadow(1.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(p.chip)
            .border(1.dp, p.chipStrong, RoundedCornerShape(20.dp))
            .pointerInput(onClick, onLongClick) {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onTap = { onClick() },
                    onLongPress = onLongClick?.let { l -> { _ -> l() } }
                )
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(emoji, fontSize = 16.sp)
        Spacer(Modifier.width(8.dp))
        Column {
            if (tag != null) Text(tag, color = if (warn) p.calDeep else p.primary, fontFamily = SaltMono, fontWeight = FontWeight.Bold, fontSize = 9.sp, letterSpacing = 0.6.sp, maxLines = 1)
            Text(name, color = p.ink, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1)
            Row {
                Text("${fmtInt(cal)}kcal • ", color = p.inkMuted, fontFamily = SaltMono, fontSize = 10.sp)
                Text("${fmtInt(pro)}g", color = p.proDeep, fontFamily = SaltMono, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
        }
    }
}

// -----------------------------------------------------------------------------------------------------------------
// Kitchen: the Family Table, the fridge and meal prep, a tap from logging
// -----------------------------------------------------------------------------------------------------------------

@Composable
private fun KitchenRow(
    p: LiquidPalette,
    items: List<com.bytelog.app.ui.kitchen.ShelfItem>,
    meal: String,
    onLog: (com.bytelog.app.ui.kitchen.ShelfItem, Float) -> Unit,
    onRemove: (com.bytelog.app.ui.kitchen.ShelfItem) -> Unit,
    onOpen: (com.bytelog.app.ui.kitchen.ShelfItem) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
        modifier = Modifier.semantics { contentDescription = "From the kitchen: tap to log one to $meal, hold for more" }
    ) {
        items(items, key = { it.key }) { item ->
            var menu by remember { mutableStateOf(false) }
            Box {
                FoodChip(
                    p, item.emoji, shortFoodName(item.name), item.calories, item.protein,
                    tag = "${item.badge} · ${item.detail}".uppercase(), warn = item.warn,
                    onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (item.quickLogs) onLog(item, 1f) else onOpen(item)
                }
                com.bytelog.app.ui.kitchen.ShelfMenu(menu, item, onDismiss = { menu = false }, onLog = { onLog(item, it) }, onRemove = { onRemove(item) }, onOpen = { onOpen(item) })
            }
        }
    }
}

// -----------------------------------------------------------------------------------------------------------------
// Vessels
// -----------------------------------------------------------------------------------------------------------------

@Composable
private fun Vessel(
    modifier: Modifier,
    title: String,
    p: LiquidPalette,
    isCal: Boolean,
    shape: Shape,
    level: Float,
    entries: List<FoodEntry>,
    valueOf: (FoodEntry) -> Float,
    valueText: String,
    goalText: String,
    over: Boolean,
    xray: Xray,
    holdProgress: Float,
    time: State<Float>,
    slosh: Float,
    itemLabel: (FoodEntry) -> String,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onTap: (FoodEntry) -> Unit,
    onSwipeAway: (FoodEntry) -> Unit
) {
    val tint = if (isCal) p.calTint else p.proTint
    val edge = if (isCal) p.calEdge else p.proEdge
    val deep = if (isCal) p.calDeep else p.proDeep
    val ink = if (isCal) p.calInk else p.proInk
    val liquid = if (isCal) p.calLiquid else p.proLiquid
    val locked = xray == Xray.Locked
    val visible = xray != Xray.Closed
    // The expressive hold: a gentle breathing squeeze while held, a lift when locked open
    val breathe = if (xray == Xray.Peeking) 1f - 0.025f * ((sin(time.value * 7f) + 1f) / 2f) else 1f
    val lift by animateFloatAsState(if (locked) 1.01f else 1f, spring(dampingRatio = 0.5f, stiffness = 300f), label = "lift")
    val layers = remember(entries) { entries.map(valueOf).filter { it > 0f } }

    Box(
        modifier
            .scale(breathe * lift)
            .shadow(3.dp, shape, ambientColor = deep.copy(alpha = 0.2f), spotColor = deep.copy(alpha = 0.15f))
            .clip(shape)
            .background(tint)
            .border(2.dp, if (locked) deep else edge, shape)
            .pointerInput(locked) {
                if (locked) return@pointerInput
                detectTapGestures(onPress = { onPress(); tryAwaitRelease(); onRelease() })
            }
            .semantics { contentDescription = "$title $valueText $goalText. Hold to see the foods inside; keep holding to lock it open." }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawVesselLiquid(level, layers, liquid, deep, time.value, slosh, if (visible) 0.35f else 1f, isCal)
        }
        // Hold progress toward locking
        Box(Modifier.fillMaxWidth(holdProgress).height(5.dp).background(deep))
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, color = ink, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp,
                    modifier = Modifier.shadow(1.dp, CircleShape).clip(CircleShape).background(p.label).padding(horizontal = 10.dp, vertical = 4.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (locked) "Open" else "Hold", color = deep, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp,
                    modifier = Modifier.clip(CircleShape).background(p.label.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (visible) {
                    if (entries.isEmpty()) {
                        Text(
                            "Nothing logged yet", color = p.inkMuted, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(p.label.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 18.dp)
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(entries.asReversed(), key = { it.id }) { e ->
                                XrayItem(p, e, itemLabel(e), deep, edge, interactive = locked, onTap = { onTap(e) }, onSwipeAway = { onSwipeAway(e) })
                            }
                        }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().shadow(1.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)).background(p.card)
                    .border(1.dp, edge.copy(alpha = 0.5f), RoundedCornerShape(22.dp)).padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(valueText, color = if (over) p.calDeep else ink, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 26.sp, lineHeight = 28.sp, letterSpacing = (-0.5).sp, maxLines = 1)
                Text(goalText, color = deep, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun XrayItem(p: LiquidPalette, e: FoodEntry, value: String, deep: Color, edge: Color, interactive: Boolean, onTap: () -> Unit, onSwipeAway: () -> Unit) {
    val offset = remember { Animatable(0f) }
    // Followed synchronously while dragging, so a quick fling is judged on where the finger really went
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val x = if (dragging) dragX else offset.value
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 60.dp.toPx() }
    val fade = with(LocalDensity.current) { 110.dp.toPx() }
    Row(
        Modifier
            .fillMaxWidth()
            .offset { IntOffset(x.roundToInt(), 0) }
            .alpha(max(0.2f, 1f - abs(x) / fade))
            .shadow(1.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(p.card)
            .border(1.dp, edge, RoundedCornerShape(18.dp))
            .then(
                if (!interactive) Modifier else Modifier
                    .pointerInput(e.id) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragX = 0f; dragging = true },
                            onDragEnd = {
                                val end = dragX
                                dragging = false
                                if (abs(end) > threshold) onSwipeAway()
                                scope.launch {
                                    offset.snapTo(end)
                                    if (abs(end) > threshold) offset.animateTo(if (end > 0) fade * 1.5f else -fade * 1.5f, tween(160))
                                    else offset.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 500f))
                                }
                            },
                            onDragCancel = { val end = dragX; dragging = false; scope.launch { offset.snapTo(end); offset.animateTo(0f) } }
                        ) { c, d -> c.consume(); dragX += d }
                    }
                    .clickable(onClick = onTap)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(foodEmoji(e.foodName), fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        Text(shortFoodName(e.foodName), color = p.ink, fontFamily = SaltSans, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(4.dp))
        Text(value, color = deep, fontFamily = SaltMono, fontWeight = FontWeight.Bold, fontSize = 10.sp)
    }
}

/**
 * Layered liquid: one band per food (stacked in the order eaten), a white ribbon between bands, a double sine
 * surface that sloshes when food is added, and a crisp crest line.
 */
private fun DrawScope.drawVesselLiquid(level: Float, layers: List<Float>, palette: List<Color>, crest: Color, t: Float, amp: Float, alpha: Float, isCal: Boolean) {
    if (level <= 0.005f) return
    val w = size.width; val h = size.height
    val dpx = density
    val phase = t * 2.7f + if (isCal) 0f else 1.8f
    val top = h - h * level
    fun surfaceY(x: Float): Float {
        val xd = x / dpx
        return max(12f * dpx, top + (sin(xd * 0.035f + phase) * amp + cos(xd * 0.02f - phase * 0.7f) * amp * 0.5f) * dpx)
    }
    val path = Path().apply {
        moveTo(0f, h)
        var x = 0f
        while (x <= w) { lineTo(x, surfaceY(x)); x += 3f * dpx }
        lineTo(w, surfaceY(w)); lineTo(w, h); close()
    }
    val count = min(max(layers.size, 2), 6)
    val stops = Array(count) { i -> (i.toFloat() / (count - 1)) to palette[i % palette.size].copy(alpha = palette[i % palette.size].alpha * alpha) }
    drawPath(path, Brush.verticalGradient(*stops, startY = top, endY = h))
    // Ribbons between foods
    val total = layers.sum().takeIf { it > 0f } ?: 1f
    val fill = h * level
    clipPath(path) {
        var acc = 0f
        layers.dropLast(1).forEachIndexed { i, v ->
            acc += v / total
            val y = h - fill * acc
            val ribbon = Path()
            var x = 0f
            while (x <= w) {
                val ry = y + sin((x / dpx) * 0.03f + phase + i) * 2.2f * dpx
                if (x == 0f) ribbon.moveTo(x, ry) else ribbon.lineTo(x, ry)
                x += 6f * dpx
            }
            drawPath(ribbon, Color.White.copy(alpha = 0.45f * alpha), style = Stroke(1.5f * dpx))
        }
    }
    val crestPath = Path()
    var x = 0f
    while (x <= w) { val y = surfaceY(x); if (x == 0f) crestPath.moveTo(x, y) else crestPath.lineTo(x, y); x += 3f * dpx }
    drawPath(crestPath, crest.copy(alpha = 0.45f * alpha), style = Stroke(2f * dpx))
}

// -----------------------------------------------------------------------------------------------------------------
// Nutrition facts card
// -----------------------------------------------------------------------------------------------------------------

@Composable
private fun DetailCard(
    p: LiquidPalette, entry: FoodEntry, targetCal: Float, targetPro: Float,
    onClose: () -> Unit, onRemove: () -> Unit, onEdit: () -> Unit, onAgain: () -> Unit
) {
    val time = remember(entry) {
        entry.entryTime?.take(5)?.let { runCatching { java.time.LocalTime.parse(it).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a")) }.getOrNull() }
            ?: java.time.Instant.ofEpochMilli(entry.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
    }
    Column(
        Modifier.fillMaxSize().shadow(16.dp, RoundedCornerShape(36.dp)).clip(RoundedCornerShape(36.dp)).background(p.paper.copy(alpha = 0.97f))
            .border(2.dp, p.chipStrong, RoundedCornerShape(36.dp)).padding(18.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(22.dp)).background(p.proTint.copy(alpha = 1f)), contentAlignment = Alignment.Center) { Text(foodEmoji(entry.foodName), fontSize = 28.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("NUTRITION FACTS", color = p.primary, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, letterSpacing = 1.6.sp)
                Text(entry.foodName, color = p.ink, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 19.sp, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${com.bytelog.app.ui.logging.formatQuantity(entry.quantity)} ${entry.unit}" + (entry.brandName?.let { " · $it" } ?: ""), color = p.inkMuted, fontFamily = SaltSans, fontSize = 11.sp, maxLines = 1)
            }
            Box(Modifier.size(32.dp).clip(CircleShape).background(p.chipStrong).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Text("✕", color = p.ink, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Fact(Modifier.weight(1f), "Energy", "${fmtInt(entry.calories)} kcal", pct(entry.calories, targetCal), p.calTint.copy(alpha = 0.9f), p.calInk, p.calDeep, big = true)
            Fact(Modifier.weight(1f), "Protein", "${fmtInt(entry.protein)}g", pct(entry.protein, targetPro), p.proTint.copy(alpha = 1f), p.proInk, p.proDeep, big = true)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Fact(Modifier.weight(1f), "Carbs / Fat", "${fmtInt(entry.carbs)}g C • ${fmtInt(entry.fat)}g F", null, p.chip, p.ink, p.inkMuted, big = false)
            Fact(Modifier.weight(1f), "Logged", "${entry.mealName} · $time", null, p.chip, p.ink, p.inkMuted, big = false)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill(Modifier.weight(1f), "Remove", p.calTint.copy(alpha = 1f), p.calInk, onRemove)
            ActionPill(Modifier.weight(1f), "Edit", p.chipStrong, p.ink, onEdit)
            ActionPill(Modifier.weight(1f), "Log again", p.primary, p.onPrimary, onAgain)
        }
    }
}

private fun pct(v: Float, target: Float) = if (target > 0) "${(v / target * 100).roundToInt()}% of daily" else null

@Composable
private fun Fact(modifier: Modifier, label: String, value: String, sub: String?, bg: Color, ink: Color, accent: Color, big: Boolean) {
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(bg).padding(12.dp)) {
        Text(label.uppercase(), color = accent, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 9.sp, letterSpacing = 1.sp)
        if (big) Text(value, color = ink, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 22.sp, maxLines = 1)
        else Text(value, color = ink, fontFamily = SaltMono, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 2)
        sub?.let { Text(it, color = accent, fontFamily = SaltSans, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
    }
}

@Composable
private fun ActionPill(modifier: Modifier, text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(modifier.height(44.dp).clip(CircleShape).background(bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = fg, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
    }
}

// -----------------------------------------------------------------------------------------------------------------
// Carbs & fat tubes
// -----------------------------------------------------------------------------------------------------------------

@Composable
private fun MacroTubes(p: LiquidPalette, carbs: Float, carbsTarget: Float, fat: Float, fatTarget: Float, time: State<Float>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Tube(Modifier.weight(1f), "Carbs", carbs, carbsTarget, Color(0xFFFFCC80), if (p.dark) Color(0xFFFFCC80) else Color(0xFF6D4500), p, time)
        Tube(Modifier.weight(1f), "Fat", fat, fatTarget, Color(0xFFF48FB1), if (p.dark) Color(0xFFF8BBD0) else Color(0xFF8E2450), p, time)
    }
}

@Composable
private fun Tube(modifier: Modifier, label: String, value: Float, target: Float, color: Color, ink: Color, p: LiquidPalette, time: State<Float>) {
    val ratio by animateFloatAsState(if (target > 0) (value / target).coerceIn(0f, 1f) else 0f, spring(dampingRatio = 0.6f, stiffness = 60f), label = label)
    Box(
        modifier.height(38.dp).clip(CircleShape).background(p.chip).border(1.5.dp, color.copy(alpha = 0.6f), CircleShape)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val fw = size.width * ratio
            if (fw > 1f) {
                val path = Path().apply {
                    moveTo(0f, 0f)
                    var y = 0f
                    while (y <= size.height) { lineTo(max(0f, fw + sin(y / density * 0.12f + time.value * 3f) * 2.5f * density), y); y += 3f * density }
                    lineTo(0f, size.height); close()
                }
                drawPath(path, Brush.horizontalGradient(listOf(color.copy(alpha = 0.45f), color.copy(alpha = 0.8f)), endX = fw))
            }
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = ink, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Text("${fmtInt(value)}", color = ink, fontFamily = SaltMono, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(" / ${fmtInt(target)}g", color = ink.copy(alpha = 0.7f), fontFamily = SaltMono, fontSize = 10.sp)
        }
    }
}

// -----------------------------------------------------------------------------------------------------------------
// Hydration tank
// -----------------------------------------------------------------------------------------------------------------

@Composable
private fun HydrationTank(
    p: LiquidPalette, oz: Float, targetOz: Float, containerOz: Float, containerName: String, time: State<Float>,
    onAdd: (Int) -> Unit, onRemove: (Int) -> Unit, onOpen: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val stepPx = with(LocalDensity.current) { 45.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    val steps = (drag / stepPx).roundToInt()
    val shown = (oz + steps * containerOz).coerceIn(0f, max(targetOz * 1.6f, oz))
    LaunchedEffect(steps) { if (steps != 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    val target = if (targetOz > 0) targetOz else 100f
    val level by animateFloatAsState((shown / target).coerceIn(0f, 1f), spring(dampingRatio = 0.5f, stiffness = 120f), label = "water")
    val amp = remember { Animatable(4f) }
    LaunchedEffect(shown) { amp.snapTo(min(12f, amp.value + 5f)); amp.animateTo(2.5f, tween(1400)) }
    val segments = ceil(target / containerOz).toInt().coerceIn(2, 12)
    val bottles = (shown / containerOz)
    val name = containerName.ifBlank { "${containerOz.roundToInt()}oz bottle" }

    Box(
        Modifier
            .fillMaxWidth()
            .height(108.dp)
            .shadow(3.dp, RoundedCornerShape(34.dp), ambientColor = p.hydDeep.copy(alpha = 0.2f))
            .clip(RoundedCornerShape(34.dp))
            .background(p.hydTint)
            .border(2.dp, p.hydEdge, RoundedCornerShape(34.dp))
            .pointerInput(containerOz, oz) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        val s = (drag / stepPx).roundToInt()
                        if (s > 0) onAdd(min(s, 12)) else if (s < 0) onRemove(-s)
                        drag = 0f
                    },
                    onDragCancel = { drag = 0f }
                ) { c, d -> c.consume(); drag += d }
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { onOpen() }) }
            .semantics { contentDescription = "Water ${shown.roundToInt()} of ${target.roundToInt()} ounces. Swipe right to add a $name, left to take one back; tap for details." }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            for (i in 1 until segments) {
                val x = w / segments * i
                drawLine(p.hydDeep.copy(alpha = 0.16f), Offset(x, 14.dp.toPx()), Offset(x, h - 14.dp.toPx()), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            }
            val fw = w * level
            if (fw > 1f) {
                val ph = time.value * 3.6f
                fun edgeX(y: Float) = max(0f, fw + sin(y / density * 0.08f + ph) * amp.value * density)
                val path = Path().apply {
                    moveTo(0f, 0f)
                    var y = 0f
                    while (y <= h) { lineTo(edgeX(y), y); y += 4f * density }
                    lineTo(0f, h); close()
                }
                drawPath(path, Brush.linearGradient(listOf(p.hydLiquid[0], p.hydLiquid[1], p.hydLiquid[2]), start = Offset.Zero, end = Offset(fw + 15f, h)))
                val crest = Path()
                var y = 0f
                while (y <= h) { if (y == 0f) crest.moveTo(edgeX(y), y) else crest.lineTo(edgeX(y), y); y += 4f * density }
                drawPath(crest, p.hydDeep.copy(alpha = 0.45f), style = Stroke(2.dp.toPx()))
            }
        }
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Hydration • ${containerOz.roundToInt()}oz", color = p.hydInk, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp,
                    modifier = Modifier.shadow(1.dp, CircleShape).clip(CircleShape).background(p.label).padding(horizontal = 10.dp, vertical = 4.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (steps != 0) (if (steps > 0) "+$steps" else "$steps") + " ${if (abs(steps) == 1) "bottle" else "bottles"}" else "⇄ Swipe ${containerOz.roundToInt()}oz",
                    color = p.hydInk, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp,
                    modifier = Modifier.clip(CircleShape).background(p.hydEdge.copy(alpha = 0.45f)).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                Row(
                    Modifier.shadow(1.dp, CircleShape).clip(CircleShape).background(p.label).padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text("${shown.roundToInt()}", color = p.hydInk, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 22.sp)
                    Text(" oz", color = p.hydDeep, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
                    val b = (bottles * 10).roundToInt() / 10f
                    Text(
                        "  (${if (b % 1f == 0f) b.toInt().toString() else b.toString()} ${if (b == 1f) "bottle" else "bottles"})",
                        color = p.hydDeep, fontFamily = SaltSans, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "/ ${target.roundToInt()} oz", color = p.hydInk, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp,
                    modifier = Modifier.clip(CircleShape).background(p.label.copy(alpha = 0.8f)).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------------------------------------------
// Everything else: the pull-up drawer
// -----------------------------------------------------------------------------------------------------------------

@Composable
private fun DrawerHandle(p: LiquidPalette, onOpen: () -> Unit) {
    var dy by remember { mutableFloatStateOf(0f) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = { if (dy < -30f) onOpen() }) { c, d -> c.consume(); dy += d }
            }
            .clickable(onClick = onOpen)
            .padding(top = 8.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(p.inkMuted.copy(alpha = 0.4f)))
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.KeyboardArrowUp, null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
            Text("Plan · Kitchen · Body · Settings", color = p.inkMuted, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EverythingDrawer(
    p: LiquidPalette,
    viewModel: DiaryViewModel,
    actions: HomeActions,
    date: String,
    mealFor: () -> Pair<String, String>,
    onWeight: () -> Unit,
    onWater: () -> Unit,
    onPickSkin: (AppSkin) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val weight by viewModel.currentWeight.collectAsState()
    val unit by viewModel.weightUnit.collectAsState()
    val planned by viewModel.plannedEntries.collectAsState()
    val all = remember(actions, date) { actions.features(date, mealFor, onWeight) }
    val current = com.bytelog.app.ui.skin.LocalAppSkin.current
    fun go(f: () -> Unit) { onDismiss(); f() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = p.paper, shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Everything else", color = p.ink, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 26.sp)
            Text(dayLabel(date), color = p.inkMuted, fontFamily = SaltSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(Modifier.weight(1f), "Weight", weight?.let { "${"%.1f".format(it.weight)} ${it.unit}" } ?: "Log $unit", p.proTint.copy(alpha = 1f), p.proInk, onWeight)
                StatTile(Modifier.weight(1f), "Water log", "Bottles & history", p.hydTint, p.hydInk, onWater)
            }
            if (planned.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.calTint).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Planned for ${dayLabel(date).lowercase()}", color = p.calInk, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Text("${planned.size} foods · ${fmtInt(planned.sumOf { it.calories.toDouble() }.toFloat())} kcal", color = p.calDeep, fontFamily = SaltMono, fontSize = 11.sp)
                    }
                    ActionPill(Modifier.width(110.dp), "Eat them", p.calDeep, Color.White) { viewModel.eatPlanned(planned); onDismiss() }
                }
            }
            FeatureGroup.entries.forEach { g ->
                val items = all.filter { it.group == g && it.key != "weight" }
                if (items.isEmpty()) return@forEach
                Spacer(Modifier.height(16.dp))
                Text(g.label.uppercase(), color = p.primary, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, letterSpacing = 1.6.sp)
                Spacer(Modifier.height(8.dp))
                items.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { f ->
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(p.chip).clickable { go(f.open) }.padding(12.dp)
                            ) {
                                Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(p.chipStrong), contentAlignment = Alignment.Center) {
                                    Icon(f.icon, null, tint = p.primary, modifier = Modifier.size(19.dp))
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(f.label, color = p.ink, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(f.blurb, color = p.inkMuted, fontFamily = SaltSans, fontSize = 10.sp, maxLines = 2, lineHeight = 13.sp)
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("SKIN", color = p.primary, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, letterSpacing = 1.6.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppSkin.entries.forEach { s ->
                    val on = s == current
                    Text(
                        s.label, color = if (on) p.onPrimary else p.ink, fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp,
                        modifier = Modifier.clip(CircleShape).background(if (on) p.primary else p.chipStrong).clickable { onDismiss(); onPickSkin(s) }.padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatTile(modifier: Modifier, label: String, value: String, bg: Color, ink: Color, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(bg).clickable(onClick = onClick).padding(14.dp)) {
        Text(label.uppercase(), color = ink.copy(alpha = 0.75f), fontFamily = SaltSans, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, letterSpacing = 1.sp)
        Text(value, color = ink, fontFamily = SaltDisplay, fontWeight = FontWeight.Black, fontSize = 18.sp, maxLines = 1)
    }
}
