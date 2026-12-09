package com.distracted.app.data.model

import kotlinx.serialization.Serializable

/**
 * Actions that can be queued behind a waiting period when weakening protection.
 */
@Serializable
enum class PendingActionType {
    UPDATE_RULE,
    DELETE_RULE,
    UPDATE_PROTECTION
}

/**
 * Lifecycle state of a queued weakening request.
 */
enum class PendingChangeStatus {
    PENDING,
    READY_TO_APPLY,
    EXPIRED
}

/**
 * Domain model representing a requested weakening change waiting out its cooling-off period.
 */
data class PendingChange(
    val id: Long = 0L,
    val actionType: PendingActionType,
    val targetRuleId: Long? = null,
    val payloadJson: String,
    val summary: String,
    val createdAtWallMillis: Long,
    val createdAtElapsedMillis: Long,
    val bootCountAtCreation: Int,
    val requiredDurationMillis: Long
)
