package com.alisson.bateria

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BR = Locale("pt", "BR")

class MainActivity : ComponentActivity() {

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)

        val prefs = Prefs(this)
        if (prefs.monitorEnabled) GuardService.start(this)

        setContent {
            val dark = isSystemInDarkTheme()
            val scheme = when {
                Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(this)
                Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(this)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize()) { MainScreen(prefs) }
            }
        }
    }
}

// ---------------------------------------------------------------- Tela principal

@Composable
fun MainScreen(prefs: Prefs) {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf(BatteryReader.read(ctx)) }
    var tick by remember { mutableIntStateOf(0) }
    var apps by remember { mutableStateOf<List<AppItem>?>(null) }
    var selected by remember { mutableStateOf(prefs.hibernatedApps) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        while (true) {
            delay(3000)
            info = BatteryReader.read(ctx)
            tick++
        }
    }
    // Recarrega a lista quando o acesso de uso for concedido (para ordenar por consumo)
    val usageOk = remember(tick) { AppUsage.hasUsageAccess(ctx) }
    val powerOk = remember(tick) { ShizukuShell.isReady() }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(usageOk, powerOk, reload) {
        apps = null
        apps = withContext(Dispatchers.IO) {
            safe("lista-apps") { AppUsage.userApps(ctx) } ?: emptyList()
        }
    }
    var errors by remember { mutableStateOf(CrashLog.read()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Guardião de Bateria", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
        }
        if (errors.isNotBlank()) item {
            Section("⚠️ Erros registrados") {
                Text("O app registrou erros. Toque em Copiar e cole a mensagem no chat.",
                    style = MaterialTheme.typography.bodySmall)
                Text(errors.takeLast(1500), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val cm = ctx.getSystemService(ClipboardManager::class.java)
                        cm.setPrimaryClip(ClipData.newPlainText("erros", CrashLog.read()))
                        toast(ctx, "Erro copiado")
                    }) { Text("Copiar") }
                    OutlinedButton(onClick = { CrashLog.clear(); errors = "" }) { Text("Limpar") }
                }
            }
        }
        item { StatusCard(info, prefs, tick) }
        item { PermissionsCard(tick) }
        item { ProtectionCard(prefs) }
        item { ScreenOffCard(prefs, tick) }
        item { ActionsCard(prefs) }
        item {
            Section("Apps para hibernar") {
                Text(
                    if (powerOk) "Ordenados por consumo de bateria desde a última carga."
                    else "Ordenados por tempo de uso. Ative o Shizuku para ordenar pelo consumo real.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "Marcados = restritos em segundo plano e encerrados quando a tela " +
                        "desliga. Evite marcar apps de mensagem que você precisa receber na hora " +
                        "(WhatsApp, banco com token, alarmes).",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!usageOk) {
                    Text("Conceda \"Acesso de uso\" para ver quais apps você mais usa.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
                if (apps == null) Text("Carregando apps…")
                else TextButton(onClick = { reload++ }) { Text("Atualizar lista") }
            }
        }
        items(apps.orEmpty(), key = { it.pkg }) { app ->
            val checked = app.pkg in selected
            Row(
                Modifier.fillMaxWidth().clickable {
                    val now = !checked
                    selected = if (now) selected + app.pkg else selected - app.pkg
                    prefs.hibernatedApps = selected
                    scope.launch(Dispatchers.IO) {
                        if (ShizukuShell.isReady()) {
                            ShizukuShell.run(ShellCommand.restrictBackground(app.pkg, now))
                        }
                    }
                }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = checked, onCheckedChange = null)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.label)
                    val detalhes = buildList {
                        app.mah?.let { mah ->
                            val pct = app.sharePct?.let { " (%.1f%%)".format(BR, it) } ?: ""
                            add("%.1f mAh".format(BR, mah) + pct)
                        }
                        if (app.minutes24h > 0) add("${app.minutes24h} min de uso/24h")
                    }.joinToString(" • ").ifEmpty { if (powerOk) "Sem consumo registrado" else app.pkg }
                    Text(
                        detalhes,
                        style = MaterialTheme.typography.bodySmall,
                        color = if ((app.sharePct ?: 0.0) >= 5.0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {
                    open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${app.pkg}")))
                }) { Text("Detalhes") }
            }
        }
        item { TipsCard() }
    }
}

// ---------------------------------------------------------------- Cartões

@Composable
fun StatusCard(info: BatteryInfo, prefs: Prefs, tick: Int) {
    val ctx = LocalContext.current
    var history by remember { mutableStateOf<List<BatteryLog.Row>>(emptyList()) }
    var rate by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(tick / 10) { // atualiza a cada ~30 s
        withContext(Dispatchers.IO) {
            val log = BatteryLog.get(ctx)
            history = log.since(System.currentTimeMillis() - 24 * 3_600_000L)
            rate = log.dischargeRatePerHour()
        }
    }

    Section("Agora") {
        Text("${info.level}%", style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold)
        Text(if (info.charging) "Carregando (${info.source})" else "Na bateria")
        Spacer(Modifier.height(8.dp))
        Info("Temperatura", "%.1f °C".format(BR, info.tempC))
        Info("Tensão", "%.2f V".format(BR, info.voltageMv / 1000f))
        info.currentMa?.let { Info("Corrente", "$it mA") }
        Info("Saúde (sistema)", info.health)
        info.cycles?.let { Info("Ciclos de carga", "$it") }
        rate?.let {
            Info("Consumo médio", "%.1f %%/h".format(BR, it))
            if (!info.charging && it > 0) {
                val h = info.level / it
                Info("Tempo estimado", "%.0fh %02.0fmin".format(BR, Math.floor(h), (h % 1) * 60))
            }
        }
        info.estimatedFullMah?.let { full ->
            Info("Capacidade estimada", "$full mAh")
            val design = prefs.designCapacityMah
            if (design > 0) {
                Info("Saúde estimada", "${(full * 100 / design).coerceAtMost(100)}% do original")
            }
        }
        if (history.size >= 2) {
            Spacer(Modifier.height(8.dp))
            Text("Últimas 24h", style = MaterialTheme.typography.labelMedium)
            LevelChart(history)
        }
    }
}

@Composable
fun LevelChart(rows: List<BatteryLog.Row>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(90.dp).padding(top = 4.dp)) {
        val t0 = rows.first().ts
        val span = (rows.last().ts - t0).coerceAtLeast(1L).toFloat()
        for (pct in listOf(0, 50, 100)) {
            val y = size.height * (1 - pct / 100f)
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        val path = Path()
        rows.forEachIndexed { i, r ->
            val x = (r.ts - t0) / span * size.width
            val y = size.height * (1 - r.level / 100f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, line, style = Stroke(width = 4f))
    }
}

@Composable
fun PermissionsCard(tick: Int) {
    val ctx = LocalContext.current
    val pkg = ctx.packageName
    val notif = remember(tick) {
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val batteryOpt = remember(tick) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg)
    }
    val usage = remember(tick) { AppUsage.hasUsageAccess(ctx) }
    val writeSettings = remember(tick) { Settings.System.canWrite(ctx) }
    val shizukuInstalled = remember(tick) { ShizukuShell.isInstalled(ctx) }
    val shizukuRunning = remember(tick) { ShizukuShell.isRunning() }
    val shizukuPerm = remember(tick) { ShizukuShell.hasPermission() }
    val shizukuReady = remember(tick) { ShizukuShell.isReady() }

    Section("Permissões") {
        PermRow("Notificações", notif) {
            open(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
        }
        PermRow("Rodar sem ser morto pelo sistema", batteryOpt) {
            open(ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$pkg")))
        }
        PermRow("Acesso de uso (ranking de apps)", usage) {
            open(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        PermRow("Alterar config. de tela", writeSettings) {
            open(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$pkg")))
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        val (status, button) = when {
            !shizukuInstalled -> "Não instalado" to "Instalar"
            !shizukuRunning -> "Instalado, mas parado" to "Abrir Shizuku"
            !shizukuPerm -> "Aguardando sua permissão" to "Permitir"
            !shizukuReady -> "Conectando…" to null
            else -> "Ativo ✔ — modo avançado liberado" to null
        }
        Text("Shizuku (modo avançado): $status", fontWeight = FontWeight.Medium)
        Text("Sem ele, o app monitora e avisa. Com ele, também hiberna apps, força o " +
            "modo soneca e liga a economia sozinho.", style = MaterialTheme.typography.bodySmall)
        if (button != null) {
            OutlinedButton(onClick = {
                when {
                    !shizukuInstalled -> open(ctx, Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=${ShizukuShell.SHIZUKU_PACKAGE}")))
                    !shizukuRunning -> ctx.packageManager
                        .getLaunchIntentForPackage(ShizukuShell.SHIZUKU_PACKAGE)?.let { open(ctx, it) }
                    else -> ShizukuShell.requestPermission()
                }
            }) { Text(button) }
        }
    }
}

@Composable
fun ProtectionCard(prefs: Prefs) {
    val ctx = LocalContext.current
    var monitor by remember { mutableStateOf(prefs.monitorEnabled) }
    var limit by remember { mutableIntStateOf(prefs.chargeLimit) }
    var low by remember { mutableIntStateOf(prefs.lowLevel) }
    var temp by remember { mutableIntStateOf(prefs.tempLimit) }
    var autoSaver by remember { mutableStateOf(prefs.autoSaver) }
    var design by remember {
        mutableStateOf(prefs.designCapacityMah.takeIf { it > 0 }?.toString() ?: "")
    }

    Section("Proteção e vida útil") {
        SwitchRow("Monitoramento ativo", "Serviço leve que reage a eventos (sem ficar consultando).",
            monitor) {
            monitor = it; prefs.monitorEnabled = it
            if (it) GuardService.start(ctx) else GuardService.stop(ctx)
        }
        SliderRow("Avisar para tirar do carregador em", limit, 60..100, 5, "%") {
            limit = it; prefs.chargeLimit = it
        }
        SliderRow("Bateria baixa em", low, 5..40, 5, "%") { low = it; prefs.lowLevel = it }
        SliderRow("Alerta de temperatura em", temp, 35..50, 1, " °C") {
            temp = it; prefs.tempLimit = it
        }
        SwitchRow("Economia automática na bateria baixa",
            "Liga sozinha com Shizuku; sem ele, mostra um atalho.", autoSaver) {
            autoSaver = it; prefs.autoSaver = it
        }
        OutlinedTextField(
            value = design,
            onValueChange = { v ->
                design = v.filter(Char::isDigit).take(5)
                prefs.designCapacityMah = design.toIntOrNull() ?: 0
            },
            label = { Text("Capacidade de fábrica (mAh) — opcional") },
            supportingText = { Text("Veja na ficha do modelo. Serve para calcular o desgaste.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun ScreenOffCard(prefs: Prefs, tick: Int) {
    var enabled by remember { mutableStateOf(prefs.hibernateEnabled) }
    var delayMin by remember { mutableIntStateOf(prefs.hibernateDelayMin) }
    var wifi by remember { mutableStateOf(prefs.wifiOff) }
    var bt by remember { mutableStateOf(prefs.btOff) }
    var doze by remember { mutableStateOf(prefs.forceDoze) }
    val ready = remember(tick) { ShizukuShell.isReady() }

    Section("Com a tela desligada") {
        if (!ready) {
            Text("Requer Shizuku ativo.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        SwitchRow("Hibernar automaticamente", null, enabled) {
            enabled = it; prefs.hibernateEnabled = it
        }
        SliderRow("Após a tela desligada por", delayMin, 1..30, 0, " min") {
            delayMin = it; prefs.hibernateDelayMin = it
        }
        SwitchRow("Forçar modo soneca profundo (Doze)",
            "Maior economia. Notificações chegam em janelas periódicas.", doze) {
            doze = it; prefs.forceDoze = it
        }
        SwitchRow("Desligar Wi-Fi", "Religa ao ligar a tela. Não atua no carregador.", wifi) {
            wifi = it; prefs.wifiOff = it
        }
        SwitchRow("Desligar Bluetooth", "Cuidado se usa relógio ou fone.", bt) {
            bt = it; prefs.btOff = it
        }
        val last = prefs.lastHibernateAt
        if (last > 0) {
            Text(
                "Última hibernação: ${SimpleDateFormat("dd/MM HH:mm", BR).format(Date(last))} " +
                    "(${prefs.lastStoppedApps} apps encerrados) • total: ${prefs.hibernateCount}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
fun ActionsCard(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Section("Ações rápidas") {
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            if (!Settings.System.canWrite(ctx)) {
                toast(ctx, "Conceda \"Alterar config. de tela\" primeiro")
                return@Button
            }
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
            toast(ctx, "Tela: desliga em 30 s e brilho automático")
        }) { Text("Otimizar tela (30 s + brilho automático)") }

        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch(Dispatchers.IO) {
                val ok = ShizukuShell.isReady()
                val n = if (ok) Hibernator.stopSelectedApps(ctx) else 0
                withContext(Dispatchers.Main) {
                    toast(ctx, if (ok) "$n apps encerrados" else "Shizuku não está ativo")
                }
            }
        }) { Text("Encerrar agora os apps marcados (${prefs.hibernatedApps.size})") }

        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            open(ctx, Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
        }) { Text("Ver uso de bateria do sistema") }
    }
}

@Composable
fun TipsCard() {
    Section("Para a bateria durar mais anos") {
        listOf(
            "Mantenha entre 20% e 80% no dia a dia; 100% só quando for precisar.",
            "Calor é o pior inimigo: não carregue no sol, no carro ou jogando.",
            "Se o celular tiver \"Carga adaptável\" ou \"Proteger bateria\", ative.",
            "Tema escuro economiza bastante em telas AMOLED.",
            "Evite carregadores sem certificação.",
        ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
    }
}

// ---------------------------------------------------------------- Componentes

@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
fun Info(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SliderRow(label: String, value: Int, range: IntRange, step: Int, unit: String,
              onChange: (Int) -> Unit) {
    val steps = if (step > 0) (range.last - range.first) / step - 1 else 0
    Column {
        Text("$label: $value$unit")
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = steps.coerceAtLeast(0),
        )
    }
}

@Composable
fun PermRow(label: String, granted: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (granted) "✅" else "⚠️")
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f))
        if (!granted) TextButton(onClick = onClick) { Text("Conceder") }
    }
}

// ---------------------------------------------------------------- Utilitários

fun open(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        toast(ctx, "Tela não disponível neste aparelho")
    } catch (e: SecurityException) {
        toast(ctx, "Tela não disponível neste aparelho")
    }
}

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

