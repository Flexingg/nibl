package com.bytelog.app.ui.screens

import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Apps
import androidx.compose.foundation.background
import com.bytelog.app.ui.theme.fluidBackdrop
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.bytelog.app.notifications.DailyReminderScheduler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.repository.FoodRepository
import com.bytelog.app.data.repository.MealTemplateRepository
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.data.repository.WaterRepository
import com.bytelog.app.data.repository.WeightRepository
import com.bytelog.app.ui.theme.ByteCream
import com.bytelog.app.ui.theme.ByteCreamMuted
import com.bytelog.app.ui.theme.ByteInkDark
import com.bytelog.app.ui.theme.ByteSurfaceDark
import com.bytelog.app.ui.theme.ByteSurfaceVariantDark
import com.bytelog.app.ui.theme.ByteTomato
import com.bytelog.app.ui.theme.ByteOnTomato
import com.bytelog.app.ui.theme.MacroCarbs
import com.bytelog.app.ui.theme.MacroFat
import com.bytelog.app.ui.theme.MacroProtein
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    foodRepository: FoodRepository,
    waterRepository: WaterRepository? = null,
    weightRepository: WeightRepository? = null,
    mealTemplateRepository: MealTemplateRepository? = null,
    onNavigateBack: () -> Unit,
    onOpenMyFoods: (() -> Unit)? = null,
    onOpenFamily: (() -> Unit)? = null,
    onOpenHealthConnectDetail: (() -> Unit)? = null,
    onOpenReports: (() -> Unit)? = null,
    onOpenProgressPhotos: (() -> Unit)? = null,
    onOpenFasting: (() -> Unit)? = null,
    onOpenCaffeine: (() -> Unit)? = null,
    appUpdater: com.bytelog.app.data.update.AppUpdater? = null,
    accountManager: com.bytelog.app.cloud.AccountManager? = null,
    syncBackend: com.bytelog.app.cloud.sync.SyncBackend? = null
) {
    val calPref by settingsRepository.targetCalories.collectAsState(initial = 2200f)
    val pPref by settingsRepository.targetProtein.collectAsState(initial = 160f)
    val cPref by settingsRepository.targetCarbs.collectAsState(initial = 220f)
    val fPref by settingsRepository.targetFat.collectAsState(initial = 70f)
    val wPref by settingsRepository.targetWaterOz.collectAsState(initial = 64f)
    val defContOzPref by settingsRepository.defaultContainerOz.collectAsState(initial = 20f)
    val defContNamePref by settingsRepository.defaultContainerName.collectAsState(initial = "Bottle")

    val notifEnabledPref by settingsRepository.notificationsEnabled.collectAsState(initial = false)
    val reminderHourPref by settingsRepository.reminderHour.collectAsState(initial = 20)
    val reminderMinutePref by settingsRepository.reminderMinute.collectAsState(initial = 0)
    val reminderSmartNudgePref by settingsRepository.reminderSmartNudge.collectAsState(initial = true)

    var targetCalories by remember { mutableStateOf(calPref.roundToInt().toString()) }
    var targetProtein by remember { mutableStateOf(pPref.roundToInt().toString()) }
    var targetCarbs by remember { mutableStateOf(cPref.roundToInt().toString()) }
    var targetFat by remember { mutableStateOf(fPref.roundToInt().toString()) }
    var targetWater by remember { mutableStateOf(wPref.roundToInt().toString()) }

    var defaultContainerOz by remember { mutableStateOf(defContOzPref.roundToInt().toString()) }
    var defaultContainerName by remember { mutableStateOf(defContNamePref) }

    var notifEnabled by remember { mutableStateOf(notifEnabledPref) }
    var reminderHour by remember { mutableStateOf(reminderHourPref) }
    var reminderMinute by remember { mutableStateOf(reminderMinutePref) }
    var reminderSmartNudge by remember { mutableStateOf(reminderSmartNudgePref) }
    var showTimePickerDialog by remember { mutableStateOf(false) }


    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var exactAlarmsAllowed by remember { mutableStateOf(com.bytelog.app.util.BackgroundReliability.canScheduleExactAlarms(context)) }
    var batteryUnrestricted by remember { mutableStateOf(com.bytelog.app.util.BackgroundReliability.isIgnoringBatteryOptimizations(context)) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val nowExact = com.bytelog.app.util.BackgroundReliability.canScheduleExactAlarms(context)
                if (!exactAlarmsAllowed && nowExact && notifEnabled) {
                    DailyReminderScheduler.scheduleDailyReminder(context, reminderHour, reminderMinute)
                }
                exactAlarmsAllowed = nowExact
                batteryUnrestricted = com.bytelog.app.util.BackgroundReliability.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            notifEnabled = true
            scope.launch {
                settingsRepository.saveNotificationSettings(true, reminderHour, reminderMinute, reminderSmartNudge)
                DailyReminderScheduler.scheduleDailyReminder(context, reminderHour, reminderMinute)
                val h = if (reminderHour == 0) 12 else if (reminderHour > 12) reminderHour - 12 else reminderHour
                val m = String.format(java.util.Locale.US, "%02d", reminderMinute)
                val ampm = if (reminderHour >= 12) "PM" else "AM"
                snackbarHostState.showSnackbar("Daily reminders enabled for $h:$m $ampm")
            }
        } else {
            notifEnabled = false
            scope.launch {
                settingsRepository.saveNotificationSettings(false, reminderHour, reminderMinute, reminderSmartNudge)
                snackbarHostState.showSnackbar("Notification permission denied. Reminders cannot be posted.")
            }
        }
    }

    LaunchedEffect(
        calPref, pPref, cPref, fPref, wPref,
        defContOzPref, defContNamePref, notifEnabledPref, reminderHourPref, reminderMinutePref, reminderSmartNudgePref
    ) {
        targetCalories = calPref.roundToInt().toString()
        targetProtein = pPref.roundToInt().toString()
        targetCarbs = cPref.roundToInt().toString()
        targetFat = fPref.roundToInt().toString()
        targetWater = wPref.roundToInt().toString()
        defaultContainerOz = defContOzPref.roundToInt().toString()
        defaultContainerName = defContNamePref
        notifEnabled = notifEnabledPref
        reminderHour = reminderHourPref
        reminderMinute = reminderMinutePref
        reminderSmartNudge = reminderSmartNudgePref
    }

    val pageScroll = rememberScrollState()
    val headerFraction = com.bytelog.app.ui.components.rememberScrollFraction(pageScroll)
    Scaffold(
        modifier = Modifier.fluidBackdrop(),
        snackbarHost = { com.bytelog.app.ui.components.SwipeableSnackbarHost(snackbarHostState) },
        containerColor = Color.Transparent,
        topBar = {
            com.bytelog.app.ui.components.ScreenHeader(
                title = "Settings",
                subtitle = "Appearance, goals, reminders and more",
                onBack = onNavigateBack,
                fraction = headerFraction
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(pageScroll)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val sectionHeader: @Composable (String) -> Unit = { title ->
                Text(
                    text = title,
                    color = ByteTomato,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp)
                )
            }

            // 1. Account & Social
            if (com.bytelog.app.BuildConfig.COR925_ACCOUNT && (accountManager != null || onOpenFamily != null)) {
                sectionHeader("ACCOUNT & SOCIAL")
                if (accountManager != null) {
                    com.bytelog.app.ui.components.Cor925AccountCard(accountManager, syncBackend)
                }
                if (onOpenFamily != null) {
                    val cs = MaterialTheme.colorScheme
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(cs.surfaceContainer)
                            .clickable(onClick = onOpenFamily)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(42.dp).clip(RoundedCornerShape(50)).background(cs.tertiaryContainer),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Default.Groups, contentDescription = null, tint = cs.onTertiaryContainer) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Friends & Family", color = cs.onSurface, style = MaterialTheme.typography.titleMedium)
                            Text("Cor925 friends, family sharing, split meals & foods", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant)
                    }
                }
            }

            // 2. Balaam's Donkey (AI)
            sectionHeader("BALAAM'S DONKEY")
            com.bytelog.app.ui.components.SettingsGroup {
                com.bytelog.app.ui.components.ResearchAssistantCard(settings = settingsRepository)
                (context.applicationContext as? com.bytelog.app.ByteLogApplication)?.let { app ->
                    com.bytelog.app.ui.components.OnDeviceModelCard(models = app.onDeviceModels)
                }
                com.bytelog.app.ui.components.PhotoQualityCard(settings = settingsRepository)
                com.bytelog.app.ui.components.McpSetupCard(
                    accountManager = accountManager,
                    onCopied = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                )
            }

            // 3. Health Connect & Tools
            sectionHeader("HEALTH & TOOLS")
            if (onOpenHealthConnectDetail != null) {
                val cs = MaterialTheme.colorScheme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(cs.surfaceContainer)
                        .clickable(onClick = onOpenHealthConnectDetail)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(50)).background(cs.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.MonitorHeart, contentDescription = null, tint = cs.onPrimaryContainer) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Health Connect", color = cs.onSurface, style = MaterialTheme.typography.titleMedium)
                        Text("Permissions, meals, weight, activity, sleep, backfill & background sync", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant)
                }
            }

            // Full data Export / Import for transferring between FOSS and Play builds
            run {
                var backupBusy by remember { mutableStateOf(false) }
                val exportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri != null) {
                        backupBusy = true
                        scope.launch {
                            val res = com.bytelog.app.data.backup.SaltBackupManager.exportToUri(context, uri)
                            backupBusy = false
                            snackbarHostState.showSnackbar(
                                res.fold(
                                    onSuccess = { "Exported ${it.totalRows} records across ${it.tables} tables" },
                                    onFailure = { "Export failed: ${it.message}" }
                                )
                            )
                        }
                    }
                }
                val importLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        backupBusy = true
                        scope.launch {
                            val res = com.bytelog.app.data.backup.SaltBackupManager.importFromUri(context, uri)
                            backupBusy = false
                            snackbarHostState.showSnackbar(
                                res.fold(
                                    onSuccess = { "Imported ${it.totalRows} records across ${it.tables} tables" },
                                    onFailure = { "Import failed: ${it.message}" }
                                )
                            )
                        }
                    }
                }
                val sparkyImportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        backupBusy = true
                        scope.launch {
                            val res = com.bytelog.app.data.backup.SparkyFitnessImporter.importFromUri(context, uri)
                            backupBusy = false
                            snackbarHostState.showSnackbar(
                                res.fold(
                                    onSuccess = {
                                        "Sparky import: ${it.recipesImported} recipes, ${it.foodsImported} foods" +
                                            if (it.skippedDuplicates > 0) " (${it.skippedDuplicates} skipped)" else ""
                                    },
                                    onFailure = { "Sparky import failed: ${it.message}" }
                                )
                            )
                        }
                    }
                }
                com.bytelog.app.ui.components.CollapsibleCard(
                    "Backup & transfer",
                    Icons.Default.Sync,
                    summary = "Export, import backup, or import Sparky Fitness JSON",
                    spacing = 10.dp
                ) {
                    Text(
                        "Export all Salt data into one .json backup, restore a backup, or import recipes and custom foods from a Sparky Fitness JSON export.",
                        color = ByteCreamMuted,
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { exportLauncher.launch("salt-backup-${java.time.LocalDate.now()}.json") },
                            enabled = !backupBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = ByteTomato),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (backupBusy) "Working…" else "Export all data", color = ByteOnTomato, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                            enabled = !backupBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Import backup", color = ByteCream, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                    var showSparkyServerDialog by remember { mutableStateOf(false) }
                    var sparkyUrl by remember { mutableStateOf("") }
                    var sparkyKey by remember { mutableStateOf("") }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { sparkyImportLauncher.launch(arrayOf("application/json", "*/*")) },
                            enabled = !backupBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Sparky JSON file", color = ByteCream, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        }
                        OutlinedButton(
                            onClick = { showSparkyServerDialog = true },
                            enabled = !backupBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pull Sparky API", color = ByteTomato, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        }
                    }

                    if (showSparkyServerDialog) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { if (!backupBusy) showSparkyServerDialog = false },
                            title = { Text("Pull from Sparky Fitness") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        "Enter your Sparky Fitness server URL and API key (from Sparky Settings → API Keys) to import all custom foods and recipes directly into Salt.",
                                        fontSize = 12.5.sp
                                    )
                                    OutlinedTextField(
                                        value = sparkyUrl,
                                        onValueChange = { sparkyUrl = it },
                                        label = { Text("Sparky Server URL") },
                                        placeholder = { Text("https://sparky.example.com") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = sparkyKey,
                                        onValueChange = { sparkyKey = it },
                                        label = { Text("Sparky API Key") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        backupBusy = true
                                        showSparkyServerDialog = false
                                        scope.launch {
                                            val res = com.bytelog.app.data.backup.SparkyFitnessImporter.importFromServer(
                                                context, sparkyUrl, sparkyKey
                                            )
                                            backupBusy = false
                                            snackbarHostState.showSnackbar(
                                                res.fold(
                                                    onSuccess = {
                                                        "Sparky API pull: ${it.recipesImported} recipes, ${it.foodsImported} foods" +
                                                            if (it.skippedDuplicates > 0) " (${it.skippedDuplicates} skipped)" else ""
                                                    },
                                                    onFailure = { "Sparky pull failed: ${it.message}" }
                                                )
                                            )
                                        }
                                    },
                                    enabled = !backupBusy && sparkyUrl.isNotBlank() && sparkyKey.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = ByteTomato)
                                ) { Text("Pull & Import", color = ByteOnTomato, fontWeight = FontWeight.Bold) }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(
                                    onClick = { showSparkyServerDialog = false },
                                    enabled = !backupBusy
                                ) { Text("Cancel") }
                            }
                        )
                    }
                }
            }

            // Library & Trackers (non-duplicate screens only)
            val hasLibraryItems = onOpenMyFoods != null || onOpenReports != null || onOpenProgressPhotos != null || onOpenFasting != null || onOpenCaffeine != null
            if (hasLibraryItems) {
                com.bytelog.app.ui.components.CollapsibleCard("Library & trackers", androidx.compose.material.icons.Icons.Default.Apps,
                    summary = "My foods, reports, photos, fasting & caffeine", spacing = 8.dp) {
                    if (onOpenMyFoods != null) {
                        val cs = MaterialTheme.colorScheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(cs.surfaceContainerHigh)
                                .clickable(onClick = onOpenMyFoods)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(50)).background(cs.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.Restaurant, contentDescription = null, tint = cs.onPrimaryContainer) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("My foods", color = cs.onSurface, style = MaterialTheme.typography.titleMedium)
                                Text("Edit names, servings and nutrition", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant)
                        }
                    }

                    if (onOpenReports != null) {
                        val cs = MaterialTheme.colorScheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(cs.surfaceContainerHigh)
                                .clickable(onClick = onOpenReports)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(50)).background(cs.tertiaryContainer),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.BarChart, contentDescription = null, tint = cs.onTertiaryContainer) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Detailed Reports", color = cs.onSurface, style = MaterialTheme.typography.titleMedium)
                                Text("Customizable charts, micronutrients, sleep & compare", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant)
                        }
                    }

                    if (onOpenProgressPhotos != null) {
                        val cs = MaterialTheme.colorScheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(cs.surfaceContainerHigh)
                                .clickable(onClick = onOpenProgressPhotos)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(50)).background(cs.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = cs.onPrimaryContainer) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Progress Photos", color = cs.onSurface, style = MaterialTheme.typography.titleMedium)
                                Text("Ghost overlay camera, side-by-side & time-lapse", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant)
                        }
                    }

                    if (onOpenFasting != null) {
                        val cs = MaterialTheme.colorScheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(cs.surfaceContainerHigh)
                                .clickable(onClick = onOpenFasting)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(50)).background(cs.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.Timer, contentDescription = null, tint = cs.onSecondaryContainer) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Fasting", color = cs.onSurface, style = MaterialTheme.typography.titleMedium)
                                Text("Protocols, metabolic zones, history & preferences", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant)
                        }
                    }

                    if (onOpenCaffeine != null) {
                        val cs = MaterialTheme.colorScheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(cs.surfaceContainerHigh)
                                .clickable(onClick = onOpenCaffeine)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(50)).background(cs.tertiaryContainer),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.LocalCafe, contentDescription = null, tint = cs.onTertiaryContainer) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Caffeine", color = cs.onSurface, style = MaterialTheme.typography.titleMedium)
                                Text("Decay curve, bedtime cutoff & half-life settings", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant)
                        }
                    }
                }
            }

            // 4. Goals & Reminders
            sectionHeader("GOALS & REMINDERS")
            com.bytelog.app.ui.components.CollapsibleCard("Daily goals", androidx.compose.material.icons.Icons.Default.TrackChanges,
                summary = "${calPref.roundToInt()} kcal · P ${pPref.roundToInt()} · C ${cPref.roundToInt()} · F ${fPref.roundToInt()} g", spacing = 12.dp) {

                OutlinedTextField(
                    value = targetCalories,
                    onValueChange = { targetCalories = it },
                    label = { Text("Target Calories (kcal)", color = ByteTomato) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ByteCream,
                        unfocusedTextColor = ByteCream,
                        focusedBorderColor = ByteTomato,
                        unfocusedBorderColor = ByteSurfaceVariantDark
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = targetProtein,
                        onValueChange = { targetProtein = it },
                        label = { Text("Prot (g)", color = MacroProtein) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ByteCream,
                            unfocusedTextColor = ByteCream,
                            focusedBorderColor = MacroProtein,
                            unfocusedBorderColor = ByteSurfaceVariantDark
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = targetCarbs,
                        onValueChange = { targetCarbs = it },
                        label = { Text("Carb (g)", color = MacroCarbs) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ByteCream,
                            unfocusedTextColor = ByteCream,
                            focusedBorderColor = MacroCarbs,
                            unfocusedBorderColor = ByteSurfaceVariantDark
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = targetFat,
                        onValueChange = { targetFat = it },
                        label = { Text("Fat (g)", color = MacroFat) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ByteCream,
                            unfocusedTextColor = ByteCream,
                            focusedBorderColor = MacroFat,
                            unfocusedBorderColor = ByteSurfaceVariantDark
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = targetWater,
                    onValueChange = { targetWater = it },
                    label = { Text("Target Water (oz)", color = MacroProtein) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ByteCream,
                        unfocusedTextColor = ByteCream,
                        focusedBorderColor = MacroProtein,
                        unfocusedBorderColor = ByteSurfaceVariantDark
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "DEFAULT WATER CONTAINER",
                    color = MacroProtein,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = defaultContainerOz,
                        onValueChange = { defaultContainerOz = it },
                        label = { Text("Size (oz)", color = MacroProtein) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ByteCream,
                            unfocusedTextColor = ByteCream,
                            focusedBorderColor = MacroProtein,
                            unfocusedBorderColor = ByteSurfaceVariantDark
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedTextField(
                        value = defaultContainerName,
                        onValueChange = { defaultContainerName = it },
                        label = { Text("Container Name", color = ByteCreamMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = ByteCream,
                            unfocusedTextColor = ByteCream,
                            focusedBorderColor = MacroProtein,
                            unfocusedBorderColor = ByteSurfaceVariantDark
                        ),
                        modifier = Modifier.weight(1.5f)
                    )
                }

                // Quick Container Presets (Bottle 20 oz default)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Pair("Bottle", 20f),
                        Pair("Glass", 8f),
                        Pair("Large Bottle", 32f),
                        Pair("Shaker", 24f)
                    ).forEach { (name, oz) ->
                        val isSelected = defaultContainerName.equals(name, ignoreCase = true) &&
                                defaultContainerOz == oz.roundToInt().toString()
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) MacroProtein.copy(alpha = 0.2f) else ByteSurfaceVariantDark)
                                .border(
                                    width = if (isSelected) 1.dp else 0.dp,
                                    color = if (isSelected) MacroProtein else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    defaultContainerName = name
                                    defaultContainerOz = oz.roundToInt().toString()
                                    scope.launch {
                                        settingsRepository.saveDefaultContainer(oz, name)
                                        waterRepository?.setDefaultContainer(oz, name)
                                    }
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${oz.roundToInt()} oz",
                                color = if (isSelected) MacroProtein else ByteCream,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        scope.launch {
                            val contOz = defaultContainerOz.toFloatOrNull() ?: 20f
                            val contName = defaultContainerName.ifBlank { "Bottle" }
                            settingsRepository.saveDefaultContainer(contOz, contName)
                            waterRepository?.setDefaultContainer(contOz, contName)
                            settingsRepository.saveMacroTargets(
                                calories = targetCalories.toFloatOrNull() ?: 2200f,
                                protein = targetProtein.toFloatOrNull() ?: 160f,
                                carbs = targetCarbs.toFloatOrNull() ?: 220f,
                                fat = targetFat.toFloatOrNull() ?: 70f,
                                waterGoalOz = targetWater.toFloatOrNull() ?: 64f
                            )
                            snackbarHostState.showSnackbar("Daily goals saved!")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = ByteTomato)
                ) {
                    Text(
                        text = "Save Goals",
                        color = ByteOnTomato,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 5. Daily Logging Reminders Section
            com.bytelog.app.ui.components.CollapsibleCard("Reminders", androidx.compose.material.icons.Icons.Default.Notifications,
                summary = if (notifEnabledPref) "Daily at ${formatReminderTime(reminderHourPref, reminderMinutePref)}" else "Off", spacing = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(ByteTomato.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (notifEnabled) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                                contentDescription = null,
                                tint = ByteTomato,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "DAILY LOGGING REMINDERS",
                                color = ByteTomato,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = if (notifEnabled) "Scheduled for ${formatReminderTime(reminderHour, reminderMinute)}" else "Disabled",
                                color = ByteCreamMuted,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Switch(
                        checked = notifEnabled,
                        onCheckedChange = { enable ->
                            if (enable) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val hasPermission = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!hasPermission) {
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        return@Switch
                                    }
                                }
                                notifEnabled = true
                                scope.launch {
                                    settingsRepository.saveNotificationSettings(true, reminderHour, reminderMinute, reminderSmartNudge)
                                    DailyReminderScheduler.scheduleDailyReminder(context, reminderHour, reminderMinute)
                                    snackbarHostState.showSnackbar("Daily reminder set for ${formatReminderTime(reminderHour, reminderMinute)}")
                                }
                            } else {
                                notifEnabled = false
                                scope.launch {
                                    settingsRepository.saveNotificationSettings(false, reminderHour, reminderMinute, reminderSmartNudge)
                                    DailyReminderScheduler.cancelDailyReminder(context)
                                    snackbarHostState.showSnackbar("Daily reminders turned off")
                                }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ByteCream,
                            checkedTrackColor = ByteTomato,
                            uncheckedThumbColor = ByteCreamMuted,
                            uncheckedTrackColor = ByteSurfaceVariantDark
                        )
                    )
                }

                if (notifEnabled) {
                    HorizontalDivider(color = ByteSurfaceVariantDark, thickness = 1.dp)

                    // Time presets
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "REMINDER TIME",
                                color = ByteCreamMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = formatReminderTime(reminderHour, reminderMinute),
                                color = ByteCream,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Quick Preset Times: 8:30 AM (Breakfast), 1:00 PM (Lunch), 8:00 PM (Dinner), 9:30 PM (Night)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                Triple("8:30 AM", 8, 30),
                                Triple("1:00 PM", 13, 0),
                                Triple("8:00 PM", 20, 0),
                                Triple("9:30 PM", 21, 30)
                            ).forEach { (label, h, m) ->
                                val isSelected = reminderHour == h && reminderMinute == m
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isSelected) ByteTomato.copy(alpha = 0.2f) else ByteSurfaceVariantDark)
                                        .border(
                                            width = if (isSelected) 1.dp else 0.dp,
                                            color = if (isSelected) ByteTomato else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            reminderHour = h
                                            reminderMinute = m
                                            scope.launch {
                                                settingsRepository.saveNotificationSettings(true, h, m, reminderSmartNudge)
                                                DailyReminderScheduler.scheduleDailyReminder(context, h, m)
                                                snackbarHostState.showSnackbar("Reminder time updated to $label")
                                            }
                                        }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isSelected) ByteTomato else ByteCream,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Custom Time Picker Button
                        OutlinedButton(
                            onClick = { showTimePickerDialog = true },
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ByteCream)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = ByteTomato
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Custom Time (${formatReminderTime(reminderHour, reminderMinute)})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Smart Nudge Switch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Smart Log Check",
                                color = ByteCream,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Personalizes reminder if meals are already logged today",
                                color = ByteCreamMuted,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = reminderSmartNudge,
                            onCheckedChange = { checked ->
                                reminderSmartNudge = checked
                                scope.launch {
                                    settingsRepository.saveNotificationSettings(notifEnabled, reminderHour, reminderMinute, checked)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ByteCream,
                                checkedTrackColor = ByteTomato,
                                uncheckedThumbColor = ByteCreamMuted,
                                uncheckedTrackColor = ByteSurfaceVariantDark
                            )
                        )
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        if (exactAlarmsAllowed) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = com.bytelog.app.ui.theme.LocalByteExtraColors.current.success,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Exact alarms enabled · fires on the exact minute",
                                    color = ByteCreamMuted,
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    com.bytelog.app.util.BackgroundReliability.requestExactAlarmIntent(context)?.let { intent ->
                                        runCatching { context.startActivity(intent) }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(40.dp),
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ByteTomato)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Allow Exact Alarms", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    if (batteryUnrestricted) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = com.bytelog.app.ui.theme.LocalByteExtraColors.current.success,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Unrestricted battery enabled · reliable reminders & sync",
                                color = ByteCreamMuted,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        com.bytelog.app.util.BackgroundReliability.requestIgnoreBatteryOptimizationsIntent(context)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(40.dp),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ByteCream)
                        ) {
                            Text("Allow Unrestricted Battery", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    // Send Test Notification Button
                    OutlinedButton(
                        onClick = {
                            DailyReminderScheduler.sendTestNotification(context)
                            scope.launch {
                                snackbarHostState.showSnackbar("Test notification sent! Check your notification shade.")
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(40.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ByteCream)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = ByteCreamMuted
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Send Test Notification",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal
                        )
                    }
                }
            }

            com.bytelog.app.ui.components.DisciplineSettingsCard(settingsRepository = settingsRepository)
            com.bytelog.app.ui.components.WearNudgesSettingsCard(
                settingsRepository = settingsRepository,
                onSyncWatch = {
                    (context.applicationContext as? com.bytelog.app.ByteLogApplication)?.let { app ->
                        app.applicationScope.launch { runCatching { com.bytelog.app.wear.WearSync.pushToday(app) } }
                    }
                }
            )

            // 5. Appearance & App
            sectionHeader("APPEARANCE & APP")
            val themeMode by settingsRepository.themeMode.collectAsState(initial = com.bytelog.app.ui.theme.ThemeMode.SYSTEM)
            val themeColor by settingsRepository.themeColor.collectAsState(initial = com.bytelog.app.ui.theme.ThemeColor.Device)
            val reduceTransparency by settingsRepository.reduceTransparency.collectAsState(initial = false)
            val uiSize by settingsRepository.uiSize.collectAsState(initial = com.bytelog.app.ui.theme.UiSize.DEFAULT)
            val colorStyle by settingsRepository.colorStyle.collectAsState(initial = com.bytelog.app.ui.theme.ColorStyle.BALANCED)
            com.bytelog.app.ui.components.AppearanceCard(
                mode = themeMode,
                colorStyle = colorStyle,
                onStyle = { scope.launch { settingsRepository.saveColorStyle(it) } },
                themeColor = themeColor,
                onMode = { scope.launch { settingsRepository.saveThemeMode(it) } },
                onThemeColor = { scope.launch { settingsRepository.saveThemeColor(it) } },
                reduceTransparency = reduceTransparency,
                onReduceTransparency = { scope.launch { settingsRepository.saveReduceTransparency(it) } },
                uiSize = uiSize,
                onUiSize = { scope.launch { settingsRepository.saveUiSize(it) } }
            )

            val fabLayout by settingsRepository.fabMenuLayout.collectAsState(initial = com.bytelog.app.data.repository.FabMenuLayout.DEFAULT)
            com.bytelog.app.ui.components.FabMenuOrderCard(fabLayout, onChange = { scope.launch { settingsRepository.saveFabMenuLayout(it) } })

            com.bytelog.app.ui.components.QuickCommandsCard(settings = settingsRepository)

            if (appUpdater != null) com.bytelog.app.ui.components.AppUpdateCard(appUpdater, settingsRepository)

            Spacer(modifier = Modifier.height(24.dp))
        }

        // Custom Time Picker Dialog
        if (showTimePickerDialog) {
            var dialogHour by remember { mutableStateOf(reminderHour) }
            var dialogMinute by remember { mutableStateOf(reminderMinute) }

            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showTimePickerDialog = false }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(ByteSurfaceDark)
                        .padding(20.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Set Reminder Time",
                            color = ByteCream,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Hour Stepper
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(onClick = { dialogHour = (dialogHour + 1) % 24 }) {
                                    Icon(Icons.Default.Add, null, tint = ByteCream)
                                }
                                val h12 = if (dialogHour == 0) 12 else if (dialogHour > 12) dialogHour - 12 else dialogHour
                                Text(
                                    text = String.format(java.util.Locale.US, "%02d", h12),
                                    color = ByteCream,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(onClick = { dialogHour = if (dialogHour == 0) 23 else dialogHour - 1 }) {
                                    Icon(Icons.Default.Remove, null, tint = ByteCream)
                                }
                            }

                            Text(
                                text = ":",
                                color = ByteCream,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )

                            // Minute Stepper
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(onClick = { dialogMinute = (dialogMinute + 5) % 60 }) {
                                    Icon(Icons.Default.Add, null, tint = ByteCream)
                                }
                                Text(
                                    text = String.format(java.util.Locale.US, "%02d", dialogMinute),
                                    color = ByteCream,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(onClick = { dialogMinute = if (dialogMinute < 5) 55 else dialogMinute - 5 }) {
                                    Icon(Icons.Default.Remove, null, tint = ByteCream)
                                }
                            }

                            Spacer(modifier = Modifier.width(16.dp))

                            // AM / PM Toggle
                            val isPm = dialogHour >= 12
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (!isPm) ByteTomato else ByteSurfaceVariantDark)
                                        .clickable {
                                            if (isPm) dialogHour -= 12
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("AM", color = if (!isPm) ByteOnTomato else ByteCream, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isPm) ByteTomato else ByteSurfaceVariantDark)
                                        .clickable {
                                            if (!isPm) dialogHour += 12
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("PM", color = if (isPm) ByteOnTomato else ByteCream, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(onClick = { showTimePickerDialog = false }) {
                                Text("Cancel", color = ByteCreamMuted)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    reminderHour = dialogHour
                                    reminderMinute = dialogMinute
                                    showTimePickerDialog = false
                                    scope.launch {
                                        settingsRepository.saveNotificationSettings(notifEnabled, dialogHour, dialogMinute, reminderSmartNudge)
                                        if (notifEnabled) {
                                            DailyReminderScheduler.scheduleDailyReminder(context, dialogHour, dialogMinute)
                                        }
                                        snackbarHostState.showSnackbar("Reminder set for ${formatReminderTime(dialogHour, dialogMinute)}")
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = ByteTomato)
                            ) {
                                Text("Save Time", color = ByteOnTomato, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatReminderTime(hour: Int, minute: Int): String {
    val h = if (hour == 0) 12 else if (hour > 12) hour - 12 else hour
    val m = String.format(java.util.Locale.US, "%02d", minute)
    val ampm = if (hour >= 12) "PM" else "AM"
    return "$h:$m $ampm"
}
