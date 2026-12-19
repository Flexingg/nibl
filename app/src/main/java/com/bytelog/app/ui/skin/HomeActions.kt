package com.bytelog.app.ui.skin

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Timer
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Everywhere a home screen can go, whichever skin draws it. MainActivity fills this in once with the same
 * navigation the Classic diary uses, so every skin reaches every feature the same way.
 */
data class HomeActions(
    val search: (mealTypeId: String, mealName: String, date: String, query: String) -> Unit,
    val barcode: (mealTypeId: String, mealName: String, date: String) -> Unit,
    val photo: (mealTypeId: String, mealName: String, date: String) -> Unit,
    val chat: () -> Unit,
    val settings: () -> Unit,
    val recentMeals: () -> Unit,
    val planner: () -> Unit,
    val shopping: () -> Unit,
    val kitchen: () -> Unit,
    val importRecipe: () -> Unit,
    val openRecipe: (templateId: String) -> Unit,
    val receipt: () -> Unit,
    val bestValue: () -> Unit,
    val fasting: () -> Unit,
    val caffeine: () -> Unit,
    val reports: () -> Unit,
    val progressPhotos: () -> Unit,
    val healthConnect: () -> Unit,
    val editFood: (foodId: String) -> Unit,
    /** Null in the open-source build, which has no Cor925 account and so no family. */
    val family: (() -> Unit)?,
    /** Opens one family member's day; with add = true it opens straight onto "add food for them". */
    val familyMember: ((userId: String, add: Boolean) -> Unit)? = null,
    val weightReports: () -> Unit = reports
)

/** Groups the skins arrange features under. */
enum class FeatureGroup(val label: String) { LOG("Log"), PLAN("Plan & shop"), KITCHEN("Kitchen"), BODY("Body & insights"), APP("App") }

/** One destination in the app, for the skins' launchers (Expressive's tabs, Liquid's drawer). */
data class Feature(val key: String, val label: String, val blurb: String, val icon: ImageVector, val group: FeatureGroup, val open: () -> Unit)

/**
 * Every feature reachable from home, in one list. [mealFor] picks the meal the logging features add to and [date]
 * the day shown; [logWeight] opens the skin's own weight entry.
 */
fun HomeActions.features(date: String, mealFor: () -> Pair<String, String>, logWeight: () -> Unit): List<Feature> {
    fun meal(block: (String, String) -> Unit): () -> Unit = { val (id, name) = mealFor(); block(id, name) }
    return listOfNotNull(
        Feature("scan", "Scan", "Barcode, burst mode", Icons.Default.QrCodeScanner, FeatureGroup.LOG, meal { id, n -> barcode(id, n, date) }),
        Feature("photo", "Photo", "Log a meal from a picture", Icons.Default.PhotoCamera, FeatureGroup.LOG, meal { id, n -> photo(id, n, date) }),
        Feature("recent", "Recent meals", "Copy a meal you've had", Icons.Default.History, FeatureGroup.LOG, recentMeals),
        Feature("assistant", "Assistant", "Ask, plan and log by chat", Icons.Default.AutoAwesome, FeatureGroup.LOG, chat),
        Feature("planner", "Planner", "The days ahead", Icons.Default.CalendarMonth, FeatureGroup.PLAN, planner),
        Feature("shopping", "Shopping", "List priced from receipts", Icons.Default.ShoppingCart, FeatureGroup.PLAN, shopping),
        Feature("receipt", "Receipt", "Scan prices in", Icons.AutoMirrored.Filled.ReceiptLong, FeatureGroup.PLAN, receipt),
        Feature("value", "Best value", "Protein per dollar", Icons.Default.LocalOffer, FeatureGroup.PLAN, bestValue),
        Feature("kitchen", "Kitchen", "Recipes & family table", Icons.Default.Kitchen, FeatureGroup.KITCHEN, kitchen),
        Feature("import", "Import recipe", "From a link or text", Icons.Default.Link, FeatureGroup.KITCHEN, importRecipe),
        Feature("fasting", "Fasting", "Timer and history", Icons.Default.Timer, FeatureGroup.BODY, fasting),
        Feature("caffeine", "Caffeine", "Decay curve", Icons.Default.Coffee, FeatureGroup.BODY, caffeine),
        Feature("weight", "Weight", "Log today's weigh-in", Icons.Default.MonitorWeight, FeatureGroup.BODY, logWeight),
        Feature("reports", "Reports", "Trends & charts", Icons.Default.BarChart, FeatureGroup.BODY, reports),
        Feature("photos", "Progress photos", "Compare & time-lapse", Icons.Default.CameraAlt, FeatureGroup.BODY, progressPhotos),
        Feature("health", "Health Connect", "Steps, sleep, sync", Icons.Default.Favorite, FeatureGroup.BODY, healthConnect),
        family?.let { Feature("family", "Family", "Shared diaries", Icons.Default.Groups, FeatureGroup.APP, it) },
        Feature("settings", "Settings", "Goals, skins, account", Icons.Default.Settings, FeatureGroup.APP, settings)
    )
}
