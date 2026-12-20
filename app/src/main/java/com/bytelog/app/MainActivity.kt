package com.bytelog.app

import com.bytelog.app.ui.navigation.page
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bytelog.app.ui.screens.BarcodeScannerScreen
import com.bytelog.app.ui.screens.DiaryScreen
import com.bytelog.app.ui.screens.FastSearchScreen
import com.bytelog.app.ui.screens.SettingsScreen
import com.bytelog.app.ui.screens.ChatScreen
import com.bytelog.app.ui.splash.AnimatedSplashScreen
import com.bytelog.app.ui.splash.LocalSplashFab
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.LayoutCoordinates
import com.bytelog.app.ui.theme.ByteLogTheme
import com.bytelog.app.ui.theme.LocalReduceMotion
import com.bytelog.app.ui.navigation.NavMotion
import com.bytelog.app.ui.screens.RecentMealsScreen
import com.bytelog.app.ui.viewmodel.DiaryViewModel
import com.bytelog.app.ui.viewmodel.FastSearchViewModel
import com.bytelog.app.ui.viewmodel.FamilyViewModel
import com.bytelog.app.ui.viewmodel.MemberViewModel
import com.bytelog.app.ui.viewmodel.FoodEditorViewModel
import com.bytelog.app.ui.viewmodel.MyFoodsViewModel
import com.bytelog.app.ui.foods.FoodEditorScreen
import com.bytelog.app.ui.foods.MyFoodsScreen
import com.bytelog.app.ui.viewmodel.ChatViewModel
import com.bytelog.app.ui.viewmodel.RecipesViewModel
import com.bytelog.app.ui.recipes.CookModeScreen
import com.bytelog.app.ui.recipes.RecipeDetailScreen
import com.bytelog.app.ui.recipes.RecipeImportScreen

class MainActivity : ComponentActivity() {

    /** Text shared into the app (usually a recipe page URL). Consumed by the nav host. */
    private val sharedText = mutableStateOf<String?>(null)

    /** Where a home screen widget tap asked to go (see WidgetLinks), until the nav host has acted on it. */
    private val widgetDestination = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readSharedText(intent)
        readWidgetDestination(intent)
    }

    private fun readWidgetDestination(intent: Intent?) {
        intent?.getStringExtra(com.bytelog.app.widget.WidgetLinks.EXTRA_DEST)?.let {
            widgetDestination.value = it
            intent.removeExtra(com.bytelog.app.widget.WidgetLinks.EXTRA_DEST)
        }
    }

    private fun readSharedText(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { sharedText.value = it }
        }
    }

    override fun onResume() {
        super.onResume()
        checkForUpdate()
        // Health Connect is written while Salt is open (on opening, and as the diary changes)
        (application as ByteLogApplication).apply { inForeground = true; requestHealthSync(delayMs = 500) }
    }

    override fun onPause() {
        (application as ByteLogApplication).inForeground = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app with an update downloaded: install it now, while it can't interrupt anything. Android 12+
        // installs an app's own update without asking (once the app has installed it before); if it does ask,
        // the update stays ready and the home screen offers Install next time.
        val app = application as ByteLogApplication
        if (BuildConfig.SELF_UPDATE && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            app.appUpdater.state.value is com.bytelog.app.data.update.UpdateState.Ready
        ) {
            app.applicationScope.launch {
                if (app.settingsRepository.autoInstallUpdates.first() && !app.inForeground) app.appUpdater.installReady(quietly = true)
            }
        }
    }

    /**
     * On opening (at most every ten minutes): looks for a new version on GitHub and, when there is one, downloads it
     * in the background so the home screen can offer it ready to install.
     */
    private fun checkForUpdate() {
        if (!BuildConfig.SELF_UPDATE) return // the Play build is updated by Google Play
        val app = application as ByteLogApplication
        app.applicationScope.launch {
            val settings = app.settingsRepository
            runCatching { settings.clearOldGithubToken() }
            if (!settings.autoCheckUpdates.first()) return@launch
            if (app.appUpdater.checkIfDue(settings.lastUpdateCheck.first())) settings.saveLastUpdateCheck(System.currentTimeMillis())
            val available = app.appUpdater.state.value as? com.bytelog.app.data.update.UpdateState.Available ?: return@launch
            if (settings.autoInstallUpdates.first() && available.info.version != settings.dismissedUpdate.first()) {
                app.appUpdater.prepare(available.info)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android 12+ System Splash Screen hook. It stays up until the saved theme is known, so the app never
        // draws a frame in the phone's light/dark mode when the user chose the other one.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val appearance = (application as ByteLogApplication).settingsRepository
        if (lastAppearance == null) {
            splash.setKeepOnScreenCondition { lastAppearance == null }
            (application as ByteLogApplication).applicationScope.launch {
                lastAppearance = Appearance(appearance.themeMode.first(), appearance.themeColor.first(), appearance.reduceTransparency.first(), appearance.uiSize.first(), appearance.colorStyle.first())
            }
        }
        enableEdgeToEdge()

        val app = application as ByteLogApplication
        val foodRepo = app.foodRepository
        val settingsRepo = app.settingsRepository
        if (savedInstanceState == null) {
            readSharedText(intent)
            readWidgetDestination(intent)
        }

        setContent {
            // Start from the last known appearance (kept across activity re-creation), never from a guess: a
            // screen rebuilt after rotation or a return from the background would otherwise flash, or stay, in
            // the phone's light/dark mode instead of the one chosen in Settings.
            val known = lastAppearance ?: Appearance()
            val themeMode by settingsRepo.themeMode.collectAsState(initial = known.themeMode)
            val themeColor by settingsRepo.themeColor.collectAsState(initial = known.themeColor)
            val deviceColors = themeColor == com.bytelog.app.ui.theme.ThemeColor.Device
            val seedColor = (themeColor as? com.bytelog.app.ui.theme.ThemeColor.Custom)?.let { androidx.compose.ui.graphics.Color(it.argb) }
            val reduceTransparency by settingsRepo.reduceTransparency.collectAsState(initial = known.reduceTransparency)
            val uiSize by settingsRepo.uiSize.collectAsState(initial = known.uiSize)
            val colorStyle by settingsRepo.colorStyle.collectAsState(initial = known.colorStyle)
            androidx.compose.runtime.SideEffect { lastAppearance = Appearance(themeMode, themeColor, reduceTransparency, uiSize, colorStyle) }
            val dark = when (themeMode) {
                com.bytelog.app.ui.theme.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
                com.bytelog.app.ui.theme.ThemeMode.LIGHT -> false
                com.bytelog.app.ui.theme.ThemeMode.DARK -> true
            }
            // The window behind the app follows too (its XML theme is light), so nothing light shows through
            // the see-through pages or during transitions.
            val windowColor = if (dark) android.graphics.Color.BLACK else android.graphics.Color.rgb(0xF2, 0xF3, 0xF5)
            androidx.compose.runtime.SideEffect { window.decorView.setBackgroundColor(windowColor) }
            ByteLogTheme(darkTheme = dark, dynamicColor = deviceColors, reduceTransparency = reduceTransparency, seedColor = seedColor, colorStyle = colorStyle) {
            // The chosen size scales everything drawn below (and the phone's own font size still applies on top)
            com.bytelog.app.ui.theme.UiScale(uiSize) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    // Once per launch: not again when the screen rotates or the activity is rebuilt
                    var showAnimatedSplash by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(savedInstanceState == null) }

                    // The app starts underneath the splash, so the diary loads and syncs while it plays rather
                    // than after it; the splash's last frames grow into the app's background and reveal it ready.
                    // After a crash: the report first, before anything that might crash again
                    var crashReport by androidx.compose.runtime.remember { mutableStateOf(com.bytelog.app.util.CrashLog.pending(this@MainActivity)) }
                    val report = crashReport
                    if (report != null) {
                        com.bytelog.app.ui.screens.CrashReportScreen(report, onContinue = {
                            com.bytelog.app.util.CrashLog.clear(this@MainActivity)
                            crashReport = null
                            app.startCloud()
                        })
                        return@Surface
                    }

                    val landing = if (showAnimatedSplash) remember { mutableStateOf<LayoutCoordinates?>(null) } else null
                    CompositionLocalProvider(LocalSplashFab provides landing) {
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                            androidx.compose.foundation.layout.Box(
                                if (showAnimatedSplash) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()
                            ) {
                                ByteLogNavHost(
                                    app = app,
                                    foodRepo = foodRepo,
                                    settingsRepo = settingsRepo,
                                    sharedText = sharedText.value,
                                    onSharedTextConsumed = { sharedText.value = null },
                                    widgetDestination = widgetDestination.value,
                                    onWidgetDestinationConsumed = { widgetDestination.value = null }
                                )
                            }
                            if (showAnimatedSplash) {
                                AnimatedSplashScreen(onSplashFinished = { showAnimatedSplash = false })
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/** Key a page's saved state receives "<old id>|<new id>" under when the food editor it opened finishes. */
const val FOOD_EDIT_RESULT = "food_edit_result"

@Composable
fun ByteLogNavHost(
    app: ByteLogApplication,
    foodRepo: com.bytelog.app.data.repository.FoodRepository,
    settingsRepo: com.bytelog.app.data.repository.SettingsRepository,
    sharedText: String? = null,
    onSharedTextConsumed: () -> Unit = {},
    widgetDestination: String? = null,
    onWidgetDestinationConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    // A widget's "share this meal with family" tap: the Diary opens the share sheet for that meal
    var shareRequest by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(widgetDestination) {
        val dest = com.bytelog.app.widget.WidgetLinks.parse(widgetDestination) ?: return@LaunchedEffect
        // Consumed only once acted on: clearing it first restarts this effect, which cancelled the search and scan
        // routes while they looked up the meal, so a launcher search only opened the app
        val date = java.time.LocalDate.now().toString()
        suspend fun mealRoute(base: String, meal: String, query: String = "") {
            val types = foodRepo.getAllMealTypes().first()
            val type = types.firstOrNull { it.name.trim().equals(meal, ignoreCase = true) } ?: types.firstOrNull()
            val id = type?.id ?: meal.lowercase()
            val name = type?.name ?: meal
            val q = if (query.isNotBlank()) "?q=${android.net.Uri.encode(query)}" else ""
            // Navigation must happen on the main thread, whichever thread the meal lookup resumed on
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                navController.navigate("$base/${android.net.Uri.encode(id)}/${android.net.Uri.encode(name)}/$date$q") { launchSingleTop = true }
            }
        }
        when (dest) {
            com.bytelog.app.widget.WidgetDestination.Diary -> navController.popBackStack("diary", false)
            com.bytelog.app.widget.WidgetDestination.Family -> navController.navigate("family") { launchSingleTop = true }
            is com.bytelog.app.widget.WidgetDestination.Search -> mealRoute("search", dest.meal, dest.query)
            is com.bytelog.app.widget.WidgetDestination.Chat -> {
                if (dest.draft.isNotBlank()) com.bytelog.app.quick.ChatDraft.pending.value = dest.draft
                navController.navigate(NavMotion.CHAT) { launchSingleTop = true }
            }
            is com.bytelog.app.widget.WidgetDestination.Scan -> mealRoute("barcode", dest.meal)
            is com.bytelog.app.widget.WidgetDestination.Share -> { shareRequest = dest.meal; navController.popBackStack("diary", false) }
        }
        onWidgetDestinationConsumed()
    }
    // Activity-scoped so the diary, recipe pages and cook mode share one recipes/batches state.
    val recipesViewModel: RecipesViewModel = viewModel {
        RecipesViewModel(app.recipeRepository, app.mealPrepRepository, app.mealTemplateRepository, foodRepo)
    }

    LaunchedEffect(sharedText) {
        if (!sharedText.isNullOrBlank()) {
            recipesViewModel.onSharedText(sharedText)
            onSharedTextConsumed()
            recipesViewModel.resetImport()
            navController.navigate("import") { launchSingleTop = true }
        }
    }

    // Family (people who share their diary with the user), shared by the Diary and the family pages. It needs the
    // Cor925 account, so the open-source build has no family pages.
    val familyRepo = app.familyRepository
    val familyViewModel: FamilyViewModel = viewModel { FamilyViewModel(familyRepo, app.accountManager.account) }
    val hasFamily = com.bytelog.app.BuildConfig.COR925_ACCOUNT

    val reduceMotion = LocalReduceMotion.current
    NavHost(
        navController = navController,
        startDestination = "diary",
        enterTransition = { NavMotion.enter(this, reduceMotion) },
        exitTransition = { NavMotion.exit(this, reduceMotion) },
        popEnterTransition = { NavMotion.popEnter(this, reduceMotion) },
        popExitTransition = { NavMotion.popExit(this, reduceMotion) }
    ) {
        // 1. Daily Diary / Timeline
        page("diary") {
            val diaryViewModel: DiaryViewModel = viewModel {
                DiaryViewModel(foodRepo, app.waterRepository, settingsRepo, app.weightRepository, app.mealTemplateRepository, app.planRepository, app.priceRepository)
            }
            DiaryScreen(
                viewModel = diaryViewModel,
                recipesViewModel = recipesViewModel,
                onOpenRecipe = { id -> navController.navigate("recipe/$id") },
                onImportRecipe = {
                    recipesViewModel.resetImport()
                    navController.navigate("import")
                },
                onNavigateToSearch = { mealId, mealName, date ->
                    navController.navigate("search/$mealId/$mealName/$date")
                },
                onNavigateToBarcode = { mealId, mealName, date ->
                    navController.navigate("barcode/$mealId/$mealName/$date")
                },
                onNavigateToPhoto = { mealId, mealName, date ->
                    navController.navigate("search/$mealId/$mealName/$date?photo=true")
                },
                onNavigateToChat = {
                    navController.navigate(NavMotion.CHAT) { launchSingleTop = true }
                },
                onNavigateToSettings = {
                    navController.navigate("settings") { launchSingleTop = true }
                },
                onOpenRecentMeals = {
                    navController.navigate(NavMotion.RECENT_MEALS) { launchSingleTop = true }
                },
                familyViewModel = familyViewModel.takeIf { hasFamily },
                onOpenFamily = { navController.navigate("family") { launchSingleTop = true } },
                onOpenFamilyMember = { id -> navController.navigate("family/${android.net.Uri.encode(id)}?date=${diaryViewModel.selectedDate.value}") { launchSingleTop = true } },
                openShareFor = shareRequest,
                onShareRequestHandled = { shareRequest = null },
                onOpenShoppingList = { navController.navigate("shopping") { launchSingleTop = true } },
                onOpenPlanner = { navController.navigate("planner") { launchSingleTop = true } },
                onOpenKitchen = { navController.navigate("kitchen") { launchSingleTop = true } },
                onScanReceipt = { navController.navigate("receipt") { launchSingleTop = true } },
                onBestValue = { navController.navigate("value") { launchSingleTop = true } },
                fastingRepository = app.fastingRepository,
                caffeineRepository = app.caffeineRepository,
                entryPhotos = app.entryPhotos,
                onOpenFasting = { navController.navigate("fasting") { launchSingleTop = true } },
                onOpenCaffeine = { navController.navigate("caffeine") { launchSingleTop = true } },
                onWeightReports = { navController.navigate("reports?weight=true") },
                onOpenReports = { navController.navigate("reports") { launchSingleTop = true } },
                onOpenProgressPhotos = { navController.navigate("progress_photos") { launchSingleTop = true } },
                onOpenHealthConnect = { navController.navigate("health_connect_detail") { launchSingleTop = true } },
                onEditFood = { id -> navController.navigate("food/${android.net.Uri.encode(id)}") { launchSingleTop = true } },
                updateBanner = if (BuildConfig.SELF_UPDATE) { modifier -> com.bytelog.app.ui.components.UpdateBanner(app.appUpdater, settingsRepo, modifier) } else null,
                progressPhotos = app.progressPhotoRepository.photos,
                loadPhoto = { item -> app.progressPhotoRepository.loadBitmap(item, maxDim = 320) },
                healthSummary = remember { homeHealthSummary(app, settingsRepo) }
            )
        }

        // 1d. The meal planner: the days ahead, everything planned editable
        page("planner") {
            val vm: com.bytelog.app.ui.viewmodel.MealPlannerViewModel = viewModel {
                com.bytelog.app.ui.viewmodel.MealPlannerViewModel(app.planRepository, foodRepo, settingsRepo, prices = app.priceRepository)
            }
            com.bytelog.app.ui.screens.MealPlannerScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onAddFood = { date, mealId, mealName -> navController.navigate("search/$mealId/$mealName/$date?plan=true") },
                onShoppingList = { navController.navigate("shopping") { launchSingleTop = true } },
                onAskChat = { navController.navigate(NavMotion.CHAT) { launchSingleTop = true } }
            )
        }

        // 1c. What to buy for the planned food
        page("shopping") {
            val vm: com.bytelog.app.ui.viewmodel.ShoppingListViewModel = viewModel {
                com.bytelog.app.ui.viewmodel.ShoppingListViewModel(app.planRepository, app.priceRepository, foodRepo, context = app)
            }
            com.bytelog.app.ui.screens.ShoppingListScreen(
                viewModel = vm, onBack = { navController.popBackStack() },
                onScanReceipt = { navController.navigate("receipt") { launchSingleTop = true } },
                onBestValue = { navController.navigate("value") { launchSingleTop = true } }
            )
        }

        // 1g. Kitchen Mode: recipe gallery + 12-hour Family Table
        page("kitchen") {
            val recipeViews by recipesViewModel.recipes.collectAsState()
            val todayStr = remember { java.time.LocalDate.now().toString() }
            val todayEntries by foodRepo.getEntriesForDate(todayStr).collectAsState(initial = emptyList())
            val eatenTodayKcal = remember(todayEntries) { todayEntries.sumOf { it.calories.toDouble() }.toFloat() }
            com.bytelog.app.ui.recipes.KitchenScreen(
                templates = remember(recipeViews) { recipeViews.map { it.template } },
                detailsByTemplateId = remember(recipeViews) {
                    recipeViews.mapNotNull { rv -> rv.details?.let { rv.template.id to it } }.toMap()
                },
                familyTable = app.familyTableRepository,
                settingsRepository = settingsRepo,
                eatenTodayCalories = eatenTodayKcal,
                onOpenRecipe = { id -> navController.navigate("recipe/$id") },
                onImportRecipe = {
                    recipesViewModel.resetImport()
                    navController.navigate("import")
                },
                onOpenShoppingList = { navController.navigate("shopping") { launchSingleTop = true } },
                onBack = { navController.popBackStack() }
            )
        }

        // 1f. Bang for your buck: priced foods ranked by a nutrient per dollar
        page("value") {
            val vm: com.bytelog.app.ui.viewmodel.BestValueViewModel = viewModel {
                com.bytelog.app.ui.viewmodel.BestValueViewModel(app.priceRepository, foodRepo)
            }
            com.bytelog.app.ui.screens.BestValueScreen(
                viewModel = vm, onBack = { navController.popBackStack() },
                onOpenFood = { id -> navController.navigate("food/${android.net.Uri.encode(id)}") { launchSingleTop = true } },
                onScanReceipt = { navController.navigate("receipt") { launchSingleTop = true } }
            )
        }

        // 1e. Prices from a receipt, read on the phone and matched to the shopping list and foods
        page("receipt") {
            val vm: com.bytelog.app.ui.viewmodel.ReceiptViewModel = viewModel {
                com.bytelog.app.ui.viewmodel.ReceiptViewModel(
                    com.bytelog.app.data.receipts.MlKitReceiptReader(app), app.priceRepository, app.planRepository, foodRepo
                )
            }
            com.bytelog.app.ui.screens.ReceiptScreen(
                viewModel = vm, onBack = { navController.popBackStack() },
                onShoppingList = {
                    if (!navController.popBackStack("shopping", inclusive = false)) {
                        navController.popBackStack()
                        navController.navigate("shopping") { launchSingleTop = true }
                    }
                }
            )
        }

        // 1b. Copy recent meals into the day open in the Diary (shares the Diary's view model)
        page(NavMotion.RECENT_MEALS) { entry ->
            val diaryEntry = remember(entry) { navController.getBackStackEntry("diary") }
            val diaryViewModel: DiaryViewModel = viewModel(diaryEntry) {
                DiaryViewModel(foodRepo, app.waterRepository, settingsRepo, app.weightRepository, app.mealTemplateRepository, app.planRepository, app.priceRepository)
            }
            val targetDate by diaryViewModel.selectedDate.collectAsState()
            val recentMeals by diaryViewModel.recentMealsHistory.collectAsState()
            RecentMealsScreen(
                targetDate = targetDate,
                recentMeals = recentMeals,
                onBack = { navController.popBackStack() },
                onCopyMeals = { selected, date ->
                    diaryViewModel.copyMultipleMeals(selected, date)
                    navController.popBackStack()
                }
            )
        }

        // 2. Fast-Search & Multi-Add Staging
        page(
            route = com.bytelog.app.ui.navigation.SEARCH_ROUTE,
            arguments = listOf(
                navArgument("mealTypeId") { type = NavType.StringType },
                navArgument("mealName") { type = NavType.StringType },
                navArgument("date") { type = NavType.StringType },
                navArgument("photo") { type = NavType.BoolType; defaultValue = false },
                // From the meal planner: plan on the day (even today) instead of logging
                navArgument("plan") { type = NavType.BoolType; defaultValue = false },
                // From a launcher command: the search typed in
                navArgument("q") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { backStackEntry ->
            val initialQuery = backStackEntry.arguments?.getString("q")
            val startWithPhoto = backStackEntry.arguments?.getBoolean("photo") ?: false
            val planOnly = backStackEntry.arguments?.getBoolean("plan") ?: false
            val mealTypeId = backStackEntry.arguments?.getString("mealTypeId") ?: "breakfast"
            val mealName = backStackEntry.arguments?.getString("mealName") ?: "Breakfast"
            val date = backStackEntry.arguments?.getString("date") ?: ""

            val fastSearchViewModel: FastSearchViewModel = viewModel {
                FastSearchViewModel(
                    foodRepository = foodRepo,
                    mealTemplates = app.mealTemplateRepository.templates,
                    plans = app.planRepository,
                    familyRepository = familyRepo.takeIf { hasFamily },
                    initialFamilyMembers = familyViewModel.state.value.members,
                    account = app.accountManager.account.takeIf { hasFamily },
                ).apply {
                    initContext(mealTypeId, mealName, date)
                    if (planOnly && date.isNotBlank()) setPlanDays(setOf(date))
                    if (!initialQuery.isNullOrBlank()) setSearchQuery(initialQuery)
                }
            }

            // A launcher search while this page is already open reuses it (single top) with the new text: type it in.
            // The text already applied is remembered, so turning the phone doesn't undo what was typed since.
            var appliedQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialQuery) }
            LaunchedEffect(initialQuery) {
                if (!initialQuery.isNullOrBlank() && initialQuery != appliedQuery) {
                    fastSearchViewModel.setSearchQuery(initialQuery)
                    appliedQuery = initialQuery
                }
            }

            // The food editor reports back here so staged entries of an edited food follow the edit
            val foodEdit by backStackEntry.savedStateHandle.getStateFlow<String?>(FOOD_EDIT_RESULT, null).collectAsState()
            LaunchedEffect(foodEdit) {
                val parts = foodEdit?.split('|') ?: return@LaunchedEffect
                fastSearchViewModel.onFoodEdited(parts[0], parts.getOrNull(1)?.ifBlank { null })
                backStackEntry.savedStateHandle[FOOD_EDIT_RESULT] = null
            }

            com.bytelog.app.ui.family.LoggingSession(fastSearchViewModel, familyViewModel.takeIf { hasFamily }) {
                FastSearchScreen(
                    viewModel = fastSearchViewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToBarcode = { navController.navigate("barcode/$mealTypeId/$mealName/$date") },
                    onEditFood = { id -> navController.navigate("food/${android.net.Uri.encode(id)}") { launchSingleTop = true } },
                    startWithPhoto = startWithPhoto
                )
            }
        }

        // 3. Continuous Burst Barcode Scanner
        page(
            route = "barcode/{mealTypeId}/{mealName}/{date}",
            arguments = listOf(
                navArgument("mealTypeId") { type = NavType.StringType },
                navArgument("mealName") { type = NavType.StringType },
                navArgument("date") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val mealTypeId = backStackEntry.arguments?.getString("mealTypeId") ?: "breakfast"
            val mealName = backStackEntry.arguments?.getString("mealName") ?: "Breakfast"
            val date = backStackEntry.arguments?.getString("date") ?: ""

            // The scanner adds to the same tray as the search it was opened from, so scanning and searching mix freely
            // (opened on its own, e.g. from a widget, it has a tray of its own)
            val fastSearchViewModel: FastSearchViewModel = viewModel(viewModelStoreOwner = com.bytelog.app.ui.navigation.rememberTrayOwner(navController, backStackEntry)) {
                FastSearchViewModel(foodRepo, app.mealTemplateRepository.templates, app.planRepository,
                    familyRepository = familyRepo.takeIf { hasFamily }, account = app.accountManager.account).apply {
                    initContext(mealTypeId, mealName, date)
                }
            }

            com.bytelog.app.ui.family.LoggingSession(fastSearchViewModel, familyViewModel.takeIf { hasFamily }) {
                BarcodeScannerScreen(
                    viewModel = fastSearchViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }

        // 4. Settings Screen
        page("settings") {
            SettingsScreen(
                settingsRepository = settingsRepo,
                foodRepository = foodRepo,
                waterRepository = app.waterRepository,
                weightRepository = app.weightRepository,
                mealTemplateRepository = app.mealTemplateRepository,
                onNavigateBack = { navController.popBackStack() },
                onOpenMyFoods = { navController.navigate("my_foods") { launchSingleTop = true } },
                onOpenFamily = if (hasFamily) ({ navController.navigate("family") { launchSingleTop = true } }) else null,
                onOpenHealthConnectDetail = { navController.navigate("health_connect_detail") { launchSingleTop = true } },
                onOpenReports = { navController.navigate("reports") { launchSingleTop = true } },
                onOpenProgressPhotos = { navController.navigate("progress_photos") { launchSingleTop = true } },
                onOpenFasting = { navController.navigate("fasting") { launchSingleTop = true } },
                onOpenCaffeine = { navController.navigate("caffeine") { launchSingleTop = true } },
                appUpdater = if (BuildConfig.SELF_UPDATE) app.appUpdater else null,
                accountManager = app.accountManager,
                syncBackend = app.syncBackend
            )
        }

        // 4d. Family: everyone sharing their diary, and one person's diary
        page("family") {
            com.bytelog.app.ui.family.FamilyScreen(
                viewModel = familyViewModel,
                onBack = { navController.popBackStack() },
                onOpenMember = { id -> navController.navigate("family/${android.net.Uri.encode(id)}") { launchSingleTop = true } }
            )
        }
        page(
            route = "family/{userId}?add={add}&date={date}",
            arguments = listOf(
                navArgument("userId") { type = NavType.StringType },
                navArgument("add") { type = NavType.BoolType; defaultValue = false },
                navArgument("date") { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry ->
            val userId = entry.arguments?.getString("userId").orEmpty()
            val date = entry.arguments?.getString("date").orEmpty().ifBlank { java.time.LocalDate.now().toString() }
            val account by app.accountManager.account.collectAsState()
            val owner = account?.uid ?: return@page
            val vm: MemberViewModel = viewModel(key = "member-$owner") { MemberViewModel(familyRepo, foodRepo, userId, date) }
            val state by vm.state.collectAsState()
            val sent by entry.savedStateHandle.getStateFlow<String?>("loggedDay", null).collectAsState()
            LaunchedEffect(sent) {
                sent?.let {
                    vm.setDate(it)
                    entry.savedStateHandle["loggedDay"] = null
                    android.widget.Toast.makeText(app, "Logged for ${state.member?.displayName ?: "family"}", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            com.bytelog.app.ui.family.FamilyTheme(state.member) {
                com.bytelog.app.ui.family.MemberDiaryScreen(viewModel = vm, onBack = { navController.popBackStack() },
                    startAdding = entry.arguments?.getBoolean("add") == true,
                    onLog = { navController.navigate("logFor/${android.net.Uri.encode(owner)}/${android.net.Uri.encode(userId)}/${state.date}") })
            }
        }
        page("logFor/{owner}/{userId}/{date}") { entry ->
            val owner = entry.arguments?.getString("owner")
            val uid = entry.arguments?.getString("userId")
            val date = entry.arguments?.getString("date").orEmpty()
            val account by app.accountManager.account.collectAsState()
            val family by familyViewModel.state.collectAsState()
            val member = family.members.singleOrNull { it.userId == uid && it.canWriteDiary }
            if (owner == null || owner != account?.uid || family.owner != owner || member == null) {
                LaunchedEffect(owner, account, family.loading, member) {
                    if (owner != account?.uid || !family.loading) navController.popBackStack()
                }
                return@page
            }
            val tray: FastSearchViewModel = viewModel {
                FastSearchViewModel(foodRepo, app.mealTemplateRepository.templates, familyRepository = familyRepo,
                    initialFamilyMembers = family.members, account = app.accountManager.account, recipient = member, ownerUid = owner).apply {
                    val meal = com.bytelog.app.data.repository.ChatRepository.mealAt(java.time.LocalTime.now())
                    initContext(meal.lowercase(), meal, date)
                }
            }
            com.bytelog.app.ui.family.FamilyLogScreen(tray, close = { navController.popBackStack() }) { day ->
                navController.previousBackStackEntry?.savedStateHandle?.set("loggedDay", day)
                navController.popBackStack()
            }
        }

        // 4b. The user's own foods
        page("my_foods") { entry ->
            val vm: MyFoodsViewModel = viewModel { MyFoodsViewModel(foodRepo) }
            val foodEdit by entry.savedStateHandle.getStateFlow<String?>(FOOD_EDIT_RESULT, null).collectAsState()
            LaunchedEffect(foodEdit) {
                if (foodEdit != null) { vm.refresh(); entry.savedStateHandle[FOOD_EDIT_RESULT] = null }
            }
            MyFoodsScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onOpenFood = { id -> navController.navigate("food/${android.net.Uri.encode(id)}") { launchSingleTop = true } },
                onBestValue = { navController.navigate("value") { launchSingleTop = true } }
            )
        }

        // 4c. Edit one food
        page(
            route = "food/{foodId}",
            arguments = listOf(navArgument("foodId") { type = NavType.StringType })
        ) { entry ->
            val foodId = entry.arguments?.getString("foodId").orEmpty()
            val vm: FoodEditorViewModel = viewModel { FoodEditorViewModel(foodRepo, foodId, app.priceRepository) }
            FoodEditorScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onFinished = { saved ->
                    // "<old id>|<new id>" (new id blank after a delete) for whichever page opened the editor
                    navController.previousBackStackEntry?.savedStateHandle?.set(FOOD_EDIT_RESULT, "$foodId|${saved?.id.orEmpty()}")
                    navController.popBackStack()
                }
            )
        }

        // 5. Recipe import (URL, shared link or pasted text)
        page("import") {
            val initial = remember { recipesViewModel.consumeSharedText() }
            RecipeImportScreen(
                viewModel = recipesViewModel,
                initialInput = initial,
                onBack = { navController.popBackStack() },
                onSaved = { id ->
                    navController.navigate("recipe/$id") {
                        popUpTo("import") { inclusive = true }
                    }
                }
            )
        }

        // 6. Recipe page: ingredients, directions, batch & log actions
        page(
            route = "recipe/{templateId}",
            arguments = listOf(navArgument("templateId") { type = NavType.StringType })
        ) { backStackEntry ->
            val templateId = backStackEntry.arguments?.getString("templateId").orEmpty()
            RecipeDetailScreen(
                viewModel = recipesViewModel,
                templateId = templateId,
                onBack = { navController.popBackStack() },
                onCook = { navController.navigate("cook/$templateId") }
            )
        }

        // 7. Cook mode
        page(
            route = "cook/{templateId}",
            arguments = listOf(navArgument("templateId") { type = NavType.StringType })
        ) { backStackEntry ->
            CookModeScreen(
                viewModel = recipesViewModel,
                templateId = backStackEntry.arguments?.getString("templateId").orEmpty(),
                onClose = { navController.popBackStack() }
            )
        }

        // 8. The assistant's chat
        page(NavMotion.CHAT) {
            val chatViewModel: ChatViewModel = viewModel {
                ChatViewModel(app.chatRepository)
            }
            ChatScreen(
                viewModel = chatViewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenShoppingList = { navController.navigate("shopping") { launchSingleTop = true } },
                onOpenPlanner = { navController.navigate("planner") { launchSingleTop = true } }
            )
        }

        // 10. Caffeine Tracking & Decay Curve
        page("caffeine") {
            val vm: com.bytelog.app.ui.caffeine.CaffeineViewModel = viewModel(
                factory = com.bytelog.app.ui.caffeine.CaffeineViewModel.factory(app.caffeineRepository)
            )
            com.bytelog.app.ui.caffeine.CaffeineScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        // 11. Progress Photos (Gallery, Side-by-Side Compare, Time-Lapse)
        page("progress_photos") {
            val vm: com.bytelog.app.ui.photos.ProgressPhotoViewModel = viewModel(
                factory = com.bytelog.app.ui.photos.ProgressPhotoViewModel.factory(app.progressPhotoRepository, settingsRepo)
            )
            com.bytelog.app.ui.photos.ProgressPhotosScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
                onOpenCamera = { pose ->
                    navController.navigate("progress_photos_camera/${pose.apiValue}")
                }
            )
        }
        page(
            route = "progress_photos_camera/{pose}",
            arguments = listOf(navArgument("pose") { type = NavType.StringType })
        ) { entry ->
            val poseArg = entry.arguments?.getString("pose")
            val vm: com.bytelog.app.ui.photos.ProgressPhotoViewModel = viewModel(
                factory = com.bytelog.app.ui.photos.ProgressPhotoViewModel.factory(app.progressPhotoRepository, settingsRepo)
            )
            com.bytelog.app.ui.photos.ProgressPhotoCameraScreen(
                viewModel = vm,
                initialPose = com.bytelog.app.data.photos.PhotoPose.fromApiValue(poseArg) ?: com.bytelog.app.data.photos.PhotoPose.FRONT,
                onNavigateBack = { navController.popBackStack() },
                onPhotoSaved = { navController.popBackStack() }
            )
        }

        // 12. Active Fasting
        page("fasting") {
            val vm: com.bytelog.app.ui.fasting.FastingViewModel = viewModel(
                factory = com.bytelog.app.ui.fasting.FastingViewModel.Factory(app.fastingRepository)
            )
            com.bytelog.app.ui.fasting.FastingScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        // 13. Detailed Health Connect & Historical Backfill
        page("health_connect_detail") {
            com.bytelog.app.ui.health.HealthConnectDetailScreen(
                extendedSync = app.healthConnectExtendedSync,
                backfill = app.healthConnectBackfill,
                foodImport = app.healthConnectFoodImport,
                onBack = { navController.popBackStack() }
            )
        }

        // 14. Detailed & Customizable Reports
        page("reports?weight={weight}", listOf(navArgument("weight") {
            type = NavType.BoolType
            defaultValue = false
        })) { entry ->
            val vm: com.bytelog.app.ui.reports.ReportsViewModel = viewModel(
                factory = com.bytelog.app.ui.reports.ReportsViewModel.Factory(app.reportsRepository, app.reportConfigStore)
            )
            com.bytelog.app.ui.reports.ReportsScreen(
                startOnWeight = entry.arguments?.getBoolean("weight") == true,
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

/** The appearance settings that pick the theme. */
private data class Appearance(
    val themeMode: com.bytelog.app.ui.theme.ThemeMode = com.bytelog.app.ui.theme.ThemeMode.SYSTEM,
    val themeColor: com.bytelog.app.ui.theme.ThemeColor = com.bytelog.app.ui.theme.ThemeColor.Device,
    val reduceTransparency: Boolean = false,
    val uiSize: com.bytelog.app.ui.theme.UiSize = com.bytelog.app.ui.theme.UiSize.DEFAULT,
    val colorStyle: com.bytelog.app.ui.theme.ColorStyle = com.bytelog.app.ui.theme.ColorStyle.BALANCED
)

/** The last appearance the app drew with, kept for as long as the process lives. */
@Volatile private var lastAppearance: Appearance? = null

/** Health Connect for the home screen's tile: whether it writes, the last sync, and today's steps, sleep and so on. */
private fun homeHealthSummary(
    app: ByteLogApplication,
    settingsRepo: com.bytelog.app.data.repository.SettingsRepository
): kotlinx.coroutines.flow.Flow<com.bytelog.app.ui.dashboard.HealthSummary> = kotlinx.coroutines.flow.combine(
    settingsRepo.healthConnectWrite, app.healthConnectSync.status, app.healthConnectExtendedSync.snapshots
) { on, st, snaps ->
    val today = snaps[java.time.LocalDate.now().toString()]
    com.bytelog.app.ui.dashboard.HealthSummary(
        on, st.lastRun, st.written, st.error,
        steps = today?.steps, activeKcal = today?.activeCaloriesKcal, sleepMinutes = today?.sleepMinutes,
        restingHr = today?.restingHrBpm, distanceMeters = today?.distanceMeters
    )
}
