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
    val minutes24h: Long,
    val mah: Double? = null,      // consumo desde a última carga (precisa do Shizuku)
    val sharePct: Double? = null, // % do consumo de todos os apps
)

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

    private val UID_LINE = Regex("^(?i:uid) (\\S+): ([\\d.,]+)")
    private val USER_APP_UID = Regex("^u(\\d+)a(\\d+)$")

    /** Converte "u0a123" -> 10123 e "1000" -> 1000. */
    private fun parseUid(s: String): Int? {
        USER_APP_UID.matchEntire(s)?.let {
            return it.groupValues[1].toInt() * 100_000 + 10_000 + it.groupValues[2].toInt()
        }
        return s.toIntOrNull()
    }

    /** uid -> mAh desde a última carga, lido do batterystats via Shizuku. */
    fun powerByUid(): Map<Int, Double> {
        if (!ShizukuShell.isReady()) return emptyMap()
        val text = ShizukuShell.powerUsage() ?: return emptyMap()
        val map = HashMap<Int, Double>()
        for (line in text.lineSequence()) {
            val m = UID_LINE.find(line.trim()) ?: continue
            val uid = parseUid(m.groupValues[1]) ?: continue
            val v = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: continue
            map[uid] = (map[uid] ?: 0.0) + v
        }
        return map
    }

    /** Apps instalados pelo usuário (apps do sistema ficam de fora por segurança). */
    fun userApps(ctx: Context): List<AppItem> {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val infos = pm.queryIntentActivities(launcher, 0)
        val usage = usageMinutes(ctx)
        val power = powerByUid()
        // Total de todos os apps com uid de app (>= 10000), incluindo os de sistema
        val totalApps = power.filterKeys { it % 100_000 >= 10_000 }.values.sum()
        return infos.asSequence()
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .filter { ShellCommand.isSafePackage(it.packageName) }
            .map {
                val mah = power[it.uid]
                AppItem(
                    pkg = it.packageName,
                    label = it.loadLabel(pm).toString(),
                    minutes24h = usage[it.packageName] ?: 0L,
                    mah = mah,
                    sharePct = if (mah != null && totalApps > 0) mah * 100 / totalApps else null,
                )
            }
            .sortedWith(
                compareByDescending<AppItem> { it.mah ?: -1.0 }
                    .thenByDescending { it.minutes24h }
                    .thenBy { it.label.lowercase() }
            )
            .toList()
    }
}
