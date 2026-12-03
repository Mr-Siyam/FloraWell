package com.example.domain

data class WellnessArticle(
    val id: String,
    val title: String,
    val category: String,
    val readMinutes: Int,
    val summary: String,
    val keyPoints: List<String>,
    val isPregnancyTopic: Boolean = false
)

object WellnessLibrary {
    val articles: List<WellnessArticle> = listOf(
        WellnessArticle(
            id = "bbt_coverline",
            title = "Understanding BBT & the 3-over-6 Coverline Rule",
            category = "Hormonal Literacy",
            readMinutes = 4,
            summary = "How resting morning basal body temperature reveals progesterone shifts after ovulation.",
            keyPoints = listOf(
                "Measure immediately upon waking before standing, speaking, or drinking water.",
                "Progesterone raises resting temperature by ~0.2°C–0.5°C after ovulation occurs.",
                "Three consecutive readings at least 0.2°C above the previous six confirm a thermal shift.",
                "BBT confirms ovulation retrospectively and is not a contraceptive method."
            )
        ),
        WellnessArticle(
            id = "luteal_support",
            title = "Nourishing Your Luteal Phase & Rest",
            category = "Cycle Nutrition",
            readMinutes = 3,
            summary = "Gentle complex carbs, magnesium, and evening wind-down habits during premenstrual days.",
            keyPoints = listOf(
                "Pair leafy greens, pumpkin seeds, and legumes to support magnesium and B6 intake.",
                "Aim for consistent sleep onset as core temperature stays slightly elevated.",
                "Swap intense sprints for restorative walks, yoga, or mobility if fatigue rises."
            )
        ),
        WellnessArticle(
            id = "pcos_irregular",
            title = "Tracking Irregular Cycles & PCOS Patterns",
            category = "Hormonal Health",
            readMinutes = 5,
            summary = "Why longer or variable cycles need wider prediction bands and symptom-first insights.",
            keyPoints = listOf(
                "Weighted averages widen confidence windows automatically when cycle variance grows.",
                "Combine cervical fluid observations and LH strips with BBT to spot delayed ovulation.",
                "Track sleep, resting heart rate, and energy trends across 90-day windows for your clinician."
            )
        ),
        WellnessArticle(
            id = "trimester_hydration",
            title = "Trimester Hydration, Iron & Daily Movement",
            category = "Pregnancy Wellness",
            readMinutes = 4,
            summary = "Practical daily benchmarks supporting blood volume expansion and comfort across trimesters.",
            keyPoints = listOf(
                "Sip fluids steadily across the day; pair iron-rich meals with vitamin C.",
                "Count fetal kicks during baby's active window in the third trimester (aiming for 10 in 2 hours).",
                "Contact your maternity team promptly for sudden swelling, visual changes, or reduced movement."
            ),
            isPregnancyTopic = true
        ),
        WellnessArticle(
            id = "postpartum_compassion",
            title = "Gentle Recovery: Postpartum & Pregnancy Loss Care",
            category = "Recovery & Care",
            readMinutes = 4,
            summary = "Physical healing checkpoints, emotional check-ins, and knowing when to reach out.",
            keyPoints = listOf(
                "Monitor bleeding volume, fever, blood pressure, and persistent mood shifts during recovery.",
                "Use FloraWell's privacy toggle to hide pregnancy content whenever you need gentle space.",
                "Postpartum Support International offers 24/7 confidential support at 1-800-944-4773."
            )
        )
    )
}
