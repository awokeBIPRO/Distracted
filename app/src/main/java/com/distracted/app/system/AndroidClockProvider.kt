package com.distracted.app.system

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.distracted.app.domain.ClockProvider

class AndroidClockProvider(private val context: Context) : ClockProvider {
    override fun wallTimeMillis(): Long = System.currentTimeMillis()

    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()

    override fun bootCount(): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    }.getOrDefault(0)
}
