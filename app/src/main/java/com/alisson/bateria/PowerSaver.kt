package com.alisson.bateria

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Economia de energia automática. Só funciona se o usuário concedeu,
 * UMA vez via ADB, a permissão WRITE_SECURE_SETTINGS. Sem ela, mostra um atalho.
 */
object PowerSaver {
    const val ADB_COMMAND =
        "adb shell pm grant com.alisson.bateria android.permission.WRITE_SECURE_SETTINGS"

    fun canControl(ctx: Context) = ContextCompat.checkSelfPermission(
        ctx, "android.permission.WRITE_SECURE_SETTINGS"
    ) == PackageManager.PERMISSION_GRANTED

    fun isOn(ctx: Context) = ctx.getSystemService(PowerManager::class.java).isPowerSaveMode

    fun set(ctx: Context, on: Boolean): Boolean = canControl(ctx) && (safe("economia-set") {
        Settings.Global.putInt(ctx.contentResolver, "low_power", if (on) 1 else 0)
    } ?: false)

    fun onLowBattery(ctx: Context, level: Int) {
        val p = Prefs(ctx)
        if (isOn(ctx)) return
        if (p.autoSaver && set(ctx, true)) {
            p.weEnabledSaver = true
            Notifier.alert(ctx, Notifier.ALERT_LOW, "Bateria em $level%",
                "Economia de energia ativada automaticamente.")
        } else {
            Notifier.alert(ctx, Notifier.ALERT_LOW, "Bateria em $level%",
                "Toque para ativar a Economia de energia.",
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
    }

    fun onChargerConnected(ctx: Context) {
        val p = Prefs(ctx)
        if (p.weEnabledSaver) {
            set(ctx, false)
            p.weEnabledSaver = false
        }
    }
}
