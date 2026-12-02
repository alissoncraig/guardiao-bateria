package com.alisson.bateria

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs

data class BatteryInfo(
    val level: Int,
    val tempC: Float,
    val voltageMv: Int,
    val charging: Boolean,
    val source: String,
    val health: String,
    val currentMa: Int?,          // positivo = entrando, negativo = saindo
    val chargeNowMah: Int?,
    val cycles: Int?,
) {
    /** Capacidade total estimada hoje, a partir da carga atual. */
    val estimatedFullMah: Int?
        get() = if (chargeNowMah != null && level >= 15) chargeNowMah * 100 / level else null
}

object BatteryReader {

    fun read(ctx: Context): BatteryInfo {
        // Leitura "sticky" (receiver nulo): só lê o último estado, não fica ouvindo.
        val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return from(ctx, intent)
    }

    fun from(ctx: Context, i: Intent?): BatteryInfo {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val rawLevel = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val level = if (rawLevel >= 0 && scale > 0) rawLevel * 100 / scale else 0
        val plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Tomada"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Sem fio"
            0 -> "Bateria"
            else -> "Carregador"
        }

        val health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Boa"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Superaquecida"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Esgotada"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobretensão"
            BatteryManager.BATTERY_HEALTH_COLD -> "Fria"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Falha"
            else -> "Desconhecida"
        }

        // Alguns aparelhos informam em µA, outros em mA: normaliza para mA.
        val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentMa = rawCurrent
            ?.takeIf { it != Int.MIN_VALUE && it != 0 }
            ?.let { if (abs(it) > 20_000) it / 1000 else it }

        val counter = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val chargeNowMah = counter?.takeIf { it > 0 && it != Int.MIN_VALUE }
            ?.let { if (it > 100_000) it / 1000 else it }

        // Contagem de ciclos: Android 14+ (nem todo fabricante preenche)
        val cycles = i?.getIntExtra("android.os.extra.CYCLE_COUNT", -1)?.takeIf { it >= 0 }

        return BatteryInfo(
            level = level,
            tempC = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
            voltageMv = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0,
            charging = plugged != 0,
            source = source,
            health = health,
            currentMa = currentMa,
            chargeNowMah = chargeNowMah,
            cycles = cycles,
        )
    }
}
