package com.distracted.app.domain

import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.ProtectionConfig
import com.distracted.app.data.model.ProtectionMode
import com.distracted.app.data.model.RuleType

/**
 * Classifies whether a proposed rule or protection change weakens enforcement
 * (requiring friction: waiting period / accountability partner PIN) or tightens/preserves it
 * (allowed immediately).
 */
object RuleChangeClassifier {

    /**
     * Returns true if replacing [oldRule] with [newRule] makes enforcement weaker in any way.
     */
    fun isRuleWeakening(oldRule: BlockRule, newRule: BlockRule): Boolean {
        if (!oldRule.enabled) return false
        if (!newRule.enabled) return true
        if (oldRule.ruleType != newRule.ruleType) return true
        if (!newRule.packages.containsAll(oldRule.packages)) return true

        return when (oldRule.ruleType) {
            RuleType.DAILY_LIMIT -> {
                !newRule.activeDayValues.containsAll(oldRule.activeDayValues) ||
                    newRule.dailyLimitMinutes > oldRule.dailyLimitMinutes
            }

            RuleType.SCHEDULE -> {
                val oldMask = RuleEvaluator.buildWeeklyCoverageMask(oldRule)
                val newMask = RuleEvaluator.buildWeeklyCoverageMask(newRule)
                for (i in oldMask.indices) {
                    if (oldMask[i] && !newMask[i]) return true
                }
                false
            }
        }
    }

    /**
     * Deleting an enabled rule always weakens protection.
     */
    fun isRuleDeletionWeakening(rule: BlockRule): Boolean = rule.enabled

    /**
     * Returns true if transitioning from [oldConfig] to [newConfig] weakens self-protection
     * or modifies partner-locked block screen content / PIN.
     */
    fun isProtectionWeakening(
        oldConfig: ProtectionConfig,
        newConfig: ProtectionConfig
    ): Boolean {
        // Moving to a lower-strictness protection mode weakens protection.
        if (newConfig.mode.strictnessRank < oldConfig.mode.strictnessRank) return true

        // Turning off Strict Mode always weakens protection.
        if (oldConfig.strictModeEnabled && !newConfig.strictModeEnabled) return true

        // Shortening cooldown duration when cooldown is active weakens protection.
        val cooldownActiveBefore = oldConfig.mode == ProtectionMode.COOLDOWN ||
            oldConfig.mode == ProtectionMode.PIN_OR_COOLDOWN
        if (cooldownActiveBefore && newConfig.cooldownHours < oldConfig.cooldownHours) return true

        // Turning off Settings Tamper Guard weakens protection.
        if (oldConfig.effectiveTamperGuardEnabled && !newConfig.effectiveTamperGuardEnabled) return true

        // Replacing or removing an existing Partner PIN requires authorization.
        if (oldConfig.hasPartnerPin && (oldConfig.pinHash != newConfig.pinHash || oldConfig.pinSalt != newConfig.pinSalt)) {
            return true
        }

        // Modifying or clearing the partner-locked block screen message or photo once set
        // (or whenever a Partner PIN or Strict Mode is active) requires authorization.
        val blockScreenChanged =
            oldConfig.customBlockMessage != newConfig.customBlockMessage ||
                oldConfig.customBlockPhotoPath != newConfig.customBlockPhotoPath
        if (blockScreenChanged && (oldConfig.hasCustomBlockScreen || oldConfig.hasPartnerPin || oldConfig.strictModeEnabled)) {
            return true
        }

        return false
    }
}
