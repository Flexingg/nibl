package com.bytelog.app

import android.app.Application
import com.bytelog.app.data.local.db.ByteLogDatabase
import com.bytelog.app.data.remote.SparkyApiClient
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ByteLogApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database by lazy {
        ByteLogDatabase.getDatabase(
            this, applicationScope, purgeDemoFoods = com.bytelog.app.cloud.CloudFlavor.HAS_SERVER, syncTriggers = com.bytelog.app.cloud.CloudFlavor.SYNC_TRIGGERS
        )
    }
    val sparkyApiClient by lazy { SparkyApiClient() }
    val settingsRepository by lazy { SettingsRepository(this) }

    /** Each area's server: the user's Sparky server (sparky build), or none (Google Play build). See Remotes. */
    val remotes: com.bytelog.app.data.remote.Remotes by lazy { com.bytelog.app.cloud.CloudFlavor.remotes(this, sparkyApiClient, { database }) {
            com.bytelog.app.research.ResearchFactory.provider(settingsRepository.researchConfig.first())
        }
    }

    /** The Sparky client, when this build talks to a Sparky server; null in the Google Play build. */
    val sparkyOrNull: SparkyApiClient? get() = if (remotes.hasServer) sparkyApiClient else null

    /** The Cor925 account (Google Play build); a no-op in the self-hosted Sparky build. */
    val accountManager: com.bytelog.app.cloud.AccountManager by lazy { com.bytelog.app.cloud.CloudFlavor.accountManager(this) }

    /** Mirrors Room to Firestore under the Cor925 account (Google Play build); a no-op in the Sparky build. */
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
            this, BuildConfig.VERSION_NAME, debugBuild = BuildConfig.DEBUG
        )
    }

    val foodRepository by lazy {
        FoodRepository(
            foodDao = database.foodDao(),
            foodEntryDao = database.foodEntryDao(),
            mealTypeDao = database.mealTypeDao(),
            remote = remotes.diary,
            search = remotes.search,
            settingsRemote = remotes.settings,
            settingsRepository = settingsRepository,
            appScope = applicationScope,
            prepBatchDao = database.prepBatchDao()
        ).also { repo ->
            // A drink with caffeine reached Sparky: bring the caffeine card up to date
            repo.afterCaffeineLogged = { date -> runCatching { caffeineRepository.refresh(date) } }
        }
    }

    val planRepository by lazy { com.bytelog.app.data.repository.PlanRepository(database.plannedEntryDao(), foodRepository) }
    val priceRepository by lazy { com.bytelog.app.data.repository.PriceRepository(database.foodPriceDao(), sparkyOrNull) }

    val healthConnectSync by lazy {
        com.bytelog.app.health.HealthConnectSync(
            this, com.bytelog.app.health.HealthConnectStore(this), database.foodEntryDao(), database.waterLogDao(),
            leaveToSparkyApp = { leaveHealthToSparkyApp() }
        )
    }

    /** The SparkyFitness app is installed and the setting to leave Health Connect writing and uploading to it is on. */
    suspend fun leaveHealthToSparkyApp(): Boolean =
        settingsRepository.hcLeaveToSparkyApp.first() && com.bytelog.app.health.SparkyFitnessApp.installed(this)

    /** True while Nibl is on screen: Health Connect is only read and written then. */
    @Volatile var inForeground = false
    private var healthJob: kotlinx.coroutines.Job? = null
    @Volatile private var lastHealthRead = 0L

    /**
     * Writes recent days to Health Connect a few seconds after the diary settles (when it's turned on, permitted
     * and Nibl is open).
     */
    fun requestHealthSync(delayMs: Long = 3_000) {
        healthJob?.cancel()
        healthJob = applicationScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(delayMs)
            if (!inForeground) return@launch
            // Today's steps, sleep and heart rate for the home screen: read (not uploaded) at most every 15 minutes
            val now = System.currentTimeMillis()
            if (now - lastHealthRead > 15 * 60_000L) {
                lastHealthRead = now
                runCatching { if (healthConnectExtendedSync.isAvailable()) healthConnectExtendedSync.syncRecent(days = 1, uploadToSparky = false) }
            }
            if (!settingsRepository.healthConnectWrite.first()) return@launch
            if (!com.bytelog.app.health.HealthConnectStore.hasPermissions(this@ByteLogApplication)) return@launch
            healthConnectSync.syncDays()
        }
    }

    val waterRepository by lazy {
        com.bytelog.app.data.repository.WaterRepository(
            waterLogDao = database.waterLogDao(),
            remote = remotes.water,
            settingsRepository = settingsRepository,
            appScope = applicationScope
        )
    }

    val weightRepository: com.bytelog.app.data.repository.WeightRepository by lazy {
        com.bytelog.app.data.repository.WeightRepository(
            weightDao = database.weightDao(),
            remote = remotes.weight,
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
            remote = remotes.meals,
            appScope = applicationScope,
            localDiary = object : com.bytelog.app.data.repository.MealTemplateRepository.LocalMealDiary {
                override suspend fun mealEntries(date: String, mealName: String) =
                    database.foodEntryDao().getEntriesForDateOnce(date).filter {
                        it.syncStatus != com.bytelog.app.data.local.model.FoodEntry.SYNC_STATUS_PENDING_DELETE &&
                            it.mealName.trim().equals(mealName.trim(), ignoreCase = true)
                    }

                override suspend fun logFoods(
                    foods: List<com.bytelog.app.data.local.model.TemplateIngredient>, scale: Float, date: String, mealTypeId: String?, mealName: String
                ) = foodRepository.commitMultiAdd(foods.map { f ->
                    com.bytelog.app.data.local.model.FoodEntry(
                        id = java.util.UUID.randomUUID().toString(), foodId = f.foodId, foodName = f.foodName,
                        mealTypeId = mealTypeId ?: mealName.lowercase(), mealName = mealName,
                        quantity = f.quantity * scale, unit = f.unit,
                        calories = f.calories * scale, protein = f.protein * scale, carbs = f.carbs * scale, fat = f.fat * scale,
                        entryDate = date.substringBefore("T")
                    )
                })
            }
        )
    }

    val recipeRepository by lazy {
        com.bytelog.app.data.repository.RecipeRepository(
            recipeDetailsDao = database.recipeDetailsDao(),
            ingredientAliasDao = database.ingredientAliasDao(),
            foodDao = database.foodDao(),
            foodRepository = foodRepository,
            mealTemplateRepository = mealTemplateRepository,
            remote = remotes.diary,
            search = remotes.search
        )
    }

    val mealPrepRepository by lazy {
        com.bytelog.app.data.repository.MealPrepRepository(
            prepBatchDao = database.prepBatchDao(),
            foodRepository = foodRepository,
            remote = remotes.diary,
            appScope = applicationScope
        )
    }

    val familyRepository by lazy {
        com.bytelog.app.data.family.FamilyRepository(
            com.bytelog.app.cloud.CloudFlavor.familyBackend(accountManager, sparkyApiClient, foodRepository), foodRepository
        )
    }

    val chatRepository by lazy {
        com.bytelog.app.data.repository.SparkyChatRepository(
            sparkyApiClient = sparkyApiClient,
            foodRepository = foodRepository,
            weightRepository = weightRepository,
            appScope = applicationScope,
            settingsRepository = settingsRepository,
            planRepository = planRepository,
            recipeRepository = recipeRepository,
            toolBackend = if (remotes.hasServer) null else com.bytelog.app.research.LocalToolBackend(
                foodRepository, database.foodDao(), database.foodEntryDao(), remotes.search, waterRepository,
                weightRepository, database.weightDao(), settingsRepository
            ),
            localOnly = !remotes.hasServer,
            appName = getString(R.string.app_name),
            historyFile = java.io.File(filesDir, "assistant_chat.json")
        )
    }

    val sparkyExternalProviders by lazy {
        com.bytelog.app.data.remote.SparkyExternalProviders(sparkyApiClient)
    }

    val mealieApiClient by lazy {
        com.bytelog.app.data.mealie.MealieApiClient()
    }

    val mealieRepository by lazy {
        com.bytelog.app.data.mealie.MealieRepository(
            context = this,
            mealieApi = mealieApiClient,
            sparkyApi = sparkyApiClient,
            externalProviders = sparkyExternalProviders,
            recipeRepository = recipeRepository,
            mealTemplateRepository = mealTemplateRepository,
            planRepository = planRepository,
            foodRepository = foodRepository
        )
    }

    val entryPhotos by lazy {
        com.bytelog.app.data.remote.SparkyEntryPhotos(
            sparkyApiClient, localDir = if (remotes.hasServer) null else java.io.File(filesDir, "entry_photos_local")
        )
    }

    val caffeineRepository by lazy {
        com.bytelog.app.data.caffeine.CaffeineRepository(this, remotes.caffeine)
    }

    val progressPhotoApi by lazy {
        com.bytelog.app.data.photos.ProgressPhotoApi(sparkyApiClient)
    }

    val progressPhotoRepository by lazy {
        com.bytelog.app.data.photos.ProgressPhotoRepository(this, progressPhotoApi.takeIf { remotes.hasServer })
    }

    val fastingRepository by lazy {
        com.bytelog.app.data.fasting.FastingRepository(
            context = this,
            api = remotes.fasting,
            appScope = applicationScope
        )
    }

    val healthConnectExtendedSync: com.bytelog.app.health.HealthConnectExtendedSync by lazy {
        com.bytelog.app.health.HealthConnectExtendedSync(this, sparkyOrNull, weightRepository, leaveToSparkyApp = { leaveHealthToSparkyApp() })
    }

    val healthConnectBackfill by lazy {
        com.bytelog.app.health.HealthConnectBackfill(healthConnectExtendedSync)
    }

    val reportConfigStore by lazy {
        com.bytelog.app.data.reports.ReportConfigStore(this)
    }

    val reportsRepository by lazy {
        com.bytelog.app.data.reports.ReportsRepository(
            reportsApi = if (remotes.hasServer) com.bytelog.app.data.reports.ReportsApi(sparkyApiClient) else null,
            foodEntryDao = database.foodEntryDao(),
            waterLogDao = database.waterLogDao(),
            weightDao = database.weightDao(),
            settingsRepository = settingsRepository,
            healthExtendedSync = healthConnectExtendedSync,
            localFasting = remotes.fasting.takeIf { !remotes.hasServer }
        )
    }

    override fun onCreate() {
        super.onCreate()

        // Follow the Cor925 sign-in and mirror Room to Firestore while signed in (Google Play build; does nothing
        // in the Sparky build). Live listeners run only while an activity is visible.
        accountManager.start()
        syncBackend.start()
        if (syncBackend.isAvailable) registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(activity: android.app.Activity) { if (started++ == 0) syncBackend.onForeground() }
            override fun onActivityStopped(activity: android.app.Activity) { if (--started == 0) syncBackend.onBackground() }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityResumed(activity: android.app.Activity) = Unit
            override fun onActivityPaused(activity: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: android.app.Activity) = Unit
        })

        // Sparky credentials saved in plain text by older versions are encrypted now
        applicationScope.launch(Dispatchers.IO) { runCatching { settingsRepository.migrateSecrets() } }

        // Photos sent to the AI are sized and compressed to the chosen quality
        applicationScope.launch {
            settingsRepository.photoUploadQuality.collect { com.bytelog.app.util.ImageUtils.uploadQuality = it }
        }

        // 1. Purge any leftover demo starter foods (only old Sparky installs ever had them; in the Google Play build
        //    the same names can be the user's own foods)
        if (remotes.hasServer) applicationScope.launch(Dispatchers.IO) {
            database.foodDao().deleteDemoFoods()
        }

        // 2. Dynamically keep API client configuration in sync with Settings in real-time
        if (remotes.hasServer) applicationScope.launch {
            combine(
                settingsRepository.serverUrl,
                settingsRepository.authToken,
                settingsRepository.apiKey
            ) { url, token, key ->
                sparkyApiClient.updateConfig(url, token, key)
            }.collect()
        }

        // 2a. Health Connect: what Nibl wrote (to spot it coming back through Sparky), and rewriting days as they change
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
