package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.example.domain.UnitSystem
import com.example.integrations.HealthConnectAvailability
import com.example.ui.components.BbtCoverlineChartCard
import com.example.ui.components.CycleLengthTrendCard
import com.example.ui.components.SymptomFrequencyChartCard
import com.example.ui.components.TimeframeSelectorRow
import com.example.ui.components.TrendsTimeframe
import com.example.ui.components.WearableTrendsChartCard
import com.example.ui.viewmodel.FloraDashboardState

@Composable
fun TrendsScreen(
    state: FloraDashboardState,
    requiredHcPermissions: Set<String>,
    onHealthConnectPermissionsResult: (Set<String>) -> Unit,
    onSyncWearables: () -> Unit,
    onSaveManualWearable: (steps: Int, hrBpm: Int?, sleepHours: Double?, bbtC: Double?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedTimeframe by remember { mutableStateOf(TrendsTimeframe.D30) }
    var showManualDialog by remember { mutableStateOf(false) }

    val hcPermissionLauncher = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        rememberLauncherForActivityResult(
            contract = PermissionController.createRequestPermissionResultContract()
        ) { granted ->
            onHealthConnectPermissionsResult(granted)
            if (granted.isNotEmpty()) {
                onSyncWearables()
            }
        }
    } else null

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
            Text("Trends & Wearables", style = MaterialTheme.typography.headlineMedium)

            // Health Connect Integration Card
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Watch,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "Android Health Connect",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    val statusDesc = when (state.healthConnectAvailability) {
                        HealthConnectAvailability.AVAILABLE ->
                            if (state.healthConnectGranted) {
                                "Connected: reads steps, heart rate, sleep, and basal body temperature on demand."
                            } else {
                                "Available on this device. Grant read access to import wearable activity, sleep, heart rate, and BBT."
                            }
                        HealthConnectAvailability.UPDATE_REQUIRED ->
                            "Health Connect requires an app update from Google Play before syncing wearables."
                        HealthConnectAvailability.UNAVAILABLE ->
                            "Health Connect is unavailable on this OS build. Use manual wellness snapshots anytime."
                    }
                    Text(
                        statusDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    state.healthConnectSyncMessage?.let { msg ->
                        Text(
                            msg,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (state.healthConnectAvailability) {
                            HealthConnectAvailability.AVAILABLE -> {
                                Button(
                                    onClick = {
                                        if (state.healthConnectGranted) onSyncWearables()
                                        else hcPermissionLauncher?.launch(requiredHcPermissions)
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("sync_wearables_button")
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null)
                                    Text(if (state.healthConnectGranted) "  Sync Now" else "  Connect")
                                }
                            }
                            HealthConnectAvailability.UPDATE_REQUIRED -> {
                                Button(
                                    onClick = {
                                        val marketIntent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("market://details?id=com.google.android.apps.healthdata")
                                        )
                                        val webIntent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata")
                                        )
                                        runCatching { context.startActivity(marketIntent) }
                                            .onFailure { runCatching { context.startActivity(webIntent) } }
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("update_health_connect_button")
                                ) {
                                    Text("Update Health Connect")
                                }
                            }
                            HealthConnectAvailability.UNAVAILABLE -> {}
                        }
                        OutlinedButton(
                            onClick = { showManualDialog = true },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("manual_wearable_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Text("  Manual Log")
                        }
                    }
                }
            }

            TimeframeSelectorRow(
                selected = selectedTimeframe,
                onSelect = { selectedTimeframe = it }
            )

            if (state.prefs.lifeStage.supportsCyclePrediction) {
                CycleLengthTrendCard(
                    cycleStarts = state.cycleStarts,
                    weightedLength = state.prediction.weightedCycleLength,
                    confidenceRange = state.prediction.confidenceRangeDays
                )
            }

            BbtCoverlineChartCard(
                logs = state.logs,
                wearables = state.wearableMetrics,
                coverlineC = state.prediction.coverlineTempC,
                confirmedByBbt = state.prediction.ovulationConfirmedByBbt,
                unitSystem = state.prefs.unitSystem,
                daysWindow = selectedTimeframe.days
            )

            WearableTrendsChartCard(
                wearables = state.wearableMetrics,
                daysWindow = selectedTimeframe.days
            )

            SymptomFrequencyChartCard(
                logs = state.logs,
                daysWindow = selectedTimeframe.days
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showManualDialog) {
        ManualWearableDialog(
            unitSystem = state.prefs.unitSystem,
            onDismiss = { showManualDialog = false },
            onSave = { steps, hr, sleep, bbt ->
                onSaveManualWearable(steps, hr, sleep, bbt)
                showManualDialog = false
            }
        )
    }
}

@Composable
private fun ManualWearableDialog(
    unitSystem: UnitSystem,
    onDismiss: () -> Unit,
    onSave: (steps: Int, hrBpm: Int?, sleepHours: Double?, bbtC: Double?) -> Unit
) {
    var stepsInput by remember { mutableStateOf("6500") }
    var hrInput by remember { mutableStateOf("68") }
    var sleepInput by remember { mutableStateOf("7.5") }
    var bbtInput by remember { mutableStateOf("") }
    val bbtLabel = if (unitSystem == UnitSystem.IMPERIAL) {
        "Morning BBT (°F, optional)"
    } else {
        "Morning BBT (°C, optional)"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manual Wellness Snapshot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = stepsInput,
                    onValueChange = { stepsInput = it },
                    label = { Text("Daily Steps") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = hrInput,
                    onValueChange = { hrInput = it },
                    label = { Text("Resting Heart Rate (bpm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = sleepInput,
                    onValueChange = { sleepInput = it },
                    label = { Text("Sleep Duration (hours)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = bbtInput,
                    onValueChange = { bbtInput = it },
                    label = { Text(bbtLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    val rawBbt = bbtInput.toDoubleOrNull()
                    val bbtCelsius = rawBbt?.let { v ->
                        if (unitSystem == UnitSystem.IMPERIAL) (v - 32.0) * 5.0 / 9.0 else v
                    }
                    onSave(
                        stepsInput.toIntOrNull() ?: 0,
                        hrInput.toIntOrNull(),
                        sleepInput.toDoubleOrNull(),
                        bbtCelsius
                    )
                },
                modifier = Modifier.testTag("save_manual_wearable_button")
            ) {
                Text("Save Snapshot")
            }
        }
    )
}
