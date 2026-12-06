package com.example.domain

import java.util.Locale

data class RegionHelplines(
    val emergencyNumber: String?,
    val emergencyLabel: String,
    val crisisNumber: String?,
    val crisisLabel: String?,
    val summaryText: String
)

data class SupportedEmergencyRegion(
    val countryCode: String,
    val displayName: String,
    val helplines: RegionHelplines
)

object EmergencyContactProvider {
    const val GENERIC_OVERRIDE_CODE = "OTHER"

    private val US_HELPLINES = RegionHelplines(
        emergencyNumber = "911",
        emergencyLabel = "Call 911",
        crisisNumber = "988",
        crisisLabel = "Call 988 Helpline",
        summaryText = "Free, confidential support is available 24/7 via 988 or emergency services at 911."
    )

    private val CA_HELPLINES = RegionHelplines(
        emergencyNumber = "911",
        emergencyLabel = "Call 911",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency services at 911 or your provincial crisis support helpline right away."
    )

    private val GB_HELPLINES = RegionHelplines(
        emergencyNumber = "999",
        emergencyLabel = "Call 999",
        crisisNumber = "111",
        crisisLabel = "Call NHS 111",
        summaryText = "Free, confidential support is available 24/7 via NHS 111, Samaritans (116 123), or 999 in an emergency."
    )

    private val AU_HELPLINES = RegionHelplines(
        emergencyNumber = "000",
        emergencyLabel = "Call 000",
        crisisNumber = "131114",
        crisisLabel = "Call Lifeline 13 11 14",
        summaryText = "Free, confidential support is available 24/7 via Lifeline (13 11 14) or emergency services at 000."
    )

    private val NZ_HELPLINES = RegionHelplines(
        emergencyNumber = "111",
        emergencyLabel = "Call 111",
        crisisNumber = "1737",
        crisisLabel = "Call 1737",
        summaryText = "Free, confidential support is available 24/7 via 1737 or emergency services at 111."
    )

    private val EU_112_HELPLINES = RegionHelplines(
        emergencyNumber = "112",
        emergencyLabel = "Call 112",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency services at 112 or your national mental health helpline right away."
    )

    // TODO(verify-helpline): verify national JP crisis support short code (e.g. #7119 / TELL) before enabling direct crisis dial
    private val JP_HELPLINES = RegionHelplines(
        emergencyNumber = "119",
        emergencyLabel = "Call 119",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency medical services at 119 or your national mental health helpline right away."
    )

    // TODO(verify-helpline): verify KR national crisis hotline short code (e.g. 109) before enabling direct crisis dial
    private val KR_HELPLINES = RegionHelplines(
        emergencyNumber = "119",
        emergencyLabel = "Call 119",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency medical services at 119 or your national mental health helpline right away."
    )

    // TODO(verify-helpline): verify SG national crisis helpline (e.g. 1767) dialing rules before enabling direct crisis dial
    private val SG_HELPLINES = RegionHelplines(
        emergencyNumber = "995",
        emergencyLabel = "Call 995",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency ambulance services at 995 or your national mental health helpline right away."
    )

    // TODO(verify-helpline): verify IN Tele-MANAS (14416 / 1800-891-4416) regional availability before enabling direct crisis dial
    private val IN_HELPLINES = RegionHelplines(
        emergencyNumber = "112",
        emergencyLabel = "Call 112",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency services at 112 or your national mental health helpline right away."
    )

    // TODO(verify-helpline): verify BR CVV (188) toll-free routing across carriers before enabling direct crisis dial
    private val BR_HELPLINES = RegionHelplines(
        emergencyNumber = "192",
        emergencyLabel = "Call 192",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to SAMU emergency medical services at 192 or your national mental health helpline right away."
    )

    // TODO(verify-helpline): verify MX Linea de la Vida national helpline dialing format before enabling direct crisis dial
    private val MX_HELPLINES = RegionHelplines(
        emergencyNumber = "911",
        emergencyLabel = "Call 911",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency services at 911 or your national mental health helpline right away."
    )

    // TODO(verify-helpline): verify ZA 24h mental health crisis hotline number before enabling direct crisis dial
    private val ZA_HELPLINES = RegionHelplines(
        emergencyNumber = "10177",
        emergencyLabel = "Call 10177",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to ambulance emergency services at 10177 or your local mental health helpline right away."
    )

    // TODO(verify-helpline): verify AE national mental health helpline short code before enabling direct crisis dial
    private val AE_HELPLINES = RegionHelplines(
        emergencyNumber = "998",
        emergencyLabel = "Call 998",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to ambulance emergency services at 998 or your local mental health helpline right away."
    )

    // TODO(verify-helpline): verify IL crisis support short code (e.g. 1201) before enabling direct crisis dial
    private val IL_HELPLINES = RegionHelplines(
        emergencyNumber = "101",
        emergencyLabel = "Call 101",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency medical services at 101 or your national mental health helpline right away."
    )

    // TODO(verify-helpline): verify TW national crisis hotline short code (e.g. 1925) before enabling direct crisis dial
    private val TW_HELPLINES = RegionHelplines(
        emergencyNumber = "119",
        emergencyLabel = "Call 119",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "Reach out to emergency medical services at 119 or your national mental health helpline right away."
    )

    val GENERIC_FALLBACK = RegionHelplines(
        emergencyNumber = null,
        emergencyLabel = "Open Phone Dialer",
        crisisNumber = null,
        crisisLabel = null,
        summaryText = "If you are in distress or danger, please call your local emergency number or contact a nearby healthcare provider."
    )

    private val EU_112_COUNTRY_NAMES = listOf(
        "AT" to "Austria",
        "BE" to "Belgium",
        "BG" to "Bulgaria",
        "HR" to "Croatia",
        "CY" to "Cyprus",
        "CZ" to "Czechia",
        "DK" to "Denmark",
        "EE" to "Estonia",
        "FI" to "Finland",
        "FR" to "France",
        "DE" to "Germany",
        "GR" to "Greece",
        "HU" to "Hungary",
        "IE" to "Ireland",
        "IT" to "Italy",
        "LV" to "Latvia",
        "LT" to "Lithuania",
        "LU" to "Luxembourg",
        "MT" to "Malta",
        "NL" to "Netherlands",
        "PL" to "Poland",
        "PT" to "Portugal",
        "RO" to "Romania",
        "SK" to "Slovakia",
        "SI" to "Slovenia",
        "ES" to "Spain",
        "SE" to "Sweden",
        "NO" to "Norway",
        "IS" to "Iceland",
        "CH" to "Switzerland"
    )

    val SUPPORTED_REGIONS: List<SupportedEmergencyRegion> = buildList {
        add(SupportedEmergencyRegion("US", "United States", US_HELPLINES))
        add(SupportedEmergencyRegion("CA", "Canada", CA_HELPLINES))
        add(SupportedEmergencyRegion("GB", "United Kingdom", GB_HELPLINES))
        add(SupportedEmergencyRegion("AU", "Australia", AU_HELPLINES))
        add(SupportedEmergencyRegion("NZ", "New Zealand", NZ_HELPLINES))
        EU_112_COUNTRY_NAMES.forEach { (code, name) ->
            add(SupportedEmergencyRegion(code, name, EU_112_HELPLINES))
        }
        add(SupportedEmergencyRegion("JP", "Japan", JP_HELPLINES))
        add(SupportedEmergencyRegion("KR", "South Korea", KR_HELPLINES))
        add(SupportedEmergencyRegion("SG", "Singapore", SG_HELPLINES))
        add(SupportedEmergencyRegion("IN", "India", IN_HELPLINES))
        add(SupportedEmergencyRegion("BR", "Brazil", BR_HELPLINES))
        add(SupportedEmergencyRegion("MX", "Mexico", MX_HELPLINES))
        add(SupportedEmergencyRegion("ZA", "South Africa", ZA_HELPLINES))
        add(SupportedEmergencyRegion("AE", "United Arab Emirates", AE_HELPLINES))
        add(SupportedEmergencyRegion("IL", "Israel", IL_HELPLINES))
        add(SupportedEmergencyRegion("TW", "Taiwan", TW_HELPLINES))
    }

    private val REGION_LOOKUP: Map<String, RegionHelplines> =
        SUPPORTED_REGIONS.associate { it.countryCode to it.helplines } + ("UK" to GB_HELPLINES)

    fun resolveEffectiveCountryCode(
        overrideCode: String,
        deviceCountry: String = Locale.getDefault().country
    ): String {
        val cleanOverride = overrideCode.trim().uppercase(Locale.US)
        return if (cleanOverride.isNotEmpty()) cleanOverride else deviceCountry.trim().uppercase(Locale.US)
    }

    fun forLocale(countryCode: String = Locale.getDefault().country): RegionHelplines {
        val normalized = countryCode.trim().uppercase(Locale.US)
        if (normalized == GENERIC_OVERRIDE_CODE || normalized.isEmpty()) {
            return if (normalized == GENERIC_OVERRIDE_CODE) GENERIC_FALLBACK else GENERIC_FALLBACK
        }
        return REGION_LOOKUP[normalized] ?: GENERIC_FALLBACK
    }
}

/**
 * Pure deterministic clinical safety & crisis screening engine.
 * NEVER delegates urgent red-flag triage to an LLM.
 */
object DeterministicRedFlagEngine {

    private val CRISIS_KEYWORDS = listOf(
        "kill myself", "suicide", "end my life", "self harm", "hurt myself",
        "want to die", "no reason to live"
    )

    internal fun normalizeCrisisText(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("[-_\\u2010-\\u2015]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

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
        privateNote: String,
        kickSessionElapsedMinutes: Int? = null,
        countryCode: String = Locale.getDefault().country
    ): List<ClinicalRedFlag> {
        val flags = mutableListOf<ClinicalRedFlag>()
        val helplines = EmergencyContactProvider.forLocale(countryCode)

        // 1. Deterministic self-harm / crisis language check (normalized for hyphens & spacing)
        val normalizedNote = normalizeCrisisText(privateNote)
        if (CRISIS_KEYWORDS.any { it in normalizedNote }) {
            flags.add(
                ClinicalRedFlag(
                    id = "crisis_support",
                    severity = RedFlagSeverity.CRISIS_SUPPORT,
                    title = "You Are Not Alone — Support Is Available",
                    guidance = "If you are feeling overwhelmed or having thoughts of self harm, please reach out right now. ${helplines.summaryText}",
                    actionLabel = helplines.crisisLabel ?: "Open Phone Dialer",
                    dialNumber = helplines.crisisNumber ?: helplines.emergencyNumber,
                    dialLabel = helplines.crisisLabel ?: helplines.emergencyLabel
                )
            )
        }

        // 2. Bleeding escalations: ANY bleeding (LIGHT/MEDIUM/HEAVY/SOAKING) in pregnancy -> URGENT_CARE;
        //    outside pregnancy -> SOAKING or soaking hourly symptom -> URGENT_CARE.
        val isSoaking = flowLevel == FlowLevel.SOAKING || "Soaking pad hourly" in symptoms
        val isPregnancyBleeding = lifeStage.isPregnancyStage &&
            (flowLevel == FlowLevel.LIGHT || flowLevel == FlowLevel.MEDIUM || flowLevel == FlowLevel.HEAVY)
        if (isSoaking || isPregnancyBleeding) {
            flags.add(
                ClinicalRedFlag(
                    id = "heavy_bleeding",
                    severity = RedFlagSeverity.URGENT_CARE,
                    title = if (isPregnancyBleeding && !isSoaking) "Bleeding During Pregnancy Alert" else "Heavy Bleeding Alert",
                    guidance = if (lifeStage.isPregnancyStage) {
                        "Any vaginal bleeding during pregnancy requires prompt medical evaluation by your maternity provider or urgent care."
                    } else {
                        "Soaking through a pad or tampon every hour for 2+ hours—or any heavy bleeding postpartum—requires prompt medical evaluation."
                    },
                    actionLabel = "Seek Urgent Care",
                    dialNumber = helplines.emergencyNumber,
                    dialLabel = helplines.emergencyLabel
                )
            )
        }

        // 3a. Severe hypertension emergency (>= 180/120) applies across ALL life stages
        val severeBp = (systolicBp != null && systolicBp >= 180) || (diastolicBp != null && diastolicBp >= 120)
        if (severeBp) {
            flags.add(
                ClinicalRedFlag(
                    id = "severe_bp_crisis",
                    severity = RedFlagSeverity.URGENT_CARE,
                    title = "Severe Blood Pressure Emergency",
                    guidance = "A blood pressure reading of 180/120 mmHg or higher is a medical emergency. Seek emergency care immediately.",
                    actionLabel = "Call Emergency Care",
                    dialNumber = helplines.emergencyNumber,
                    dialLabel = helplines.emergencyLabel
                )
            )
        }

        // 3b. Pregnancy / postpartum preeclampsia triad (>= 140/90 or headache + vision/swelling)
        if (!severeBp && (lifeStage.isPregnancyStage || lifeStage == LifeStage.POSTPARTUM)) {
            val highBp = (systolicBp != null && systolicBp >= 140) || (diastolicBp != null && diastolicBp >= 90)
            val neuroVisual = "Severe headache" in symptoms && ("Vision changes" in symptoms || "Sudden swelling" in symptoms)
            if (highBp || neuroVisual) {
                flags.add(
                    ClinicalRedFlag(
                        id = "bp_preeclampsia",
                        severity = RedFlagSeverity.URGENT_CARE,
                        title = "Blood Pressure & Headache Warning",
                        guidance = "Elevated blood pressure (>=140/90) or severe headache with vision changes or sudden swelling during pregnancy or postpartum should be checked immediately by your OB/midwife or urgent care.",
                        actionLabel = "Contact OB / Urgent Care",
                        dialNumber = helplines.emergencyNumber,
                        dialLabel = helplines.emergencyLabel
                    )
                )
            }
        }

        // 4. Reduced fetal movement: at >= 28 weeks require 2h window (< 10 kicks); if due date/GA unknown, never skip silently
        if (lifeStage.isPregnancyStage && kickCount != null && kickCount in 0..9) {
            val week = gestationalWeek
            if (week == null) {
                val windowElapsed = (kickSessionElapsedMinutes ?: 0) >= 120
                flags.add(
                    ClinicalRedFlag(
                        id = "kick_unknown_gestational_age",
                        severity = if (windowElapsed) RedFlagSeverity.URGENT_CARE else RedFlagSeverity.CLINICIAN_SOON,
                        title = "Due Date Needed for Kick Tracking",
                        guidance = "Your due date / gestational age is not set yet. Set your due date for trimester-specific kick checks. If you notice reduced movement at any time, contact your provider now.",
                        actionLabel = "Contact Provider",
                        dialNumber = helplines.emergencyNumber,
                        dialLabel = helplines.emergencyLabel
                    )
                )
            } else if (week >= 28 && (kickSessionElapsedMinutes ?: 0) >= 120) {
                flags.add(
                    ClinicalRedFlag(
                        id = "reduced_kicks",
                        severity = RedFlagSeverity.URGENT_CARE,
                        title = "Fewer Than 10 Kicks in 2 Hours",
                        guidance = "Fewer than 10 fetal movements over a completed 2-hour kick-count window at >= 28 weeks warrants immediate contact with maternity triage or your midwife. If you notice reduced movement at any time, contact your provider now.",
                        actionLabel = "Call Maternity Triage",
                        dialNumber = helplines.emergencyNumber,
                        dialLabel = helplines.emergencyLabel
                    )
                )
            }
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
                    actionLabel = "Call Birth Team",
                    dialNumber = helplines.emergencyNumber,
                    dialLabel = helplines.emergencyLabel
                )
            )
        }

        // 6. Fever >= 38.0C: URGENT_CARE in pregnancy; CLINICIAN_SOON outside pregnancy
        if ((bbtCelsius != null && bbtCelsius >= 38.0) || "Fever" in symptoms) {
            flags.add(
                ClinicalRedFlag(
                    id = "high_fever",
                    severity = if (lifeStage.isPregnancyStage) RedFlagSeverity.URGENT_CARE else RedFlagSeverity.CLINICIAN_SOON,
                    title = if (lifeStage.isPregnancyStage) "Fever During Pregnancy Alert" else "Elevated Temperature Logged",
                    guidance = if (lifeStage.isPregnancyStage) {
                        "A fever of 38.0°C (100.4°F) or higher during pregnancy requires urgent clinical evaluation."
                    } else {
                        "A temperature of 38.0°C (100.4°F) or higher should be reviewed promptly with a healthcare provider."
                    },
                    actionLabel = if (lifeStage.isPregnancyStage) "Seek Urgent Care" else "Clinician Guidance",
                    dialNumber = if (lifeStage.isPregnancyStage) helplines.emergencyNumber else null,
                    dialLabel = if (lifeStage.isPregnancyStage) helplines.emergencyLabel else null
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
                    actionLabel = "Seek Emergency Care",
                    dialNumber = helplines.emergencyNumber,
                    dialLabel = helplines.emergencyLabel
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

    fun scanCommunityText(
        title: String,
        body: String,
        countryCode: String = Locale.getDefault().country
    ): CommunityScanResult {
        val rawCombined = "$title $body".lowercase(Locale.US)
        val normalized = normalizeCrisisText(rawCombined)
        if (CRISIS_KEYWORDS.any { it in normalized }) {
            val helplines = EmergencyContactProvider.forLocale(countryCode)
            return CommunityScanResult(
                blockedForCrisis = true,
                blockedReason = "It sounds like you may be going through a difficult moment. ${helplines.summaryText}"
            )
        }
        if (EMAIL_REGEX.containsMatchIn(rawCombined) || PHONE_REGEX.containsMatchIn(rawCombined)) {
            return CommunityScanResult(
                blockedForCrisis = false,
                blockedReason = "For your privacy, please remove email addresses or phone numbers before posting anonymously."
            )
        }
        if (DISALLOWED_TERMS.any { it in normalized }) {
            return CommunityScanResult(
                blockedForCrisis = false,
                blockedReason = "This post contains unsafe or harmful content that violates FloraWell Community Guidelines."
            )
        }
        return CommunityScanResult(blockedForCrisis = false, blockedReason = null)
    }
}
