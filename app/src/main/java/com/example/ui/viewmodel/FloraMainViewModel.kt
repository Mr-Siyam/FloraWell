package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppointmentEntity
import com.example.data.local.CycleStartEntity
import com.example.data.local.HealthDao
import com.example.data.local.HealthDatabase
import com.example.data.local.HealthLogEntity
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesStore
import com.example.data.local.WearableMetricEntity
import com.example.data.remote.AuthManager
import com.example.data.remote.BackupProfilePayload
import com.example.data.remote.PersonalizedWellnessCard
import com.example.data.remote.SyncSummary
import com.example.data.remote.WellnessAiRepository
import com.example.data.remote.ZeroKnowledgeSyncRepository
import com.example.domain.AnonymizedWellnessSummary
import com.example.domain.ClinicalRedFlag
import com.example.domain.ContractionEntry
import com.example.domain.CyclePrediction
import com.example.domain.CyclePredictionEngine
import com.example.domain.DeterministicRedFlagEngine
import com.example.domain.EpochDateUtil
import com.example.domain.FlowLevel
import com.example.domain.LifeStage
import com.example.domain.PregnancyMilestone
import com.example.domain.TestResult
import com.example.domain.ThemeMode
import com.example.domain.UnitSystem
import com.example.domain.WellnessArticle
import com.example.domain.WellnessLibrary
import com.example.integrations.DiscreetModeController
import com.example.integrations.HealthConnectAvailability
import com.example.integrations.HealthConnectRepository
import com.example.integrations.PdfClinicalExporter
import com.example.notifications.WellnessNotificationScheduler
import com.example.security.CryptoVault
import com.example.security.VaultKeyStatus
import com.example.widget.FloraWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

sealed interface AiInsightUiState {
    data object Idle : AiInsightUiState
    data object Loading : AiInsightUiState
    data class Streaming(val charsReceived: Int) : AiInsightUiState
    data class Success(val card: PersonalizedWellnessCard) : AiInsightUiState
    data class Error(val message: String) : AiInsightUiState
}

sealed interface CloudSyncUiState {
    data object Idle : CloudSyncUiState
    data object Syncing : CloudSyncUiState
    data class Success(val summary: SyncSummary) : CloudSyncUiState
    data class Error(val message: String) : CloudSyncUiState
}

data class FloraDashboardState(
    val vaultStatus: VaultKeyStatus = VaultKeyStatus.READY,
    val dbReady: Boolean = false,
    val isAppLocked: Boolean = false,
    val prefs: UserPreferences = UserPreferences(),
    val logs: List<HealthLogEntity> = emptyList(),
    val cycleStarts: List<CycleStartEntity> = emptyList(),
    val wearableMetrics: List<WearableMetricEntity> = emptyList(),
    val appointments: List<AppointmentEntity> = emptyList(),
    val prediction: CyclePrediction = CyclePredictionEngine.predictCycle(
        LifeStage.REGULAR_CYCLE, emptyList(), 28, 5, emptyList()
    ),
    val pregnancyMilestone: PregnancyMilestone? = null,
    val activeRedFlags: List<ClinicalRedFlag> = emptyList(),
    val wellnessArticles: List<WellnessArticle> = WellnessLibrary.articles,
    val healthConnectAvailability: HealthConnectAvailability = HealthConnectAvailability.UNAVAILABLE,
    val healthConnectGranted: Boolean = false,
    val healthConnectSyncMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class FloraMainViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefsStore = UserPreferencesStore(appContext)
    private val cryptoVault = CryptoVault(appContext)
    private val healthConnectRepo = HealthConnectRepository(appContext)
    private val aiRepository = WellnessAiRepository()
    private val json = Json { ignoreUnknownKeys = true }

    private val daoFlow = MutableStateFlow<HealthDao?>(null)
    private val vaultStatusFlow = MutableStateFlow(VaultKeyStatus.READY)
    private val appLockedFlow = MutableStateFlow(false)
    private val activeRedFlagsFlow = MutableStateFlow<List<ClinicalRedFlag>>(emptyList())
    private val hcGrantedFlow = MutableStateFlow(false)
    private val hcMessageFlow = MutableStateFlow<String?>(null)

    private val _aiState = MutableStateFlow<AiInsightUiState>(AiInsightUiState.Idle)
    val aiState: StateFlow<AiInsightUiState> = _aiState.asStateFlow()

    private val _cloudSyncState = MutableStateFlow<CloudSyncUiState>(CloudSyncUiState.Idle)
    val cloudSyncState: StateFlow<CloudSyncUiState> = _cloudSyncState.asStateFlow()

    val prefsFlow: StateFlow<UserPreferences> = prefsStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    private val logsFlow = daoFlow.flatMapLatest { dao ->
        dao?.observeActiveLogs() ?: flowOf(emptyList())
    }
    private val cyclesFlow = daoFlow.flatMapLatest { dao ->
        dao?.observeActiveCycleStarts() ?: flowOf(emptyList())
    }
    private val wearablesFlow = daoFlow.flatMapLatest { dao ->
        dao?.observeWearableMetrics() ?: flowOf(emptyList())
    }
    private val appointmentsFlow = daoFlow.flatMapLatest { dao ->
        dao?.observeAppointments() ?: flowOf(emptyList())
    }

    val dashboardState: StateFlow<FloraDashboardState> = combine(
        combine(daoFlow, vaultStatusFlow, appLockedFlow, prefsFlow) { dao, vStatus, locked, prefs ->
            listOf(dao != null, vStatus, locked, prefs)
        },
        combine(logsFlow, cyclesFlow, wearablesFlow, appointmentsFlow) { logs, cycles, wearables, appts ->
            listOf(logs, cycles, wearables, appts)
        },
        combine(activeRedFlagsFlow, hcGrantedFlow, hcMessageFlow) { flags, hcGranted, hcMsg ->
            Triple(flags, hcGranted, hcMsg)
        }
    ) { core, dataLists, statusTriple ->
        val dbReady = core[0] as Boolean
        val vStatus = core[1] as VaultKeyStatus
        val locked = core[2] as Boolean
        val prefs = core[3] as UserPreferences

        @Suppress("UNCHECKED_CAST")
        val logs = dataLists[0] as List<HealthLogEntity>
        @Suppress("UNCHECKED_CAST")
        val cycles = dataLists[1] as List<CycleStartEntity>
        @Suppress("UNCHECKED_CAST")
        val wearables = dataLists[2] as List<WearableMetricEntity>
        @Suppress("UNCHECKED_CAST")
        val appts = dataLists[3] as List<AppointmentEntity>

        val bbtCombined = buildList {
            logs.forEach { if (it.bbtCelsius != null) add(it.epochDay to it.bbtCelsius) }
            wearables.forEach { if (it.bbtCelsius != null) add(it.epochDay to it.bbtCelsius) }
        }.distinctBy { it.first }.sortedBy { it.first }

        val prediction = CyclePredictionEngine.predictCycle(
            lifeStage = prefs.lifeStage,
            cycleStartsEpochDays = cycles.map { it.startEpochDay },
            defaultCycleLength = prefs.cycleLengthDefault,
            defaultPeriodLength = prefs.periodLengthDefault,
            bbtSeriesLast30Days = bbtCombined
        )

        val milestone = if (prefs.lifeStage.isPregnancyStage) {
            CyclePredictionEngine.calculatePregnancyMilestone(
                lmpEpochDay = prefs.pregnancyLmpEpochDay,
                dueEpochDay = prefs.pregnancyDueEpochDay
            )
        } else null

        val visibleArticles = if (prefs.hidePregnancyContent) {
            WellnessLibrary.articles.filter { !it.isPregnancyTopic }
        } else WellnessLibrary.articles

        FloraDashboardState(
            vaultStatus = vStatus,
            dbReady = dbReady,
            isAppLocked = locked,
            prefs = prefs,
            logs = logs,
            cycleStarts = cycles,
            wearableMetrics = wearables,
            appointments = appts,
            prediction = prediction,
            pregnancyMilestone = milestone,
            activeRedFlags = statusTriple.first,
            wellnessArticles = visibleArticles,
            healthConnectAvailability = healthConnectRepo.checkAvailability(),
            healthConnectGranted = statusTriple.second,
            healthConnectSyncMessage = statusTriple.third
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), FloraDashboardState())

    init {
        initializeVault()
        refreshHealthConnectStatus()
        viewModelScope.launch {
            val initialPrefs = prefsStore.preferencesFlow.first()
            if (initialPrefs.biometricLockEnabled) {
                appLockedFlow.value = true
            }
        }
    }

    private fun initializeVault() {
        viewModelScope.launch(Dispatchers.IO) {
            val (passphrase, status) = cryptoVault.getOrCreateDatabasePassphrase()
            vaultStatusFlow.value = status
            if (passphrase != null && status == VaultKeyStatus.READY) {
                val db = HealthDatabase.getInstance(appContext, passphrase)
                daoFlow.value = db.healthDao()
            }
        }
    }

    fun recoverLocalVaultFresh() {
        viewModelScope.launch(Dispatchers.IO) {
            HealthDatabase.closeAndClearInstance()
            appContext.deleteDatabase(HealthDatabase.DB_NAME)
            val freshKey = cryptoVault.resetLocalKeystoreAndGenerateFreshDbKey()
            vaultStatusFlow.value = VaultKeyStatus.READY
            daoFlow.value = HealthDatabase.getInstance(appContext, freshKey).healthDao()
        }
    }

    fun unlockBiometricGate() {
        appLockedFlow.value = false
    }

    fun lockIfBiometricEnabled() {
        if (prefsFlow.value.biometricLockEnabled) {
            appLockedFlow.value = true
        }
    }

    fun completeOnboarding(
        lifeStage: LifeStage,
        cycleLength: Int,
        periodLength: Int,
        pregnancyDueEpochDay: Long?,
        unitSystem: UnitSystem,
        biometricLock: Boolean,
        dailyTips: Boolean,
        goalReminders: Boolean
    ) {
        viewModelScope.launch {
            prefsStore.completeOnboarding(
                lifeStage = lifeStage,
                cycleLength = cycleLength,
                periodLength = periodLength,
                pregnancyDueEpochDay = pregnancyDueEpochDay,
                unitSystem = unitSystem,
                biometricLock = biometricLock,
                dailyTips = dailyTips,
                goalReminders = goalReminders
            )
            // Seed current cycle start if cycle-tracking stage and no starts logged yet
            val dao = daoFlow.value
            if (dao != null && !lifeStage.isPregnancyStage) {
                val existing = dao.observeActiveCycleStarts().first()
                if (existing.isEmpty()) {
                    dao.upsertCycleStart(
                        CycleStartEntity(
                            id = "cyc_${UUID.randomUUID().toString().take(8)}",
                            startEpochDay = EpochDateUtil.todayEpochDay() - 4L,
                            periodDays = periodLength
                        )
                    )
                }
            }
            WellnessNotificationScheduler.reschedule(
                context = appContext,
                dailyTipsEnabled = dailyTips,
                goalRemindersEnabled = goalReminders,
                medReminderEnabled = false,
                contraceptionEnabled = false,
                tipHour = 9
            )
        }
    }

    fun switchLifeStage(newStage: LifeStage, dueEpochDay: Long? = null) {
        viewModelScope.launch {
            prefsStore.setLifeStage(newStage, hidePregnancy = if (newStage.isPregnancyStage) false else null)
            if (newStage.isPregnancyStage && dueEpochDay != null) {
                prefsStore.setPregnancyDates(dueEpochDay)
            }
            refreshWidget()
        }
    }

    fun handleEndPregnancy(
        isLiveBirth: Boolean,
        erasePregnancyHistory: Boolean,
        hidePregnancyContent: Boolean
    ) {
        viewModelScope.launch {
            if (erasePregnancyHistory) {
                withContext(Dispatchers.IO) {
                    daoFlow.value?.erasePregnancyLogs()
                }
            }
            prefsStore.clearPregnancyDates(hidePregnancyContent = hidePregnancyContent)
            prefsStore.setLifeStage(
                if (isLiveBirth) LifeStage.POSTPARTUM else LifeStage.RECOVERY,
                hidePregnancy = hidePregnancyContent
            )
            activeRedFlagsFlow.value = emptyList()
            refreshWidget()
        }
    }

    fun saveDailyLog(
        epochDay: Long,
        flowLevel: FlowLevel,
        symptoms: Set<String>,
        moodScore: Int,
        energyScore: Int,
        bbtCelsius: Double?,
        lhTest: TestResult,
        pregnancyTest: TestResult,
        waterMl: Int,
        medicationTaken: Boolean,
        contraceptionTaken: Boolean,
        kickCount: Int?,
        contractions: List<ContractionEntry>,
        weightKg: Double?,
        systolicBp: Int?,
        diastolicBp: Int?,
        privateNote: String,
        markCycleStart: Boolean = false
    ) {
        viewModelScope.launch {
            val prefs = prefsFlow.value
            val dateKey = EpochDateUtil.toDateKey(epochDay)
            val contractionsJson = json.encodeToString(contractions)
            val entity = HealthLogEntity(
                dateKey = dateKey,
                epochDay = epochDay,
                lifeStage = prefs.lifeStage.name,
                flowLevel = flowLevel.name,
                symptomsCsv = symptoms.joinToString(","),
                moodScore = moodScore.coerceIn(1, 5),
                energyScore = energyScore.coerceIn(1, 5),
                bbtCelsius = bbtCelsius,
                lhTestResult = lhTest.name,
                pregnancyTestResult = pregnancyTest.name,
                waterMl = waterMl.coerceAtLeast(0),
                medicationTaken = medicationTaken,
                contraceptionTaken = contraceptionTaken,
                kickCount = kickCount,
                contractionsJson = contractionsJson,
                weightKg = weightKg,
                systolicBp = systolicBp,
                diastolicBp = diastolicBp,
                privateNote = privateNote.trim(),
                updatedAt = System.currentTimeMillis(),
                deletedAt = null,
                syncDirty = true
            )

            withContext(Dispatchers.IO) {
                daoFlow.value?.upsertLog(entity)
                if (markCycleStart || (flowLevel.weight >= 2 && !prefs.lifeStage.isPregnancyStage)) {
                    val existingStarts = daoFlow.value?.observeActiveCycleStarts()?.first().orEmpty()
                    val hasRecentStart = existingStarts.any { kotlin.math.abs(it.startEpochDay - epochDay) <= 10 }
                    if (markCycleStart || !hasRecentStart) {
                        daoFlow.value?.upsertCycleStart(
                            CycleStartEntity(
                                id = "cyc_${dateKey.replace("-", "_")}",
                                startEpochDay = epochDay,
                                periodDays = prefs.periodLengthDefault
                            )
                        )
                    }
                }
            }

            // Deterministic Red-Flag Clinical Safety Check (NEVER delegated to LLM)
            val gestWeek = dashboardState.value.pregnancyMilestone?.gestationalWeek
            val flags = DeterministicRedFlagEngine.evaluateDailyLog(
                lifeStage = prefs.lifeStage,
                flowLevel = flowLevel,
                symptoms = symptoms,
                bbtCelsius = bbtCelsius,
                systolicBp = systolicBp,
                diastolicBp = diastolicBp,
                kickCount = kickCount,
                gestationalWeek = gestWeek,
                contractions = contractions,
                privateNote = privateNote
            )
            activeRedFlagsFlow.value = flags
            refreshWidget()
        }
    }

    fun dismissRedFlags() {
        activeRedFlagsFlow.value = emptyList()
    }

    fun quickIncrementWater(deltaMl: Int = 250) {
        viewModelScope.launch {
            val today = EpochDateUtil.todayEpochDay()
            val dateKey = EpochDateUtil.toDateKey(today)
            val dao = daoFlow.value ?: return@launch
            val prefs = prefsFlow.value
            val current = withContext(Dispatchers.IO) { dao.getLogByDateIncludingDeleted(dateKey) }
            val updated = (current ?: HealthLogEntity(
                dateKey = dateKey,
                epochDay = today,
                lifeStage = prefs.lifeStage.name
            )).let {
                it.copy(
                    waterMl = (it.waterMl + deltaMl).coerceIn(0, 6000),
                    deletedAt = null,
                    updatedAt = System.currentTimeMillis(),
                    syncDirty = true
                )
            }
            withContext(Dispatchers.IO) { dao.upsertLog(updated) }
            refreshWidget()
        }
    }

    fun addAppointment(title: String, dateEpochDay: Long, timeLabel: String, notes: String) {
        viewModelScope.launch(Dispatchers.IO) {
            daoFlow.value?.upsertAppointment(
                AppointmentEntity(
                    id = "appt_${UUID.randomUUID().toString().take(10)}",
                    title = title.trim(),
                    dateEpochDay = dateEpochDay,
                    timeLabel = timeLabel.trim(),
                    notes = notes.trim()
                )
            )
        }
    }

    fun toggleAppointmentDone(appt: AppointmentEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            daoFlow.value?.upsertAppointment(
                appt.copy(completed = !appt.completed, updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            hcGrantedFlow.value = healthConnectRepo.hasCorePermissions()
        }
    }

    fun getRequiredHealthConnectPermissions(): Set<String> = healthConnectRepo.requiredPermissions

    fun syncWearablesNow() {
        viewModelScope.launch {
            hcMessageFlow.value = "Syncing wearable metrics..."
            val result = withContext(Dispatchers.IO) { healthConnectRepo.syncLastDays(60) }
            result.onSuccess { metrics ->
                hcGrantedFlow.value = true
                if (metrics.isNotEmpty()) {
                    withContext(Dispatchers.IO) { daoFlow.value?.upsertWearableMetrics(metrics) }
                    hcMessageFlow.value = "Synced ${metrics.size} day(s) from Health Connect."
                } else {
                    hcMessageFlow.value = "Connected to Health Connect. No new wearable records found yet."
                }
            }.onFailure { err ->
                hcMessageFlow.value = err.localizedMessage ?: "Health Connect sync unavailable."
            }
        }
    }

    fun saveManualWearableSnapshot(steps: Int, hrBpm: Int?, sleepHours: Double?, bbtC: Double?) {
        viewModelScope.launch(Dispatchers.IO) {
            val today = EpochDateUtil.todayEpochDay()
            daoFlow.value?.upsertWearableMetrics(
                listOf(
                    WearableMetricEntity(
                        dateKey = EpochDateUtil.toDateKey(today),
                        epochDay = today,
                        steps = steps.coerceAtLeast(0),
                        avgHeartRateBpm = hrBpm,
                        sleepMinutes = sleepHours?.let { (it * 60).toInt() },
                        bbtCelsius = bbtC,
                        source = "Manual Entry"
                    )
                )
            )
            hcMessageFlow.value = "Saved today's wellness snapshot."
        }
    }

    fun grantAiConsentAndGenerate() {
        viewModelScope.launch {
            prefsStore.setAiConsent(true)
            generateAiWellnessInsight()
        }
    }

    fun revokeAiConsent() {
        viewModelScope.launch {
            prefsStore.setAiConsent(false)
            _aiState.value = AiInsightUiState.Idle
        }
    }

    fun generateAiWellnessInsight() {
        val state = dashboardState.value
        if (!state.prefs.aiConsentGranted) return

        viewModelScope.launch {
            _aiState.value = AiInsightUiState.Loading

            val recentLogs = state.logs.take(14)
            val topSymptoms = recentLogs
                .flatMap { it.symptomsCsv.split(",") }
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(4)
                .map { it.key }

            val recentWearables = state.wearableMetrics.take(14)
            val avgSleep = recentWearables.mapNotNull { it.sleepMinutes }.takeIf { it.isNotEmpty() }
                ?.average()?.div(60.0)
            val avgSteps = recentWearables.map { it.steps }.filter { it > 0 }.takeIf { it.isNotEmpty() }
                ?.average()?.toInt()
            val avgHr = recentWearables.mapNotNull { it.avgHeartRateBpm }.takeIf { it.isNotEmpty() }
                ?.average()?.toInt()

            val hydrationAvgPct = if (recentLogs.isEmpty()) 0 else {
                val goal = state.prefs.waterGoalMl.coerceAtLeast(1)
                ((recentLogs.map { it.waterMl }.average() / goal) * 100).toInt().coerceIn(0, 100)
            }

            val phaseOrWeek = if (state.pregnancyMilestone != null) {
                "Week ${state.pregnancyMilestone.gestationalWeek} (Trimester ${state.pregnancyMilestone.trimester})"
            } else {
                "${state.prediction.phase.label} (Cycle Day ${state.prediction.currentCycleDay})"
            }

            // Aggregate metrics ONLY — never private journal notes or PII
            val summary = AnonymizedWellnessSummary(
                lifeStageLabel = state.prefs.lifeStage.label,
                phaseOrWeekLabel = phaseOrWeek,
                averageCycleDays = if (state.prefs.lifeStage.supportsCyclePrediction) state.prediction.weightedCycleLength else null,
                topSymptomsLast14Days = topSymptoms,
                averageSleepHours = avgSleep,
                averageSteps = avgSteps,
                averageRestingHr = avgHr,
                hydrationAdherencePercent = hydrationAvgPct
            )

            val result = aiRepository.generatePersonalizedInsight(summary) { chars ->
                _aiState.value = AiInsightUiState.Streaming(chars)
            }
            _aiState.value = result.fold(
                onSuccess = { AiInsightUiState.Success(it) },
                onFailure = { AiInsightUiState.Error(it.localizedMessage ?: "Unable to generate insight right now.") }
            )
        }
    }

    fun syncZeroKnowledgeCloudBackup(passphrase: String) {
        val dao = daoFlow.value ?: return
        if (passphrase.length < 8) {
            _cloudSyncState.value = CloudSyncUiState.Error("Passphrase must be at least 8 characters.")
            return
        }
        viewModelScope.launch {
            _cloudSyncState.value = CloudSyncUiState.Syncing
            val prefs = prefsFlow.value
            val repo = ZeroKnowledgeSyncRepository(appContext, cryptoVault, dao)
            val payload = BackupProfilePayload(
                lifeStageName = prefs.lifeStage.name,
                cycleLengthDefault = prefs.cycleLengthDefault,
                periodLengthDefault = prefs.periodLengthDefault,
                pregnancyDueEpochDay = prefs.pregnancyDueEpochDay,
                hidePregnancyContent = prefs.hidePregnancyContent
            )
            val res = withContext(Dispatchers.IO) { repo.syncBidirectional(passphrase, payload) }
            res.onSuccess { summary ->
                prefsStore.setCloudBackupOptIn(optIn = true, passphraseConfigured = true)
                prefsStore.setLastCloudSyncMs(summary.syncedAtMs)
                _cloudSyncState.value = CloudSyncUiState.Success(summary)
            }.onFailure { err ->
                _cloudSyncState.value = CloudSyncUiState.Error(err.localizedMessage ?: "Cloud backup failed.")
            }
        }
    }

    fun generateRecoveryKeySuggestion(): String = cryptoVault.generateHumanReadableRecoveryKey()

    fun exportClinicalPdf(): Result<Intent> {
        val state = dashboardState.value
        return PdfClinicalExporter.exportAndCreateShareIntent(
            context = appContext,
            prefs = state.prefs,
            prediction = state.prediction,
            logs = state.logs
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsStore.setThemeMode(mode) }
    }

    fun setUnitSystem(units: UnitSystem) {
        viewModelScope.launch { prefsStore.setUnitSystem(units) }
    }

    fun setBiometricLock(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setBiometricLock(enabled) }
    }

    fun setDiscreetMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setDiscreetMode(enabled)
            refreshWidget()
        }
    }

    fun setDiscreetIcon(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setDiscreetIcon(enabled)
            DiscreetModeController.setLauncherAlias(appContext, enabled)
        }
    }

    fun updateNotificationPrefs(
        dailyTips: Boolean,
        goalReminders: Boolean,
        medReminders: Boolean,
        contraceptionReminders: Boolean,
        reminderHour: Int,
        medReminderHour: Int
    ) {
        viewModelScope.launch {
            prefsStore.updateNotifications(
                dailyTips, goalReminders, medReminders, contraceptionReminders, reminderHour, medReminderHour
            )
            WellnessNotificationScheduler.reschedule(
                context = appContext,
                dailyTipsEnabled = dailyTips,
                goalRemindersEnabled = goalReminders,
                medReminderEnabled = medReminders,
                contraceptionEnabled = contraceptionReminders,
                tipHour = reminderHour
            )
        }
    }

    fun setCommunityTosAccepted(accepted: Boolean) {
        viewModelScope.launch { prefsStore.setCommunityTosAccepted(accepted) }
    }

    fun wipeAllLocalAndCloudData(alsoDeleteCloud: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                if (alsoDeleteCloud) {
                    val dao = daoFlow.value
                    if (dao != null) {
                        withContext(Dispatchers.IO) {
                            ZeroKnowledgeSyncRepository(appContext, cryptoVault, dao).deleteAllCloudUserData()
                        }
                    }
                    AuthManager.signOut(appContext)
                }
                withContext(Dispatchers.IO) {
                    daoFlow.value?.wipeAllLocalData()
                    cryptoVault.resetLocalKeystoreAndGenerateFreshDbKey()
                }
                prefsStore.resetAllPreferences()
                activeRedFlagsFlow.value = emptyList()
                _aiState.value = AiInsightUiState.Idle
                _cloudSyncState.value = CloudSyncUiState.Idle
            } catch (e: CancellationException) {
                throw e
            } finally {
                onDone()
            }
        }
    }

    private suspend fun refreshWidget() {
        val state = dashboardState.value
        val todayKey = EpochDateUtil.toDateKey(EpochDateUtil.todayEpochDay())
        val todayLog = state.logs.firstOrNull { it.dateKey == todayKey }
        FloraWidgetUpdater.updateFromState(
            context = appContext,
            lifeStage = state.prefs.lifeStage,
            discreetMode = state.prefs.discreetModeEnabled,
            waterMl = todayLog?.waterMl ?: 0,
            waterGoalMl = state.prefs.waterGoalMl,
            loggedToday = todayLog != null
        )
    }
}
