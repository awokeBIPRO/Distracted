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
 * Stateful incremental accumulator for daily usage events.
 * Allows [com.distracted.app.system.UsageTracker] to query only delta events since
 * [lastProcessedEventMillis] rather than rescanning the entire day's event log.
 */
class IncrementalUsageAccumulator(
    val dayStartMillis: Long
) {
    private val closedTotals = mutableMapOf<String, Long>()
    private var openPackage: String? = null
    private var openSessionStartMillis: Long? = null

    var lastProcessedEventMillis: Long = dayStartMillis
        private set

    fun ingest(deltaEvents: List<RawUsageEvent>, nowMillis: Long) {
        if (deltaEvents.isEmpty()) return
        val sorted = deltaEvents
            .filter { it.timestampMillis <= nowMillis }
            .sortedBy { it.timestampMillis }

        for (event in sorted) {
            when (event.eventType) {
                RawUsageEvent.EventType.FOREGROUND_START -> {
                    if (openPackage == event.packageName && openSessionStartMillis != null) {
                        // Already inside another activity of the same package; preserve start time.
                    } else {
                        if (openPackage != null) {
                            closeOpenSession(event.timestampMillis, nowMillis)
                        }
                        openPackage = event.packageName
                        openSessionStartMillis = event.timestampMillis
                    }
                }

                RawUsageEvent.EventType.FOREGROUND_END -> {
                    if (openPackage == event.packageName) {
                        closeOpenSession(event.timestampMillis, nowMillis)
                    }
                }

                RawUsageEvent.EventType.SCREEN_OFF_OR_LOCKED -> {
                    closeOpenSession(event.timestampMillis, nowMillis)
                }
            }
            if (event.timestampMillis > lastProcessedEventMillis) {
                lastProcessedEventMillis = event.timestampMillis
            }
        }
    }

    /**
     * Returns an immutable snapshot of today's foreground usage in milliseconds per package,
     * including the currently open session up to [nowMillis] when [isScreenInteractive] is true.
     */
    fun snapshotTotals(
        nowMillis: Long,
        isScreenInteractive: Boolean = true,
        activePackageOverride: String? = null
    ): Map<String, Long> {
        val result = closedTotals.toMutableMap()
        val pkg = openPackage
        val start = openSessionStartMillis
        if (isScreenInteractive && pkg != null && start != null) {
            if (activePackageOverride == null || activePackageOverride == pkg) {
                val clampedStart = maxOf(start, dayStartMillis)
                val clampedEnd = nowMillis
                if (clampedEnd > clampedStart) {
                    result[pkg] = (result[pkg] ?: 0L) + (clampedEnd - clampedStart)
                }
            }
        }
        return result
    }

    private fun closeOpenSession(endTime: Long, nowMillis: Long) {
        val pkg = openPackage ?: return
        val start = openSessionStartMillis ?: return
        val clampedStart = maxOf(start, dayStartMillis)
        val clampedEnd = minOf(endTime, nowMillis)
        if (clampedEnd > clampedStart) {
            closedTotals[pkg] = (closedTotals[pkg] ?: 0L) + (clampedEnd - clampedStart)
        }
        openPackage = null
        openSessionStartMillis = null
    }
}

/**
 * Pure calculator that aggregates accurate foreground durations per package
 * within `[dayStartMillis, nowMillis]` from chronological [RawUsageEvent]s.
 */
object UsageIntervalCalculator {

    fun calculateDailyUsage(
        events: List<RawUsageEvent>,
        dayStartMillis: Long,
        nowMillis: Long,
        isScreenInteractive: Boolean = true,
        activePackageOverride: String? = null
    ): Map<String, Long> {
        if (nowMillis <= dayStartMillis) return emptyMap()
        val accumulator = IncrementalUsageAccumulator(dayStartMillis)
        accumulator.ingest(events, nowMillis)
        return accumulator.snapshotTotals(
            nowMillis = nowMillis,
            isScreenInteractive = isScreenInteractive,
            activePackageOverride = activePackageOverride
        )
    }
}
