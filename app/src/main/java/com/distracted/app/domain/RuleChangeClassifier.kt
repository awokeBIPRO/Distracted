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
        // An already-disabled rule cannot be made weaker.
        if (!oldRule.enabled) return false

        // Disabling an active rule is always weaker.
        if (!newRule.enabled) return true

        // Changing rule type replaces the old constraint with an incomparable one -> treat as weaker.
        if (oldRule.ruleType != newRule.ruleType) return true

        // Removing any previously covered app weakens protection.
        if (!newRule.packages.containsAll(oldRule.packages)) return true

        return when (oldRule.ruleType) {
            RuleType.DAILY_LIMIT -> {
                // Removing any active day or increasing the daily allowance weakens the rule.
                !newRule.activeDayValues.containsAll(oldRule.activeDayValues) ||
                    newRule.dailyLimitMinutes > oldRule.dailyLimitMinutes
            }

            RuleType.SCHEDULE -> {
                // Every minute-of-week previously blocked must remain blocked in the new rule.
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
     * Returns true if transitioning from [oldConfig] to [newConfig] weakens self-protection.
     */
    fun isProtectionWeakening(
        oldConfig: ProtectionConfig,
        newConfig: ProtectionConfig
    ): Boolean {
        // Moving to a lower-strictness protection mode weakens protection.
        if (newConfig.mode.strictnessRank < oldConfig.mode.strictnessRank) return true

        // Shortening cooldown duration when cooldown is active weakens protection.
        val cooldownActiveBefore = oldConfig.mode == ProtectionMode.COOLDOWN ||
            oldConfig.mode == ProtectionMode.PIN_OR_COOLDOWN
        if (cooldownActiveBefore && newConfig.cooldownHours < oldConfig.cooldownHours) return true

        // Turning off Settings Tamper Guard weakens protection.
        if (oldConfig.tamperGuardEnabled && !newConfig.tamperGuardEnabled) return true

        // Clearing or replacing an existing Partner PIN requires authorization (cannot overwrite sister's PIN!).
        if (oldConfig.hasPartnerPin && (oldConfig.pinHash != newConfig.pinHash || oldConfig.pinSalt != newConfig.pinSalt)) {
            return true
        }

        return false
    }
}
