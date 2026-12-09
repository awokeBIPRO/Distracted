package com.distracted.app.di

import android.content.Context
import com.distracted.app.data.db.DistractedDatabase
import com.distracted.app.data.prefs.ProtectionPreferences
import com.distracted.app.data.repository.DailyUsageFloorRepository
import com.distracted.app.data.repository.FailureLogRepository
import com.distracted.app.data.repository.PendingChangeRepository
import com.distracted.app.data.repository.RuleRepository
import com.distracted.app.domain.ProtectionGate
import com.distracted.app.system.AndroidClockProvider
import com.distracted.app.system.BlockPhotoStorage
import com.distracted.app.system.EnforcementCoordinator
import com.distracted.app.system.InstalledAppsProvider
import com.distracted.app.system.OverlayBlockerManager
import com.distracted.app.system.PermissionChecker
import com.distracted.app.system.UsageTracker

/**
 * Simple manual dependency container scoped to the application lifecycle.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: DistractedDatabase = DistractedDatabase.build(appContext)
    val ruleRepository: RuleRepository = RuleRepository(database.blockRuleDao())
    val pendingChangeRepository: PendingChangeRepository =
        PendingChangeRepository(database.pendingChangeDao())
    val failureLogRepository: FailureLogRepository = FailureLogRepository(database.failureLogDao())
    val dailyUsageFloorRepository: DailyUsageFloorRepository =
        DailyUsageFloorRepository(database.dailyUsageFloorDao())
    val protectionPreferences: ProtectionPreferences = ProtectionPreferences(appContext)

    val clockProvider: AndroidClockProvider = AndroidClockProvider(appContext)
    val permissionChecker: PermissionChecker = PermissionChecker(appContext)
    val installedAppsProvider: InstalledAppsProvider = InstalledAppsProvider(appContext)
    val blockPhotoStorage: BlockPhotoStorage = BlockPhotoStorage(appContext)
    val usageTracker: UsageTracker =
        UsageTracker(appContext, permissionChecker, dailyUsageFloorRepository)
    val overlayBlockerManager: OverlayBlockerManager =
        OverlayBlockerManager(appContext, installedAppsProvider)

    val protectionGate: ProtectionGate = ProtectionGate(
        ruleRepository = ruleRepository,
        pendingChangeRepository = pendingChangeRepository,
        protectionPreferences = protectionPreferences,
        clock = clockProvider
    )

    val enforcementCoordinator: EnforcementCoordinator = EnforcementCoordinator(
        context = appContext,
        ruleRepository = ruleRepository,
        protectionPreferences = protectionPreferences,
        failureLogRepository = failureLogRepository,
        installedAppsProvider = installedAppsProvider,
        usageTracker = usageTracker,
        overlayBlockerManager = overlayBlockerManager
    )
}
