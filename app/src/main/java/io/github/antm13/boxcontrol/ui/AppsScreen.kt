package io.github.antm13.boxcontrol.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.antm13.boxcontrol.data.RemoteApp
import io.github.antm13.boxcontrol.transfer.TransferService

private enum class AppFilter(val title: String) { ALL("Все"), USER("Пользовательские"), SYSTEM("Системные"), RUNNING("Запущенные"), DISABLED("Отключённые") }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(viewModel: BoxControlViewModel) {
    val apps by viewModel.apps.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppFilter.ALL) }
    var pendingDelete by remember { mutableStateOf<RemoteApp?>(null) }
    var pendingClear by remember { mutableStateOf<RemoteApp?>(null) }
    var pendingDisable by remember { mutableStateOf<RemoteApp?>(null) }
    var pendingApkDownload by remember { mutableStateOf<RemoteApp?>(null) }
    var permissionApp by remember { mutableStateOf<RemoteApp?>(null) }
    var permissionName by remember { mutableStateOf("") }
    var showInstallMenu by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { viewModel.installApk(it, context.contentResolver) }
    }
    val splitInstaller = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.installSplitApks(uris, context.contentResolver)
    }
    val apkDownloader = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")) { uri: Uri? ->
        val app = pendingApkDownload
        val profile = viewModel.activeProfile.value
        if (uri != null && app != null && profile != null && app.apkPath.isNotBlank()) {
            if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            context.startForegroundService(TransferService.downloadIntent(context, profile.id, uri, app.apkPath, -1))
        }
        pendingApkDownload = null
    }
    LaunchedEffect(Unit) { viewModel.loadApps() }

    val shown = remember(apps, query, filter) {
        apps.filter { app ->
            (query.isBlank() || app.packageName.contains(query, true) || app.label.contains(query, true)) && when (filter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.system
                AppFilter.SYSTEM -> app.system
                AppFilter.RUNNING -> app.running
                AppFilter.DISABLED -> !app.enabled
            }
        }
    }
    Scaffold(
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(
                    onClick = { showInstallMenu = true },
                    icon = { Icon(Icons.Default.Download, null) },
                    text = { Text("Установить") },
                )
                DropdownMenu(expanded = showInstallMenu, onDismissRequest = { showInstallMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Один APK") },
                        onClick = {
                            showInstallMenu = false
                            installer.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Split APK / набор файлов") },
                        onClick = {
                            showInstallMenu = false
                            splitInstaller.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                        },
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { IconButton(onClick = { viewModel.loadApps() }) { Icon(Icons.Default.Refresh, "Обновить") } },
                label = { Text("Название или package name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(AppFilter.entries.size) { index ->
                    val item = AppFilter.entries[index]
                    AssistChip(onClick = { filter = item }, label = { Text(item.title) }, leadingIcon = if (filter == item) ({ Text("✓") }) else null)
                }
            }
            Text("Найдено: ${shown.size}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(16.dp, 8.dp))
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 0.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shown, key = { it.packageName }) { app ->
                    var menu by remember { mutableStateOf(false) }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("Версия: ${app.version}", style = MaterialTheme.typography.labelSmall)
                                    if (app.apkPath.isNotBlank()) Text(app.apkPath, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOf(if (app.system) "Системное" else "Пользовательское", if (app.enabled) "включено" else "отключено", if (app.running) "запущено" else "остановлено").joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Column {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Операции") }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem({ Text(if (app.enabled) "Отключить" else "Включить") }, onClick = {
                                            menu = false
                                            if (app.enabled) pendingDisable = app else viewModel.setAppEnabled(app.packageName, true)
                                        })
                                        DropdownMenuItem({ Text("Очистить данные") }, onClick = { menu = false; pendingClear = app })
                                        DropdownMenuItem({ Text("Очистить кэш") }, onClick = { menu = false; viewModel.clearAppCache(app.packageName) })
                                        DropdownMenuItem({ Text("Runtime-разрешения") }, onClick = { menu = false; permissionApp = app; viewModel.loadPermissions(app.packageName) })
                                        if (app.apkPath.isNotBlank()) DropdownMenuItem({ Text("Скачать APK") }, onClick = {
                                            menu = false; pendingApkDownload = app; apkDownloader.launch("${app.packageName}.apk")
                                        })
                                        if (!app.system) DropdownMenuItem({ Text("Удалить") }, onClick = { menu = false; pendingDelete = app }, leadingIcon = { Icon(Icons.Default.Delete, null) })
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(onClick = { viewModel.launchApp(app.packageName) }, enabled = app.enabled) {
                                    Icon(Icons.Default.PlayArrow, null); Text("Запустить")
                                }
                                androidx.compose.material3.OutlinedButton(onClick = { viewModel.stopApp(app.packageName) }) {
                                    Icon(Icons.Default.Stop, null); Text("Стоп")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pendingDelete?.let { app -> ConfirmDialog("Удалить приложение?", "${app.packageName} будет удалён для текущего пользователя.", onConfirm = { viewModel.uninstallApp(app.packageName) }, onDismiss = { pendingDelete = null }) }
    pendingClear?.let { app -> ConfirmDialog("Очистить данные?", "Настройки и данные ${app.packageName} будут безвозвратно удалены.", onConfirm = { viewModel.clearAppData(app.packageName) }, onDismiss = { pendingClear = null }) }
    pendingDisable?.let { app -> ConfirmDialog("Отключить пакет?", "${app.packageName} перестанет запускаться. Системные функции могут нарушиться.", onConfirm = { viewModel.setAppEnabled(app.packageName, false) }, onDismiss = { pendingDisable = null }) }
    permissionApp?.let { app ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { permissionApp = null },
            title = { Text("Runtime-разрешение") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(app.packageName, style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        permissionName,
                        { permissionName = it.trim() },
                        label = { Text("Например, android.permission.CAMERA") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Операция сработает только для runtime-разрешения, объявленного приложением.", style = MaterialTheme.typography.labelSmall)
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(permissions, key = { it.name }) { permission ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(permission.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                androidx.compose.material3.Switch(
                                    checked = permission.granted,
                                    onCheckedChange = { viewModel.setPermission(app.packageName, permission.name, it) },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    androidx.compose.material3.TextButton(onClick = { viewModel.setPermission(app.packageName, permissionName, false); permissionApp = null }) { Text("Отозвать") }
                    androidx.compose.material3.Button(onClick = { viewModel.setPermission(app.packageName, permissionName, true); permissionApp = null }) { Text("Выдать") }
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { permissionApp = null }) { Text("Отмена") } },
        )
    }
}
