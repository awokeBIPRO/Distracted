package com.distracted.app.domain

import com.distracted.app.domain.RawUsageEvent.EventType
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageIntervalCalculatorTest {

    private val ig = "com.instagram.android"
    private val yt = "com.google.android.youtube"

    @Test
    fun `aggregates multiple sessions and clamps midnight rollover`() {
        val dayStart = 1_000_000L
        val now = dayStart + 600_000L

        val events = listOf(
            // Started 5 minutes before midnight, paused 2 minutes after midnight -> counts 120_000ms
            RawUsageEvent(ig, EventType.FOREGROUND_START, dayStart - 300_000L),
            RawUsageEvent(ig, EventType.FOREGROUND_END, dayStart + 120_000L),
            // Second session: 180_000ms
            RawUsageEvent(ig, EventType.FOREGROUND_START, dayStart + 200_000L),
            RawUsageEvent(ig, EventType.FOREGROUND_END, dayStart + 380_000L)
        )

        val result = UsageIntervalCalculator.calculateDailyUsage(events, dayStart, now)
        assertEquals(300_000L, result[ig])
    }

    @Test
    fun `handles missing pause on app switch and screen off`() {
        val dayStart = 0L
        val now = 500_000L

        val events = listOf(
            // IG starts at 10s, YT resumes at 70s without IG pause -> IG gets 60s
            RawUsageEvent(ig, EventType.FOREGROUND_START, 10_000L),
            RawUsageEvent(yt, EventType.FOREGROUND_START, 70_000L),
            // Screen turns off at 100s -> YT gets 30s
            RawUsageEvent("", EventType.SCREEN_OFF_OR_LOCKED, 100_000L)
        )

        val result = UsageIntervalCalculator.calculateDailyUsage(events, dayStart, now)
        assertEquals(60_000L, result[ig])
        assertEquals(30_000L, result[yt])
    }

    @Test
    fun `counts currently open session only when screen is interactive`() {
        val dayStart = 0L
        val now = 200_000L

        val events = listOf(
            RawUsageEvent(ig, EventType.FOREGROUND_START, 50_000L)
        )

        val interactive = UsageIntervalCalculator.calculateDailyUsage(
            events = events,
            dayStartMillis = dayStart,
            nowMillis = now,
            isScreenInteractive = true
        )
        assertEquals(150_000L, interactive[ig])

        val screenOff = UsageIntervalCalculator.calculateDailyUsage(
            events = events,
            dayStartMillis = dayStart,
            nowMillis = now,
            isScreenInteractive = false
        )
        assertEquals(null, screenOff[ig])
    }
}
