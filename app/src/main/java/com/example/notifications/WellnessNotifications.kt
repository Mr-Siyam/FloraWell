package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.UserPreferencesStore
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

object WellnessNotificationScheduler {
    const val CHANNEL_TIPS = "florawell_daily_tips"
    const val CHANNEL_GOALS = "florawell_daily_goals"
    private const val WORK_TIPS = "florawell_daily_tip_work"
    private const val WORK_GOALS = "florawell_daily_goal_work"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val tipsChannel = NotificationChannel(
                CHANNEL_TIPS,
                context.getString(R.string.notification_channel_tips_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_tips_desc)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            val goalsChannel = NotificationChannel(
                CHANNEL_GOALS,
                context.getString(R.string.notification_channel_goals_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_goals_desc)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(tipsChannel)
            manager.createNotificationChannel(goalsChannel)
        }
    }

    fun reschedule(
        context: Context,
        dailyTipsEnabled: Boolean,
        goalRemindersEnabled: Boolean,
        medReminderEnabled: Boolean,
        contraceptionEnabled: Boolean,
        tipHour: Int
    ) {
        ensureChannels(context)
        val wm = WorkManager.getInstance(context)

        if (dailyTipsEnabled) {
            val delayMin = minutesUntilHour(tipHour)
            val request = PeriodicWorkRequestBuilder<DailyTipWorker>(24, TimeUnit.HOURS, 30, TimeUnit.MINUTES)
                .setInitialDelay(delayMin, TimeUnit.MINUTES)
                .build()
            wm.enqueueUniquePeriodicWork(WORK_TIPS, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            wm.cancelUniqueWork(WORK_TIPS)
        }

        if (goalRemindersEnabled || medReminderEnabled || contraceptionEnabled) {
            val delayMin = minutesUntilHour((tipHour + 10).coerceAtMost(21))
            val request = PeriodicWorkRequestBuilder<DailyGoalReminderWorker>(24, TimeUnit.HOURS, 30, TimeUnit.MINUTES)
                .setInitialDelay(delayMin, TimeUnit.MINUTES)
                .build()
            wm.enqueueUniquePeriodicWork(WORK_GOALS, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            wm.cancelUniqueWork(WORK_GOALS)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    }

    private fun minutesUntilHour(targetHour: Int): Long {
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, targetHour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        return ((next.timeInMillis - now.timeInMillis) / 60_000L).coerceAtLeast(15L)
    }
}

class DailyTipWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!WellnessNotificationScheduler.hasNotificationPermission(applicationContext)) {
            return Result.success()
        }
        val prefs = UserPreferencesStore(applicationContext).preferencesFlow.first()
        if (!prefs.dailyTipsEnabled) return Result.success()

        WellnessNotificationScheduler.ensureChannels(applicationContext)

        val openIntent = PendingIntent.getActivity(
            applicationContext,
            1001,
            Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Lock-screen safe, generic phrasing; even more neutral in Discreet Mode
        val title = if (prefs.discreetModeEnabled) "Daily Notes Update" else "Daily Wellness Check-In"
        val body = if (prefs.discreetModeEnabled) {
            "Your daily reflection note is ready to review."
        } else if (prefs.hidePregnancyContent) {
            "Take a mindful moment to log hydration, sleep, and daily energy."
        } else {
            "Gentle reminder to log today's check-in and view your wellness note."
        }

        val notification = NotificationCompat.Builder(applicationContext, WellnessNotificationScheduler.CHANNEL_TIPS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(applicationContext, WellnessNotificationScheduler.CHANNEL_TIPS)
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle("Daily Notes")
                    .setContentText("New update available")
                    .build()
            )
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(2001, notification)
        return Result.success()
    }
}

class DailyGoalReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!WellnessNotificationScheduler.hasNotificationPermission(applicationContext)) {
            return Result.success()
        }
        val prefs = UserPreferencesStore(applicationContext).preferencesFlow.first()
        if (!prefs.goalRemindersEnabled && !prefs.medReminderEnabled && !prefs.contraceptionReminderEnabled) {
            return Result.success()
        }

        WellnessNotificationScheduler.ensureChannels(applicationContext)

        val openIntent = PendingIntent.getActivity(
            applicationContext,
            1002,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val waterPending = PendingIntent.getBroadcast(
            applicationContext,
            1003,
            Intent(applicationContext, QuickLogReceiver::class.java).apply {
                action = QuickLogReceiver.ACTION_LOG_WATER
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val medPending = PendingIntent.getBroadcast(
            applicationContext,
            1004,
            Intent(applicationContext, QuickLogReceiver::class.java).apply {
                action = QuickLogReceiver.ACTION_LOG_MED
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (prefs.discreetModeEnabled) "Daily Habit Reminder" else "Evening Routine Check-In"
        val body = if (prefs.discreetModeEnabled) {
            "Tap an action below to update today's log."
        } else {
            "Stay hydrated and mark today's supplement or evening check-in."
        }

        val builder = NotificationCompat.Builder(applicationContext, WellnessNotificationScheduler.CHANNEL_GOALS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(applicationContext, WellnessNotificationScheduler.CHANNEL_GOALS)
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle("Daily Notes")
                    .setContentText("Routine reminder")
                    .build()
            )
            .setContentIntent(openIntent)
            .addAction(0, "+250ml Water", waterPending)
            .setAutoCancel(true)

        if (prefs.medReminderEnabled || prefs.contraceptionReminderEnabled) {
            builder.addAction(0, "Mark Routine Done", medPending)
        }

        NotificationManagerCompat.from(applicationContext).notify(2002, builder.build())
        return Result.success()
    }
}
