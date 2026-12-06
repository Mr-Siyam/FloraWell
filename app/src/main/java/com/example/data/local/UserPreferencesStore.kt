package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.LifeStage
import com.example.domain.ThemeMode
import com.example.domain.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.floraPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "florawell_settings")

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val gdprConsentAcceptedAt: Long = 0L,
    val usHealthConsentAcceptedAt: Long = 0L,
    val aiConsentGranted: Boolean = false,
    val communityTosAccepted: Boolean = false,
    val lifeStage: LifeStage = LifeStage.REGULAR_CYCLE,
    val cycleLengthDefault: Int = 28,
    val periodLengthDefault: Int = 5,
    val pregnancyLmpEpochDay: Long? = null,
    val pregnancyDueEpochDay: Long? = null,
    val hidePregnancyContent: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val use24HourClock: Boolean = false,
    val biometricLockEnabled: Boolean = false,
    val discreetModeEnabled: Boolean = false,
    val discreetIconEnabled: Boolean = false,
    val cloudBackupOptIn: Boolean = false,
    val recoveryPassphraseConfigured: Boolean = false,
    val lastCloudSyncMs: Long = 0L,
    val dailyTipsEnabled: Boolean = true,
    val goalRemindersEnabled: Boolean = true,
    val medReminderEnabled: Boolean = false,
    val contraceptionReminderEnabled: Boolean = false,
    val reminderHour: Int = 9,
    val medReminderHour: Int = 20,
    val waterGoalMl: Int = 2000,
    val aiQuotaDateKey: String = "",
    val aiDailyCount: Int = 0,
    val aiLastRequestMs: Long = 0L,
    val emergencyCountryOverride: String = ""
)

/**
 * Stores non-sensitive UI and scheduling settings in DataStore while migrating and clearing any
 * reproductive stage, pregnancy dates, hidePregnancy flags, or consent timestamps into encrypted
 * Room [ProfileEntity].
 */
class UserPreferencesStore(private val context: Context) {

    private val dataStore = context.applicationContext.floraPrefsDataStore

    val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            cycleLengthDefault = prefs[Keys.CYCLE_LENGTH_DEFAULT] ?: 28,
            periodLengthDefault = prefs[Keys.PERIOD_LENGTH_DEFAULT] ?: 5,
            themeMode = enumValues<ThemeMode>().firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.SYSTEM,
            unitSystem = enumValues<UnitSystem>().firstOrNull { it.name == prefs[Keys.UNIT_SYSTEM] } ?: UnitSystem.METRIC,
            use24HourClock = prefs[Keys.USE_24H_CLOCK] ?: false,
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            discreetModeEnabled = prefs[Keys.DISCREET_MODE] ?: false,
            discreetIconEnabled = prefs[Keys.DISCREET_ICON] ?: false,
            cloudBackupOptIn = prefs[Keys.CLOUD_BACKUP_OPT_IN] ?: false,
            recoveryPassphraseConfigured = prefs[Keys.RECOVERY_CONFIGURED] ?: false,
            lastCloudSyncMs = prefs[Keys.LAST_CLOUD_SYNC_MS] ?: 0L,
            dailyTipsEnabled = prefs[Keys.DAILY_TIPS_ENABLED] ?: true,
            goalRemindersEnabled = prefs[Keys.GOAL_REMINDERS_ENABLED] ?: true,
            medReminderEnabled = prefs[Keys.MED_REMINDER_ENABLED] ?: false,
            contraceptionReminderEnabled = prefs[Keys.CONTRACEPTION_REMINDER_ENABLED] ?: false,
            reminderHour = prefs[Keys.REMINDER_HOUR] ?: 9,
            medReminderHour = prefs[Keys.MED_REMINDER_HOUR] ?: 20,
            waterGoalMl = prefs[Keys.WATER_GOAL_ML] ?: 2000,
            aiQuotaDateKey = prefs[Keys.AI_QUOTA_DATE_KEY] ?: "",
            aiDailyCount = prefs[Keys.AI_DAILY_COUNT] ?: 0,
            aiLastRequestMs = prefs[Keys.AI_LAST_REQUEST_MS] ?: 0L,
            emergencyCountryOverride = prefs[Keys.EMERGENCY_COUNTRY_OVERRIDE] ?: ""
        )
    }

    /**
     * Idempotent migration moving sensitive profile fields out of unencrypted DataStore into
     * SQLCipher-encrypted [ProfileEntity]. DataStore legacy keys are scrubbed ONLY AFTER the
     * Room write is verified by an immediate read-back of [ProfileEntity].
     */
    suspend fun migrateSensitiveProfileToRoomIfNeeded(dao: HealthDao): Boolean {
        val snapshot = dataStore.data.first()
        val hasLegacyKeys = LegacySensitiveKeys.ALL.any { snapshot.contains(it) }
        val existingProfile = dao.getProfile()

        if (hasLegacyKeys) {
            val expectedProfile = ProfileEntity(
                id = 1,
                onboardingCompleted = snapshot[LegacySensitiveKeys.ONBOARDING_COMPLETED]
                    ?: existingProfile?.onboardingCompleted ?: false,
                lifeStage = snapshot[LegacySensitiveKeys.LIFE_STAGE]
                    ?: existingProfile?.lifeStage ?: LifeStage.REGULAR_CYCLE.name,
                pregnancyLmpEpochDay = snapshot[LegacySensitiveKeys.PREGNANCY_LMP_EPOCH_DAY]
                    ?: existingProfile?.pregnancyLmpEpochDay,
                pregnancyDueEpochDay = snapshot[LegacySensitiveKeys.PREGNANCY_DUE_EPOCH_DAY]
                    ?: existingProfile?.pregnancyDueEpochDay,
                hidePregnancyContent = snapshot[LegacySensitiveKeys.HIDE_PREGNANCY_CONTENT]
                    ?: existingProfile?.hidePregnancyContent ?: false,
                gdprConsentAcceptedAt = snapshot[LegacySensitiveKeys.GDPR_CONSENT_AT]
                    ?: existingProfile?.gdprConsentAcceptedAt ?: 0L,
                usHealthConsentAcceptedAt = snapshot[LegacySensitiveKeys.US_HEALTH_CONSENT_AT]
                    ?: existingProfile?.usHealthConsentAcceptedAt ?: 0L,
                aiConsentGranted = snapshot[LegacySensitiveKeys.AI_CONSENT_GRANTED]
                    ?: existingProfile?.aiConsentGranted ?: false,
                communityTosAccepted = snapshot[LegacySensitiveKeys.COMMUNITY_TOS_ACCEPTED]
                    ?: existingProfile?.communityTosAccepted ?: false,
                updatedAt = System.currentTimeMillis()
            )
            dao.upsertProfile(expectedProfile)
            val readBack = dao.getProfile()
            val verified = readBack != null &&
                readBack.id == expectedProfile.id &&
                readBack.onboardingCompleted == expectedProfile.onboardingCompleted &&
                readBack.lifeStage == expectedProfile.lifeStage &&
                readBack.pregnancyLmpEpochDay == expectedProfile.pregnancyLmpEpochDay &&
                readBack.pregnancyDueEpochDay == expectedProfile.pregnancyDueEpochDay &&
                readBack.hidePregnancyContent == expectedProfile.hidePregnancyContent &&
                readBack.gdprConsentAcceptedAt == expectedProfile.gdprConsentAcceptedAt &&
                readBack.usHealthConsentAcceptedAt == expectedProfile.usHealthConsentAcceptedAt &&
                readBack.aiConsentGranted == expectedProfile.aiConsentGranted &&
                readBack.communityTosAccepted == expectedProfile.communityTosAccepted

            if (!verified) {
                return false
            }

            dataStore.edit { mutable ->
                LegacySensitiveKeys.ALL.forEach { mutable.remove(it) }
            }
            return true
        } else if (existingProfile == null) {
            dao.upsertProfile(ProfileEntity(id = 1))
        }
        return true
    }

    internal suspend fun seedLegacySensitiveKeysForTest(
        onboardingCompleted: Boolean,
        lifeStage: String,
        pregnancyLmpEpochDay: Long?,
        pregnancyDueEpochDay: Long?,
        hidePregnancyContent: Boolean,
        gdprConsentAt: Long,
        usHealthConsentAt: Long,
        aiConsentGranted: Boolean,
        communityTosAccepted: Boolean
    ) {
        dataStore.edit { mutable ->
            mutable[LegacySensitiveKeys.ONBOARDING_COMPLETED] = onboardingCompleted
            mutable[LegacySensitiveKeys.LIFE_STAGE] = lifeStage
            if (pregnancyLmpEpochDay != null) {
                mutable[LegacySensitiveKeys.PREGNANCY_LMP_EPOCH_DAY] = pregnancyLmpEpochDay
            }
            if (pregnancyDueEpochDay != null) {
                mutable[LegacySensitiveKeys.PREGNANCY_DUE_EPOCH_DAY] = pregnancyDueEpochDay
            }
            mutable[LegacySensitiveKeys.HIDE_PREGNANCY_CONTENT] = hidePregnancyContent
            mutable[LegacySensitiveKeys.GDPR_CONSENT_AT] = gdprConsentAt
            mutable[LegacySensitiveKeys.US_HEALTH_CONSENT_AT] = usHealthConsentAt
            mutable[LegacySensitiveKeys.AI_CONSENT_GRANTED] = aiConsentGranted
            mutable[LegacySensitiveKeys.COMMUNITY_TOS_ACCEPTED] = communityTosAccepted
        }
    }

    internal suspend fun hasAnyLegacySensitiveKeysForTest(): Boolean {
        val snapshot = dataStore.data.first()
        return LegacySensitiveKeys.ALL.any { snapshot.contains(it) }
    }

    suspend fun saveNonSensitiveOnboardingSettings(
        cycleLength: Int,
        periodLength: Int,
        unitSystem: UnitSystem,
        biometricLock: Boolean,
        dailyTips: Boolean,
        goalReminders: Boolean
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.CYCLE_LENGTH_DEFAULT] = cycleLength.coerceIn(21, 55)
            prefs[Keys.PERIOD_LENGTH_DEFAULT] = periodLength.coerceIn(2, 10)
            prefs[Keys.UNIT_SYSTEM] = unitSystem.name
            prefs[Keys.BIOMETRIC_LOCK] = biometricLock
            prefs[Keys.DAILY_TIPS_ENABLED] = dailyTips
            prefs[Keys.GOAL_REMINDERS_ENABLED] = goalReminders
        }
    }

    suspend fun setCycleAndPeriodDefaults(cycleLength: Int, periodLength: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.CYCLE_LENGTH_DEFAULT] = cycleLength.coerceIn(21, 55)
            prefs[Keys.PERIOD_LENGTH_DEFAULT] = periodLength.coerceIn(2, 10)
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setUnitSystem(units: UnitSystem) {
        dataStore.edit { it[Keys.UNIT_SYSTEM] = units.name }
    }

    suspend fun setUse24HourClock(use24h: Boolean) {
        dataStore.edit { it[Keys.USE_24H_CLOCK] = use24h }
    }

    suspend fun setBiometricLock(enabled: Boolean) {
        dataStore.edit { it[Keys.BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setDiscreetMode(enabled: Boolean) {
        dataStore.edit { it[Keys.DISCREET_MODE] = enabled }
    }

    suspend fun setDiscreetIcon(enabled: Boolean) {
        dataStore.edit { it[Keys.DISCREET_ICON] = enabled }
    }

    suspend fun setCloudBackupOptIn(optIn: Boolean, passphraseConfigured: Boolean? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.CLOUD_BACKUP_OPT_IN] = optIn
            if (passphraseConfigured != null) {
                prefs[Keys.RECOVERY_CONFIGURED] = passphraseConfigured
            }
        }
    }

    suspend fun setLastCloudSyncMs(timestampMs: Long) {
        dataStore.edit { it[Keys.LAST_CLOUD_SYNC_MS] = timestampMs }
    }

    suspend fun updateNotifications(
        dailyTips: Boolean,
        goalReminders: Boolean,
        medReminders: Boolean,
        contraceptionReminders: Boolean,
        reminderHour: Int,
        medReminderHour: Int
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.DAILY_TIPS_ENABLED] = dailyTips
            prefs[Keys.GOAL_REMINDERS_ENABLED] = goalReminders
            prefs[Keys.MED_REMINDER_ENABLED] = medReminders
            prefs[Keys.CONTRACEPTION_REMINDER_ENABLED] = contraceptionReminders
            prefs[Keys.REMINDER_HOUR] = reminderHour.coerceIn(6, 22)
            prefs[Keys.MED_REMINDER_HOUR] = medReminderHour.coerceIn(6, 23)
        }
    }

    suspend fun setWaterGoalMl(goalMl: Int) {
        dataStore.edit { it[Keys.WATER_GOAL_ML] = goalMl.coerceIn(1000, 4000) }
    }

    suspend fun recordAiGeneration(dateKey: String, newCount: Int, timestampMs: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.AI_QUOTA_DATE_KEY] = dateKey
            prefs[Keys.AI_DAILY_COUNT] = newCount.coerceAtLeast(0)
            prefs[Keys.AI_LAST_REQUEST_MS] = timestampMs
        }
    }

    suspend fun setEmergencyCountryOverride(countryCode: String) {
        dataStore.edit { it[Keys.EMERGENCY_COUNTRY_OVERRIDE] = countryCode.trim().uppercase() }
    }

    suspend fun resetAllPreferences() {
        dataStore.edit { it.clear() }
    }

    private object LegacySensitiveKeys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val GDPR_CONSENT_AT = longPreferencesKey("gdpr_consent_at")
        val US_HEALTH_CONSENT_AT = longPreferencesKey("us_health_consent_at")
        val AI_CONSENT_GRANTED = booleanPreferencesKey("ai_consent_granted")
        val COMMUNITY_TOS_ACCEPTED = booleanPreferencesKey("community_tos_accepted")
        val LIFE_STAGE = stringPreferencesKey("life_stage")
        val PREGNANCY_LMP_EPOCH_DAY = longPreferencesKey("pregnancy_lmp_epoch_day")
        val PREGNANCY_DUE_EPOCH_DAY = longPreferencesKey("pregnancy_due_epoch_day")
        val HIDE_PREGNANCY_CONTENT = booleanPreferencesKey("hide_pregnancy_content")

        val ALL: List<Preferences.Key<*>> = listOf(
            ONBOARDING_COMPLETED,
            GDPR_CONSENT_AT,
            US_HEALTH_CONSENT_AT,
            AI_CONSENT_GRANTED,
            COMMUNITY_TOS_ACCEPTED,
            LIFE_STAGE,
            PREGNANCY_LMP_EPOCH_DAY,
            PREGNANCY_DUE_EPOCH_DAY,
            HIDE_PREGNANCY_CONTENT
        )
    }

    private object Keys {
        val CYCLE_LENGTH_DEFAULT = intPreferencesKey("cycle_length_default")
        val PERIOD_LENGTH_DEFAULT = intPreferencesKey("period_length_default")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val USE_24H_CLOCK = booleanPreferencesKey("use_24h_clock")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val DISCREET_MODE = booleanPreferencesKey("discreet_mode")
        val DISCREET_ICON = booleanPreferencesKey("discreet_icon")
        val CLOUD_BACKUP_OPT_IN = booleanPreferencesKey("cloud_backup_opt_in")
        val RECOVERY_CONFIGURED = booleanPreferencesKey("recovery_configured")
        val LAST_CLOUD_SYNC_MS = longPreferencesKey("last_cloud_sync_ms")
        val DAILY_TIPS_ENABLED = booleanPreferencesKey("daily_tips_enabled")
        val GOAL_REMINDERS_ENABLED = booleanPreferencesKey("goal_reminders_enabled")
        val MED_REMINDER_ENABLED = booleanPreferencesKey("med_reminder_enabled")
        val CONTRACEPTION_REMINDER_ENABLED = booleanPreferencesKey("contraception_reminder_enabled")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val MED_REMINDER_HOUR = intPreferencesKey("med_reminder_hour")
        val WATER_GOAL_ML = intPreferencesKey("water_goal_ml")
        val AI_QUOTA_DATE_KEY = stringPreferencesKey("ai_quota_date_key")
        val AI_DAILY_COUNT = intPreferencesKey("ai_daily_count")
        val AI_LAST_REQUEST_MS = longPreferencesKey("ai_last_request_ms")
        val EMERGENCY_COUNTRY_OVERRIDE = stringPreferencesKey("emergency_country_override")
    }
}
