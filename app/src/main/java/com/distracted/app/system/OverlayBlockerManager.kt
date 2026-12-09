package com.distracted.app.system

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.distracted.app.R
import com.distracted.app.data.model.BlockDecision
import com.distracted.app.data.model.ProtectionConfig

/**
 * Displays and manages an un-dismissible full-screen [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY]
 * blocking shield directly over restricted apps.
 *
 * - Captures all touches and Back/Escape key presses so the user cannot swipe away or interact
 *   with the blocked app underneath.
 * - Offers only a single "Leave App" exit that returns the user cleanly to the Home screen.
 * - Falls back to [BlockScreenActivity] if overlay permission is missing.
 */
class OverlayBlockerManager(
    private val context: Context,
    private val appsProvider: InstalledAppsProvider
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    @Volatile
    private var overlayContainer: InterceptFrameLayout? = null

    @Volatile
    private var currentlyBlockedPackage: String? = null

    fun isShowing(): Boolean = overlayContainer != null

    fun currentBlockedPackage(): String? = currentlyBlockedPackage

    fun showBlock(
        packageName: String,
        decision: BlockDecision.Blocked,
        protectionConfig: ProtectionConfig
    ) {
        mainHandler.post {
            if (!Settings.canDrawOverlays(context)) {
                launchFallbackActivity(packageName, decision, protectionConfig)
                return@post
            }

            currentlyBlockedPackage = packageName
            val existing = overlayContainer
            if (existing != null) {
                bindOverlayContent(existing, packageName, decision, protectionConfig)
                return@post
            }

            val wrapper = InterceptFrameLayout(context) {
                leaveBlockedApp()
            }
            LayoutInflater.from(context).inflate(R.layout.overlay_blocker, wrapper, true)
            bindOverlayContent(wrapper, packageName, decision, protectionConfig)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.OPAQUE
            ).apply {
                gravity = Gravity.CENTER
            }

            runCatching {
                windowManager.addView(wrapper, params)
                overlayContainer = wrapper
                wrapper.requestFocus()
            }.onFailure {
                currentlyBlockedPackage = null
                launchFallbackActivity(packageName, decision, protectionConfig)
            }
        }
    }

    fun dismiss() {
        mainHandler.post {
            val view = overlayContainer ?: return@post
            overlayContainer = null
            currentlyBlockedPackage = null
            runCatching { windowManager.removeViewImmediate(view) }
        }
    }

    private fun bindOverlayContent(
        root: View,
        packageName: String,
        decision: BlockDecision.Blocked,
        protectionConfig: ProtectionConfig
    ) {
        val iconView = root.findViewById<ImageView>(R.id.overlay_app_icon)
        val badgeView = root.findViewById<TextView>(R.id.overlay_badge)
        val headlineView = root.findViewById<TextView>(R.id.overlay_headline)
        val appNameView = root.findViewById<TextView>(R.id.overlay_app_name)
        val reasonView = root.findViewById<TextView>(R.id.overlay_reason)
        val unlockView = root.findViewById<TextView>(R.id.overlay_unlock_info)
        val reminderView = root.findViewById<TextView>(R.id.overlay_reminder)
        val leaveButton = root.findViewById<Button>(R.id.overlay_leave_button)
        val footerView = root.findViewById<TextView>(R.id.overlay_protection_footer)

        if (decision.isTamperShield) {
            iconView.setImageResource(R.drawable.ic_shield)
            badgeView.text = "TAMPER SHIELD ACTIVE"
            appNameView.text = "Protected Settings"
            reminderView.text = "Settings access is locked while Tamper Guard is enabled. " +
                "Unlock from Distracted using your accountability method."
        } else {
            val appIcon = appsProvider.getAppIcon(packageName)
            if (appIcon != null) {
                iconView.setImageDrawable(appIcon)
            } else {
                iconView.setImageResource(R.drawable.ic_shield)
            }
            badgeView.text = "BLOCKED BY DISTRACTED"
            appNameView.text = appsProvider.getAppLabel(packageName)
            reminderView.text = "Past-you set this rule while clear-headed. No 5-minute extensions."
        }

        headlineView.text = decision.headline
        reasonView.text = decision.reason
        unlockView.text = decision.unlockInfo
        footerView.text = "Protected by: ${protectionConfig.summaryLabel()}"

        leaveButton.setOnClickListener {
            leaveBlockedApp()
        }
    }

    private fun leaveBlockedApp() {
        val sentHomeViaAccessibility = BlockerAccessibilityService.performHomeAction()
        if (!sentHomeViaAccessibility) {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(homeIntent) }
        }
        // Delay dismissal slightly so the underlying app is never visible during transition home.
        mainHandler.postDelayed({ dismiss() }, 180L)
    }

    private fun launchFallbackActivity(
        packageName: String,
        decision: BlockDecision.Blocked,
        protectionConfig: ProtectionConfig
    ) {
        val intent = BlockScreenActivity.createIntent(
            context = context,
            packageName = packageName,
            appName = if (decision.isTamperShield) "Protected Settings" else appsProvider.getAppLabel(packageName),
            headline = decision.headline,
            reason = decision.reason,
            unlockInfo = decision.unlockInfo,
            protectionFooter = "Protected by: ${protectionConfig.summaryLabel()}"
        )
        runCatching { context.startActivity(intent) }
    }

    /**
     * FrameLayout wrapper that intercepts hardware/gesture Back events so the overlay
     * cannot be dismissed back into the restricted app.
     */
    private class InterceptFrameLayout(
        context: Context,
        private val onBackAttempt: () -> Unit
    ) : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (event.action == KeyEvent.ACTION_UP) {
                    onBackAttempt()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }
}
