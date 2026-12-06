package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.HealthLogEntity
import com.example.domain.CyclePredictionEngine
import com.example.domain.EpochDateUtil
import com.example.domain.FlowLevel
import com.example.domain.UnitFormatters
import com.example.ui.theme.FollicularSage
import com.example.ui.theme.MenstrualCrimson
import com.example.ui.theme.OvulatoryAmber
import com.example.ui.viewmodel.FloraDashboardState

@Composable
fun CalendarScreen(
    state: FloraDashboardState,
    onOpenLoggerForDay: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val today = remember { EpochDateUtil.todayEpochDay() }
    val (initYear, initMonth, _) = remember(today) { EpochDateUtil.fromEpochDay(today) }
    var visibleYear by remember { mutableIntStateOf(initYear) }
    var visibleMonth by remember { mutableIntStateOf(initMonth) }
    var selectedEpochDay by remember { mutableLongStateOf(today) }

    val logsByDay = remember(state.logs) { state.logs.associateBy { it.epochDay } }
    val monthNames = remember {
        arrayOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    }

    val daysInMonth = EpochDateUtil.daysInMonth(visibleYear, visibleMonth)
    val firstDayEpoch = EpochDateUtil.toEpochDay(visibleYear, visibleMonth, 1)
    val leadingBlanks = EpochDateUtil.dayOfWeekIndex(firstDayEpoch)

    val predStart = state.prediction.nextPeriodStartEpochDay
    val predWindowEnd = predStart?.plus((state.prefs.periodLengthDefault - 1).coerceAtLeast(1))
    val ovulationDay = state.prediction.ovulationEstimateEpochDay

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Cycle & Rhythm Calendar", style = MaterialTheme.typography.headlineMedium)

            // Month navigation header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (visibleMonth == 1) {
                        visibleMonth = 12
                        visibleYear -= 1
                    } else {
                        visibleMonth -= 1
                    }
                }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous month")
                }
                Text(
                    "${monthNames[visibleMonth - 1]} $visibleYear",
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = {
                    if (visibleMonth == 12) {
                        visibleMonth = 1
                        visibleYear += 1
                    } else {
                        visibleMonth += 1
                    }
                }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next month")
                }
            }

            // Weekday header
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("S", "M", "T", "W", "T", "F", "S").forEach { d ->
                    Text(
                        d,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Calendar grid
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val totalCells = leadingBlanks + daysInMonth
                    val rows = (totalCells + 6) / 7
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (c in 0..6) {
                                val cellIdx = r * 7 + c
                                val dayNum = cellIdx - leadingBlanks + 1
                                if (dayNum in 1..daysInMonth) {
                                    val cellEpoch = EpochDateUtil.toEpochDay(visibleYear, visibleMonth, dayNum)
                                    val log = logsByDay[cellEpoch]
                                    val hasFlow = log != null && log.flowLevel != FlowLevel.NONE.name
                                    val isPredPeriod = predStart != null && predWindowEnd != null && cellEpoch in predStart..predWindowEnd
                                    val isOvWindow = ovulationDay != null && cellEpoch in (ovulationDay - 2)..(ovulationDay + 1)
                                    val isSelected = cellEpoch == selectedEpochDay
                                    val isToday = cellEpoch == today

                                    val bgColor = when {
                                        hasFlow -> MenstrualCrimson.copy(alpha = 0.22f)
                                        isPredPeriod -> MenstrualCrimson.copy(alpha = 0.10f)
                                        isOvWindow -> OvulatoryAmber.copy(alpha = 0.16f)
                                        else -> Color.Transparent
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(CircleShape)
                                            .background(bgColor)
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                                } else if (isToday) {
                                                    Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                                } else Modifier
                                            )
                                            .clickable { selectedEpochDay = cellEpoch },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                "$dayNum",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal
                                            )
                                            if (log != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (hasFlow) MenstrualCrimson else FollicularSage)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Legend + safety disclaimer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendChip("Logged Flow", MenstrualCrimson.copy(alpha = 0.3f))
                LegendChip("Predicted Period", MenstrualCrimson.copy(alpha = 0.12f))
                if (ovulationDay != null) {
                    LegendChip("Ovulatory Est.", OvulatoryAmber.copy(alpha = 0.25f))
                }
            }

            if (state.prefs.lifeStage.supportsCyclePrediction && predStart != null) {
                val periodSummary = CyclePredictionEngine.formatPeriodEstimateSummary(
                    nextPeriodStartEpochDay = predStart,
                    confidenceRangeDays = state.prediction.confidenceRangeDays,
                    todayEpochDay = today,
                    useShortDate = true
                ) ?: ""
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            periodSummary,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            state.prediction.safetyDisclaimer,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Selected Day Card
            val selectedLog: HealthLogEntity? = logsByDay[selectedEpochDay]
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(EpochDateUtil.formatShortDate(selectedEpochDay), style = MaterialTheme.typography.titleMedium)
                    if (selectedLog == null) {
                        Text(
                            "No check-in recorded for this date yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Flow: ${enumValues<FlowLevel>().firstOrNull { it.name == selectedLog.flowLevel }?.label ?: "None"} • Mood ${selectedLog.moodScore}/5 • Energy ${selectedLog.energyScore}/5",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (selectedLog.symptomsCsv.isNotBlank()) {
                            Text("Symptoms: ${selectedLog.symptomsCsv}", style = MaterialTheme.typography.bodySmall)
                        }
                        selectedLog.bbtCelsius?.let {
                            Text("BBT: ${UnitFormatters.formatTemp(it, state.prefs.unitSystem)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "Water: ${UnitFormatters.formatWater(selectedLog.waterMl, state.prefs.unitSystem)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (selectedLog.privateNote.isNotBlank()) {
                            Text(
                                "Note: ${selectedLog.privateNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = { onOpenLoggerForDay(selectedEpochDay) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("calendar_log_day_button")
                    ) {
                        Icon(Icons.Rounded.EditCalendar, contentDescription = null)
                        Text(if (selectedLog == null) "  Log This Date" else "  Edit Check-In")
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun LegendChip(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
