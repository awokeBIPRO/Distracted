package com.distracted.app.domain

/**
 * Normalized usage event matching Android's UsageEvents.Event types so usage math
 * can be verified cleanly in JVM unit tests.
 */
data class RawUsageEvent(
    val packageName: String,
    val eventType: EventType,
    val timestampMillis: Long
) {
    enum class EventType {
        FOREGROUND_START,
        FOREGROUND_END,
        SCREEN_OFF_OR_LOCKED
    }
}

/**
 * Pure calculator that aggregates accurate foreground durations per package
 * within `[dayStartMillis, nowMillis]` from chronological [RawUsageEvent]s.
 */
object UsageIntervalCalculator {

    /**
     * Computes total active foreground duration in milliseconds per package
     * clamped to `[dayStartMillis, nowMillis]`.
     *
     * Handles:
     * - Midnight rollover (sessions started before [dayStartMillis] and ended after)
     * - Rapid activity switches within the same package
     * - Missing pause events when another app takes foreground
     * - Screen off / keyguard shown terminating active sessions
     * - Currently open session at [nowMillis] when [isScreenInteractive] is true
     */
    fun calculateDailyUsage(
        events: List<RawUsageEvent>,
        dayStartMillis: Long,
        nowMillis: Long,
        isScreenInteractive: Boolean = true,
        activePackageOverride: String? = null
    ): Map<String, Long> {
        if (nowMillis <= dayStartMillis) return emptyMap()

        val sortedEvents = events
            .filter { it.timestampMillis <= nowMillis }
            .sortedBy { it.timestampMillis }

        val totals = mutableMapOf<String, Long>()
        var currentForegroundPackage: String? = null
        var currentSessionStart: Long? = null

        fun closeCurrentSession(endTime: Long) {
            val pkg = currentForegroundPackage ?: return
            val start = currentSessionStart ?: return
            val clampedStart = maxOf(start, dayStartMillis)
            val clampedEnd = minOf(endTime, nowMillis)
            if (clampedEnd > clampedStart) {
                totals[pkg] = (totals[pkg] ?: 0L) + (clampedEnd - clampedStart)
            }
            currentForegroundPackage = null
            currentSessionStart = null
        }

        for (event in sortedEvents) {
            when (event.eventType) {
                RawUsageEvent.EventType.FOREGROUND_START -> {
                    if (currentForegroundPackage == event.packageName && currentSessionStart != null) {
                        // Already inside another activity of the same app; preserve session start.
                        continue
                    }
                    // Implicitly close any previous app if Android skipped its pause event.
                    if (currentForegroundPackage != null) {
                        closeCurrentSession(event.timestampMillis)
                    }
                    currentForegroundPackage = event.packageName
                    currentSessionStart = event.timestampMillis
                }

                RawUsageEvent.EventType.FOREGROUND_END -> {
                    if (currentForegroundPackage == event.packageName) {
                        closeCurrentSession(event.timestampMillis)
                    }
                }

                RawUsageEvent.EventType.SCREEN_OFF_OR_LOCKED -> {
                    closeCurrentSession(event.timestampMillis)
                }
            }
        }

        // If an app is still in foreground right now and screen is on, count time up to nowMillis.
        if (isScreenInteractive && currentForegroundPackage != null && currentSessionStart != null) {
            if (activePackageOverride == null || activePackageOverride == currentForegroundPackage) {
                closeCurrentSession(nowMillis)
            }
        }

        return totals
    }
}
