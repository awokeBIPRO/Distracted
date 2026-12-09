package com.distracted.app.system

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.distracted.app.data.repository.DailyUsageFloorRepository
import com.distracted.app.domain.IncrementalUsageAccumulator
import com.distracted.app.domain.RawUsageEvent
import java.time.LocalDate
import java.time.ZoneId

/**
 * Battery-optimized, second-accurate foreground usage tracker.
 *
 * Uses an incremental [IncrementalUsageAccumulator] so repeated reads only query delta
 * [UsageEvents] since the last scan instead of re-reading the entire day, and reconciles
 * totals with [DailyUsageFloorRepository] so device reboots never lose today's usage.
 */
class UsageTracker(
    private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val dailyUsageFloorRepository: DailyUsageFloorRepository
) {
    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val lock = Any()
    private var cachedDateIso: String? = null
    private var accumulator: IncrementalUsageAccumulator? = null
    private var lastQueryEndMillis: Long = 0L

    companion object {
        private const val MIDNIGHT_LOOKBACK_MILLIS = 6L * 3_600_000L
        private const val RECENT_FOREGROUND_WINDOW_MILLIS = 30_000L
        // Small overlap window (500ms) avoids missing boundary events without double-counting.
        private const val INCREMENTAL_OVERLAP_MILLIS = 500L
    }

    fun isScreenInteractive(): Boolean = powerManager?.isInteractive ?: true

    fun startOfTodayMillis(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /**
     * Returns today's foreground usage in milliseconds per package, reconciled against the
     * persisted daily floor in Room so reboots never reduce tracked usage.
     */
    suspend fun getTodayUsageByPackage(liveForegroundPackage: String? = null): Map<String, Long> {
        val todayIso = LocalDate.now().toString()
        val floors = dailyUsageFloorRepository.getAllForDate(todayIso)
        val usageFromOs = queryIncrementalTotals(todayIso, liveForegroundPackage)

        if (floors.isEmpty()) return usageFromOs

        val merged = usageFromOs.toMutableMap()
        for ((pkg, floorMillis) in floors) {
            val existing = merged[pkg] ?: 0L
            if (floorMillis > existing) {
                merged[pkg] = floorMillis
            }
        }
        return merged
    }

    /**
     * Returns today's foreground usage in milliseconds for a single package, reconciled with Room.
     */
    suspend fun getTodayUsageForPackage(
        packageName: String,
        liveForegroundPackage: String? = null
    ): Long {
        return getTodayUsageByPackage(liveForegroundPackage)[packageName] ?: 0L
    }

    /**
     * Persists a monotonic confirmed usage floor for [packageName] today.
     */
    suspend fun recordConfirmedFloor(packageName: String, confirmedMillis: Long) {
        if (confirmedMillis <= 0L) return
        dailyUsageFloorRepository.recordFloor(
            packageName = packageName,
            confirmedMillis = confirmedMillis,
            dateIso = LocalDate.now().toString()
        )
    }

    /**
     * Lightweight fallback to detect the most recently resumed foreground package via UsageEvents
     * ONLY when AccessibilityService is not running.
     */
    fun detectRecentForegroundPackage(): String? {
        val manager = usageStatsManager ?: return null
        if (!permissionChecker.hasUsageStatsPermission()) return null

        val now = System.currentTimeMillis()
        val events = queryNormalizedEvents(manager, now - RECENT_FOREGROUND_WINDOW_MILLIS, now)
        var lastActive: String? = null
        for (event in events) {
            when (event.eventType) {
                RawUsageEvent.EventType.FOREGROUND_START -> lastActive = event.packageName
                RawUsageEvent.EventType.SCREEN_OFF_OR_LOCKED -> lastActive = null
                RawUsageEvent.EventType.FOREGROUND_END -> {
                    if (lastActive == event.packageName) lastActive = null
                }
            }
        }
        return lastActive
    }

    private fun queryIncrementalTotals(
        todayIso: String,
        liveForegroundPackage: String?
    ): Map<String, Long> {
        val manager = usageStatsManager ?: return emptyMap()
        if (!permissionChecker.hasUsageStatsPermission()) return emptyMap()

        val now = System.currentTimeMillis()
        val dayStart = startOfTodayMillis()

        synchronized(lock) {
            // Reset incremental cache cleanly on day rollover or backward clock change.
            if (cachedDateIso != todayIso || accumulator == null || now < lastQueryEndMillis) {
                cachedDateIso = todayIso
                accumulator = IncrementalUsageAccumulator(dayStart)
                val initialStart = (dayStart - MIDNIGHT_LOOKBACK_MILLIS).coerceAtLeast(0L)
                val initialEvents = queryNormalizedEvents(manager, initialStart, now)
                accumulator!!.ingest(initialEvents, now)
                lastQueryEndMillis = now
            } else if (now > lastQueryEndMillis) {
                val deltaStart = (lastQueryEndMillis - INCREMENTAL_OVERLAP_MILLIS).coerceAtLeast(dayStart)
                val alreadyProcessedUntil = accumulator!!.lastProcessedEventMillis
                val deltaEvents = queryNormalizedEvents(manager, deltaStart, now)
                    .filter { it.timestampMillis > alreadyProcessedUntil }
                accumulator!!.ingest(deltaEvents, now)
                lastQueryEndMillis = now
            }

            return accumulator!!.snapshotTotals(
                nowMillis = now,
                isScreenInteractive = isScreenInteractive(),
                activePackageOverride = liveForegroundPackage
            )
        }
    }

    private fun queryNormalizedEvents(
        manager: UsageStatsManager,
        startMillis: Long,
        endMillis: Long
    ): List<RawUsageEvent> {
        if (endMillis <= startMillis) return emptyList()
        val rawEvents = mutableListOf<RawUsageEvent>()
        val usageEvents = runCatching { manager.queryEvents(startMillis, endMillis) }.getOrNull()
            ?: return emptyList()

        val event = UsageEvents.Event()
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            val pkg = event.packageName ?: ""
            val mappedType = mapEventType(event.eventType) ?: continue
            if (mappedType != RawUsageEvent.EventType.SCREEN_OFF_OR_LOCKED && pkg.isEmpty()) {
                continue
            }
            rawEvents += RawUsageEvent(
                packageName = pkg,
                eventType = mappedType,
                timestampMillis = event.timeStamp
            )
        }
        return rawEvents
    }

    private fun mapEventType(eventType: Int): RawUsageEvent.EventType? {
        @Suppress("DEPRECATION")
        return when (eventType) {
            UsageEvents.Event.ACTIVITY_RESUMED,
            UsageEvents.Event.MOVE_TO_FOREGROUND -> RawUsageEvent.EventType.FOREGROUND_START

            UsageEvents.Event.ACTIVITY_PAUSED,
            UsageEvents.Event.MOVE_TO_BACKGROUND -> RawUsageEvent.EventType.FOREGROUND_END

            UsageEvents.Event.SCREEN_NON_INTERACTIVE,
            UsageEvents.Event.KEYGUARD_SHOWN,
            UsageEvents.Event.DEVICE_SHUTDOWN -> RawUsageEvent.EventType.SCREEN_OFF_OR_LOCKED

            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    eventType == UsageEvents.Event.ACTIVITY_STOPPED
                ) {
                    RawUsageEvent.EventType.FOREGROUND_END
                } else {
                    null
                }
            }
        }
    }
}
