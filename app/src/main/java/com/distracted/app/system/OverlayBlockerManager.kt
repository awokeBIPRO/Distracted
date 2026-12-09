package com.distracted.app.system

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Displays and manages an un-dismissible lock-screen style full-screen
 * [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY] shield over restricted apps.
 *
 * - Displays the partner-locked custom photo and personal message alongside the block reason.
 * - Captures all touches and Back/Escape key events so the user cannot swipe away or interact
 *   with the app underneath.
 * - For blocked apps, the ONLY button is "I accept I failed today", which logs the failure
 *   and sends the user straight back to the Home screen (no snooze / no ignore).
 */
class OverlayBlockerManager(
    private val context: Context,
    private val appsProvider: InstalledAppsProvider
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val clockFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    @Volatile
    private var overlayContainer: InterceptFrameLayout? = null

    @Volatile
    private var currentlyBlockedPackage: String? = null

    private var cachedPhotoKey: String? = null
    private var cachedPhotoBitmap: Bitmap? = null

    fun isShowing(): Boolean = overlayContainer != null

    fun currentBlockedPackage(): String? = currentlyBlockedPackage

    fun showBlock(
        packageName: String,
        decision: BlockDecision.Blocked,
        protectionConfig: ProtectionConfig,
        onAcceptFailure: (() -> Unit)? = null
    ) {
        mainHandler.post {
            if (!Settings.canDrawOverlays(context)) {
                launchFallbackActivity(packageName, decision, protectionConfig)
                return@post
            }

            currentlyBlockedPackage = packageName
            val existing = overlayContainer
            if (existing != null) {
                bindOverlayContent(existing, packageName, decision, protectionConfig, onAcceptFailure)
                return@post
            }

            val wrapper = InterceptFrameLayout(context) {
                // Pressing Back never reveals the blocked app; exit cleanly to Home.
                leaveToHomeOnly()
            }
            LayoutInflater.from(context).inflate(R.layout.overlay_blocker, wrapper, true)
            bindOverlayContent(wrapper, packageName, decision, protectionConfig, onAcceptFailure)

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
        protectionConfig: ProtectionConfig,
        onAcceptFailure: (() -> Unit)?
    ) {
        val clockView = root.findViewById<TextView>(R.id.overlay_clock)
        val badgeView = root.findViewById<TextView>(R.id.overlay_badge)
        val bgPhotoView = root.findViewById<ImageView>(R.id.overlay_bg_photo)
        val customPhotoView = root.findViewById<ImageView>(R.id.overlay_custom_photo)
        val iconView = root.findViewById<ImageView>(R.id.overlay_app_icon)
        val customMessageView = root.findViewById<TextView>(R.id.overlay_custom_message)
        val appNameView = root.findViewById<TextView>(R.id.overlay_app_name)
        val headlineView = root.findViewById<TextView>(R.id.overlay_headline)
        val reasonView = root.findViewById<TextView>(R.id.overlay_reason)
        val unlockView = root.findViewById<TextView>(R.id.overlay_unlock_info)
        val failureNoteView = root.findViewById<TextView>(R.id.overlay_failure_note)
        val actionButton = root.findViewById<Button>(R.id.overlay_leave_button)
        val footerView = root.findViewById<TextView>(R.id.overlay_protection_footer)

        clockView.text = LocalTime.now().format(clockFormatter)

        val photoBitmap = loadPhotoIfAvailable(protectionConfig.customBlockPhotoPath)
        if (!decision.isTamperShield && photoBitmap != null) {
            bgPhotoView.setImageBitmap(photoBitmap)
            bgPhotoView.visibility = View.VISIBLE
            customPhotoView.setImageBitmap(photoBitmap)
            customPhotoView.visibility = View.VISIBLE
            iconView.visibility = View.GONE
        } else {
            bgPhotoView.visibility = View.GONE
            customPhotoView.visibility = View.GONE
            iconView.visibility = View.VISIBLE
            if (decision.isTamperShield) {
                iconView.setImageResource(R.drawable.ic_shield)
            } else {
                val appIcon = appsProvider.getAppIcon(packageName)
                if (appIcon != null) {
                    iconView.setImageDrawable(appIcon)
                } else {
                    iconView.setImageResource(R.drawable.ic_shield)
                }
            }
        }

        if (decision.isTamperShield) {
            badgeView.text = "TAMPER SHIELD ACTIVE"
            appNameView.text = "Protected Android Setting"
            customMessageView.text = "You cannot force-stop or weaken Distracted while protection is locked."
            failureNoteView.text = "Unlock temporarily inside Distracted using your partner PIN or waiting period."
            actionButton.text = context.getString(R.string.overlay_return_home)
            actionButton.setOnClickListener {
                leaveToHomeOnly()
            }
        } else {
            badgeView.text = "LOCKED BY DISTRACTED"
            appNameView.text = appsProvider.getAppLabel(packageName)
            customMessageView.text = protectionConfig.customBlockMessage.ifBlank {
                "Past-you set this lock while clear-headed. Put the phone down."
            }
            failureNoteView.text =
                "No snooze. Tapping below logs this attempt in your failure log and closes the app."
            actionButton.text = context.getString(R.string.overlay_accept_failure)
            actionButton.setOnClickListener {
                onAcceptFailure?.invoke()
                leaveToHomeOnly()
            }
        }

        headlineView.text = decision.headline
        reasonView.text = decision.reason
        unlockView.text = decision.unlockInfo
        footerView.text = "Protected by: ${protectionConfig.summaryLabel()}"
    }

    private fun loadPhotoIfAvailable(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.canRead()) return null
        val key = "${file.absolutePath}:${file.lastModified()}"
        if (cachedPhotoKey == key && cachedPhotoBitmap != null) {
            return cachedPhotoBitmap
        }
        val decoded = decodeSampledBitmap(file, maxDimension = 1080) ?: return null
        cachedPhotoKey = key
        cachedPhotoBitmap = decoded
        return decoded
    }

    private fun decodeSampledBitmap(file: File, maxDimension: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return null

            var sampleSize = 1
            while (width / sampleSize > maxDimension || height / sampleSize > maxDimension) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull()
    }

    private fun leaveToHomeOnly() {
        val sentHomeViaAccessibility = BlockerAccessibilityService.performHomeAction()
        if (!sentHomeViaAccessibility) {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(homeIntent) }
        }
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
            ruleName = decision.rule.name,
            headline = decision.headline,
            reason = decision.reason,
            unlockInfo = decision.unlockInfo,
            customMessage = protectionConfig.customBlockMessage,
            customPhotoPath = protectionConfig.customBlockPhotoPath,
            isTamperShield = decision.isTamperShield,
            protectionFooter = "Protected by: ${protectionConfig.summaryLabel()}"
        )
        runCatching { context.startActivity(intent) }
    }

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
