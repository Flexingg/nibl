package com.bytelog.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "bytelog_settings")

class SettingsRepository(
    private val context: Context,
    private val cipher: com.bytelog.app.research.SecretCipher = com.bytelog.app.research.KeystoreSecretCipher()
) {

    companion object {
        /** The server sign-in older versions kept; removed by [forgetServerSignIn]. */
        private val OLD_SERVER_KEYS = listOf(
            "server_url", "auth_token", "api_key", "user_email", "sparky_tool_categories", "hc_leave_to_sparky_app",
            "sync_unanswered_creates",
        )

        val KEY_TARGET_CALORIES = floatPreferencesKey("target_calories")
        val KEY_TARGET_PROTEIN = floatPreferencesKey("target_protein")
        val KEY_TARGET_CARBS = floatPreferencesKey("target_carbs")
        val KEY_TARGET_FAT = floatPreferencesKey("target_fat")
        val KEY_TARGET_WATER_OZ = floatPreferencesKey("target_water_oz")
        val KEY_DEFAULT_CONTAINER_OZ = floatPreferencesKey("default_container_oz")
        val KEY_DEFAULT_CONTAINER_NAME = stringPreferencesKey("default_container_name")
        val KEY_WEIGHT_UNIT = stringPreferencesKey("weight_unit")

        val KEY_NOTIFICATIONS_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("notifications_enabled")
        val KEY_REMINDER_HOUR = androidx.datastore.preferences.core.intPreferencesKey("reminder_hour")
        val KEY_REMINDER_MINUTE = androidx.datastore.preferences.core.intPreferencesKey("reminder_minute")
        val KEY_REMINDER_SMART_NUDGE = androidx.datastore.preferences.core.booleanPreferencesKey("reminder_smart_nudge")
        val KEY_WEEKLY_REVIEW_DISMISSED = androidx.datastore.preferences.core.stringPreferencesKey("weekly_review_dismissed")

        val KEY_AUTO_ADJUST_CALORIES = androidx.datastore.preferences.core.booleanPreferencesKey("auto_adjust_calories")
        val KEY_CALORIE_GOAL_MODE = stringPreferencesKey("calorie_goal_mode")
        val KEY_CALORIE_GOAL_OFFSET = floatPreferencesKey("calorie_goal_offset")
        val KEY_LAST_ADAPTIVE_TDEE = floatPreferencesKey("last_adaptive_tdee")

        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DEVICE_COLORS = androidx.datastore.preferences.core.booleanPreferencesKey("device_colors")
        val KEY_REDUCE_TRANSPARENCY = androidx.datastore.preferences.core.booleanPreferencesKey("reduce_transparency")
        val KEY_UI_SIZE = stringPreferencesKey("ui_size")
        val KEY_APP_SKIN = stringPreferencesKey("app_skin")
        /** A colour the user picked for the theme (ARGB); absent when the accent comes from the device or the skin. */
        val KEY_THEME_SEED = androidx.datastore.preferences.core.intPreferencesKey("theme_seed_color")
        val KEY_PHOTO_UPLOAD_QUALITY = stringPreferencesKey("photo_upload_quality")
        val KEY_HOME_LAYOUT = stringPreferencesKey("home_layout")
        val KEY_HOME_TILES = stringPreferencesKey("home_tiles")
        /** How the diary lists the day's food: "meals" (by meal, the default) or "timeline" (in the order eaten). */
        val KEY_DIARY_VIEW = stringPreferencesKey("diary_view")
        /** The key launcher commands need to ask the assistant in the background (salt://ask?…&key=…). */
        val KEY_QUICK_COMMAND_KEY = stringPreferencesKey("quick_command_key")
        val KEY_FAB_MENU = stringPreferencesKey("fab_menu_layout")
        val KEY_GITHUB_TOKEN = stringPreferencesKey("update_github_token")
        val KEY_UPDATE_AUTO_INSTALL = androidx.datastore.preferences.core.booleanPreferencesKey("update_auto_install")
        val KEY_UPDATE_AUTO = androidx.datastore.preferences.core.booleanPreferencesKey("update_auto_check")
        val KEY_UPDATE_LAST_CHECK = androidx.datastore.preferences.core.longPreferencesKey("update_last_check")
        val KEY_UPDATE_DISMISSED = stringPreferencesKey("update_dismissed_version")
        val KEY_PLANNER = stringPreferencesKey("planner_config")
        val KEY_HEALTH_CONNECT_WRITE = androidx.datastore.preferences.core.booleanPreferencesKey("health_connect_write")
        val KEY_HEALTH_CONNECT_READ_FOOD = androidx.datastore.preferences.core.booleanPreferencesKey("health_connect_read_food")
        val KEY_RESEARCH_PROVIDER = stringPreferencesKey("research_provider")
        val KEY_RESEARCH_TAVILY = stringPreferencesKey("research_tavily_key")
        val KEY_RESEARCH_ASK_WRITES = androidx.datastore.preferences.core.booleanPreferencesKey("research_ask_before_writing")
        val KEY_RESEARCH_PHOTOS = androidx.datastore.preferences.core.booleanPreferencesKey("research_photos_with_own_model")
        fun researchKeyPref(p: com.bytelog.app.research.ProviderId) = stringPreferencesKey("research_key_${p.name.lowercase()}")
        fun researchModelPref(p: com.bytelog.app.research.ProviderId) = stringPreferencesKey("research_model_${p.name.lowercase()}")
    }

    // ----- Settings that follow the Cor925 account (Google Play build) -------------------------------------------

    /**
     * Goals, units and planning choices that belong to the person, not the phone: mirrored to the account's settings
     * document ("goals"). Device choices (theme, sizes, tiles), sign-ins and API keys never leave the phone.
     */
    private val syncedKeys: List<Preferences.Key<*>> = listOf(
        KEY_TARGET_CALORIES, KEY_TARGET_PROTEIN, KEY_TARGET_CARBS, KEY_TARGET_FAT, KEY_TARGET_WATER_OZ,
        KEY_DEFAULT_CONTAINER_OZ, KEY_DEFAULT_CONTAINER_NAME, KEY_WEIGHT_UNIT, KEY_AUTO_ADJUST_CALORIES,
        KEY_CALORIE_GOAL_MODE, KEY_CALORIE_GOAL_OFFSET, KEY_PLANNER,
    )

    /** The synced settings by their preference names (values: Float, Boolean or String). Unset ones are absent. */
    val syncedSettings: Flow<Map<String, Any>> = context.dataStore.data.map { prefs ->
        syncedKeys.mapNotNull { k -> prefs[k]?.let { k.name to (it as Any) } }.toMap()
    }

    /** Applies synced settings from the account: known keys only, each converted to its preference's type. */
    suspend fun applySyncedSettings(values: Map<String, Any?>) {
        context.dataStore.edit { prefs ->
            for (k in syncedKeys) {
                val v = values[k.name] ?: continue
                @Suppress("UNCHECKED_CAST")
                when (k.name) {
                    KEY_AUTO_ADJUST_CALORIES.name -> (v as? Boolean)?.let { prefs[KEY_AUTO_ADJUST_CALORIES] = it }
                    KEY_DEFAULT_CONTAINER_NAME.name, KEY_WEIGHT_UNIT.name, KEY_CALORIE_GOAL_MODE.name, KEY_PLANNER.name ->
                        (v as? String)?.let { prefs[k as Preferences.Key<String>] = it }
                    else -> (v as? Number)?.toFloat()?.takeIf { it.isFinite() }?.let { prefs[k as Preferences.Key<Float>] = it }
                }
            }
        }
    }

    /** Removes the server sign-in and settings older versions kept. Safe to call any time. */
    suspend fun forgetServerSignIn() {
        context.dataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name in OLD_SERVER_KEYS }.forEach { prefs.remove(it) }
        }
    }

    val targetCalories: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_TARGET_CALORIES] ?: 2200f
    }

    val targetProtein: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_TARGET_PROTEIN] ?: 160f
    }

    val targetCarbs: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_TARGET_CARBS] ?: 220f
    }

    val targetFat: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_TARGET_FAT] ?: 70f
    }

    val targetWaterOz: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_TARGET_WATER_OZ] ?: 64f
    }

    val defaultContainerOz: Flow<Float> = context.dataStore.data.map { prefs ->
        val stored = prefs[KEY_DEFAULT_CONTAINER_OZ]
        if (stored == null || stored == 8f) 20f else stored
    }

    val defaultContainerName: Flow<String> = context.dataStore.data.map { prefs ->
        val stored = prefs[KEY_DEFAULT_CONTAINER_NAME]
        if (stored == null || stored == "Glass") "Bottle" else stored
    }

    val notificationsEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_NOTIFICATIONS_ENABLED] ?: false
    }

    val reminderHour: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_REMINDER_HOUR] ?: 20
    }

    val reminderMinute: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_REMINDER_MINUTE] ?: 0
    }

    val reminderSmartNudge: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_REMINDER_SMART_NUDGE] ?: true
    }

    /** The last day of the week whose review was closed, so it doesn't come back for that week. */
    val weeklyReviewDismissed: Flow<String> = context.dataStore.data.map { prefs -> prefs[KEY_WEEKLY_REVIEW_DISMISSED] ?: "" }

    suspend fun dismissWeeklyReview(weekEnd: String) {
        context.dataStore.edit { it[KEY_WEEKLY_REVIEW_DISMISSED] = weekEnd }
    }

    val weightUnit: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_WEIGHT_UNIT] ?: "lbs"
    }

    val autoAdjustCalories: Flow<Boolean> = context.dataStore.data.map { prefs ->
        // Off unless chosen: the goal set by hand is the one shown, not the app's own estimate
        prefs[KEY_AUTO_ADJUST_CALORIES] ?: false
    }

    val calorieGoalMode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_CALORIE_GOAL_MODE] ?: "cut"
    }

    val calorieGoalOffset: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_CALORIE_GOAL_OFFSET] ?: -500f
    }

    val lastAdaptiveTdee: Flow<Float?> = context.dataStore.data.map { prefs ->
        prefs[KEY_LAST_ADAPTIVE_TDEE]
    }

    /** The key a launcher command needs to ask the assistant in the background; null until one is made in Settings. */
    val quickCommandKey: Flow<String?> = context.dataStore.data.map { it[KEY_QUICK_COMMAND_KEY]?.ifBlank { null } }

    /** Makes a new key (the old one stops working) and returns it. */
    suspend fun newQuickCommandKey(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
        val rnd = java.security.SecureRandom()
        val key = (1..20).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        context.dataStore.edit { it[KEY_QUICK_COMMAND_KEY] = key }
        return key
    }

    suspend fun clearQuickCommandKey() {
        context.dataStore.edit { it.remove(KEY_QUICK_COMMAND_KEY) }
    }

    /**
     * Web research assistant settings. API keys are stored encrypted (Android Keystore) and only on this phone.
     */
    val researchConfig: Flow<com.bytelog.app.research.ResearchConfig> = context.dataStore.data.map { prefs ->
        val providers = com.bytelog.app.research.ProviderId.entries
        com.bytelog.app.research.ResearchConfig(
            provider = com.bytelog.app.research.ProviderId.fromName(prefs[KEY_RESEARCH_PROVIDER]),
            apiKeys = providers.mapNotNull { p -> prefs[researchKeyPref(p)]?.let(cipher::decrypt)?.let { p to it } }.toMap(),
            models = providers.mapNotNull { p -> prefs[researchModelPref(p)]?.takeIf { it.isNotBlank() }?.let { p to it } }.toMap(),
            tavilyKey = prefs[KEY_RESEARCH_TAVILY]?.let(cipher::decrypt),
            askBeforeWriting = prefs[KEY_RESEARCH_ASK_WRITES] ?: true,
            photosWithOwnModel = prefs[KEY_RESEARCH_PHOTOS] ?: true
        )
    }

    /** Light, dark or follow the system (default). */
    val themeMode: Flow<com.bytelog.app.ui.theme.ThemeMode> = context.dataStore.data.map { prefs ->
        prefs[KEY_THEME_MODE]?.let { runCatching { com.bytelog.app.ui.theme.ThemeMode.valueOf(it) }.getOrNull() }
            ?: com.bytelog.app.ui.theme.ThemeMode.SYSTEM
    }

    /** Use the device's wallpaper colours (Material You) where available. On by default. */
    val useDeviceColors: Flow<Boolean> = context.dataStore.data.map { it[KEY_DEVICE_COLORS] ?: true }

    suspend fun saveThemeMode(mode: com.bytelog.app.ui.theme.ThemeMode) {
        context.dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    /** Solid surfaces instead of frosted glass (easier to read on busy backgrounds). */
    val reduceTransparency: Flow<Boolean> = context.dataStore.data.map { it[KEY_REDUCE_TRANSPARENCY] ?: false }

    suspend fun saveReduceTransparency(enabled: Boolean) {
        context.dataStore.edit { it[KEY_REDUCE_TRANSPARENCY] = enabled }
    }

    /** How big the app is drawn (Settings → Appearance → Size). Compact by default. */
    val uiSize: Flow<com.bytelog.app.ui.theme.UiSize> = context.dataStore.data.map { com.bytelog.app.ui.theme.UiSize.fromName(it[KEY_UI_SIZE]) }

    suspend fun saveUiSize(size: com.bytelog.app.ui.theme.UiSize) {
        context.dataStore.edit { it[KEY_UI_SIZE] = size.name }
    }

    /** Which skin draws the app (Settings → Appearance → Skin): Classic, Expressive or Liquid. Classic by default. */
    val appSkin: Flow<com.bytelog.app.ui.skin.AppSkin> = context.dataStore.data.map { com.bytelog.app.ui.skin.AppSkin.fromName(it[KEY_APP_SKIN]) }

    suspend fun saveAppSkin(skin: com.bytelog.app.ui.skin.AppSkin) {
        context.dataStore.edit { it[KEY_APP_SKIN] = skin.name }
    }

    /** Whether the diary shows the day's food as a timeline (in the order eaten) instead of by meal. Off by default. */
    val diaryTimeline: Flow<Boolean> = context.dataStore.data.map { it[KEY_DIARY_VIEW] == "timeline" }

    suspend fun saveDiaryTimeline(timeline: Boolean) {
        context.dataStore.edit { it[KEY_DIARY_VIEW] = if (timeline) "timeline" else "meals" }
    }

    /**
     * Where the accent colour comes from, for every skin (Settings → Appearance → Theme colour): a picked colour wins,
     * then the wallpaper's colours when [useDeviceColors] is on, else the skin's built-in colours.
     */
    val themeColor: Flow<com.bytelog.app.ui.theme.ThemeColor> = context.dataStore.data.map { p ->
        val seed = p[KEY_THEME_SEED]
        when {
            seed != null -> com.bytelog.app.ui.theme.ThemeColor.Custom(seed)
            p[KEY_DEVICE_COLORS] ?: true -> com.bytelog.app.ui.theme.ThemeColor.Device
            else -> com.bytelog.app.ui.theme.ThemeColor.Default
        }
    }

    suspend fun saveThemeColor(color: com.bytelog.app.ui.theme.ThemeColor) {
        context.dataStore.edit {
            when (color) {
                com.bytelog.app.ui.theme.ThemeColor.Device -> { it[KEY_DEVICE_COLORS] = true; it.remove(KEY_THEME_SEED) }
                com.bytelog.app.ui.theme.ThemeColor.Default -> { it[KEY_DEVICE_COLORS] = false; it.remove(KEY_THEME_SEED) }
                is com.bytelog.app.ui.theme.ThemeColor.Custom -> it[KEY_THEME_SEED] = color.argb
            }
        }
    }

    /** How much detail photos keep when sent to an AI (Settings → AI photo quality). */
    val photoUploadQuality: Flow<com.bytelog.app.util.PhotoUploadQuality> =
        context.dataStore.data.map { com.bytelog.app.util.PhotoUploadQuality.fromName(it[KEY_PHOTO_UPLOAD_QUALITY]) }

    suspend fun savePhotoUploadQuality(q: com.bytelog.app.util.PhotoUploadQuality) {
        context.dataStore.edit { it[KEY_PHOTO_UPLOAD_QUALITY] = q.name }
    }

    /** Write the diary's food and water to Health Connect. */
    val healthConnectWrite: Flow<Boolean> = context.dataStore.data.map { it[KEY_HEALTH_CONNECT_WRITE] ?: false }

    /** Add the meals other apps log in Health Connect to the diary (on unless turned off; needs the read permission). */
    val healthConnectReadFood: Flow<Boolean> = context.dataStore.data.map { it[KEY_HEALTH_CONNECT_READ_FOOD] ?: true }

    suspend fun saveHealthConnectReadFood(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HEALTH_CONNECT_READ_FOOD] = enabled }
    }

    suspend fun saveHealthConnectWrite(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HEALTH_CONNECT_WRITE] = enabled }
    }

    /** How the meal planner shows the plan. */
    val plannerConfig: Flow<PlannerConfig> = context.dataStore.data.map { PlannerConfig.parse(it[KEY_PLANNER]) }

    suspend fun savePlannerConfig(config: PlannerConfig) {
        context.dataStore.edit { it[KEY_PLANNER] = config.encode() }
    }

    /**
     * The home dashboard's tiles ([HomeTiles] encoding). Someone who only arranged the older home sections gets
     * those, turned into tiles.
     */
    val homeTiles: Flow<HomeTiles> = context.dataStore.data.map { prefs ->
        prefs[KEY_HOME_TILES]?.let { HomeTiles.parse(it) }
            ?: prefs[KEY_HOME_LAYOUT]?.let { HomeTiles.fromLayout(HomeLayout.parse(it)) }
            ?: HomeTiles.DEFAULT
    }

    suspend fun saveHomeTiles(tiles: HomeTiles) {
        context.dataStore.edit { it[KEY_HOME_TILES] = tiles.encode() }
    }

    /** The order of the home screen's + menu, and which actions are hidden. */
    val fabMenuLayout: Flow<FabMenuLayout> = context.dataStore.data.map { FabMenuLayout.parse(it[KEY_FAB_MENU]) }

    suspend fun saveFabMenuLayout(layout: FabMenuLayout) {
        context.dataStore.edit { it[KEY_FAB_MENU] = layout.encode() }
    }

    /** Forgets the GitHub token older versions asked for (releases are public now). */
    suspend fun clearOldGithubToken() {
        context.dataStore.edit { it.remove(KEY_GITHUB_TOKEN) }
    }

    /** Download a new version by itself and install it when the user leaves the app. On by default. */
    val autoInstallUpdates: Flow<Boolean> = context.dataStore.data.map { it[KEY_UPDATE_AUTO_INSTALL] ?: true }

    suspend fun saveAutoInstallUpdates(enabled: Boolean) {
        context.dataStore.edit { it[KEY_UPDATE_AUTO_INSTALL] = enabled }
    }

    /** Look for a new version on GitHub when the app opens (at most every ten minutes). On by default. */
    val autoCheckUpdates: Flow<Boolean> = context.dataStore.data.map { it[KEY_UPDATE_AUTO] ?: true }

    suspend fun saveAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit { it[KEY_UPDATE_AUTO] = enabled }
    }

    /** When the app last looked for an update (epoch millis, 0 = never). */
    val lastUpdateCheck: Flow<Long> = context.dataStore.data.map { it[KEY_UPDATE_LAST_CHECK] ?: 0L }

    suspend fun saveLastUpdateCheck(at: Long) {
        context.dataStore.edit { it[KEY_UPDATE_LAST_CHECK] = at }
    }

    /** A version whose home-screen banner the user dismissed ("Later"); a newer one shows again. */
    val dismissedUpdate: Flow<String?> = context.dataStore.data.map { it[KEY_UPDATE_DISMISSED] }

    suspend fun saveDismissedUpdate(version: String) {
        context.dataStore.edit { it[KEY_UPDATE_DISMISSED] = version }
    }

    suspend fun saveUseDeviceColors(enabled: Boolean) {
        context.dataStore.edit { it[KEY_DEVICE_COLORS] = enabled; it.remove(KEY_THEME_SEED) }
    }

    suspend fun saveResearchProvider(provider: com.bytelog.app.research.ProviderId) {
        context.dataStore.edit { it[KEY_RESEARCH_PROVIDER] = provider.name }
    }

    /** Saves (or clears, when blank) a provider's API key. */
    suspend fun saveResearchKey(provider: com.bytelog.app.research.ProviderId, key: String) {
        context.dataStore.edit { prefs ->
            if (key.isBlank()) prefs.remove(researchKeyPref(provider)) else prefs[researchKeyPref(provider)] = cipher.encrypt(key.trim())
        }
    }

    suspend fun saveResearchModel(provider: com.bytelog.app.research.ProviderId, model: String) {
        context.dataStore.edit { prefs ->
            if (model.isBlank()) prefs.remove(researchModelPref(provider)) else prefs[researchModelPref(provider)] = model.trim()
        }
    }

    suspend fun saveTavilyKey(key: String) {
        context.dataStore.edit { prefs ->
            if (key.isBlank()) prefs.remove(KEY_RESEARCH_TAVILY) else prefs[KEY_RESEARCH_TAVILY] = cipher.encrypt(key.trim())
        }
    }

    suspend fun saveAskBeforeWriting(ask: Boolean) {
        context.dataStore.edit { it[KEY_RESEARCH_ASK_WRITES] = ask }
    }

    suspend fun savePhotosWithOwnModel(enabled: Boolean) {
        context.dataStore.edit { it[KEY_RESEARCH_PHOTOS] = enabled }
    }

    suspend fun saveAutoAdjustCalories(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_ADJUST_CALORIES] = enabled
        }
    }

    suspend fun saveCalorieGoal(mode: String, offset: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_CALORIE_GOAL_MODE] = mode
            prefs[KEY_CALORIE_GOAL_OFFSET] = offset
        }
    }

    suspend fun saveLastAdaptiveTdee(tdee: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LAST_ADAPTIVE_TDEE] = tdee
        }
    }

    suspend fun saveWeightUnit(unit: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_WEIGHT_UNIT] = unit
        }
    }

    suspend fun saveWaterTargetOz(targetOz: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_TARGET_WATER_OZ] = targetOz
        }
    }

    suspend fun saveDefaultContainer(oz: Float, name: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_CONTAINER_OZ] = oz
            prefs[KEY_DEFAULT_CONTAINER_NAME] = name
        }
    }

    suspend fun saveMacroTargets(
        calories: Float,
        protein: Float,
        carbs: Float,
        fat: Float,
        waterGoalOz: Float? = null
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_TARGET_CALORIES] = calories
            prefs[KEY_TARGET_PROTEIN] = protein
            prefs[KEY_TARGET_CARBS] = carbs
            prefs[KEY_TARGET_FAT] = fat
            if (waterGoalOz != null && waterGoalOz > 0f) {
                prefs[KEY_TARGET_WATER_OZ] = waterGoalOz
            }
        }
    }

    suspend fun saveNotificationSettings(
        enabled: Boolean,
        hour: Int,
        minute: Int,
        smartNudge: Boolean = true
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_NOTIFICATIONS_ENABLED] = enabled
            prefs[KEY_REMINDER_HOUR] = hour
            prefs[KEY_REMINDER_MINUTE] = minute
            prefs[KEY_REMINDER_SMART_NUDGE] = smartNudge
        }
    }

    private val disciplineJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val disciplineConfig: Flow<com.bytelog.app.data.discipline.DisciplineConfig> = context.dataStore.data.map { prefs ->
        val raw = prefs[stringPreferencesKey("discipline_config_json")]
        if (raw.isNullOrBlank()) com.bytelog.app.data.discipline.DisciplineConfig()
        else runCatching { disciplineJson.decodeFromString<com.bytelog.app.data.discipline.DisciplineConfig>(raw) }
            .getOrDefault(com.bytelog.app.data.discipline.DisciplineConfig())
    }

    suspend fun updateDisciplineConfig(
        transform: (com.bytelog.app.data.discipline.DisciplineConfig) -> com.bytelog.app.data.discipline.DisciplineConfig
    ) {
        val key = stringPreferencesKey("discipline_config_json")
        context.dataStore.edit { prefs ->
            val current = prefs[key]?.let {
                runCatching { disciplineJson.decodeFromString<com.bytelog.app.data.discipline.DisciplineConfig>(it) }.getOrNull()
            } ?: com.bytelog.app.data.discipline.DisciplineConfig()
            prefs[key] = disciplineJson.encodeToString(com.bytelog.app.data.discipline.DisciplineConfig.serializer(), transform(current))
        }
    }

    val wearNudgeConfig: Flow<com.bytelog.wear.shared.WearNudgeConfig> = context.dataStore.data.map { prefs ->
        val raw = prefs[stringPreferencesKey("wear_nudge_config_json")]
        if (raw.isNullOrBlank()) com.bytelog.wear.shared.WearNudgeConfig()
        else runCatching { disciplineJson.decodeFromString<com.bytelog.wear.shared.WearNudgeConfig>(raw) }
            .getOrDefault(com.bytelog.wear.shared.WearNudgeConfig())
    }

    suspend fun saveWearNudgeConfig(config: com.bytelog.wear.shared.WearNudgeConfig) {
        val key = stringPreferencesKey("wear_nudge_config_json")
        context.dataStore.edit { prefs ->
            prefs[key] = disciplineJson.encodeToString(com.bytelog.wear.shared.WearNudgeConfig.serializer(), config)
        }
    }
}
