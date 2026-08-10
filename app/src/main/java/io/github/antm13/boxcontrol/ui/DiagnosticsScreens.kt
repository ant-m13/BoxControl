package io.github.antm13.boxcontrol.ui

import android.content.ClipData

import android.content.Intent
import android.Manifest
import android.os.Build
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.antm13.boxcontrol.data.ActionHistory
import io.github.antm13.boxcontrol.transfer.TransferService
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun DiagnosticsScreen(viewModel: BoxControlViewModel) {
    val report by viewModel.diagnostics.collectAsState()
    val screenshot by viewModel.screenshot.collectAsState()
    val autoRefresh by viewModel.screenAutoRefresh.collectAsState()
    val active by viewModel.activeProfile.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var confirmReboot by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableStateOf("30") }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val saveScreenshot = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri: Uri? ->
        val bytes = screenshot
        if (uri != null && bytes != null) context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
    }
    val saveReport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        val value = report
        if (uri != null && value != null) {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(buildReport(value)) }
        }
    }
    val recordScreen = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri: Uri? ->
        val profile = active
        if (uri != null && profile != null) {
            if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            context.startForegroundService(TransferService.screenRecordIntent(context, profile.id, uri, recordSeconds.toIntOrNull() ?: 30))
        }
    }
    LaunchedEffect(Unit) { viewModel.loadDiagnostics() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.loadDiagnostics() }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Refresh, null); Text("Обновить") }
            OutlinedButton(onClick = { viewModel.takeScreenshot() }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.CameraAlt, null); Text("Скриншот") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = recordSeconds,
                onValueChange = { recordSeconds = it.filter(Char::isDigit).take(3) },
                label = { Text("Секунд (1–180)") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            OutlinedButton(onClick = { recordScreen.launch("box-control-record-${System.currentTimeMillis()}.mp4") }) {
                Icon(Icons.Default.Videocam, null); Text("Запись")
            }
        }
        report?.let { value ->
            Section("Устройство", value.properties.entries.joinToString("\n") { "${it.key}: ${it.value}" })
            Section("Экран", value.display)
            Section("Хранилище", value.storage)
            Section("RAM и CPU", value.memoryCpu)
            Section("Сеть", value.network)
            Section("Процессы", value.processes)
            Section("Logcat · последние 200 строк", value.logcat)
            OutlinedButton(onClick = {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Отчёт Box Control", buildReport(value))))
                }
            }) { Icon(Icons.Default.ContentCopy, null); Text("Копировать отчёт") }
            OutlinedButton(onClick = { saveReport.launch("box-control-report-${System.currentTimeMillis()}.txt") }) {
                Icon(Icons.Default.Download, null); Text("Сохранить отчёт и Logcat")
            }
        }
        OutlinedButton(onClick = { confirmReboot = true }) { Icon(Icons.Default.RestartAlt, null); Text("Перезагрузить приставку") }
    }

    screenshot?.let { bytes ->
        val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
        AlertDialog(
            onDismissRequest = { if (autoRefresh) viewModel.toggleScreenshotRefresh(); viewModel.clearScreenshot() },
            title = { Text("Снимок экрана") },
            text = { bitmap?.let { Image(it.asImageBitmap(), "Экран приставки", Modifier.fillMaxWidth()) } ?: Text("Не удалось прочитать PNG") },
            confirmButton = {
                Column {
                    TextButton(onClick = { viewModel.toggleScreenshotRefresh() }) {
                        Text(if (autoRefresh) "Остановить обновление" else "Обновлять каждые 2 с")
                    }
                    Row {
                    TextButton(onClick = {
                        val directory = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
                        val file = java.io.File(directory, "box-control-screen.png").apply { writeBytes(bytes) }
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(share, "Отправить снимок"))
                    }) { Icon(Icons.Default.Share, null); Text("Отправить") }
                    Button(onClick = { saveScreenshot.launch("box-control-${System.currentTimeMillis()}.png") }) { Icon(Icons.Default.Download, null); Text("Сохранить") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { if (autoRefresh) viewModel.toggleScreenshotRefresh(); viewModel.clearScreenshot() }) { Text("Закрыть") } },
        )
    }
    if (confirmReboot) ConfirmDialog("Перезагрузить приставку?", "ADB-соединение будет разорвано. Некоторые прошивки не включают ADB автоматически после перезагрузки.", onConfirm = { viewModel.reboot() }, onDismiss = { confirmReboot = false })
}

@Composable
private fun Section(title: String, body: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body.ifBlank { "Нет данных" }, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.horizontalScroll(rememberScrollState()))
        }
    }
}

private fun buildReport(report: io.github.antm13.boxcontrol.data.DiagnosticReport) = buildString {
    appendLine("Box Control — диагностический отчёт")
    appendLine(report.properties.entries.joinToString("\n") { "${it.key}: ${it.value}" })
    appendLine("\nЭкран:\n${report.display}")
    appendLine("\nХранилище:\n${report.storage}")
    appendLine("\nRAM и CPU:\n${report.memoryCpu}")
    appendLine("\nСеть:\n${report.network}")
    appendLine("\nПроцессы:\n${report.processes}")
    appendLine("\nLogcat:\n${report.logcat}")
}

@Composable
fun HistoryScreen(viewModel: BoxControlViewModel) {
    val history by viewModel.history.collectAsState()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var clear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = { clear = true }) { Icon(Icons.Default.DeleteForever, null); Text("Очистить") }
        }
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(history.size, key = { history[it].id }) { index ->
                val item = history[index]
                HistoryItem(item) {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Журнал Box Control", "${item.action}\n${item.details}")))
                    }
                }
            }
        }
    }
    if (clear) ConfirmDialog("Очистить историю?", "Локальный журнал операций будет удалён безвозвратно.", onConfirm = { viewModel.clearHistory() }, onDismiss = { clear = false })
}

@Composable
private fun HistoryItem(item: ActionHistory, onCopy: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(item.action, style = MaterialTheme.typography.titleSmall)
                Text(DateFormat.getDateTimeInstance().format(Date(item.createdAt)), style = MaterialTheme.typography.labelSmall)
                Text(item.details, style = MaterialTheme.typography.bodySmall, color = if (item.successful) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
            }
            IconButton(onClick = onCopy) { Icon(Icons.Default.ContentCopy, "Копировать запись") }
        }
    }
}

@Composable
fun SecurityScreen(viewModel: BoxControlViewModel) {
    val fingerprint by viewModel.keyFingerprint.collectAsState()
    val threshold by viewModel.largeFileThresholdMb.collectAsState()
    val developerMode by viewModel.developerMode.collectAsState()
    var thresholdText by remember(threshold) { mutableStateOf(threshold.toString()) }
    var delete by remember { mutableStateOf(false) }
    LaunchedEffect(viewModel) { viewModel.loadKeyFingerprint() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Отпечаток RSA-ключа", style = MaterialTheme.typography.titleMedium)
        Text(fingerprint, fontFamily = FontFamily.Monospace)
        Text("Приватный ключ хранится в Android Keystore, не резервируется и не покидает телефон. Один ключ используется для сохранённых приставок.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { delete = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.DeleteForever, null); Text("Удалить ключ") }
        Text("После удаления потребуется снова подтвердить новый ключ на каждой приставке.", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = thresholdText,
            onValueChange = { thresholdText = it.filter(Char::isDigit).take(6) },
            label = { Text("Подтверждать файлы крупнее, МБ") },
            supportingText = { Text("Передача крупного файла начнётся только после подтверждения") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { thresholdText.toIntOrNull()?.let(viewModel::setLargeFileThresholdMb) }, modifier = Modifier.fillMaxWidth()) { Text("Сохранить порог") }
        Card(Modifier.fillMaxWidth(), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Режим разработчика", style = MaterialTheme.typography.titleMedium)
                    Text("Включает произвольную ADB-консоль и завершает текущую сессию. Команды могут повредить данные.", style = MaterialTheme.typography.labelSmall)
                }
                Switch(checked = developerMode, onCheckedChange = viewModel::setDeveloperMode)
            }
        }
    }
    if (delete) ConfirmDialog("Удалить ADB-ключ?", "Все текущие ADB-авторизации этого телефона перестанут работать.", onConfirm = { viewModel.deleteKey() }, onDismiss = { delete = false })
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DeveloperConsoleScreen(viewModel: BoxControlViewModel) {
    val enabled by viewModel.developerMode.collectAsState()
    val output by viewModel.consoleOutput.collectAsState()
    var command by remember { mutableStateOf("") }
    var accepted by remember { mutableStateOf(false) }
    if (!enabled) {
        Column(Modifier.fillMaxSize().padding(24.dp)) { Text("Включите режим разработчика на экране ADB-ключа.") }
        return
    }
    if (!accepted) {
        ConfirmDialog(
            title = "Опасная функция",
            text = "Консоль выполняет произвольные команды от пользователя shell. Не вводите пароли и секреты. Команды текущей сессии не сохраняются после выключения режима.",
            destructive = false,
            onConfirm = { accepted = true },
            onDismiss = { },
        )
        return
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.weight(1f).fillMaxWidth()) {
            Text(
                output.joinToString("\n").ifBlank { "Консоль готова" },
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
            )
        }
        OutlinedTextField(command, { command = it }, label = { Text("Команда") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { viewModel.runDeveloperCommand(command); command = "" }) { Text("Выполнить") }
            OutlinedButton(onClick = viewModel::clearConsole) { Text("Очистить") }
            OutlinedButton(onClick = { viewModel.disconnect() }) { Text("Завершить сессию") }
        }
    }
}
