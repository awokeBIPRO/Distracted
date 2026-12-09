package com.distracted.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Self-healing receiver triggered by [BlockerMonitorService] on task removal or OS termination
 * so enforcement comes back automatically.
 */
class ServiceRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        BlockerMonitorService.ensureRunning(context)
        WatchdogWorker.schedule(context)
    }
}
