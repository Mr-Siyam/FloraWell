package com.example.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.MainActivity
import com.example.domain.LifeStage
import com.example.domain.UnitFormatters
import com.example.domain.UnitSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object FloraWidgetUpdater {
    private const val PREFS = "florawell_widget_summary"
    private const val KEY_TITLE = "widget_title"
    private const val KEY_SUBTITLE = "widget_subtitle"
    private const val KEY_HYDRATION = "widget_hydration"

    private val updateMutex = Mutex()

    suspend fun updateFromState(
        context: Context,
        lifeStage: LifeStage,
        discreetMode: Boolean,
        unitSystem: UnitSystem = UnitSystem.METRIC,
        waterMl: Int,
        waterGoalMl: Int,
        loggedToday: Boolean
    ) {
        updateMutex.withLock {
            val title = if (discreetMode) "Daily Notes" else "FloraWell"
            val subtitle = when {
                discreetMode -> if (loggedToday) "Today's check-in complete" else "Tap to add today's note"
                lifeStage.isPregnancyStage -> "Pregnancy Care · ${if (loggedToday) "Logged today" else "Log check-in"}"
                else -> "${lifeStage.label} · ${if (loggedToday) "Logged today" else "Tap to log"}"
            }
            val hydration = if (discreetMode) {
                "Habit Progress: ${(waterMl * 100 / waterGoalMl.coerceAtLeast(1)).coerceIn(0, 100)}%"
            } else {
                val intakeStr = UnitFormatters.formatWater(waterMl, unitSystem)
                val goalStr = UnitFormatters.formatWater(waterGoalMl, unitSystem)
                "Hydration: $intakeStr / $goalStr"
            }

            withContext(Dispatchers.IO) {
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_TITLE, title)
                    .putString(KEY_SUBTITLE, subtitle)
                    .putString(KEY_HYDRATION, hydration)
                    .commit()
            }

            FloraWidget().updateAll(context.applicationContext)
        }
    }

    fun readSummary(context: Context): Triple<String, String, String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Triple(
            prefs.getString(KEY_TITLE, "FloraWell") ?: "FloraWell",
            prefs.getString(KEY_SUBTITLE, "Tap to log today's check-in") ?: "Tap to log today's check-in",
            prefs.getString(KEY_HYDRATION, "Hydration: 0 ml / 2000 ml") ?: "Hydration: 0 ml / 2000 ml"
        )
    }
}

class FloraWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (title, subtitle, hydration) = FloraWidgetUpdater.readSummary(context)
        provideContent {
            FloraWidgetContent(title = title, subtitle = subtitle, hydration = hydration)
        }
    }
}

@Composable
private fun FloraWidgetContent(title: String, subtitle: String, hydration: String) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(Color(0xFFFAF6F0))
            .padding(14.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = title,
                style = TextStyle(
                    color = ColorProvider(Color(0xFF3A5A40)),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        Text(
            text = subtitle,
            style = TextStyle(
                color = ColorProvider(Color(0xFF1F2421)),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = hydration,
            style = TextStyle(
                color = ColorProvider(Color(0xFF556058)),
                fontSize = 12.sp
            )
        )
    }
}

class FloraWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FloraWidget()
}
