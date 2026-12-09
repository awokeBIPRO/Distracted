package com.distracted.app.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.distracted.app.data.model.AppUsageInfo
import com.distracted.app.data.model.BlockRule
import com.distracted.app.data.model.FailureLog
import com.distracted.app.data.model.InstalledApp
import com.distracted.app.data.model.PendingChange
import com.distracted.app.data.model.PendingChangeStatus
import com.distracted.app.data.model.ProtectionConfig
import com.distracted.app.data.model.ProtectionMode
import com.distracted.app.data.model.RuleType
import com.distracted.app.data.model.formatDurationShort
import com.distracted.app.di.AppContainer
import com.distracted.app.domain.CooldownEvaluator
import com.distracted.app.domain.GateOutcome
import com.distracted.app.domain.PinCheckResult
import com.distracted.app.domain.PinHasher
import com.distracted.app.domain.ProtectedMutation
import com.distracted.app.domain.RuleEvaluator
import com.distracted.app.system.PermissionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime

enum class QuickPreset {
    INSTAGRAM_30M,
    NO_SOCIAL_AFTER_MIDNIGHT,
    WEEKDAY_MORNING_NO_SOCIAL
}

data class PendingChangeUi(
    val change: PendingChange,
    val status: PendingChangeStatus,
    val remainingMillis: Long,
    val expiresInMillis: Long
)

data class MainUiState(
    val rules: List<BlockRule> = emptyList(),
    val protectionConfig: ProtectionConfig = ProtectionConfig(),
    val pendingChanges: List<PendingChangeUi> = emptyList(),
    val recentFailures: List<FailureLog> = emptyList(),
    val todayFailureCount: Int = 0,
    val permissionStatus: PermissionStatus = PermissionStatus(
        usageStatsGranted = false,
        overlayGranted = false,
        accessibilityEnabled = false,
        notificationsGranted = false,
        batteryOptimizationIgnored = false,
        deviceAdminActive = false
    ),
    val installedApps: List<InstalledApp> = emptyList(),
    val trackedAppUsages: List<AppUsageInfo> = emptyList(),
    val pendingGateMutation: ProtectedMutation? = null,
    val gatePinError: String? = null,
    val partnerSessionRemainingMillis: Long = 0L,
    val snackbarMessage: String? = null
)

class MainViewModel(private val container: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val rawPendingChanges = MutableStateFlow<List<PendingChange>>(emptyList())
    private var foregroundRefreshJob: Job? = null

    init {
        loadInstalledApps()
        observeCoreFlows()
    }

    private fun observeCoreFlows() {
        viewModelScope.launch {
            combine(
                container.ruleRepository.rulesFlow,
                container.protectionPreferences.configFlow,
                container.pendingChangeRepository.pendingChangesFlow,
                container.failureLogRepository.observeRecent(50),
                container.failureLogRepository.observeTodayCount()
            ) { rules, config, pending, failures, todayFailureCount ->
                CoreSnapshot(rules, config, pending, failures, todayFailureCount)
            }.collect { snap ->
                rawPendingChanges.value = snap.pending
                _uiState.update { state ->
                    state.copy(
                        rules = snap.rules,
                        protectionConfig = snap.config,
                        pendingChanges = evaluatePending(snap.pending),
                        recentFailures = snap.failures,
                        todayFailureCount = snap.todayFailureCount,
                        partnerSessionRemainingMillis = (snap.config.partnerUnlockUntilMillis - container.clockProvider.wallTimeMillis())
                            .coerceAtLeast(0L)
                    )
                }
                refreshUsageStats(snap.rules)
            }
        }
    }

    private data class CoreSnapshot(
        val rules: List<BlockRule>,
        val config: ProtectionConfig,
        val pending: List<PendingChange>,
        val failures: List<FailureLog>,
        val todayFailureCount: Int
    )

    /**
     * Runs live countdown & usage refreshes ONLY while the UI is actually visible on screen
     * so Distracted uses zero UI-loop CPU in the background.
     */
    fun setUiVisible(visible: Boolean) {
        if (!visible) {
            foregroundRefreshJob?.cancel()
            foregroundRefreshJob = null
            return
        }
        refreshPermissionsAndUsage()
        if (foregroundRefreshJob?.isActive == true) return
        foregroundRefreshJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(1_000L)
                tick++
                val now = container.clockProvider.wallTimeMillis()
                val currentConfig = _uiState.value.protectionConfig
                if (rawPendingChanges.value.isNotEmpty() || currentConfig.partnerUnlockUntilMillis > now) {
                    _uiState.update { state ->
                        state.copy(
                            pendingChanges = evaluatePending(rawPendingChanges.value),
                            partnerSessionRemainingMillis = (currentConfig.partnerUnlockUntilMillis - now)
                                .coerceAtLeast(0L)
                        )
                    }
                }
                if (tick % 10 == 0) {
                    refreshUsageStats(_uiState.value.rules)
                }
            }
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                container.installedAppsProvider.getLaunchableApps()
            }
            _uiState.update { it.copy(installedApps = apps) }
        }
    }

    fun refreshPermissionsAndUsage() {
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) {
                container.permissionChecker.getStatus()
            }
            _uiState.update { it.copy(permissionStatus = status) }
            refreshUsageStats(_uiState.value.rules)
        }
    }

    private fun refreshUsageStats(rules: List<BlockRule>) {
        viewModelScope.launch {
            val usageInfos = withContext(Dispatchers.IO) {
                val trackedPackages = rules.flatMap { it.packages }.distinct()
                if (trackedPackages.isEmpty()) return@withContext emptyList()

                val todayUsage = container.usageTracker.getTodayUsageByPackage()
                val now = ZonedDateTime.now()

                trackedPackages.map { pkg ->
                    val baseUsed = todayUsage[pkg] ?: 0L
                    val used = container.enforcementCoordinator.combineWithLiveSession(pkg, baseUsed)
                    val matchingRules = rules.filter { pkg in it.packages }
                    val strictestLimitMillis =
                        RuleEvaluator.strictestActiveDailyLimitMillis(pkg, matchingRules, now)

                    val decision = RuleEvaluator.evaluate(
                        packageName = pkg,
                        usedMillisToday = used,
                        rules = rules,
                        now = now
                    )

                    AppUsageInfo(
                        packageName = pkg,
                        label = container.installedAppsProvider.getAppLabel(pkg),
                        usedMillisToday = used,
                        strictestDailyLimitMillis = strictestLimitMillis,
                        blockDecision = decision,
                        matchingRules = matchingRules
                    )
                }.sortedByDescending { it.usedMillisToday }
            }
            _uiState.update { it.copy(trackedAppUsages = usageInfos) }
        }
    }

    private fun evaluatePending(changes: List<PendingChange>): List<PendingChangeUi> {
        val nowWall = container.clockProvider.wallTimeMillis()
        val nowElapsed = container.clockProvider.elapsedRealtimeMillis()
        val bootCount = container.clockProvider.bootCount()

        return changes.map { change ->
            val eval = CooldownEvaluator.evaluate(change, nowWall, nowElapsed, bootCount)
            PendingChangeUi(
                change = change,
                status = eval.status,
                remainingMillis = eval.remainingMillis,
                expiresInMillis = eval.expiresInMillis
            )
        }
    }

    fun saveRule(rule: BlockRule) {
        viewModelScope.launch {
            handleGateOutcome(
                outcome = container.protectionGate.submitRuleSave(rule),
                appliedMessage = if (rule.id == 0L) "Rule created & active" else "Rule updated"
            )
        }
    }

    fun toggleRuleEnabled(rule: BlockRule) {
        saveRule(rule.copy(enabled = !rule.enabled))
    }

    fun deleteRule(rule: BlockRule) {
        viewModelScope.launch {
            handleGateOutcome(
                outcome = container.protectionGate.submitRuleDelete(rule),
                appliedMessage = "Rule deleted"
            )
        }
    }

    fun addQuickPreset(preset: QuickPreset) {
        viewModelScope.launch {
            val installedSet = _uiState.value.installedApps.map { it.packageName }.toSet()
            val socialInstalled = BlockRule.POPULAR_SOCIAL_PACKAGES.filter { it in installedSet }
            val fallbackSocial = socialInstalled.ifEmpty { listOf("com.instagram.android") }

            val rule = when (preset) {
                QuickPreset.INSTAGRAM_30M -> BlockRule(
                    name = "Instagram 30m Daily Cap",
                    packages = listOf("com.instagram.android"),
                    ruleType = RuleType.DAILY_LIMIT,
                    dailyLimitMinutes = 30,
                    activeDayValues = BlockRule.ALL_DAYS,
                    enabled = true
                )

                QuickPreset.NO_SOCIAL_AFTER_MIDNIGHT -> BlockRule(
                    name = "No Social After Midnight",
                    packages = fallbackSocial,
                    ruleType = RuleType.SCHEDULE,
                    startMinuteOfDay = 0,
                    endMinuteOfDay = 360,
                    activeDayValues = BlockRule.ALL_DAYS,
                    enabled = true
                )

                QuickPreset.WEEKDAY_MORNING_NO_SOCIAL -> BlockRule(
                    name = "No Social Before Noon (Weekdays)",
                    packages = fallbackSocial,
                    ruleType = RuleType.SCHEDULE,
                    startMinuteOfDay = 0,
                    endMinuteOfDay = 720,
                    activeDayValues = BlockRule.WEEKDAYS,
                    enabled = true
                )
            }
            saveRule(rule)
        }
    }

    fun toggleStrictMode(enabled: Boolean) {
        viewModelScope.launch {
            val current = _uiState.value.protectionConfig
            val nextMode = if (enabled && current.mode == ProtectionMode.NONE) {
                if (current.hasPartnerPin) ProtectionMode.STRICT_PIN else ProtectionMode.COOLDOWN
            } else {
                current.mode
            }
            val updated = current.copy(
                strictModeEnabled = enabled,
                tamperGuardEnabled = if (enabled) true else current.tamperGuardEnabled,
                mode = nextMode
            )
            handleGateOutcome(
                outcome = container.protectionGate.submitProtectionUpdate(
                    newConfig = updated,
                    summary = if (enabled) "Enable Strict Mode" else "Disable Strict Mode"
                ),
                appliedMessage = if (enabled) {
                    "Strict Mode enabled — survives reboots & blocks Force Stop"
                } else {
                    "Strict Mode disabled"
                }
            )
        }
    }

    fun updateBlockScreenContent(message: String, pickedPhotoUri: Uri?, clearPhoto: Boolean) {
        viewModelScope.launch {
            val current = _uiState.value.protectionConfig
            val resolvedPhotoPath = when {
                clearPhoto -> null
                pickedPhotoUri != null -> withContext(Dispatchers.IO) {
                    container.blockPhotoStorage.importPhotoFromUri(pickedPhotoUri)
                } ?: current.customBlockPhotoPath
                else -> current.customBlockPhotoPath
            }

            val updated = current.copy(
                customBlockMessage = message.trim(),
                customBlockPhotoPath = resolvedPhotoPath
            )

            handleGateOutcome(
                outcome = container.protectionGate.submitProtectionUpdate(
                    newConfig = updated,
                    summary = "Update partner-locked block screen message/photo"
                ),
                appliedMessage = "Block screen updated & locked"
            )
        }
    }

    fun updateProtectionMode(newMode: ProtectionMode) {
        viewModelScope.launch {
            val current = _uiState.value.protectionConfig
            if ((newMode == ProtectionMode.PIN_OR_COOLDOWN || newMode == ProtectionMode.STRICT_PIN) &&
                !current.hasPartnerPin
            ) {
                showSnackbar("Set an Accountability Partner PIN first before enabling PIN protection.")
                return@launch
            }
            val updated = current.copy(mode = newMode)
            handleGateOutcome(
                outcome = container.protectionGate.submitProtectionUpdate(
                    newConfig = updated,
                    summary = "Change protection mode to ${newMode.name.replace('_', ' ').lowercase()}"
                ),
                appliedMessage = "Protection mode updated"
            )
        }
    }

    fun updateCooldownHours(hours: Int) {
        viewModelScope.launch {
            val current = _uiState.value.protectionConfig
            val updated = current.copy(cooldownHours = hours.coerceIn(1, 168))
            handleGateOutcome(
                outcome = container.protectionGate.submitProtectionUpdate(
                    newConfig = updated,
                    summary = "Change waiting period to ${hours}h"
                ),
                appliedMessage = "Waiting period set to ${hours}h"
            )
        }
    }

    fun toggleTamperGuard(enabled: Boolean) {
        viewModelScope.launch {
            val current = _uiState.value.protectionConfig
            if (!enabled && current.strictModeEnabled) {
                showSnackbar("Tamper Guard is required while Strict Mode is active.")
                return@launch
            }
            val updated = current.copy(tamperGuardEnabled = enabled)
            handleGateOutcome(
                outcome = container.protectionGate.submitProtectionUpdate(
                    newConfig = updated,
                    summary = if (enabled) "Enable Settings Tamper Guard" else "Disable Settings Tamper Guard"
                ),
                appliedMessage = if (enabled) "Settings Tamper Guard armed" else "Settings Tamper Guard disabled"
            )
        }
    }

    fun setPartnerPin(partnerName: String, rawPin: String) {
        viewModelScope.launch {
            val current = _uiState.value.protectionConfig
            val hashed = withContext(Dispatchers.Default) { PinHasher.hashPin(rawPin) }
            val nextMode = if (current.mode == ProtectionMode.NONE || current.mode == ProtectionMode.COOLDOWN) {
                ProtectionMode.PIN_OR_COOLDOWN
            } else {
                current.mode
            }
            val updated = current.copy(
                partnerName = partnerName.trim().ifBlank { "Accountability Partner" },
                pinHash = hashed.hashBase64,
                pinSalt = hashed.saltBase64,
                mode = nextMode
            )
            handleGateOutcome(
                outcome = container.protectionGate.submitProtectionUpdate(
                    newConfig = updated,
                    summary = "Update Accountability Partner PIN"
                ),
                appliedMessage = "Partner PIN saved for ${updated.partnerName}"
            )
        }
    }

    fun authorizePendingGateWithPin(pin: String) {
        val mutation = _uiState.value.pendingGateMutation ?: return
        viewModelScope.launch {
            when (val result = container.protectionGate.authorizeWithPinAndApply(mutation, pin)) {
                PinCheckResult.Verified -> {
                    _uiState.update {
                        it.copy(
                            pendingGateMutation = null,
                            gatePinError = null,
                            snackbarMessage = "Approved by partner PIN"
                        )
                    }
                }
                is PinCheckResult.Invalid -> {
                    _uiState.update {
                        it.copy(gatePinError = "Incorrect PIN (${result.remainingAttempts} attempts left)")
                    }
                }
                is PinCheckResult.LockedOut -> {
                    _uiState.update {
                        it.copy(
                            gatePinError = "Too many wrong attempts. Locked for ${formatDurationShort(result.remainingMillis)}."
                        )
                    }
                }
                PinCheckResult.NoPinConfigured -> {
                    _uiState.update { it.copy(gatePinError = "No partner PIN is configured.") }
                }
            }
        }
    }

    fun queuePendingGateForCooldown() {
        val mutation = _uiState.value.pendingGateMutation ?: return
        viewModelScope.launch {
            runCatching {
                container.protectionGate.queueMutationForCooldown(mutation)
            }.onSuccess {
                val hours = _uiState.value.protectionConfig.cooldownHours
                _uiState.update {
                    it.copy(
                        pendingGateMutation = null,
                        gatePinError = null,
                        snackbarMessage = "Request queued. Unlocks in ${hours}h — stay strong!"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(gatePinError = err.message ?: "Waiting period is not allowed in current mode.")
                }
            }
        }
    }

    fun dismissGateDialog() {
        _uiState.update { it.copy(pendingGateMutation = null, gatePinError = null) }
    }

    fun unlockPartnerSession(pin: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            when (val result = container.protectionGate.verifyPartnerPin(pin, startPartnerSession = true)) {
                PinCheckResult.Verified -> {
                    showSnackbar("Partner session unlocked for 5 minutes")
                    onResult(null)
                }
                is PinCheckResult.Invalid -> {
                    onResult("Incorrect PIN (${result.remainingAttempts} attempts left)")
                }
                is PinCheckResult.LockedOut -> {
                    onResult("Locked for ${formatDurationShort(result.remainingMillis)}")
                }
                PinCheckResult.NoPinConfigured -> {
                    onResult("No partner PIN configured yet.")
                }
            }
        }
    }

    fun endPartnerSessionNow() {
        viewModelScope.launch {
            container.protectionGate.endPartnerSession()
            showSnackbar("Vault re-locked immediately")
        }
    }

    fun applyPendingChange(changeId: Long) {
        viewModelScope.launch {
            val applied = container.protectionGate.applyMaturePendingChange(changeId)
            showSnackbar(
                if (applied) "Pending change applied" else "Request is still waiting or expired"
            )
        }
    }

    fun cancelPendingChange(changeId: Long) {
        viewModelScope.launch {
            container.protectionGate.cancelPendingChange(changeId)
            showSnackbar("Request cancelled — rules stay strong!")
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun handleGateOutcome(outcome: GateOutcome, appliedMessage: String) {
        when (outcome) {
            GateOutcome.AppliedImmediately -> showSnackbar(appliedMessage)
            is GateOutcome.RequiresAuthorization -> {
                _uiState.update {
                    it.copy(pendingGateMutation = outcome.mutation, gatePinError = null)
                }
            }
            is GateOutcome.QueuedForCooldown -> {
                showSnackbar("Queued for waiting period")
            }
        }
    }

    private fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(container) as T
        }
    }
}
