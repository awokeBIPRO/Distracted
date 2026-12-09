package com.distracted.app.system

import android.content.Context
import com.distracted.app.data.model.BlockDecision
import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.ProtectionConfig
import com.distracted.app.data.model.ProtectionMode
import com.distracted.app.data.model.RuleType
import com.distracted.app.data.prefs.ProtectionPreferences
import com.distracted.app.data.repository.RuleRepository
import com.distracted.app.domain.RuleEvaluator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicReference

/**
 * Central real-time enforcement coordinator shared by [BlockerAccessibilityService]
 * and [BlockerMonitorService].
 *
 * Maintains an in-memory cache of rules and protection settings synchronized via Flow
 * so foreground app transitions can be evaluated in milliseconds without blocking on disk I/O.
 */
class EnforcementCoordinator(
    private val context: Context,
    private val ruleRepository: RuleRepository,
    private val protectionPreferences: ProtectionPreferences,
    private val usageTracker: UsageTracker,
    private val overlayBlockerManager: OverlayBlockerManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val cachedRules = AtomicReference<List<BlockRule>>(emptyList())
    private val cachedConfig = AtomicReference(ProtectionConfig())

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

    init {
        scope.launch {
            ruleRepository.rulesFlow.collect { rules ->
                cachedRules.set(rules)
                // Re-evaluate immediately when rules change.
                val pkg = _currentForegroundPackage.value
                if (pkg != null) {
                    evaluateAndEnforce(pkg)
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
        if (!config.tamperGuardEnabled) return false
        if (config.mode == ProtectionMode.NONE) return false
        return !config.isPartnerSessionActive(System.currentTimeMillis())
    }

    /**
     * Called immediately by [BlockerAccessibilityService] when the active foreground app changes.
     */
    fun onForegroundPackageChanged(packageName: String) {
        if (packageName.isBlank()) return
        _currentForegroundPackage.value = packageName

        // Never block Distracted itself so the user can view stats or enter the partner PIN.
        if (packageName == context.packageName) {
            tamperShieldActive = false
            if (overlayBlockerManager.isShowing()) {
                overlayBlockerManager.dismiss()
            }
            return
        }

        tamperShieldActive = false
        scope.launch {
            evaluateAndEnforce(packageName)
        }
    }

    /**
     * Called every second by [BlockerMonitorService] while the screen is interactive.
     * Catches mid-session limit crossings (e.g., hitting 30:00 inside Reels) and schedule starts.
     */
    fun onPeriodicTick() {
        if (!usageTracker.isScreenInteractive()) {
            if (overlayBlockerManager.isShowing()) {
                overlayBlockerManager.dismiss()
            }
            return
        }

        if (tamperShieldActive) return

        val foregroundPkg = _currentForegroundPackage.value
            ?: usageTracker.detectRecentForegroundPackage()
            ?: return

        if (foregroundPkg == context.packageName) {
            if (overlayBlockerManager.isShowing()) {
                overlayBlockerManager.dismiss()
            }
            return
        }

        scope.launch {
            evaluateAndEnforce(foregroundPkg)
        }
    }

    /**
     * Called by [BlockerAccessibilityService] when Settings/Installer tampering is detected
     * while Tamper Guard is armed.
     */
    fun onTamperDetected(packageName: String, detail: String) {
        val config = cachedConfig.get()
        if (!shouldEnforceTamperGuard(config)) return

        tamperShieldActive = true
        val decision = BlockDecision.Blocked(
            rule = tamperDummyRule,
            headline = "Protected setting.",
            reason = detail,
            unlockInfo = "Unlock temporarily inside Distracted to modify this setting.",
            isTamperShield = true
        )
        overlayBlockerManager.showBlock(packageName, decision, config)
    }

    private fun evaluateAndEnforce(packageName: String) {
        val rules = cachedRules.get()
        val config = cachedConfig.get()

        val applicable = rules.any { it.enabled && packageName in it.packages }
        if (!applicable) {
            if (!tamperShieldActive && overlayBlockerManager.isShowing()) {
                overlayBlockerManager.dismiss()
            }
            return
        }

        val usedMillis = usageTracker.getTodayUsageForPackage(
            packageName = packageName,
            liveForegroundPackage = packageName
        )

        val decision = RuleEvaluator.evaluate(
            packageName = packageName,
            usedMillisToday = usedMillis,
            rules = rules,
            now = ZonedDateTime.now()
        )

        when (decision) {
            is BlockDecision.Blocked -> {
                overlayBlockerManager.showBlock(packageName, decision, config)
            }
            is BlockDecision.Allowed -> {
                if (!tamperShieldActive && overlayBlockerManager.currentBlockedPackage() == packageName) {
                    overlayBlockerManager.dismiss()
                }
            }
        }
    }
}
