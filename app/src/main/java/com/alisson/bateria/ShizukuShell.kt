package com.alisson.bateria

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import rikka.shizuku.Shizuku

/** Ponte com o Shizuku. Tudo aqui falha "fechado": sem permissão, nada é executado. */
object ShizukuShell {
    private const val TAG = "ShizukuShell"
    private const val REQUEST_CODE = 4242
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    @Volatile private var service: IShellService? = null
    @Volatile private var binding = false
    private lateinit var appContext: Context

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(appContext.packageName, ShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            binding = false
            if (binder != null && binder.pingBinder()) {
                service = IShellService.Stub.asInterface(binder)
                Log.i(TAG, "Serviço shell conectado")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            binding = false
        }
    }

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
        Shizuku.addBinderReceivedListenerSticky { tryBind() }
        Shizuku.addBinderDeadListener { service = null; binding = false }
        Shizuku.addRequestPermissionResultListener { _, result ->
            if (result == PackageManager.PERMISSION_GRANTED) tryBind()
        }
    }

    fun isInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun isRunning(): Boolean = try { Shizuku.pingBinder() } catch (e: Throwable) { false }

    fun hasPermission(): Boolean = try {
        isRunning() && !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) {
        false
    }

    fun isReady(): Boolean = hasPermission() && service != null

    fun requestPermission() {
        try {
            if (isRunning() && !Shizuku.isPreV11() && !hasPermission()) {
                Shizuku.requestPermission(REQUEST_CODE)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Falha ao pedir permissão", e)
        }
    }

    fun tryBind() {
        if (service != null || binding || !hasPermission()) return
        try {
            binding = true
            Shizuku.bindUserService(args, connection)
        } catch (e: Throwable) {
            binding = false
            Log.w(TAG, "Falha ao conectar serviço", e)
        }
    }

    /** Espera (em thread de fundo) o serviço ficar pronto. */
    fun awaitReady(timeoutMs: Long = 4000): Boolean {
        tryBind()
        val end = System.currentTimeMillis() + timeoutMs
        while (!isReady() && System.currentTimeMillis() < end) Thread.sleep(150)
        return isReady()
    }

    /** Linhas de consumo por app (mAh desde a última carga), ou null. */
    fun powerUsage(): String? = try {
        service?.powerUsage()?.takeUnless { it.startsWith("ERR") }
    } catch (e: Exception) {
        null
    }

    /** Executa um comando validado. Retorna a saída, ou null se falhou. */
    fun run(cmd: ShellCommand): String? {
        val s = service ?: run { tryBind(); return null }
        return try {
            val out = s.exec(cmd.argv.toTypedArray())
            if (out == null || out.startsWith("ERR")) {
                Log.w(TAG, "Falhou: $cmd -> $out"); null
            } else out
        } catch (e: Exception) {
            Log.w(TAG, "Erro ao executar $cmd", e)
            service = null
            null
        }
    }
}
