package com.bytelog.app.ui.family

import com.bytelog.app.ui.diary.BlobShape
import com.bytelog.app.ui.theme.saltPanel
import androidx.compose.foundation.background
import com.bytelog.app.ui.theme.fluidBackdrop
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.family.MemberDay
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.ui.components.ScreenHeader
import com.bytelog.app.ui.components.popIn
import com.bytelog.app.ui.components.pressBounce
import com.bytelog.app.ui.components.rememberScrollFraction
import com.bytelog.app.ui.diary.LoadingSpinner
import com.bytelog.app.ui.diary.MorphButton
import com.bytelog.app.ui.diary.WavyLinearProgress
import com.bytelog.app.ui.theme.LocalByteExtraColors
import com.bytelog.app.ui.viewmodel.FamilyViewModel
import com.bytelog.app.ui.viewmodel.MemberToday
import com.bytelog.app.ui.viewmodel.MemberViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** A round badge with a person's initial. */
@Composable
fun Avatar(member: FamilyMember, size: Int = 44) {
    val cs = MaterialTheme.colorScheme
    val badge = member.badge
    Box(Modifier.size(size.dp).clip(CircleShape).background(badge?.tint ?: cs.tertiaryContainer), contentAlignment = Alignment.Center) {
        Text(badge?.avatar?.ifBlank { member.initial } ?: member.initial, color = if (badge != null) Color.White else cs.onTertiaryContainer, fontSize = (size * 0.42f).sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Everyone sharing their diary with the user, with today's calories for each. */
@Composable
fun FamilyScreen(viewModel: FamilyViewModel, onBack: () -> Unit, onOpenMember: (String) -> Unit) {
    val s by viewModel.state.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val current = viewModel.state.value
        if (current.error != null || (current.members.isEmpty() && !current.loading)) {
            viewModel.refresh()
        }
    }
    val cs = MaterialTheme.colorScheme
    val context = androidx.compose.ui.platform.LocalContext.current
    val circlesRepo = remember { com.bytelog.app.data.family.CirclesRepository(context) }
    val circles by circlesRepo.circles.collectAsState()
    var selectedCircleId by remember { mutableStateOf(com.bytelog.app.data.family.CirclesRepository.FAMILY_CIRCLE_ID) }
    var showCreateCircle by remember { mutableStateOf(false) }
    var newCircleName by remember { mutableStateOf("") }
    var newCircleEmoji by remember { mutableStateOf("💪") }
    val list = rememberLazyListState()
    val popped = remember { mutableSetOf<Any>() }

    val activeCircle = circles.firstOrNull { it.id == selectedCircleId } ?: circles.first()
    val visibleMembers = if (activeCircle.isBuiltInFamily) {
        s.members
    } else {
        s.members.filter { it.userId in activeCircle.memberUids }
    }

    if (showCreateCircle) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCreateCircle = false },
            title = { Text("New Accountability Circle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = newCircleName,
                        onValueChange = { newCircleName = it },
                        label = { Text("Circle name (e.g. Gym Crew)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("💪", "🔥", "🥗", "🏃", "⚡").forEach { em ->
                            androidx.compose.material3.FilterChip(
                                selected = newCircleEmoji == em,
                                onClick = { newCircleEmoji = em },
                                label = { Text(em, fontSize = 15.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        val created = circlesRepo.createCircle(newCircleName, newCircleEmoji, s.members.map { it.userId })
                        selectedCircleId = created.id
                        newCircleName = ""
                        showCreateCircle = false
                    },
                    enabled = newCircleName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateCircle = false }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        modifier = Modifier.fluidBackdrop(),
        containerColor = Color.Transparent,
        topBar = {
            ScreenHeader(
                title = "Circles & Family",
                subtitle = if (s.members.isEmpty()) "Shared with Word & Cor925 apps" else "${circles.size} circles · ${s.members.size} ${if (s.members.size == 1) "person shares" else "people share"} with you",
                onBack = onBack,
                fraction = rememberScrollFraction(list),
                actions = {
                    IconButton(onClick = viewModel::refresh) { Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = cs.onSurfaceVariant) }
                }
            )
        }
    ) { padding ->
        if (s.managesShares) {
            LazyColumn(
                state = list, contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
                modifier = Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                s.owner?.let { uid ->
                    item("identity") { BadgeEditor(uid, s.badge, viewModel) }
                }
                item("circles-bar") {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(circles.size, key = { circles[it].id }) { idx ->
                            val c = circles[idx]
                            androidx.compose.material3.FilterChip(
                                selected = c.id == activeCircle.id,
                                onClick = { selectedCircleId = c.id },
                                label = { Text("${c.emoji} ${c.name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                        item("add-circle") {
                            androidx.compose.material3.AssistChip(
                                onClick = { showCreateCircle = true },
                                label = { Text("+ New Circle", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }
                }
                when {
                    s.loading && s.members.isEmpty() -> item("loading") {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingSpinner(Modifier.size(36.dp), color = cs.primary) }
                    }
                    s.error != null && s.members.isEmpty() -> item("error") {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Couldn't load family", color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(s.error.orEmpty(), color = cs.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center)
                            TextButton(onClick = viewModel::refresh) { Text("Try again") }
                        }
                    }
                    visibleMembers.isEmpty() -> item("empty") {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (activeCircle.isBuiltInFamily) "No one shares with you yet" else "No members in ${activeCircle.name} yet",
                                color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(s.howToJoin, color = cs.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center)
                        }
                    }
                    else -> itemsIndexed(visibleMembers, key = { _, m -> "${activeCircle.id}_${m.userId}" }) { i, m ->
                        Column {
                            MemberCard(m, s.today[m.userId], Modifier.popIn(m.userId, popped, (i.coerceAtMost(6) * 40).toLong())) { onOpenMember(m.userId) }
                            RelationEditor(m, viewModel)
                        }
                    }
                }
                if (!activeCircle.isBuiltInFamily && s.members.isNotEmpty()) {
                    item("circle-members-manage") {
                        Column(
                            Modifier.fillMaxWidth().saltPanel().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("MEMBERS IN ${activeCircle.name.uppercase()}", color = cs.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    circlesRepo.deleteCircle(activeCircle.id)
                                    selectedCircleId = com.bytelog.app.data.family.CirclesRepository.FAMILY_CIRCLE_ID
                                }) { Text("Delete Circle", color = cs.error, fontSize = 12.sp) }
                            }
                            s.members.forEach { m ->
                                val inCircle = m.userId in activeCircle.memberUids
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(m.displayName, color = cs.onSurface, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    androidx.compose.material3.Switch(
                                        checked = inCircle,
                                        onCheckedChange = { circlesRepo.toggleMember(activeCircle.id, m.userId) }
                                    )
                                }
                            }
                        }
                    }
                }
                item("cor925-friends") { Cor925FriendsCard(s, viewModel) }
                item("share-mine") { ShareMyDiaryCard(s, viewModel) }
            }
            return@Scaffold
        }
        when {
            s.loading && s.members.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                LoadingSpinner(Modifier.size(36.dp), color = cs.primary)
            }
            s.error != null && s.members.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Text("Couldn't load family", color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(s.error.orEmpty(), color = cs.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center)
                TextButton(onClick = viewModel::refresh) { Text("Try again") }
            }
            s.members.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Text("No one shares with you yet", color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    s.howToJoin,
                    color = cs.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center
                )
            }
            else -> LazyColumn(
                state = list, contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
                modifier = Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(s.members, key = { _, m -> m.userId }) { i, m ->
                    MemberCard(m, s.today[m.userId], Modifier.popIn(m.userId, popped, (i.coerceAtMost(6) * 40).toLong())) { onOpenMember(m.userId) }
                }
            }
        }
    }
}

@Composable
private fun MemberCard(member: FamilyMember, today: MemberToday?, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val x = LocalByteExtraColors.current
    Column(
        modifier.fillMaxWidth().pressBounce(0.98f).saltPanel(cs.tertiary, featured = true)
            .clickable(enabled = true, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(member)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(member.displayName, color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        member.canWriteDiary -> "You can log meals for them"
                        member.canViewDiary -> "View only"
                        else -> "No diary access"
                    },
                    color = cs.onSurfaceVariant, fontSize = 12.5.sp
                )
            }
            Icon(Icons.Default.ChevronRight, null, tint = cs.onSurfaceVariant)
        }
        if (today != null) {
            val goal = today.goal ?: 0f
            Row(verticalAlignment = Alignment.Bottom) {
                Text(String.format(Locale.getDefault(), "%,d", today.calories.roundToInt()), color = cs.onSurface, fontFamily = com.bytelog.app.ui.theme.SaltDisplay, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                if (goal > 0f) Text(String.format(Locale.getDefault(), " / %,d kcal today", goal.roundToInt()), color = cs.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(bottom = 3.dp))
                else Text(" kcal today", color = cs.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(bottom = 3.dp))
            }
            if (goal > 0f) WavyLinearProgress((today.calories / goal).coerceIn(0f, 1f), cs.primary, Modifier.fillMaxWidth(), amplitude = 2.2.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MacroDot("P", today.protein, x.protein); MacroDot("C", today.carbs, x.carbs); MacroDot("F", today.fat, x.fat)
            }
        } else if (!member.canViewDiary) {
            Text("They haven't shared their diary with you.", color = cs.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun MacroDot(letter: String, grams: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text("$letter ${grams.roundToInt()} g", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** One family member's diary: a day at a time, their goals, the week, and a button to copy a meal to your own diary. */
@Composable
fun MemberDiaryScreen(viewModel: MemberViewModel, onBack: () -> Unit, startAdding: Boolean = false, onLog: (() -> Unit)? = null) {
    val s by viewModel.state.collectAsState()
    val cs = MaterialTheme.colorScheme
    val x = LocalByteExtraColors.current
    val list = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val member = s.member
    val day = s.day
    val isToday = s.date == LocalDate.now().toString()
    val picker by viewModel.picker.collectAsState()
    var adding by rememberSaveable { mutableStateOf(startAdding) }
    if (adding && member != null && member.canWriteDiary) {
        LogForMemberSheet(
            member = member, picker = picker, onSearch = viewModel::searchLibrary,
            onAdd = { food, servings, meal ->
                adding = false
                viewModel.logForThem(food, servings, meal) { msg -> scope.launch { snackbar.showSnackbar(msg) } }
            },
            onDismiss = { adding = false },
        )
    }

    Scaffold(
        modifier = Modifier.fluidBackdrop(),
        containerColor = Color.Transparent,
        snackbarHost = { com.bytelog.app.ui.components.SwipeableSnackbarHost(snackbar) },
        floatingActionButton = {
            if (member?.canWriteDiary == true) {
                MorphButton(onLog ?: { adding = true }, Modifier.height(56.dp), cs.primary, description = "Add food for ${member.displayName}") {
                    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, null, tint = cs.onPrimary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add food for ${member.displayName.substringBefore(' ')}", color = cs.onPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        topBar = {
            ScreenHeader(
                title = member?.displayName ?: "Family",
                subtitle = if (member?.canWriteDiary == true) "Logging for ${member.displayName}" else "Their diary",
                onBack = onBack, fraction = rememberScrollFraction(list),
                actions = { if (onLog != null) TextButton(onClick = onBack) { Text("Done") } },
                leading = member?.let { { Avatar(it, 40) } }
            )
        }
    ) { padding ->
        LazyColumn(
            state = list, contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 110.dp),
            modifier = Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "daynav") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.shiftDay(-1) }) { Icon(Icons.Default.ChevronLeft, "Previous day", tint = cs.onSurface) }
                    Text(
                        describe(s.date), color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.shiftDay(1) }, enabled = !isToday) {
                        Icon(Icons.Default.ChevronRight, "Next day", tint = if (isToday) cs.onSurface.copy(alpha = 0.3f) else cs.onSurface)
                    }
                }
            }
            when {
                s.loading && day == null -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { LoadingSpinner(Modifier.size(32.dp)) }
                }
                s.error != null && day == null -> item(key = "error") {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(s.error.orEmpty(), color = cs.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center)
                        TextButton(onClick = viewModel::load) { Text("Try again") }
                    }
                }
                day != null -> {
                    item(key = "totals") { DayTotals(day, x.protein, x.carbs, x.fat) }
                    if (member?.canUseFoods == true) {
                        item(key = "import-foods") {
                            androidx.compose.material3.OutlinedButton(
                                onClick = { viewModel.importTheirFoods { msg -> scope.launch { snackbar.showSnackbar(msg) } } },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Sync ${member.displayName}'s foods & recipes now")
                            }
                        }
                    }
                    if (s.week.isNotEmpty()) item(key = "week") { WeekBars(s.week, day.goals?.calories) }
                    val groups = day.entries.groupBy { it.mealName }.toList()
                    if (groups.isEmpty()) item(key = "empty") {
                        Text("Nothing logged on ${describe(s.date).lowercase()}.", color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
                    }
                    val canEditDiary = member?.permissions?.get("can_edit_diary") == true
                    items(groups.size, key = { "meal_${groups[it].first}" }) { i ->
                        val (mealName, entries) = groups[i]
                        MealBlock(
                            mealName = mealName,
                            entries = entries,
                            onCopyToMe = { viewModel.copyMealToMe(mealName, entries) { msg -> scope.launch { snackbar.showSnackbar(msg) } } },
                            onDeleteEntry = if (canEditDiary) ({ e -> viewModel.deleteEntryForMember(e) { msg -> scope.launch { snackbar.showSnackbar(msg) } } }) else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTotals(day: MemberDay, p: Color, c: Color, f: Color) {
    val cs = MaterialTheme.colorScheme
    val goals = day.goals
    Column(Modifier.fillMaxWidth().saltPanel(cs.primary, featured = true).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(String.format(Locale.getDefault(), "%,d", day.calories.roundToInt()), color = cs.onSurface, fontFamily = com.bytelog.app.ui.theme.SaltDisplay, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (goals != null && goals.calories > 0f) String.format(Locale.getDefault(), " / %,d kcal", goals.calories.roundToInt()) else " kcal",
                color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        if (goals != null && goals.calories > 0f) WavyLinearProgress((day.calories / goals.calories).coerceIn(0f, 1f), cs.primary, Modifier.fillMaxWidth())
        MacroLine("Protein", day.protein, goals?.protein, p)
        MacroLine("Carbs", day.carbs, goals?.carbs, c)
        MacroLine("Fat", day.fat, goals?.fat, f)
    }
}

@Composable
private fun MacroLine(label: String, value: Float, goal: Float?, color: Color) {
    val cs = MaterialTheme.colorScheme
    Column {
        Row {
            Text(label.uppercase(), color = cs.onSurfaceVariant, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, modifier = Modifier.weight(1f))
            Text("${value.roundToInt()} g" + (goal?.takeIf { it > 0f }?.let { " / ${it.roundToInt()}" } ?: ""), color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        WavyLinearProgress(if (goal != null && goal > 0f) (value / goal).coerceIn(0f, 1f) else 0f, color, Modifier.fillMaxWidth(), amplitude = 2.dp, wavelength = 16.dp)
    }
}

/** Calories for the last days as small bars, today (the viewed day) on the right. */
@Composable
private fun WeekBars(week: List<Pair<String, Float?>>, goal: Float?) {
    val cs = MaterialTheme.colorScheme
    val top = maxOf(goal ?: 0f, week.maxOf { it.second ?: 0f }, 1f)
    Column(Modifier.fillMaxWidth().saltPanel(cs.secondary, featured = true, motif = BlobShape.CLOVER4).padding(16.dp)) {
        Text("LAST 7 DAYS", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            week.forEachIndexed { i, (date, kcal) ->
                val last = i == week.lastIndex
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Box(
                        Modifier.fillMaxWidth().height(((kcal ?: 0f) / top * 64f).coerceAtLeast(3f).dp)
                            .clip(RoundedCornerShape(50)).background(if (kcal == null) cs.surfaceContainerHighest else if (last) cs.primary else cs.primaryContainer)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        runCatching { LocalDate.parse(date).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()) }.getOrDefault(""),
                        color = cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun MealBlock(
    mealName: String,
    entries: List<FoodEntry>,
    onCopyToMe: () -> Unit,
    onDeleteEntry: ((FoodEntry) -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().saltPanel().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(mealName, color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("${entries.sumOf { it.calories.toDouble() }.roundToInt()} kcal", color = cs.onSurfaceVariant, fontSize = 12.sp)
            }
            MorphButton(onCopyToMe, Modifier.height(40.dp), cs.primaryContainer, description = "Copy $mealName to my diary") {
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ContentCopy, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy to mine", color = cs.onPrimaryContainer, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        entries.forEach { e ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.foodName, color = cs.onSurface, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${com.bytelog.app.ui.logging.Portion(e.quantity, e.unit).label} • P ${e.protein.roundToInt()} C ${e.carbs.roundToInt()} F ${e.fat.roundToInt()}", color = cs.onSurfaceVariant, fontSize = 12.sp)
                }
                Text("${e.calories.roundToInt()} kcal", color = cs.primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                if (onDeleteEntry != null) {
                    TextButton(onClick = { onDeleteEntry(e) }) { Text("Remove", color = cs.error, fontSize = 12.sp) }
                }
            }
        }
    }
}

private fun describe(date: String): String {
    val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    val today = LocalDate.now()
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> d.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
    }
}

/** Shared Cor925 Friends (same friends & friend codes as Word): add friends, add to family, and set opt-in Salt grants. */
@Composable
private fun Cor925FriendsCard(s: com.bytelog.app.ui.viewmodel.FamilyState, viewModel: FamilyViewModel) {
    val cs = MaterialTheme.colorScheme
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var codeInput by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }

    Column(
        Modifier.fillMaxWidth().saltPanel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Cor925 Friends", color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(
            "Friends you add here are shared with Word and other Cor925 apps. Toggle which friends are Family and what they can access in Salt.",
            color = cs.onSurfaceVariant, fontSize = 13.sp
        )

        s.friendCode?.let { code ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("YOUR FRIEND CODE", color = cs.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    Text(code, color = cs.primary, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                }
                TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(code)) }) { Text("Copy") }
            }
        }

        androidx.compose.material3.FilledTonalButton(
            onClick = {
                val apkLink = "https://github.com/Flexingg/nibl/releases/latest/download/Salt-Play.apk"
                val codeLine = s.friendCode?.let { "\n3. Open Friends & Family and enter my friend code: $it" }
                    ?: "\n3. Open Friends & Family to connect with me."
                val msg = buildString {
                    append("Join me on Salt (our family nutrition & health tracker)!\n\n")
                    append("1. Download & install the APK (auto-updates itself after first install):\n$apkLink\n")
                    append("2. Sign in with Google")
                    append(codeLine)
                }
                val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "Join me on Salt")
                    putExtra(android.content.Intent.EXTRA_TEXT, msg)
                }
                val chooser = android.content.Intent.createChooser(sendIntent, "Share Salt APK & Invite")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(chooser) }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Share,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Share Salt APK & Invite", fontWeight = FontWeight.SemiBold)
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.OutlinedTextField(
                value = codeInput,
                onValueChange = { codeInput = it.uppercase().take(8) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                label = { Text("Add friend by 8-char code") }
            )
            androidx.compose.material3.Button(
                onClick = { viewModel.sendFriendRequest(codeInput) { ok -> if (ok) codeInput = "" } },
                enabled = codeInput.trim().length == 8 && !s.friendBusy
            ) { Text(if (s.friendBusy) "…" else "Add") }
        }
        s.friendMessage?.let { Text(it, color = cs.primary, fontSize = 12.5.sp) }

        if (s.incomingRequests.isNotEmpty()) {
            Text("PENDING REQUESTS", color = cs.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            s.incomingRequests.forEach { req ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(req.fromName, color = cs.onSurface, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.declineFriendRequest(req) }) { Text("Decline", color = cs.onSurfaceVariant) }
                    TextButton(onClick = { viewModel.acceptFriendRequest(req) }) { Text("Accept") }
                }
            }
        }

        if (s.friends.isNotEmpty()) {
            Text("YOUR FRIENDS (${s.friends.size})", color = cs.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            s.friends.forEach { friend ->
                val g = friend.myGrants
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(friend.displayName, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            if (g.family) Text("In your Salt Family", color = cs.primary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = {
                            val next = if (g.family) com.bytelog.app.data.family.SaltFriendGrants() else com.bytelog.app.data.family.SaltFriendGrants.ALL_FAMILY
                            viewModel.updateSaltGrants(friend.uid, next)
                        }) {
                            Text(if (g.family) "Remove from Family" else "Add to Family", fontSize = 12.sp)
                        }
                    }
                    if (g.family) {
                        // Family shares everything; the single switches are for friends
                        Text(
                            "Sees and adds to your diary, splits meals with you, and has your whole food library, meals & recipes.",
                            color = cs.onSurfaceVariant, fontSize = 12.5.sp,
                        )
                    } else {
                        GrantToggle("See all my diary", g.viewDiary) { viewModel.updateSaltGrants(friend.uid, g.copy(viewDiary = it)) }
                        GrantToggle("Edit my diary", g.editDiary) { viewModel.updateSaltGrants(friend.uid, g.copy(editDiary = it, viewDiary = if (it) true else g.viewDiary)) }
                        GrantToggle("Split meals with me", g.splitMeals) { viewModel.updateSaltGrants(friend.uid, g.copy(splitMeals = it)) }
                        GrantToggle("Use my foods, meals & recipes", g.foods) { viewModel.updateSaltGrants(friend.uid, g.copy(foods = it)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GrantToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** Google Play build: who sees the user's own diary, and adding someone by email. */
@Composable
private fun ShareMyDiaryCard(s: com.bytelog.app.ui.viewmodel.FamilyState, viewModel: FamilyViewModel) {
    val cs = MaterialTheme.colorScheme
    var email by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    var canWrite by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(true) }
    Column(
        Modifier.fillMaxWidth().saltPanel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Share by email (legacy)", color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(
            "You can also share your diary directly with a Cor925 email address.",
            color = cs.onSurfaceVariant, fontSize = 13.sp
        )
        s.myShares.forEach { share ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(share.email, color = cs.onSurface, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (share.canWrite) "Can see and add food" else "Can see", color = cs.onSurfaceVariant, fontSize = 12.sp)
                }
                TextButton(onClick = { viewModel.removeShare(share.email) }) { Text("Stop sharing") }
            }
        }
        androidx.compose.material3.OutlinedTextField(
            value = email, onValueChange = { email = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text("Their email") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Switch(checked = canWrite, onCheckedChange = { canWrite = it })
            Spacer(Modifier.width(10.dp))
            Text("Can add food to my diary", color = cs.onSurface, fontSize = 14.sp)
        }
        s.shareError?.let { Text(it, color = cs.error, fontSize = 13.sp) }
        androidx.compose.material3.Button(
            onClick = { viewModel.addShare(email, canWrite) { ok -> if (ok) email = "" } },
            enabled = email.isNotBlank() && !s.sharing,
            modifier = Modifier.align(Alignment.End)
        ) { Text(if (s.sharing) "Sharing…" else "Share") }
    }
}
