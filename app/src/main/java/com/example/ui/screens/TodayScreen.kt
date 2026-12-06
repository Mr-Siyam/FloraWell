package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppointmentEntity
import com.example.domain.ContractionEntry
import com.example.domain.CyclePredictionEngine
import com.example.domain.EpochDateUtil
import com.example.domain.FlowLevel
import com.example.domain.LifeStage
import com.example.domain.TestResult
import com.example.domain.UnitFormatters
import com.example.domain.WellnessArticle
import com.example.ui.components.AiWellnessInsightCard
import com.example.ui.components.PregnancyToolsCard
import com.example.ui.components.WellnessArticleReaderSheet
import com.example.ui.viewmodel.AiInsightUiState
import com.example.ui.viewmodel.FloraDashboardState
import kotlinx.serialization.json.Json

@Composable
fun TodayScreen(
    state: FloraDashboardState,
    aiState: AiInsightUiState,
    onOpenLoggerToday: () -> Unit,
    onQuickWater: () -> Unit,
    onSwitchStage: (LifeStage) -> Unit,
    onRequestEndPregnancy: () -> Unit,
    onRequestAiConsent: () -> Unit,
    onRefreshAi: () -> Unit,
    onRevokeAi: () -> Unit,
    onSavePregnancyKicks: (kicks: Int, elapsedMinutes: Int) -> Unit,
    onSavePregnancyContractions: (List<ContractionEntry>) -> Unit,
    onAddAppointment: (title: String, epochDay: Long, timeLabel: String, notes: String) -> Unit,
    onToggleAppointment: (AppointmentEntity) -> Unit,
    modifier: Modifier = Modifier,
    onSetDueDate: ((Long) -> Unit)? = null
) {
    val todayEpoch = remember { EpochDateUtil.todayEpochDay() }
    val todayKey = remember(todayEpoch) { EpochDateUtil.toDateKey(todayEpoch) }
    val todayLog = remember(state.logs, todayKey) { state.logs.firstOrNull { it.dateKey == todayKey } }
    val todayContractions = remember(todayLog) {
        try {
            todayLog?.contractionsJson?.let { Json.decodeFromString<List<ContractionEntry>>(it) } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    var showStageDialog by remember { mutableStateOf(false) }
    var readingArticle by remember { mutableStateOf<WellnessArticle?>(null) }
    var showHeroSetDueDateDialog by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val isWide = maxWidth >= 760.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header + Mode Switcher Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        if (state.prefs.discreetModeEnabled) "Daily Notes" else "FloraWell",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        EpochDateUtil.formatShortDate(todayEpoch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { showStageDialog = true },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("mode_switcher_button")
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null)
                    Text("  ${state.prefs.lifeStage.label}")
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        HeroRhythmCard(
                            state = state,
                            onSwitchToCycle = { onSwitchStage(LifeStage.REGULAR_CYCLE) },
                            onSwitchToPregnancy = { onSwitchStage(LifeStage.PREGNANCY) },
                            onRequestEndPregnancy = onRequestEndPregnancy,
                            onRequestSetDueDate = { showHeroSetDueDateDialog = true }
                        )
                        DailyGoalsCard(
                            waterMl = todayLog?.waterMl ?: 0,
                            waterGoalMl = state.prefs.waterGoalMl,
                            loggedToday = todayLog != null,
                            unitSystem = state.prefs.unitSystem,
                            onQuickWater = onQuickWater,
                            onOpenLoggerToday = onOpenLoggerToday
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (state.prefs.lifeStage.isPregnancyStage) {
                            PregnancyToolsCard(
                                appointments = state.appointments,
                                gestationalWeek = state.pregnancyMilestone?.gestationalWeek,
                                initialKickCount = todayLog?.kickCount ?: 0,
                                initialContractions = todayContractions,
                                onSaveKickCount = onSavePregnancyKicks,
                                onSaveContractions = onSavePregnancyContractions,
                                onAddAppointment = onAddAppointment,
                                onToggleAppointment = onToggleAppointment,
                                onSetDueDate = onSetDueDate
                            )
                        }
                        AiWellnessInsightCard(
                            aiConsentGranted = state.prefs.aiConsentGranted,
                            aiState = aiState,
                            onRequestConsent = onRequestAiConsent,
                            onRefresh = onRefreshAi,
                            onRevokeConsent = onRevokeAi
                        )
                        WellnessLibraryCard(
                            articles = state.wellnessArticles,
                            onSelectArticle = { readingArticle = it }
                        )
                    }
                }
            } else {
                HeroRhythmCard(
                    state = state,
                    onSwitchToCycle = { onSwitchStage(LifeStage.REGULAR_CYCLE) },
                    onSwitchToPregnancy = { onSwitchStage(LifeStage.PREGNANCY) },
                    onRequestEndPregnancy = onRequestEndPregnancy,
                    onRequestSetDueDate = { showHeroSetDueDateDialog = true }
                )
                DailyGoalsCard(
                    waterMl = todayLog?.waterMl ?: 0,
                    waterGoalMl = state.prefs.waterGoalMl,
                    loggedToday = todayLog != null,
                    unitSystem = state.prefs.unitSystem,
                    onQuickWater = onQuickWater,
                    onOpenLoggerToday = onOpenLoggerToday
                )
                if (state.prefs.lifeStage.isPregnancyStage) {
                    PregnancyToolsCard(
                        appointments = state.appointments,
                        gestationalWeek = state.pregnancyMilestone?.gestationalWeek,
                        initialKickCount = todayLog?.kickCount ?: 0,
                        initialContractions = todayContractions,
                        onSaveKickCount = onSavePregnancyKicks,
                        onSaveContractions = onSavePregnancyContractions,
                        onAddAppointment = onAddAppointment,
                        onToggleAppointment = onToggleAppointment,
                        onSetDueDate = onSetDueDate
                    )
                }
                AiWellnessInsightCard(
                    aiConsentGranted = state.prefs.aiConsentGranted,
                    aiState = aiState,
                    onRequestConsent = onRequestAiConsent,
                    onRefresh = onRefreshAi,
                    onRevokeConsent = onRevokeAi
                )
                WellnessLibraryCard(
                    articles = state.wellnessArticles,
                    onSelectArticle = { readingArticle = it }
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showStageDialog) {
        LifeStagePickerDialog(
            currentStage = state.prefs.lifeStage,
            onSelectStage = { stage ->
                showStageDialog = false
                onSwitchStage(stage)
            },
            onEndPregnancy = {
                showStageDialog = false
                onRequestEndPregnancy()
            },
            onDismiss = { showStageDialog = false }
        )
    }

    readingArticle?.let { article ->
        WellnessArticleReaderSheet(
            article = article,
            onDismiss = { readingArticle = null }
        )
    }

    if (showHeroSetDueDateDialog) {
        com.example.ui.components.SetDueDateDialog(
            onDismiss = { showHeroSetDueDateDialog = false },
            onSaveDueEpochDay = { dueEpoch ->
                onSetDueDate?.invoke(dueEpoch)
                showHeroSetDueDateDialog = false
            }
        )
    }
}

@Composable
private fun HeroRhythmCard(
    state: FloraDashboardState,
    onSwitchToCycle: () -> Unit,
    onSwitchToPregnancy: () -> Unit,
    onRequestEndPregnancy: () -> Unit,
    onRequestSetDueDate: () -> Unit = {}
) {
    val isPreg = state.prefs.lifeStage.isPregnancyStage
    val milestone = state.pregnancyMilestone

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
            ) {
                Image(
                    painter = painterResource(
                        id = if (isPreg) R.drawable.img_pregnancy_hero else R.drawable.img_cycle_hero
                    ),
                    contentDescription = if (isPreg) "Pregnancy rhythm banner" else "Cycle rhythm banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp)
                ) {
                    if (isPreg && milestone != null) {
                        Text(
                            "Week ${milestone.gestationalWeek} + ${milestone.gestationalDay}d • Trimester ${milestone.trimester}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White
                        )
                        Text(
                            "Size of a ${milestone.sizeComparison} • ${milestone.daysRemaining} days to go",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    } else if (isPreg) {
                        Text(
                            "Pregnancy Mode • Due Date Needed",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White
                        )
                        Text(
                            "Set your due date to track weekly milestones & kick checks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    } else {
                        Text(
                            if (state.prefs.lifeStage == LifeStage.POSTPARTUM) "Postpartum Care"
                            else "Cycle Day ${state.prediction.currentCycleDay} • ${state.prediction.phase.label}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White
                        )
                        val todayEpochHero = remember { EpochDateUtil.todayEpochDay() }
                        val sub = CyclePredictionEngine.formatPeriodEstimateSummary(
                            nextPeriodStartEpochDay = state.prediction.nextPeriodStartEpochDay,
                            confidenceRangeDays = state.prediction.confidenceRangeDays,
                            todayEpochDay = todayEpochHero,
                            useShortDate = false
                        ) ?: state.prediction.phase.summary
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f))
                    }
                }
            }

            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    when {
                        isPreg && milestone != null -> milestone.developmentNote
                        isPreg -> "Set your estimated due date to unlock trimester tracking and 28-week kick-count milestones."
                        else -> state.prediction.phase.summary
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (isPreg && milestone == null) {
                    OutlinedButton(
                        onClick = onRequestSetDueDate,
                        modifier = Modifier.testTag("hero_set_due_date_button")
                    ) {
                        Text("Set Due Date")
                    }
                }
                if (isPreg && milestone != null) {
                    LinearProgressIndicator(
                        progress = { milestone.progressFraction },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp))
                    )
                }

                // Quick Dual-Mode Pill Switcher (Cycle <-> Pregnancy)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !isPreg,
                        onClick = onSwitchToCycle,
                        label = { Text("Cycle Mode") },
                        modifier = Modifier.testTag("quick_switch_cycle")
                    )
                    FilterChip(
                        selected = isPreg,
                        onClick = onSwitchToPregnancy,
                        label = { Text("Pregnancy Mode") },
                        modifier = Modifier.testTag("quick_switch_pregnancy")
                    )
                    if (isPreg) {
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = onRequestEndPregnancy,
                            modifier = Modifier.testTag("end_pregnancy_button")
                        ) {
                            Text("Update Status")
                        }
                    }
                }

                if (!isPreg) {
                    Text(
                        state.prediction.safetyDisclaimer,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyGoalsCard(
    waterMl: Int,
    waterGoalMl: Int,
    loggedToday: Boolean,
    unitSystem: com.example.domain.UnitSystem,
    onQuickWater: () -> Unit,
    onOpenLoggerToday: () -> Unit
) {
    val progress = (waterMl.toFloat() / waterGoalMl.coerceAtLeast(1)).coerceIn(0f, 1f)
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Today's Goals & Check-In", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (loggedToday) "Logged Today" else "Pending Check-In",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (loggedToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Hydration Goal", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${UnitFormatters.formatWater(waterMl, unitSystem)} / ${UnitFormatters.formatWater(waterGoalMl, unitSystem)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp))
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onQuickWater,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("quick_water_button")
                ) {
                    Icon(Icons.Rounded.LocalDrink, contentDescription = null)
                    Text("  +250 ml")
                }
                Button(
                    onClick = onOpenLoggerToday,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1.2f).height(48.dp).testTag("open_logger_button")
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = null)
                    Text(if (loggedToday) "  Update Log" else "  Log Symptoms")
                }
            }
        }
    }
}

@Composable
private fun WellnessLibraryCard(
    articles: List<WellnessArticle>,
    onSelectArticle: (WellnessArticle) -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Wellness Library (Offline Ready)", style = MaterialTheme.typography.titleMedium)
            articles.forEach { article ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectArticle(article) }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${article.category} • ${article.readMinutes} min",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(article.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            article.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LifeStagePickerDialog(
    currentStage: LifeStage,
    onSelectStage: (LifeStage) -> Unit,
    onEndPregnancy: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Switch Life Stage Mode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Your encrypted history is always preserved when switching between Cycle, PCOS, TTC, Perimenopause, Pregnancy, and Postpartum modes.",
                    style = MaterialTheme.typography.bodySmall
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LifeStage.entries.forEach { stage ->
                        FilterChip(
                            selected = stage == currentStage,
                            onClick = { onSelectStage(stage) },
                            label = { Text(stage.label) }
                        )
                    }
                }
                if (currentStage.isPregnancyStage) {
                    OutlinedButton(onClick = onEndPregnancy, modifier = Modifier.fillMaxWidth()) {
                        Text("Update / End Pregnancy Status")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
