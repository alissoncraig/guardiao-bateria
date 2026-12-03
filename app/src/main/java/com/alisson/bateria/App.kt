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
        p.offValid = false // medição de tela desligada não vale através de um reboot
        if (p.monitorEnabled) safe("boot-start") { GuardService.start(context) }
    }
}
