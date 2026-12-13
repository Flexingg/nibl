package com.bytelog.app.ui.skin.expressive

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.local.model.MealType
import com.bytelog.app.ui.diary.BlobShape
import com.bytelog.app.ui.diary.MorphingBlob
import com.bytelog.app.ui.diary.rememberWavePhase
import com.bytelog.app.ui.skin.AppSkin
import com.bytelog.app.ui.skin.Feature
import com.bytelog.app.ui.skin.FeatureGroup
import com.bytelog.app.ui.skin.HomeActions
import com.bytelog.app.ui.skin.LocalAppSkin
import com.bytelog.app.ui.skin.SharedSkinSheets
import com.bytelog.app.ui.skin.SkinSheets
import com.bytelog.app.ui.skin.SkinUndo
import com.bytelog.app.ui.skin.dayLabel
import com.bytelog.app.ui.skin.features
import com.bytelog.app.ui.skin.fmtInt
import com.bytelog.app.ui.skin.mealForLogging
import com.bytelog.app.ui.skin.rememberSkinUndo
import com.bytelog.app.ui.theme.LocalByteExtraColors
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import com.bytelog.app.ui.viewmodel.RecipesViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class Tab(val label: String, val on: ImageVector, val off: ImageVector) {
    TODAY("Today", Icons.Filled.Today, Icons.Outlined.Today),
    PLAN("Plan", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    KITCHEN("Kitchen", Icons.Filled.Kitchen, Icons.Outlined.Kitchen),
    YOU("You", Icons.Filled.Person, Icons.Outlined.Person)
}

/** Expressive motion: spatial springs that overshoot a little, effects that don't. */
private fun <T> bouncy() = spring<T>(dampingRatio = 0.6f, stiffness = 380f)
private fun <T> calm() = spring<T>(dampingRatio = 1f, stiffness = 1600f)

/**
 * The Material 3 Expressive skin: a tabbed app (Today, Plan, Kitchen, You) with a flexible navigation bar, a
 * floating toolbar and FAB for logging, a shape-morphing calorie hero ringed by a wavy progress indicator, wavy
 * macro bars, connected button groups and segmented meal lists that swipe away.
 */
@Composable
fun ExpressiveHomeScreen(
    viewModel: DiaryViewModel,
    recipesViewModel: RecipesViewModel,
    actions: HomeActions,
    entryPhotos: com.bytelog.app.data.remote.EntryPhotos?,
    familyTable: com.bytelog.app.data.family.FamilyTableRepository? = null,
    family: com.bytelog.app.ui.viewmodel.FamilyViewModel? = null,
    onPickSkin: (AppSkin) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val snackbar = remember { SnackbarHostState() }
    val undo = rememberSkinUndo(viewModel, snackbar)
    LaunchedEffect(recipesViewModel) { recipesViewModel.messages.collect { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } }
    // Family Table dishes, fridge leftovers and meal prep: one tap logs a serving
    val (shelf, shelfItems) = com.bytelog.app.ui.kitchen.rememberKitchenShelf(
        table = familyTable, recipes = recipesViewModel,
        onLogged = { undo.announceLogged(com.bytelog.app.data.repository.LoggedBatch(listOf(it), it.mealName)) },
        onMessage = { msg, action ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg, action, duration = androidx.compose.material3.SnackbarDuration.Short) == androidx.compose.material3.SnackbarResult.ActionPerformed
        },
        onOpenKitchen = actions.kitchen
    )
    val sheets = remember { SkinSheets() }
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    val date by viewModel.selectedDate.collectAsState()
    val mealTypes by viewModel.mealTypes.collectAsState()
    val todayList = rememberLazyListState()
    val logMeal = mealForLogging(null, mealTypes)
    val all = remember(actions, date, logMeal) { actions.features(date, { logMeal }, { sheets.weight = true }) }
    // Scrolling down tucks the toolbar into the FAB; scrolling up (or reaching the top) brings it back.
    val scrollingUp by todayList.isScrollingUp()
    val toolbarExpanded = scrollingUp || !todayList.canScrollBackward
    // Hold the FAB to talk (release sends), or tap the mic in the sheet to start and stop
    var voiceOpen by rememberSaveable { mutableStateOf(false) }
    var voiceHeld by remember { mutableStateOf(false) }
    val homeScope = androidx.compose.runtime.rememberCoroutineScope()
    val familyState = family?.state?.collectAsState()
    val familyUi = familyState?.value?.takeIf { it.members.isNotEmpty() }?.let { st ->
        FamilyUi(st.members, st.today, open = actions.family ?: {}, openMember = { id, add -> actions.familyMember?.invoke(id, add) })
    }

    Box(Modifier.fillMaxSize().background(cs.surface)) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (slideInHorizontally(bouncy()) { it / 5 * dir } + fadeIn(calm())) togetherWith (slideOutHorizontally(calm()) { -it / 8 * dir } + fadeOut(calm()))
            },
            label = "tab",
            modifier = Modifier.fillMaxSize()
        ) { t ->
            when (t) {
                Tab.TODAY -> TodayTab(viewModel, actions, undo, sheets, todayList, KitchenShelfUi(shelf, shelfItems, date, logMeal, actions), familyUi)
                Tab.PLAN -> PlanTab(viewModel, all)
                Tab.KITCHEN -> KitchenTab(recipesViewModel, actions, all, KitchenShelfUi(shelf, shelfItems, date, logMeal, actions))
                Tab.YOU -> YouTab(viewModel, all, onPickSkin, onWeight = { sheets.weight = true })
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            SnackbarHost(snackbar, Modifier.padding(horizontal = 16.dp)) { Snackbar(it, shape = RoundedCornerShape(20.dp)) }
            AnimatedVisibility(
                visible = tab == Tab.TODAY,
                enter = slideInVertically(bouncy()) { it } + fadeIn(),
                exit = slideOutVertically(calm()) { it } + fadeOut(),
                modifier = Modifier.fillMaxWidth()
            ) {
                FloatingToolbar(
                    expanded = toolbarExpanded,
                    onSearch = { actions.search(logMeal.first, logMeal.second, date, "") },
                    onScan = { actions.barcode(logMeal.first, logMeal.second, date) },
                    onPhoto = { actions.photo(logMeal.first, logMeal.second, date) },
                    onWater = { viewModel.logDefaultDrink() },
                    onAssistant = actions.chat,
                    onFab = { actions.search(logMeal.first, logMeal.second, date, "") },
                    onHold = { voiceHeld = true; voiceOpen = true },
                    onHoldEnd = { voiceHeld = false },
                    fabLabel = "Add to ${logMeal.second}"
                )
            }
            FlexibleNavBar(tab) { tab = it }
        }

        // Once the big date scrolls away, a compact pill keeps the day and what's left in view; tap it to go back up.
        val summary by viewModel.dailySummary.collectAsState()
        val pinned by remember(todayList) { derivedStateOf { todayList.firstVisibleItemIndex > 0 || todayList.firstVisibleItemScrollOffset > 140 } }
        AnimatedVisibility(
            visible = tab == Tab.TODAY && pinned,
            enter = slideInVertically(bouncy()) { -it } + fadeIn(calm()),
            exit = slideOutVertically(calm()) { -it } + fadeOut(calm()),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            CompactDayBar(dayLabel(date), summary.totalCalories, summary.targetCalories) { homeScope.launch { todayList.animateScrollToItem(0) } }
        }
    }
    SharedSkinSheets(sheets, viewModel, actions, undo, entryPhotos)
    if (voiceOpen) {
        com.bytelog.app.ui.components.VoiceLogSheet(
            selectedDate = date,
            held = voiceHeld,
            onDismiss = { voiceOpen = false; voiceHeld = false },
            onLogged = { msg -> voiceOpen = false; snackbar.currentSnackbarData?.dismiss(); homeScope.launch { snackbar.showSnackbar(msg) } },
            onAskDonkey = { voiceOpen = false; actions.chat() }
        )
    }
}

/** The pill that replaces the big date once it scrolls off: day, a small wavy ring and kcal left. */
@Composable
private fun CompactDayBar(day: String, eaten: Float, goal: Float, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val left = goal - eaten
    val progress by animateFloatAsState(if (goal > 0) (eaten / goal).coerceIn(0f, 1f) else 0f, bouncy(), label = "pin")
    Row(
        Modifier.statusBarsPadding().padding(top = 8.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(cs.surfaceContainerHighest)
            .clickable(onClick = onClick).semantics { contentDescription = "Back to top" }.padding(start = 6.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(36.dp).padding(4.dp)) {
            val w = 4.dp.toPx()
            val inset = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
            val tl = Offset(w / 2, w / 2)
            drawArc(cs.onSurface.copy(alpha = 0.12f), 0f, 360f, false, tl, inset, style = Stroke(w))
            drawArc(if (left >= 0) cs.primary else cs.error, -90f, 360f * progress, false, tl, inset, style = Stroke(w, cap = StrokeCap.Round))
        }
        Spacer(Modifier.width(10.dp))
        Text(day, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Text("  ·  ", style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
        Text("${fmtInt(kotlin.math.abs(left))} ${if (left >= 0) "left" else "over"}", style = MaterialTheme.typography.titleMedium, color = if (left >= 0) cs.primary else cs.error)
    }
}

/** Everything the Today tab needs to show family: who, their day so far, and where tapping goes. */
private class FamilyUi(
    val members: List<com.bytelog.app.data.remote.FamilyMember>,
    val today: Map<String, com.bytelog.app.ui.viewmodel.MemberToday>,
    val open: () -> Unit,
    val openMember: (userId: String, add: Boolean) -> Unit,
)

/**
 * Today with family: each person's calories against their goal on a wavy bar, tap to see their day, and a + to put
 * food straight into their diary (for people who let you).
 */
@Composable
private fun FamilyCard(family: FamilyUi, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(cs.secondaryContainer).padding(vertical = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = family.open).padding(horizontal = 20.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                MorphingBlob(BlobShape.FLOWER8, cs.secondary, Modifier.fillMaxSize())
                Icon(Icons.Default.Groups, null, tint = cs.onSecondary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Family today", style = MaterialTheme.typography.titleLarge, color = cs.onSecondaryContainer)
                Text(
                    "${family.members.size} ${if (family.members.size == 1) "person" else "people"} · shared library",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer.copy(alpha = 0.75f)
                )
            }
            Icon(Icons.Default.ChevronRight, "Open family", tint = cs.onSecondaryContainer)
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(family.members, key = { it.userId }) { m -> FamilyMemberTile(m, family.today[m.userId], family.openMember) }
        }
    }
}

@Composable
private fun FamilyMemberTile(m: com.bytelog.app.data.remote.FamilyMember, t: com.bytelog.app.ui.viewmodel.MemberToday?, open: (String, Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 14.dp else 24.dp, bouncy(), label = "fm")
    Column(
        Modifier.width(156.dp).clip(RoundedCornerShape(corner)).background(cs.surfaceContainerLowest)
            .clickable(interactionSource = src, indication = null) { open(m.userId, false) }
            .semantics { contentDescription = "Open ${m.displayName}'s day" }.padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.bytelog.app.ui.family.Avatar(m, 32)
            Spacer(Modifier.width(8.dp))
            Text(m.displayName.substringBefore(' '), style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (m.canWriteDiary) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(cs.primaryContainer)
                        .clickable { open(m.userId, true) }.semantics { contentDescription = "Add food for ${m.displayName}" },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Add, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(18.dp)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (t != null) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(fmtInt(t.calories), style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                t.goal?.takeIf { it > 0f }?.let { Text("/${fmtInt(it)}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)) }
            }
            Spacer(Modifier.height(6.dp))
            val goal = t.goal ?: 0f
            val p by animateFloatAsState(if (goal > 0f) (t.calories / goal).coerceIn(0f, 1f) else 0f, bouncy(), label = "fmp")
            WavyBar(p, cs.secondary, cs.surfaceContainerHighest, height = 10.dp)
        } else {
            Text(if (m.canViewDiary) "Loading…" else "Shares their library", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
    }
}

/**
 * Cards near the top lift away as they scroll off: they fade, shrink a touch and trail the list a little (parallax),
 * so the page feels like it folds under the status bar rather than being cut by it.
 */
private fun Modifier.liftAway(list: LazyListState, key: String): Modifier = graphicsLayer {
    val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    val f = if (info == null || info.offset >= 0 || info.size == 0) 0f else (-info.offset.toFloat() / info.size).coerceIn(0f, 1f)
    alpha = (1f - 1.4f * f).coerceIn(0f, 1f)
    val sc = 1f - 0.08f * f
    scaleX = sc; scaleY = sc
    translationY = if (info != null && info.offset < 0) -info.offset * 0.3f else 0f
    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
}

// =================================================================================================================
// Navigation bar and floating toolbar
// =================================================================================================================

@Composable
private fun FlexibleNavBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().background(cs.surfaceContainer).navigationBarsPadding().height(68.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Tab.entries.forEach { t ->
            val on = t == selected
            val bg by animateColorAsState(if (on) cs.secondaryContainer else Color.Transparent, calm(), label = "nav")
            val w by animateDpAsState(if (on) 64.dp else 48.dp, bouncy(), label = "navw")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).semantics { role = Role.Tab; this.selected = on }
                    .clickable { if (!on) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(t) } }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.width(w).height(32.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
                    Icon(if (on) t.on else t.off, null, tint = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Text(t.label, style = MaterialTheme.typography.labelMedium, color = if (on) cs.onSurface else cs.onSurfaceVariant, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun FloatingToolbar(
    expanded: Boolean,
    onSearch: () -> Unit, onScan: () -> Unit, onPhoto: () -> Unit, onWater: () -> Unit, onAssistant: () -> Unit,
    onFab: () -> Unit, onHold: () -> Unit, onHoldEnd: () -> Unit, fabLabel: String
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp, start = 12.dp, end = 12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The toolbar tucks away to the right as you scroll down and springs back out when you scroll up
        AnimatedVisibility(
            visible = expanded,
            enter = androidx.compose.animation.expandHorizontally(bouncy(), expandFrom = Alignment.End) + fadeIn(calm()),
            exit = androidx.compose.animation.shrinkHorizontally(calm(), shrinkTowards = Alignment.End) + fadeOut(calm())
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.shadow(6.dp, CircleShape).clip(CircleShape).background(cs.primaryContainer).padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ToolbarButton(Icons.Default.Search, "Search foods", onSearch)
                    ToolbarButton(Icons.Default.QrCodeScanner, "Scan a barcode", onScan)
                    ToolbarButton(Icons.Default.PhotoCamera, "Log from a photo", onPhoto)
                    ToolbarButton(Icons.Default.WaterDrop, "Log a drink", onWater)
                    ToolbarButton(Icons.Default.AutoAwesome, "Ask the assistant", onAssistant)
                }
                Spacer(Modifier.width(10.dp))
            }
        }
        MorphFab(fabLabel, onFab, onHold, onHoldEnd)
    }
}

@Composable
private fun ToolbarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 12.dp else 24.dp, bouncy(), label = "tb")
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(corner)).background(if (pressed) cs.onPrimaryContainer.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(interactionSource = src, indication = null, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = cs.onPrimaryContainer) }
}

/**
 * The FAB beside the toolbar: a rounded square that squishes toward a circle when pressed. Tap to search; hold to
 * talk: it turns into a mic while held and the voice log sends when you let go.
 */
@Composable
private fun MorphFab(label: String, onTapFab: () -> Unit, onHold: () -> Unit, onHoldEnd: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val corner by animateDpAsState(if (holding) 32.dp else if (pressed) 26.dp else 18.dp, bouncy(), label = "fab")
    val s by animateFloatAsState(if (holding) 1.12f else if (pressed) 0.92f else 1f, bouncy(), label = "fabs")
    val bg by animateColorAsState(if (holding) cs.tertiary else cs.primary, calm(), label = "fabc")
    Box(
        Modifier.scale(s).size(64.dp).shadow(8.dp, RoundedCornerShape(corner)).clip(RoundedCornerShape(corner)).background(bg)
            .pointerInput(onTapFab, onHold, onHoldEnd) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                        if (holding) { holding = false; onHoldEnd() }
                    },
                    onTap = { onTapFab() },
                    onLongPress = { holding = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress); onHold() }
                )
            }
            .semantics {
                contentDescription = "$label. Hold to log by voice"
                role = Role.Button
                onClick(label) { onTapFab(); true }
                onLongClick("Log by voice") { onHold(); true }
            },
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(holding, transitionSpec = { (scaleIn(bouncy()) + fadeIn()) togetherWith (scaleOut(calm()) + fadeOut()) }, label = "fabi") { h ->
            Icon(if (h) Icons.Default.Mic else Icons.Default.Add, null, tint = if (h) cs.onTertiary else cs.onPrimary, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun LazyListState.isScrollingUp(): androidx.compose.runtime.State<Boolean> {
    var prevIndex by remember(this) { mutableIntStateOf(firstVisibleItemIndex) }
    var prevOffset by remember(this) { mutableIntStateOf(firstVisibleItemScrollOffset) }
    return remember(this) {
        derivedStateOf {
            (if (prevIndex != firstVisibleItemIndex) prevIndex > firstVisibleItemIndex else prevOffset >= firstVisibleItemScrollOffset).also {
                prevIndex = firstVisibleItemIndex; prevOffset = firstVisibleItemScrollOffset
            }
        }
    }
}

// =================================================================================================================
// Today
// =================================================================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodayTab(viewModel: DiaryViewModel, actions: HomeActions, undo: SkinUndo, sheets: SkinSheets, list: LazyListState, kitchen: KitchenShelfUi, family: FamilyUi? = null) {
    val cs = MaterialTheme.colorScheme
    val x = LocalByteExtraColors.current
    val summary by viewModel.dailySummary.collectAsState()
    val entries by viewModel.entriesForDate.collectAsState()
    val date by viewModel.selectedDate.collectAsState()
    val mealTypes by viewModel.mealTypes.collectAsState()
    val water by viewModel.waterTotalOz.collectAsState()
    val waterTarget by viewModel.targetWaterOz.collectAsState()
    val cup by viewModel.defaultContainerOz.collectAsState()
    val fits by viewModel.whatFits.collectAsState()
    val planned by viewModel.plannedEntries.collectAsState()
    val byMeal = remember(entries, mealTypes) {
        val known = mealTypes.associateBy { it.id }
        val groups = entries.groupBy { e -> mealTypes.firstOrNull { it.id == e.mealTypeId || it.name.equals(e.mealName, true) }?.id ?: e.mealName }
        mealTypes.map { it to groups[it.id].orEmpty() } + groups.filterKeys { it !in known }.map { (k, v) -> MealType(k, v.first().mealName, 99) to v }
    }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 200.dp)
    ) {
        item("head") {
            Column(Modifier.liftAway(list, "head").statusBarsPadding().padding(top = 20.dp, bottom = 16.dp)) {
                Text(dayLabel(date), style = MaterialTheme.typography.displayMedium, color = cs.onSurface)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        runCatching { java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d")) }.getOrDefault(date),
                        style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f)
                    )
                    ButtonGroup(
                        listOf(
                            GroupItem(icon = Icons.Default.ChevronLeft, label = "Previous day") { viewModel.changeDay(-1) },
                            GroupItem(text = "Today", selected = dayLabel(date) == "Today") { viewModel.setDate(java.time.LocalDate.now().toString()) },
                            GroupItem(icon = Icons.Default.ChevronRight, label = "Next day") { viewModel.changeDay(1) }
                        )
                    )
                }
            }
        }
        if (kitchen.items.isNotEmpty()) item("kitchen") {
            Column(Modifier.liftAway(list, "kitchen").padding(bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("From the kitchen", style = MaterialTheme.typography.titleMedium, color = cs.onSurface, modifier = Modifier.weight(1f))
                    Text("Tap to log 1 to ${kitchen.meal.second}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                kitchen.Row()
            }
        }
        item("hero") { CalorieHero(summary.totalCalories, summary.targetCalories, Modifier.liftAway(list, "hero")) }
        item("macros") {
            Row(Modifier.liftAway(list, "macros").fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MacroCard(Modifier.weight(1f), "Protein", summary.totalProtein, summary.targetProtein, x.protein)
                MacroCard(Modifier.weight(1f), "Carbs", summary.totalCarbs, summary.targetCarbs, x.carbs)
                MacroCard(Modifier.weight(1f), "Fat", summary.totalFat, summary.targetFat, x.fat)
            }
        }
        item("water") {
            WaterCard(
                water, waterTarget, cup.takeIf { it > 0f } ?: 8f,
                onAdd = { viewModel.logDefaultDrink() }, onUndo = { viewModel.undoLastDrink() }, onMore = { sheets.water = true }
            )
        }
        if (family != null) item("family") { FamilyCard(family, Modifier.liftAway(list, "family").padding(top = 20.dp)) }
        if (fits.isNotEmpty()) item("fits") {
            Column(Modifier.padding(top = 20.dp)) {
                Text("Fits what's left", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(fits.take(5).withIndex().toList(), key = { "fit" + it.index }) { (_, f) ->
                        val meal = mealForLogging(null, mealTypes)
                        Column(
                            Modifier.width(180.dp).clip(RoundedCornerShape(20.dp)).background(cs.tertiaryContainer)
                                .clickable { viewModel.logFit(f, meal.first, meal.second) { undo.announceLogged(it) } }.padding(14.dp)
                        ) {
                            Text(f.label, style = MaterialTheme.typography.titleSmall, color = cs.onTertiaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            Text("${fmtInt(f.calories)} kcal · ${fmtInt(f.protein)}g protein", style = MaterialTheme.typography.labelMedium, color = cs.onTertiaryContainer.copy(alpha = 0.8f))
                        }
                    }
                }
            }
        }
        if (planned.isNotEmpty()) item("planned") {
            Row(
                Modifier.fillMaxWidth().padding(top = 20.dp).clip(RoundedCornerShape(28.dp)).background(cs.secondaryContainer).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Planned", style = MaterialTheme.typography.titleLarge, color = cs.onSecondaryContainer)
                    Text("${planned.size} foods · ${fmtInt(planned.sumOf { it.calories.toDouble() }.toFloat())} kcal", style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
                }
                PillButton("Eat all", cs.primary, cs.onPrimary) { viewModel.eatPlanned(planned) }
            }
        }
        val table = kitchen.shelf.table
        byMeal.forEach { (meal, foods) ->
            mealSection(
                meal, foods, onAdd = { actions.search(meal.id, meal.name, date, "") }, onOpen = { sheets.editing = it },
                onRemove = { undo.removeWithUndo(listOf(it)) },
                onFamilyTable = table?.let { t -> { e -> undo.putOnTable(t, listOf(e)) } }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun LazyListScope.mealSection(
    meal: MealType, foods: List<FoodEntry>, onAdd: () -> Unit, onOpen: (FoodEntry) -> Unit, onRemove: (FoodEntry) -> Unit,
    /** Hold a food for its menu: put it on the Family Table. Null: holding does nothing. */
    onFamilyTable: ((FoodEntry) -> Unit)? = null
) {
    item("meal-" + meal.id) {
        val cs = MaterialTheme.colorScheme
        val kcal = foods.sumOf { it.calories.toDouble() }.toFloat()
        val bottom = if (foods.isEmpty()) 28.dp else 6.dp
        Row(
            Modifier.fillMaxWidth().padding(top = 20.dp).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = bottom, bottomEnd = bottom))
                .background(cs.surfaceContainerHigh).padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(meal.name, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                Text(if (foods.isEmpty()) "Nothing yet" else "${fmtInt(kcal)} kcal · ${foods.size} ${if (foods.size == 1) "food" else "foods"}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.primaryContainer).clickable(onClick = onAdd).semantics { contentDescription = "Add to ${meal.name}" },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Add, null, tint = cs.onPrimaryContainer) }
        }
    }
    foods.forEachIndexed { i, e ->
        item("e-" + e.id) {
            val cs = MaterialTheme.colorScheme
            val last = i == foods.lastIndex
            val shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = if (last) 28.dp else 6.dp, bottomEnd = if (last) 28.dp else 6.dp)
            val state = rememberSwipeToDismissBoxState(confirmValueChange = { if (it != SwipeToDismissBoxValue.Settled) { onRemove(e); true } else false })
            Box(Modifier.padding(top = 3.dp).animateItem()) {
                SwipeToDismissBox(
                    state = state,
                    backgroundContent = {
                        Box(Modifier.fillMaxSize().clip(shape).background(cs.errorContainer).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) {
                            Icon(Icons.Default.Delete, "Remove", tint = cs.onErrorContainer)
                        }
                    }
                ) {
                    var menu by remember { mutableStateOf(false) }
                    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                    Row(
                        Modifier.fillMaxWidth().clip(shape).background(cs.surfaceContainer)
                            .combinedClickable(
                                onClick = { onOpen(e) },
                                onLongClickLabel = if (onFamilyTable != null) "Food options" else null,
                                onLongClick = onFamilyTable?.let { { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); menu = true } }
                            )
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onFamilyTable != null) androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("Put on the Family Table") },
                                leadingIcon = { Icon(Icons.Default.Restaurant, null) },
                                onClick = { menu = false; onFamilyTable(e) }
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(e.foodName, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${com.bytelog.app.ui.logging.formatQuantity(e.quantity)} ${e.unit} · P ${fmtInt(e.protein)} · C ${fmtInt(e.carbs)} · F ${fmtInt(e.fat)}",
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1
                            )
                        }
                        Text(fmtInt(e.calories), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    }
                }
            }
        }
    }
}

/** The calorie hero: a shape that morphs as the day fills (cookie, then flower, then a sunny burst past the goal). */
@Composable
private fun CalorieHero(eaten: Float, goal: Float, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val progress = if (goal > 0) eaten / goal else 0f
    val shape = when {
        progress < 0.5f -> BlobShape.COOKIE9
        progress < 0.9f -> BlobShape.FLOWER8
        progress <= 1.05f -> BlobShape.CLOVER4
        else -> BlobShape.SUNNY12
    }
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), bouncy(), label = "hero")
    val phase by rememberWavePhase()
    val left = goal - eaten
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(40.dp)).background(cs.primaryContainer).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(156.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { drawWavyRing(animated, phase, cs.primary, cs.onPrimaryContainer.copy(alpha = 0.12f)) }
            MorphingBlob(shape, cs.primary, Modifier.size(112.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(fmtInt(kotlin.math.abs(left)), style = MaterialTheme.typography.headlineLarge, color = cs.onPrimary)
                Text(if (left >= 0) "left" else "over", style = MaterialTheme.typography.labelLarge, color = cs.onPrimary.copy(alpha = 0.85f))
            }
        }
        Spacer(Modifier.width(18.dp))
        Column {
            Text("Eaten", style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer.copy(alpha = 0.75f))
            Text(fmtInt(eaten), style = MaterialTheme.typography.displaySmall, color = cs.onPrimaryContainer)
            Spacer(Modifier.height(6.dp))
            Text("Goal", style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer.copy(alpha = 0.75f))
            Text("${fmtInt(goal)} kcal", style = MaterialTheme.typography.titleLarge, color = cs.onPrimaryContainer)
        }
    }
}

/**
 * The Material 3 Expressive wavy circular indicator: a fine ripple (about one wave per 22dp of arc) for progress,
 * then a small gap and a flat track for what's left.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWavyRing(progress: Float, phase: Float, color: Color, track: Color) {
    val stroke = 5.dp.toPx()
    val amp = 1.8.dp.toPx()
    val r = size.minDimension / 2f - stroke - amp
    val waves = ((2 * PI * r) / 22.dp.toPx()).roundToInt().coerceAtLeast(8)
    val sweep = (progress * 2 * PI).toFloat()
    val gap = (8.dp.toPx() / r)
    if (progress < 0.995f) {
        val start = -90f + Math.toDegrees((sweep + gap).toDouble()).toFloat()
        val trackSweep = 360f - Math.toDegrees((sweep + 2 * gap).toDouble()).toFloat()
        if (trackSweep > 0f) drawArc(track, start, trackSweep, false, topLeft = Offset(center.x - r, center.y - r), size = androidx.compose.ui.geometry.Size(2 * r, 2 * r), style = Stroke(stroke, cap = StrokeCap.Round))
    }
    if (progress <= 0.002f) return
    val path = Path()
    val steps = (waves * 16 * progress).roundToInt().coerceAtLeast(16)
    for (i in 0..steps) {
        val a = -PI.toFloat() / 2f + sweep * i / steps
        val rr = r + amp * sin(a * waves + phase)
        val p = Offset(center.x + cos(a) * rr, center.y + sin(a) * rr)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
}

@Composable
private fun MacroCard(modifier: Modifier, label: String, value: Float, target: Float, color: Color) {
    val cs = MaterialTheme.colorScheme
    val progress by animateFloatAsState(if (target > 0) (value / target).coerceIn(0f, 1f) else 0f, bouncy(), label = label)
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainerHigh).padding(14.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmtInt(value), style = MaterialTheme.typography.headlineMedium, color = cs.onSurface)
            Text("/${fmtInt(target)}g", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp, start = 2.dp))
        }
        Spacer(Modifier.height(8.dp))
        WavyBar(progress, color, cs.surfaceContainerHighest)
    }
}

/** Material 3 Expressive wavy linear progress: the filled part ripples, the track stays flat. */
@Composable
private fun WavyBar(progress: Float, color: Color, track: Color, height: Dp = 12.dp) {
    val phase by rememberWavePhase()
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val y = size.height / 2; val stroke = 4.dp.toPx(); val amp = 2.4.dp.toPx(); val wl = 14.dp.toPx()
        val end = size.width * progress
        val gap = 4.dp.toPx()
        if (end + gap < size.width) drawLine(track, Offset(end + gap, y), Offset(size.width, y), stroke, StrokeCap.Round)
        if (end > 1f) {
            val path = Path()
            var px = 0f
            while (px <= end) {
                val py = y + amp * sin((px / wl) * 2 * PI.toFloat() - phase)
                if (px == 0f) path.moveTo(px, py) else path.lineTo(px, py)
                px += 2f
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun WaterCard(oz: Float, target: Float, cup: Float, onAdd: () -> Unit, onUndo: () -> Unit, onMore: () -> Unit) {
    val x = LocalByteExtraColors.current
    val progress by animateFloatAsState(if (target > 0) (oz / target).coerceIn(0f, 1f) else 0f, bouncy(), label = "water")
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(32.dp)).background(x.waterContainer).clickable(onClick = onMore).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Water", style = MaterialTheme.typography.labelLarge, color = x.onWaterContainer.copy(alpha = 0.8f))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${oz.roundToInt()}", style = MaterialTheme.typography.displaySmall, color = x.onWaterContainer)
                    Text(" / ${target.roundToInt()} oz", style = MaterialTheme.typography.titleMedium, color = x.onWaterContainer.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            ButtonGroup(
                listOf(
                    GroupItem(icon = Icons.Default.Remove, label = "Undo last drink", onClick = onUndo),
                    GroupItem(text = "+${cup.roundToInt()} oz", selected = true, onClick = onAdd)
                ),
                container = x.onWaterContainer.copy(alpha = 0.1f), selectedContainer = x.water, onSelected = x.waterContainer, content = x.onWaterContainer
            )
        }
        Spacer(Modifier.height(10.dp))
        WavyBar(progress, x.water, x.onWaterContainer.copy(alpha = 0.15f))
    }
}

// =================================================================================================================
// Plan, Kitchen, You
// =================================================================================================================

@Composable
private fun TabPage(title: String, subtitle: String, content: LazyListScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp)) {
        item("title") {
            Column(Modifier.statusBarsPadding().padding(top = 20.dp, bottom = 16.dp)) {
                Text(title, style = MaterialTheme.typography.displayMedium, color = cs.onSurface)
                Text(subtitle, style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
            }
        }
        content()
    }
}

@Composable
private fun PlanTab(viewModel: DiaryViewModel, all: List<Feature>) {
    val cs = MaterialTheme.colorScheme
    val week by viewModel.weekPlan.collectAsState()
    val planner = all.first { it.key == "planner" }
    TabPage("Plan", "The week ahead, and what to buy") {
        item("week") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(week, key = { it.date.toString() }) { d ->
                    val has = d.foods > 0
                    Column(
                        Modifier.width(76.dp).clip(RoundedCornerShape(24.dp)).background(if (has) cs.tertiaryContainer else cs.surfaceContainerHigh)
                            .clickable(onClick = planner.open).padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                        Text("${d.date.dayOfMonth}", style = MaterialTheme.typography.headlineMedium, color = if (has) cs.onTertiaryContainer else cs.onSurface)
                        Text(if (has) fmtInt(d.calories) else "—", style = MaterialTheme.typography.labelMedium, color = if (has) cs.onTertiaryContainer else cs.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        featureCards(all.filter { it.group == FeatureGroup.PLAN }, hero = "planner")
    }
}

/** The kitchen shelf, ready to draw: what to log, to which meal and day. */
private class KitchenShelfUi(
    val shelf: com.bytelog.app.ui.kitchen.KitchenShelf,
    val items: List<com.bytelog.app.ui.kitchen.ShelfItem>,
    val date: String,
    val meal: Pair<String, String>,
    val actions: HomeActions,
) {
    @Composable
    fun Row() = com.bytelog.app.ui.kitchen.KitchenShelfRow(
        items = items, mealName = meal.second,
        onLog = { item, n -> shelf.log(item, n, date, meal.first, meal.second) },
        onRemove = { shelf.remove(it) },
        onOpen = { item ->
            when (item) {
                is com.bytelog.app.ui.kitchen.ShelfItem.Dish -> item.dish.recipeId?.let(actions.openRecipe) ?: actions.kitchen()
                is com.bytelog.app.ui.kitchen.ShelfItem.Prep -> actions.kitchen()
            }
        },
        shape = RoundedCornerShape(28.dp),
        cardColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}

@Composable
private fun KitchenTab(recipesViewModel: RecipesViewModel, actions: HomeActions, all: List<Feature>, kitchen: KitchenShelfUi) {
    val cs = MaterialTheme.colorScheme
    val recipes by recipesViewModel.recipes.collectAsState()
    TabPage("Kitchen", "Recipes, the family table and what's in the fridge") {
        if (kitchen.items.isNotEmpty()) item("shelf") {
            Text("On the table & in the fridge", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            Text("Tap to log a serving to ${kitchen.meal.second} · hold for more", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
            kitchen.Row()
            Spacer(Modifier.height(20.dp))
        }
        if (recipes.isNotEmpty()) item("recipes") {
            Text("Your recipes", style = MaterialTheme.typography.titleLarge, color = cs.onSurface, modifier = Modifier.padding(bottom = 8.dp))
            // A multi-browse carousel: the first recipe large, the rest smaller
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recipes.take(12), key = { it.template.id }) { r ->
                    val big = r == recipes.first()
                    val per = r.perServing
                    Column(
                        Modifier.width(if (big) 220.dp else 150.dp).height(150.dp).clip(RoundedCornerShape(28.dp))
                            .background(if (big) cs.secondaryContainer else cs.surfaceContainerHigh).clickable { actions.openRecipe(r.template.id) }.padding(16.dp)
                    ) {
                        MorphingBlob(if (big) BlobShape.CLOVER4 else BlobShape.COOKIE9, if (big) cs.secondary else cs.outlineVariant, Modifier.size(36.dp))
                        Spacer(Modifier.weight(1f))
                        Text(r.template.name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        per?.let { Text("${fmtInt(it.calories)} kcal · ${fmtInt(it.protein)}g P", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        featureCards(all.filter { it.group == FeatureGroup.KITCHEN || it.key == "recent" }, hero = "kitchen")
    }
}

@Composable
private fun YouTab(viewModel: DiaryViewModel, all: List<Feature>, onPickSkin: (AppSkin) -> Unit, onWeight: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val weight by viewModel.currentWeight.collectAsState()
    val previous by viewModel.previousWeight.collectAsState()
    val unit by viewModel.weightUnit.collectAsState()
    val skin = LocalAppSkin.current
    TabPage("You", "Body, insights and settings") {
        item("weight") {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(cs.tertiaryContainer).clickable(onClick = onWeight).padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Weight", style = MaterialTheme.typography.labelLarge, color = cs.onTertiaryContainer.copy(alpha = 0.8f))
                    Text(weight?.let { "%.1f".format(it.weight) } ?: "—", style = MaterialTheme.typography.displaySmall, color = cs.onTertiaryContainer)
                    val delta = weight?.let { w -> previous?.let { w.weight - it.weight } }
                    Text(
                        delta?.let { (if (it >= 0) "+" else "−") + "%.1f %s since last".format(kotlin.math.abs(it), unit) } ?: "Tap to log $unit",
                        style = MaterialTheme.typography.bodyMedium, color = cs.onTertiaryContainer
                    )
                }
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    MorphingBlob(BlobShape.COOKIE9, cs.tertiary, Modifier.fillMaxSize())
                    Icon(Icons.Default.MonitorWeight, null, tint = cs.onTertiary, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        featureCards(all.filter { (it.group == FeatureGroup.BODY && it.key != "weight") || it.group == FeatureGroup.APP }, hero = "reports")
        item("skin") {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainerHigh).padding(18.dp)) {
                Text("Skin", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                Text("The whole app, drawn three ways", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                ButtonGroup(AppSkin.entries.map { s -> GroupItem(text = s.label, selected = s == skin) { onPickSkin(s) } }, fill = true)
            }
        }
    }
}

/** Features as tonal cards: [hero] full width with a morphing badge, the rest two to a row. */
private fun LazyListScope.featureCards(features: List<Feature>, hero: String) {
    val heroF = features.firstOrNull { it.key == hero }
    val rest = features.filter { it != heroF }
    heroF?.let { f ->
        item("hero-" + f.key) {
            val cs = MaterialTheme.colorScheme
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(cs.primaryContainer).clickable(onClick = f.open).padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    MorphingBlob(BlobShape.SUNNY12, cs.primary, Modifier.fillMaxSize())
                    Icon(f.icon, null, tint = cs.onPrimary, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.label, style = MaterialTheme.typography.headlineSmall, color = cs.onPrimaryContainer)
                    Text(f.blurb, style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer.copy(alpha = 0.8f))
                }
                Icon(Icons.Default.ChevronRight, null, tint = cs.onPrimaryContainer)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    rest.chunked(2).forEachIndexed { i, row ->
        item("row-$hero-$i") {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { f -> FeatureCard(Modifier.weight(1f), f) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FeatureCard(modifier: Modifier, f: Feature) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 16.dp else 28.dp, bouncy(), label = "fc")
    Column(
        modifier.height(132.dp).clip(RoundedCornerShape(corner)).background(cs.surfaceContainerHigh)
            .clickable(interactionSource = src, indication = null, onClick = f.open).padding(16.dp)
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(f.icon, null, tint = cs.onSecondaryContainer)
        }
        Spacer(Modifier.weight(1f))
        Text(f.label, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(f.blurb, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// =================================================================================================================
// Connected button group
// =================================================================================================================

private class GroupItem(val text: String? = null, val icon: ImageVector? = null, val label: String? = null, val selected: Boolean = false, val onClick: () -> Unit)

/**
 * Material 3 Expressive connected button group: neighbours share a small inner corner, the ends are fully round, and
 * the selected (or pressed) button morphs to a full pill.
 */
@Composable
private fun ButtonGroup(
    items: List<GroupItem>,
    fill: Boolean = false,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    selectedContainer: Color = MaterialTheme.colorScheme.primary,
    onSelected: Color = MaterialTheme.colorScheme.onPrimary,
    content: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(if (fill) Modifier.fillMaxWidth() else Modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEachIndexed { i, item ->
            val src = remember { MutableInteractionSource() }
            val pressed by src.collectIsPressedAsState()
            val round = item.selected || pressed
            val outer = 24.dp
            val inner by animateDpAsState(if (round) outer else 6.dp, bouncy(), label = "bg")
            val start = if (i == 0) outer else inner
            val end = if (i == items.lastIndex) outer else inner
            val bg by animateColorAsState(if (item.selected) selectedContainer else container, calm(), label = "bgc")
            Box(
                (if (fill) Modifier.weight(1f) else Modifier).height(44.dp)
                    .clip(RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end))
                    .background(bg)
                    .clickable(interactionSource = src, indication = null, onClick = item.onClick)
                    .semantics { item.label?.let { l -> contentDescription = l } }
                    .padding(horizontal = if (item.text != null) 16.dp else 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val fg = if (item.selected) onSelected else content
                if (item.icon != null) Icon(item.icon, null, tint = fg)
                else Text(item.text.orEmpty(), color = fg, style = MaterialTheme.typography.labelLarge, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun PillButton(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(Modifier.height(44.dp).clip(CircleShape).background(bg).clickable(onClick = onClick).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}
