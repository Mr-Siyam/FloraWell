package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.domain.WellnessArticle
import com.example.ui.viewmodel.AiInsightUiState
import kotlinx.coroutines.delay

const val REDUCED_MOVEMENT_ALWAYS_WARNING =
    "If you notice reduced movement at any time, contact your provider now"

@Composable
fun PregnancyToolsCard(
    appointments: List<AppointmentEntity>,
    gestationalWeek: Int?,
    initialKickCount: Int,
    initialContractions: List<ContractionEntry>,
    onSaveKickCount: (kicks: Int, elapsedMinutes: Int) -> Unit,
    onSaveContractions: (List<ContractionEntry>) -> Unit,
    onAddAppointment: (title: String, epochDay: Long, timeLabel: String, notes: String) -> Unit,
    onToggleAppointment: (AppointmentEntity) -> Unit,
    modifier: Modifier = Modifier,
    onSetDueDate: ((Long) -> Unit)? = null
) {
    var kickCount by remember(initialKickCount) { mutableIntStateOf(initialKickCount) }
    var kickSessionStartMs by remember { mutableLongStateOf(0L) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var escalatedAtTwoHours by remember(initialKickCount) { mutableStateOf(false) }
    var kickSessionMessage by remember { mutableStateOf<String?>(null) }

    var contractions by remember(initialContractions) { mutableStateOf(initialContractions) }
    var activeContractionStartMs by remember { mutableLongStateOf(0L) }
    var activeContractionSec by remember { mutableIntStateOf(0) }
    var showAddAppt by remember { mutableStateOf(false) }
    var showSetDueDateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(kickSessionStartMs) {
        if (kickSessionStartMs > 0L) {
            while (true) {
                val nextElapsed = ((System.currentTimeMillis() - kickSessionStartMs) / 1000L).toInt()
                elapsedSec = nextElapsed
                if (!escalatedAtTwoHours && nextElapsed >= 7200 && kickCount < 10 && (gestationalWeek ?: 0) >= 28) {
                    escalatedAtTwoHours = true
                    kickSessionStartMs = 0L
                    onSaveKickCount(kickCount, 120)
                    break
                }
                delay(1000L)
            }
        }
    }

    LaunchedEffect(activeContractionStartMs) {
        if (activeContractionStartMs > 0L) {
            while (true) {
                activeContractionSec = ((System.currentTimeMillis() - activeContractionStartMs) / 1000L).toInt()
                delay(500L)
            }
        }
    }

    val isFiveOneOne = remember(contractions) { CyclePredictionEngine.isFiveOneOnePattern(contractions) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Pregnancy Tools & Appointments", style = MaterialTheme.typography.titleMedium)

            // Kick Counter
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Fetal Kick Counter", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Logged today: $kickCount kicks • Elapsed ${elapsedSec / 60}m ${elapsedSec % 60}s",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (kickCount >= 10) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "10 kicks reached", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (gestationalWeek == null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth().testTag("kick_due_date_missing_prompt")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Due date not set — set due date to enable 28-week kick checks.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                TextButton(
                                    onClick = { showSetDueDateDialog = true },
                                    modifier = Modifier.testTag("kick_set_due_date_button")
                                ) {
                                    Text("Set Due Date")
                                }
                            }
                        }
                    } else if (gestationalWeek < 28) {
                        Text(
                            "Week $gestationalWeek: formal 2-hour kick counting is recommended starting at week 28.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (kickSessionStartMs == 0L) {
                                    kickSessionStartMs = System.currentTimeMillis()
                                    escalatedAtTwoHours = false
                                }
                                kickSessionMessage = null
                                val next = kickCount + 1
                                kickCount = next
                                if (next >= 10) {
                                    kickSessionStartMs = 0L
                                    onSaveKickCount(next, elapsedSec / 60)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("increment_kick_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Text("  Log Kick ($kickCount)")
                        }
                        if (kickCount in 1..9) {
                            OutlinedButton(
                                onClick = {
                                    val elapsedMin = elapsedSec / 60
                                    kickSessionStartMs = 0L
                                    if (elapsedSec < 7200) {
                                        kickSessionMessage = "Keep counting toward 10 kicks over a full 2-hour window. $REDUCED_MOVEMENT_ALWAYS_WARNING."
                                        onSaveKickCount(kickCount, elapsedMin)
                                    } else {
                                        kickSessionMessage = null
                                        onSaveKickCount(kickCount, elapsedMin.coerceAtLeast(120))
                                    }
                                },
                                modifier = Modifier.testTag("finish_kick_session_button")
                            ) {
                                Text("Finish")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                kickCount = 0
                                kickSessionStartMs = 0L
                                elapsedSec = 0
                                escalatedAtTwoHours = false
                                kickSessionMessage = null
                            }
                        ) {
                            Text("Reset")
                        }
                    }
                    kickSessionMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.testTag("kick_counter_early_finish_note")
                        )
                    }
                    Text(
                        text = REDUCED_MOVEMENT_ALWAYS_WARNING,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("kick_always_contact_warning")
                    )
                }
            }

            // Contraction Timer
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isFiveOneOne) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isFiveOneOne) "Contraction Timer • 5-1-1 Pattern Active!" else "5-1-1 Contraction Timer",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isFiveOneOne) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                    )
                    val timingNow = activeContractionStartMs > 0L
                    Text(
                        if (timingNow) "Active contraction: ${activeContractionSec}s"
                        else "${contractions.size} contraction(s) logged today.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (!timingNow) {
                                    activeContractionStartMs = System.currentTimeMillis()
                                    activeContractionSec = 0
                                } else {
                                    val duration = ((System.currentTimeMillis() - activeContractionStartMs) / 1000L).toInt().coerceAtLeast(1)
                                    val updated = contractions + ContractionEntry(activeContractionStartMs, duration)
                                    contractions = updated
                                    activeContractionStartMs = 0L
                                    activeContractionSec = 0
                                    onSaveContractions(updated)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("contraction_timer_button")
                        ) {
                            Icon(if (timingNow) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
                            Text(if (timingNow) "  Stop (${activeContractionSec}s)" else "  Start Contraction")
                        }
                        if (contractions.isNotEmpty() && !timingNow) {
                            OutlinedButton(onClick = {
                                contractions = emptyList()
                                onSaveContractions(emptyList())
                            }) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            // Appointments
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Prenatal Appointments", style = MaterialTheme.typography.titleSmall)
                TextButton(
                    onClick = { showAddAppt = true },
                    modifier = Modifier.testTag("add_appointment_button")
                ) {
                    Text("+ Add Visit")
                }
            }
            if (appointments.isEmpty()) {
                Text(
                    "No visits scheduled yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                appointments.take(4).forEach { appt ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = appt.completed, onCheckedChange = { onToggleAppointment(appt) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(appt.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${EpochDateUtil.formatShortDate(appt.dateEpochDay)} • ${appt.timeLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddAppt) {
        AddAppointmentDialog(
            onDismiss = { showAddAppt = false },
            onSave = { title, daysAhead, time, notes ->
                onAddAppointment(title, EpochDateUtil.todayEpochDay() + daysAhead, time, notes)
                showAddAppt = false
            }
        )
    }

    if (showSetDueDateDialog) {
        SetDueDateDialog(
            onDismiss = { showSetDueDateDialog = false },
            onSaveDueEpochDay = { dueEpoch ->
                onSetDueDate?.invoke(dueEpoch)
                showSetDueDateDialog = false
            }
        )
    }
}

@Composable
fun SetDueDateDialog(
    onDismiss: () -> Unit,
    onSaveDueEpochDay: (Long) -> Unit
) {
    var weeksPregnantInput by remember { mutableStateOf("28") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Pregnancy Due Date") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Enter your current gestational weeks (4–42) to calculate your estimated due date and enable 28-week kick-count milestones.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = weeksPregnantInput,
                    onValueChange = { weeksPregnantInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Current Weeks Pregnant") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("due_date_weeks_input")
                )
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    val weeks = (weeksPregnantInput.toIntOrNull() ?: 28).coerceIn(4, 42)
                    val dueEpoch = EpochDateUtil.todayEpochDay() + (40 - weeks) * 7L
                    onSaveDueEpochDay(dueEpoch)
                },
                modifier = Modifier.testTag("save_due_date_dialog_button")
            ) {
                Text("Save Due Date")
            }
        }
    )
}

@Composable
private fun AddAppointmentDialog(
    onDismiss: () -> Unit,
    onSave: (title: String, daysAhead: Long, timeLabel: String, notes: String) -> Unit
) {
    var title by remember { mutableStateOf("OB / Midwife Checkup") }
    var daysAhead by remember { mutableStateOf("7") }
    var timeLabel by remember { mutableStateOf("10:30 AM") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Prenatal Visit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Visit Title") }, singleLine = true)
                OutlinedTextField(value = daysAhead, onValueChange = { daysAhead = it }, label = { Text("Days From Today") }, singleLine = true)
                OutlinedTextField(value = timeLabel, onValueChange = { timeLabel = it }, label = { Text("Time") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Questions for Clinician") })
            }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = { onSave(title.ifBlank { "Prenatal Visit" }, daysAhead.toLongOrNull() ?: 7L, timeLabel, notes) }
            ) {
                Text("Save Visit")
            }
        }
    )
}

@Composable
fun AiWellnessInsightCard(
    aiConsentGranted: Boolean,
    aiState: AiInsightUiState,
    onRequestConsent: () -> Unit,
    onRefresh: () -> Unit,
    onRevokeConsent: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text("Personalized Wellness Insights", style = MaterialTheme.typography.titleMedium)
                }
                if (aiConsentGranted) {
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_ai_insight_button")) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh AI insights")
                    }
                }
            }

            if (!aiConsentGranted) {
                Text(
                    "Opt in to receive gentle rhythm guidance tailored to aggregate metrics only—private journal notes are never shared.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = onRequestConsent,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("enable_ai_insights_button")
                ) {
                    Text("Enable Anonymized AI Insights")
                }
            } else {
                when (aiState) {
                    AiInsightUiState.Idle -> {
                        Text(
                            "AI insights are ready whenever you want a gentle check-in summary.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onRefresh,
                                modifier = Modifier.testTag("generate_ai_insight_button")
                            ) { Text("Generate Today's Insight") }
                            TextButton(onClick = onRevokeConsent) { Text("Disable") }
                        }
                    }
                    AiInsightUiState.Loading -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.height(20.dp))
                            Text("Preparing personalized guidance...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is AiInsightUiState.Streaming -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.height(20.dp))
                            Text("Composing wellness notes (${aiState.charsReceived} chars)...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is AiInsightUiState.Error -> {
                        Text(aiState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onRefresh) { Text("Retry") }
                            TextButton(onClick = onRevokeConsent) { Text("Turn Off") }
                        }
                    }
                    is AiInsightUiState.Success -> {
                        val card = aiState.card
                        Text(card.headline, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(card.phaseReflection, style = MaterialTheme.typography.bodySmall)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Nourish: ${card.nutritionTip}", style = MaterialTheme.typography.bodySmall)
                                Text("Move: ${card.movementTip}", style = MaterialTheme.typography.bodySmall)
                                Text("Rest: ${card.restTip}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                card.safetyNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onRevokeConsent) { Text("Turn Off") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WellnessArticleReaderSheet(
    article: WellnessArticle,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_wellness_guide),
                contentDescription = article.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(18.dp))
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    "${article.category} • ${article.readMinutes} min read",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Text(article.title, style = MaterialTheme.typography.headlineSmall)
            Text(article.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            article.keyPoints.forEach { pt ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text(
                        "• $pt",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Done Reading") }
        }
    }
}
