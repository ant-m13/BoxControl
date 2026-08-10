package io.github.antm13.boxcontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.antm13.boxcontrol.data.ConnectionStatus
import io.github.antm13.boxcontrol.data.DeviceProfile
import io.github.antm13.boxcontrol.data.ConnectionMode
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    viewModel: BoxControlViewModel,
    onDashboard: () -> Unit,
    onHistory: () -> Unit,
    onSecurity: () -> Unit,
    onConsole: () -> Unit,
) {
    val devices by viewModel.devices.collectAsState()
    val status by viewModel.status.collectAsState()
    val connectionInProgress by viewModel.connectionInProgress.collectAsState()
    val active by viewModel.activeProfile.collectAsState()
    val developerMode by viewModel.developerMode.collectAsState()
    var editing by remember { mutableStateOf<DeviceProfile?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<DeviceProfile?>(null) }
    var pairing by remember { mutableStateOf<DeviceProfile?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Box Control", fontWeight = FontWeight.SemiBold)
                        Text("Устройства", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = onHistory) { Icon(Icons.Default.History, "История") }
                    IconButton(onClick = onSecurity) { Icon(Icons.Default.Key, "ADB-ключ") }
                    if (developerMode) IconButton(onClick = onConsole) { Icon(Icons.Default.Terminal, "Консоль") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Добавить") })
        },
    ) { padding ->
        if (devices.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Default.Router, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text("Добавьте первое устройство", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Телефон должен иметь сетевой доступ к устройству, а на нём должен быть включён ADB по сети.",
                    modifier = Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(devices, key = { it.id }) { profile ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(profile.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${profile.host}:${profile.port}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(if (profile.connectionMode == ConnectionMode.WIRELESS_TLS.name) "Wireless Debugging · TLS" else "Классический ADB over TCP", style = MaterialTheme.typography.labelSmall)
                                }
                                if (active?.id == profile.id) OperationStatus(viewModel)
                            }
                            profile.lastConnectedAt?.let {
                                Text("Последнее подключение: ${DateFormat.getDateTimeInstance().format(Date(it))}", style = MaterialTheme.typography.labelMedium)
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (active?.id == profile.id && status == ConnectionStatus.ONLINE) {
                                    Button(onClick = onDashboard) { Text("Открыть") }
                                    OutlinedButton(onClick = { viewModel.disconnect() }) { Text("Отключить") }
                                } else if (connectionInProgress && active?.id == profile.id) {
                                    OutlinedButton(onClick = viewModel::cancelConnectionAttempt) { Text("Отменить") }
                                } else {
                                    Button(
                                        enabled = !connectionInProgress,
                                        onClick = { viewModel.connect(profile, onDashboard) }
                                    ) { Text("Подключить") }
                                }
                                IconButton(onClick = { editing = profile }) { Icon(Icons.Default.MoreVert, "Изменить") }
                                if (profile.connectionMode == ConnectionMode.WIRELESS_TLS.name) {
                                    TextButton(onClick = { pairing = profile }) { Text("Сопрячь") }
                                }
                            }
                            if (active?.id == profile.id && status == ConnectionStatus.AUTHORIZATION_REQUIRED) {
                                Text("Подтвердите RSA-ключ на экране приставки. Окно ожидания — 60 секунд.", color = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding) DeviceDialog(viewModel, null, { adding = false }) { n, h, p, m, pp ->
        viewModel.saveDevice(0, n, h, p, m, pp) { adding = false }
    }
    editing?.let { profile ->
        DeviceDialog(
            viewModel = viewModel,
            profile = profile,
            onDismiss = { editing = null },
            onDelete = { editing = null; deleting = profile },
        ) { n, h, p, m, pp -> viewModel.saveDevice(profile.id, n, h, p, m, pp) { editing = null } }
    }
    deleting?.let { profile ->
        ConfirmDialog("Удалить устройство?", "Профиль «${profile.name}» будет удалён. ADB-ключ останется на телефоне.", onConfirm = { viewModel.deleteDevice(profile) }, onDismiss = { deleting = null })
    }
    pairing?.let { profile -> PairDialog(profile, { pairing = null }) { port, code -> viewModel.pairDevice(profile, port, code); pairing = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceDialog(
    viewModel: BoxControlViewModel,
    profile: DeviceProfile?,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (String, String, Int, String, Int?) -> Unit,
) {
    var name by remember { mutableStateOf(profile?.name.orEmpty()) }
    var host by remember { mutableStateOf(profile?.host.orEmpty()) }
    var port by remember { mutableStateOf((profile?.port ?: 5555).toString()) }
    var mode by remember { mutableStateOf(profile?.connectionMode ?: ConnectionMode.CLASSIC_TCP.name) }
    var pairingPort by remember { mutableStateOf(profile?.pairingPort?.toString().orEmpty()) }
    val scan by viewModel.networkScan.collectAsState()
    DisposableEffect(Unit) {
        onDispose { viewModel.clearNetworkScan() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (profile == null) "Новое устройство" else "Параметры устройства") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    name,
                    { name = it },
                    label = { Text("Название (необязательно)") },
                    supportingText = { Text("Если оставить пустым, приложение попробует определить сетевое имя.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(host, { host = it }, label = { Text("IPv4 или IPv6") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, label = { Text("ADB-порт") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(
                    onClick = { viewModel.scanNetwork(port.toIntOrNull() ?: 0) },
                    enabled = !scan.isScanning && port.toIntOrNull()?.let { it in 1..65535 } == true,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Search, null)
                    Text("Найти устройства в локальной сети", modifier = Modifier.padding(start = 8.dp))
                }
                if (scan.isScanning) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Text("Проверяем адреса…", modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::cancelNetworkScan) { Text("Отменить") }
                    }
                } else {
                    scan.message?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    scan.devices.forEach { device ->
                        OutlinedButton(
                            onClick = { host = device.host },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("${device.host}:${device.port}")
                        }
                    }
                }
                Text("Режим подключения", style = MaterialTheme.typography.titleSmall)
                Column {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = mode == ConnectionMode.CLASSIC_TCP.name, onClick = { mode = ConnectionMode.CLASSIC_TCP.name })
                        Text("ADB over TCP")
                    }
                    Text(
                        "Для устройств с включённым ADB по сети, обычно на порту 5555. Трафик не шифруется — используйте только в доверенной сети.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 48.dp),
                    )
                }
                Column {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = mode == ConnectionMode.WIRELESS_TLS.name, onClick = { mode = ConnectionMode.WIRELESS_TLS.name })
                        Text("Wireless Debugging (TLS)")
                    }
                    Text(
                        "Для Android 11 и новее. Соединение шифруется; перед подключением нужно один раз выполнить сопряжение по коду.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 48.dp),
                    )
                }
                if (mode == ConnectionMode.WIRELESS_TLS.name) {
                    OutlinedTextField(pairingPort, { pairingPort = it.filter(Char::isDigit).take(5) }, label = { Text("Порт сопряжения (можно позже)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Порт подключения указывается в поле «ADB-порт». Порт из окна с кодом используется только для сопряжения и обычно отличается.", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(name, host, port.toIntOrNull() ?: 0, mode, pairingPort.toIntOrNull()) }) { Text("Сохранить") } },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Удалить устройство", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}

@Composable
private fun PairDialog(profile: DeviceProfile, onDismiss: () -> Unit, onPair: (Int, String) -> Unit) {
    var port by remember { mutableStateOf(profile.pairingPort?.toString().orEmpty()) }
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wireless Debugging pairing") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("На приставке откройте «Беспроводная отладка → Сопряжение с помощью кода» и не закрывайте окно до завершения.")
                OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, label = { Text("Порт сопряжения") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, label = { Text("Шестизначный код") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onPair(port.toIntOrNull() ?: 0, code) }, enabled = code.length == 6) { Text("Сопрячь") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: BoxControlViewModel,
    onBack: () -> Unit,
    onApps: () -> Unit,
    onFiles: () -> Unit,
    onRemote: () -> Unit,
    onDiagnostics: () -> Unit,
) {
    val profile by viewModel.activeProfile.collectAsState()
    val status by viewModel.status.collectAsState()
    val summary by viewModel.summary.collectAsState()
    LaunchedEffect(Unit) {
        while (true) {
            if (viewModel.status.value == ConnectionStatus.ONLINE) viewModel.refreshSummary()
            delay(5_000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(profile?.name ?: "Устройство", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            profile?.let { "${it.host}:${it.port}" }.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshSummary() }) { Icon(Icons.Default.Refresh, "Обновить") }
                    IconButton(onClick = { viewModel.disconnect(); onBack() }) { Icon(Icons.Default.PowerSettingsNew, "Отключить") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { OperationStatus(viewModel) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    InfoCard("Устройство", "${summary.manufacturer} ${summary.model}", Modifier.weight(1f))
                    InfoCard("Android", "${summary.androidVersion} · API ${summary.apiLevel}", Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    InfoCard("Время работы", summary.uptime, Modifier.weight(1f))
                    InfoCard("Активная программа", summary.currentApp, Modifier.weight(1f))
                }
            }
            item { InfoCard("Хранилище /data", summary.storage, Modifier.fillMaxWidth()) }
            item { InfoCard("Оперативная память", summary.memory, Modifier.fillMaxWidth()) }
            item { Text("Управление", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DashboardButton("Приложения", Icons.Default.Apps, onApps, Modifier.weight(1f))
                    DashboardButton("Файлы", Icons.Default.Folder, onFiles, Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DashboardButton("Пульт", Icons.Default.SettingsRemote, onRemote, Modifier.weight(1f))
                    DashboardButton("Диагностика", Icons.Default.Troubleshoot, onDiagnostics, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DashboardButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(onClick = onClick, modifier = modifier.height(72.dp)) {
        Icon(icon, null)
        Text(text, modifier = Modifier.padding(start = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
