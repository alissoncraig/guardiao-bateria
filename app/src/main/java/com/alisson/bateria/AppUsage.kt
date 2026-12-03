package com.alisson.bateria

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process

data class AppItem(
    val pkg: String,
    val label: String,
    val foregroundMin: Long,   // na tela, últimas 24h
    val backgroundMin: Long,   // serviço rodando por trás (Android 10+), últimas 24h
) {
    val score get() = foregroundMin + backgroundMin * 2 // segundo plano pesa mais
}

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

    /** pacote -> (minutos na tela, minutos em segundo plano) nas últimas 24h. */
    private fun usage(ctx: Context): Map<String, Pair<Long, Long>> {
        if (!hasUsageAccess(ctx)) return emptyMap()
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 24 * 3_600_000L, now)
            ?: return emptyMap()
        val fg = HashMap<String, Long>()
        val bg = HashMap<String, Long>()
        for (s in stats) {
            fg[s.packageName] = (fg[s.packageName] ?: 0L) + s.totalTimeInForeground
            if (Build.VERSION.SDK_INT >= 29) {
                bg[s.packageName] = (bg[s.packageName] ?: 0L) + s.totalTimeForegroundServiceUsed
            }
        }
        return (fg.keys + bg.keys).associateWith {
            ((fg[it] ?: 0L) / 60_000) to ((bg[it] ?: 0L) / 60_000)
        }
    }

    /** Apps instalados pelo usuário, do que mais gasta para o que menos gasta. */
    fun userApps(ctx: Context): List<AppItem> {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val infos = pm.queryIntentActivities(launcher, 0)
        val usage = usage(ctx)
        return infos.asSequence()
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .filter { it.packageName != ctx.packageName }
            .map {
                val (fgMin, bgMin) = usage[it.packageName] ?: (0L to 0L)
                AppItem(it.packageName, it.loadLabel(pm).toString(), fgMin, bgMin)
            }
            .sortedWith(compareByDescending<AppItem> { it.score }.thenBy { it.label.lowercase() })
            .toList()
    }
}
