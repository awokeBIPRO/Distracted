package com.distracted.app.system

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.distracted.app.DistractedApplication
import com.distracted.app.R
import com.distracted.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Ultra-low-battery foreground enforcement service.
 *
 * - Runs ZERO background polling when [BlockerAccessibilityService] is active (enforcement is
 *   purely event-driven with exact single-shot deadline timers inside [EnforcementCoordinator]).
 * - Listens to screen ON/OFF/UNLOCK broadcasts so active timers pause immediately on screen off.
 * - Self-heals via [ServiceRestartReceiver] (`AlarmManager`) and [WatchdogWorker] (`WorkManager`)
 *   if the task is swiped away or killed by Android's OOM killer.
 */
class BlockerMonitorService : Service() {

    companion object {
        private const val CHANNEL_ID = "distracted_enforcement"
        private const val NOTIFICATION_ID = 1001
        private const val FALLBACK_POLL_INTERVAL_MILLIS = 5_000L
        private const val RESTART_DELAY_MILLIS = 1_500L

        @Volatile
        var isRunning: Boolean = false
            private set

        fun ensureRunning(context: Context) {
            val intent = Intent(context, BlockerMonitorService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var fallbackPollJob: Job? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    container.enforcementCoordinator.onScreenOn()
                    startFallbackPollIfNeeded()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    stopFallbackPoll()
                    container.enforcementCoordinator.onScreenOff()
                }
            }
        }
    }

    private val container
        get() = (application as DistractedApplication).container

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        WatchdogWorker.schedule(this)
        observeStatusForNotification()

        if (container.usageTracker.isScreenInteractive()) {
            container.enforcementCoordinator.onScreenOn()
            startFallbackPollIfNeeded()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        if (container.usageTracker.isScreenInteractive()) {
            startFallbackPollIfNeeded()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        scheduleSelfRestart()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isRunning = false
        stopFallbackPoll()
        runCatching { unregisterReceiver(screenReceiver) }
        serviceScope.cancel()
        scheduleSelfRestart()
        super.onDestroy()
    }

    /**
     * Only polls lightly (every 5s) if AccessibilityService is NOT running.
     * When AccessibilityService is enabled, exits immediately for zero-polling battery efficiency.
     */
    private fun startFallbackPollIfNeeded() {
        if (BlockerAccessibilityService.isRunning()) {
            stopFallbackPoll()
            return
        }
        if (fallbackPollJob?.isActive == true) return
        fallbackPollJob = serviceScope.launch {
            while (isActive) {
                if (BlockerAccessibilityService.isRunning()) {
                    // Accessibility came online — switch cleanly to zero-polling event-driven mode.
                    break
                }
                runCatching {
                    container.enforcementCoordinator.onFallbackPollWhenAccessibilityDisabled()
                }
                delay(FALLBACK_POLL_INTERVAL_MILLIS)
            }
        }
    }

    private fun stopFallbackPoll() {
        fallbackPollJob?.cancel()
        fallbackPollJob = null
    }

    private fun scheduleSelfRestart() {
        runCatching {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val restartIntent = Intent(applicationContext, ServiceRestartReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                applicationContext,
                2001,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + RESTART_DELAY_MILLIS,
                pendingIntent
            )
        }
    }

    private fun observeStatusForNotification() {
        serviceScope.launch {
            combine(
                container.ruleRepository.rulesFlow,
                container.protectionPreferences.configFlow
            ) { rules, config -> rules to config }.collect { (rules, config) ->
                val enabledCount = rules.count { it.enabled }
                val text = if (enabledCount == 0) {
                    "No active rules yet • Tap to add limits"
                } else {
                    val plural = if (enabledCount == 1) "rule" else "rules"
                    "Enforcing $enabledCount active $plural • ${config.summaryLabel()}"
                }
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, buildNotification(text))
            }
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(
        contentText: String = "Enforcing your app limits and schedules"
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Distracted Shield Active")
            .setContentText(contentText)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
