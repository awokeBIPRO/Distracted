package com.distracted.app.system

import android.content.Context
import android.os.SystemClock
import com.distracted.app.data.model.BlockDecision
import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.ProtectionConfig
import com.distracted.app.data.model.ProtectionMode
import com.distracted.app.data.model.RuleType
import com.distracted.app.data.prefs.ProtectionPreferences
import com.distracted.app.data.repository.FailureLogRepository
import com.distracted.app.data.repository.RuleRepository
import com.distracted.app.domain.RuleEvaluator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicReference

/**
 * Battery-optimized, event-driven real-time enforcement engine.
 *
 * Instead of polling `UsageStatsManager` every second:
 * - Zero timers or IPC run when the user is on the Home screen or inside non-restricted apps.
 * - Entering a restricted app triggers ONE incremental usage lookup and schedules ONE exact
 *   single-shot deadline coroutine for the exact second the daily limit runs out or a schedule
 *   blackout begins.
 * - Leaving the app or turning off the screen cancels the timer immediately and commits the
 *   elapsed monotonic duration to Room so reboots never lose tracked time.
 */
class EnforcementCoordinator(
    private val context: Context,
    private val ruleRepository: RuleRepository,
    private val protectionPreferences: ProtectionPreferences,
    private val failureLogRepository: FailureLogRepository,
    private val installedAppsProvider: InstalledAppsProvider,
    private val usageTracker: UsageTracker,
    private val overlayBlockerManager: OverlayBlockerManager
) {
    private data class ActiveRestrictedSession(
        val packageName: String,
        val sessionStartElapsedMillis: Long,
        val baseUsedMillisAtStart: Long
    ) {
        fun liveTotalMillis(nowElapsedMillis: Long = SystemClock.elapsedRealtime()): Long {
            val delta = (nowElapsedMillis - sessionStartElapsedMillis).coerceAtLeast(0L)
            return baseUsedMillisAtStart + delta
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val cachedRules = AtomicReference<List<BlockRule>>(emptyList())
    private val cachedRestrictedPackages = AtomicReference<Set<String>>(emptySet())
    private val cachedConfig = AtomicReference(ProtectionConfig())

    private val sessionLock = Any()

    @Volatile
    private var activeSession: ActiveRestrictedSession? = null

    @Volatile
    private var deadlineJob: Job? = null

    private val _currentForegroundPackage = MutableStateFlow<String?>(null)
    val currentForegroundPackage: StateFlow<String?> = _currentForegroundPackage.asStateFlow()

    @Volatile
    private var tamperShieldActive: Boolean = false

    private val tamperDummyRule = BlockRule(
        id = -1L,
        name = "Tamper Guard",
        packages = emptyList(),
        ruleType = RuleType.SCHEDULE,
        enabled = true
    )

    companion object {
        // Checkpoint active restricted sessions to Room every 2 minutes to guard against hard crashes.
        private const val SESSION_CHECKPOINT_INTERVAL_MILLIS = 120_000L
    }

    init {
        scope.launch {
            ruleRepository.rulesFlow.collect { rules ->
                cachedRules.set(rules)
                cachedRestrictedPackages.set(
                    rules.filter { it.enabled }.flatMap { it.packages }.toSet()
                )
                val pkg = _currentForegroundPackage.value
                if (pkg != null) {
                    evaluatePackageAndArmDeadline(pkg)
                }
            }
        }
        scope.launch {
            protectionPreferences.configFlow.collect { config ->
                cachedConfig.set(config)
                if (!shouldEnforceTamperGuard(config) && tamperShieldActive) {
                    tamperShieldActive = false
                    overlayBlockerManager.dismiss()
                }
            }
        }
    }

    fun getCachedRules(): List<BlockRule> = cachedRules.get()

    fun getCachedConfig(): ProtectionConfig = cachedConfig.get()

    fun shouldEnforceTamperGuard(config: ProtectionConfig = cachedConfig.get()): Boolean {
        if (!config.effectiveTamperGuardEnabled) return false
        if (config.mode == ProtectionMode.NONE && !config.strictModeEnabled) return false
        if (config.isPartnerSessionActive(System.currentTimeMillis())) return false
        // Allow initial permission onboarding before any rule or Strict Mode is armed.
        return config.strictModeEnabled || cachedRestrictedPackages.get().isNotEmpty()
    }

    /**
     * Returns live usage for [packageName] combining [baseFromTracker] with any active
     * in-memory restricted session down to the exact second.
     */
    fun combineWithLiveSession(packageName: String, baseFromTracker: Long): Long {
        val current = activeSession ?: return baseFromTracker
        if (current.packageName != packageName) return baseFromTracker
        return maxOf(baseFromTracker, current.liveTotalMillis())
    }

    /**
     * Called immediately by [BlockerAccessibilityService] when the active foreground app changes.
     */
    fun onForegroundPackageChanged(packageName: String) {
        if (packageName.isBlank()) return
        val previous = _currentForegroundPackage.value
        _currentForegroundPackage.value = packageName

        // Commit any active restricted session when leaving that package.
        if (previous != null && previous != packageName) {
            commitAndClearActiveSession()
        }

        // Never block Distracted itself so the user can view stats or enter the partner PIN.
        if (packageName == context.packageName) {
            tamperShieldActive = false
            cancelDeadlineTimer()
            if (overlayBlockerManager.isShowing()) {
                overlayBlockerManager.dismiss()
            }
            return
        }

        tamperShieldActive = false

        // Fast path: non-restricted app -> ZERO UsageStats queries, ZERO timers!
        if (packageName !in cachedRestrictedPackages.get()) {
            cancelDeadlineTimer()
            if (overlayBlockerManager.isShowing()) {
                overlayBlockerManager.dismiss()
            }
            return
        }

        scope.launch {
            evaluatePackageAndArmDeadline(packageName)
        }
    }

    /**
     * Called by [BlockerMonitorService] when screen turns off: commits live session to Room
     * and cancels timers so zero battery is consumed while screen is off.
     */
    fun onScreenOff() {
        commitAndClearActiveSession()
        cancelDeadlineTimer()
        if (overlayBlockerManager.isShowing()) {
            overlayBlockerManager.dismiss()
        }
    }

    /**
     * Called by [BlockerMonitorService] when screen turns back on or unlocks:
     * re-evaluates the foreground package immediately.
     */
    fun onScreenOn() {
        val pkg = _currentForegroundPackage.value
            ?: usageTracker.detectRecentForegroundPackage()
            ?: return
        onForegroundPackageChanged(pkg)
    }

    /**
     * Lightweight fallback used ONLY when AccessibilityService is not yet running.
     */
    fun onFallbackPollWhenAccessibilityDisabled() {
        if (!usageTracker.isScreenInteractive()) {
            onScreenOff()
            return
        }
        if (tamperShieldActive) return

        val pkg = usageTracker.detectRecentForegroundPackage() ?: return
        if (pkg != _currentForegroundPackage.value || pkg in cachedRestrictedPackages.get()) {
            onForegroundPackageChanged(pkg)
        }
    }

    /**
     * Called by [BlockerAccessibilityService] when Settings/PackageInstaller tampering is detected
     * while Tamper Guard / Strict Mode is armed.
     */
    fun onTamperDetected(packageName: String, detail: String) {
        val config = cachedConfig.get()
        if (!shouldEnforceTamperGuard(config)) return

        tamperShieldActive = true
        val decision = BlockDecision.Blocked(
            rule = tamperDummyRule,
            headline = "Protected setting.",
            reason = detail,
            unlockInfo = "Unlock temporarily inside Distracted using your partner PIN or waiting period.",
            isTamperShield = true
        )
        overlayBlockerManager.showBlock(
            packageName = packageName,
            decision = decision,
            protectionConfig = config
        )
    }

    /**
     * Records a failure log entry when the user taps "I accept I failed today" on a blocked app.
     */
    fun logAcceptedFailure(packageName: String, decision: BlockDecision.Blocked) {
        scope.launch(Dispatchers.IO) {
            failureLogRepository.logFailure(
                packageName = packageName,
                appLabel = installedAppsProvider.getAppLabel(packageName),
                ruleName = decision.rule.name,
                reason = decision.reason
            )
        }
    }

    private suspend fun evaluatePackageAndArmDeadline(packageName: String) {
        if (!usageTracker.isScreenInteractive()) return
        if (packageName == context.packageName) return

        val rules = cachedRules.get()
        val config = cachedConfig.get()

        if (packageName !in cachedRestrictedPackages.get()) {
            cancelDeadlineTimer()
            if (!tamperShieldActive && overlayBlockerManager.isShowing()) {
                overlayBlockerManager.dismiss()
            }
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val existing = activeSession
        val usedMillis = if (existing != null && existing.packageName == packageName) {
            existing.liveTotalMillis(nowElapsed)
        } else {
            val fromTracker = usageTracker.getTodayUsageForPackage(
                packageName = packageName,
                liveForegroundPackage = packageName
            )
            synchronized(sessionLock) {
                activeSession = ActiveRestrictedSession(
                    packageName = packageName,
                    sessionStartElapsedMillis = nowElapsed,
                    baseUsedMillisAtStart = fromTracker
                )
            }
            fromTracker
        }

        val now = ZonedDateTime.now()
        val decision = RuleEvaluator.evaluate(
            packageName = packageName,
            usedMillisToday = usedMillis,
            rules = rules,
            now = now
        )

        when (decision) {
            is BlockDecision.Blocked -> {
                cancelDeadlineTimer()
                usageTracker.recordConfirmedFloor(packageName, usedMillis)
                overlayBlockerManager.showBlock(
                    packageName = packageName,
                    decision = decision,
                    protectionConfig = config,
                    onAcceptFailure = { logAcceptedFailure(packageName, decision) }
                )
            }

            is BlockDecision.Allowed -> {
                if (!tamperShieldActive && overlayBlockerManager.currentBlockedPackage() == packageName) {
                    overlayBlockerManager.dismiss()
                }
                val nextDeadlineMillis = RuleEvaluator.millisUntilNextBlock(
                    packageName = packageName,
                    usedMillisToday = usedMillis,
                    rules = rules,
                    now = now
                )
                armSingleShotDeadline(packageName, nextDeadlineMillis)
            }
        }
    }

    private fun armSingleShotDeadline(packageName: String, deadlineMillis: Long?) {
        cancelDeadlineTimer()
        if (deadlineMillis == null) return

        // Wake at the exact deadline, or checkpoint after 2 minutes if deadline is farther away.
        val sleepMillis = minOf(
            deadlineMillis.coerceAtLeast(250L),
            SESSION_CHECKPOINT_INTERVAL_MILLIS
        )

        deadlineJob = scope.launch {
            delay(sleepMillis)
            if (_currentForegroundPackage.value != packageName) return@launch
            if (!usageTracker.isScreenInteractive()) {
                onScreenOff()
                return@launch
            }
            // Checkpoint current monotonic total to Room and re-evaluate exact block condition.
            val current = activeSession
            if (current != null && current.packageName == packageName) {
                usageTracker.recordConfirmedFloor(packageName, current.liveTotalMillis())
            }
            evaluatePackageAndArmDeadline(packageName)
        }
    }

    private fun commitAndClearActiveSession() {
        val ended = synchronized(sessionLock) {
            val prev = activeSession
            activeSession = null
            prev
        } ?: return

        val finalTotal = ended.liveTotalMillis()
        scope.launch(Dispatchers.IO) {
            usageTracker.recordConfirmedFloor(ended.packageName, finalTotal)
        }
    }

    private fun cancelDeadlineTimer() {
        deadlineJob?.cancel()
        deadlineJob = null
    }
}
