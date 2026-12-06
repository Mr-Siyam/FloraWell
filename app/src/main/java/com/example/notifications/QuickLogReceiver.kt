package com.example.notifications

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.data.local.CycleStartEntity
import com.example.data.local.HealthDatabase
import com.example.data.local.HealthLogEntity
import com.example.data.local.UserPreferencesStore
import com.example.domain.EpochDateUtil
import com.example.domain.FlowLevel
import com.example.domain.LifeStage
import com.example.security.CryptoVault
import com.example.security.VaultKeyStatus
import com.example.widget.FloraWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class QuickLogReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = UserPreferencesStore(context).preferencesFlow.first()
                val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                val isDeviceLocked = keyguard?.isKeyguardLocked == true
                if (isDeviceLocked && (prefs.biometricLockEnabled || prefs.discreetModeEnabled)) {
                    // Require device unlock before mutating encrypted health logs
                    val unlockIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    runCatching { context.startActivity(unlockIntent) }
                    return@launch
                }

                val vault = CryptoVault(context)
                val (passphrase, status) = vault.getOrCreateDatabasePassphrase()
                if (passphrase == null || status != VaultKeyStatus.READY) {
                    return@launch
                }
                val db = HealthDatabase.getInstance(context, passphrase)
                val dao = db.healthDao()
                val profile = dao.getProfile()
                val lifeStage = enumValues<LifeStage>()
                    .firstOrNull { it.name == profile?.lifeStage }
                    ?: LifeStage.REGULAR_CYCLE

                val today = EpochDateUtil.todayEpochDay()
                val dateKey = EpochDateUtil.toDateKey(today)
                val existing = dao.getLogByDateIncludingDeleted(dateKey)
                val now = System.currentTimeMillis()

                val updated = when (intent.action) {
                    ACTION_LOG_WATER -> {
                        (existing ?: HealthLogEntity(
                            dateKey = dateKey,
                            epochDay = today,
                            lifeStage = lifeStage.name
                        )).let {
                            it.copy(
                                waterMl = (it.waterMl + 250).coerceAtMost(5000),
                                deletedAt = null,
                                updatedAt = now,
                                syncDirty = true
                            )
                        }
                    }
                    ACTION_LOG_MED -> {
                        (existing ?: HealthLogEntity(
                            dateKey = dateKey,
                            epochDay = today,
                            lifeStage = lifeStage.name
                        )).let {
                            it.copy(
                                medicationTaken = true,
                                contraceptionTaken = prefs.contraceptionReminderEnabled || it.contraceptionTaken,
                                deletedAt = null,
                                updatedAt = now,
                                syncDirty = true
                            )
                        }
                    }
                    ACTION_LOG_FLOW -> {
                        val currentFlow = existing?.flowLevel ?: FlowLevel.NONE.name
                        val nextFlow = if (currentFlow == FlowLevel.NONE.name) FlowLevel.MEDIUM.name else currentFlow
                        if (!lifeStage.isPregnancyStage) {
                            val existingStarts = dao.observeActiveCycleStarts().first()
                            val hasRecentStart = existingStarts.any { abs(it.startEpochDay - today) <= 10 }
                            if (!hasRecentStart) {
                                dao.upsertCycleStart(
                                    CycleStartEntity(
                                        id = "cyc_${dateKey.replace("-", "_")}",
                                        startEpochDay = today,
                                        periodDays = prefs.periodLengthDefault
                                    )
                                )
                            }
                        }
                        (existing ?: HealthLogEntity(
                            dateKey = dateKey,
                            epochDay = today,
                            lifeStage = lifeStage.name
                        )).let {
                            it.copy(
                                flowLevel = nextFlow,
                                deletedAt = null,
                                updatedAt = now,
                                syncDirty = true
                            )
                        }
                    }
                    else -> null
                }

                if (updated != null) {
                    dao.upsertLog(updated)
                    FloraWidgetUpdater.updateFromState(
                        context = context,
                        lifeStage = lifeStage,
                        discreetMode = prefs.discreetModeEnabled,
                        unitSystem = prefs.unitSystem,
                        waterMl = updated.waterMl,
                        waterGoalMl = prefs.waterGoalMl,
                        loggedToday = true
                    )
                    NotificationManagerCompat.from(context).cancel(2002)
                    NotificationManagerCompat.from(context).cancel(2003)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Quick log action failed: ${e::class.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "QuickLogReceiver"
        const val ACTION_LOG_WATER = "com.example.action.QUICK_LOG_WATER"
        const val ACTION_LOG_MED = "com.example.action.QUICK_LOG_MED"
        const val ACTION_LOG_FLOW = "com.example.action.QUICK_LOG_FLOW"
    }
}
