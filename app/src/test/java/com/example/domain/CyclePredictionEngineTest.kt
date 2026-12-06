package com.example.domain

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class CyclePredictionEngineTest {

    private val originalTimeZone: TimeZone = TimeZone.getDefault()

    @After
    fun restoreTimeZone() {
        TimeZone.setDefault(originalTimeZone)
    }

    @Test
    fun `regular cycle computes recency-weighted mean, confidence band, and never labels safe days`() {
        // Lengths: 28, 29, 28, 30 -> weighted (28*1 + 29*2 + 28*3 + 30*4) / 10 = 29
        val starts = listOf(100L, 128L, 157L, 185L, 215L)
        val today = 215L + 14L // Day 15 (ovulation estimate is 215 + 29 - 14 = 230)

        val prediction = CyclePredictionEngine.predictCycle(
            lifeStage = LifeStage.REGULAR_CYCLE,
            cycleStartsEpochDays = starts,
            defaultCycleLength = 28,
            defaultPeriodLength = 5,
            bbtSeriesLast30Days = emptyList(),
            todayEpochDay = today
        )

        assertEquals(29, prediction.weightedCycleLength)
        assertEquals(15, prediction.currentCycleDay)
        assertEquals(244L, prediction.nextPeriodStartEpochDay)
        assertEquals(230L, prediction.ovulationEstimateEpochDay)
        assertEquals(4, prediction.cycleHistoryCount)
        assertTrue(prediction.confidenceRangeDays in 2..7)
        assertEquals(CyclePhase.OVULATORY, prediction.phase)
        assertTrue(prediction.safetyDisclaimer.contains("never be used", ignoreCase = true))
        assertFalse(CyclePhase.entries.any { it.label.equals("Safe Days", ignoreCase = true) })
    }

    @Test
    fun `single cycle falls back to default cycle length and baseline confidence band`() {
        val prediction = CyclePredictionEngine.predictCycle(
            lifeStage = LifeStage.REGULAR_CYCLE,
            cycleStartsEpochDays = listOf(1_000L),
            defaultCycleLength = 31,
            defaultPeriodLength = 5,
            bbtSeriesLast30Days = emptyList(),
            todayEpochDay = 1_002L
        )

        assertEquals(31, prediction.weightedCycleLength)
        assertEquals(3, prediction.confidenceRangeDays)
        assertEquals(0, prediction.cycleHistoryCount)
        assertEquals(3, prediction.currentCycleDay)
        assertEquals(1_031L, prediction.nextPeriodStartEpochDay)
        assertEquals(1_017L, prediction.ovulationEstimateEpochDay)
        assertEquals(CyclePhase.MENSTRUAL, prediction.phase)
    }

    @Test
    fun `outlier cycles shorter than 18 or longer than 65 days are excluded from weighted average`() {
        // Intervals: 10 (excluded), 28 (kept), 112 (excluded), 29 (kept), 29 (kept)
        // Weighted of [28, 29, 29] with weights [1, 2, 3]: 173 / 6 = 28.83 -> 29
        val starts = listOf(100L, 110L, 138L, 250L, 279L, 308L)
        val prediction = CyclePredictionEngine.predictCycle(
            lifeStage = LifeStage.REGULAR_CYCLE,
            cycleStartsEpochDays = starts,
            defaultCycleLength = 28,
            defaultPeriodLength = 5,
            bbtSeriesLast30Days = emptyList(),
            todayEpochDay = 315L
        )

        assertEquals(3, prediction.cycleHistoryCount)
        assertEquals(29, prediction.weightedCycleLength)
        assertEquals(337L, prediction.nextPeriodStartEpochDay)

        // Exact boundaries: 17 & 66 excluded, 18 & 65 included (weighted (18*1 + 65*2)/3 = 49.33 -> 49)
        val boundaryStarts = listOf(0L, 17L, 35L, 100L, 166L)
        val boundaryPrediction = CyclePredictionEngine.predictCycle(
            lifeStage = LifeStage.REGULAR_CYCLE,
            cycleStartsEpochDays = boundaryStarts,
            defaultCycleLength = 28,
            defaultPeriodLength = 5,
            bbtSeriesLast30Days = emptyList(),
            todayEpochDay = 170L
        )
        assertEquals(2, boundaryPrediction.cycleHistoryCount)
        assertEquals(49, boundaryPrediction.weightedCycleLength)
    }

    @Test
    fun `irregular PCOS uses observation phase before BBT shift and wider confidence band`() {
        val starts = listOf(100L, 135L, 178L) // lengths: 35, 43
        val preShift = CyclePredictionEngine.predictCycle(
            lifeStage = LifeStage.IRREGULAR_PCOS,
            cycleStartsEpochDays = starts,
            defaultCycleLength = 34,
            defaultPeriodLength = 5,
            bbtSeriesLast30Days = emptyList(),
            todayEpochDay = 190L // Cycle day 13
        )

        assertEquals(CyclePhase.IRREGULAR_OBSERVATION, preShift.phase)
        assertTrue(preShift.confidenceRangeDays in 5..14)
        assertFalse(preShift.ovulationConfirmedByBbt)
    }

    @Test
    fun `pregnancy and postpartum stages return stage-specific non-cycling predictions`() {
        val preg = CyclePredictionEngine.predictCycle(
            lifeStage = LifeStage.PREGNANCY,
            cycleStartsEpochDays = listOf(100L, 128L),
            defaultCycleLength = 28,
            defaultPeriodLength = 5,
            bbtSeriesLast30Days = emptyList(),
            todayEpochDay = 200L
        )
        assertEquals(CyclePhase.PREGNANCY_JOURNEY, preg.phase)
        assertNull(preg.nextPeriodStartEpochDay)

        val postpartum = CyclePredictionEngine.predictCycle(
            lifeStage = LifeStage.POSTPARTUM,
            cycleStartsEpochDays = listOf(100L),
            defaultCycleLength = 28,
            defaultPeriodLength = 5,
            bbtSeriesLast30Days = emptyList(),
            todayEpochDay = 200L
        )
        assertEquals(CyclePhase.POSTPARTUM_CARE, postpartum.phase)
        assertNull(postpartum.nextPeriodStartEpochDay)
    }

    @Test
    fun `BBT 3-over-6 confirms coverline when 3 readings are at least 0_2C above prior 6 max`() {
        val cycleStart = 500L
        val bbtSeries = listOf(
            504L to 36.20,
            505L to 36.30,
            506L to 36.25,
            507L to 36.40, // max of prior 6 = 36.40
            508L to 36.35,
            509L to 36.30,
            510L to 36.60, // >= 36.60
            511L to 36.65, // >= 36.60
            512L to 36.70  // >= 36.60
        )

        val shift = CyclePredictionEngine.detectThreeOverSixCoverline(bbtSeries, cycleStart)
        assertTrue(shift.confirmed)
        assertNotNull(shift.coverlineC)
        assertEquals(36.45, shift.coverlineC!!, 0.0001)
        assertEquals(510L, shift.shiftEpochDay)

        val prediction = CyclePredictionEngine.predictCycle(
            lifeStage = LifeStage.IRREGULAR_PCOS,
            cycleStartsEpochDays = listOf(cycleStart),
            defaultCycleLength = 35,
            defaultPeriodLength = 5,
            bbtSeriesLast30Days = bbtSeries,
            todayEpochDay = 513L
        )
        assertTrue(prediction.ovulationConfirmedByBbt)
        assertEquals(CyclePhase.LUTEAL, prediction.phase)
    }

    @Test
    fun `BBT 3-over-6 does not confirm if 3rd elevated temperature dips or fewer than 9 points`() {
        val cycleStart = 500L
        val shortSeries = listOf(
            504L to 36.20, 505L to 36.25, 506L to 36.30, 507L to 36.35,
            508L to 36.30, 509L to 36.35, 510L to 36.60, 511L to 36.65
        )
        assertFalse(CyclePredictionEngine.detectThreeOverSixCoverline(shortSeries, cycleStart).confirmed)

        val dipSeries = shortSeries + (512L to 36.54) // needs >= 36.55 (36.35 + 0.2)
        assertFalse(CyclePredictionEngine.detectThreeOverSixCoverline(dipSeries, cycleStart).confirmed)
    }

    @Test
    fun `civil epochDay predictions stay invariant across DST transitions and time zones`() {
        // US Spring Forward 2024-03-10 & Fall Back 2024-11-03
        val springStart = EpochDateUtil.toEpochDay(2024, 3, 1)
        val springEnd = EpochDateUtil.toEpochDay(2024, 3, 29)
        assertEquals(28L, springEnd - springStart)

        val fallStart = EpochDateUtil.toEpochDay(2024, 10, 20)
        val fallEnd = EpochDateUtil.toEpochDay(2024, 11, 17)
        assertEquals(28L, fallEnd - fallStart)

        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        val nyPred = CyclePredictionEngine.predictCycle(
            LifeStage.REGULAR_CYCLE,
            listOf(springStart, springEnd),
            28,
            5,
            emptyList(),
            todayEpochDay = EpochDateUtil.toEpochDay(2024, 4, 5)
        )

        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        val tokyoPred = CyclePredictionEngine.predictCycle(
            LifeStage.REGULAR_CYCLE,
            listOf(springStart, springEnd),
            28,
            5,
            emptyList(),
            todayEpochDay = EpochDateUtil.toEpochDay(2024, 4, 5)
        )

        assertEquals(nyPred, tokyoPred)
        assertEquals("2024-03-29", EpochDateUtil.toDateKey(springEnd))
    }

    @Test
    fun `leap day and century leap year calendar arithmetic are exact`() {
        val feb28Leap = EpochDateUtil.toEpochDay(2024, 2, 28)
        val feb29Leap = EpochDateUtil.toEpochDay(2024, 2, 29)
        val mar1Leap = EpochDateUtil.toEpochDay(2024, 3, 1)
        assertEquals(feb28Leap + 1L, feb29Leap)
        assertEquals(feb29Leap + 1L, mar1Leap)
        assertEquals("2024-02-29", EpochDateUtil.toDateKey(feb29Leap))
        assertEquals(feb29Leap, EpochDateUtil.parseDateKey("2024-02-29"))
        assertEquals(Triple(2024, 2, 29), EpochDateUtil.fromEpochDay(feb29Leap))

        // Non-leap 2025 & 2100 vs 400-year leap 2000
        assertEquals(29, EpochDateUtil.daysInMonth(2024, 2))
        assertEquals(28, EpochDateUtil.daysInMonth(2025, 2))
        assertEquals(28, EpochDateUtil.daysInMonth(2100, 2))
        assertEquals(29, EpochDateUtil.daysInMonth(2000, 2))
        assertEquals(
            EpochDateUtil.toEpochDay(2025, 3, 1),
            EpochDateUtil.toEpochDay(2025, 2, 28) + 1L
        )

        // 28-day cycle crossing leap day 2024-02-29 lands on 2024-03-14, not 2024-03-15
        val cycleStart = EpochDateUtil.toEpochDay(2024, 2, 15)
        val pred = CyclePredictionEngine.predictCycle(
            LifeStage.REGULAR_CYCLE,
            listOf(cycleStart),
            28,
            5,
            emptyList(),
            todayEpochDay = feb29Leap
        )
        assertEquals(15, pred.currentCycleDay)
        assertEquals("2024-03-14", EpochDateUtil.toDateKey(pred.nextPeriodStartEpochDay!!))
    }

    @Test
    fun `irregular PCOS and perimenopause hide fixed ovulation highlights`() {
        val starts = listOf(100L, 134L, 175L)
        listOf(LifeStage.IRREGULAR_PCOS, LifeStage.PERIMENOPAUSE).forEach { stage ->
            val pred = CyclePredictionEngine.predictCycle(
                lifeStage = stage,
                cycleStartsEpochDays = starts,
                defaultCycleLength = 35,
                defaultPeriodLength = 5,
                bbtSeriesLast30Days = emptyList(),
                todayEpochDay = 195L
            )
            assertNull("Expected ovulationEstimateEpochDay == null for $stage", pred.ovulationEstimateEpochDay)
        }
    }

    @Test
    fun `formatPeriodEstimateSummary returns Overdue by N days when predicted start is past`() {
        val today = EpochDateUtil.toEpochDay(2026, 5, 10)
        val pastOneDay = today - 1L
        val pastFourDays = today - 4L
        val futureThreeDays = today + 3L

        assertEquals(
            "Overdue by 1 day (±3d)",
            CyclePredictionEngine.formatPeriodEstimateSummary(pastOneDay, 3, today)
        )
        assertEquals(
            "Overdue by 4 days (±4d)",
            CyclePredictionEngine.formatPeriodEstimateSummary(pastFourDays, 4, today)
        )
        assertTrue(
            CyclePredictionEngine.formatPeriodEstimateSummary(futureThreeDays, 3, today)!!
                .startsWith("Next period est.")
        )
    }

    @Test
    fun `BBT 3-over-6 requires 9 consecutive days without gaps`() {
        val cycleStart = 500L
        // 2-day gap between 505 and 508 breaks consecutive baseline window
        val gappedSeries = listOf(
            502L to 36.20,
            503L to 36.25,
            504L to 36.30,
            505L to 36.25,
            508L to 36.30,
            509L to 36.35,
            510L to 36.65,
            511L to 36.70,
            512L to 36.75
        )
        assertFalse(CyclePredictionEngine.detectThreeOverSixCoverline(gappedSeries, cycleStart).confirmed)

        // Duplicate same-day entries must not masquerade as extra consecutive days
        val duplicateDays = listOf(
            504L to 36.20,
            504L to 36.22,
            505L to 36.25,
            506L to 36.30,
            507L to 36.30,
            508L to 36.28,
            509L to 36.60,
            510L to 36.65,
            511L to 36.70
        )
        assertFalse(CyclePredictionEngine.detectThreeOverSixCoverline(duplicateDays, cycleStart).confirmed)
    }
}
