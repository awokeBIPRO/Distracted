package com.distracted.app.system

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.distracted.app.DistractedApplication
import java.lang.ref.WeakReference

/**
 * System-bound Accessibility Service providing:
 * 1. Sub-100ms foreground app detection (even after app kill & reopen).
 * 2. Reliable [GLOBAL_ACTION_HOME] dismissal back to the home launcher.
 * 3. Optional Anti-Tamper Settings Guard that shields Distracted's App Info, Accessibility,
 *    Device Admin, and System Date & Time screens while Strict Protection is active.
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

        private const val MAX_TRAVERSAL_NODES = 80
        private const val MAX_TRAVERSAL_DEPTH = 8
    }

    private val coordinator: EnforcementCoordinator
        get() = (application as DistractedApplication).container.enforcementCoordinator

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        BlockerMonitorService.ensureRunning(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in IGNORED_TRANSIENT_PACKAGES) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                if (pkg in SETTINGS_AND_INSTALLER_PACKAGES && coordinator.shouldEnforceTamperGuard()) {
                    val tamperReason = detectTamperScreen()
                    if (tamperReason != null) {
                        coordinator.onTamperDetected(pkg, tamperReason)
                        return
                    }
                }
                coordinator.onForegroundPackageChanged(pkg)
            }
        }
    }

    override fun onInterrupt() {
        // Nothing to release; service stays connected.
    }

    override fun onDestroy() {
        instanceRef = null
        super.onDestroy()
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
                val child = node.getChild(i)
                collect(child, depth + 1)
            }
        }

        collect(root, 0)
        if (collectedTexts.isEmpty()) return null

        val joined = collectedTexts.joinToString(" | ")
        val appNameLower = "distracted"
        val packageLower = packageName.lowercase()

        if (joined.contains(appNameLower) || joined.contains(packageLower)) {
            return "Modifying or stopping Distracted in Android Settings is blocked while Tamper Guard is active."
        }

        if (CLOCK_TAMPER_KEYWORDS.any { joined.contains(it) }) {
            return "Changing system Date & Time is blocked while Tamper Guard is active to protect your waiting period and daily limits."
        }

        return null
    }
}
