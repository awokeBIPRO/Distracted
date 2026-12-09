package com.distracted.app.data.model

import kotlinx.serialization.Serializable

/**
 * Friction mechanism required to weaken, disable, or delete any rule or protection setting.
 */
@Serializable
enum class ProtectionMode(val strictnessRank: Int) {
    /** No friction — rules can be changed immediately (not recommended). */
    NONE(0),

    /** Weakening changes enter a mandatory waiting period (default 24 hours). */
    COOLDOWN(1),

    /** Either the accountability partner's PIN approves immediately OR a waiting period applies. */
    PIN_OR_COOLDOWN(2),

    /** Only the accountability partner's PIN can approve weakening changes (no wait bypass). */
    STRICT_PIN(3)
}

/**
 * Persisted configuration governing anti-weakness protection, Strict Mode,
 * partner-locked block screen content, and tamper resistance.
 */
@Serializable
data class ProtectionConfig(
    val mode: ProtectionMode = ProtectionMode.COOLDOWN,
    val cooldownHours: Int = 24,
    val partnerName: String = "Accountability Partner",
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val tamperGuardEnabled: Boolean = true,
    /**
     * Strict Mode survives reboots, keeps Tamper Guard armed, blocks Force-Stop & Settings access,
     * and cannot be turned off without Partner PIN or waiting period.
     */
    val strictModeEnabled: Boolean = false,
    /** Partner-locked personal message shown on the full-screen lock overlay. */
    val customBlockMessage: String = "",
    /** Internal file path to partner-locked photo shown on the full-screen lock overlay. */
    val customBlockPhotoPath: String? = null,
    val failedPinAttempts: Int = 0,
    val pinLockoutUntilMillis: Long = 0L,
    /** Temporary unlocked session (granted only after valid partner PIN entry) for admin edits/settings. */
    val partnerUnlockUntilMillis: Long = 0L
) {
    val hasPartnerPin: Boolean
        get() = !pinHash.isNullOrBlank() && !pinSalt.isNullOrBlank()

    val hasCustomBlockScreen: Boolean
        get() = customBlockMessage.isNotBlank() || !customBlockPhotoPath.isNullOrBlank()

    val effectiveTamperGuardEnabled: Boolean
        get() = tamperGuardEnabled || strictModeEnabled

    fun isPartnerSessionActive(nowMillis: Long): Boolean =
        partnerUnlockUntilMillis > nowMillis

    fun isPinLockedOut(nowMillis: Long): Boolean =
        pinLockoutUntilMillis > nowMillis

    fun allowsPinUnlock(): Boolean =
        hasPartnerPin && (mode == ProtectionMode.PIN_OR_COOLDOWN || mode == ProtectionMode.STRICT_PIN)

    fun allowsCooldownRequest(): Boolean =
        mode == ProtectionMode.COOLDOWN || mode == ProtectionMode.PIN_OR_COOLDOWN

    fun summaryLabel(): String {
        val base = when (mode) {
            ProtectionMode.NONE -> "Unlocked (no friction)"
            ProtectionMode.COOLDOWN -> "${cooldownHours}h waiting period"
            ProtectionMode.PIN_OR_COOLDOWN -> "${partnerName}'s PIN or ${cooldownHours}h wait"
            ProtectionMode.STRICT_PIN -> "Locked by ${partnerName}'s PIN"
        }
        return if (strictModeEnabled) "Strict Mode • $base" else base
    }
}
