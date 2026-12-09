package com.distracted.app.system

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import com.distracted.app.DistractedApplication
import com.distracted.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Fallback full-screen lock-screen blocker activity used only if SYSTEM_ALERT_WINDOW overlay
 * permission is temporarily unavailable.
 */
class BlockScreenActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_PACKAGE = "extra_package"
        private const val EXTRA_APP_NAME = "extra_app_name"
        private const val EXTRA_RULE_NAME = "extra_rule_name"
        private const val EXTRA_HEADLINE = "extra_headline"
        private const val EXTRA_REASON = "extra_reason"
        private const val EXTRA_UNLOCK_INFO = "extra_unlock_info"
        private const val EXTRA_CUSTOM_MESSAGE = "extra_custom_message"
        private const val EXTRA_CUSTOM_PHOTO = "extra_custom_photo"
        private const val EXTRA_IS_TAMPER = "extra_is_tamper"
        private const val EXTRA_FOOTER = "extra_footer"

        fun createIntent(
            context: Context,
            packageName: String,
            appName: String,
            ruleName: String,
            headline: String,
            reason: String,
            unlockInfo: String,
            customMessage: String,
            customPhotoPath: String?,
            isTamperShield: Boolean,
            protectionFooter: String
        ): Intent = Intent(context, BlockScreenActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(EXTRA_PACKAGE, packageName)
            putExtra(EXTRA_APP_NAME, appName)
            putExtra(EXTRA_RULE_NAME, ruleName)
            putExtra(EXTRA_HEADLINE, headline)
            putExtra(EXTRA_REASON, reason)
            putExtra(EXTRA_UNLOCK_INFO, unlockInfo)
            putExtra(EXTRA_CUSTOM_MESSAGE, customMessage)
            putExtra(EXTRA_CUSTOM_PHOTO, customPhotoPath)
            putExtra(EXTRA_IS_TAMPER, isTamperShield)
            putExtra(EXTRA_FOOTER, protectionFooter)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.overlay_blocker)

        val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: ""
        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "Blocked App"
        val ruleName = intent.getStringExtra(EXTRA_RULE_NAME) ?: "Rule"
        val reason = intent.getStringExtra(EXTRA_REASON) ?: "This app is currently restricted."
        val isTamper = intent.getBooleanExtra(EXTRA_IS_TAMPER, false)
        val customMessage = intent.getStringExtra(EXTRA_CUSTOM_MESSAGE).orEmpty()
        val customPhotoPath = intent.getStringExtra(EXTRA_CUSTOM_PHOTO)

        val formatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        findViewById<TextView>(R.id.overlay_clock).text = LocalTime.now().format(formatter)
        findViewById<TextView>(R.id.overlay_app_name).text = appName
        findViewById<TextView>(R.id.overlay_headline).text =
            intent.getStringExtra(EXTRA_HEADLINE) ?: "Time is up."
        findViewById<TextView>(R.id.overlay_reason).text = reason
        findViewById<TextView>(R.id.overlay_unlock_info).text =
            intent.getStringExtra(EXTRA_UNLOCK_INFO) ?: ""
        findViewById<TextView>(R.id.overlay_protection_footer).text =
            intent.getStringExtra(EXTRA_FOOTER) ?: ""
        findViewById<TextView>(R.id.overlay_custom_message).text =
            if (isTamper) {
                "You cannot force-stop or weaken Distracted while protection is locked."
            } else {
                customMessage.ifBlank { "Past-you set this lock while clear-headed. Put the phone down." }
            }

        if (!isTamper && !customPhotoPath.isNullOrBlank()) {
            val file = File(customPhotoPath)
            if (file.exists()) {
                val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                if (bmp != null) {
                    findViewById<ImageView>(R.id.overlay_custom_photo).apply {
                        setImageBitmap(bmp)
                        visibility = View.VISIBLE
                    }
                    findViewById<ImageView>(R.id.overlay_bg_photo).apply {
                        setImageBitmap(bmp)
                        visibility = View.VISIBLE
                    }
                    findViewById<ImageView>(R.id.overlay_app_icon).visibility = View.GONE
                }
            }
        }

        val actionButton = findViewById<Button>(R.id.overlay_leave_button)
        actionButton.text = getString(
            if (isTamper) R.string.overlay_return_home else R.string.overlay_accept_failure
        )
        actionButton.setOnClickListener {
            if (!isTamper && pkg.isNotBlank()) {
                val repo = (application as DistractedApplication).container.failureLogRepository
                CoroutineScope(Dispatchers.IO).launch {
                    repo.logFailure(
                        packageName = pkg,
                        appLabel = appName,
                        ruleName = ruleName,
                        reason = reason
                    )
                }
            }
            goHome()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goHome()
            }
        })
    }

    private fun goHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(homeIntent)
        finish()
    }
}
