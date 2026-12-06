package com.example.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiUsageQuotaPolicyTest {

    @Test
    fun `allows up to 5 requests per day and blocks the 6th until date rolls over`() {
        val today = "2026-05-10"
        val tomorrow = "2026-05-11"
        val baseMs = 1_778_400_000_000L
        val afterCooldownMs = baseMs + AiUsageQuotaPolicy.COOLDOWN_MS + 1_000L

        // Counts 0..4 on the same day are allowed (producing nextDailyCount 1..5)
        for (existingCount in 0..4) {
            val decision = AiUsageQuotaPolicy.evaluate(
                todayKey = today,
                lastQuotaDateKey = today,
                lastDailyCount = existingCount,
                lastRequestMs = baseMs,
                nowMs = afterCooldownMs
            )
            assertTrue("Expected count=$existingCount to be allowed", decision is AiQuotaDecision.Allowed)
            assertEquals(existingCount + 1, (decision as AiQuotaDecision.Allowed).nextDailyCount)
        }

        // Exact 5/day cap: once 5 have been used today, the next request is blocked
        val atCap = AiUsageQuotaPolicy.evaluate(
            todayKey = today,
            lastQuotaDateKey = today,
            lastDailyCount = 5,
            lastRequestMs = baseMs,
            nowMs = afterCooldownMs
        )
        assertTrue(atCap is AiQuotaDecision.Blocked)
        assertTrue((atCap as AiQuotaDecision.Blocked).reason.contains("5 insights/day"))

        // Next calendar day resets daily count to 0 -> allowed with nextDailyCount = 1
        val nextDay = AiUsageQuotaPolicy.evaluate(
            todayKey = tomorrow,
            lastQuotaDateKey = today,
            lastDailyCount = 5,
            lastRequestMs = baseMs,
            nowMs = afterCooldownMs
        )
        assertEquals(AiQuotaDecision.Allowed(1), nextDay)
    }

    @Test
    fun `enforces 60-second cooldown between consecutive AI requests`() {
        val baseMs = 1_778_400_000_000L
        val withinCooldown = AiUsageQuotaPolicy.evaluate(
            todayKey = "2026-05-10",
            lastQuotaDateKey = "2026-05-10",
            lastDailyCount = 1,
            lastRequestMs = baseMs,
            nowMs = baseMs + 59_999L
        )
        assertTrue(withinCooldown is AiQuotaDecision.Blocked)
        assertTrue((withinCooldown as AiQuotaDecision.Blocked).reason.contains("Please wait"))

        val exactCooldownElapsed = AiUsageQuotaPolicy.evaluate(
            todayKey = "2026-05-10",
            lastQuotaDateKey = "2026-05-10",
            lastDailyCount = 1,
            lastRequestMs = baseMs,
            nowMs = baseMs + 60_000L
        )
        assertEquals(AiQuotaDecision.Allowed(2), exactCooldownElapsed)
    }
}
