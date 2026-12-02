package com.alisson.bateria

/**
 * Camada de segurança: os ÚNICOS comandos privilegiados que o app consegue montar.
 *
 * - Não existe forma de executar texto livre: cada comando é construído aqui,
 *   com argumentos validados por expressão regular.
 * - Os argumentos vão separados (argv) para o ProcessBuilder, sem passar por
 *   um shell, então caracteres como ; | & $ ` não têm efeito (sem injeção).
 * - Apps essenciais do sistema e o próprio Shizuku nunca podem ser parados.
 */
class ShellCommand private constructor(val argv: List<String>) {

    override fun toString() = argv.joinToString(" ")

    companion object {
        private val PKG = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
        private val SETTING_KEY = Regex("^[a-z_]{1,64}$")

        private val PROTECTED = setOf(
            "android",
            "com.android.systemui",
            "com.android.phone",
            "com.android.settings",
            "com.android.server.telecom",
            "com.android.providers.telephony",
            "com.google.android.gms",
            "com.google.android.gsf",
            "moe.shizuku.privileged.api",
            BuildConfig.APPLICATION_ID,
        )

        fun isSafePackage(pkg: String) = PKG.matches(pkg) && pkg !in PROTECTED

        private fun pkg(p: String): String {
            require(isSafePackage(p)) { "Pacote bloqueado: $p" }
            return p
        }

        /** Encerra o app por completo (equivale a "Forçar parada"). */
        fun forceStop(p: String) = ShellCommand(listOf("am", "force-stop", pkg(p)))

        /** Proíbe/permite o app de rodar em segundo plano (= bateria "Restrita"). */
        fun restrictBackground(p: String, restrict: Boolean) = ShellCommand(
            listOf("cmd", "appops", "set", pkg(p), "RUN_ANY_IN_BACKGROUND",
                if (restrict) "ignore" else "allow")
        )

        fun wifi(enable: Boolean) =
            ShellCommand(listOf("svc", "wifi", if (enable) "enable" else "disable"))

        fun bluetooth(enable: Boolean) =
            ShellCommand(listOf("svc", "bluetooth", if (enable) "enable" else "disable"))

        /** Força o Doze profundo (modo soneca) imediatamente. */
        fun forceIdle() = ShellCommand(listOf("dumpsys", "deviceidle", "force-idle"))
        fun unforceIdle() = ShellCommand(listOf("dumpsys", "deviceidle", "unforce"))

        fun batterySaver(on: Boolean) =
            ShellCommand(listOf("settings", "put", "global", "low_power", if (on) "1" else "0"))

        fun getGlobal(key: String): ShellCommand {
            require(SETTING_KEY.matches(key))
            return ShellCommand(listOf("settings", "get", "global", key))
        }
    }
}
