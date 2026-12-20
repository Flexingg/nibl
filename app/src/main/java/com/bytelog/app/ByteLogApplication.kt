package com.bytelog.app

import android.app.Application
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ByteLogApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database by lazy {
        ByteLogDatabase.getDatabase(
            this, applicationScope, syncTriggers = com.bytelog.app.cloud.CloudFlavor.SYNC_TRIGGERS
        )
    }
    val settingsRepository by lazy { SettingsRepository(this) }

    /** What reaches beyond Room (the user's own AI, food databases) or is worked out from it. See Remotes. */
    val remotes: com.bytelog.app.data.remote.Remotes by lazy {
        com.bytelog.app.data.remote.Remotes(
            // The AI features use the user's own model and key (Settings > Research assistant)
            ai = com.bytelog.app.research.ByokDiaryAi { com.bytelog.app.research.ResearchFactory.provider(settingsRepository.researchConfig.first()) },
            search = com.bytelog.app.data.remote.DirectFoodSearch(
                BuildConfig.USDA_API_KEY, userAgent = "Salt/${BuildConfig.VERSION_NAME} (Android; https://cor925.com)"
            ),
            fasting = com.bytelog.app.data.fasting.LocalFasting(database.fastDao(), database.userPrefDao()),
            caffeine = com.bytelog.app.data.caffeine.LocalCaffeine(database.foodEntryDao(), database.userPrefDao(), database.mealTypeDao()),
        )
    }

    /** The Cor925 account (Google Play build); a no-op in the open-source build. */
    val accountManager: com.bytelog.app.cloud.AccountManager by lazy { com.bytelog.app.cloud.CloudFlavor.accountManager(this) }

    /** Mirrors Room to Firestore under the Cor925 account (Google Play build); a no-op in the open-source build. */
    val syncBackend: com.bytelog.app.cloud.sync.SyncBackend by lazy {
        com.bytelog.app.cloud.CloudFlavor.syncBackend(this, accountManager, { database }) {
            com.bytelog.app.cloud.sync.AccountSettingsSync(
                settingsRepository, database.userPrefDao(), com.bytelog.app.cloud.sync.DocStore(database)
            )
        }
    }

    /** Updates the app from its GitHub releases. */
    val appUpdater by lazy {
        com.bytelog.app.data.update.AppUpdater(
            this,
            BuildConfig.VERSION_NAME,
            debugBuild = BuildConfig.DEBUG,
            playFlavor = BuildConfig.APPLICATION_ID == "com.cor925.salt",
        )
    }

    val foodRepository by lazy {
        FoodRepository(
            foodDao = database.foodDao(),
            foodEntryDao = database.foodEntryDao(),
            mealTypeDao = database.mealTypeDao(),
            ai = remotes.ai,
            search = remotes.search,
            settingsRepository = settingsRepository,
            appScope = applicationScope,
            prepBatchDao = database.prepBatchDao()
        ).also { repo ->
            // A drink with caffeine was logged: bring the caffeine card up to date
            repo.afterCaffeineLogged = { date -> runCatching { caffeineRepository.refresh(date) } }
        }
    }

    val planRepository by lazy { com.bytelog.app.data.repository.PlanRepository(database.plannedEntryDao(), foodRepository) }
    val priceRepository by lazy { com.bytelog.app.data.repository.PriceRepository(database.foodPriceDao()) }

    val healthConnectSync by lazy {
        com.bytelog.app.health.HealthConnectSync(
            this, com.bytelog.app.health.HealthConnectStore(this), database.foodEntryDao(), database.waterLogDao()
        )
    }

    /** True while Salt is on screen: Health Connect is only read and written then. */
    @Volatile var inForeground = false
    private var healthJob: kotlinx.coroutines.Job? = null
    @Volatile private var lastHealthRead = 0L

    /**
     * Writes recent days to Health Connect a few seconds after the diary settles (when it's turned on, permitted
     * and Salt is open).
     */
    @Volatile private var lastFoodRead = 0L

    /**
     * Brings in what other apps (MyFitnessPal, a watch app…) logged to Health Connect this past week, when that's on
     * and permitted. At most once a minute unless [force]d.
     */
    suspend fun readOtherAppsFood(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastFoodRead < 60_000L) return
        if (!settingsRepository.healthConnectReadFood.first()) return
        if (!com.bytelog.app.health.HealthConnectStore.canReadFoodOrWater(this)) return
        lastFoodRead = now
        runCatching { healthConnectFoodImport.syncRecent(days = 7) }
    }

    fun requestHealthSync(delayMs: Long = 3_000) {
        healthJob?.cancel()
        healthJob = applicationScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(delayMs)
            if (!inForeground) return@launch
            // Today's steps, sleep and heart rate for the home screen: read (not uploaded) at most every 15 minutes
            val now = System.currentTimeMillis()
            if (now - lastHealthRead > 15 * 60_000L) {
                lastHealthRead = now
                runCatching { if (healthConnectExtendedSync.isAvailable()) healthConnectExtendedSync.syncRecent(days = 1) }
            }
            readOtherAppsFood()
            if (!settingsRepository.healthConnectWrite.first()) return@launch
            if (!com.bytelog.app.health.HealthConnectStore.hasPermissions(this@ByteLogApplication)) return@launch
            healthConnectSync.syncDays()
        }
    }

    val waterRepository by lazy {
        com.bytelog.app.data.repository.WaterRepository(
            waterLogDao = database.waterLogDao(),
            settingsRepository = settingsRepository,
            appScope = applicationScope
        )
    }

    val weightRepository: com.bytelog.app.data.repository.WeightRepository by lazy {
        com.bytelog.app.data.repository.WeightRepository(
            weightDao = database.weightDao(),
            settingsRepository = settingsRepository,
            appScope = applicationScope
        ).also { repo ->
            // A weigh-in logged here goes to Health Connect too, when that's turned on in Health Connect's settings
            repo.afterLog = { date, kg, fat -> healthConnectExtendedSync.writeWeightToHealthConnect(date, kg, fat) }
        }
    }

    val mealTemplateRepository by lazy {
        com.bytelog.app.data.repository.MealTemplateRepository(
            mealTemplateDao = database.mealTemplateDao(),
            appScope = applicationScope,
            foodEntryDao = database.foodEntryDao(),
            foodRepository = foodRepository
        )
    }

    val recipeRepository by lazy {
        com.bytelog.app.data.repository.RecipeRepository(
            recipeDetailsDao = database.recipeDetailsDao(),
            ingredientAliasDao = database.ingredientAliasDao(),
            foodDao = database.foodDao(),
            foodRepository = foodRepository,
            mealTemplateRepository = mealTemplateRepository,
            ai = remotes.ai,
            search = remotes.search
        )
    }

    val mealPrepRepository by lazy {
        com.bytelog.app.data.repository.MealPrepRepository(
            prepBatchDao = database.prepBatchDao(),
            foodRepository = foodRepository,
            appScope = applicationScope
        )
    }

    val familyRepository by lazy {
        com.bytelog.app.data.family.FamilyRepository(
            com.bytelog.app.cloud.CloudFlavor.familyBackend(accountManager), foodRepository, database.mealTemplateDao(),
            relations = com.bytelog.app.data.family.Relations(getSharedPreferences("family_relations", MODE_PRIVATE)) { accountManager.account.value?.uid }
        )
    }

    val familyTableRepository by lazy {
        com.bytelog.app.data.family.FamilyTableRepository(
            this, accountManager, foodRepository, familyRepository
        )
    }

    /** The assistant's on-phone model: rules only, Gemini Nano, or a downloaded model. */
    val onDeviceModels by lazy { com.bytelog.app.assistant.ondevice.OnDeviceModels(this, applicationScope) }

    /** Reads logging requests on the phone (rules, then the on-phone model) and finds their foods among saved ones. */
    val quickLogRouter by lazy {
        com.bytelog.app.assistant.QuickLogRouter(
            candidates = foodRepository::savedFoodsMatching,
            reader = com.bytelog.app.assistant.ondevice.ModelReader({ onDeviceModels.current() }),
        )
    }

    val chatRepository by lazy {
        com.bytelog.app.data.repository.ChatRepository(
            foodRepository = foodRepository,
            appScope = applicationScope,
            settingsRepository = settingsRepository,
            planRepository = planRepository,
            toolBackend = com.bytelog.app.research.LocalToolBackend(
                foods = foodRepository,
                foodDao = database.foodDao(),
                entries = database.foodEntryDao(),
                search = remotes.search,
                water = waterRepository,
                weight = weightRepository,
                weightDao = database.weightDao(),
                settings = settingsRepository,
                waterLogDao = database.waterLogDao(),
                mealTemplates = mealTemplateRepository,
                mealTemplateDao = database.mealTemplateDao(),
                recipeDetailsDao = database.recipeDetailsDao(),
                fasting = fastingRepository,
                caffeine = caffeineRepository,
                mealPrep = mealPrepRepository,
                healthSync = healthConnectExtendedSync,
                family = familyRepository,
            ),
            appName = getString(R.string.app_name),
            historyFile = java.io.File(filesDir, "assistant_chat.json"),
            quickLog = quickLogRouter,
            family = familyRepository,
            accountId = { accountManager.account.value?.uid },
            recipeBackend = com.bytelog.app.research.RepositoryRecipeBackend(recipeRepository),
        )
    }

    val entryPhotos by lazy {
        com.bytelog.app.data.remote.EntryPhotos(java.io.File(filesDir, "entry_photos_local"))
    }

    val caffeineRepository by lazy {
        com.bytelog.app.data.caffeine.CaffeineRepository(this, remotes.caffeine)
    }

    val progressPhotoRepository by lazy {
        com.bytelog.app.data.photos.ProgressPhotoRepository(this)
    }

    val fastingRepository by lazy {
        com.bytelog.app.data.fasting.FastingRepository(
            context = this,
            api = remotes.fasting,
            appScope = applicationScope
        )
    }

    val healthConnectExtendedSync: com.bytelog.app.health.HealthConnectExtendedSync by lazy {
        com.bytelog.app.health.HealthConnectExtendedSync(this, weightRepository)
    }

    val healthConnectBackfill by lazy {
        com.bytelog.app.health.HealthConnectBackfill(healthConnectExtendedSync)
    }

    /** Imports the food and water other apps (and earlier installs) wrote to Health Connect into the diary and My Foods. */
    val healthConnectFoodImport by lazy {
        val store = com.bytelog.app.health.HealthConnectStore(this)
        com.bytelog.app.health.HealthConnectFoodImport(
            store, database.foodDao(), database.foodEntryDao(), packageName,
            imported = com.bytelog.app.health.PrefsImportedRecords(this),
            appName = { pkg ->
                com.bytelog.app.health.HealthConnectFoodImport.KNOWN_APPS[pkg] ?: runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
            },
            deleteEntries = { foodRepository.deleteEntries(it) },
            waterSource = store,
            waterLogDao = database.waterLogDao(),
            deleteWaterLogs = { list -> list.forEach { waterRepository.deleteWaterLog(it) } },
        )
    }

    val reportConfigStore by lazy {
        com.bytelog.app.data.reports.ReportConfigStore(this)
    }

    val reportsRepository by lazy {
        com.bytelog.app.data.reports.ReportsRepository(
            foodEntryDao = database.foodEntryDao(),
            waterLogDao = database.waterLogDao(),
            weightDao = database.weightDao(),
            settingsRepository = settingsRepository,
            healthExtendedSync = healthConnectExtendedSync,
            localFasting = remotes.fasting
        )
    }

    private var startedActivities = 0
    @Volatile private var cloudStarted = false

    /** Starts the account and cloud sync (once). */
    fun startCloud() {
        if (cloudStarted) return
        cloudStarted = true
        runCatching { accountManager.start() }
        runCatching { syncBackend.start() }
        if (startedActivities > 0 && syncBackend.isAvailable) runCatching { syncBackend.onForeground() }
    }

    override fun onCreate() {
        super.onCreate()
        // First, so a crash anywhere after this is kept and shown on the next launch
        com.bytelog.app.util.CrashLog.install(this)

        // Follow the Cor925 sign-in and mirror Room to Firestore while signed in (Google Play build; does nothing
        // in the open-source build). Live listeners run only while an activity is visible. After a crash, this
        // waits until the crash report has been seen, so a crash in syncing can't stop the app from opening.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) { if (startedActivities++ == 0 && cloudStarted) syncBackend.onForeground() }
            override fun onActivityStopped(activity: android.app.Activity) { if (--startedActivities == 0 && cloudStarted) syncBackend.onBackground() }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityResumed(activity: android.app.Activity) = Unit
            override fun onActivityPaused(activity: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: android.app.Activity) = Unit
        })
        if (com.bytelog.app.util.CrashLog.pending(this) == null) startCloud()

        // Server sign-ins older versions kept are no longer needed
        applicationScope.launch(Dispatchers.IO) { runCatching { settingsRepository.forgetServerSignIn() } }

        // Photos sent to the AI are sized and compressed to the chosen quality
        applicationScope.launch {
            settingsRepository.photoUploadQuality.collect { com.bytelog.app.util.ImageUtils.uploadQuality = it }
        }


        // 2a. Health Connect: what Salt wrote (so it isn't read back as another app's), and rewriting days as they change
        com.bytelog.app.health.HealthConnectEcho.init(this)
        com.bytelog.app.health.HealthConnectWorker.extendedSyncProvider = {
            (it.applicationContext as ByteLogApplication).healthConnectExtendedSync
        }
        database.invalidationTracker.addObserver(object : androidx.room.InvalidationTracker.Observer(arrayOf("food_entries", "water_log_entries")) {
            override fun onInvalidated(tables: Set<String>) = requestHealthSync()
        })

        // 2b. Keep the home screen widgets current as the diary, water and goals change
        com.bytelog.app.widget.WidgetSync.start(this, applicationScope)

        // 3. Initialize daily reminder notification channel and active schedule
        com.bytelog.app.notifications.DailyReminderScheduler.createNotificationChannel(this)
        applicationScope.launch {
            try {
                if (settingsRepository.notificationsEnabled.first()) {
                    val hour = settingsRepository.reminderHour.first()
                    val minute = settingsRepository.reminderMinute.first()
                    com.bytelog.app.notifications.DailyReminderScheduler.scheduleDailyReminder(this@ByteLogApplication, hour, minute)
                }
            } catch (_: Exception) { }
        }
    }
}
