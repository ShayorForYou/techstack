package dev.techstack.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

data class InstalledApp(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val isSystem: Boolean,
    /** Base APK first, then split APKs. All are world-readable, no root needed. */
    val apkPaths: List<String>,
    val minSdk: Int,
    val targetSdk: Int,
    val lastUpdateTime: Long,
    val sizeBytes: Long,
) {
    val apkFiles: List<File> get() = apkPaths.map(::File)

    /** Changes when the app is updated, so cached scans go stale. */
    val cacheKey: String get() = "$packageName@$lastUpdateTime"
}

object InstalledApps {
    /** Needs QUERY_ALL_PACKAGES on Android 11+ to see every app. Slow (labels): call off the main thread. */
    fun load(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
        return packages.mapNotNull { info ->
            val app = info.applicationInfo ?: return@mapNotNull null
            val paths = listOfNotNull(app.sourceDir) + app.splitSourceDirs.orEmpty()
            if (paths.isEmpty()) return@mapNotNull null
            InstalledApp(
                packageName = info.packageName,
                label = app.loadLabel(pm).toString(),
                versionName = info.versionName,
                versionCode = PackageInfoCompat.getLongVersionCode(info),
                isSystem = app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
                apkPaths = paths,
                minSdk = app.minSdkVersion,
                targetSdk = app.targetSdkVersion,
                lastUpdateTime = info.lastUpdateTime,
                sizeBytes = paths.sumOf { File(it).length() },
            )
        }.sortedBy { it.label.lowercase() }
    }
}
