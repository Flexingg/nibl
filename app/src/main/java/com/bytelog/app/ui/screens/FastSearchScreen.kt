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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FastSearchScreen(
    viewModel: FastSearchViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToBarcode: () -> Unit,
    onEditFood: (String) -> Unit = {},
    /** Opened from "Log from photo": the camera starts straight away. */
    startWithPhoto: Boolean = false
) {
    val availableMealTypes by viewModel.availableMealTypes.collectAsState()
    val recipient by viewModel.targetMember.collectAsState()
    val selectedMealName by viewModel.selectedMealName.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val mealResults by viewModel.mealResults.collectAsState()
    val typedMeal by viewModel.typedMeal.collectAsState()
    val recentFoods by viewModel.recentFoods.collectAsState()
    val favoriteFoods by viewModel.favoriteFoods.collectAsState()
    val suggestedFoods by viewModel.suggestedFoods.collectAsState()
    val stagedEntries by viewModel.stagedEntries.collectAsState()
    val isSearchingRemote by viewModel.isSearchingRemote.collectAsState()
    val activeStagedId by viewModel.activeStagedId.collectAsState()
    val planDays by viewModel.planDays.collectAsState()
    var showPlanDays by remember { mutableStateOf(false) }
    if (showPlanDays) {
        com.bytelog.app.ui.components.PlanDaysDialog(
            title = "Plan on which days?",
            note = "Everything in the tray goes on each day you pick, planned for $selectedMealName. It's ticked off as you eat it.",
            initial = planDays.ifEmpty { setOfNotNull(viewModel.targetDate.takeIf { com.bytelog.app.data.repository.PlanRepository.isFuture(it) }) },
            confirmLabel = { n -> "Plan on $n day${if (n == 1) "" else "s"}" },
            onConfirm = { viewModel.setPlanDays(it); showPlanDays = false },
            onDismiss = { showPlanDays = false }
        )
    }
    val lastPortions by viewModel.lastPortions.collectAsState()
    val together by viewModel.together.collectAsState()
    val hasFamilyMembers by viewModel.hasFamilyMembers.collectAsState()
    val familyMealLoading by viewModel.familyMealLoading.collectAsState()
    val groups by viewModel.familyMealGroups.collectAsState()
    val familyMealGroups = remember(groups, recipient) {
        groups.filterNot { it.member.userId == recipient?.userId }
    }
    val stagedFamilySourceIds by viewModel.stagedFamilySourceIds.collectAsState()

    // The tab last used (Suggested, Recents, Favorites or Family) is where the next search opens
    val context = androidx.compose.ui.platform.LocalContext.current
    val tabPrefs = remember { context.getSharedPreferences("bytelog_search", android.content.Context.MODE_PRIVATE) }
    var selectedTabIndex by remember { mutableIntStateOf(runCatching { tabPrefs.getInt("tab", 0) }.getOrDefault(0).coerceIn(0, 3)) }
    LaunchedEffect(selectedTabIndex) { runCatching { tabPrefs.edit().putInt("tab", selectedTabIndex).apply() } }
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var searchFocused by remember { mutableStateOf(false) }
    val eatenAt by viewModel.eatenAt.collectAsState()
    var showEatenAt by remember { mutableStateOf(false) }
    val use24h = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)
    var showQuickAddDialog by remember { mutableStateOf(false) }
    var showVoiceLogDialog by remember { mutableStateOf(false) }
    var showCustomFoodDialog by remember { mutableStateOf(false) }
    var showAiGenerateDialog by remember { mutableStateOf(false) }
    val isGeneratingAi by viewModel.isGeneratingAi.collectAsState()
    val aiGenerationError by viewModel.aiGenerationError.collectAsState()

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Search opens ready to type: the field takes focus and the keyboard comes up (not when opened for a photo).
    // The search sits at the bottom, so the suggestions stay visible above the keyboard.
    LaunchedEffect(Unit) {
        if (!startWithPhoto) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    val haptic = LocalHapticFeedback.current

    // Photo logging: the AI lists each food on the plate; the chosen ones join the tray
    val photoState by viewModel.photoState.collectAsState()
    // A dashboard photo launch owns this route until the user accepts food into the tray.
    // Cancelling a retake returns to its estimate. Ordinary search keeps its own back stack.
    var directPhoto by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(startWithPhoto) }
    val photoCapture = com.bytelog.app.ui.logging.rememberMealPhotoCapture(
        onPhoto = { focusManager.clearFocus(); viewModel.estimatePhoto(it) },
        onError = { msg ->
            if (directPhoto) {
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                if (photoState is FastSearchViewModel.PhotoState.Idle) onNavigateBack()
            } else scope.launch { snackbarHostState.showSnackbar(msg) }
        },
        onCancel = {
            if (directPhoto && photoState is FastSearchViewModel.PhotoState.Idle) onNavigateBack()
        },
        title = "Log from a photo"
    )
    // Nutrition label: the photo is read by the user's AI model and fills the custom food form
    val labelScan by viewModel.labelScan.collectAsState()
    val labelCapture = com.bytelog.app.ui.logging.rememberMealPhotoCapture(
        onPhoto = { viewModel.scanLabel(it) },
        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        title = "Nutrition label"
    )
    var photoStarted by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(startWithPhoto) {
        if (startWithPhoto && !photoStarted) { photoStarted = true; photoCapture.takePhoto() }
    }
    com.bytelog.app.ui.logging.PhotoEstimateSheet(
        state = photoState,
        mealName = selectedMealName,
        onAdd = { items ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            directPhoto = false
            viewModel.stagePhotoItems(items)
        },
        onRetake = photoCapture.takePhoto,
        onGallery = photoCapture.pickFromGallery,
        onReestimate = { viewModel.reestimatePhoto(it) },
        onDismiss = {
            viewModel.dismissPhoto()
            if (directPhoto) onNavigateBack()
        }
    )
    if (directPhoto) {
        // Keep a usable destination if Android restores this route without the in-memory estimate.
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            if (photoState is FastSearchViewModel.PhotoState.Idle) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.material3.Button(onClick = photoCapture.takePhoto) { Text("Open camera") }
                    androidx.compose.material3.TextButton(onClick = photoCapture.pickFromGallery) { Text("Choose from gallery") }
                }
            }
        }
        return
    }

    // Right after something is added (nothing typed yet): what you usually have with it, one tap each
    val trayFoodIds = remember(stagedEntries) { stagedEntries.mapNotNull { it.foodId }.toSet() }
    val togetherPicks = remember(together, lastPortions, trayFoodIds) {
        together?.foods.orEmpty().filter { it.id !in trayFoodIds }.distinctBy { it.id }.take(6).map { com.bytelog.app.ui.components.TogetherPick(it, viewModel.portionFor(it)) }
    }
    LaunchedEffect(together) { together?.foods?.let { viewModel.prefetchPortions(it) } }

    // Leaving with food in the tray asks first, rather than dropping it
    var confirmLeave by remember { mutableStateOf(false) }
    var pendingOverage by remember { mutableStateOf<com.bytelog.app.data.discipline.PreLogOverage?>(null) }
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext as? com.bytelog.app.ByteLogApplication
    val disciplineCfg = appCtx?.settingsRepository?.disciplineConfig?.collectAsState(initial = com.bytelog.app.data.discipline.DisciplineConfig())?.value
        ?: com.bytelog.app.data.discipline.DisciplineConfig()
    val dailyCalGoal = appCtx?.settingsRepository?.targetCalories?.collectAsState(initial = 2000f)?.value ?: 2000f
    val weightUnit = appCtx?.settingsRepository?.weightUnit?.collectAsState(initial = "lbs")?.value ?: "lbs"
    val overageScope = androidx.compose.runtime.rememberCoroutineScope()

    fun commitOrWarn() {
        if (recipient != null || viewModel.isPlanning || !disciplineCfg.preLogWarningEnabled || appCtx == null) {
            viewModel.commitStagedTray { onNavigateBack() }
            return
        }
        val addingKcal = stagedEntries.sumOf { it.calories.toDouble() }.toFloat()
        overageScope.launch {
            val today = java.time.LocalDate.now().toString()
            val eatenToday = appCtx.database.foodEntryDao().getEntriesForDateOnce(today)
                .filter { it.syncStatus != com.bytelog.app.data.local.model.FoodEntry.SYNC_STATUS_PENDING_DELETE }
                .sumOf { it.calories.toDouble() }.toFloat()
            val over = com.bytelog.app.data.discipline.PreLogOverage.evaluate(eatenToday, addingKcal, dailyCalGoal)
            if (over != null) {
                pendingOverage = over
            } else {
                viewModel.commitStagedTray { onNavigateBack() }
            }
        }
    }

    pendingOverage?.let { over ->
        val label = if (stagedEntries.size == 1) stagedEntries.first().foodName else "these ${stagedEntries.size} items"
        com.bytelog.app.ui.components.PreLogOverageDialog(
            foodLabel = label,
            overage = over,
            weightUnit = weightUnit,
            onConfirmLog = {
                pendingOverage = null
                viewModel.commitStagedTray { onNavigateBack() }
            },
            onDismiss = { pendingOverage = null }
        )
    }

    val leave: () -> Unit = { if (stagedEntries.isNotEmpty()) confirmLeave = true else onNavigateBack() }
    androidx.activity.compose.BackHandler(enabled = stagedEntries.isNotEmpty()) { confirmLeave = true }
    if (confirmLeave) {
        com.bytelog.app.ui.components.LeaveTrayDialog(
            count = stagedEntries.size, verb = if (viewModel.isPlanning) "Plan" else "Log",
            mealName = recipient?.let { "${it.displayName.substringBefore(' ')}’s $selectedMealName" } ?: selectedMealName,
            onLog = { confirmLeave = false; commitOrWarn() },
            onDiscard = { confirmLeave = false; onNavigateBack() },
            onKeepAdding = { confirmLeave = false }
        )
    }

    Scaffold(
        modifier = Modifier.fluidBackdrop(),
        containerColor = Color.Transparent,
        bottomBar = {
            MultiAddTray(
                stagedEntries = stagedEntries,
                targetMealName = selectedMealName,
                destinationLabel = recipient?.let { "${it.displayName.substringBefore(' ')}’s $selectedMealName" } ?: selectedMealName,
                onLogAll = { commitOrWarn() },
                onRemoveEntry = { viewModel.removeStagedEntry(it) },
                onEditEntry = { entry ->
                    focusManager.clearFocus()
                    viewModel.selectStagedEntry(entry.id)
                },
                activeEntryId = activeStagedId,
                foodFor = viewModel::foodFor,
                unitsFor = viewModel::unitOptionsFor,
                onPortionChange = viewModel::updateStagedPortion,
                // While typing a search the tray shrinks to its chips and button so results stay visible
                compact = searchFocused,
                editableFoodId = viewModel::editableFoodId,
                onEditFood = { focusManager.clearFocus(); onEditFood(it) },
                meals = availableMealTypes.distinctBy { it.name.trim().lowercase() }.map { mt ->
                    mt.id to mt.name.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                },
                onPickMeal = { id, name -> viewModel.setTargetMeal(id, name) },
                verb = if (viewModel.isPlanning) "Plan" else "Log",
                onPickDays = if (viewModel.canPlan) ({ focusManager.clearFocus(); showPlanDays = true }) else null,
                planDayCount = planDays.size,
                onAdd = { viewModel.closeStagedEditor() },
                eatenAtLabel = com.bytelog.app.ui.components.EatenAtText.label(eatenAt, java.time.LocalDate.now(), use24h, nowWhenToday = true),
                onPickEatenAt = { focusManager.clearFocus(); showEatenAt = true },
                suggestions = if (searchQuery.isBlank() && togetherPicks.isNotEmpty()) ({
                    com.bytelog.app.ui.components.TogetherStrip(
                        label = together?.label.orEmpty(), picks = togetherPicks,
                        onAdd = { viewModel.tapFood(it) }
                    )
                }) else null,
                // Search sits at the bottom, by the tray and the keyboard, so typing, picking and logging stay in thumb reach
                header = {
                TextField(
                    value = searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    placeholder = {
                        Text("Search foods or brands…", color = ByteCreamMuted, fontSize = 16.sp)
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = ByteTomato
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = ByteCreamMuted)
                            }
                        }
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        focusedTextColor = ByteCream,
                        unfocusedTextColor = ByteCream,
                        cursorColor = ByteTomato,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        // A light ring in the theme's colour so the field stands out from the tray; brighter while typing
                        .border(
                            width = if (searchFocused) 2.dp else 1.5.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = if (searchFocused) 0.85f else 0.45f),
                            shape = RoundedCornerShape(50)
                        )
                        .focusRequester(focusRequester)
                        .onFocusChanged { searchFocused = it.isFocused }
                )
                }
            )
        },
        snackbarHost = { com.bytelog.app.ui.components.SwipeableSnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // While typing or reading results, everything but the search gets out of the way: the title, the other ways
            // to add food and the meal chips fold into one slim line (the meal can still be changed from the tray).
            // Search opens focused with the keyboard up; the other ways to add food stay in view until something is
            // typed, and come back when the search is cleared.
            val focusMode = searchQuery.isNotBlank()
            AnimatedVisibility(
                visible = focusMode,
                enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = ByteCream) }
                    Text(
                        (if (viewModel.isPlanning) "Planning " else "Logging to ") + selectedMealName + " · " +
                            com.bytelog.app.ui.components.EatenAtText.label(eatenAt, java.time.LocalDate.now(), use24h, nowWhenToday = true),
                        color = ByteCreamMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                }
            }
            AnimatedVisibility(
                visible = !focusMode,
                enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
            ) {
            Column {
            // Expressive header: title, a big pill search field and the other ways to add food
            com.bytelog.app.ui.components.ScreenHeader(
                title = "Log food",
                subtitle = if (viewModel.isPlanning) {
                    val day = runCatching { java.time.LocalDate.parse(viewModel.targetDate.take(10)) }.getOrNull()
                    "Planning for " + (day?.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMM d")) ?: "later") + ". Tick it off when you eat it"
                } else "Search, scan, speak or add your own",
                onBack = leave,
                statusBarPadding = false
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val cs = MaterialTheme.colorScheme
                com.bytelog.app.ui.diary.ConnectedButtonGroup(
                    listOf(
                        com.bytelog.app.ui.diary.GroupButton(
                            label = "Scan", icon = Icons.Default.QrCodeScanner, description = "Scan", weight = 1.1f,
                            container = cs.primaryContainer, content = cs.onPrimaryContainer, onClick = onNavigateToBarcode
                        ),
                        com.bytelog.app.ui.diary.GroupButton(
                            icon = Icons.Default.PhotoCamera, description = "Log from photo", weight = 0.8f,
                            container = cs.secondaryContainer, content = cs.onSecondaryContainer,
                            onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); photoCapture.takePhoto() }
                        ),
                        com.bytelog.app.ui.diary.GroupButton(
                            icon = Icons.Default.Mic, description = "Voice Log", weight = 0.8f,
                            container = cs.tertiaryContainer, content = cs.onTertiaryContainer,
                            onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); showVoiceLogDialog = true }
                        ),
                        com.bytelog.app.ui.diary.GroupButton(
                            icon = Icons.Default.PostAdd, description = "Quick Add", weight = 0.8f,
                            container = cs.surfaceContainerHighest, content = cs.onSurface,
                            onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); showQuickAddDialog = true }
                        ),
                        com.bytelog.app.ui.diary.GroupButton(
                            icon = Icons.Default.Fastfood, description = "New Custom Food", weight = 0.8f,
                            container = cs.surfaceContainerHighest, content = cs.onSurface,
                            onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); showCustomFoodDialog = true }
                        )
                    )
                )
            }
            Spacer(Modifier.height(4.dp))

            // Meal Picker Selector Chips (Deduplicated)
            val distinctMealTypes = remember(availableMealTypes) {
                availableMealTypes.distinctBy { it.name.trim().lowercase() }
            }
            if (distinctMealTypes.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(distinctMealTypes, key = { it.id }) { mt ->
                        val cleanName = mt.name.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                        val isSelected = cleanName.equals(selectedMealName, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(if (isSelected) 24.dp else 14.dp))
                                .background(if (isSelected) ByteTomato else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setTargetMeal(mt.id, cleanName)
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = cleanName,
                                color = if (isSelected) ByteOnTomato else ByteCreamMuted,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
            }
            }

            // Online results still coming: a thin bar while searching, the full line otherwise
            if (focusMode && isSearchingRemote) {
                androidx.compose.material3.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(2.dp),
                    color = ByteTomato, trackColor = Color.Transparent
                )
            }
            AnimatedVisibility(visible = isSearchingRemote && !focusMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.bytelog.app.ui.diary.LoadingSpinner(
                        modifier = Modifier.size(12.dp),
                        color = ByteTomato,
                        strokeWidth = 1.5.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Searching online databases (OpenFoodFacts & USDA)…",
                        color = ByteCreamMuted,
                        fontSize = 11.sp
                    )
                }
            }

            // Zero-Query Context Tabs (when search query is blank)
            val familyItemCount = remember(familyMealGroups) { familyMealGroups.sumOf { it.entries.size } }
            val tabs = remember(hasFamilyMembers, familyItemCount) {
                if (hasFamilyMembers) {
                    listOf("Suggested", "Recents", "Favorites", if (familyItemCount > 0) "Family ($familyItemCount)" else "Family")
                } else {
                    listOf("Suggested", "Recents", "Favorites")
                }
            }
            val safeTabIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex)
            if (searchQuery.isBlank()) {
                TabRow(
                    selectedTabIndex = safeTabIndex,
                    containerColor = Color.Transparent,
                    contentColor = ByteCream,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(tabPositions[safeTabIndex]),
                            color = ByteTomato
                        )
                    }
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = safeTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            text = {
                                Text(
                                    text = title,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    fontWeight = if (safeTabIndex == index) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        )
                    }
                }
            }

            // Food List
            val searching = searchQuery.isNotBlank()
            val showFamilyTab = !searching && hasFamilyMembers && safeTabIndex == 3
            val matchingFamilyEntries = remember(searchQuery, familyMealGroups) {
                val tokens = com.bytelog.app.data.repository.FoodSearch.tokens(searchQuery)
                if (tokens.isEmpty()) emptyList()
                else familyMealGroups.flatMap { group ->
                    group.entries.filter { entry ->
                        com.bytelog.app.data.repository.FoodSearch.match(entry.foodName, entry.brandName, tokens) != null
                    }.map { entry -> group.member to entry }
                }
            }
            val searchFoods = remember(searchResults) { searchResults.all.map { it.food } }
            val timesLogged = remember(searchResults) { searchResults.logged.associate { it.food.id to it.timesLogged } }
            // While searching, foods you've logged form their own group above everything else
            val loggedCount = if (searching) searchResults.logged.size else 0
            // List keys are food ids, so each food once
            val displayFoods = when {
                searching -> searchFoods
                showFamilyTab -> emptyList()
                safeTabIndex == 0 -> suggestedFoods.distinctBy { it.id }
                safeTabIndex == 1 -> recentFoods.distinctBy { it.id }
                else -> favoriteFoods.distinctBy { it.id }
            }

            LaunchedEffect(displayFoods) { viewModel.prefetchPortions(displayFoods) }
            val inTray = remember(stagedEntries) { stagedEntries.mapNotNull { it.foodId }.toSet() }

            val poppedResults = remember { mutableSetOf<Any>() }
            // One food result (shared by the groups below)
            val foodResult: @Composable (Int, FoodItem) -> Unit = { index, food ->
                // Results read as segmented groups (yours, then the rest): round outer corners, tight inner ones.
                val outer = 24.dp; val inner = 6.dp
                val groupStart = index == 0 || index == loggedCount
                val groupEnd = index == displayFoods.lastIndex || index == loggedCount - 1
                val rowShape = RoundedCornerShape(
                    topStart = if (groupStart) outer else inner, topEnd = if (groupStart) outer else inner,
                    bottomStart = if (groupEnd) outer else inner, bottomEnd = if (groupEnd) outer else inner
                )
                val header = when {
                    loggedCount == 0 -> null
                    index == 0 -> "YOU'VE LOGGED"
                    index == loggedCount -> "MORE FOODS"
                    else -> null
                }
                if (header != null) {
                    Text(
                        header, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp, modifier = Modifier.padding(start = 6.dp, top = if (index == 0) 0.dp else 12.dp, bottom = 6.dp)
                    )
                }
                FoodSearchRow(
                    shape = rowShape,
                    modifier = Modifier.popIn(food.id, poppedResults, (index.coerceAtMost(8) * 25).toLong()),
                    timesLogged = if (searching) timesLogged[food.id] ?: 0 else 0,
                    food = food,
                    portion = remember(food, lastPortions) { viewModel.portionFor(food) },
                    inTray = food.id in inTray,
                    onQuickAdd = {
                        // One tap: in the tray at the usual amount and the search cleared. While typing, the keyboard
                        // stays up so the next food is a search away (a chip in the tray adjusts the amount);
                        // from the lists the amount editor opens as before.
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.tapFood(food)
                        if (searchQuery.isNotBlank()) viewModel.setSearchQuery("")
                        if (!searchFocused) focusManager.clearFocus()
                    },
                    onEdit = { onEditFood(food.id) },
                    onToggleFavorite = {
                        viewModel.toggleFavorite(food)
                    },
                    onSwipeLog = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.logNow(food) { logged ->
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val r = snackbarHostState.showSnackbar(
                                    "${if (viewModel.isPlanning) "Planned" else "Logged"} ${food.name} to $selectedMealName", actionLabel = "Undo",
                                    duration = androidx.compose.material3.SnackbarDuration.Short
                                )
                                if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) viewModel.undoLogged(logged)
                            }
                        }
                    }
                )
            }


            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // "2 eggs and 2 slices of toast": every food found among yours, added in one tap
                typedMeal?.takeIf { searchQuery.isNotBlank() }?.let { plan ->
                    item(key = "typed_meal") { TypedMealRow(plan) { viewModel.stageTyped(plan) } }
                }
                if (showFamilyTab) {
                    val dayText = describeDay(eatenAt.date.toString())
                    item(key = "family_caption") {
                        Text(
                            text = "Logged by family · $selectedMealName · $dayText",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                        )
                    }
                    when {
                        familyMealLoading && familyMealGroups.isEmpty() -> item(key = "family_loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    com.bytelog.app.ui.diary.LoadingSpinner(
                                        color = ByteTomato,
                                        modifier = Modifier.size(28.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text("Checking what family logged…", color = ByteCreamMuted, fontSize = 13.sp)
                                }
                            }
                        }
                        familyMealGroups.isEmpty() -> item(key = "family_empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No one in your family has logged $selectedMealName on $dayText yet.",
                                    color = ByteCreamMuted,
                                    fontSize = 13.5.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                        else -> familyMealGroups.forEach { group ->
                            item(key = "family_member_${group.member.userId}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp, bottom = 6.dp, start = 2.dp, end = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    com.bytelog.app.ui.family.Avatar(group.member, 28)
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = group.member.displayName,
                                            color = ByteCream,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${group.entries.size} item${if (group.entries.size == 1) "" else "s"} · ${group.calories.roundToInt()} kcal",
                                            color = ByteCreamMuted,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(ByteTomato.copy(alpha = 0.16f))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                viewModel.stageFamilyEntries(group.entries)
                                                focusManager.clearFocus()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "Add all",
                                            color = ByteTomato,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            itemsIndexed(group.entries, key = { _, e -> "family_${group.member.userId}_${e.id}" }) { index, entry ->
                                val outer = 24.dp; val inner = 6.dp
                                val shape = RoundedCornerShape(
                                    topStart = if (index == 0) outer else inner,
                                    topEnd = if (index == 0) outer else inner,
                                    bottomStart = if (index == group.entries.lastIndex) outer else inner,
                                    bottomEnd = if (index == group.entries.lastIndex) outer else inner
                                )
                                FamilyLoggedFoodRow(
                                    entry = entry,
                                    subtitle = "${Portion(entry.quantity, entry.unit).label} · P ${entry.protein.roundToInt()} C ${entry.carbs.roundToInt()} F ${entry.fat.roundToInt()}",
                                    shape = shape,
                                    inTray = entry.id in stagedFamilySourceIds,
                                    onAdd = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.stageFamilyEntry(entry)
                                    }
                                )
                            }
                        }
                    }
                } else if (searching && matchingFamilyEntries.isNotEmpty()) {
                    item(key = "family_search_header") {
                        Text(
                            text = "FAMILY'S ${selectedMealName.uppercase()}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
                        )
                    }
                    itemsIndexed(matchingFamilyEntries, key = { _, (m, e) -> "family_match_${m.userId}_${e.id}" }) { index, (member, entry) ->
                        val outer = 24.dp; val inner = 6.dp
                        val shape = RoundedCornerShape(
                            topStart = if (index == 0) outer else inner,
                            topEnd = if (index == 0) outer else inner,
                            bottomStart = if (index == matchingFamilyEntries.lastIndex) outer else inner,
                            bottomEnd = if (index == matchingFamilyEntries.lastIndex) outer else inner
                        )
                        FamilyLoggedFoodRow(
                            entry = entry,
                            subtitle = "${member.displayName} · ${Portion(entry.quantity, entry.unit).label}",
                            shape = shape,
                            inTray = entry.id in stagedFamilySourceIds,
                            onAdd = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.stageFamilyEntry(entry)
                                viewModel.setSearchQuery("")
                                if (!searchFocused) focusManager.clearFocus()
                            }
                        )
                    }
                    item(key = "family_search_spacer") { Spacer(Modifier.height(10.dp)) }
                }
                if (!showFamilyTab && searchQuery.isNotBlank() && displayFoods.isEmpty() && mealResults.isEmpty() && matchingFamilyEntries.isEmpty()) {
                    item {
                        if (isSearchingRemote) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    com.bytelog.app.ui.diary.LoadingSpinner(
                                        color = ByteTomato,
                                        modifier = Modifier.size(32.dp),
                                        strokeWidth = 3.dp
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "Searching food databases…",
                                        color = ByteCream,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Querying OpenFoodFacts, USDA & your foods",
                                        color = ByteCreamMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                ) {
                                    // Highlighted AI Generation Card
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(ByteSurfaceDark)
                                            .border(1.dp, ByteTomato.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                                            .padding(18.dp)
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = ByteTomato,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "No results for \"$searchQuery\"",
                                                    color = ByteCream,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = "Let AI estimate realistic macros and create this food in your library.",
                                                color = ByteCreamMuted,
                                                fontSize = 12.sp,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                            )
                                            Spacer(modifier = Modifier.height(14.dp))
                                            Button(
                                                onClick = { showAiGenerateDialog = true },
                                                colors = ButtonDefaults.buttonColors(containerColor = ByteTomato),
                                                shape = RoundedCornerShape(50),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.AutoAwesome,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Generate with AI",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(16.dp))

                                    // Secondary options: Manual Custom Food & Barcode Scan
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedButton(
                                            // Not in any database: read it off the packet
                                            onClick = { showCustomFoodDialog = true; labelCapture.takePhoto() },
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ByteCream)
                                        ) {
                                            Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Scan Label", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = onNavigateToBarcode,
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ByteCream)
                                        ) {
                                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Scan Barcode", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Foods you've logged, then your meals and recipes, then everything else
                    itemsIndexed(displayFoods.take(loggedCount), key = { _, f -> f.id }) { index, food -> foodResult(index, food) }
                    if (searching && mealResults.isNotEmpty()) {
                        item(key = "meals_header") {
                            Text(
                                "YOUR MEALS & RECIPES", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.6.sp, modifier = Modifier.padding(start = 6.dp, top = if (loggedCount > 0) 12.dp else 0.dp, bottom = 6.dp)
                            )
                        }
                        itemsIndexed(mealResults, key = { _, t -> "meal:" + t.id }) { index, template ->
                            val outer = 24.dp; val inner = 6.dp
                            MealSearchRow(
                                template = template,
                                shape = RoundedCornerShape(
                                    topStart = if (index == 0) outer else inner, topEnd = if (index == 0) outer else inner,
                                    bottomStart = if (index == mealResults.lastIndex) outer else inner, bottomEnd = if (index == mealResults.lastIndex) outer else inner
                                ),
                                onAdd = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val added = viewModel.stageTemplate(template)
                                    if (added > 0) {
                                        viewModel.setSearchQuery("")
                                        if (!searchFocused) focusManager.clearFocus()
                                    } else scope.launch { snackbarHostState.showSnackbar("${template.name} has no foods with nutrition to add") }
                                }
                            )
                        }
                    }
                    itemsIndexed(displayFoods.drop(loggedCount), key = { _, f -> f.id }) { index, food -> foodResult(index + loggedCount, food) }
                }

                item {
                    Spacer(modifier = Modifier.height(80.dp))
                }
            }
        }
    }

    // When the food was eaten: another day and/or a time
    if (showEatenAt) {
        com.bytelog.app.ui.components.WhenPickerSheet(
            initial = eatenAt,
            onDone = { viewModel.setEatenAt(it); showEatenAt = false },
            onDismiss = { showEatenAt = false }
        )
    }

    // Quick Add Dialog
    if (showQuickAddDialog) {
        QuickAddDialog(
            mealTypeId = viewModel.targetMealTypeId,
            mealName = viewModel.targetMealName,
            date = viewModel.targetDate,
            onDismiss = { showQuickAddDialog = false },
            onConfirm = { entry ->
                viewModel.stageEntries(listOf(entry))
                showQuickAddDialog = false
            }
        )
    }

    // Voice Log Dialog
    if (showVoiceLogDialog) {
        VoiceLogDialog(
            mealTypeId = viewModel.targetMealTypeId,
            mealName = viewModel.targetMealName,
            date = viewModel.targetDate,
            onDismiss = { showVoiceLogDialog = false },
            onParsedEntries = { entries ->
                viewModel.stageEntries(entries)
                showVoiceLogDialog = false
            }
        )
    }

    // Custom Food Dialog
    if (showCustomFoodDialog) {
        CustomFoodDialog(
            onDismiss = { showCustomFoodDialog = false; viewModel.clearLabelScan() },
            labelScan = labelScan,
            onScanLabel = { labelCapture.takePhoto() },
            onPickLabel = { labelCapture.pickFromGallery() },
            onCreateCustomFood = { name, brand, servingSize, servingUnit, calories, protein, carbs, fat, fiber, household ->
                viewModel.createCustomFood(
                    name = name,
                    brand = brand,
                    servingSize = servingSize,
                    servingUnit = servingUnit,
                    calories = calories,
                    protein = protein,
                    carbs = carbs,
                    fat = fat,
                    fiber = fiber,
                    autoStage = true,
                    household = household
                )
                showCustomFoodDialog = false
            }
        )
    }

    // AI Food Generation Dialog
    if (showAiGenerateDialog) {
        GenerateFoodAiDialog(
            initialName = searchQuery,
            isGenerating = isGeneratingAi,
            errorMessage = aiGenerationError,
            onDismiss = { showAiGenerateDialog = false },
            onGenerate = { name, description, imageBase64, imageMimeType ->
                viewModel.generateFoodWithAi(
                    name = name,
                    description = description,
                    imageBase64 = imageBase64,
                    imageMimeType = imageMimeType,
                    autoStage = true,
                    onSuccess = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showAiGenerateDialog = false
                    }
                )
            }
        )
    }
}

/** A meal typed into search, read on the phone: the foods it names and one button to add them all to the tray. */
@Composable
private fun TypedMealRow(plan: com.bytelog.app.assistant.QuickLogPlan, onAdd: () -> Unit) {
    val kcal = plan.matches.sumOf { it.calories }.let { kotlin.math.round(it).toInt() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ByteTomato.copy(alpha = 0.14f))
            .clickable(onClick = onAdd)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (plan.matches.size == 1) "Add this" else "Add these ${plan.matches.size}",
                color = ByteCream, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
            plan.matches.forEach { m ->
                val (q, unit) = m.portion()
                val amount = com.bytelog.app.ui.logging.Portions.tidy(q, unit).let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }
                Text("$amount $unit · ${m.food.name}", color = ByteCreamMuted, fontSize = 12.sp, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        Text("$kcal kcal", color = ByteTomato, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** One entry a family member logged for the same day and meal, ready to copy into the tray. */
@Composable
private fun FamilyLoggedFoodRow(
    entry: FoodEntry,
    subtitle: String,
    shape: RoundedCornerShape,
    inTray: Boolean,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onAdd)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.foodName,
                color = ByteCream,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = ByteCreamMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "${entry.calories.roundToInt()} kcal",
            color = ByteTomato,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (inTray) ByteTomato else ByteSurfaceVariantDark),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (inTray) Icons.Default.Check else Icons.Default.Add,
                contentDescription = if (inTray) "Added to tray" else "Add ${entry.foodName}",
                tint = if (inTray) ByteOnTomato else ByteCream,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

