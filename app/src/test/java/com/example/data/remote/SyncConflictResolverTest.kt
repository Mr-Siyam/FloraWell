package com.example.data.remote

import com.example.data.remote.SyncConflictResolver.PullResolution
import com.example.data.remote.SyncConflictResolver.PushResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConflictResolverTest {

    private val nowMs = 1_700_000_000_000L

    @Test
    fun `offline local edits beat older remote records and yield to newer remote edits`() {
        // Local record edited offline at now - 10s; remote was older (now - 60s)
        val pullOlderRemote = SyncConflictResolver.resolvePull(
            localUpdatedAtMs = nowMs - 10_000L,
            localDeletedAtMs = null,
            remoteUpdatedAtMs = nowMs - 60_000L,
            remoteDeletedAtMs = null,
            referenceNowMs = nowMs
        )
        assertEquals(PullResolution.KEEP_LOCAL, pullOlderRemote)

        val pushNewerLocal = SyncConflictResolver.resolvePush(
            localUpdatedAtMs = nowMs - 10_000L,
            localDeletedAtMs = null,
            remoteExists = true,
            remoteUpdatedAtMs = nowMs - 60_000L,
            remoteDeletedAtMs = null,
            referenceNowMs = nowMs
        )
        assertEquals(PushResolution.PUSH_RECORD, pushNewerLocal)

        // Newer remote edit arrives while device was offline -> remote wins pull; local push skips
        val pullNewerRemote = SyncConflictResolver.resolvePull(
            localUpdatedAtMs = nowMs - 60_000L,
            localDeletedAtMs = null,
            remoteUpdatedAtMs = nowMs - 5_000L,
            remoteDeletedAtMs = null,
            referenceNowMs = nowMs
        )
        assertEquals(PullResolution.APPLY_UPSERT, pullNewerRemote)

        val pushStaleLocal = SyncConflictResolver.resolvePush(
            localUpdatedAtMs = nowMs - 60_000L,
            localDeletedAtMs = null,
            remoteExists = true,
            remoteUpdatedAtMs = nowMs - 5_000L,
            remoteDeletedAtMs = null,
            referenceNowMs = nowMs
        )
        assertEquals(PushResolution.SKIP_REMOTE_NEWER, pushStaleLocal)
    }

    @Test
    fun `tombstones propagate deletes on newer or equal timestamps while newer local edit resurrects`() {
        // Remote tombstone missing locally -> apply tombstone locally so resurrection doesn't happen
        assertEquals(
            PullResolution.APPLY_TOMBSTONE,
            SyncConflictResolver.resolvePull(
                localUpdatedAtMs = null,
                localDeletedAtMs = null,
                remoteUpdatedAtMs = nowMs - 20_000L,
                remoteDeletedAtMs = nowMs - 20_000L,
                referenceNowMs = nowMs
            )
        )

        // Equal timestamp tie -> tombstone wins over non-deleted record on pull and push
        assertEquals(
            PullResolution.APPLY_TOMBSTONE,
            SyncConflictResolver.resolvePull(
                localUpdatedAtMs = nowMs - 10_000L,
                localDeletedAtMs = null,
                remoteUpdatedAtMs = nowMs - 10_000L,
                remoteDeletedAtMs = nowMs - 10_000L,
                referenceNowMs = nowMs
            )
        )
        assertEquals(
            PushResolution.SKIP_REMOTE_NEWER,
            SyncConflictResolver.resolvePush(
                localUpdatedAtMs = nowMs - 10_000L,
                localDeletedAtMs = null,
                remoteExists = true,
                remoteUpdatedAtMs = nowMs - 10_000L,
                remoteDeletedAtMs = nowMs - 10_000L,
                referenceNowMs = nowMs
            )
        )

        // User erased pregnancy logs locally AFTER remote active edit -> tombstone pushes cleanly
        assertEquals(
            PushResolution.PUSH_RECORD,
            SyncConflictResolver.resolvePush(
                localUpdatedAtMs = nowMs - 2_000L,
                localDeletedAtMs = nowMs - 2_000L,
                remoteExists = true,
                remoteUpdatedAtMs = nowMs - 50_000L,
                remoteDeletedAtMs = null,
                referenceNowMs = nowMs
            )
        )
    }

    @Test
    fun `excessive future clock skew is clamped so bad device clocks cannot lock out updates`() {
        val reasonable = SyncConflictResolver.clampFutureTimestamp(nowMs + 60_000L, nowMs)
        assertFalse(reasonable.wasClampedForFutureSkew)
        assertEquals(nowMs + 60_000L, reasonable.effectiveTimestampMs)

        // Device A has clock skewed +365 days into the future; clamped to reference nowMs
        val farFutureMs = nowMs + 365L * 24L * 60L * 60L * 1000L
        val clamped = SyncConflictResolver.clampFutureTimestamp(farFutureMs, nowMs)
        assertTrue(clamped.wasClampedForFutureSkew)
        assertEquals(nowMs, clamped.effectiveTimestampMs)

        // Later accurate edit (6 minutes after reference) still beats the clamped future-skewed record
        val accurateLaterMs = nowMs + 6 * 60 * 1000L
        val pushDecision = SyncConflictResolver.resolvePush(
            localUpdatedAtMs = accurateLaterMs,
            localDeletedAtMs = null,
            remoteExists = true,
            remoteUpdatedAtMs = farFutureMs,
            remoteDeletedAtMs = null,
            referenceNowMs = accurateLaterMs
        )
        assertEquals(PushResolution.PUSH_RECORD, pushDecision)
    }
}
