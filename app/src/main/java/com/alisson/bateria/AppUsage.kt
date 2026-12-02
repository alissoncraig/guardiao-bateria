package com.alisson.bateria

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process

data class AppItem(val pkg: String, val label: String, val minutes24h: Long)

object AppUsage {

    fun hasUsageAccess(ctx: Context): Boolean {
        val aom = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            aom.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            aom.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Minutos de uso em primeiro plano nas últimas 24h, por pacote. */
    private fun usageMinutes(ctx: Context): Map<String, Long> {
        if (!hasUsageAccess(ctx)) return emptyMap()
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 24 * 3_600_000L, now)
            ?: return emptyMap()
        val map = HashMap<String, Long>()
        for (s in stats) map[s.packageName] = (map[s.packageName] ?: 0L) + s.totalTimeInForeground
        return map.mapValues { it.value / 60_000 }
    }

    /** Apps instalados pelo usuário (apps do sistema ficam de fora por segurança). */
    fun userApps(ctx: Context): List<AppItem> {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val infos = pm.queryIntentActivities(launcher, 0)
        val usage = usageMinutes(ctx)
        return infos.asSequence()
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .filter { ShellCommand.isSafePackage(it.packageName) }
            .map { AppItem(it.packageName, it.loadLabel(pm).toString(), usage[it.packageName] ?: 0L) }
            .sortedWith(compareByDescending<AppItem> { it.minutes24h }.thenBy { it.label.lowercase() })
            .toList()
    }
}
