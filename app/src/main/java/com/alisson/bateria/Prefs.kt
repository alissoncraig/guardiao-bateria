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
    var idleAlertX10 by int("idle_alert_x10", 20)     // alerta de dreno c/ tela desligada (%/h ×10)

    // --- Medição com a tela desligada ---
    var offAt by long("off_at", 0L)
    var offLevel by int("off_level", -1)
    var offValid by bool("off_valid", false)
    var lastIdleRateX10 by int("idle_rate_x10", -1)   // último dreno medido (%/h ×10)
    var lastIdleMinutes by int("idle_minutes", 0)
    var lastIdleAt by long("idle_at", 0L)

    // --- Estado interno ---
    var weEnabledSaver by bool("st_saver", false)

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
