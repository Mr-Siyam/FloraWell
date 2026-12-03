package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.remote.AuthManager
import com.example.data.remote.AuthManager.authStateFlow
import com.example.domain.ThemeMode
import com.example.domain.UnitSystem
import com.example.ui.components.CompliancePolicyDialog
import com.example.ui.viewmodel.CloudSyncUiState
import com.example.ui.viewmodel.FloraDashboardState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultSettingsScreen(
    state: FloraDashboardState,
    cloudSyncState: CloudSyncUiState,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetUnitSystem: (UnitSystem) -> Unit,
    onSetBiometricLock: (Boolean) -> Unit,
    onSetDiscreetMode: (Boolean) -> Unit,
    onSetDiscreetIcon: (Boolean) -> Unit,
    onUpdateNotifications: (
        dailyTips: Boolean,
        goalReminders: Boolean,
        medReminders: Boolean,
        contraceptionReminders: Boolean,
        reminderHour: Int,
        medReminderHour: Int
    ) -> Unit,
    onExportPdf: () -> Result<Intent>,
    onGenerateRecoveryKey: () -> String,
    onSyncCloudBackup: (String) -> Unit,
    onRequestEndPregnancy: () -> Unit,
    onWipeAllData: (alsoDeleteCloud: Boolean, onDone: () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val prefs = state.prefs
    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var recoveryPassphrase by remember { mutableStateOf("") }
    var generatedKeyHint by remember { mutableStateOf<String?>(null) }
    var pdfStatus by remember { mutableStateOf<String?>(null) }
    var showPolicy by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var authStatusMessage by remember { mutableStateOf<String?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Vault & Settings", style = MaterialTheme.typography.headlineMedium)

            // Appearance & Units
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance & Units", style = MaterialTheme.typography.titleMedium)
                    Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Text("Measurement Units", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UnitSystem.entries.forEach { u ->
                            FilterChip(
                                selected = prefs.unitSystem == u,
                                onClick = { onSetUnitSystem(u) },
                                label = { Text(u.label) }
                            )
                        }
                    }
                    if (prefs.lifeStage.isPregnancyStage) {
                        OutlinedButton(onClick = onRequestEndPregnancy) {
                            Text("Update / End Pregnancy Status")
                        }
                    }
                }
            }

            // Privacy & Discreet Mode
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Privacy & Discreet Shield", style = MaterialTheme.typography.titleMedium)
                    SettingToggleRow(
                        label = "Biometric / Device PIN App Lock",
                        checked = prefs.biometricLockEnabled,
                        onCheckedChange = onSetBiometricLock,
                        tag = "toggle_biometric_lock"
                    )
                    SettingToggleRow(
                        label = "Discreet Mode (Block Screenshots & Recents Preview)",
                        checked = prefs.discreetModeEnabled,
                        onCheckedChange = onSetDiscreetMode,
                        tag = "toggle_discreet_mode"
                    )
                    SettingToggleRow(
                        label = "Use Discreet Launcher Icon (\"Daily Notes\")",
                        checked = prefs.discreetIconEnabled,
                        onCheckedChange = onSetDiscreetIcon,
                        tag = "toggle_discreet_icon"
                    )
                }
            }

            // Notifications
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Privacy-Masked Reminders", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Lock-screen text always stays generic and non-revealing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SettingToggleRow(
                        label = "Daily Health Tips",
                        checked = prefs.dailyTipsEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            onUpdateNotifications(
                                enabled,
                                prefs.goalRemindersEnabled,
                                prefs.medReminderEnabled,
                                prefs.contraceptionReminderEnabled,
                                prefs.reminderHour,
                                prefs.medReminderHour
                            )
                        }
                    )
                    SettingToggleRow(
                        label = "Daily Goal & Hydration Reminders",
                        checked = prefs.goalRemindersEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateNotifications(
                                prefs.dailyTipsEnabled,
                                enabled,
                                prefs.medReminderEnabled,
                                prefs.contraceptionReminderEnabled,
                                prefs.reminderHour,
                                prefs.medReminderHour
                            )
                        }
                    )
                    SettingToggleRow(
                        label = "Medication / Prenatal Supplement Reminder",
                        checked = prefs.medReminderEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateNotifications(
                                prefs.dailyTipsEnabled,
                                prefs.goalRemindersEnabled,
                                enabled,
                                prefs.contraceptionReminderEnabled,
                                prefs.reminderHour,
                                prefs.medReminderHour
                            )
                        }
                    )
                    SettingToggleRow(
                        label = "Contraception Routine Reminder",
                        checked = prefs.contraceptionReminderEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateNotifications(
                                prefs.dailyTipsEnabled,
                                prefs.goalRemindersEnabled,
                                prefs.medReminderEnabled,
                                enabled,
                                prefs.reminderHour,
                                prefs.medReminderHour
                            )
                        }
                    )
                }
            }

            // Doctor-Ready Clinical PDF Export
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Doctor-Ready Clinical Summary", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Export a structured local PDF of cycle metrics, BBT shifts, symptoms, and blood pressure for clinical visits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    pdfStatus?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedButton(
                        onClick = {
                            val res = onExportPdf()
                            res.onSuccess { intent ->
                                pdfStatus = "PDF ready for sharing."
                                context.startActivity(intent)
                            }.onFailure { err ->
                                pdfStatus = err.localizedMessage ?: "Export failed."
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_pdf_button")
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                        Text("  Export Clinical PDF")
                    }
                }
            }

            // Opt-In Zero-Knowledge Cloud Backup
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Opt-In Zero-Knowledge Cloud Backup", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Optional end-to-end encrypted backup. Records are encrypted on this device with your passphrase before reaching Firestore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (currentUser == null) {
                        authStatusMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Button(
                            onClick = {
                                if (activity == null) return@Button
                                scope.launch {
                                    AuthManager.signInInteractive(activity)
                                        .onFailure { authStatusMessage = it.localizedMessage }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("backup_google_signin_button")
                        ) {
                            Text("Sign In with Google to Enable Cloud Backup")
                        }
                    } else {
                        Text(
                            "Signed in as ${currentUser?.email ?: "Google Account"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = recoveryPassphrase,
                            onValueChange = { recoveryPassphrase = it },
                            label = { Text("Encryption Passphrase / Recovery Key (min 8 chars)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                val key = onGenerateRecoveryKey()
                                generatedKeyHint = key
                                recoveryPassphrase = key
                            }) {
                                Text("Generate Recovery Key")
                            }
                            TextButton(onClick = {
                                scope.launch { AuthManager.signOut(context) }
                            }) {
                                Text("Sign Out")
                            }
                        }
                        generatedKeyHint?.let { k ->
                            Text(
                                "Save this recovery key safely offline: $k",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (prefs.lastCloudSyncMs > 0L) {
                            Text(
                                "Last synced: ${DateFormat.getDateTimeInstance().format(Date(prefs.lastCloudSyncMs))}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        when (cloudSyncState) {
                            CloudSyncUiState.Syncing -> Text("Encrypting & syncing backup...", style = MaterialTheme.typography.bodySmall)
                            is CloudSyncUiState.Success -> Text(
                                "Synced: uploaded ${cloudSyncState.summary.uploadedCount} logs, restored ${cloudSyncState.summary.restoredCount} logs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            is CloudSyncUiState.Error -> Text(
                                cloudSyncState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            CloudSyncUiState.Idle -> {}
                        }
                        Button(
                            onClick = { onSyncCloudBackup(recoveryPassphrase) },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cloud_backup_sync_button")
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                            Text("  Encrypt & Sync Backup Now")
                        }
                    }
                }
            }

            // Compliance & Permanent Deletion
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Legal, Data Safety & Account Deletion", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        onClick = { showPolicy = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Policy, contentDescription = null)
                        Text("  Privacy Policy & Health Disclosures")
                    }
                    HorizontalDivider()
                    Button(
                        onClick = { showDeleteDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_data_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                        Text("  Delete All Local & Cloud Data")
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showPolicy) {
        CompliancePolicyDialog(onDismiss = { showPolicy = false })
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Permanently Delete Health Data?") },
            text = {
                Text(
                    "This wipes your local SQLCipher vault, rotates the local Keystore encryption key, and optionally removes encrypted cloud backups under your Google account."
                )
            },
            dismissButton = { OutlinedButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        showDeleteDialog = false
                        onWipeAllData(false) {}
                    }) { Text("Local Only") }
                    Button(
                        onClick = {
                            showDeleteDialog = false
                            onWipeAllData(true) {}
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text("Delete Local + Cloud") }
                }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier
        )
    }
}
