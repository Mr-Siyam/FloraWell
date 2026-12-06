package com.example.domain

sealed class AiQuotaDecision {
    data class Allowed(val nextDailyCount: Int) : AiQuotaDecision()
    data class Blocked(val reason: String) : AiQuotaDecision()
}

/**
 * Pure policy enforcing client-side cooldown and 5/day AI generation quota.
 * Tested independently of Android UI / Firebase runtime.
 */
object AiUsageQuotaPolicy {
    const val COOLDOWN_MS = 60_000L
    const val DAILY_QUOTA = 5

    fun evaluate(
        todayKey: String,
        lastQuotaDateKey: String,
        lastDailyCount: Int,
        lastRequestMs: Long,
        nowMs: Long
    ): AiQuotaDecision {
        val elapsedMs = nowMs - lastRequestMs
        if (elapsedMs in 0 until COOLDOWN_MS) {
            val waitSec = ((COOLDOWN_MS - elapsedMs) / 1000L) + 1L
            return AiQuotaDecision.Blocked(
                "Please wait ${waitSec}s before requesting another personalized insight."
            )
        }
        val currentDailyCount = if (lastQuotaDateKey == todayKey) lastDailyCount.coerceAtLeast(0) else 0
        if (currentDailyCount >= DAILY_QUOTA) {
            return AiQuotaDecision.Blocked(
                "Daily limit reached ($DAILY_QUOTA insights/day) to protect service quota. Offline cycle insights and tracking remain available."
            )
        }
        return AiQuotaDecision.Allowed(nextDailyCount = currentDailyCount + 1)
    }
}
