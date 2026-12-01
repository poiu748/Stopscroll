package com.stopscroll.app.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import androidx.compose.runtime.Immutable
import java.util.Calendar

@Immutable
data class AppLimitInfo(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val limitMinutes: Int = 1,
    val isLimited: Boolean = false,
    val usageMillis: Long = 0L
)

fun fetchInstalledApps(context: Context): List<AppLimitInfo> {
    val pm = context.packageManager
    val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
    }
    val resolveInfos = pm.queryIntentActivities(mainIntent, 0)

    return resolveInfos.mapNotNull { resolveInfo ->
        val packageName = resolveInfo.activityInfo.packageName
        if (packageName == context.packageName) return@mapNotNull null
        val appName = resolveInfo.loadLabel(pm).toString()
        val icon = resolveInfo.loadIcon(pm)
        AppLimitInfo(
            packageName = packageName,
            appName = appName,
            icon = icon
        )
    }.distinctBy { it.packageName }
        .sortedBy { it.appName }
}

fun hasUsageStatsAccess(context: Context): Boolean {
    val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOpsManager.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
    } else {
        @Suppress("DEPRECATION")
        appOpsManager.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

fun fetchTodayUsageMillis(context: Context): Map<String, Long> {
    if (!hasUsageStatsAccess(context)) return emptyMap()

    val startOfDay = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    return fetchUsageMillis(context, startOfDay, System.currentTimeMillis())
}

fun fetchUsageMillis(context: Context, startTime: Long, endTime: Long): Map<String, Long> {
    if (!hasUsageStatsAccess(context)) return emptyMap()
    val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    return usageStatsManager.queryUsageStats(
        UsageStatsManager.INTERVAL_DAILY,
        startTime,
        endTime
    ).orEmpty()
        .groupingBy { it.packageName }
        .fold(0L) { totalMillis, usageStats -> totalMillis + usageStats.totalTimeInForeground }
}
