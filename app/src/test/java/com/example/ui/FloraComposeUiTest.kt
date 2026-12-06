package com.example.ui

import android.content.Context
import android.content.Intent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferences
import com.example.domain.ClinicalRedFlag
import com.example.domain.EpochDateUtil
import com.example.domain.FlowLevel
import com.example.domain.LifeStage
import com.example.domain.RedFlagSeverity
import com.example.domain.UnitSystem
import com.example.integrations.DiscreetModeController
import com.example.ui.components.EndPregnancyDialog
import com.example.ui.components.RedFlagAlertDialog
import com.example.ui.components.SymptomLoggerSheet
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.screens.VaultSettingsScreen
import com.example.ui.theme.FloraWellTheme
import com.example.ui.viewmodel.AiInsightUiState
import com.example.ui.viewmodel.CloudSyncUiState
import com.example.ui.viewmodel.FloraDashboardState
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FloraComposeUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun ensureFirebaseInitialized() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
                ?: FirebaseApp.initializeApp(
                    context,
                    FirebaseOptions.Builder()
                        .setApplicationId("1:000000000000:android:0000000000000000")
                        .setApiKey("test-api-key")
                        .setProjectId("florawell-test")
                        .build()
                )
        }
    }

    @Test
    fun onboarding_requiresExplicitConsentAndCompletesWithSelectedStage() {
        var capturedStage: LifeStage? = null
        var capturedDueEpochDay: Long? = null
        var completed = false

        val grantedPermissionOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?
                ) {
                    @Suppress("UNCHECKED_CAST")
                    dispatchResult(requestCode, true as O)
                }
            }
        }

        composeTestRule.setContent {
            FloraWellTheme {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides grantedPermissionOwner) {
                    OnboardingScreen(
                        onComplete = { lifeStage, _, _, pregnancyDueEpochDay, _, _, _, _ ->
                            capturedStage = lifeStage
                            capturedDueEpochDay = pregnancyDueEpochDay
                            completed = true
                        }
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("complete_onboarding_button")
            .performScrollTo()
            .assertIsNotEnabled()

        composeTestRule.onNodeWithTag("onboarding_stage_pregnancy")
            .performScrollTo()
            .performClick()

        composeTestRule.onNodeWithTag("onboarding_consent_checkbox")
            .performScrollTo()
            .performClick()

        composeTestRule.onNodeWithTag("complete_onboarding_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()

        composeTestRule.waitForIdle()

        assertTrue(completed)
        assertEquals(LifeStage.PREGNANCY, capturedStage)
        assertNotNull(capturedDueEpochDay)
    }

    @Test
    fun dailyLogSheet_savesFlowCycleStartAndPrivateNote() {
        var savedFlow: FlowLevel? = null
        var savedNote: String? = null
        var savedCycleStart: Boolean? = null
        val targetDay = EpochDateUtil.todayEpochDay()

        composeTestRule.setContent {
            FloraWellTheme {
                SymptomLoggerSheet(
                    epochDay = targetDay,
                    existingLog = null,
                    lifeStage = LifeStage.REGULAR_CYCLE,
                    unitSystem = UnitSystem.METRIC,
                    onDismiss = {},
                    onSave = { _, flowLevel, _, _, _, _, _, _, _, _, _, _, _, _, _, _, privateNote, markCycleStart ->
                        savedFlow = flowLevel
                        savedNote = privateNote
                        savedCycleStart = markCycleStart
                    }
                )
            }
        }

        composeTestRule.onNodeWithTag("flow_chip_soaking")
            .performScrollTo()
            .performClick()

        composeTestRule.onNodeWithTag("switch_mark_cycle_start")
            .performScrollTo()
            .performClick()

        composeTestRule.onNodeWithTag("private_note_input")
            .performScrollTo()
            .performTextInput("Needed extra rest today")

        composeTestRule.onNodeWithTag("save_daily_log_button")
            .performScrollTo()
            .performClick()

        composeTestRule.waitForIdle()

        assertEquals(FlowLevel.SOAKING, savedFlow)
        assertEquals("Needed extra rest today", savedNote)
        assertEquals(true, savedCycleStart)
    }

    @Test
    fun urgentCareDialog_displaysClinicalGuidanceAndAcknowledges() {
        var acknowledged = false
        val urgentFlag = ClinicalRedFlag(
            id = "preeclampsia_bp",
            severity = RedFlagSeverity.URGENT_CARE,
            title = "Elevated Blood Pressure Warning",
            guidance = "Contact your OB/midwife or seek urgent medical care right away.",
            actionLabel = "Seek Urgent Care"
        )

        composeTestRule.setContent {
            FloraWellTheme {
                RedFlagAlertDialog(
                    flags = listOf(urgentFlag),
                    onDismiss = { acknowledged = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Elevated Blood Pressure Warning").assertIsDisplayed()
        composeTestRule.onNodeWithText(urgentFlag.guidance).assertIsDisplayed()

        composeTestRule.onNodeWithTag("acknowledge_red_flag_button").performClick()
        composeTestRule.waitForIdle()

        assertTrue(acknowledged)
    }

    @Test
    fun endPregnancyDialog_selectsLossTransitionWithEraseOption() {
        var capturedLiveBirth: Boolean? = null
        var capturedErase: Boolean? = null
        var capturedHide: Boolean? = null

        composeTestRule.setContent {
            FloraWellTheme {
                EndPregnancyDialog(
                    onConfirm = { isLiveBirth, eraseHistory, hidePregContent ->
                        capturedLiveBirth = isLiveBirth
                        capturedErase = eraseHistory
                        capturedHide = hidePregContent
                    },
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Pregnancy ended (loss or termination)").performClick()
        composeTestRule.onNodeWithText("Erase pregnancy-tagged logs from device").performClick()
        composeTestRule.onNodeWithTag("confirm_end_pregnancy_button").performClick()

        composeTestRule.waitForIdle()

        assertEquals(false, capturedLiveBirth)
        assertEquals(true, capturedErase)
        assertEquals(true, capturedHide)
    }

    @Test
    fun discreetMode_togglesSwitchUpdatesHeaderAndSetsFlagSecure() {
        ensureFirebaseInitialized()
        var toggledDiscreetValue: Boolean? = null
        val initialState = FloraDashboardState(
            prefs = UserPreferences(onboardingCompleted = true, discreetModeEnabled = false)
        )

        composeTestRule.setContent {
            FloraWellTheme {
                VaultSettingsScreen(
                    state = initialState,
                    cloudSyncState = CloudSyncUiState.Idle,
                    onSetThemeMode = {},
                    onSetUnitSystem = {},
                    onSetBiometricLock = {},
                    onSetDiscreetMode = { toggledDiscreetValue = it },
                    onSetDiscreetIcon = {},
                    onUpdateNotifications = { _, _, _, _, _, _ -> },
                    onExportPdf = { Result.success(Intent()) },
                    onGenerateRecoveryKey = { "test-recovery-key-1234" },
                    onSyncCloudBackup = {},
                    onRequestEndPregnancy = {},
                    onWipeAllData = { _, _, _ -> }
                )
            }
        }

        composeTestRule.onNodeWithTag("toggle_discreet_mode")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, toggledDiscreetValue)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        DiscreetModeController.applyWindowSecurity(activity, discreetEnabled = true)
        assertTrue((activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)

        DiscreetModeController.applyWindowSecurity(activity, discreetEnabled = false)
        assertFalse((activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)
    }

    @Test
    fun todayScreen_showsNeutralHeaderWhenDiscreetModeEnabled() {
        val discreetState = FloraDashboardState(
            prefs = UserPreferences(onboardingCompleted = true, discreetModeEnabled = true)
        )

        composeTestRule.setContent {
            FloraWellTheme {
                TodayScreen(
                    state = discreetState,
                    aiState = AiInsightUiState.Idle,
                    onOpenLoggerToday = {},
                    onQuickWater = {},
                    onSwitchStage = {},
                    onRequestEndPregnancy = {},
                    onRequestAiConsent = {},
                    onRefreshAi = {},
                    onRevokeAi = {},
                    onSavePregnancyKicks = { _, _ -> },
                    onSavePregnancyContractions = {},
                    onAddAppointment = { _, _, _, _ -> },
                    onToggleAppointment = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Daily Notes").assertIsDisplayed()
        composeTestRule.onNodeWithText("FloraWell").assertDoesNotExist()
    }

    @Test
    fun pregnancyToolsCard_earlyFinishWithUnder10KicksShowsKeepCountingMessage() {
        var savedElapsedMinutes: Int? = null

        composeTestRule.setContent {
            FloraWellTheme {
                com.example.ui.components.PregnancyToolsCard(
                    appointments = emptyList(),
                    gestationalWeek = 30,
                    initialKickCount = 0,
                    initialContractions = emptyList(),
                    onSaveKickCount = { _, elapsedMin -> savedElapsedMinutes = elapsedMin },
                    onSaveContractions = {},
                    onAddAppointment = { _, _, _, _ -> },
                    onToggleAppointment = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("increment_kick_button").performClick()
        composeTestRule.onNodeWithTag("finish_kick_session_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("kick_counter_early_finish_note").assertIsDisplayed()
        assertEquals(0, savedElapsedMinutes)
    }

    @Test
    fun redFlagDialog_displaysDialButtonWhenDialNumberPresent() {
        val flag = ClinicalRedFlag(
            id = "severe_bp_crisis",
            severity = RedFlagSeverity.URGENT_CARE,
            title = "Severe Blood Pressure Emergency",
            guidance = "Seek emergency care immediately.",
            actionLabel = "Call Emergency Care",
            dialNumber = "911",
            dialLabel = "Call 911"
        )

        composeTestRule.setContent {
            FloraWellTheme {
                RedFlagAlertDialog(
                    flags = listOf(flag),
                    onDismiss = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("red_flag_dial_button").assertIsDisplayed()
    }

    @Test
    fun pregnancyToolsCard_unknownDueDatePromptsToSetDueDateAndAlwaysShowsProviderWarning() {
        var savedDueEpochDay: Long? = null

        composeTestRule.setContent {
            FloraWellTheme {
                com.example.ui.components.PregnancyToolsCard(
                    appointments = emptyList(),
                    gestationalWeek = null,
                    initialKickCount = 0,
                    initialContractions = emptyList(),
                    onSaveKickCount = { _, _ -> },
                    onSaveContractions = {},
                    onAddAppointment = { _, _, _, _ -> },
                    onToggleAppointment = {},
                    onSetDueDate = { savedDueEpochDay = it }
                )
            }
        }

        composeTestRule.onNodeWithTag("kick_due_date_missing_prompt").assertIsDisplayed()
        composeTestRule.onNodeWithTag("kick_always_contact_warning").assertIsDisplayed()
        composeTestRule.onNodeWithText("If you notice reduced movement at any time, contact your provider now")
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag("kick_set_due_date_button").performClick()
        composeTestRule.onNodeWithTag("save_due_date_dialog_button").performClick()
        composeTestRule.waitForIdle()

        assertNotNull(savedDueEpochDay)
    }

    @Test
    fun symptomLoggerSheet_pregnancyShowsReducedMovementWarningAndDueDatePromptWhenUnknown() {
        composeTestRule.setContent {
            FloraWellTheme {
                SymptomLoggerSheet(
                    epochDay = EpochDateUtil.todayEpochDay(),
                    existingLog = null,
                    lifeStage = LifeStage.PREGNANCY,
                    unitSystem = UnitSystem.METRIC,
                    gestationalWeek = null,
                    onSetDueDate = {},
                    onDismiss = {},
                    onSave = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> }
                )
            }
        }

        composeTestRule.onNodeWithTag("logger_kick_due_date_prompt")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("logger_kick_always_contact_warning")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
