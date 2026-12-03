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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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

    LaunchedEffect(Unit) {
        while (true) {
            delay(3000)
            info = BatteryReader.read(ctx)
            tick++
        }
    }
    // Recarrega a lista quando o acesso de uso for concedido
    val usageOk = remember(tick) { AppUsage.hasUsageAccess(ctx) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(usageOk, reload) {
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
        item { IdleCard(prefs, tick) }
        item { PermissionsCard(tick) }
        item { ProtectionCard(prefs) }
        item { ActionsCard(tick) }
        item {
            Section("Apps que mais gastam") {
                Text(
                    "Ordenados pelo uso nas últimas 24h. Tempo em segundo plano pesa mais, " +
                        "porque é o que drena a bateria sem você perceber.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Para restringir: toque em Restringir → Bateria (ou Economia de bateria) → " +
                        "Restrito / Restringir atividade em segundo plano. É só uma vez por app e " +
                        "vale mesmo depois de reiniciar. Não restrinja WhatsApp, banco com token " +
                        "nem despertador.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!usageOk) {
                    Text("Conceda \"Acesso de uso\" (em Permissões) para montar o ranking.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
                if (apps == null) Text("Carregando apps…")
                else TextButton(onClick = { reload++ }) { Text("Atualizar lista") }
            }
        }
        items(apps.orEmpty(), key = { it.pkg }) { app ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(app.label)
                    val detalhes = buildList {
                        if (app.foregroundMin > 0) add("${fmtMin(app.foregroundMin)} na tela")
                        if (app.backgroundMin > 0) add("${fmtMin(app.backgroundMin)} em 2º plano")
                    }.joinToString(" • ").ifEmpty { "Sem uso nas últimas 24h" }
                    Text(
                        detalhes,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (app.backgroundMin >= 60) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {
                    open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${app.pkg}")))
                }) { Text("Restringir") }
            }
        }
        item { TipsCard() }
    }
}

fun fmtMin(m: Long): String = if (m >= 60) "${m / 60}h${"%02d".format(m % 60)}" else "$m min"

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
fun IdleCard(prefs: Prefs, tick: Int) {
    val rateX10 = remember(tick) { prefs.lastIdleRateX10 }
    val minutes = remember(tick) { prefs.lastIdleMinutes }
    val at = remember(tick) { prefs.lastIdleAt }
    Section("Gasto com a tela desligada") {
        if (rateX10 < 0) {
            Text("Ainda sem medição. Ela é feita sozinha quando o celular fica 30 min ou mais " +
                "bloqueado e fora do carregador.", style = MaterialTheme.typography.bodySmall)
        } else {
            val rate = rateX10 / 10.0
            val (status, cor) = when {
                rate <= 1.0 -> "Ótimo" to MaterialTheme.colorScheme.primary
                rate <= 2.0 -> "Normal" to MaterialTheme.colorScheme.onSurface
                else -> "Alto: algo está rodando em segundo plano" to MaterialTheme.colorScheme.error
            }
            Text("%.1f%% por hora".format(BR, rate), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = cor)
            Text(status, color = cor)
            Text(
                "Última medição: ${fmtMin(minutes.toLong())} parado, em " +
                    SimpleDateFormat("dd/MM HH:mm", BR).format(Date(at)),
                style = MaterialTheme.typography.bodySmall,
            )
            if (rate > 2.0) {
                Text("Veja abaixo os apps com mais tempo em 2º plano e restrinja os que não " +
                    "precisam avisar na hora.", style = MaterialTheme.typography.bodySmall)
            }
        }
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
    val saverOk = remember(tick) { PowerSaver.canControl(ctx) }
    var showAdb by remember { mutableStateOf(false) }

    Section("Permissões") {
        PermRow("Notificações", notif) {
            open(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
        }
        PermRow("Rodar sem ser fechado pelo sistema", batteryOpt) {
            open(ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$pkg")))
        }
        PermRow("Acesso de uso (ranking de apps)", usage) {
            open(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        PermRow("Alterar config. de tela", writeSettings) {
            open(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$pkg")))
        }
        Text("No Xiaomi, ative também: Configurações → Apps → Guardião de Bateria → " +
            "Inicialização automática, e Economia de bateria → Sem restrições.",
            style = MaterialTheme.typography.bodySmall)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (saverOk) "✅" else "➖")
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Economia automática (opcional)")
                Text(if (saverOk) "Liberada" else "Precisa de um comando ADB, feito uma única vez",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!saverOk) TextButton(onClick = { showAdb = true }) { Text("Como") }
        }
    }

    if (showAdb) {
        AlertDialog(
            onDismissRequest = { showAdb = false },
            title = { Text("Liberar economia automática") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Feito uma única vez, num computador com ADB. Depois pode desligar a " +
                        "depuração para sempre (o gov.br volta a funcionar).")
                    Text("1. Opções do desenvolvedor → ative Depuração USB e " +
                        "Depuração USB (Configurações de segurança).")
                    Text("2. Ligue o celular no PC pelo cabo e aceite a autorização.")
                    Text("3. No PC, rode:")
                    Text(PowerSaver.ADB_COMMAND, fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.bodySmall)
                    Text("4. Desative as Opções do desenvolvedor.")
                    Text("A permissão continua valendo após reiniciar e após atualizar o app.",
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cm = ctx.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText("adb", PowerSaver.ADB_COMMAND))
                    toast(ctx, "Comando copiado")
                }) { Text("Copiar comando") }
            },
            dismissButton = { TextButton(onClick = { showAdb = false }) { Text("Fechar") } },
        )
    }
}

@Composable
fun ProtectionCard(prefs: Prefs) {
    val ctx = LocalContext.current
    var monitor by remember { mutableStateOf(prefs.monitorEnabled) }
    var limit by remember { mutableIntStateOf(prefs.chargeLimit) }
    var low by remember { mutableIntStateOf(prefs.lowLevel) }
    var temp by remember { mutableIntStateOf(prefs.tempLimit) }
    var idle by remember { mutableIntStateOf(prefs.idleAlertX10 / 5) } // passos de 0,5 %/h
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
        Column {
            Text("Alerta de gasto com tela desligada acima de: %.1f%%/h".format(BR, idle / 2.0))
            Slider(
                value = idle.toFloat(),
                onValueChange = { idle = it.toInt(); prefs.idleAlertX10 = idle * 5 },
                valueRange = 2f..10f,
                steps = 7,
            )
        }
        SwitchRow("Economia automática na bateria baixa",
            "Liga sozinha se liberada (ver Permissões); senão, mostra um atalho.", autoSaver) {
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
fun ActionsCard(tick: Int) {
    val ctx = LocalContext.current
    val saverOn = remember(tick) { PowerSaver.isOn(ctx) }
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
            if (PowerSaver.canControl(ctx)) {
                PowerSaver.set(ctx, !saverOn)
                toast(ctx, if (saverOn) "Economia desligada" else "Economia ligada")
            } else {
                open(ctx, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            }
        }) { Text(if (saverOn) "Desligar Economia de energia" else "Ligar Economia de energia") }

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

