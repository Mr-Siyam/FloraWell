package com.example.integrations

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.local.HealthLogEntity
import com.example.data.local.UserPreferences
import com.example.domain.CyclePrediction
import com.example.domain.EpochDateUtil
import com.example.domain.UnitFormatters
import java.io.File
import java.io.FileOutputStream

object PdfClinicalExporter {

    fun exportAndCreateShareIntent(
        context: Context,
        prefs: UserPreferences,
        prediction: CyclePrediction,
        logs: List<HealthLogEntity>
    ): Result<Intent> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "florawell_clinical_summary.pdf")

            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 portrait
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            val titlePaint = Paint().apply {
                color = Color.parseColor("#3A5A40")
                textSize = 20f
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            val headingPaint = Paint().apply {
                color = Color.parseColor("#1F2421")
                textSize = 13f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply {
                color = Color.parseColor("#333834")
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val subtlePaint = Paint().apply {
                color = Color.parseColor("#6B726D")
                textSize = 9.5f
            }

            var y = 52f
            val left = 44f

            canvas.drawText("FloraWell — Clinical Health Summary", left, y, titlePaint)
            y += 18f
            canvas.drawText(
                "Generated on ${EpochDateUtil.formatShortDate(EpochDateUtil.todayEpochDay())} · Prepared for clinician review",
                left, y, subtlePaint
            )
            y += 28f

            canvas.drawText("1. Life Stage & Cycle Overview", left, y, headingPaint)
            y += 18f
            canvas.drawText("Current Focus: ${prefs.lifeStage.label}", left, y, bodyPaint)
            y += 15f
            if (!prefs.lifeStage.isPregnancyStage && prediction.phase.name != "POSTPARTUM_CARE") {
                canvas.drawText(
                    "Weighted Cycle Length: ${prediction.weightedCycleLength} days (±${prediction.confidenceRangeDays}d) · Day ${prediction.currentCycleDay} (${prediction.phase.label})",
                    left, y, bodyPaint
                )
                y += 15f
                val bbtLine = if (prediction.ovulationConfirmedByBbt && prediction.coverlineTempC != null) {
                    "BBT 3-over-6 Thermal Shift Confirmed · Coverline ${UnitFormatters.formatTemp(prediction.coverlineTempC, prefs.unitSystem)}"
                } else {
                    "BBT Thermal Shift: Not yet confirmed in current cycle"
                }
                canvas.drawText(bbtLine, left, y, bodyPaint)
                y += 22f
            } else if (prefs.lifeStage.isPregnancyStage) {
                val dueStr = prefs.pregnancyDueEpochDay?.let { EpochDateUtil.formatShortDate(it) } ?: "Not set"
                canvas.drawText("Estimated Due Date: $dueStr", left, y, bodyPaint)
                y += 22f
            }

            canvas.drawText("2. Symptom & Observation Frequency (Last 30 Entries)", left, y, headingPaint)
            y += 18f
            val recentLogs = logs.take(30)
            val symptomCounts = recentLogs
                .flatMap { it.symptomsCsv.split(",") }
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(8)

            if (symptomCounts.isEmpty()) {
                canvas.drawText("No symptoms logged in this window.", left, y, bodyPaint)
                y += 16f
            } else {
                symptomCounts.forEach { (symptom, count) ->
                    canvas.drawText("• $symptom: $count day(s)", left + 8f, y, bodyPaint)
                    y += 14f
                }
            }
            y += 12f

            canvas.drawText("3. Recent Vital & Daily Logs (Last 12 Days)", left, y, headingPaint)
            y += 18f
            recentLogs.take(12).forEach { log ->
                if (y > 760f) return@forEach
                val bbtText = log.bbtCelsius?.let { UnitFormatters.formatTemp(it, prefs.unitSystem) } ?: "—"
                val bpText = if (log.systolicBp != null && log.diastolicBp != null) "${log.systolicBp}/${log.diastolicBp}" else "—"
                val line = "${log.dateKey} | Flow: ${log.flowLevel} | BBT: $bbtText | BP: $bpText | LH: ${log.lhTestResult} | Water: ${UnitFormatters.formatWater(log.waterMl, prefs.unitSystem)}"
                canvas.drawText(line, left, y, bodyPaint)
                y += 14f
            }

            y = 795f
            canvas.drawText(
                "Note: Private journal entries are intentionally excluded from this export unless manually shared.",
                left, y, subtlePaint
            )
            canvas.drawText(
                "Informational summary only; not a medical diagnosis or contraceptive guide.",
                left, y + 12f, subtlePaint
            )

            document.finishPage(page)
            FileOutputStream(pdfFile).use { out ->
                document.writeTo(out)
            }
            document.close()

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "FloraWell Clinical Summary")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Result.success(Intent.createChooser(shareIntent, "Share Clinical Summary PDF"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun cleanupExportCache(context: Context) {
        try {
            val exportDir = File(context.cacheDir, "exports")
            if (exportDir.exists()) {
                exportDir.listFiles()?.forEach { file -> file.delete() }
            }
        } catch (_: Exception) {
        }
    }
}
