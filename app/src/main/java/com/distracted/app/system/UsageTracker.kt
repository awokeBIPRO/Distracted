package com.distracted.app.system

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.distracted.app.domain.RawUsageEvent
import com.distracted.app.domain.UsageIntervalCalculator
import java.time.LocalDate
import java.time.ZoneId

/**
 * Computes accurate real-time foreground app usage for today from Android's [UsageStatsManager]
 * event log, combined with live active-session tracking.
 */
class UsageTracker(
    private val context: Context,
    private val permissionChecker: PermissionChecker
) {
    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    companion object {
        // Query 6 hours prior to midnight to accurately catch sessions that crossed midnight.
        private const val MIDNIGHT_LOOKBACK_MILLIS = 6L * 3_600_000L
        private const val RECENT_FOREGROUND_WINDOW_MILLIS = 30_000L
    }

    fun isScreenInteractive(): Boolean = powerManager?.isInteractive ?: true

    fun startOfTodayMillis(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /**
     * Returns today's foreground usage in milliseconds per package.
     * Passing [liveForegroundPackage] ensures the active session counts up to the current second
     * without waiting for the user to leave the app.
     */
    fun getTodayUsageByPackage(liveForegroundPackage: String? = null): Map<String, Long> {
        val manager = usageStatsManager ?: return emptyMap()
        if (!permissionChecker.hasUsageStatsPermission()) return emptyMap()

        val now = System.currentTimeMillis()
        val dayStart = startOfTodayMillis()
        val queryStart = (dayStart - MIDNIGHT_LOOKBACK_MILLIS).coerceAtLeast(0L)

        val events = queryNormalizedEvents(manager, queryStart, now)
        return UsageIntervalCalculator.calculateDailyUsage(
            events = events,
            dayStartMillis = dayStart,
            nowMillis = now,
            isScreenInteractive = isScreenInteractive(),
            activePackageOverride = liveForegroundPackage
        )
    }

    /**
     * Convenience helper returning today's foreground usage in milliseconds for a single package.
     */
    fun getTodayUsageForPackage(packageName: String, liveForegroundPackage: String? = null): Long {
        return getTodayUsageByPackage(liveForegroundPackage)[packageName] ?: 0L
    }

    /**
     * Best-effort fallback to detect the most recently resumed foreground package via UsageEvents
     * when AccessibilityService hasn't yet observed a window transition.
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

    private fun queryNormalizedEvents(
        manager: UsageStatsManager,
        startMillis: Long,
        endMillis: Long
    ): List<RawUsageEvent> {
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
                    (eventType == UsageEvents.Event.ACTIVITY_STOPPED ||
                        eventType == UsageEvents.Event.ACTIVITY_DESTROYED)
                ) {
                    RawUsageEvent.EventType.FOREGROUND_END
                } else {
                    null
                }
            }
        }
    }
}
