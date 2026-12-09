package com.distracted.app.data.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.util.Locale

/**
 * Type of restriction enforced by a [BlockRule].
 */
@Serializable
enum class RuleType {
    /** Caps total active foreground time per day across each covered app. */
    DAILY_LIMIT,

    /** Blocks covered apps during a recurring time window (supports overnight spans). */
    SCHEDULE
}

/**
 * A user-defined enforcement rule targeting one or more installed Android packages.
 */
@Serializable
data class BlockRule(
    val id: Long = 0L,
    val name: String,
    val packages: List<String>,
    val ruleType: RuleType,
    /** Daily limit in minutes (used when [ruleType] == [RuleType.DAILY_LIMIT]). */
    val dailyLimitMinutes: Int = 30,
    /** Start minute of day in [0, 1439] (used when [ruleType] == [RuleType.SCHEDULE]). */
    val startMinuteOfDay: Int = 0,
    /** End minute of day in [0, 1439] (used when [ruleType] == [RuleType.SCHEDULE]). */
    val endMinuteOfDay: Int = 720,
    /** Days of week on which this rule applies (ISO-8601 values 1=Monday .. 7=Sunday). */
    val activeDayValues: Set<Int> = ALL_DAYS,
    val enabled: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val activeDays: Set<DayOfWeek>
        get() = activeDayValues.mapNotNull { runCatching { DayOfWeek.of(it) }.getOrNull() }.toSet()

    companion object {
        val ALL_DAYS: Set<Int> = (1..7).toSet()
        val WEEKDAYS: Set<Int> = (1..5).toSet()
        val WEEKENDS: Set<Int> = setOf(6, 7)

        val POPULAR_SOCIAL_PACKAGES: List<String> = listOf(
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.twitter.android",
            "com.facebook.katana",
            "com.snapchat.android",
            "com.reddit.frontpage",
            "com.google.android.youtube"
        )
    }
}

/**
 * Format minute-of-day [0..1439] as human-friendly 12-hour clock text (e.g., "12:00 AM", "1:30 PM").
 */
fun formatMinuteOfDay(minuteOfDay: Int): String {
    val normalized = ((minuteOfDay % 1440) + 1440) % 1440
    val hour24 = normalized / 60
    val minute = normalized % 60
    val amPm = if (hour24 < 12) "AM" else "PM"
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    return String.format(Locale.US, "%d:%02d %s", hour12, minute, amPm)
}

/**
 * Format duration milliseconds into concise readable text (e.g., "24m", "1h 12m", "45s").
 */
fun formatDurationShort(millis: Long): String {
    val clamped = millis.coerceAtLeast(0L)
    val totalSeconds = clamped / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}

/**
 * Format a day-of-week set into compact labels (e.g., "Every day", "Weekdays", "Mon, Wed, Fri").
 */
fun formatActiveDays(dayValues: Set<Int>): String {
    if (dayValues.containsAll(BlockRule.ALL_DAYS)) return "Every day"
    if (dayValues == BlockRule.WEEKDAYS) return "Weekdays"
    if (dayValues == BlockRule.WEEKENDS) return "Weekends"
    val shortNames = mapOf(
        1 to "Mon",
        2 to "Tue",
        3 to "Wed",
        4 to "Thu",
        5 to "Fri",
        6 to "Sat",
        7 to "Sun"
    )
    return dayValues.sorted().mapNotNull { shortNames[it] }.joinToString(", ")
}
