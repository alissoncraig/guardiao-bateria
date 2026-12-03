package com.alisson.bateria

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Serviço em primeiro plano, leve: não faz polling, só reage a eventos do sistema
 * (mudança de bateria, tela ligada/desligada). Consumo próprio praticamente zero.
 */
class GuardService : Service() {

    private var lastLevel = -1
    private var lastCharging: Boolean? = null
    private var chargeLimitNotified = false
    private var lowNotified = false
    private var lastTempAlert = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> safe("tela-off") { onScreenOff() }
                Intent.ACTION_SCREEN_ON -> safe("tela-on") { onScreenOn() }
                Intent.ACTION_BATTERY_CHANGED -> safe("bateria") { onBattery(intent) }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val n = Notifier.status(this, "Monitorando a bateria…")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifier.STATUS_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifier.STATUS_ID, n)
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        safe("registrar") {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun onBattery(intent: Intent) {
        val p = Prefs(this)
        val b = BatteryReader.from(this, intent)

        if (b.charging != lastCharging) {
            chargeLimitNotified = false
            lowNotified = false
            if (b.charging) {
                p.offValid = false // carregou com a tela desligada: medição não vale
                if (lastCharging == false) PowerSaver.onChargerConnected(this)
            }
        }

        if (b.level != lastLevel || b.charging != lastCharging) {
            thread(name = "log") {
                safe("historico") {
                    val log = BatteryLog.get(this)
                    log.insert(b)
                    Notifier.updateStatus(this, statusText(b, log.dischargeRatePerHour()))
                }
            }
        }
        lastLevel = b.level
        lastCharging = b.charging

        // 1) Limite de carga: cargas até ~80% dobram a vida útil do lítio
        if (b.charging && b.level >= p.chargeLimit && !chargeLimitNotified) {
            chargeLimitNotified = true
            Notifier.alert(this, Notifier.ALERT_CHARGE, "Carga em ${b.level}% 🔌",
                "Desconecte o carregador para preservar a vida útil da bateria " +
                    "(limite configurado: ${p.chargeLimit}%).")
        }

        // 2) Bateria baixa: economia automática
        if (!b.charging && b.level <= p.lowLevel && !lowNotified) {
            lowNotified = true
            PowerSaver.onLowBattery(this, b.level)
        }

        // 3) Temperatura: calor é o maior inimigo da bateria
        val now = System.currentTimeMillis()
        if (b.tempC >= p.tempLimit && now - lastTempAlert > 15 * 60_000) {
            lastTempAlert = now
            val dica = if (b.charging) "Desconecte o carregador e tire a capa até esfriar."
            else "Feche jogos/câmera/GPS e evite deixar o celular no sol."
            Notifier.alert(this, Notifier.ALERT_TEMP,
                "Bateria quente: %.1f °C 🌡️".format(Locale("pt", "BR"), b.tempC), dica)
        }
    }

    /** Começa a medir o gasto com a tela desligada. */
    private fun onScreenOff() {
        val b = BatteryReader.read(this)
        val p = Prefs(this)
        p.offAt = System.currentTimeMillis()
        p.offLevel = b.level
        p.offValid = !b.charging
    }

    /** Fecha a medição: quanto gastou por hora com a tela desligada. */
    private fun onScreenOn() {
        val p = Prefs(this)
        if (!p.offValid || p.offLevel < 0) return
        p.offValid = false
        val b = BatteryReader.read(this)
        if (b.charging) return
        val minutes = (System.currentTimeMillis() - p.offAt) / 60_000
        val drop = p.offLevel - b.level
        if (minutes < 30 || drop < 0) return // período curto demais para medir bem
        val rate = drop * 60.0 / minutes
        p.lastIdleRateX10 = (rate * 10).toInt()
        p.lastIdleMinutes = minutes.toInt()
        p.lastIdleAt = System.currentTimeMillis()

        val limit = p.idleAlertX10 / 10.0
        if (minutes >= 60 && drop >= 3 && rate >= limit) {
            val br = Locale("pt", "BR")
            Notifier.alert(this, Notifier.ALERT_IDLE,
                "Gasto alto com a tela desligada 🔎",
                "Gastou %d%% em %.1fh parado (%.1f%%/h). O normal é até ~1%%/h. "
                    .format(br, drop, minutes / 60.0, rate) +
                    "Toque para ver quais apps rodaram em segundo plano.")
        }
    }

    private fun statusText(b: BatteryInfo, rate: Double?): String {
        val br = Locale("pt", "BR")
        // Só os números passam pelo format; textos com "%" ficam fora dele.
        val base = b.level.toString() + "% • " + String.format(br, "%.1f °C", b.tempC)
        return when {
            b.charging -> base + " • carregando (" + b.source + ")"
            rate != null && rate > 0 -> {
                val h = b.level / rate
                base + " • ~" + String.format(br, "%.0fh %02.0fmin", Math.floor(h), (h % 1) * 60) +
                    " restantes"
            }
            else -> base + " • na bateria"
        }
    }

    companion object {
        fun start(ctx: Context) {
            safe("iniciar-servico") {
                ContextCompat.startForegroundService(ctx, Intent(ctx, GuardService::class.java))
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, GuardService::class.java))
        }
    }
}
