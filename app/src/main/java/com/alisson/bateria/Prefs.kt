package com.alisson.bateria

import android.content.Context
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("guardiao", Context.MODE_PRIVATE)

    // --- Monitoramento e vida útil ---
    var monitorEnabled by bool("monitor", true)
    var chargeLimit by int("charge_limit", 80)        // avisa ao atingir (%)
    var lowLevel by int("low_level", 20)              // nível "baixo" (%)
    var tempLimit by int("temp_limit", 40)            // °C
    var autoSaver by bool("auto_saver", true)         // liga economia no nível baixo
    var designCapacityMah by int("design_mah", 0)     // capacidade de fábrica (opcional)

    // --- Hibernação com a tela desligada ---
    var hibernateEnabled by bool("hib_enabled", true)
    var hibernateDelayMin by int("hib_delay", 5)
    var wifiOff by bool("hib_wifi", false)
    var btOff by bool("hib_bt", false)
    var forceDoze by bool("hib_doze", true)

    var hibernatedApps: Set<String>
        get() = HashSet(sp.getStringSet("hib_apps", emptySet()) ?: emptySet())
        set(v) = sp.edit().putStringSet("hib_apps", HashSet(v)).apply()

    // --- Estado interno (o que o app mudou e precisa desfazer) ---
    var hibernated by bool("st_hibernated", false)
    var weDisabledWifi by bool("st_wifi", false)
    var weDisabledBt by bool("st_bt", false)
    var weForcedIdle by bool("st_idle", false)
    var weEnabledSaver by bool("st_saver", false)
    var lastHibernateAt by long("st_last_hib", 0L)
    var hibernateCount by int("st_hib_count", 0)
    var lastStoppedApps by int("st_last_stopped", 0)

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) =
            sp.edit().putBoolean(key, value).apply()
    }

    private fun int(key: String, def: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getInt(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) =
            sp.edit().putInt(key, value).apply()
    }

    private fun long(key: String, def: Long) = object : ReadWriteProperty<Any?, Long> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = sp.getLong(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Long) =
            sp.edit().putLong(key, value).apply()
    }
}
