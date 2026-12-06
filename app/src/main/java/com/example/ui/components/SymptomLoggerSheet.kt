package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.HealthLogEntity
import com.example.domain.ContractionEntry
import com.example.domain.EpochDateUtil
import com.example.domain.FlowLevel
import com.example.domain.LifeStage
import com.example.domain.TestResult
import com.example.domain.UnitFormatters
import com.example.domain.UnitSystem
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

private val CURATED_SYMPTOMS = listOf(
    "Cramps",
    "Fatigue",
    "Headache",
    "Bloating",
    "Nausea",
    "Breast tenderness",
    "Backache",
    "Mood swings",
    "Hot flashes",
    "Brain fog",
    "Fever",
    "Severe headache",
    "Vision changes",
    "Sudden swelling",
    "Severe pelvic pain",
    "Chest pain",
    "Soaking pad hourly"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SymptomLoggerSheet(
    epochDay: Long,
    existingLog: HealthLogEntity?,
    lifeStage: LifeStage,
    unitSystem: UnitSystem,
    onDismiss: () -> Unit,
    onSave: (
        epochDay: Long,
        flowLevel: FlowLevel,
        symptoms: Set<String>,
        moodScore: Int,
        energyScore: Int,
        bbtCelsius: Double?,
        lhTest: TestResult,
        pregnancyTest: TestResult,
        waterMl: Int,
        medicationTaken: Boolean,
        contraceptionTaken: Boolean,
        kickCount: Int?,
        contractions: List<ContractionEntry>,
        weightKg: Double?,
        systolicBp: Int?,
        diastolicBp: Int?,
        privateNote: String,
        markCycleStart: Boolean
    ) -> Unit,
    gestationalWeek: Int? = null,
    onSetDueDate: ((Long) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialFlow = enumValues<FlowLevel>().firstOrNull { it.name == existingLog?.flowLevel } ?: FlowLevel.NONE
    val initialSymptoms = remember(existingLog) {
        existingLog?.symptomsCsv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }
    val initialContractions = remember(existingLog) {
        try {
            existingLog?.contractionsJson?.let { Json.decodeFromString<List<ContractionEntry>>(it) } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    var flowLevel by remember { mutableStateOf(initialFlow) }
    var selectedSymptoms by remember { mutableStateOf(initialSymptoms) }
    var moodSlider by remember { mutableFloatStateOf((existingLog?.moodScore ?: 3).toFloat()) }
    var energySlider by remember { mutableFloatStateOf((existingLog?.energyScore ?: 3).toFloat()) }
    var markCycleStart by remember { mutableStateOf(false) }

    val initialBbtDisplay = existingLog?.bbtCelsius?.let { c ->
        if (unitSystem == UnitSystem.IMPERIAL) "%.1f".format(c * 9.0 / 5.0 + 32.0) else "%.2f".format(c)
    } ?: ""
    var bbtInput by remember { mutableStateOf(initialBbtDisplay) }

    var lhTest by remember {
        mutableStateOf(enumValues<TestResult>().firstOrNull { it.name == existingLog?.lhTestResult } ?: TestResult.NONE)
    }
    var pregTest by remember {
        mutableStateOf(enumValues<TestResult>().firstOrNull { it.name == existingLog?.pregnancyTestResult } ?: TestResult.NONE)
    }
    var waterMl by remember { mutableIntStateOf(existingLog?.waterMl ?: 0) }
    var medTaken by remember { mutableStateOf(existingLog?.medicationTaken ?: false) }
    var contraTaken by remember { mutableStateOf(existingLog?.contraceptionTaken ?: false) }

    var kickCountInput by remember { mutableStateOf(existingLog?.kickCount?.toString() ?: "") }
    val initialWeightDisplay = existingLog?.weightKg?.let { kg ->
        if (unitSystem == UnitSystem.IMPERIAL) "%.1f".format(kg * 2.20462) else "%.1f".format(kg)
    } ?: ""
    var weightInput by remember { mutableStateOf(initialWeightDisplay) }
    var systolicInput by remember { mutableStateOf(existingLog?.systolicBp?.toString() ?: "") }
    var diastolicInput by remember { mutableStateOf(existingLog?.diastolicBp?.toString() ?: "") }
    var privateNote by remember { mutableStateOf(existingLog?.privateNote ?: "") }
    var showDueDateDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Daily Check-In • ${EpochDateUtil.formatShortDate(epochDay)}",
                style = MaterialTheme.typography.headlineSmall
            )

            // Bleeding / Flow selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (lifeStage.isPregnancyStage) "Spotting / Bleeding Check" else "Flow Level",
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FlowLevel.entries.forEach { level ->
                        FilterChip(
                            selected = flowLevel == level,
                            onClick = { flowLevel = level },
                            label = { Text(level.label) },
                            modifier = Modifier.testTag("flow_chip_${level.name.lowercase()}")
                        )
                    }
                }
                if (!lifeStage.isPregnancyStage) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Mark as Day 1 of new cycle", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = markCycleStart,
                            onCheckedChange = { markCycleStart = it },
                            modifier = Modifier.testTag("switch_mark_cycle_start")
                        )
                    }
                }
            }

            HorizontalDivider()

            // Symptoms chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Symptoms & Physical Signals", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CURATED_SYMPTOMS.forEach { symptom ->
                        val active = symptom in selectedSymptoms
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedSymptoms = if (active) selectedSymptoms - symptom else selectedSymptoms + symptom
                            },
                            label = { Text(symptom) }
                        )
                    }
                }
            }

            // Mood & Energy
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mood: ${moodSlider.roundToInt()}/5", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = moodSlider,
                        onValueChange = { moodSlider = it },
                        valueRange = 1f..5f,
                        steps = 3
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Energy: ${energySlider.roundToInt()}/5", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = energySlider,
                        onValueChange = { energySlider = it },
                        valueRange = 1f..5f,
                        steps = 3
                    )
                }
            }

            // BBT & Hydration
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = bbtInput,
                    onValueChange = { bbtInput = it },
                    label = { Text(if (unitSystem == UnitSystem.IMPERIAL) "Morning BBT (°F)" else "Morning BBT (°C)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Water: ${UnitFormatters.formatWater(waterMl, unitSystem)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { waterMl = (waterMl - 250).coerceAtLeast(0) }) { Text("-") }
                        OutlinedButton(onClick = { waterMl = (waterMl + 250).coerceAtMost(6000) }) { Text("+250") }
                    }
                }
            }

            // Medication & Contraception toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Supplements / Medication taken", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = medTaken, onCheckedChange = { medTaken = it })
            }
            if (!lifeStage.isPregnancyStage) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Contraception routine completed", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = contraTaken, onCheckedChange = { contraTaken = it })
                }
            }

            // Tests (LH / Pregnancy)
            if (!lifeStage.isPregnancyStage) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("LH Ovulation Strip", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(TestResult.NONE, TestResult.NEGATIVE, TestResult.HIGH, TestResult.PEAK).forEach { opt ->
                            FilterChip(selected = lhTest == opt, onClick = { lhTest = opt }, label = { Text(opt.label) })
                        }
                    }
                    Text("Pregnancy Test", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(TestResult.NONE, TestResult.NEGATIVE, TestResult.FAINT, TestResult.POSITIVE).forEach { opt ->
                            FilterChip(selected = pregTest == opt, onClick = { pregTest = opt }, label = { Text(opt.label) })
                        }
                    }
                }
            }

            // Vitals / Pregnancy tracking fields
            if (lifeStage.isPregnancyStage || lifeStage == LifeStage.POSTPARTUM) {
                HorizontalDivider()
                Text("Maternal Vitals & Fetal Movement", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = systolicInput,
                        onValueChange = { systolicInput = it },
                        label = { Text("Systolic BP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = diastolicInput,
                        onValueChange = { diastolicInput = it },
                        label = { Text("Diastolic BP") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = { weightInput = it },
                        label = { Text(if (unitSystem == UnitSystem.IMPERIAL) "Weight (lb)" else "Weight (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (lifeStage.isPregnancyStage) {
                        OutlinedTextField(
                            value = kickCountInput,
                            onValueChange = { kickCountInput = it },
                            label = { Text("Kick Count") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("logger_kick_count_input")
                        )
                    }
                }
                if (lifeStage.isPregnancyStage) {
                    if (gestationalWeek == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().testTag("logger_kick_due_date_prompt"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Due date not set — set due date to enable 28-week kick-count alerts.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            if (onSetDueDate != null) {
                                androidx.compose.material3.TextButton(
                                    onClick = { showDueDateDialog = true },
                                    modifier = Modifier.testTag("logger_set_due_date_button")
                                ) {
                                    Text("Set Due Date")
                                }
                            }
                        }
                    }
                    Text(
                        text = REDUCED_MOVEMENT_ALWAYS_WARNING,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("logger_kick_always_contact_warning")
                    )
                }
            }

            // Private local note
            OutlinedTextField(
                value = privateNote,
                onValueChange = { privateNote = it },
                label = { Text("Private Note (encrypted locally, never sent to AI)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("private_note_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val bbtRaw = bbtInput.toDoubleOrNull()
                        val bbtC = bbtRaw?.let {
                            if (unitSystem == UnitSystem.IMPERIAL) (it - 32.0) * 5.0 / 9.0 else it
                        }
                        val weightRaw = weightInput.toDoubleOrNull()
                        val weightKg = weightRaw?.let {
                            if (unitSystem == UnitSystem.IMPERIAL) it / 2.20462 else it
                        }
                        onSave(
                            epochDay,
                            flowLevel,
                            selectedSymptoms,
                            moodSlider.roundToInt(),
                            energySlider.roundToInt(),
                            bbtC,
                            lhTest,
                            pregTest,
                            waterMl,
                            medTaken,
                            contraTaken,
                            kickCountInput.toIntOrNull(),
                            initialContractions,
                            weightKg,
                            systolicInput.toIntOrNull(),
                            diastolicInput.toIntOrNull(),
                            privateNote,
                            markCycleStart
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_daily_log_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Save Check-In")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showDueDateDialog) {
        SetDueDateDialog(
            onDismiss = { showDueDateDialog = false },
            onSaveDueEpochDay = { dueEpoch ->
                onSetDueDate?.invoke(dueEpoch)
                showDueDateDialog = false
            }
        )
    }
}
