package com.alisson.bateria

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.annotation.WorkerThread
import kotlin.concurrent.thread

/**
 * Hibernação: quando a tela fica desligada por X minutos, encerra os apps
 * escolhidos, força o modo soneca profundo e (opcional) desliga Wi-Fi/Bluetooth.
 * Ao ligar a tela, desfaz SOMENTE o que o próprio app mudou.
 */
object Hibernator {
    private const val TAG = "Hibernator"

    private fun alarmIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, HibernateAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun onScreenOff(ctx: Context) {
        val p = Prefs(ctx)
        if (!p.hibernateEnabled) return
        val am = ctx.getSystemService(AlarmManager::class.java)
        // Alarme inexato que funciona até no Doze (não precisa de permissão de alarme exato)
        am.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + p.hibernateDelayMin * 60_000L,
            alarmIntent(ctx)
        )
    }

    fun onScreenOn(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(alarmIntent(ctx))
        if (Prefs(ctx).hibernated) thread(name = "restaurar") { safe("restaurar") { restore(ctx) } }
    }

    @WorkerThread
    fun hibernateNow(ctx: Context) {
        if (ctx.getSystemService(PowerManager::class.java).isInteractive) return // tela ligada
        val p = Prefs(ctx)
        if (!ShizukuShell.awaitReady()) {
            Log.i(TAG, "Shizuku indisponível: hibernação avançada ignorada")
            return
        }
        // No carregador não desligamos rede (backups e atualizações noturnas)
        val charging = BatteryReader.read(ctx).charging

        val stopped = stopSelectedApps(ctx)

        if (p.wifiOff && !charging) {
            val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
            if (wm?.isWifiEnabled == true && ShizukuShell.run(ShellCommand.wifi(false)) != null) {
                p.weDisabledWifi = true
            }
        }
        if (p.btOff && !charging) {
            val btOn = ShizukuShell.run(ShellCommand.getGlobal("bluetooth_on"))?.trim() == "1"
            if (btOn && ShizukuShell.run(ShellCommand.bluetooth(false)) != null) p.weDisabledBt = true
        }
        if (p.forceDoze && !charging) {
            if (ShizukuShell.run(ShellCommand.forceIdle()) != null) p.weForcedIdle = true
        }

        p.hibernated = true
        p.lastHibernateAt = System.currentTimeMillis()
        p.hibernateCount = p.hibernateCount + 1
        p.lastStoppedApps = stopped
        Log.i(TAG, "Hibernado: $stopped apps encerrados")
    }

    /** Encerra e restringe em segundo plano os apps da lista. Retorna quantos. */
    @WorkerThread
    fun stopSelectedApps(ctx: Context): Int {
        if (!ShizukuShell.awaitReady()) return 0
        var n = 0
        for (pkg in Prefs(ctx).hibernatedApps) {
            if (!ShellCommand.isSafePackage(pkg)) continue
            ShizukuShell.run(ShellCommand.restrictBackground(pkg, true))
            if (ShizukuShell.run(ShellCommand.forceStop(pkg)) != null) n++
        }
        return n
    }

    @WorkerThread
    fun restore(ctx: Context) {
        val p = Prefs(ctx)
        if (!ShizukuShell.awaitReady()) return
        if (p.weForcedIdle) { ShizukuShell.run(ShellCommand.unforceIdle()); p.weForcedIdle = false }
        if (p.weDisabledWifi) { ShizukuShell.run(ShellCommand.wifi(true)); p.weDisabledWifi = false }
        if (p.weDisabledBt) { ShizukuShell.run(ShellCommand.bluetooth(true)); p.weDisabledBt = false }
        p.hibernated = false
    }

    /** Bateria baixa: liga a Economia de energia (automático com Shizuku, ou avisa). */
    fun onLowBattery(ctx: Context, level: Int) {
        val p = Prefs(ctx)
        if (!p.autoSaver) {
            Notifier.alert(ctx, Notifier.ALERT_LOW, "Bateria em $level%",
                "Considere ativar a Economia de energia.",
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            return
        }
        thread(name = "economia") { safe("economia") {
            if (ShizukuShell.awaitReady() && ShizukuShell.run(ShellCommand.batterySaver(true)) != null) {
                p.weEnabledSaver = true
                Notifier.alert(ctx, Notifier.ALERT_LOW, "Bateria em $level%",
                    "Economia de energia ativada automaticamente.")
            } else {
                Notifier.alert(ctx, Notifier.ALERT_LOW, "Bateria em $level%",
                    "Toque para ativar a Economia de energia.",
                    Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            }
        } }
    }

    fun onChargerConnected(ctx: Context) {
        val p = Prefs(ctx)
        if (p.weEnabledSaver) thread(name = "economia-off") {
            safe("economia-off") {
                if (ShizukuShell.awaitReady()) ShizukuShell.run(ShellCommand.batterySaver(false))
                p.weEnabledSaver = false
            }
        }
    }
}

/** Disparado pelo alarme interno (não exportado) após X min de tela desligada. */
class HibernateAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        thread(name = "hibernar") {
            try {
                safe("hibernar") { Hibernator.hibernateNow(context.applicationContext) }
            } finally {
                pending.finish()
            }
        }
    }
}
