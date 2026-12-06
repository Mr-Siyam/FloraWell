package com.example.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeterministicRedFlagEngineTest {

    private fun buildContractions(
        count: Int,
        intervalMin: Long,
        durationSec: Int,
        baseMs: Long = 1_700_000_000_000L
    ): List<ContractionEntry> {
        return (0 until count).map { idx ->
            ContractionEntry(
                startEpochMs = baseMs + idx * intervalMin * 60_000L,
                durationSec = durationSec
            )
        }
    }

    @Test
    fun `kick count boundary triggers urgent care at 9 kicks after 28w and 120m window only`() {
        val nineKicksAt28wCompletedWindow = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = 9,
            gestationalWeek = 28,
            contractions = emptyList(),
            privateNote = "",
            kickSessionElapsedMinutes = 120
        )
        assertTrue(nineKicksAt28wCompletedWindow.any { it.id == "reduced_kicks" && it.severity == RedFlagSeverity.URGENT_CARE })

        // Finishing BEFORE the 2-hour window must NOT trigger urgent alert
        val nineKicksEarlyFinish = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = 9,
            gestationalWeek = 30,
            contractions = emptyList(),
            privateNote = "",
            kickSessionElapsedMinutes = 45
        )
        assertFalse(nineKicksEarlyFinish.any { it.id == "reduced_kicks" })

        val tenKicksAt28w = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = 10,
            gestationalWeek = 28,
            contractions = emptyList(),
            privateNote = "",
            kickSessionElapsedMinutes = 120
        )
        assertFalse(tenKicksAt28w.any { it.id == "reduced_kicks" })

        // Gated below 28 weeks
        val nineKicksAt27w = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = 9,
            gestationalWeek = 27,
            contractions = emptyList(),
            privateNote = "",
            kickSessionElapsedMinutes = 120
        )
        assertFalse(nineKicksAt27w.any { it.id == "reduced_kicks" })

        // Unknown gestational age must NOT skip silently
        val unknownGaCompleted = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = 7,
            gestationalWeek = null,
            contractions = emptyList(),
            privateNote = "",
            kickSessionElapsedMinutes = 120
        )
        val unknownFlag = unknownGaCompleted.firstOrNull { it.id == "kick_unknown_gestational_age" }
        assertTrue(unknownFlag != null && unknownFlag.severity == RedFlagSeverity.URGENT_CARE)
        assertTrue(unknownFlag!!.guidance.contains("If you notice reduced movement at any time, contact your provider now"))

        val knownFlag = nineKicksAt28wCompletedWindow.first { it.id == "reduced_kicks" }
        assertTrue(knownFlag.guidance.contains("If you notice reduced movement at any time, contact your provider now"))

        val unknownGaEarly = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = 5,
            gestationalWeek = null,
            contractions = emptyList(),
            privateNote = "",
            kickSessionElapsedMinutes = 45
        )
        val unknownEarlyFlag = unknownGaEarly.firstOrNull { it.id == "kick_unknown_gestational_age" }
        assertTrue(unknownEarlyFlag != null && unknownEarlyFlag.severity == RedFlagSeverity.CLINICIAN_SOON)
        assertTrue(unknownEarlyFlag!!.guidance.contains("If you notice reduced movement at any time, contact your provider now"))
    }

    @Test
    fun `5-1-1 contraction boundaries differentiate valid active pattern, short duration, short span, and wide spacing`() {
        // 5 contractions at 5-min intervals -> span = 20 min, avg interval = 5.0 min, duration = 45s
        val valid511 = buildContractions(count = 5, intervalMin = 5L, durationSec = 45)
        assertTrue(CyclePredictionEngine.isFiveOneOnePattern(valid511))

        // Below 45s duration boundary
        val shortDuration = buildContractions(count = 5, intervalMin = 5L, durationSec = 44)
        assertFalse(CyclePredictionEngine.isFiveOneOnePattern(shortDuration))

        // Below 20-minute span boundary (4 entries 5m apart = 15m span)
        val shortSpan = buildContractions(count = 4, intervalMin = 5L, durationSec = 60)
        assertFalse(CyclePredictionEngine.isFiveOneOnePattern(shortSpan))

        // Above 5.5m average interval boundary
        val wideInterval = buildContractions(count = 5, intervalMin = 6L, durationSec = 60)
        assertFalse(CyclePredictionEngine.isFiveOneOnePattern(wideInterval))
    }

    @Test
    fun `5-1-1 pattern emits preterm alert below 37 weeks and labor alert at 37 weeks`() {
        val contractions = buildContractions(count = 5, intervalMin = 5L, durationSec = 50)

        val preterm = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = null,
            gestationalWeek = 36,
            contractions = contractions,
            privateNote = ""
        )
        val pretermFlag = preterm.first { it.id == "contractions_511" }
        assertEquals(RedFlagSeverity.URGENT_CARE, pretermFlag.severity)
        assertEquals("Preterm Contraction Pattern", pretermFlag.title)

        val term = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = null,
            gestationalWeek = 37,
            contractions = contractions,
            privateNote = ""
        )
        val termFlag = term.first { it.id == "contractions_511" }
        assertEquals("5-1-1 Labor Pattern Detected", termFlag.title)
    }

    @Test
    fun `BP thresholds trigger at 140 systolic or 90 diastolic in pregnancy and postpartum, but not 139_89`() {
        val borderline = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = 139,
            diastolicBp = 89,
            kickCount = null,
            gestationalWeek = 30,
            contractions = emptyList(),
            privateNote = ""
        )
        assertFalse(borderline.any { it.id == "bp_preeclampsia" })

        val highSystolic = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = 140,
            diastolicBp = 80,
            kickCount = null,
            gestationalWeek = 30,
            contractions = emptyList(),
            privateNote = ""
        )
        assertTrue(highSystolic.any { it.id == "bp_preeclampsia" && it.severity == RedFlagSeverity.URGENT_CARE })

        val highDiastolicPostpartum = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.POSTPARTUM,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = 118,
            diastolicBp = 90,
            kickCount = null,
            gestationalWeek = null,
            contractions = emptyList(),
            privateNote = ""
        )
        assertTrue(highDiastolicPostpartum.any { it.id == "bp_preeclampsia" })

        val triadWithNormalBp = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = setOf("Severe headache", "Vision changes"),
            bbtCelsius = null,
            systolicBp = 115,
            diastolicBp = 74,
            kickCount = null,
            gestationalWeek = 32,
            contractions = emptyList(),
            privateNote = ""
        )
        assertTrue(triadWithNormalBp.any { it.id == "bp_preeclampsia" })

        val cycleStageHighBp = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.REGULAR_CYCLE,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = 142,
            diastolicBp = 92,
            kickCount = null,
            gestationalWeek = null,
            contractions = emptyList(),
            privateNote = ""
        )
        assertFalse(cycleStageHighBp.any { it.id == "bp_preeclampsia" })
    }

    @Test
    fun `offline engine detects heavy bleeding, fever boundary, acute pain, and crisis language without network or LLM`() {
        val belowFever = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.REGULAR_CYCLE,
            flowLevel = FlowLevel.MEDIUM,
            symptoms = setOf("Cramps"),
            bbtCelsius = 37.9,
            systolicBp = null,
            diastolicBp = null,
            kickCount = null,
            gestationalWeek = null,
            contractions = emptyList(),
            privateNote = "Mild cramps today"
        )
        assertTrue(belowFever.isEmpty())

        val multipleFlags = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.POSTPARTUM,
            flowLevel = FlowLevel.SOAKING,
            symptoms = setOf("Chest pain"),
            bbtCelsius = 38.0,
            systolicBp = null,
            diastolicBp = null,
            kickCount = null,
            gestationalWeek = null,
            contractions = emptyList(),
            privateNote = "Exhausted and sometimes feel like I want to die"
        )

        assertTrue(multipleFlags.any { it.id == "crisis_support" && it.severity == RedFlagSeverity.CRISIS_SUPPORT })
        assertTrue(multipleFlags.any { it.id == "heavy_bleeding" && it.severity == RedFlagSeverity.URGENT_CARE })
        assertTrue(multipleFlags.any { it.id == "high_fever" && it.severity == RedFlagSeverity.CLINICIAN_SOON })
        assertTrue(multipleFlags.any { it.id == "acute_pain" && it.severity == RedFlagSeverity.URGENT_CARE })
        val usCrisis = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.REGULAR_CYCLE,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = null,
            systolicBp = null,
            diastolicBp = null,
            kickCount = null,
            gestationalWeek = null,
            contractions = emptyList(),
            privateNote = "thoughts of self-harm",
            countryCode = "US"
        ).first { it.id == "crisis_support" }
        assertEquals("988", usCrisis.dialNumber)
        assertTrue("988" in usCrisis.guidance && "911" in usCrisis.guidance)

        val piiBlocked = DeterministicRedFlagEngine.scanCommunityText(
            "Reach out",
            "Text me at 555-234-5678 or test@example.com"
        )
        assertFalse(piiBlocked.blockedForCrisis)
        assertTrue(piiBlocked.blockedReason != null)
    }

    @Test
    fun `pregnancy escalates any bleeding LIGHT_MEDIUM_HEAVY and fever 38C to URGENT_CARE`() {
        listOf(FlowLevel.LIGHT, FlowLevel.MEDIUM, FlowLevel.HEAVY, FlowLevel.SOAKING).forEach { flow ->
            val flags = DeterministicRedFlagEngine.evaluateDailyLog(
                lifeStage = LifeStage.PREGNANCY,
                flowLevel = flow,
                symptoms = emptySet(),
                bbtCelsius = null,
                systolicBp = null,
                diastolicBp = null,
                kickCount = null,
                gestationalWeek = 18,
                contractions = emptyList(),
                privateNote = ""
            )
            assertTrue(
                "Expected URGENT_CARE bleeding flag for $flow in pregnancy",
                flags.any { it.id == "heavy_bleeding" && it.severity == RedFlagSeverity.URGENT_CARE }
            )
        }

        val pregFever = DeterministicRedFlagEngine.evaluateDailyLog(
            lifeStage = LifeStage.PREGNANCY,
            flowLevel = FlowLevel.NONE,
            symptoms = emptySet(),
            bbtCelsius = 38.0,
            systolicBp = null,
            diastolicBp = null,
            kickCount = null,
            gestationalWeek = 20,
            contractions = emptyList(),
            privateNote = ""
        )
        assertTrue(pregFever.any { it.id == "high_fever" && it.severity == RedFlagSeverity.URGENT_CARE })
    }

    @Test
    fun `crisis scanner normalizes hyphens and extra spaces across self-harm variants`() {
        listOf("self-harm", "self harm", "SELF--HARM", "  self   harm ").forEach { phrase ->
            val logFlags = DeterministicRedFlagEngine.evaluateDailyLog(
                lifeStage = LifeStage.REGULAR_CYCLE,
                flowLevel = FlowLevel.NONE,
                symptoms = emptySet(),
                bbtCelsius = null,
                systolicBp = null,
                diastolicBp = null,
                kickCount = null,
                gestationalWeek = null,
                contractions = emptyList(),
                privateNote = "struggling with $phrase"
            )
            assertTrue("Expected crisis flag for '$phrase'", logFlags.any { it.id == "crisis_support" })

            val communityScan = DeterministicRedFlagEngine.scanCommunityText(
                title = "Hard week",
                body = "Having thoughts of $phrase",
                countryCode = "GB"
            )
            assertTrue(communityScan.blockedForCrisis)
            assertTrue("111" in (communityScan.blockedReason ?: ""))
        }
    }

    @Test
    fun `severe BP 180_120 triggers URGENT_CARE emergency across all life stages`() {
        LifeStage.entries.forEach { stage ->
            val sysEmergency = DeterministicRedFlagEngine.evaluateDailyLog(
                lifeStage = stage,
                flowLevel = FlowLevel.NONE,
                symptoms = emptySet(),
                bbtCelsius = null,
                systolicBp = 180,
                diastolicBp = 95,
                kickCount = null,
                gestationalWeek = if (stage.isPregnancyStage) 24 else null,
                contractions = emptyList(),
                privateNote = ""
            )
            assertTrue(
                "Expected severe_bp_crisis for systolic 180 in $stage",
                sysEmergency.any { it.id == "severe_bp_crisis" && it.severity == RedFlagSeverity.URGENT_CARE }
            )

            val diaEmergency = DeterministicRedFlagEngine.evaluateDailyLog(
                lifeStage = stage,
                flowLevel = FlowLevel.NONE,
                symptoms = emptySet(),
                bbtCelsius = null,
                systolicBp = 150,
                diastolicBp = 120,
                kickCount = null,
                gestationalWeek = if (stage.isPregnancyStage) 24 else null,
                contractions = emptyList(),
                privateNote = ""
            )
            assertTrue(
                "Expected severe_bp_crisis for diastolic 120 in $stage",
                diaEmergency.any { it.id == "severe_bp_crisis" && it.severity == RedFlagSeverity.URGENT_CARE }
            )
        }
    }

    @Test
    fun `emergency contact provider validates every supported region, blocks 988 outside US, and respects manual override`() {
        assertTrue(EmergencyContactProvider.SUPPORTED_REGIONS.size >= 45)

        val expectedByCode = mapOf(
            "US" to ("911" to "988"),
            "CA" to ("911" to null),
            "GB" to ("999" to "111"),
            "AU" to ("000" to "131114"),
            "NZ" to ("111" to "1737"),
            "JP" to ("119" to null),
            "KR" to ("119" to null),
            "SG" to ("995" to null),
            "IN" to ("112" to null),
            "BR" to ("192" to null),
            "MX" to ("911" to null),
            "ZA" to ("10177" to null),
            "AE" to ("998" to null),
            "IL" to ("101" to null),
            "TW" to ("119" to null)
        )

        listOf("JP", "KR", "SG", "IN", "BR", "MX", "ZA", "AE", "IL", "TW").forEach { code ->
            assertTrue(
                "Missing launch country $code",
                EmergencyContactProvider.SUPPORTED_REGIONS.any { it.countryCode == code }
            )
        }

        // Test every single supported region declared by EmergencyContactProvider
        EmergencyContactProvider.SUPPORTED_REGIONS.forEach { region ->
            val resolved = EmergencyContactProvider.forLocale(region.countryCode)
            val (expectedEmergency, expectedCrisis) = expectedByCode[region.countryCode] ?: ("112" to null)
            assertEquals("Wrong emergency number for ${region.countryCode}", expectedEmergency, resolved.emergencyNumber)
            assertEquals("Wrong crisis number for ${region.countryCode}", expectedCrisis, resolved.crisisNumber)

            // US-only lines (988) must NEVER appear outside the US
            if (region.countryCode != "US") {
                assertFalse("988 leaked into crisisNumber for ${region.countryCode}", resolved.crisisNumber == "988")
                assertFalse("988 leaked into summaryText for ${region.countryCode}", resolved.summaryText.contains("988"))
                assertFalse("988 leaked into crisisLabel for ${region.countryCode}", resolved.crisisLabel?.contains("988") == true)
            }
        }

        // UK alias resolves to GB helplines without 988
        val ukAlias = EmergencyContactProvider.forLocale("UK")
        assertEquals("999", ukAlias.emergencyNumber)
        assertEquals("111", ukAlias.crisisNumber)
        assertFalse(ukAlias.summaryText.contains("988"))

        // Generic fallback for unknown codes, blank, and explicit OTHER override
        listOf("ZZ", "", "OTHER").forEach { code ->
            val fallback = EmergencyContactProvider.forLocale(code)
            assertEquals(null, fallback.emergencyNumber)
            assertEquals(null, fallback.crisisNumber)
            assertFalse(fallback.summaryText.contains("988"))
            assertTrue(fallback.summaryText.contains("call your local emergency number", ignoreCase = true))
        }

        // Manual override takes precedence over device country
        assertEquals(
            "GB",
            EmergencyContactProvider.resolveEffectiveCountryCode(overrideCode = " gb ", deviceCountry = "US")
        )
        assertEquals(
            "US",
            EmergencyContactProvider.resolveEffectiveCountryCode(overrideCode = "", deviceCountry = "US")
        )
        assertEquals(
            "OTHER",
            EmergencyContactProvider.resolveEffectiveCountryCode(overrideCode = "OTHER", deviceCountry = "US")
        )
    }
}
