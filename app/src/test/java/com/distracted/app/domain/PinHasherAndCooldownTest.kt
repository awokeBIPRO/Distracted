package com.distracted.app.domain

import com.distracted.app.data.model.PendingActionType
import com.distracted.app.data.model.PendingChange
import com.distracted.app.data.model.PendingChangeStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherAndCooldownTest {

    @Test
    fun `pbkdf2 pin hashing verifies exact match and uses random salt`() {
        val first = PinHasher.hashPin("482910")
        val second = PinHasher.hashPin("482910")

        assertNotEquals(first.saltBase64, second.saltBase64)
        assertNotEquals(first.hashBase64, second.hashBase64)

        assertTrue(PinHasher.verifyPin("482910", first.hashBase64, first.saltBase64))
        assertFalse(PinHasher.verifyPin("000000", first.hashBase64, first.saltBase64))
        assertFalse(PinHasher.verifyPin("48291", first.hashBase64, first.saltBase64))
    }

    @Test
    fun `cooldown resists wall clock forward tampering on same boot`() {
        val hour = 3_600_000L
        val change = PendingChange(
            id = 1L,
            actionType = PendingActionType.DELETE_RULE,
            targetRuleId = 5L,
            payloadJson = "{}",
            summary = "Delete Instagram 30m rule",
            createdAtWallMillis = 1_000_000L,
            createdAtElapsedMillis = 50_000L,
            bootCountAtCreation = 12,
            requiredDurationMillis = 24 * hour
        )

        // User sets system clock forward by 48 hours, but only 10 seconds actually passed!
        val tampered = CooldownEvaluator.evaluate(
            change = change,
            nowWallMillis = 1_000_000L + 48 * hour,
            nowElapsedMillis = 50_000L + 10_000L,
            currentBootCount = 12
        )
        assertEquals(PendingChangeStatus.PENDING, tampered.status)
        assertEquals(24 * hour - 10_000L, tampered.remainingMillis)

        // After a real 24 hours on both clocks -> READY_TO_APPLY
        val mature = CooldownEvaluator.evaluate(
            change = change,
            nowWallMillis = 1_000_000L + 24 * hour,
            nowElapsedMillis = 50_000L + 24 * hour,
            currentBootCount = 12
        )
        assertEquals(PendingChangeStatus.READY_TO_APPLY, mature.status)
        assertEquals(0L, mature.remainingMillis)

        // After 24h + 13h confirmation window -> EXPIRED
        val expired = CooldownEvaluator.evaluate(
            change = change,
            nowWallMillis = 1_000_000L + 37 * hour,
            nowElapsedMillis = 50_000L + 37 * hour,
            currentBootCount = 12
        )
        assertEquals(PendingChangeStatus.EXPIRED, expired.status)
    }
}
