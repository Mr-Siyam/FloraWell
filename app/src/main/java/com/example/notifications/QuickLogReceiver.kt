package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.data.local.HealthDatabase
import com.example.data.local.HealthLogEntity
import com.example.data.local.UserPreferencesStore
import com.example.domain.EpochDateUtil
import com.example.security.CryptoVault
import com.example.security.VaultKeyStatus
import com.example.widget.FloraWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class QuickLogReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val vault = CryptoVault(context)
                val (passphrase, status) = vault.getOrCreateDatabasePassphrase()
                if (passphrase == null || status != VaultKeyStatus.READY) {
                    return@launch
                }
                val db = HealthDatabase.getInstance(context, passphrase)
                val dao = db.healthDao()
                val prefs = UserPreferencesStore(context).preferencesFlow.first()
                val today = EpochDateUtil.todayEpochDay()
                val dateKey = EpochDateUtil.toDateKey(today)
                val existing = dao.getLogByDateIncludingDeleted(dateKey)
                val now = System.currentTimeMillis()

                val updated = when (intent.action) {
                    ACTION_LOG_WATER -> {
                        (existing ?: HealthLogEntity(
                            dateKey = dateKey,
                            epochDay = today,
                            lifeStage = prefs.lifeStage.name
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
                            lifeStage = prefs.lifeStage.name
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
                    else -> null
                }

                if (updated != null) {
                    dao.upsertLog(updated)
                    FloraWidgetUpdater.updateFromState(
                        context = context,
                        lifeStage = prefs.lifeStage,
                        discreetMode = prefs.discreetModeEnabled,
                        waterMl = updated.waterMl,
                        waterGoalMl = prefs.waterGoalMl,
                        loggedToday = true
                    )
                    NotificationManagerCompat.from(context).cancel(2002)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Quick log action failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "QuickLogReceiver"
        const val ACTION_LOG_WATER = "com.example.action.QUICK_LOG_WATER"
        const val ACTION_LOG_MED = "com.example.action.QUICK_LOG_MED"
    }
}
