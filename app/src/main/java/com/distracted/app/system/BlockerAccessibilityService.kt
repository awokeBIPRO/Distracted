package com.distracted.app.system

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.distracted.app.DistractedApplication
import java.lang.ref.WeakReference

/**
 * System-bound Accessibility Service providing:
 * 1. Sub-100ms foreground app detection with zero background polling.
 * 2. Reliable [GLOBAL_ACTION_HOME] dismissal back to the home launcher.
 * 3. Aggressive Anti-Force-Stop & Anti-Tamper Settings Guard that immediately ejects the user
 *    from Distracted's App Info / Force Stop / Uninstall / Accessibility / Device Admin /
 *    Date & Time screens while protection is armed.
 * 4. Automatic self-healing restart of [BlockerMonitorService] if the OS killed it.
 */
class BlockerAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var instanceRef: WeakReference<BlockerAccessibilityService>? = null

        fun isRunning(): Boolean = instanceRef?.get() != null

        fun performHomeAction(): Boolean {
            val service = instanceRef?.get() ?: return false
            return runCatching { service.performGlobalAction(GLOBAL_ACTION_HOME) }.getOrDefault(false)
        }

        private val IGNORED_TRANSIENT_PACKAGES = setOf(
            "com.android.systemui",
            "android",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.swiftkey.swiftkeyconfigurator",
            "com.touchtype.swiftkey"
        )

        private val SETTINGS_AND_INSTALLER_PACKAGES = setOf(
            "com.android.settings",
            "com.samsung.android.settings",
            "com.miui.securitycenter",
            "com.coloros.safecenter",
            "com.oplus.safecenter",
            "com.oplus.appdetail",
            "com.oneplus.security",
            "com.huawei.systemmanager",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller"
        )

        private val CLOCK_TAMPER_KEYWORDS = listOf(
            "date & time",
            "date and time",
            "set time",
            "set date",
            "automatic date",
            "use network-provided time"
        )

        private val SETTINGS_PROTECTED_SUBSCREEN_KEYWORDS = listOf(
            "force stop",
            "uninstall",
            "clear storage",
            "clear data",
            "device admin",
            "deactivate",
            "display over other apps",
            "usage access",
            "accessibility"
        )

        private const val MAX_TRAVERSAL_NODES = 100
        private const val MAX_TRAVERSAL_DEPTH = 9
        private const val CONTENT_SCAN_THROTTLE_MILLIS = 200L
    }

    private var lastContentScanElapsedMillis: Long = 0L

    private val coordinator: EnforcementCoordinator
        get() = (application as DistractedApplication).container.enforcementCoordinator

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        BlockerMonitorService.ensureRunning(this)
        WatchdogWorker.schedule(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in IGNORED_TRANSIENT_PACKAGES) return

        // Self-heal the foreground monitor service if Android killed it.
        if (!BlockerMonitorService.isRunning) {
            BlockerMonitorService.ensureRunning(this)
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                if (pkg in SETTINGS_AND_INSTALLER_PACKAGES && coordinator.shouldEnforceTamperGuard()) {
                    if (checkAndBlockTamper(pkg)) return
                }
                coordinator.onForegroundPackageChanged(pkg)
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                // ONLY inspect content changes inside Settings/PackageInstaller (zero CPU in other apps!).
                if (pkg !in SETTINGS_AND_INSTALLER_PACKAGES) return
                if (!coordinator.shouldEnforceTamperGuard()) return

                val nowElapsed = SystemClock.elapsedRealtime()
                if (nowElapsed - lastContentScanElapsedMillis < CONTENT_SCAN_THROTTLE_MILLIS) return
                lastContentScanElapsedMillis = nowElapsed

                checkAndBlockTamper(pkg)
            }
        }
    }

    override fun onInterrupt() {
        // Keep service bound.
    }

    override fun onDestroy() {
        instanceRef = null
        super.onDestroy()
    }

    private fun checkAndBlockTamper(pkg: String): Boolean {
        val tamperReason = detectTamperScreen() ?: return false
        // Immediately eject the user out of Settings BEFORE their finger can reach Force Stop.
        performGlobalAction(GLOBAL_ACTION_HOME)
        coordinator.onTamperDetected(pkg, tamperReason)
        return true
    }

    private fun detectTamperScreen(): String? {
        val root = rootInActiveWindow ?: return null
        val collectedTexts = mutableListOf<String>()
        var visited = 0

        fun collect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_TRAVERSAL_DEPTH || visited >= MAX_TRAVERSAL_NODES) return
            visited++
            node.text?.toString()?.takeIf { it.isNotBlank() }?.let { collectedTexts += it.lowercase() }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let {
                collectedTexts += it.lowercase()
            }
            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (visited >= MAX_TRAVERSAL_NODES) break
                collect(node.getChild(i), depth + 1)
            }
        }

        collect(root, 0)
        if (collectedTexts.isEmpty()) return null

        val joined = collectedTexts.joinToString(" | ")
        val appNameLower = "distracted"
        val packageLower = packageName.lowercase()

        if (joined.contains(appNameLower) || joined.contains(packageLower)) {
            val isActionScreen = SETTINGS_PROTECTED_SUBSCREEN_KEYWORDS.any { joined.contains(it) }
            return if (isActionScreen) {
                "Force-stopping, uninstalling, or modifying Distracted permissions is blocked while protection is active."
            } else {
                "Modifying Distracted inside Android Settings is blocked while Tamper Guard is active."
            }
        }

        if (CLOCK_TAMPER_KEYWORDS.any { joined.contains(it) }) {
            return "Changing system Date & Time is blocked while Tamper Guard is active to protect your waiting period and daily limits."
        }

        return null
    }
}
