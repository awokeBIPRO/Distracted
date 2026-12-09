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

    @Test
    fun `incremental accumulator matches full day calculation across multiple delta batches`() {
        val dayStart = 1_000_000L
        val batch1 = listOf(
            RawUsageEvent(ig, EventType.FOREGROUND_START, dayStart + 10_000L),
            RawUsageEvent(ig, EventType.FOREGROUND_END, dayStart + 70_000L)
        )
        val batch2 = listOf(
            RawUsageEvent(ig, EventType.FOREGROUND_START, dayStart + 100_000L),
            RawUsageEvent(yt, EventType.FOREGROUND_START, dayStart + 165_000L)
        )
        val batch3 = listOf(
            RawUsageEvent("", EventType.SCREEN_OFF_OR_LOCKED, dayStart + 200_000L),
            RawUsageEvent(ig, EventType.FOREGROUND_START, dayStart + 250_000L)
        )

        val now = dayStart + 300_000L
        val acc = IncrementalUsageAccumulator(dayStart)
        acc.ingest(batch1, dayStart + 80_000L)
        acc.ingest(batch2, dayStart + 180_000L)
        acc.ingest(batch3, now)

        val incremental = acc.snapshotTotals(nowMillis = now, isScreenInteractive = true)
        val full = UsageIntervalCalculator.calculateDailyUsage(
            events = batch1 + batch2 + batch3,
            dayStartMillis = dayStart,
            nowMillis = now,
            isScreenInteractive = true
        )

        assertEquals(full, incremental)
        // IG: 60s + 65s + 50s open = 175s; YT: 35s
        assertEquals(175_000L, incremental[ig])
        assertEquals(35_000L, incremental[yt])
    }
}
