package com.distracted.app.data.repository

import com.distracted.app.data.db.DailyUsageFloorDao
import com.distracted.app.data.db.DailyUsageFloorEntity
import java.time.LocalDate

/**
 * Persists monotonic confirmed daily usage per package so reboots or UsageStats gaps
 * never wipe or undercount time already spent today.
 */
class DailyUsageFloorRepository(private val dao: DailyUsageFloorDao) {

    suspend fun getAllForDate(dateIso: String = LocalDate.now().toString()): Map<String, Long> =
        dao.getForDate(dateIso).associate { it.packageName to it.confirmedMillis }

    suspend fun recordFloor(
        packageName: String,
        confirmedMillis: Long,
        dateIso: String = LocalDate.now().toString()
    ) {
        if (confirmedMillis <= 0L) return
        val existing = dao.getFloorMillis(dateIso, packageName) ?: 0L
        if (confirmedMillis > existing) {
            dao.upsert(
                DailyUsageFloorEntity(
                    dateIso = dateIso,
                    packageName = packageName,
                    confirmedMillis = confirmedMillis,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun pruneOldDays(daysToKeep: Long = 7L) {
        val cutoff = LocalDate.now().minusDays(daysToKeep).toString()
        dao.pruneOlderThan(cutoff)
    }
}
