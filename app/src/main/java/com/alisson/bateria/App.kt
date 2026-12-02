package com.alisson.bateria

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        safe("canais") { Notifier.createChannels(this) }
        safe("shizuku-init") { ShizukuShell.init(this) }
    }
}

/** Reinicia o monitoramento após ligar o celular ou atualizar o app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Valida a ação: ignora qualquer intent forjada por outro app
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        val p = Prefs(context)
        // Após reiniciar, o Doze forçado já foi desfeito pelo sistema, mas Wi-Fi/Bluetooth
        // continuam como estavam: mantém essas marcas para religar na próxima tela ligada.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            p.weForcedIdle = false
            p.hibernated = p.weDisabledWifi || p.weDisabledBt
        }
        if (p.monitorEnabled) safe("boot-start") { GuardService.start(context) }
    }
}
