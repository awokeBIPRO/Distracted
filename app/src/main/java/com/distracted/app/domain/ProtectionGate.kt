package com.distracted.app.domain

import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.PendingActionType
import com.distracted.app.data.model.PendingChange
import com.distracted.app.data.model.PendingChangeStatus
import com.distracted.app.data.model.ProtectionConfig
import com.distracted.app.data.model.ProtectionMode
import com.distracted.app.data.prefs.ProtectionPreferences
import com.distracted.app.data.repository.PendingChangeRepository
import com.distracted.app.data.repository.RuleRepository
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Abstraction for wall/monotonic clocks and boot count so [ProtectionGate] stays testable.
 */
interface ClockProvider {
    fun wallTimeMillis(): Long
    fun elapsedRealtimeMillis(): Long
    fun bootCount(): Int
}

/**
 * Represents a weakening mutation that must pass through [ProtectionGate].
 */
sealed class ProtectedMutation {
    abstract val summary: String

    data class UpdateRule(val rule: BlockRule, override val summary: String) : ProtectedMutation()
    data class DeleteRule(val rule: BlockRule, override val summary: String) : ProtectedMutation()
    data class UpdateProtection(
        val config: ProtectionConfig,
        override val summary: String
    ) : ProtectedMutation()
}

/**
 * Result of verifying an accountability partner PIN attempt.
 */
sealed class PinCheckResult {
    data object Verified : PinCheckResult()
    data class Invalid(val remainingAttempts: Int) : PinCheckResult()
    data class LockedOut(val remainingMillis: Long) : PinCheckResult()
    data object NoPinConfigured : PinCheckResult()
}

/**
 * Result of executing or queuing a mutation through [ProtectionGate].
 */
sealed class GateOutcome {
    data object AppliedImmediately : GateOutcome()
    data class RequiresAuthorization(val mutation: ProtectedMutation) : GateOutcome()
    data class QueuedForCooldown(val pendingChange: PendingChange) : GateOutcome()
}

/**
 * Coordinates asymmetric enforcement:
 * - Tightening actions apply immediately.
 * - Weakening actions require either an active partner unlock session, a valid partner PIN,
 *   or queuing behind the configured waiting period (depending on [ProtectionMode]).
 */
class ProtectionGate(
    private val ruleRepository: RuleRepository,
    private val pendingChangeRepository: PendingChangeRepository,
    private val protectionPreferences: ProtectionPreferences,
    private val clock: ClockProvider
) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        const val MAX_PIN_ATTEMPTS = 5
        const val PIN_LOCKOUT_MILLIS = 5L * 60_000L
        const val PARTNER_SESSION_MILLIS = 5L * 60_000L
    }

    /**
     * Save or update a [BlockRule]. Tightening edits or new rules apply immediately;
     * weakening edits require authorization if protection is enabled.
     */
    suspend fun submitRuleSave(newRule: BlockRule): GateOutcome {
        if (newRule.id == 0L) {
            ruleRepository.upsert(newRule)
            return GateOutcome.AppliedImmediately
        }
        val existing = ruleRepository.getById(newRule.id)
        if (existing == null || !RuleChangeClassifier.isRuleWeakening(existing, newRule)) {
            ruleRepository.upsert(newRule)
            return GateOutcome.AppliedImmediately
        }

        val summary = "Modify rule \"${existing.name}\""
        return gateWeakeningMutation(ProtectedMutation.UpdateRule(newRule, summary))
    }

    /**
     * Delete a [BlockRule]. Disabled rules delete immediately; enabled rules are gated.
     */
    suspend fun submitRuleDelete(rule: BlockRule): GateOutcome {
        if (!RuleChangeClassifier.isRuleDeletionWeakening(rule)) {
            ruleRepository.deleteById(rule.id)
            return GateOutcome.AppliedImmediately
        }
        val summary = "Delete rule \"${rule.name}\""
        return gateWeakeningMutation(ProtectedMutation.DeleteRule(rule, summary))
    }

    /**
     * Update [ProtectionConfig]. Tightening settings apply immediately; weakening is gated.
     */
    suspend fun submitProtectionUpdate(
        newConfig: ProtectionConfig,
        summary: String = "Change protection settings"
    ): GateOutcome {
        val current = protectionPreferences.getConfig()
        if (!RuleChangeClassifier.isProtectionWeakening(current, newConfig)) {
            protectionPreferences.saveConfig(newConfig)
            return GateOutcome.AppliedImmediately
        }
        return gateWeakeningMutation(ProtectedMutation.UpdateProtection(newConfig, summary))
    }

    private suspend fun gateWeakeningMutation(mutation: ProtectedMutation): GateOutcome {
        val config = protectionPreferences.getConfig()
        val now = clock.wallTimeMillis()

        if (config.mode == ProtectionMode.NONE || config.isPartnerSessionActive(now)) {
            executeMutation(mutation)
            return GateOutcome.AppliedImmediately
        }
        return GateOutcome.RequiresAuthorization(mutation)
    }

    /**
     * Queue a previously gated weakening mutation behind the waiting period.
     */
    suspend fun queueMutationForCooldown(mutation: ProtectedMutation): GateOutcome {
        val config = protectionPreferences.getConfig()
        require(config.allowsCooldownRequest()) {
            "Waiting-period bypass is disabled in ${config.mode} mode."
        }

        val pending = when (mutation) {
            is ProtectedMutation.UpdateRule -> PendingChange(
                actionType = PendingActionType.UPDATE_RULE,
                targetRuleId = mutation.rule.id,
                payloadJson = json.encodeToString(mutation.rule),
                summary = mutation.summary,
                createdAtWallMillis = clock.wallTimeMillis(),
                createdAtElapsedMillis = clock.elapsedRealtimeMillis(),
                bootCountAtCreation = clock.bootCount(),
                requiredDurationMillis = config.cooldownHours * 3_600_000L
            )

            is ProtectedMutation.DeleteRule -> PendingChange(
                actionType = PendingActionType.DELETE_RULE,
                targetRuleId = mutation.rule.id,
                payloadJson = json.encodeToString(mutation.rule),
                summary = mutation.summary,
                createdAtWallMillis = clock.wallTimeMillis(),
                createdAtElapsedMillis = clock.elapsedRealtimeMillis(),
                bootCountAtCreation = clock.bootCount(),
                requiredDurationMillis = config.cooldownHours * 3_600_000L
            )

            is ProtectedMutation.UpdateProtection -> PendingChange(
                actionType = PendingActionType.UPDATE_PROTECTION,
                targetRuleId = null,
                payloadJson = json.encodeToString(mutation.config),
                summary = mutation.summary,
                createdAtWallMillis = clock.wallTimeMillis(),
                createdAtElapsedMillis = clock.elapsedRealtimeMillis(),
                bootCountAtCreation = clock.bootCount(),
                requiredDurationMillis = config.cooldownHours * 3_600_000L
            )
        }

        val insertedId = pendingChangeRepository.insert(pending)
        return GateOutcome.QueuedForCooldown(pending.copy(id = insertedId))
    }

    /**
     * Verify the accountability partner PIN, enforcing brute-force lockout.
     * On success, also opens a short partner session (5 minutes) so related edits don't
     * re-prompt repeatedly.
     */
    suspend fun verifyPartnerPin(enteredPin: String, startPartnerSession: Boolean = false): PinCheckResult {
        val config = protectionPreferences.getConfig()
        val now = clock.wallTimeMillis()

        if (!config.hasPartnerPin) return PinCheckResult.NoPinConfigured

        if (config.isPinLockedOut(now)) {
            return PinCheckResult.LockedOut(config.pinLockoutUntilMillis - now)
        }

        val matches = PinHasher.verifyPin(enteredPin, config.pinHash!!, config.pinSalt!!)
        if (matches) {
            if (startPartnerSession) {
                protectionPreferences.setPartnerUnlockSession(now + PARTNER_SESSION_MILLIS)
            } else {
                protectionPreferences.updatePinAttemptState(failedAttempts = 0, lockoutUntilMillis = 0L)
            }
            return PinCheckResult.Verified
        }

        val nextFailed = config.failedPinAttempts + 1
        return if (nextFailed >= MAX_PIN_ATTEMPTS) {
            protectionPreferences.updatePinAttemptState(
                failedAttempts = 0,
                lockoutUntilMillis = now + PIN_LOCKOUT_MILLIS
            )
            PinCheckResult.LockedOut(PIN_LOCKOUT_MILLIS)
        } else {
            protectionPreferences.updatePinAttemptState(
                failedAttempts = nextFailed,
                lockoutUntilMillis = 0L
            )
            PinCheckResult.Invalid(remainingAttempts = MAX_PIN_ATTEMPTS - nextFailed)
        }
    }

    /**
     * Authorize and immediately apply [mutation] using the accountability partner's PIN.
     */
    suspend fun authorizeWithPinAndApply(
        mutation: ProtectedMutation,
        enteredPin: String
    ): PinCheckResult {
        val check = verifyPartnerPin(enteredPin, startPartnerSession = false)
        if (check is PinCheckResult.Verified) {
            executeMutation(mutation)
        }
        return check
    }

    /**
     * Apply a [PendingChange] whose waiting period has completed.
     * Returns true if applied, false if still waiting or expired.
     */
    suspend fun applyMaturePendingChange(changeId: Long): Boolean {
        val change = pendingChangeRepository.getById(changeId) ?: return false
        val eval = CooldownEvaluator.evaluate(
            change = change,
            nowWallMillis = clock.wallTimeMillis(),
            nowElapsedMillis = clock.elapsedRealtimeMillis(),
            currentBootCount = clock.bootCount()
        )
        return when (eval.status) {
            PendingChangeStatus.PENDING -> false
            PendingChangeStatus.EXPIRED -> {
                pendingChangeRepository.deleteById(changeId)
                false
            }
            PendingChangeStatus.READY_TO_APPLY -> {
                when (change.actionType) {
                    PendingActionType.UPDATE_RULE -> {
                        val rule = json.decodeFromString<BlockRule>(change.payloadJson)
                        ruleRepository.upsert(rule)
                    }
                    PendingActionType.DELETE_RULE -> {
                        val id = change.targetRuleId
                            ?: json.decodeFromString<BlockRule>(change.payloadJson).id
                        ruleRepository.deleteById(id)
                    }
                    PendingActionType.UPDATE_PROTECTION -> {
                        val newCfg = json.decodeFromString<ProtectionConfig>(change.payloadJson)
                        protectionPreferences.saveConfig(newCfg)
                    }
                }
                pendingChangeRepository.deleteById(changeId)
                true
            }
        }
    }

    suspend fun cancelPendingChange(changeId: Long) {
        pendingChangeRepository.deleteById(changeId)
    }

    suspend fun endPartnerSession() {
        protectionPreferences.setPartnerUnlockSession(0L)
    }

    private suspend fun executeMutation(mutation: ProtectedMutation) {
        when (mutation) {
            is ProtectedMutation.UpdateRule -> ruleRepository.upsert(mutation.rule)
            is ProtectedMutation.DeleteRule -> ruleRepository.deleteById(mutation.rule.id)
            is ProtectedMutation.UpdateProtection -> protectionPreferences.saveConfig(mutation.config)
        }
    }
}
