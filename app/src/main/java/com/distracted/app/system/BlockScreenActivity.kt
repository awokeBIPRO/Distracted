package com.distracted.app.system

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import com.distracted.app.R

/**
 * Fallback full-screen blocker activity used only if SYSTEM_ALERT_WINDOW overlay permission
 * is temporarily unavailable. Intercepts Back press and routes cleanly to the Home screen.
 */
class BlockScreenActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_PACKAGE = "extra_package"
        private const val EXTRA_APP_NAME = "extra_app_name"
        private const val EXTRA_HEADLINE = "extra_headline"
        private const val EXTRA_REASON = "extra_reason"
        private const val EXTRA_UNLOCK_INFO = "extra_unlock_info"
        private const val EXTRA_FOOTER = "extra_footer"

        fun createIntent(
            context: Context,
            packageName: String,
            appName: String,
            headline: String,
            reason: String,
            unlockInfo: String,
            protectionFooter: String
        ): Intent = Intent(context, BlockScreenActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(EXTRA_PACKAGE, packageName)
            putExtra(EXTRA_APP_NAME, appName)
            putExtra(EXTRA_HEADLINE, headline)
            putExtra(EXTRA_REASON, reason)
            putExtra(EXTRA_UNLOCK_INFO, unlockInfo)
            putExtra(EXTRA_FOOTER, protectionFooter)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.overlay_blocker)

        findViewById<TextView>(R.id.overlay_app_name).text =
            intent.getStringExtra(EXTRA_APP_NAME) ?: "Blocked App"
        findViewById<TextView>(R.id.overlay_headline).text =
            intent.getStringExtra(EXTRA_HEADLINE) ?: "Time is up."
        findViewById<TextView>(R.id.overlay_reason).text =
            intent.getStringExtra(EXTRA_REASON) ?: "This app is currently restricted."
        findViewById<TextView>(R.id.overlay_unlock_info).text =
            intent.getStringExtra(EXTRA_UNLOCK_INFO) ?: ""
        findViewById<TextView>(R.id.overlay_protection_footer).text =
            intent.getStringExtra(EXTRA_FOOTER) ?: ""

        findViewById<Button>(R.id.overlay_leave_button).setOnClickListener {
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
