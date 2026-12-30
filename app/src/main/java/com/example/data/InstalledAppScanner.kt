package com.example.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val launchComponent: ComponentName,
    val isSystemApp: Boolean,
    val hasBuiltInRule: Boolean,
)

@Immutable
data class DeviceEnvironmentSnapshot(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
    val isQuestDevice: Boolean,
    val currentDensityDpi: Int,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val isShizukuInstalled: Boolean,
    val isMicroGInstalled: Boolean,
    val hasGmsInstalled: Boolean,
)

class InstalledAppScanner(private val context: Context) {

    /**
     * Fast launcher app scan on Dispatchers.IO:
     * Avoids eager per-app Drawable decoding and unused getPackageInfo() Binder IPCs;
     * icons are lazily decoded and cached off the main thread by AppIconCache.
     */
    suspend fun scanLaunchableApps(): List<InstalledAppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        }

        val seenPackages = HashSet<String>(resolved.size)
        val entries = ArrayList<InstalledAppEntry>(resolved.size)

        for (info in resolved) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg == selfPackage || !seenPackages.add(pkg)) continue

            val appInfo = activityInfo.applicationInfo
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)

            entries.add(
                InstalledAppEntry(
                    packageName = pkg,
                    label = label,
                    launchComponent = ComponentName(pkg, activityInfo.name),
                    isSystemApp = isSystem,
                    hasBuiltInRule = BuiltInCompatRules.matchTemplate(pkg) != null,
                ),
            )
        }

        entries.sortWith(
            compareByDescending<InstalledAppEntry> { it.hasBuiltInRule }
                .thenBy { it.isSystemApp }
                .thenBy { it.label.lowercase() },
        )
        entries
    }

    suspend fun inspectDeviceEnvironment(): DeviceEnvironmentSnapshot = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val metrics = context.resources.displayMetrics
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val isQuest = manufacturer.contains("Oculus", ignoreCase = true) ||
            manufacturer.contains("Meta", ignoreCase = true) ||
            model.contains("Quest", ignoreCase = true)

        DeviceEnvironmentSnapshot(
            manufacturer = manufacturer.ifBlank { "Android" },
            model = model.ifBlank { "Device" },
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            apiLevel = Build.VERSION.SDK_INT,
            isQuestDevice = isQuest,
            currentDensityDpi = metrics.densityDpi,
            screenWidthPx = metrics.widthPixels,
            screenHeightPx = metrics.heightPixels,
            isShizukuInstalled = isPackageInstalled(pm, SHIZUKU_PACKAGE),
            isMicroGInstalled = isPackageInstalled(pm, MICROG_REVANCED_PACKAGE) ||
                isPackageInstalled(pm, MICROG_LEGACY_PACKAGE),
            hasGmsInstalled = isPackageInstalled(pm, GMS_PACKAGE),
        )
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val MICROG_REVANCED_PACKAGE = "app.revanced.android.gms"
        const val MICROG_LEGACY_PACKAGE = "com.mgoogle.android.gms"
        const val GMS_PACKAGE = "com.google.android.gms"
    }
}
