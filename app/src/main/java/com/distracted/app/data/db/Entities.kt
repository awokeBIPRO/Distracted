package com.distracted.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.FailureLog
import com.distracted.app.data.model.PendingActionType
import com.distracted.app.data.model.PendingChange
import com.distracted.app.data.model.RuleType

@Entity(tableName = "block_rules")
data class BlockRuleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val packagesCsv: String,
    val ruleType: String,
    val dailyLimitMinutes: Int,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val activeDaysCsv: String,
    val enabled: Boolean,
    val createdAtMillis: Long
) {
    fun toDomain(): BlockRule = BlockRule(
        id = id,
        name = name,
        packages = packagesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        ruleType = runCatching { RuleType.valueOf(ruleType) }.getOrDefault(RuleType.DAILY_LIMIT),
        dailyLimitMinutes = dailyLimitMinutes,
        startMinuteOfDay = startMinuteOfDay,
        endMinuteOfDay = endMinuteOfDay,
        activeDayValues = activeDaysCsv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet(),
        enabled = enabled,
        createdAtMillis = createdAtMillis
    )

    companion object {
        fun fromDomain(rule: BlockRule): BlockRuleEntity = BlockRuleEntity(
            id = rule.id,
            name = rule.name,
            packagesCsv = rule.packages.distinct().joinToString(","),
            ruleType = rule.ruleType.name,
            dailyLimitMinutes = rule.dailyLimitMinutes,
            startMinuteOfDay = rule.startMinuteOfDay,
            endMinuteOfDay = rule.endMinuteOfDay,
            activeDaysCsv = rule.activeDayValues.sorted().joinToString(","),
            enabled = rule.enabled,
            createdAtMillis = rule.createdAtMillis
        )
    }
}

@Entity(tableName = "pending_changes")
data class PendingChangeEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val actionType: String,
    val targetRuleId: Long?,
    val payloadJson: String,
    val summary: String,
    val createdAtWallMillis: Long,
    val createdAtElapsedMillis: Long,
    val bootCountAtCreation: Int,
    val requiredDurationMillis: Long
) {
    fun toDomain(): PendingChange = PendingChange(
        id = id,
        actionType = PendingActionType.valueOf(actionType),
        targetRuleId = targetRuleId,
        payloadJson = payloadJson,
        summary = summary,
        createdAtWallMillis = createdAtWallMillis,
        createdAtElapsedMillis = createdAtElapsedMillis,
        bootCountAtCreation = bootCountAtCreation,
        requiredDurationMillis = requiredDurationMillis
    )

    companion object {
        fun fromDomain(change: PendingChange): PendingChangeEntity = PendingChangeEntity(
            id = change.id,
            actionType = change.actionType.name,
            targetRuleId = change.targetRuleId,
            payloadJson = change.payloadJson,
            summary = change.summary,
            createdAtWallMillis = change.createdAtWallMillis,
            createdAtElapsedMillis = change.createdAtElapsedMillis,
            bootCountAtCreation = change.bootCountAtCreation,
            requiredDurationMillis = change.requiredDurationMillis
        )
    }
}

@Entity(tableName = "failure_logs")
data class FailureLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val packageName: String,
    val appLabel: String,
    val ruleName: String,
    val reason: String,
    val timestampMillis: Long,
    val dateIso: String
) {
    fun toDomain(): FailureLog = FailureLog(
        id = id,
        packageName = packageName,
        appLabel = appLabel,
        ruleName = ruleName,
        reason = reason,
        timestampMillis = timestampMillis,
        dateIso = dateIso
    )

    companion object {
        fun fromDomain(log: FailureLog): FailureLogEntity = FailureLogEntity(
            id = log.id,
            packageName = log.packageName,
            appLabel = log.appLabel,
            ruleName = log.ruleName,
            reason = log.reason,
            timestampMillis = log.timestampMillis,
            dateIso = log.dateIso
        )
    }
}

/**
 * Persisted monotonic high-water mark for daily app usage so rebooting or UsageStats hiccups
 * can never reset or reduce today's accumulated usage time.
 */
@Entity(
    tableName = "daily_usage_floor",
    primaryKeys = ["dateIso", "packageName"]
)
data class DailyUsageFloorEntity(
    val dateIso: String,
    val packageName: String,
    val confirmedMillis: Long,
    val updatedAtMillis: Long
)
