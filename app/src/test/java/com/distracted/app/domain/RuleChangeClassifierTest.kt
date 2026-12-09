package com.distracted.app.domain

import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.ProtectionConfig
import com.distracted.app.data.model.ProtectionMode
import com.distracted.app.data.model.RuleType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleChangeClassifierTest {

    private val ig = "com.instagram.android"
    private val tiktok = "com.zhiliaoapp.musically"

    @Test
    fun `daily limit tightening is allowed while loosening is weakening`() {
        val base = BlockRule(
            id = 1L,
            name = "IG",
            packages = listOf(ig),
            ruleType = RuleType.DAILY_LIMIT,
            dailyLimitMinutes = 30
        )

        // Tightening (30m -> 20m, adding TikTok) -> NOT weakening
        assertFalse(
            RuleChangeClassifier.isRuleWeakening(
                base,
                base.copy(dailyLimitMinutes = 20, packages = listOf(ig, tiktok))
            )
        )

        // Loosening limit (30m -> 45m) -> weakening
        assertTrue(
            RuleChangeClassifier.isRuleWeakening(
                base,
                base.copy(dailyLimitMinutes = 45)
            )
        )

        // Disabling rule -> weakening
        assertTrue(
            RuleChangeClassifier.isRuleWeakening(
                base,
                base.copy(enabled = false)
            )
        )

        // Removing a day -> weakening
        assertTrue(
            RuleChangeClassifier.isRuleWeakening(
                base,
                base.copy(activeDayValues = BlockRule.WEEKDAYS)
            )
        )
    }

    @Test
    fun `schedule expansion is allowed while shrinking is weakening`() {
        val base = BlockRule(
            id = 2L,
            name = "After Midnight",
            packages = listOf(ig),
            ruleType = RuleType.SCHEDULE,
            startMinuteOfDay = 0,
            endMinuteOfDay = 360,
            activeDayValues = BlockRule.WEEKDAYS
        )

        // Expanding 00:00-06:00 -> 00:00-12:00 every day -> NOT weakening
        assertFalse(
            RuleChangeClassifier.isRuleWeakening(
                base,
                base.copy(endMinuteOfDay = 720, activeDayValues = BlockRule.ALL_DAYS)
            )
        )

        // Shrinking 00:00-06:00 -> 01:00-06:00 -> weakening
        assertTrue(
            RuleChangeClassifier.isRuleWeakening(
                base,
                base.copy(startMinuteOfDay = 60)
            )
        )
    }

    @Test
    fun `protection config classifies tightening vs weakening accurately`() {
        val base = ProtectionConfig(
            mode = ProtectionMode.PIN_OR_COOLDOWN,
            cooldownHours = 24,
            pinHash = "hashA",
            pinSalt = "saltA",
            tamperGuardEnabled = true
        )

        // Increasing strictness to STRICT_PIN or 48h wait -> NOT weakening
        assertFalse(
            RuleChangeClassifier.isProtectionWeakening(
                base,
                base.copy(mode = ProtectionMode.STRICT_PIN, cooldownHours = 48)
            )
        )

        // Downgrading mode -> weakening
        assertTrue(
            RuleChangeClassifier.isProtectionWeakening(
                base,
                base.copy(mode = ProtectionMode.COOLDOWN)
            )
        )

        // Shortening cooldown -> weakening
        assertTrue(
            RuleChangeClassifier.isProtectionWeakening(
                base,
                base.copy(cooldownHours = 12)
            )
        )

        // Turning off Tamper Guard -> weakening
        assertTrue(
            RuleChangeClassifier.isProtectionWeakening(
                base,
                base.copy(tamperGuardEnabled = false)
            )
        )

        // Replacing sister's PIN -> weakening
        assertTrue(
            RuleChangeClassifier.isProtectionWeakening(
                base,
                base.copy(pinHash = "hashB", pinSalt = "saltB")
            )
        )

        // Turning ON Strict Mode -> NOT weakening
        val strictEnabled = base.copy(strictModeEnabled = true)
        assertFalse(RuleChangeClassifier.isProtectionWeakening(base, strictEnabled))

        // Turning OFF Strict Mode -> weakening
        assertTrue(RuleChangeClassifier.isProtectionWeakening(strictEnabled, base))

        // Modifying partner-locked custom block message or photo -> weakening
        val withCustomScreen = strictEnabled.copy(
            customBlockMessage = "Put the phone down.",
            customBlockPhotoPath = "/files/sister_photo.jpg"
        )
        assertTrue(
            RuleChangeClassifier.isProtectionWeakening(
                withCustomScreen,
                withCustomScreen.copy(customBlockMessage = "Edited by me")
            )
        )
        assertTrue(
            RuleChangeClassifier.isProtectionWeakening(
                withCustomScreen,
                withCustomScreen.copy(customBlockPhotoPath = null)
            )
        )
    }
}
