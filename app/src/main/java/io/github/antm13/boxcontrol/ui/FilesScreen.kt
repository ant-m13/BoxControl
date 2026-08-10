@file:Suppress("SdCardPath")

package io.github.antm13.boxcontrol.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.documentfile.provider.DocumentFile
import io.github.antm13.boxcontrol.data.RemoteFile
import io.github.antm13.boxcontrol.transfer.TransferService
import java.text.DateFormat
import java.util.Date

@Composable
fun FilesScreen(viewModel: BoxControlViewModel) {
    val files by viewModel.files.collectAsState()
    val path by viewModel.path.collectAsState()
    val context = LocalContext.current
    val active by viewModel.activeProfile.collectAsState()
    val largeFileThresholdMb by viewModel.largeFileThresholdMb.collectAsState()
    var creatingFolder by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<RemoteFile?>(null) }
    var deleting by remember { mutableStateOf<RemoteFile?>(null) }
    var copying by remember { mutableStateOf<RemoteFile?>(null) }
    var moving by remember { mutableStateOf<RemoteFile?>(null) }
    var pendingDownload by remember { mutableStateOf<RemoteFile?>(null) }
    var pendingFolderDownload by remember { mutableStateOf<RemoteFile?>(null) }
    var pendingFolderUpload by remember { mutableStateOf<Uri?>(null) }
    var pendingUploads by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var confirmUploads by remember { mutableStateOf(false) }
    var urlDialog by remember { mutableStateOf(false) }
    var showUploadMenu by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val startUploads: (List<Uri>) -> Unit = { uris ->
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        active?.let { profile ->
            uris.forEach { uri ->
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                context.startForegroundService(TransferService.uploadIntent(context, profile.id, uri, path))
            }
        }
    }
    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val threshold = largeFileThresholdMb.toLong() * 1024 * 1024
        val existing = files.map { it.name }.toSet()
        val needsConfirmation = uris.any { uri ->
            val metadata = documentMetadata(context, uri)
            metadata.first in existing || metadata.second > threshold
        }
        if (needsConfirmation) {
            pendingUploads = uris
            confirmUploads = true
        } else startUploads(uris)
    }
    val startFolderUpload: (Uri) -> Unit = { uri ->
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        active?.let { profile ->
            context.startForegroundService(TransferService.uploadTreeIntent(context, profile.id, uri, path))
        }
    }
    val uploadFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val tree = DocumentFile.fromTreeUri(context, uri)
            val threshold = largeFileThresholdMb.toLong() * 1024 * 1024
            if (files.any { it.name == tree?.name } || tree?.let { treeExceeds(it, threshold) } == true) {
                pendingFolderUpload = uri
            } else startFolderUpload(uri)
        }
    }
    val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val file = pendingDownload
        val profile = active
        if (uri != null && file != null && profile != null) {
            if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            context.startForegroundService(TransferService.downloadIntent(context, profile.id, uri, file.path, file.size))
        }
        pendingDownload = null
    }
    val downloadFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        val folder = pendingFolderDownload
        val profile = active
        if (uri != null && folder != null && profile != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            context.startForegroundService(TransferService.downloadTreeIntent(context, profile.id, uri, folder.path))
        }
        pendingFolderDownload = null
    }
    LaunchedEffect(path) { viewModel.loadFiles() }

    Scaffold(
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(
                    onClick = { showUploadMenu = true },
                    icon = { Icon(Icons.Default.Upload, null) },
                    text = { Text("Загрузить") },
                )
                DropdownMenu(expanded = showUploadMenu, onDismissRequest = { showUploadMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Файлы с телефона") },
                        onClick = { showUploadMenu = false; upload.launch(arrayOf("*/*")) },
                        leadingIcon = { Icon(Icons.Default.Upload, null) },
                    )
                    DropdownMenuItem(
                        text = { Text("Папку с телефона") },
                        onClick = { showUploadMenu = false; uploadFolder.launch(null) },
                        leadingIcon = { Icon(Icons.Default.FolderCopy, null) },
                    )
                    DropdownMenuItem(
                        text = { Text("По ссылке") },
                        onClick = { showUploadMenu = false; urlDialog = true },
                        leadingIcon = { Icon(Icons.Default.Link, null) },
                    )
                    DropdownMenuItem(
                        text = { Text("Создать папку") },
                        onClick = { showUploadMenu = false; creatingFolder = true },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, null) },
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(
                    enabled = path != "/",
                    onClick = { viewModel.openPath(path.substringBeforeLast('/').ifBlank { "/" }) }
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Родительская папка") }
                Text(path, modifier = Modifier.weight(1f).padding(vertical = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                IconButton(onClick = { viewModel.loadFiles() }) { Icon(Icons.Default.Refresh, "Обновить") }
            }
            Text("Доступ зависит от пользователя shell и SELinux прошивки.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(listOf("/sdcard", "/sdcard/Download", "/storage/emulated/0", "/storage", "/mnt/media_rw")) { location ->
                    AssistChip(onClick = { viewModel.openPath(location) }, label = { Text(location.substringAfterLast('/').ifBlank { "/" }) })
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(files, key = { it.path }) { file ->
                    var menu by remember { mutableStateOf(false) }
                    Card(
                        Modifier.fillMaxWidth().clickable(enabled = file.isDirectory) { viewModel.openPath(file.path) }
                    ) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(if (file.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                Text(
                                    if (file.isDirectory) "Папка · ${modeString(file.mode)}" else "${formatBytes(file.size)} · ${DateFormat.getDateTimeInstance().format(Date(file.modifiedAt * 1000))} · ${modeString(file.mode)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Операции") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    if (!file.isDirectory) {
                                        DropdownMenuItem({ Text("Скачать") }, onClick = { menu = false; pendingDownload = file; download.launch(file.name) }, leadingIcon = { Icon(Icons.Default.Download, null) })
                                    } else {
                                        DropdownMenuItem({ Text("Скачать папку") }, onClick = { menu = false; pendingFolderDownload = file; downloadFolder.launch(null) }, leadingIcon = { Icon(Icons.Default.Download, null) })
                                    }
                                    DropdownMenuItem({ Text("Переименовать") }, onClick = { menu = false; renaming = file })
                                    DropdownMenuItem({ Text("Копировать в…") }, onClick = { menu = false; copying = file })
                                    DropdownMenuItem({ Text("Переместить в…") }, onClick = { menu = false; moving = file })
                                    DropdownMenuItem({ Text("Удалить") }, onClick = { menu = false; deleting = file }, leadingIcon = { Icon(Icons.Default.Delete, null) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (creatingFolder) NameDialog(
        title = "Новая папка",
        label = "Название",
        initial = "",
        onDismiss = { creatingFolder = false },
        onSave = { name -> viewModel.createFolder(name); creatingFolder = false },
    )
    renaming?.let { item -> NameDialog("Переименовать", "Новое имя", item.name, { renaming = null }) { viewModel.rename(item, it); renaming = null } }
    copying?.let { item -> PathDialog("Копировать", "${path.trimEnd('/')}/${item.name}", { copying = null }) { viewModel.copyRemote(item, it); copying = null } }
    moving?.let { item -> PathDialog("Переместить", "${path.trimEnd('/')}/${item.name}", { moving = null }) { viewModel.moveRemote(item, it); moving = null } }
    deleting?.let { item -> ConfirmDialog("Удалить ${if (item.isDirectory) "папку" else "файл"}?", "${item.path}${if (item.isDirectory) " и всё содержимое" else ""} будет удалено безвозвратно.", onConfirm = { viewModel.deleteRemote(item) }, onDismiss = { deleting = null }) }
    if (confirmUploads) ConfirmDialog(
        title = "Подтвердите передачу",
        text = "Некоторые файлы уже существуют на приставке или превышают порог $largeFileThresholdMb МБ. Существующие файлы будут перезаписаны.",
        destructive = false,
        onConfirm = { startUploads(pendingUploads); pendingUploads = emptyList() },
        onDismiss = { confirmUploads = false; pendingUploads = emptyList() },
    )
    pendingFolderUpload?.let { uri ->
        ConfirmDialog(
            title = "Подтвердите передачу папки",
            text = "Папка содержит крупный файл или папка с таким именем уже существует. Совпадающие файлы будут перезаписаны, остальные сохранятся.",
            destructive = false,
            onConfirm = { startFolderUpload(uri) },
            onDismiss = { pendingFolderUpload = null },
        )
    }
    if (urlDialog) UrlUploadDialog(
        onDismiss = { urlDialog = false },
        onStart = { url, name ->
            val profile = active
            if (profile != null) {
                if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                val remote = "${path.trimEnd('/')}/${name.ifBlank { "download.bin" }}"
                context.startForegroundService(TransferService.urlUploadIntent(context, profile.id, url, remote))
            }
            urlDialog = false
        },
    )
}

@Composable
private fun NameDialog(title: String, label: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value,
                { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun PathDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value, { value = it }, label = { Text("Полный путь назначения") }, modifier = Modifier.fillMaxWidth())
                Text("Если объект существует, прошивка может заменить или объединить его.", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text("Подтвердить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun UrlUploadDialog(onDismiss: () -> Unit, onStart: (String, String) -> Unit) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Загрузка по URL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(url, {
                    url = it.trim()
                    if (name.isBlank()) name = it.substringBefore('?').substringAfterLast('/').take(240)
                }, label = { Text("HTTP/HTTPS-ссылка") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it.replace("/", "_").replace("\\", "_") }, label = { Text("Имя файла на приставке") }, modifier = Modifier.fillMaxWidth())
                Text("HTTPS проверяется системным хранилищем сертификатов. Если файл уже существует, он будет перезаписан.", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(onClick = { onStart(url, name) }, enabled = url.startsWith("https://") || url.startsWith("http://")) { Text("Подтвердить и загрузить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private fun formatBytes(value: Long): String = when {
    value >= 1L shl 30 -> "%.1f ГБ".format(value.toDouble() / (1L shl 30))
    value >= 1L shl 20 -> "%.1f МБ".format(value.toDouble() / (1L shl 20))
    value >= 1L shl 10 -> "%.1f КБ".format(value.toDouble() / (1L shl 10))
    else -> "$value Б"
}

private fun modeString(mode: Int): String = "0${Integer.toOctalString(mode and 0x1ff)}"

private fun documentMetadata(context: android.content.Context, uri: Uri): Pair<String, Long> {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val name = cursor.getString(0) ?: "file"
            val size = if (cursor.isNull(1)) -1L else cursor.getLong(1)
            return name to size
        }
    }
    return (uri.lastPathSegment ?: "file") to -1L
}

private fun treeExceeds(tree: DocumentFile, threshold: Long): Boolean =
    tree.listFiles().any { if (it.isDirectory) treeExceeds(it, threshold) else it.length() > threshold }
