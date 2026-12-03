package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.example.domain.EpochDateUtil
import com.example.domain.LifeStage
import com.example.domain.UnitSystem
import com.example.ui.components.CompliancePolicyDialog
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    onComplete: (
        lifeStage: LifeStage,
        cycleLength: Int,
        periodLength: Int,
        pregnancyDueEpochDay: Long?,
        unitSystem: UnitSystem,
        biometricLock: Boolean,
        dailyTips: Boolean,
        goalReminders: Boolean
    ) -> Unit
) {
    var selectedStage by remember { mutableStateOf(LifeStage.REGULAR_CYCLE) }
    var cycleLengthSlider by remember { mutableFloatStateOf(28f) }
    var periodLengthSlider by remember { mutableFloatStateOf(5f) }
    var gestWeeksSlider by remember { mutableFloatStateOf(12f) }
    var unitSystem by remember { mutableStateOf(UnitSystem.METRIC) }
    var biometricLock by remember { mutableStateOf(false) }
    var dailyTips by remember { mutableStateOf(true) }
    var goalReminders by remember { mutableStateOf(true) }
    var consentChecked by remember { mutableStateOf(false) }
    var showPolicyDialog by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val dueDay = if (selectedStage.isPregnancyStage) {
            EpochDateUtil.todayEpochDay() + ((40 - gestWeeksSlider.roundToInt()) * 7L)
        } else null
        onComplete(
            selectedStage,
            cycleLengthSlider.roundToInt(),
            periodLengthSlider.roundToInt(),
            dueDay,
            unitSystem,
            biometricLock,
            dailyTips,
            goalReminders
        )
    }

    Scaffold { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_cycle_hero),
                    contentDescription = "FloraWell botanical wellness art",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(24.dp))
                )

                Text("Welcome to FloraWell", style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Your calm, private companion for cycles, hormonal patterns, and pregnancy—stored locally inside an AES-256 encrypted vault. No account required.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "Local-first by default. Cloud backup & anonymous community remain strictly optional.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                // Life stage selector
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("1. Choose Your Focus Stage", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            LifeStage.entries.forEach { stage ->
                                FilterChip(
                                    selected = stage == selectedStage,
                                    onClick = { selectedStage = stage },
                                    label = { Text(stage.label) },
                                    modifier = Modifier.testTag("onboarding_stage_${stage.name.lowercase()}")
                                )
                            }
                        }

                        if (selectedStage.isPregnancyStage) {
                            val weeks = gestWeeksSlider.roundToInt()
                            Text(
                                "Current Gestation: Week $weeks (est. ${40 - weeks} weeks remaining)",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = gestWeeksSlider,
                                onValueChange = { gestWeeksSlider = it },
                                valueRange = 4f..40f,
                                steps = 35
                            )
                        } else if (selectedStage.supportsCyclePrediction) {
                            Text(
                                "Typical Cycle Length: ${cycleLengthSlider.roundToInt()} days",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = cycleLengthSlider,
                                onValueChange = { cycleLengthSlider = it },
                                valueRange = 21f..45f,
                                steps = 23
                            )
                            Text(
                                "Typical Period Days: ${periodLengthSlider.roundToInt()} days",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = periodLengthSlider,
                                onValueChange = { periodLengthSlider = it },
                                valueRange = 2f..9f,
                                steps = 6
                            )
                        }
                    }
                }

                // Units & Security
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("2. Preferences & Protection", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            UnitSystem.entries.forEach { u ->
                                FilterChip(
                                    selected = unitSystem == u,
                                    onClick = { unitSystem = u },
                                    label = { Text(u.label) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Enable Biometric / PIN Lock", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = biometricLock, onCheckedChange = { biometricLock = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Privacy-Masked Daily Wellness Tips", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = dailyTips, onCheckedChange = { dailyTips = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Hydration & Goal Reminders", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = goalReminders, onCheckedChange = { goalReminders = it })
                        }
                    }
                }

                // Explicit GDPR Art 9 & US Health Data Consent
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Checkbox(
                                checked = consentChecked,
                                onCheckedChange = { consentChecked = it },
                                modifier = Modifier.testTag("onboarding_consent_checkbox")
                            )
                            Text(
                                "I explicitly consent to local encrypted processing of my cycle, reproductive, and wellness entries under GDPR Art. 9 & US Health Data Privacy standards. I understand cycle estimates never guarantee contraception.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                        OutlinedButton(
                            onClick = { showPolicyDialog = true },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Read Privacy & Compliance Policy")
                        }
                    }
                }

                Button(
                    onClick = {
                        if ((dailyTips || goalReminders) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val dueDay = if (selectedStage.isPregnancyStage) {
                                EpochDateUtil.todayEpochDay() + ((40 - gestWeeksSlider.roundToInt()) * 7L)
                            } else null
                            onComplete(
                                selectedStage,
                                cycleLengthSlider.roundToInt(),
                                periodLengthSlider.roundToInt(),
                                dueDay,
                                unitSystem,
                                biometricLock,
                                dailyTips,
                                goalReminders
                            )
                        }
                    },
                    enabled = consentChecked,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("complete_onboarding_button")
                ) {
                    Text(
                        "Begin Private Tracking",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showPolicyDialog) {
        CompliancePolicyDialog(onDismiss = { showPolicyDialog = false })
    }
}
