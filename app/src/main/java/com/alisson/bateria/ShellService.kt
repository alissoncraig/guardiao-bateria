package com.alisson.bateria

import android.content.Context
import androidx.annotation.Keep
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Roda num processo separado, iniciado pelo Shizuku com permissão de "shell" (ADB).
 * Segunda barreira de segurança: mesmo que algo tente chamar este serviço
 * diretamente, só executa os binários permitidos e argumentos "limpos".
 */
@Keep
class ShellService() : IShellService.Stub() {

    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(argv: Array<String>?): String {
        if (argv == null || argv.isEmpty()) return "ERR vazio"
        if (argv[0] !in ALLOWED_BINARIES) return "ERR binario bloqueado"
        if (argv.any { !SAFE_ARG.matches(it) }) return "ERR argumento bloqueado"
        return try {
            val proc = ProcessBuilder(*argv).redirectErrorStream(true).start()
            val finished = proc.waitFor(15, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return "ERR tempo esgotado"
            }
            val out = proc.inputStream.bufferedReader().use { it.readText() }.take(4000).trim()
            if (proc.exitValue() != 0) "ERR ${proc.exitValue()} $out" else out
        } catch (e: Exception) {
            "ERR ${e.javaClass.simpleName}"
        }
    }

    /**
     * Lê "Estimated power use" do batterystats (desde a última carga) e devolve só as
     * linhas por app ("UID u0a123: 45.6 ..."). O comando é fixo: nada vem de fora.
     */
    override fun powerUsage(): String {
        return try {
            val proc = ProcessBuilder("dumpsys", "batterystats").redirectErrorStream(true).start()
            val sb = StringBuilder()
            var inSection = false
            var found = 0
            proc.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val t = line.trim()
                    if (!inSection) {
                        if (t.startsWith("Estimated power use")) inSection = true
                        continue
                    }
                    if (t.startsWith("UID ", ignoreCase = true)) {
                        sb.append(t.take(200)).append('\n')
                        found++
                        if (sb.length > 100_000) break
                    } else if (found > 0) {
                        break // fim da seção de apps
                    }
                }
            }
            proc.destroy()
            sb.toString()
        } catch (e: Exception) {
            "ERR ${e.javaClass.simpleName}"
        }
    }

    companion object {
        private val ALLOWED_BINARIES = setOf("am", "cmd", "svc", "dumpsys", "settings")
        private val SAFE_ARG = Regex("^[A-Za-z0-9_.\\-]{1,128}$")
    }
}
