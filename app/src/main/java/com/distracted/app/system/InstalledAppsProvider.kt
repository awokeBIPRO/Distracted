package com.distracted.app.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import com.distracted.app.data.model.InstalledApp
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves installed launchable user applications, labels, and icons while safely excluding
 * Distracted itself and the system home launcher.
 */
class InstalledAppsProvider(private val context: Context) {

    private val labelCache = ConcurrentHashMap<String, String>()
    private val iconCache = ConcurrentHashMap<String, Drawable>()

    fun getDefaultLauncherPackage(): String? {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName
    }

    fun getLaunchableApps(): List<InstalledApp> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val defaultLauncher = getDefaultLauncherPackage()

        val resolveInfos = pm.queryIntentActivities(launcherIntent, 0)
        return resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName || pkg == defaultLauncher) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                labelCache[pkg] = label
                InstalledApp(packageName = pkg, label = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun getAppLabel(packageName: String): String {
        labelCache[packageName]?.let { return it }
        val resolved = runCatching {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)
        labelCache[packageName] = resolved
        return resolved
    }

    fun getAppIcon(packageName: String): Drawable? {
        iconCache[packageName]?.let { return it }
        val resolved = runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrNull()
        if (resolved != null) {
            iconCache[packageName] = resolved
        }
        return resolved
    }
}
