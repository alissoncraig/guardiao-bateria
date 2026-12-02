package com.alisson.bateria

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Guarda os erros no próprio aparelho (arquivo privado) para mostrar na tela. */
object CrashLog {
    private lateinit var file: File

    fun install(ctx: Context) {
        file = File(ctx.filesDir, "erros.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record(error, "FECHOU (thread ${thread.name})")
            previous?.uncaughtException(thread, error)
        }
    }

    @Synchronized
    fun record(error: Throwable, where: String) {
        if (!::file.isInitialized) return
        runCatching {
            val sw = StringWriter()
            error.printStackTrace(PrintWriter(sw))
            val stamp = SimpleDateFormat("dd/MM HH:mm:ss", Locale("pt", "BR")).format(Date())
            val header = "[$stamp] $where — ${Build.MANUFACTURER} ${Build.MODEL}, " +
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
                "v${BuildConfig.VERSION_NAME}\n"
            val text = header + sw.toString().take(6000) + "\n\n"
            // Mantém só os últimos ~30 KB
            val old = if (file.exists()) file.readText().takeLast(24_000) else ""
            file.writeText(old + text)
        }
    }

    fun read(): String = if (::file.isInitialized && file.exists()) file.readText() else ""

    fun clear() {
        if (::file.isInitialized) file.delete()
    }
}

/** Executa um bloco sem deixar um erro derrubar o app; o erro fica registrado. */
inline fun <T> safe(where: String, block: () -> T): T? = try {
    block()
} catch (t: Throwable) {
    CrashLog.record(t, where)
    null
}
