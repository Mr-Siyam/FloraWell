package com.example.domain

/**
 * Pure deterministic clinical safety & crisis screening engine.
 * NEVER delegates urgent red-flag triage to an LLM.
 */
object DeterministicRedFlagEngine {

    private val CRISIS_KEYWORDS = listOf(
        "kill myself", "suicide", "end my life", "self harm", "hurt myself",
        "want to die", "no reason to live"
    )

    fun evaluateDailyLog(
        lifeStage: LifeStage,
        flowLevel: FlowLevel,
        symptoms: Set<String>,
        bbtCelsius: Double?,
        systolicBp: Int?,
        diastolicBp: Int?,
        kickCount: Int?,
        gestationalWeek: Int?,
        contractions: List<ContractionEntry>,
        privateNote: String
    ): List<ClinicalRedFlag> {
        val flags = mutableListOf<ClinicalRedFlag>()

        // 1. Deterministic self-harm / crisis language check
        val lowerNote = privateNote.lowercase()
        if (CRISIS_KEYWORDS.any { it in lowerNote }) {
            flags.add(
                ClinicalRedFlag(
                    id = "crisis_support",
                    severity = RedFlagSeverity.CRISIS_SUPPORT,
                    title = "You Are Not Alone — Support Is Available",
                    guidance = "If you are feeling overwhelmed or having thoughts of self-harm, please reach out right now. Free, confidential support is available 24/7 via 988 (US/Canada), 111/999 (UK), or your local emergency helpline.",
                    actionLabel = "View Crisis Helplines"
                )
            )
        }

        // 2. Soaking heavy bleeding
        if (flowLevel == FlowLevel.SOAKING || "Soaking pad hourly" in symptoms) {
            flags.add(
                ClinicalRedFlag(
                    id = "heavy_bleeding",
                    severity = RedFlagSeverity.URGENT_CARE,
                    title = "Heavy Bleeding Alert",
                    guidance = "Soaking through a pad or tampon every hour for 2+ hours—or any heavy bleeding during pregnancy or postpartum—requires prompt medical evaluation.",
                    actionLabel = "Seek Urgent Care"
                )
            )
        }

        // 3. Pregnancy preeclampsia triad (severe headache + vision changes / sudden swelling / high BP)
        if (lifeStage.isPregnancyStage || lifeStage == LifeStage.POSTPARTUM) {
            val highBp = (systolicBp != null && systolicBp >= 140) || (diastolicBp != null && diastolicBp >= 90)
            val neuroVisual = "Severe headache" in symptoms && ("Vision changes" in symptoms || "Sudden swelling" in symptoms)
            if (highBp || neuroVisual) {
                flags.add(
                    ClinicalRedFlag(
                        id = "bp_preeclampsia",
                        severity = RedFlagSeverity.URGENT_CARE,
                        title = "Blood Pressure & Headache Warning",
                        guidance = "Elevated blood pressure (>=140/90) or severe headache with vision changes or sudden swelling during pregnancy or postpartum should be checked immediately by your OB/midwife or urgent care.",
                        actionLabel = "Contact OB / Urgent Care"
                    )
                )
            }
        }

        // 4. Reduced fetal movement after 24 weeks
        if (lifeStage.isPregnancyStage && (gestationalWeek ?: 0) >= 24 && kickCount != null && kickCount in 0..9) {
            flags.add(
                ClinicalRedFlag(
                    id = "reduced_kicks",
                    severity = RedFlagSeverity.URGENT_CARE,
                    title = "Fewer Than 10 Kicks Logged",
                    guidance = "If your baby has fewer than 10 movements in 2 hours during an active kick-count session, contact your maternity triage unit or midwife right away—do not wait until tomorrow.",
                    actionLabel = "Call Maternity Triage"
                )
            )
        }

        // 5. 5-1-1 contraction pattern or preterm contractions
        if (lifeStage.isPregnancyStage && CyclePredictionEngine.isFiveOneOnePattern(contractions)) {
            val isPreterm = (gestationalWeek ?: 40) < 37
            flags.add(
                ClinicalRedFlag(
                    id = "contractions_511",
                    severity = RedFlagSeverity.URGENT_CARE,
                    title = if (isPreterm) "Preterm Contraction Pattern" else "5-1-1 Labor Pattern Detected",
                    guidance = if (isPreterm) {
                        "Regular contractions before 37 weeks warrant immediate maternity triage evaluation."
                    } else {
                        "Your contractions match a consistent 5-1-1 pattern. Call your birth team or hospital triage for next steps."
                    },
                    actionLabel = "Call Birth Team"
                )
            )
        }

        // 6. High fever or chest pain / severe one-sided pelvic pain
        if ((bbtCelsius != null && bbtCelsius >= 38.0) || "Fever" in symptoms) {
            flags.add(
                ClinicalRedFlag(
                    id = "high_fever",
                    severity = RedFlagSeverity.CLINICIAN_SOON,
                    title = "Elevated Temperature Logged",
                    guidance = "A temperature of 38.0°C (100.4°F) or higher, especially during pregnancy or postpartum, should be reviewed promptly with a healthcare provider.",
                    actionLabel = "Clinician Guidance"
                )
            )
        }

        if ("Chest pain" in symptoms || "Severe pelvic pain" in symptoms) {
            flags.add(
                ClinicalRedFlag(
                    id = "acute_pain",
                    severity = RedFlagSeverity.URGENT_CARE,
                    title = "Acute Pain Warning",
                    guidance = "Chest pain, shortness of breath, or sudden severe one-sided pelvic pain needs immediate emergency medical evaluation.",
                    actionLabel = "Seek Emergency Care"
                )
            )
        }

        return flags
    }

    /**
     * Community pre-publish safety filter for crisis language, PII, and profanity/harassment.
     */
    data class CommunityScanResult(
        val blockedForCrisis: Boolean,
        val blockedReason: String?
    )

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val PHONE_REGEX = Regex("\\b(?:\\+?\\d{1,3}[\\s.-]?)?(?:\\(?\\d{3}\\)?[\\s.-]?)\\d{3}[\\s.-]?\\d{4}\\b")
    private val DISALLOWED_TERMS = listOf("kill yourself", "kys", "bleach cure", "drink bleach")

    fun scanCommunityText(title: String, body: String): CommunityScanResult {
        val combined = "$title $body".lowercase()
        if (CRISIS_KEYWORDS.any { it in combined }) {
            return CommunityScanResult(
                blockedForCrisis = true,
                blockedReason = "It sounds like you may be going through a difficult moment. Free, confidential support is available 24/7 at 988 (US/Canada) or Postpartum Support International (1-800-944-4773)."
            )
        }
        if (EMAIL_REGEX.containsMatchIn(combined) || PHONE_REGEX.containsMatchIn(combined)) {
            return CommunityScanResult(
                blockedForCrisis = false,
                blockedReason = "For your privacy, please remove email addresses or phone numbers before posting anonymously."
            )
        }
        if (DISALLOWED_TERMS.any { it in combined }) {
            return CommunityScanResult(
                blockedForCrisis = false,
                blockedReason = "This post contains unsafe or harmful content that violates FloraWell Community Guidelines."
            )
        }
        return CommunityScanResult(blockedForCrisis = false, blockedReason = null)
    }
}
