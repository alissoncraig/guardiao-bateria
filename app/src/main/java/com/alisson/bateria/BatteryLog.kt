package com.alisson.bateria

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Histórico local (7 dias) de nível e temperatura. Fica só no aparelho. */
class BatteryLog private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx.applicationContext, "historico.db", null, 1) {

    data class Row(val ts: Long, val level: Int, val tempC: Float, val charging: Boolean)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE log (ts INTEGER NOT NULL, level INTEGER NOT NULL, " +
                "temp REAL NOT NULL, charging INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX idx_ts ON log(ts)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun insert(b: BatteryInfo) {
        val now = System.currentTimeMillis()
        writableDatabase.apply {
            insert("log", null, ContentValues().apply {
                put("ts", now)
                put("level", b.level)
                put("temp", b.tempC)
                put("charging", if (b.charging) 1 else 0)
            })
            delete("log", "ts < ?", arrayOf((now - 7 * DAY).toString()))
        }
    }

    /** Linhas desde [sinceMs], da mais antiga para a mais nova. */
    fun since(sinceMs: Long): List<Row> {
        val out = ArrayList<Row>()
        readableDatabase.rawQuery(
            "SELECT ts, level, temp, charging FROM log WHERE ts >= ? ORDER BY ts ASC",
            arrayOf(sinceMs.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += Row(c.getLong(0), c.getInt(1), c.getFloat(2), c.getInt(3) == 1)
            }
        }
        return out
    }

    /** Velocidade de descarga (%/hora) no trecho atual sem carregador. */
    fun dischargeRatePerHour(): Double? {
        val rows = since(System.currentTimeMillis() - DAY).asReversed()
        if (rows.isEmpty() || rows[0].charging) return null
        val newest = rows[0]
        var oldest = newest
        for (r in rows) {
            if (r.charging) break
            oldest = r
        }
        val drop = oldest.level - newest.level
        val hours = (newest.ts - oldest.ts) / 3_600_000.0
        if (drop < 2 || hours < 0.2) return null
        return drop / hours
    }

    companion object {
        private const val DAY = 24 * 60 * 60 * 1000L
        @Volatile private var instance: BatteryLog? = null
        fun get(ctx: Context) = instance ?: synchronized(this) {
            instance ?: BatteryLog(ctx).also { instance = it }
        }
    }
}
