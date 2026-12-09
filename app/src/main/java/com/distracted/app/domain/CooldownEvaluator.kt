package com.distracted.app.domain

import com.distracted.app.data.model.PendingChange
import com.distracted.app.data.model.PendingChangeStatus

/**
 * Evaluates waiting-period countdowns with resistance against manual system-clock tampering.
 *
 * When the device has not rebooted since the request was created, elapsed time is computed as
 * `min(wallClockDelta, monotonicElapsedDelta)` so jumping the phone clock forward does not
 * unlock a 24-hour waiting period early.
 */
object CooldownEvaluator {

    /** Window after a waiting period completes during which the user may confirm and apply it. */
    const val CONFIRMATION_WINDOW_MILLIS: Long = 12L * 3_600_000L

    data class Evaluation(
        val status: PendingChangeStatus,
        val remainingMillis: Long,
        val expiresInMillis: Long
    )

    fun evaluate(
        change: PendingChange,
        nowWallMillis: Long,
        nowElapsedMillis: Long,
        currentBootCount: Int
    ): Evaluation {
        val wallDelta = (nowWallMillis - change.createdAtWallMillis).coerceAtLeast(0L)
        val effectiveElapsed = if (currentBootCount == change.bootCountAtCreation) {
            val monoDelta = (nowElapsedMillis - change.createdAtElapsedMillis).coerceAtLeast(0L)
            minOf(wallDelta, monoDelta)
        } else {
            // Across reboots elapsedRealtime resets; fall back to wall clock (protected by Tamper Guard).
            wallDelta
        }

        val remaining = (change.requiredDurationMillis - effectiveElapsed).coerceAtLeast(0L)
        if (remaining > 0L) {
            return Evaluation(
                status = PendingChangeStatus.PENDING,
                remainingMillis = remaining,
                expiresInMillis = remaining + CONFIRMATION_WINDOW_MILLIS
            )
        }

        val overdue = effectiveElapsed - change.requiredDurationMillis
        val expiresIn = (CONFIRMATION_WINDOW_MILLIS - overdue).coerceAtLeast(0L)
        val status = if (expiresIn > 0L) {
            PendingChangeStatus.READY_TO_APPLY
        } else {
            PendingChangeStatus.EXPIRED
        }

        return Evaluation(
            status = status,
            remainingMillis = 0L,
            expiresInMillis = expiresIn
        )
    }
}
