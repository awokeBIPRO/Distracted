package com.distracted.app.data.model

/**
 * Installed launchable Android application metadata.
 */
data class InstalledApp(
    val packageName: String,
    val label: String
)

/**
 * Outcome of evaluating all active [BlockRule]s for a specific app at a point in time.
 */
sealed class BlockDecision {
    data object Allowed : BlockDecision()

    data class Blocked(
        val rule: BlockRule,
        val headline: String,
        val reason: String,
        val unlockInfo: String,
        val isTamperShield: Boolean = false
    ) : BlockDecision()
}

/**
 * Live usage and enforcement status for an app displayed on the Dashboard.
 */
data class AppUsageInfo(
    val packageName: String,
    val label: String,
    val usedMillisToday: Long,
    val strictestDailyLimitMillis: Long?,
    val blockDecision: BlockDecision,
    val matchingRules: List<BlockRule>
)
