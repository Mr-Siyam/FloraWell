package com.example.data.remote

/**
 * Pure deterministic Last-Write-Wins (LWW) & tombstone conflict resolver for encrypted sync.
 */
object SyncConflictResolver {

    const val MAX_FUTURE_CLOCK_SKEW_MS = 5 * 60 * 1000L

    enum class PullResolution {
        APPLY_UPSERT,
        APPLY_TOMBSTONE,
        KEEP_LOCAL
    }

    enum class PushResolution {
        PUSH_RECORD,
        SKIP_REMOTE_NEWER
    }

    data class ClampedTimestamp(
        val effectiveTimestampMs: Long,
        val wasClampedForFutureSkew: Boolean
    )

    /**
     * Prevents a skewed future device clock from permanently locking out valid updates on other devices.
     */
    fun clampFutureTimestamp(
        candidateTimestampMs: Long,
        referenceNowMs: Long,
        maxFutureSkewMs: Long = MAX_FUTURE_CLOCK_SKEW_MS
    ): ClampedTimestamp {
        val ceiling = referenceNowMs + maxFutureSkewMs
        return if (candidateTimestampMs > ceiling) {
            ClampedTimestamp(referenceNowMs.coerceAtLeast(1L), wasClampedForFutureSkew = true)
        } else {
            ClampedTimestamp(candidateTimestampMs.coerceAtLeast(1L), wasClampedForFutureSkew = false)
        }
    }

    /**
     * Resolves a remote encrypted backup record against local Room state during Pull.
     * Tombstones win if remoteDeletedAtMs != null and remote timestamp beats local (or local is missing),
     * or if both share the exact same timestamp and remote carries a tombstone deletion.
     */
    fun resolvePull(
        localUpdatedAtMs: Long?,
        localDeletedAtMs: Long?,
        remoteUpdatedAtMs: Long,
        remoteDeletedAtMs: Long?,
        referenceNowMs: Long = System.currentTimeMillis()
    ): PullResolution {
        val clampedRemote = clampFutureTimestamp(remoteUpdatedAtMs, referenceNowMs).effectiveTimestampMs
        val clampedLocal = localUpdatedAtMs?.let {
            clampFutureTimestamp(it, referenceNowMs).effectiveTimestampMs
        }

        if (clampedLocal == null) {
            return if (remoteDeletedAtMs != null) PullResolution.APPLY_TOMBSTONE else PullResolution.APPLY_UPSERT
        }

        if (clampedRemote > clampedLocal) {
            return if (remoteDeletedAtMs != null) PullResolution.APPLY_TOMBSTONE else PullResolution.APPLY_UPSERT
        }

        if (clampedRemote == clampedLocal && remoteDeletedAtMs != null && localDeletedAtMs == null) {
            return PullResolution.APPLY_TOMBSTONE
        }

        return PullResolution.KEEP_LOCAL
    }

    /**
     * Resolves whether a dirty local record (or tombstone) should overwrite the remote Firestore doc.
     */
    fun resolvePush(
        localUpdatedAtMs: Long,
        localDeletedAtMs: Long?,
        remoteExists: Boolean,
        remoteUpdatedAtMs: Long?,
        remoteDeletedAtMs: Long?,
        referenceNowMs: Long = System.currentTimeMillis()
    ): PushResolution {
        if (!remoteExists || remoteUpdatedAtMs == null) {
            return PushResolution.PUSH_RECORD
        }
        val clampedLocal = clampFutureTimestamp(localUpdatedAtMs, referenceNowMs).effectiveTimestampMs
        val clampedRemote = clampFutureTimestamp(remoteUpdatedAtMs, referenceNowMs).effectiveTimestampMs

        if (clampedRemote > clampedLocal) {
            return PushResolution.SKIP_REMOTE_NEWER
        }
        if (clampedRemote == clampedLocal && remoteDeletedAtMs != null && localDeletedAtMs == null) {
            return PushResolution.SKIP_REMOTE_NEWER
        }
        return PushResolution.PUSH_RECORD
    }
}
