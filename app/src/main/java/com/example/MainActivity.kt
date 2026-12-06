package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.remote.AiModelConfigProvider
import com.example.data.remote.configureAppCheck
import com.example.domain.ContractionEntry
import com.example.domain.EpochDateUtil
import com.example.domain.FlowLevel
import com.example.domain.TestResult
import com.example.integrations.DiscreetModeController
import com.example.integrations.PdfClinicalExporter
import com.example.security.VaultKeyStatus
import com.example.ui.components.AiConsentDialog
import com.example.ui.components.EndPregnancyDialog
import com.example.ui.components.KeystoreRecoveryDialog
import com.example.ui.components.RedFlagAlertDialog
import com.example.ui.components.SymptomLoggerSheet
import com.example.ui.screens.BiometricLockScreen
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.CommunityScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.screens.TrendsScreen
import com.example.ui.screens.VaultSettingsScreen
import com.example.ui.theme.FloraWellTheme
import com.example.ui.viewmodel.FloraMainViewModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable object TodayRoute
@Serializable object CalendarRoute
@Serializable object TrendsRoute
@Serializable object CommunityRoute
@Serializable object VaultRoute

private data class NavTab(
    val route: Any,
    val label: String,
    val icon: ImageVector,
    val tag: String
)

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Keep FLAG_SECURE enabled from initial frame until user preferences have loaded
        DiscreetModeController.applyWindowSecurity(this, true)
        // CRITICAL: Initialize Firebase App Check BEFORE setContent or any Firebase SDK calls
        configureAppCheck(this, intent)
        AiModelConfigProvider.initRemoteConfigDefaultsAndFetch()
        PdfClinicalExporter.cleanupExportCache(this)

        val launchedForHealthRationale = intent?.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
            intent?.action == Intent.ACTION_VIEW_PERMISSION_USAGE

        setContent {
            val mainViewModel: FloraMainViewModel = viewModel()
            val state by mainViewModel.dashboardState.collectAsStateWithLifecycle()
            val aiState by mainViewModel.aiState.collectAsStateWithLifecycle()
            val cloudSyncState by mainViewModel.cloudSyncState.collectAsStateWithLifecycle()

            var showHealthRationale by remember { mutableStateOf(launchedForHealthRationale) }
            var loggerEpochDay by remember { mutableStateOf<Long?>(null) }
            var showEndPregnancyDialog by remember { mutableStateOf(false) }
            var showAiConsentDialog by remember { mutableStateOf(false) }

            LaunchedEffect(state.prefsLoaded, state.prefs.discreetModeEnabled) {
                DiscreetModeController.applyWindowSecurity(
                    this@MainActivity,
                    !state.prefsLoaded || state.prefs.discreetModeEnabled
                )
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) {
                        mainViewModel.lockIfBiometricEnabled()
                    } else if (event == Lifecycle.Event.ON_RESUME) {
                        mainViewModel.refreshHealthConnectStatus()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            FloraWellTheme(themeMode = state.prefs.themeMode) {
                when {
                    !state.prefsLoaded -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.vaultStatus != VaultKeyStatus.READY -> {
                        KeystoreRecoveryDialog(
                            vaultStatus = state.vaultStatus,
                            onResetLocalVault = { mainViewModel.recoverLocalVaultFresh() }
                        )
                    }
                    state.isAppLocked -> {
                        BiometricLockScreen(
                            activity = this@MainActivity,
                            discreetMode = state.prefs.discreetModeEnabled,
                            onUnlocked = { mainViewModel.unlockBiometricGate() }
                        )
                    }
                    !state.prefs.onboardingCompleted -> {
                        OnboardingScreen(
                            onComplete = { stage, cycleLen, periodLen, dueDay, units, bio, tips, goals ->
                                mainViewModel.completeOnboarding(
                                    lifeStage = stage,
                                    cycleLength = cycleLen,
                                    periodLength = periodLen,
                                    pregnancyDueEpochDay = dueDay,
                                    unitSystem = units,
                                    biometricLock = bio,
                                    dailyTips = tips,
                                    goalReminders = goals
                                )
                            }
                        )
                    }
                    else -> {
                        FloraAppShell(
                            state = state,
                            aiState = aiState,
                            cloudSyncState = cloudSyncState,
                            mainViewModel = mainViewModel,
                            onOpenLoggerForDay = { epochDay -> loggerEpochDay = epochDay },
                            onRequestEndPregnancy = { showEndPregnancyDialog = true },
                            onRequestAiConsent = { showAiConsentDialog = true }
                        )
                    }
                }

                // Modal overlays & deterministic safety dialogs
                loggerEpochDay?.let { targetDay ->
                    val dateKey = EpochDateUtil.toDateKey(targetDay)
                    val existing = state.logs.firstOrNull { it.dateKey == dateKey }
                    SymptomLoggerSheet(
                        epochDay = targetDay,
                        existingLog = existing,
                        lifeStage = state.prefs.lifeStage,
                        unitSystem = state.prefs.unitSystem,
                        gestationalWeek = state.pregnancyMilestone?.gestationalWeek,
                        onSetDueDate = { dueEpoch -> mainViewModel.updatePregnancyDueDate(dueEpoch) },
                        onDismiss = { loggerEpochDay = null },
                        onSave = { epochDay, flow, symptoms, mood, energy, bbt, lh, preg, water, med, contra, kicks, contractions, weight, sys, dia, note, markStart ->
                            mainViewModel.saveDailyLog(
                                epochDay, flow, symptoms, mood, energy, bbt, lh, preg,
                                water, med, contra, kicks, contractions, weight, sys, dia, note, markStart
                            )
                            loggerEpochDay = null
                        }
                    )
                }

                if (state.activeRedFlags.isNotEmpty()) {
                    RedFlagAlertDialog(
                        flags = state.activeRedFlags,
                        onDismiss = { mainViewModel.dismissRedFlags() }
                    )
                }

                if (showEndPregnancyDialog) {
                    EndPregnancyDialog(
                        onConfirm = { isLiveBirth, eraseHistory, hidePreg ->
                            mainViewModel.handleEndPregnancy(isLiveBirth, eraseHistory, hidePreg)
                            showEndPregnancyDialog = false
                        },
                        onDismiss = { showEndPregnancyDialog = false }
                    )
                }

                if (showAiConsentDialog) {
                    AiConsentDialog(
                        onAccept = {
                            showAiConsentDialog = false
                            mainViewModel.grantAiConsentAndGenerate()
                        },
                        onDecline = { showAiConsentDialog = false }
                    )
                }

                if (showHealthRationale) {
                    AlertDialog(
                        onDismissRequest = { showHealthRationale = false },
                        title = { Text("How FloraWell Uses Health Connect") },
                        text = {
                            Text(
                                "FloraWell reads steps, resting heart rate, sleep duration, and basal body temperature solely to display local wellness charts on this device. Wearable records are never sold or shared for advertising."
                            )
                        },
                        confirmButton = {
                            Button(onClick = { showHealthRationale = false }) { Text("Got It") }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FloraAppShell(
    state: com.example.ui.viewmodel.FloraDashboardState,
    aiState: com.example.ui.viewmodel.AiInsightUiState,
    cloudSyncState: com.example.ui.viewmodel.CloudSyncUiState,
    mainViewModel: FloraMainViewModel,
    onOpenLoggerForDay: (Long) -> Unit,
    onRequestEndPregnancy: () -> Unit,
    onRequestAiConsent: () -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination

    val communityEnabled = remember { AiModelConfigProvider.isCommunityEnabled() }
    val tabs = remember(communityEnabled) {
        buildList {
            add(NavTab(TodayRoute, "Today", Icons.Rounded.Home, "nav_today"))
            add(NavTab(CalendarRoute, "Calendar", Icons.Rounded.CalendarMonth, "nav_calendar"))
            add(NavTab(TrendsRoute, "Trends", Icons.Rounded.Insights, "nav_trends"))
            if (communityEnabled) {
                add(NavTab(CommunityRoute, "Community", Icons.Rounded.Forum, "nav_community"))
            }
            add(NavTab(VaultRoute, "Vault", Icons.Rounded.Lock, "nav_vault"))
        }
    }

    val navigateToTab: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = TodayRoute,
                    modifier = Modifier.weight(1f).fillMaxSize()
                ) {
                    composable<TodayRoute> {
                        val today = EpochDateUtil.todayEpochDay()
                        val todayLog = state.logs.firstOrNull { it.epochDay == today }
                        val existingContractions = remember(todayLog) {
                            try {
                                todayLog?.contractionsJson?.let {
                                    Json.decodeFromString<List<ContractionEntry>>(it)
                                } ?: emptyList()
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                        TodayScreen(
                            state = state,
                            aiState = aiState,
                            onOpenLoggerToday = { onOpenLoggerForDay(today) },
                            onQuickWater = { mainViewModel.quickIncrementWater(250) },
                            onSwitchStage = { stage -> mainViewModel.switchLifeStage(stage) },
                            onRequestEndPregnancy = onRequestEndPregnancy,
                            onRequestAiConsent = onRequestAiConsent,
                            onRefreshAi = { mainViewModel.generateAiWellnessInsight() },
                            onRevokeAi = { mainViewModel.revokeAiConsent() },
                            onSavePregnancyKicks = { kicks, elapsedMinutes ->
                                val flow = enumValues<FlowLevel>().firstOrNull { it.name == todayLog?.flowLevel } ?: FlowLevel.NONE
                                val syms = todayLog?.symptomsCsv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
                                val lh = enumValues<TestResult>().firstOrNull { it.name == todayLog?.lhTestResult } ?: TestResult.NONE
                                val preg = enumValues<TestResult>().firstOrNull { it.name == todayLog?.pregnancyTestResult } ?: TestResult.NONE
                                mainViewModel.saveDailyLog(
                                    epochDay = today,
                                    flowLevel = flow,
                                    symptoms = syms,
                                    moodScore = todayLog?.moodScore ?: 3,
                                    energyScore = todayLog?.energyScore ?: 3,
                                    bbtCelsius = todayLog?.bbtCelsius,
                                    lhTest = lh,
                                    pregnancyTest = preg,
                                    waterMl = todayLog?.waterMl ?: 0,
                                    medicationTaken = todayLog?.medicationTaken ?: false,
                                    contraceptionTaken = todayLog?.contraceptionTaken ?: false,
                                    kickCount = kicks,
                                    contractions = existingContractions,
                                    weightKg = todayLog?.weightKg,
                                    systolicBp = todayLog?.systolicBp,
                                    diastolicBp = todayLog?.diastolicBp,
                                    privateNote = todayLog?.privateNote ?: "",
                                    kickSessionElapsedMinutes = elapsedMinutes
                                )
                            },
                            onSavePregnancyContractions = { contractions ->
                                val flow = enumValues<FlowLevel>().firstOrNull { it.name == todayLog?.flowLevel } ?: FlowLevel.NONE
                                val syms = todayLog?.symptomsCsv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
                                val lh = enumValues<TestResult>().firstOrNull { it.name == todayLog?.lhTestResult } ?: TestResult.NONE
                                val preg = enumValues<TestResult>().firstOrNull { it.name == todayLog?.pregnancyTestResult } ?: TestResult.NONE
                                mainViewModel.saveDailyLog(
                                    epochDay = today,
                                    flowLevel = flow,
                                    symptoms = syms,
                                    moodScore = todayLog?.moodScore ?: 3,
                                    energyScore = todayLog?.energyScore ?: 3,
                                    bbtCelsius = todayLog?.bbtCelsius,
                                    lhTest = lh,
                                    pregnancyTest = preg,
                                    waterMl = todayLog?.waterMl ?: 0,
                                    medicationTaken = todayLog?.medicationTaken ?: false,
                                    contraceptionTaken = todayLog?.contraceptionTaken ?: false,
                                    kickCount = todayLog?.kickCount,
                                    contractions = contractions,
                                    weightKg = todayLog?.weightKg,
                                    systolicBp = todayLog?.systolicBp,
                                    diastolicBp = todayLog?.diastolicBp,
                                    privateNote = todayLog?.privateNote ?: ""
                                )
                            },
                            onAddAppointment = { title, epochDay, timeLabel, notes ->
                                mainViewModel.addAppointment(title, epochDay, timeLabel, notes)
                            },
                            onToggleAppointment = { appt -> mainViewModel.toggleAppointmentDone(appt) },
                            onSetDueDate = { dueEpoch -> mainViewModel.updatePregnancyDueDate(dueEpoch) }
                        )
                    }
                    composable<CalendarRoute> {
                        CalendarScreen(
                            state = state,
                            onOpenLoggerForDay = onOpenLoggerForDay
                        )
                    }
                    composable<TrendsRoute> {
                        TrendsScreen(
                            state = state,
                            requiredHcPermissions = mainViewModel.getRequiredHealthConnectPermissions(),
                            onHealthConnectPermissionsResult = { granted ->
                                mainViewModel.onHealthConnectPermissionsResult(granted)
                            },
                            onSyncWearables = { mainViewModel.syncWearablesNow() },
                            onSaveManualWearable = { steps, hr, sleep, bbt ->
                                mainViewModel.saveManualWearableSnapshot(steps, hr, sleep, bbt)
                            }
                        )
                    }
                    if (communityEnabled) {
                        composable<CommunityRoute> {
                            CommunityScreen(
                                communityTosAccepted = state.prefs.communityTosAccepted,
                                onAcceptTos = { mainViewModel.setCommunityTosAccepted(true) },
                                emergencyCountryOverride = state.prefs.emergencyCountryOverride
                            )
                        }
                    }
                    composable<VaultRoute> {
                        VaultSettingsScreen(
                            state = state,
                            cloudSyncState = cloudSyncState,
                            onSetThemeMode = { mainViewModel.setThemeMode(it) },
                            onSetUnitSystem = { mainViewModel.setUnitSystem(it) },
                            onSetBiometricLock = { mainViewModel.setBiometricLock(it) },
                            onSetDiscreetMode = { mainViewModel.setDiscreetMode(it) },
                            onSetDiscreetIcon = { mainViewModel.setDiscreetIcon(it) },
                            onUpdateNotifications = { tips, goals, meds, contra, rHour, mHour ->
                                mainViewModel.updateNotificationPrefs(tips, goals, meds, contra, rHour, mHour)
                            },
                            onExportPdf = { mainViewModel.exportClinicalPdf() },
                            onGenerateRecoveryKey = { mainViewModel.generateRecoveryKeySuggestion() },
                            onSyncCloudBackup = { pass -> mainViewModel.syncZeroKnowledgeCloudBackup(pass) },
                            onResetCloudBackupOnly = { mainViewModel.resetCloudBackupOnly() },
                            onSetEmergencyCountryOverride = { mainViewModel.setEmergencyCountryOverride(it) },
                            onRequestEndPregnancy = onRequestEndPregnancy,
                            onWipeAllData = { alsoCloud, done, onError ->
                                mainViewModel.wipeAllLocalAndCloudData(alsoCloud, done, onError)
                            }
                        )
                    }
                }
            }
        }
    }
}
