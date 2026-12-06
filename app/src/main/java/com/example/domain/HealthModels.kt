package com.example.domain

import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

enum class LifeStage(val label: String, val isPregnancyStage: Boolean, val supportsCyclePrediction: Boolean) {
    REGULAR_CYCLE("Cycle Tracking", false, true),
    IRREGULAR_PCOS("Irregular / PCOS", false, true),
    TTC("Trying to Conceive", false, true),
    PERIMENOPAUSE("Perimenopause", false, true),
    PREGNANCY("Pregnancy", true, false),
    POSTPARTUM("Postpartum & Recovery", false, false),
    RECOVERY("Recovery & Return", false, true)
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Daylight"),
    DARK("Nocturnal")
}

enum class UnitSystem(val label: String) {
    METRIC("Metric (°C, kg, ml)"),
    IMPERIAL("Imperial (°F, lb, oz)")
}

enum class FlowLevel(val label: String, val weight: Int) {
    NONE("None", 0),
    SPOTTING("Spotting", 1),
    LIGHT("Light", 2),
    MEDIUM("Medium", 3),
    HEAVY("Heavy", 4),
    SOAKING("Soaking Hourly", 5)
}

enum class TestResult(val label: String) {
    NONE("Not tested"),
    NEGATIVE("Negative"),
    HIGH("High (LH)"),
    PEAK("Peak (LH)"),
    FAINT("Faint Positive"),
    POSITIVE("Positive")
}

enum class CyclePhase(val label: String, val summary: String) {
    MENSTRUAL("Menstrual Phase", "Restorative days — prioritize warmth, iron-rich foods, and gentle rest."),
    FOLLICULAR("Follicular Phase", "Estrogen rises steadily — energy and focus often feel brighter."),
    OVULATORY("Ovulatory Window", "Estimated mid-cycle transition — confirm shifts with BBT or LH logs."),
    LUTEAL("Luteal Phase", "Progesterone peaks — support calm sleep, magnesium, and steady hydration."),
    IRREGULAR_OBSERVATION("Pattern Observation", "Variable rhythm — tracking symptoms and BBT builds personal clarity."),
    PREGNANCY_JOURNEY("Pregnancy Journey", "Week-by-week nourishment, movement, and prenatal check-ins."),
    POSTPARTUM_CARE("Postpartum & Recovery", "Gentle physical healing, hydration, rest, and emotional support.")
}

enum class RedFlagSeverity {
    URGENT_CARE,
    CLINICIAN_SOON,
    CRISIS_SUPPORT
}

data class ClinicalRedFlag(
    val id: String,
    val severity: RedFlagSeverity,
    val title: String,
    val guidance: String,
    val actionLabel: String,
    val dialNumber: String? = null,
    val dialLabel: String? = null
)

data class CyclePrediction(
    val currentCycleDay: Int,
    val phase: CyclePhase,
    val weightedCycleLength: Int,
    val confidenceRangeDays: Int,
    val nextPeriodStartEpochDay: Long?,
    val ovulationEstimateEpochDay: Long?,
    val ovulationConfirmedByBbt: Boolean,
    val coverlineTempC: Double?,
    val cycleHistoryCount: Int,
    val safetyDisclaimer: String = "Cycle estimates are informational only and must never be used to identify 'safe days' or prevent pregnancy."
)

data class PregnancyMilestone(
    val gestationalWeek: Int,
    val gestationalDay: Int,
    val trimester: Int,
    val daysRemaining: Int,
    val progressFraction: Float,
    val sizeComparison: String,
    val developmentNote: String
)

/**
 * Strictly anonymized aggregate payload permitted for opt-in Firebase AI Logic requests.
 * Contains ZERO private journal text, names, or exact dates.
 */
data class AnonymizedWellnessSummary(
    val lifeStageLabel: String,
    val phaseOrWeekLabel: String,
    val averageCycleDays: Int?,
    val topSymptomsLast14Days: List<String>,
    val averageSleepHours: Double?,
    val averageSteps: Int?,
    val averageRestingHr: Int?,
    val hydrationAdherencePercent: Int
)

data class ContractionEntry(
    val startEpochMs: Long,
    val durationSec: Int
)

object UnitFormatters {
    fun formatTemp(celsius: Double, unitSystem: UnitSystem): String {
        return if (unitSystem == UnitSystem.IMPERIAL) {
            val f = celsius * 9.0 / 5.0 + 32.0
            String.format(Locale.getDefault(), "%.1f °F", f)
        } else {
            String.format(Locale.getDefault(), "%.2f °C", celsius)
        }
    }

    fun formatWeight(kg: Double, unitSystem: UnitSystem): String {
        return if (unitSystem == UnitSystem.IMPERIAL) {
            val lb = kg * 2.20462
            String.format(Locale.getDefault(), "%.1f lb", lb)
        } else {
            String.format(Locale.getDefault(), "%.1f kg", kg)
        }
    }

    fun formatWater(ml: Int, unitSystem: UnitSystem): String {
        return if (unitSystem == UnitSystem.IMPERIAL) {
            val oz = (ml / 29.5735).roundToInt()
            "$oz oz"
        } else {
            "$ml ml"
        }
    }
}

/**
 * API-24-compatible civil date / epochDay utility (Howard Hinnant algorithm).
 */
object EpochDateUtil {
    fun todayEpochDay(): Long {
        val cal = Calendar.getInstance()
        return toEpochDay(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun toEpochDay(year: Int, month: Int, day: Int): Long {
        var y = year
        val m = month
        if (m <= 2) y -= 1
        val era = if (y >= 0) y / 400 else (y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468L
    }

    fun fromEpochDay(epochDay: Long): Triple<Int, Int, Int> {
        val z = epochDay + 719468L
        val era = if (z >= 0) z / 146097L else (z - 146096L) / 146097L
        val doe = (z - era * 146097L).toInt()
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        var y = yoe + era.toInt() * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = mp + (if (mp < 10) 3 else -9)
        if (m <= 2) y += 1
        return Triple(y, m, d)
    }

    fun toDateKey(epochDay: Long): String {
        val (y, m, d) = fromEpochDay(epochDay)
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }

    fun parseDateKey(dateKey: String): Long? {
        val parts = dateKey.split("-")
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        return toEpochDay(y, m, d)
    }

    fun formatShortDate(epochDay: Long): String {
        val (y, m, d) = fromEpochDay(epochDay)
        val monthNames = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val mName = monthNames.getOrElse(m - 1) { "Jan" }
        return "$mName $d, $y"
    }

    fun formatMonthDay(epochDay: Long): String {
        val (_, m, d) = fromEpochDay(epochDay)
        val monthNames = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        return "${monthNames.getOrElse(m - 1) { "Jan" }} $d"
    }

    fun dayOfWeekIndex(epochDay: Long): Int {
        // 1970-01-01 (epochDay 0) was Thursday (4). Return 0=Sun..6=Sat
        return (((epochDay + 4) % 7 + 7) % 7).toInt()
    }

    fun daysInMonth(year: Int, month: Int): Int {
        return when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
            else -> 30
        }
    }
}
