package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.ClinicalRedFlag
import com.example.domain.RedFlagSeverity
import com.example.security.VaultKeyStatus

@Composable
fun RedFlagAlertDialog(
    flags: List<ClinicalRedFlag>,
    onDismiss: () -> Unit
) {
    if (flags.isEmpty()) return
    val context = LocalContext.current
    val topFlag = flags.first()
    val isUrgent = topFlag.severity != RedFlagSeverity.CLINICIAN_SOON

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = "Clinical Safety Alert",
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                when (topFlag.severity) {
                    RedFlagSeverity.CRISIS_SUPPORT -> "Immediate Support Available"
                    RedFlagSeverity.URGENT_CARE -> "Urgent Safety Alert"
                    RedFlagSeverity.CLINICIAN_SOON -> "Health Guidance Note"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                flags.forEach { flag ->
                    val flagUrgent = flag.severity != RedFlagSeverity.CLINICIAN_SOON
                    Surface(
                        color = if (flagUrgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                flag.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (flagUrgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                flag.guidance,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (flagUrgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
                Text(
                    "Automated safety rule alert: FloraWell does not replace clinical diagnosis or emergency care.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = if (isUrgent || topFlag.dialNumber != null) {
            {
                OutlinedButton(
                    onClick = {
                        val dialIntent = if (!topFlag.dialNumber.isNullOrBlank()) {
                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:${topFlag.dialNumber}"))
                        } else {
                            Intent(Intent.ACTION_DIAL)
                        }
                        runCatching { context.startActivity(dialIntent) }
                    },
                    modifier = Modifier.testTag("red_flag_dial_button")
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null)
                    Text("  ${topFlag.dialLabel ?: "Open Phone Dialer"}")
                }
            }
        } else null,
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("acknowledge_red_flag_button")
            ) {
                Text("I Understand")
            }
        }
    )
}

@Composable
fun EndPregnancyDialog(
    onConfirm: (isLiveBirth: Boolean, erasePregnancyHistory: Boolean, hidePregnancyContent: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIsLiveBirth by remember { mutableStateOf(true) }
    var eraseHistory by remember { mutableStateOf(false) }
    var hidePregContent by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update Pregnancy Status") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Choose the transition that best fits right now. You stay in complete control of your history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = selectedIsLiveBirth,
                            role = Role.RadioButton,
                            onClick = {
                                selectedIsLiveBirth = true
                                hidePregContent = false
                            }
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedIsLiveBirth,
                        onClick = null
                    )
                    Column(modifier = Modifier.padding(start = 10.dp)) {
                        Text("Baby arrived — transition to Postpartum", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Switches to recovery tracking, mood check-ins, and postpartum tips.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = !selectedIsLiveBirth,
                            role = Role.RadioButton,
                            onClick = {
                                selectedIsLiveBirth = false
                                hidePregContent = true
                            }
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = !selectedIsLiveBirth,
                        onClick = null
                    )
                    Column(modifier = Modifier.padding(start = 10.dp)) {
                        Text("Pregnancy ended (loss or termination)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Moves gently to Recovery & Return, with option to hide pregnancy topics.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = hidePregContent,
                            role = Role.Checkbox,
                            onValueChange = { hidePregContent = it }
                        )
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = hidePregContent, onCheckedChange = null)
                    Text(
                        "Hide pregnancy articles & prompts",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = eraseHistory,
                            role = Role.Checkbox,
                            onValueChange = { eraseHistory = it }
                        )
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = eraseHistory, onCheckedChange = null)
                    Text(
                        "Erase pregnancy-tagged logs from device",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedIsLiveBirth, eraseHistory, hidePregContent) },
                modifier = Modifier.testTag("confirm_end_pregnancy_button")
            ) {
                Text("Confirm Transition")
            }
        }
    )
}

@Composable
fun AiConsentDialog(
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDecline,
        icon = { Icon(Icons.Rounded.HealthAndSafety, contentDescription = null) },
        title = { Text("Enable Personalized AI Insights?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "With your permission, FloraWell sends ONLY anonymized aggregate summaries (current cycle phase or week, top symptom tags, sleep/step averages, hydration %) to Gemini via Firebase AI Logic.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "Never shared: your name, Google account, exact dates, or private encrypted journal notes.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline) { Text("Keep Local Only") }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                modifier = Modifier.testTag("confirm_ai_consent_button")
            ) {
                Text("Enable AI Insights")
            }
        }
    )
}

@Composable
fun KeystoreRecoveryDialog(
    vaultStatus: VaultKeyStatus,
    onResetLocalVault: () -> Unit
) {
    if (vaultStatus == VaultKeyStatus.READY) return
    AlertDialog(
        onDismissRequest = {},
        icon = { Icon(Icons.Rounded.LockReset, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = {
            Text(
                if (vaultStatus == VaultKeyStatus.KEYSTORE_UNAVAILABLE) {
                    "Device Keystore Unavailable"
                } else {
                    "Encrypted Vault Needs Recovery"
                }
            )
        },
        text = {
            Text(
                if (vaultStatus == VaultKeyStatus.KEYSTORE_UNAVAILABLE) {
                    "Your device Android Keystore could not create or access the hardware encryption key. " +
                        "Please verify device lock-screen security is enabled or re-initialize a fresh local vault below."
                } else {
                    "Your device Keystore key was invalidated (for example after an OS security reset or biometric enrollment change). " +
                        "You can re-initialize a fresh encrypted local vault and restore later via your Zero-Knowledge Cloud Recovery Passphrase if configured."
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onResetLocalVault,
                modifier = Modifier.testTag("reset_local_vault_button")
            ) {
                Text("Initialize Fresh Vault")
            }
        }
    )
}

@Composable
fun CompliancePolicyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
        title = { Text("Privacy, Health Data & Compliance") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "1. Local-First Encryption: Your cycle logs, pregnancy vitals, and journal notes stay in an AES-256 SQLCipher vault on this device (`allowBackup=false`).",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "2. GDPR Art. 9 & US State Health Data Notice: Reproductive and biometric entries are special-category health data processed strictly with your explicit consent for personal wellness tracking. You may revoke consent, export PDF summaries, or permanently delete local and cloud backups at any time.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "3. Opt-In Zero-Knowledge Cloud Backup: When enabled, records are encrypted locally using PBKDF2-HMAC-SHA256 + AES-256-GCM with your personal recovery passphrase before touching cloud storage.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "4. Health Connect & Play Policy: Wearable steps, heart rate, sleep, and BBT are read solely to display your personal trends inside FloraWell and are never sold or used for advertising.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "5. Account & Web Deletion Portal: You can delete all local and cloud data in-app under Vault & Settings, or submit an out-of-app deletion request at https://florawell.app/delete-account.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "6. Medical Disclaimer: FloraWell is an educational wellness companion—not a medical device or contraception method.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}
