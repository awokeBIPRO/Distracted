package com.distracted.app.domain

import com.distracted.app.data.model.BlockDecision
import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.RuleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class RuleEvaluatorTest {

    private val zone = ZoneId.of("UTC")
    private val instagram = "com.instagram.android"

    // 2026-12-07 is a Monday
    private fun time(dayOfMonth: Int, hour: Int, minute: Int): ZonedDateTime =
        ZonedDateTime.of(2026, 12, dayOfMonth, hour, minute, 0, 0, zone)

    @Test
    fun `daily limit allows under 30m and blocks at exact 30m`() {
        val rule = BlockRule(
            id = 1L,
            name = "Instagram 30m",
            packages = listOf(instagram),
            ruleType = RuleType.DAILY_LIMIT,
            dailyLimitMinutes = 30
        )

        val underLimit = RuleEvaluator.evaluate(
            packageName = instagram,
            usedMillisToday = 29 * 60_000L + 59_000L,
            rules = listOf(rule),
            now = time(dayOfMonth = 7, hour = 15, minute = 0)
        )
        assertEquals(BlockDecision.Allowed, underLimit)

        val atLimit = RuleEvaluator.evaluate(
            packageName = instagram,
            usedMillisToday = 30 * 60_000L,
            rules = listOf(rule),
            now = time(dayOfMonth = 7, hour = 15, minute = 0)
        )
        assertTrue(atLimit is BlockDecision.Blocked)
        assertEquals("Daily limit reached.", (atLimit as BlockDecision.Blocked).headline)
    }

    @Test
    fun `weekday morning schedule blocks before noon on weekdays and allows noon and weekends`() {
        val rule = BlockRule(
            id = 2L,
            name = "No Social Before Noon",
            packages = listOf(instagram),
            ruleType = RuleType.SCHEDULE,
            startMinuteOfDay = 0, // 12:00 AM
            endMinuteOfDay = 720, // 12:00 PM
            activeDayValues = BlockRule.WEEKDAYS
        )

        // Monday 11:59 AM -> blocked
        val mondayMorning = RuleEvaluator.evaluate(instagram, 0L, listOf(rule), time(7, 11, 59))
        assertTrue(mondayMorning is BlockDecision.Blocked)
        assertTrue((mondayMorning as BlockDecision.Blocked).unlockInfo.contains("12:00 PM"))

        // Monday 12:00 PM -> allowed
        val mondayNoon = RuleEvaluator.evaluate(instagram, 0L, listOf(rule), time(7, 12, 0))
        assertEquals(BlockDecision.Allowed, mondayNoon)

        // Saturday (Dec 12) 10:00 AM -> allowed
        val saturdayMorning = RuleEvaluator.evaluate(instagram, 0L, listOf(rule), time(12, 10, 0))
        assertEquals(BlockDecision.Allowed, saturdayMorning)
    }

    @Test
    fun `overnight schedule spans midnight accurately across active days`() {
        // Active Mon-Fri 23:00 -> 07:00 next morning
        val rule = BlockRule(
            id = 3L,
            name = "Weeknight Curfew",
            packages = listOf(instagram),
            ruleType = RuleType.SCHEDULE,
            startMinuteOfDay = 23 * 60,
            endMinuteOfDay = 7 * 60,
            activeDayValues = BlockRule.WEEKDAYS
        )

        // Monday 23:15 -> blocked
        val mondayNight = RuleEvaluator.evaluate(instagram, 0L, listOf(rule), time(7, 23, 15))
        assertTrue(mondayNight is BlockDecision.Blocked)

        // Tuesday 06:30 -> blocked (started Monday night)
        val tuesdayEarly = RuleEvaluator.evaluate(instagram, 0L, listOf(rule), time(8, 6, 30))
        assertTrue(tuesdayEarly is BlockDecision.Blocked)

        // Saturday (Dec 12) 02:00 -> blocked (started Friday 23:00!)
        val saturdayEarly = RuleEvaluator.evaluate(instagram, 0L, listOf(rule), time(12, 2, 0))
        assertTrue(saturdayEarly is BlockDecision.Blocked)

        // Sunday (Dec 13) 02:00 -> allowed (Saturday is not in activeDays)
        val sundayEarly = RuleEvaluator.evaluate(instagram, 0L, listOf(rule), time(13, 2, 0))
        assertEquals(BlockDecision.Allowed, sundayEarly)
    }

    @Test
    fun `disabled rules do not block`() {
        val rule = BlockRule(
            id = 4L,
            name = "Disabled",
            packages = listOf(instagram),
            ruleType = RuleType.DAILY_LIMIT,
            dailyLimitMinutes = 1,
            enabled = false
        )
        val decision = RuleEvaluator.evaluate(instagram, 60 * 60_000L, listOf(rule), time(7, 14, 0))
        assertEquals(BlockDecision.Allowed, decision)
    }

    @Test
    fun `millisUntilNextBlock computes exact deadline to the second for limit and schedule`() {
        val limitRule = BlockRule(
            id = 10L,
            name = "IG 30m",
            packages = listOf(instagram),
            ruleType = RuleType.DAILY_LIMIT,
            dailyLimitMinutes = 30
        )
        val scheduleRule = BlockRule(
            id = 11L,
            name = "Night Curfew",
            packages = listOf(instagram),
            ruleType = RuleType.SCHEDULE,
            startMinuteOfDay = 23 * 60, // 11:00 PM
            endMinuteOfDay = 7 * 60,
            activeDayValues = BlockRule.ALL_DAYS
        )

        // At 22:59:15 with 20m used (10m limit remaining), schedule starts in 45s -> exact 45,000ms
        val now = ZonedDateTime.of(2026, 12, 7, 22, 59, 15, 0, zone)
        val nextBlock = RuleEvaluator.millisUntilNextBlock(
            packageName = instagram,
            usedMillisToday = 20 * 60_000L,
            rules = listOf(limitRule, scheduleRule),
            now = now
        )
        assertEquals(45_000L, nextBlock)

        // At 15:00:00 with 29m 48s used -> limit expires in exact 12,000ms
        val afternoon = ZonedDateTime.of(2026, 12, 7, 15, 0, 0, 0, zone)
        val limitDeadline = RuleEvaluator.millisUntilNextBlock(
            packageName = instagram,
            usedMillisToday = 29 * 60_000L + 48_000L,
            rules = listOf(limitRule, scheduleRule),
            now = afternoon
        )
        assertEquals(12_000L, limitDeadline)
    }
}
