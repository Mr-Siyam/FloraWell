package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CycleStartEntity
import com.example.data.local.HealthLogEntity
import com.example.data.local.WearableMetricEntity
import com.example.domain.EpochDateUtil
import com.example.domain.UnitFormatters
import com.example.domain.UnitSystem
import com.example.ui.theme.FollicularSage
import com.example.ui.theme.MenstrualCrimson
import com.example.ui.theme.OvulatoryAmber
import kotlin.math.roundToInt

enum class TrendsTimeframe(val label: String, val days: Int) {
    D7("7D", 7),
    D30("30D", 30),
    D90("90D", 90),
    M6("6M", 180)
}

@Composable
fun TimeframeSelectorRow(
    selected: TrendsTimeframe,
    onSelect: (TrendsTimeframe) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TrendsTimeframe.entries.forEach { tf ->
            FilterChip(
                selected = tf == selected,
                onClick = { onSelect(tf) },
                label = { Text(tf.label) },
                modifier = Modifier.testTag("timeframe_chip_${tf.name.lowercase()}")
            )
        }
    }
}

@Composable
fun CycleLengthTrendCard(
    cycleStarts: List<CycleStartEntity>,
    weightedLength: Int,
    confidenceRange: Int,
    modifier: Modifier = Modifier
) {
    val lengths = remember(cycleStarts) {
        val sorted = cycleStarts.sortedBy { it.startEpochDay }
        sorted.zipWithNext { a, b ->
            EpochDateUtil.formatMonthDay(b.startEpochDay) to (b.startEpochDay - a.startEpochDay).toInt()
        }.filter { it.second in 15..75 }.takeLast(8)
    }

    var selectedIdx by remember(lengths) { mutableIntStateOf(-1) }
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val outline = MaterialTheme.colorScheme.outlineVariant

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Cycle Length History", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Weighted baseline: $weightedLength d (±$confidenceRange d)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedIdx in lengths.indices) {
                    val item = lengths[selectedIdx]
                    Text(
                        "${item.first}: ${item.second} d",
                        style = MaterialTheme.typography.labelLarge,
                        color = primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (lengths.isEmpty()) {
                EmptyChartBox("Log at least 2 cycle starts to visualize cycle length consistency and variation.")
            } else {
                val minVal = (lengths.minOf { it.second } - 3).coerceAtLeast(15)
                val maxVal = (lengths.maxOf { it.second } + 3).coerceAtLeast(minVal + 8)

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .pointerInput(lengths) {
                            detectTapGestures { offset ->
                                val step = if (lengths.size > 1) size.width / (lengths.size - 1f) else size.width.toFloat()
                                val idx = ((offset.x / step).roundToInt()).coerceIn(0, lengths.lastIndex)
                                selectedIdx = idx
                            }
                        }
                ) {
                    val padX = 20.dp.toPx()
                    val padY = 16.dp.toPx()
                    val chartW = (size.width - padX * 2).coerceAtLeast(1f)
                    val chartH = (size.height - padY * 2).coerceAtLeast(1f)

                    // Reference baseline dashed line
                    val baseFrac = ((weightedLength - minVal).toFloat() / (maxVal - minVal)).coerceIn(0f, 1f)
                    val baseY = padY + chartH * (1f - baseFrac)
                    drawLine(
                        color = outline,
                        start = Offset(padX, baseY),
                        end = Offset(padX + chartW, baseY),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                    )

                    val points = lengths.mapIndexed { idx, (_, days) ->
                        val x = if (lengths.size == 1) padX + chartW / 2f else padX + (idx.toFloat() / (lengths.size - 1)) * chartW
                        val frac = ((days - minVal).toFloat() / (maxVal - minVal)).coerceIn(0f, 1f)
                        val y = padY + chartH * (1f - frac)
                        Offset(x, y)
                    }

                    if (points.size >= 2) {
                        val linePath = Path().apply {
                            moveTo(points.first().x, points.first().y)
                            for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
                        }
                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(points.last().x, padY + chartH)
                            lineTo(points.first().x, padY + chartH)
                            close()
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(primary.copy(alpha = 0.25f), Color.Transparent)
                            )
                        )
                        drawPath(
                            path = linePath,
                            color = primary,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    points.forEachIndexed { idx, pt ->
                        val isSel = idx == selectedIdx
                        drawCircle(
                            color = if (isSel) secondary else primary,
                            radius = if (isSel) 7.dp.toPx() else 4.5.dp.toPx(),
                            center = pt
                        )
                    }
                }
                Text(
                    "Tap any point to inspect exact cycle duration.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun BbtCoverlineChartCard(
    logs: List<HealthLogEntity>,
    wearables: List<WearableMetricEntity>,
    coverlineC: Double?,
    confirmedByBbt: Boolean,
    unitSystem: UnitSystem,
    daysWindow: Int,
    modifier: Modifier = Modifier
) {
    val cutoff = EpochDateUtil.todayEpochDay() - daysWindow
    val points = remember(logs, wearables, cutoff) {
        val merged = mutableMapOf<Long, Double>()
        wearables.forEach { if (it.epochDay >= cutoff && it.bbtCelsius != null) merged[it.epochDay] = it.bbtCelsius }
        logs.forEach { if (it.epochDay >= cutoff && it.bbtCelsius != null) merged[it.epochDay] = it.bbtCelsius }
        merged.entries.sortedBy { it.key }.map { it.key to it.value }
    }

    var selectedIdx by remember(points) { mutableIntStateOf(-1) }
    val primary = MaterialTheme.colorScheme.secondary
    val coverColor = FollicularSage

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Basal Body Temperature (BBT)", style = MaterialTheme.typography.titleMedium)
                    val statusText = when {
                        confirmedByBbt && coverlineC != null ->
                            "3-over-6 thermal shift confirmed above ${UnitFormatters.formatTemp(coverlineC, unitSystem)}"
                        points.isNotEmpty() -> "Tracking morning temps to detect 3-over-6 ovulation shift"
                        else -> "Manual BBT recommended (most wearables omit morning BBT)"
                    }
                    Text(
                        statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (confirmedByBbt) FollicularSage else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedIdx in points.indices) {
                    val (day, tempC) = points[selectedIdx]
                    Text(
                        "${EpochDateUtil.formatMonthDay(day)}: ${UnitFormatters.formatTemp(tempC, unitSystem)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (points.size < 2) {
                EmptyChartBox("Log morning BBT for at least 2 days to trace your thermal curve.")
            } else {
                val minT = (points.minOf { it.second } - 0.25).coerceAtLeast(35.2)
                val maxT = (points.maxOf { it.second } + 0.25).coerceAtLeast(minT + 0.8)

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                val step = size.width / (points.size - 1f).coerceAtLeast(1f)
                                selectedIdx = (offset.x / step).roundToInt().coerceIn(0, points.lastIndex)
                            }
                        }
                ) {
                    val padX = 18.dp.toPx()
                    val padY = 14.dp.toPx()
                    val chartW = (size.width - padX * 2).coerceAtLeast(1f)
                    val chartH = (size.height - padY * 2).coerceAtLeast(1f)

                    coverlineC?.let { cov ->
                        val frac = ((cov - minT) / (maxT - minT)).toFloat().coerceIn(0f, 1f)
                        val y = padY + chartH * (1f - frac)
                        drawLine(
                            color = coverColor,
                            start = Offset(padX, y),
                            end = Offset(padX + chartW, y),
                            strokeWidth = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                        )
                    }

                    val coords = points.mapIndexed { idx, (_, temp) ->
                        val x = padX + (idx.toFloat() / (points.size - 1)) * chartW
                        val frac = ((temp - minT) / (maxT - minT)).toFloat().coerceIn(0f, 1f)
                        val y = padY + chartH * (1f - frac)
                        Offset(x, y)
                    }
                    val path = Path().apply {
                        moveTo(coords.first().x, coords.first().y)
                        for (i in 1 until coords.size) lineTo(coords[i].x, coords[i].y)
                    }
                    drawPath(
                        path = path,
                        color = primary,
                        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                    coords.forEachIndexed { idx, pt ->
                        drawCircle(
                            color = if (idx == selectedIdx) OvulatoryAmber else primary,
                            radius = if (idx == selectedIdx) 6.5.dp.toPx() else 4.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SymptomFrequencyChartCard(
    logs: List<HealthLogEntity>,
    daysWindow: Int,
    modifier: Modifier = Modifier
) {
    val cutoff = EpochDateUtil.todayEpochDay() - daysWindow
    val counts = remember(logs, cutoff) {
        logs.filter { it.epochDay >= cutoff }
            .flatMap { it.symptomsCsv.split(",") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(6)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Symptom Frequency (${daysWindow}d)", style = MaterialTheme.typography.titleMedium)
            if (counts.isEmpty()) {
                EmptyChartBox("No symptoms logged in this timeframe.")
            } else {
                val maxCount = counts.maxOf { it.value }.coerceAtLeast(1)
                counts.forEach { (symptom, count) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(symptom, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "$count×",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction = (count.toFloat() / maxCount).coerceIn(0.08f, 1f))
                                    .height(10.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WearableTrendsChartCard(
    wearables: List<WearableMetricEntity>,
    daysWindow: Int,
    modifier: Modifier = Modifier
) {
    val cutoff = EpochDateUtil.todayEpochDay() - daysWindow
    val points = remember(wearables, cutoff) {
        wearables.filter { it.epochDay >= cutoff }.sortedBy { it.epochDay }.takeLast(21)
    }
    var selectedIdx by remember(points) { mutableIntStateOf(-1) }
    val barColor = FollicularSage
    val accentColor = MenstrualCrimson

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Wearable Activity & Recovery", style = MaterialTheme.typography.titleMedium)
                if (selectedIdx in points.indices) {
                    val m = points[selectedIdx]
                    Text(
                        "${EpochDateUtil.formatMonthDay(m.epochDay)}: ${m.steps} steps",
                        style = MaterialTheme.typography.labelMedium,
                        color = barColor
                    )
                }
            }

            if (points.isEmpty()) {
                EmptyChartBox("Connect Health Connect or add a manual wellness snapshot to view steps, sleep, and heart rate trends.")
            } else {
                val maxSteps = points.maxOf { it.steps }.coerceAtLeast(3000)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                val barW = size.width / points.size.toFloat()
                                selectedIdx = (offset.x / barW).toInt().coerceIn(0, points.lastIndex)
                            }
                        }
                ) {
                    val slotW = size.width / points.size.toFloat()
                    val barW = (slotW * 0.56f).coerceAtLeast(6.dp.toPx())
                    points.forEachIndexed { idx, item ->
                        val frac = (item.steps.toFloat() / maxSteps).coerceIn(0.05f, 1f)
                        val barH = size.height * 0.85f * frac
                        val left = idx * slotW + (slotW - barW) / 2f
                        drawRoundRect(
                            color = if (idx == selectedIdx) accentColor else barColor,
                            topLeft = Offset(left, size.height - barH),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                    }
                }

                val avgSleepHrs = points.mapNotNull { it.sleepMinutes }.takeIf { it.isNotEmpty() }
                    ?.average()?.div(60.0)
                val avgHr = points.mapNotNull { it.avgHeartRateBpm }.takeIf { it.isNotEmpty() }
                    ?.average()?.roundToInt()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricPill("Avg Sleep", avgSleepHrs?.let { "%.1f h".format(it) } ?: "—", Modifier.weight(1f))
                    MetricPill("Avg HR", avgHr?.let { "$it bpm" } ?: "—", Modifier.weight(1f))
                    MetricPill("Days", "${points.size}", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyChartBox(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
