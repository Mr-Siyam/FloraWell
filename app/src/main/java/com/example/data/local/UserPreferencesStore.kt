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
    val waterGoalMl: Int = 2000
)

class UserPreferencesStore(private val context: Context) {

    private val dataStore = context.applicationContext.floraPrefsDataStore

    val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            gdprConsentAcceptedAt = prefs[Keys.GDPR_CONSENT_AT] ?: 0L,
            usHealthConsentAcceptedAt = prefs[Keys.US_HEALTH_CONSENT_AT] ?: 0L,
            aiConsentGranted = prefs[Keys.AI_CONSENT_GRANTED] ?: false,
            communityTosAccepted = prefs[Keys.COMMUNITY_TOS_ACCEPTED] ?: false,
            lifeStage = enumValues<LifeStage>().firstOrNull { it.name == prefs[Keys.LIFE_STAGE] } ?: LifeStage.REGULAR_CYCLE,
            cycleLengthDefault = prefs[Keys.CYCLE_LENGTH_DEFAULT] ?: 28,
            periodLengthDefault = prefs[Keys.PERIOD_LENGTH_DEFAULT] ?: 5,
            pregnancyLmpEpochDay = prefs[Keys.PREGNANCY_LMP_EPOCH_DAY],
            pregnancyDueEpochDay = prefs[Keys.PREGNANCY_DUE_EPOCH_DAY],
            hidePregnancyContent = prefs[Keys.HIDE_PREGNANCY_CONTENT] ?: false,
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
            waterGoalMl = prefs[Keys.WATER_GOAL_ML] ?: 2000
        )
    }

    suspend fun completeOnboarding(
        lifeStage: LifeStage,
        cycleLength: Int,
        periodLength: Int,
        pregnancyDueEpochDay: Long?,
        unitSystem: UnitSystem,
        biometricLock: Boolean,
        dailyTips: Boolean,
        goalReminders: Boolean
    ) {
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = true
            prefs[Keys.GDPR_CONSENT_AT] = now
            prefs[Keys.US_HEALTH_CONSENT_AT] = now
            prefs[Keys.LIFE_STAGE] = lifeStage.name
            prefs[Keys.CYCLE_LENGTH_DEFAULT] = cycleLength.coerceIn(21, 55)
            prefs[Keys.PERIOD_LENGTH_DEFAULT] = periodLength.coerceIn(2, 10)
            if (pregnancyDueEpochDay != null) {
                prefs[Keys.PREGNANCY_DUE_EPOCH_DAY] = pregnancyDueEpochDay
                prefs[Keys.PREGNANCY_LMP_EPOCH_DAY] = pregnancyDueEpochDay - 280L
            }
            prefs[Keys.UNIT_SYSTEM] = unitSystem.name
            prefs[Keys.BIOMETRIC_LOCK] = biometricLock
            prefs[Keys.DAILY_TIPS_ENABLED] = dailyTips
            prefs[Keys.GOAL_REMINDERS_ENABLED] = goalReminders
        }
    }

    suspend fun setLifeStage(stage: LifeStage, hidePregnancy: Boolean? = null) {
        dataStore.edit { prefs ->
            prefs[Keys.LIFE_STAGE] = stage.name
            if (hidePregnancy != null) prefs[Keys.HIDE_PREGNANCY_CONTENT] = hidePregnancy
        }
    }

    suspend fun setPregnancyDates(dueEpochDay: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.PREGNANCY_DUE_EPOCH_DAY] = dueEpochDay
            prefs[Keys.PREGNANCY_LMP_EPOCH_DAY] = dueEpochDay - 280L
            prefs[Keys.HIDE_PREGNANCY_CONTENT] = false
        }
    }

    suspend fun clearPregnancyDates(hidePregnancyContent: Boolean) {
        dataStore.edit { prefs ->
            prefs.remove(Keys.PREGNANCY_DUE_EPOCH_DAY)
            prefs.remove(Keys.PREGNANCY_LMP_EPOCH_DAY)
            prefs[Keys.HIDE_PREGNANCY_CONTENT] = hidePregnancyContent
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

    suspend fun setAiConsent(granted: Boolean) {
        dataStore.edit { it[Keys.AI_CONSENT_GRANTED] = granted }
    }

    suspend fun setCommunityTosAccepted(accepted: Boolean) {
        dataStore.edit { it[Keys.COMMUNITY_TOS_ACCEPTED] = accepted }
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

    suspend fun resetAllPreferences() {
        dataStore.edit { it.clear() }
    }

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val GDPR_CONSENT_AT = longPreferencesKey("gdpr_consent_at")
        val US_HEALTH_CONSENT_AT = longPreferencesKey("us_health_consent_at")
        val AI_CONSENT_GRANTED = booleanPreferencesKey("ai_consent_granted")
        val COMMUNITY_TOS_ACCEPTED = booleanPreferencesKey("community_tos_accepted")
        val LIFE_STAGE = stringPreferencesKey("life_stage")
        val CYCLE_LENGTH_DEFAULT = intPreferencesKey("cycle_length_default")
        val PERIOD_LENGTH_DEFAULT = intPreferencesKey("period_length_default")
        val PREGNANCY_LMP_EPOCH_DAY = longPreferencesKey("pregnancy_lmp_epoch_day")
        val PREGNANCY_DUE_EPOCH_DAY = longPreferencesKey("pregnancy_due_epoch_day")
        val HIDE_PREGNANCY_CONTENT = booleanPreferencesKey("hide_pregnancy_content")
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
    }
}
