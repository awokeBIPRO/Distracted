package com.distracted.app.domain

import com.distracted.app.data.model.BlockDecision
import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.RuleType
import com.distracted.app.data.model.formatDurationShort
import com.distracted.app.data.model.formatMinuteOfDay
import java.time.DayOfWeek
import java.time.ZonedDateTime

/**
 * Pure domain evaluator determining whether a package is blocked at a given moment
 * and usage total across all enabled [BlockRule]s.
 */
object RuleEvaluator {

    /**
     * Evaluate [packageName] against [rules] at [now] given [usedMillisToday].
     * Schedule blocks are checked alongside daily limits; if any rule triggers,
     * returns [BlockDecision.Blocked] with clear reason and next unlock time.
     */
    fun evaluate(
        packageName: String,
        usedMillisToday: Long,
        rules: List<BlockRule>,
        now: ZonedDateTime
    ): BlockDecision {
        val applicableRules = rules.filter { it.enabled && packageName in it.packages }
        if (applicableRules.isEmpty()) return BlockDecision.Allowed

        // Evaluate active schedule blocks first so scheduled blackouts always state the window cleanly.
        for (rule in applicableRules) {
            if (rule.ruleType == RuleType.SCHEDULE) {
                val scheduleMatch = evaluateSchedule(rule, now)
                if (scheduleMatch != null) return scheduleMatch
            }
        }

        // Evaluate daily usage limits (strictest violated limit wins).
        val violatedLimitRule = applicableRules
            .filter { it.ruleType == RuleType.DAILY_LIMIT }
            .filter { now.dayOfWeek in it.activeDays }
            .filter { usedMillisToday >= it.dailyLimitMinutes * 60_000L }
            .minByOrNull { it.dailyLimitMinutes }

        if (violatedLimitRule != null) {
            val limitMillis = violatedLimitRule.dailyLimitMinutes * 60_000L
            return BlockDecision.Blocked(
                rule = violatedLimitRule,
                headline = "Daily limit reached.",
                reason = "You've used ${formatDurationShort(usedMillisToday)} of your " +
                    "${formatDurationShort(limitMillis)} daily limit (${violatedLimitRule.name}).",
                unlockInfo = "Resets tomorrow at 12:00 AM"
            )
        }

        return BlockDecision.Allowed
    }

    /**
     * Returns whether [rule] (of type [RuleType.SCHEDULE]) is active at [now],
     * including overnight windows (where startMinuteOfDay > endMinuteOfDay).
     */
    fun isScheduleActive(rule: BlockRule, now: ZonedDateTime): Boolean {
        return evaluateSchedule(rule, now) != null
    }

    private fun evaluateSchedule(rule: BlockRule, now: ZonedDateTime): BlockDecision.Blocked? {
        val activeDays = rule.activeDays
        if (activeDays.isEmpty()) return null

        val minuteNow = now.hour * 60 + now.minute
        val start = rule.startMinuteOfDay.coerceIn(0, 1439)
        val end = rule.endMinuteOfDay.coerceIn(0, 1439)
        val today = now.dayOfWeek
        val yesterday = today.minus(1)

        val (isActive, unlockText) = when {
            // Equal start & end means a full 24-hour block on active days.
            start == end -> {
                if (today in activeDays) {
                    true to "Blocked all day today (${nextAllowedDayHint(today, activeDays)})"
                } else {
                    false to ""
                }
            }

            // Standard same-day window, e.g. 00:00 -> 12:00.
            start < end -> {
                if (today in activeDays && minuteNow in start until end) {
                    true to "Unlocks today at ${formatMinuteOfDay(end)}"
                } else {
                    false to ""
                }
            }

            // Overnight window crossing midnight, e.g. 23:00 -> 07:00.
            else -> {
                when {
                    today in activeDays && minuteNow >= start ->
                        true to "Unlocks tomorrow at ${formatMinuteOfDay(end)}"
                    yesterday in activeDays && minuteNow < end ->
                        true to "Unlocks today at ${formatMinuteOfDay(end)}"
                    else -> false to ""
                }
            }
        }

        if (!isActive) return null

        val windowLabel = if (start == end) {
            "All day"
        } else {
            "${formatMinuteOfDay(start)} – ${formatMinuteOfDay(end)}"
        }

        return BlockDecision.Blocked(
            rule = rule,
            headline = "Blocked by schedule.",
            reason = "${rule.name} is active ($windowLabel).",
            unlockInfo = unlockText
        )
    }

    private fun nextAllowedDayHint(today: DayOfWeek, activeDays: Set<DayOfWeek>): String {
        for (offset in 1..7) {
            val candidate = today.plus(offset.toLong())
            if (candidate !in activeDays) {
                return "unlocks ${candidate.name.lowercase().replaceFirstChar { it.uppercase() }} at 12:00 AM"
            }
        }
        return "active every day"
    }

    /**
     * Build a 7 x 1440 boolean coverage mask of every minute-of-week blocked by a schedule rule.
     * Index = (dayOfWeek.value - 1) * 1440 + minuteOfDay.
     */
    fun buildWeeklyCoverageMask(rule: BlockRule): BooleanArray {
        val mask = BooleanArray(7 * 1440)
        if (!rule.enabled || rule.ruleType != RuleType.SCHEDULE) return mask

        val start = rule.startMinuteOfDay.coerceIn(0, 1439)
        val end = rule.endMinuteOfDay.coerceIn(0, 1439)

        for (day in rule.activeDays) {
            val dayIndex = day.value - 1
            val nextDayIndex = (day.value % 7)
            when {
                start == end -> {
                    for (m in 0 until 1440) {
                        mask[dayIndex * 1440 + m] = true
                    }
                }
                start < end -> {
                    for (m in start until end) {
                        mask[dayIndex * 1440 + m] = true
                    }
                }
                else -> {
                    for (m in start until 1440) {
                        mask[dayIndex * 1440 + m] = true
                    }
                    for (m in 0 until end) {
                        mask[nextDayIndex * 1440 + m] = true
                    }
                }
            }
        }
        return mask
    }
}
