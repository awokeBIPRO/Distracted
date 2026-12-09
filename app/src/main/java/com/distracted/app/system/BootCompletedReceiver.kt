package com.distracted.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Automatically restarts [BlockerMonitorService] and the [WatchdogWorker] after device reboot,
 * user unlock, or app update so Strict Mode, daily limits, and schedules remain active seamlessly.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_USER_UNLOCKED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            BlockerMonitorService.ensureRunning(context)
            WatchdogWorker.schedule(context)
        }
    }
}
