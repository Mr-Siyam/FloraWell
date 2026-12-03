package com.example.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object CyclePredictionEngine {

    /**
     * Computes cycle predictions using a recency-weighted average of the last 3-6 non-outlier cycles,
     * standard-deviation confidence bands, and the BBT 3-over-6 coverline rule.
     * Never predicts or labels "safe days".
     */
    fun predictCycle(
        lifeStage: LifeStage,
        cycleStartsEpochDays: List<Long>,
        defaultCycleLength: Int,
        defaultPeriodLength: Int,
        bbtSeriesLast30Days: List<Pair<Long, Double>>, // sorted ascending by epochDay
        todayEpochDay: Long = EpochDateUtil.todayEpochDay()
    ): CyclePrediction {
        if (lifeStage.isPregnancyStage) {
            return CyclePrediction(
                currentCycleDay = 0,
                phase = CyclePhase.PREGNANCY_JOURNEY,
                weightedCycleLength = defaultCycleLength,
                confidenceRangeDays = 0,
                nextPeriodStartEpochDay = null,
                ovulationEstimateEpochDay = null,
                ovulationConfirmedByBbt = false,
                coverlineTempC = null,
                cycleHistoryCount = cycleStartsEpochDays.size
            )
        }
        if (lifeStage == LifeStage.POSTPARTUM) {
            return CyclePrediction(
                currentCycleDay = 0,
                phase = CyclePhase.POSTPARTUM_CARE,
                weightedCycleLength = defaultCycleLength,
                confidenceRangeDays = 0,
                nextPeriodStartEpochDay = null,
                ovulationEstimateEpochDay = null,
                ovulationConfirmedByBbt = false,
                coverlineTempC = null,
                cycleHistoryCount = cycleStartsEpochDays.size
            )
        }

        val sortedStarts = cycleStartsEpochDays.distinct().sorted()
        val rawLengths = sortedStarts.zipWithNext { a, b -> (b - a).toInt() }
            .filter { it in 18..65 } // Exclude glaring entry gaps/outliers for weighted baseline
            .takeLast(6)

        val weightedLength: Int
        val confidenceRange: Int

        if (rawLengths.size >= 2) {
            val weights = rawLengths.indices.map { it + 1 }
            val weightSum = weights.sum().toDouble()
            val weightedMean = rawLengths.zip(weights) { len, w -> len * w }.sum() / weightSum
            weightedLength = weightedMean.roundToInt().coerceIn(21, 55)

            val variance = rawLengths.map { (it - weightedMean) * (it - weightedMean) }.average()
            val stdDev = sqrt(variance)
            val baseRange = max(2, stdDev.roundToInt() + 1)
            confidenceRange = if (lifeStage == LifeStage.IRREGULAR_PCOS || lifeStage == LifeStage.PERIMENOPAUSE) {
                max(baseRange, 5).coerceAtMost(14)
            } else {
                baseRange.coerceAtMost(7)
            }
        } else {
            weightedLength = defaultCycleLength.coerceIn(21, 55)
            confidenceRange = if (lifeStage == LifeStage.IRREGULAR_PCOS || lifeStage == LifeStage.PERIMENOPAUSE) 7 else 3
        }

        val lastStart = sortedStarts.lastOrNull() ?: (todayEpochDay - 4)
        val currentCycleDay = max(1, (todayEpochDay - lastStart + 1).toInt())
        val nextPeriodStart = lastStart + weightedLength
        val ovulationEstimate = nextPeriodStart - 14L

        // BBT 3-over-6 coverline thermal shift confirmation
        val bbtConfirmation = detectThreeOverSixCoverline(bbtSeriesLast30Days, lastStart)

        val phase = when {
            lifeStage == LifeStage.IRREGULAR_PCOS || lifeStage == LifeStage.PERIMENOPAUSE -> {
                when {
                    currentCycleDay <= defaultPeriodLength -> CyclePhase.MENSTRUAL
                    bbtConfirmation.confirmed -> CyclePhase.LUTEAL
                    else -> CyclePhase.IRREGULAR_OBSERVATION
                }
            }
            currentCycleDay <= defaultPeriodLength -> CyclePhase.MENSTRUAL
            bbtConfirmation.confirmed -> CyclePhase.LUTEAL
            todayEpochDay in (ovulationEstimate - 2)..(ovulationEstimate + 1) -> CyclePhase.OVULATORY
            todayEpochDay < ovulationEstimate -> CyclePhase.FOLLICULAR
            else -> CyclePhase.LUTEAL
        }

        return CyclePrediction(
            currentCycleDay = currentCycleDay,
            phase = phase,
            weightedCycleLength = weightedLength,
            confidenceRangeDays = confidenceRange,
            nextPeriodStartEpochDay = nextPeriodStart,
            ovulationEstimateEpochDay = ovulationEstimate,
            ovulationConfirmedByBbt = bbtConfirmation.confirmed,
            coverlineTempC = bbtConfirmation.coverlineC,
            cycleHistoryCount = rawLengths.size
        )
    }

    data class BbtCoverlineResult(
        val confirmed: Boolean,
        val coverlineC: Double?,
        val shiftEpochDay: Long?
    )

    /**
     * Standard symptothermal 3-over-6 rule:
     * 3 consecutive BBT readings >= 0.2°C above the highest of the preceding 6 temperatures.
     */
    fun detectThreeOverSixCoverline(
        bbtSeries: List<Pair<Long, Double>>,
        cycleStartEpochDay: Long
    ): BbtCoverlineResult {
        val currentCyclePoints = bbtSeries
            .filter { it.first >= cycleStartEpochDay && it.second in 35.0..39.5 }
            .sortedBy { it.first }

        if (currentCyclePoints.size < 9) {
            return BbtCoverlineResult(false, null, null)
        }

        for (i in 6..(currentCyclePoints.size - 3)) {
            val prevSixMax = currentCyclePoints.subList(i - 6, i).maxOf { it.second }
            val coverline = prevSixMax + 0.05
            val nextThree = currentCyclePoints.subList(i, i + 3)
            if (nextThree.all { it.second >= prevSixMax + 0.2 }) {
                return BbtCoverlineResult(
                    confirmed = true,
                    coverlineC = coverline,
                    shiftEpochDay = nextThree.first().first
                )
            }
        }
        return BbtCoverlineResult(false, null, null)
    }

    fun calculatePregnancyMilestone(
        lmpEpochDay: Long?,
        dueEpochDay: Long?,
        todayEpochDay: Long = EpochDateUtil.todayEpochDay()
    ): PregnancyMilestone {
        val effectiveLmp = lmpEpochDay ?: (dueEpochDay?.minus(280L) ?: (todayEpochDay - 98L))
        val effectiveDue = dueEpochDay ?: (effectiveLmp + 280L)
        val elapsedDays = max(0, min(294, (todayEpochDay - effectiveLmp).toInt()))
        val week = (elapsedDays / 7).coerceIn(1, 42)
        val day = elapsedDays % 7
        val trimester = when {
            week <= 13 -> 1
            week <= 27 -> 2
            else -> 3
        }
        val daysRemaining = max(0, (effectiveDue - todayEpochDay).toInt())
        val progress = (elapsedDays / 280f).coerceIn(0.02f, 1f)

        val (fruit, note) = when {
            week <= 6 -> "Poppy seed & sweet pea" to "Early neural structures and tiny heartbeat rhythms begin forming."
            week <= 10 -> "Wild strawberry" to "Tiny fingers, eyelids, and gentle reflexes are taking shape."
            week <= 13 -> "Plum blossom" to "First trimester nears completion; placenta nourishment stabilizes."
            week <= 17 -> "Avocado pear" to "Soft movement begins and hearing pathways are developing."
            week <= 22 -> "Heirloom mango" to "Sleep-wake cycles settle; steady hydration supports amniotic balance."
            week <= 27 -> "Butternut squash" to "Lungs mature and kicks become more rhythmic and recognizable."
            week <= 32 -> "Coconut" to "Rapid brain growth; kick counting offers calm daily reassurance."
            week <= 37 -> "Golden pineapple" to "Baby practices breathing motions and gains steady cushioning weight."
            else -> "Watermelon" to "Full-term readiness — rest deeply and keep your care bag prepared."
        }

        return PregnancyMilestone(
            gestationalWeek = week,
            gestationalDay = day,
            trimester = trimester,
            daysRemaining = daysRemaining,
            progressFraction = progress,
            sizeComparison = fruit,
            developmentNote = note
        )
    }

    /**
     * Evaluates 5-1-1 active labor contraction rule:
     * Contractions <= 5 minutes apart, >= 45-60s duration, sustained across recent entries.
     */
    fun isFiveOneOnePattern(contractions: List<ContractionEntry>): Boolean {
        if (contractions.size < 4) return false
        val sorted = contractions.sortedBy { it.startEpochMs }.takeLast(6)
        val spanMinutes = (sorted.last().startEpochMs - sorted.first().startEpochMs) / 60_000.0
        val avgDurationSec = sorted.map { it.durationSec }.average()
        val intervalsMin = sorted.zipWithNext { a, b -> (b.startEpochMs - a.startEpochMs) / 60_000.0 }
        val avgIntervalMin = if (intervalsMin.isNotEmpty()) intervalsMin.average() else 99.0
        return avgDurationSec >= 45.0 && avgIntervalMin <= 5.5 && spanMinutes >= 20.0
    }
}
