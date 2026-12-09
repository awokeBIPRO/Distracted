package com.distracted.app.data.repository

import com.distracted.app.data.db.FailureLogDao
import com.distracted.app.data.db.FailureLogEntity
import com.distracted.app.data.model.FailureLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

class FailureLogRepository(private val dao: FailureLogDao) {

    fun observeRecent(limit: Int = 50): Flow<List<FailureLog>> =
        dao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    fun observeTodayCount(dateIso: String = LocalDate.now().toString()): Flow<Int> =
        dao.observeCountForDate(dateIso)

    suspend fun logFailure(
        packageName: String,
        appLabel: String,
        ruleName: String,
        reason: String,
        timestampMillis: Long = System.currentTimeMillis(),
        dateIso: String = LocalDate.now().toString()
    ): Long {
        return dao.insert(
            FailureLogEntity(
                packageName = packageName,
                appLabel = appLabel,
                ruleName = ruleName,
                reason = reason,
                timestampMillis = timestampMillis,
                dateIso = dateIso
            )
        )
    }
}
