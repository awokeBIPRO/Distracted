package com.distracted.app.system

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.distracted.app.DistractedApplication
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager watchdog ensuring [BlockerMonitorService] stays alive across
 * OEM process kills, memory pressure, and device reboots, while pruning old daily floor rows.
 */
class WatchdogWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!BlockerMonitorService.isRunning) {
            BlockerMonitorService.ensureRunning(applicationContext)
        }
        runCatching {
            val container = (applicationContext as DistractedApplication).container
            container.dailyUsageFloorRepository.pruneOldDays(daysToKeep = 7L)
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "distracted_enforcement_watchdog"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<WatchdogWorker>(
                15,
                TimeUnit.MINUTES
            ).build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
