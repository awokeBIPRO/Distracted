package com.distracted.app.system

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Optional Device Admin receiver that adds an extra uninstall hurdle against impulsive removal.
 * Requests zero destructive policies (no wipe, no lock, no password reset).
 */
class DistractedDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Disabling Uninstall Shield lets Distracted be removed. Are you sure you want to bypass your rules?"
    }
}
