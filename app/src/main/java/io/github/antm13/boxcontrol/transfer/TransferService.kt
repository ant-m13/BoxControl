package io.github.antm13.boxcontrol.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import io.github.antm13.boxcontrol.BoxControlApplication
import io.github.antm13.boxcontrol.R
import io.github.antm13.boxcontrol.adb.AdbCommands
import io.github.antm13.boxcontrol.adb.AdbSyncClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<Int, Job>()
    private val activeCount = AtomicInteger(0)
    private lateinit var app: BoxControlApplication
    private lateinit var notifications: NotificationManager

    override fun onCreate() {
        super.onCreate()
        app = application as BoxControlApplication
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Передача файлов", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Прогресс передачи файлов на приставку и обратно"
                setShowBadge(false)
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            jobs[intent.getIntExtra(EXTRA_JOB_ID, -1)]?.cancel()
            return START_NOT_STICKY
        }
        val uri = intent?.getStringExtra(EXTRA_URI)?.let(Uri::parse) ?: return START_NOT_STICKY
        val deviceId = intent.getLongExtra(EXTRA_DEVICE_ID, -1)
        val remotePath = intent.getStringExtra(EXTRA_REMOTE_PATH) ?: return START_NOT_STICKY
        val jobId = startId
        val transferName = runCatching {
            if (intent.action == ACTION_URL_UPLOAD) remotePath.substringAfterLast('/') else displayName(uri)
        }.getOrDefault("передача")
        activeCount.incrementAndGet()
        startForeground(jobId, notification(jobId, "Подготовка…", "Подключение", 0, 0, true))
        jobs[jobId] = scope.launch {
            try {
                when (intent.action) {
                    ACTION_UPLOAD -> upload(jobId, deviceId, uri, remotePath)
                    ACTION_DOWNLOAD -> download(jobId, deviceId, uri, remotePath, intent.getLongExtra(EXTRA_SIZE, -1))
                    ACTION_UPLOAD_TREE -> uploadTree(jobId, deviceId, uri, remotePath)
                    ACTION_DOWNLOAD_TREE -> downloadTree(jobId, deviceId, uri, remotePath)
                    ACTION_SCREEN_RECORD -> recordScreen(jobId, deviceId, uri, intent.getIntExtra(EXTRA_DURATION, 30))
                    ACTION_URL_UPLOAD -> uploadUrl(jobId, deviceId, intent.getStringExtra(EXTRA_URL) ?: error("URL не указан"), remotePath)
                }
                notifications.notify(jobId, notification(jobId, transferName, "Передача завершена", 100, 100, false, done = true))
            } catch (_: CancellationException) {
                notifications.notify(jobId, notification(jobId, transferName, "Передача отменена", 0, 0, false, failed = true))
            } catch (error: Throwable) {
                runCatching {
                    app.container.repository.log(
                        deviceId.takeIf { it >= 0 },
                        "Передача $transferName",
                        transferFailureHistoryDetail(error),
                        false,
                    )
                }
                notifications.notify(jobId, notification(jobId, transferName, error.message ?: "Ошибка передачи", 0, 0, false, failed = true))
            } finally {
                jobs.remove(jobId)
                if (activeCount.decrementAndGet() == 0) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun ensureConnection(deviceId: Long) {
        val active = app.container.sessions.activeProfile.value
        val activeConnection = runCatching { app.container.sessions.requireConnection() }.getOrNull()
        if (active?.id == deviceId && activeConnection?.isConnected == true) return
        val profile = requireNotNull(app.container.repository.findDevice(deviceId)) { "Профиль приставки не найден" }
        app.container.sessions.connect(profile)
    }

    private suspend fun upload(jobId: Int, deviceId: Long, uri: Uri, destinationDir: String) {
        ensureConnection(deviceId)
        val name = safeFileName(displayName(uri))
        val remote = "${destinationDir.trimEnd('/')}/$name"
        val partial = "$remote.$jobId.boxcontrol-partial"
        val size = contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        var completed = false
        try {
            app.container.sessions.operation("Загрузка $name") { connection ->
                val input = requireNotNull(contentResolver.openInputStream(uri)) { "Файл недоступен" }
                val started = System.nanoTime()
                AdbSyncClient(connection).push(input, partial, size) { current, total ->
                    updateProgress(jobId, name, current, total, started)
                }
                AdbCommands(connection).rename(partial, remote)
                completed = true
            }
        } finally {
            if (!completed) cleanupRemote(partial, false)
        }
    }

    private suspend fun download(jobId: Int, deviceId: Long, uri: Uri, remote: String, size: Long) {
        ensureConnection(deviceId)
        val name = remote.substringAfterLast('/')
        var completed = false
        try {
            app.container.sessions.operation("Скачивание $name") { connection ->
                val output = requireNotNull(contentResolver.openOutputStream(uri, "wt")) { "Не удалось создать файл" }
                val started = System.nanoTime()
                AdbSyncClient(connection).pull(remote, output, size) { current, total ->
                    updateProgress(jobId, name, current, total, started)
                }
                completed = true
            }
        } finally {
            if (!completed) runCatching { contentResolver.delete(uri, null, null) }
        }
    }

    private suspend fun uploadTree(jobId: Int, deviceId: Long, uri: Uri, destinationDir: String) {
        ensureConnection(deviceId)
        val source = requireNotNull(DocumentFile.fromTreeUri(this, uri)) { "Папка недоступна" }
        val rootName = safeFileName(source.name ?: "folder")
        val remoteRoot = "${destinationDir.trimEnd('/')}/$rootName"
        var completed = false
        var rootExisted = false
        val partialFiles = mutableListOf<String>()
        try {
            app.container.sessions.operation("Загрузка папки $rootName") { connection ->
                val commands = AdbCommands(connection)
                val sync = AdbSyncClient(connection)
                rootExisted = sync.list(destinationDir).any { it.name == rootName && it.isDirectory }
                commands.mkdir(remoteRoot)
                commands.touch("$remoteRoot/.boxcontrol-incomplete")
                fun totalSize(directory: DocumentFile): Long = directory.listFiles().sumOf { child ->
                    if (child.isDirectory) totalSize(child) else child.length().coerceAtLeast(0)
                }
                val allBytes = totalSize(source)
                var finishedBytes = 0L
                val started = System.nanoTime()
                suspend fun copyDirectory(local: DocumentFile, remote: String) {
                    commands.mkdir(remote)
                    local.listFiles().forEach { child ->
                        val childName = safeFileName(child.name ?: "file")
                        val target = "$remote/$childName"
                        if (child.isDirectory) {
                            copyDirectory(child, target)
                        } else if (child.isFile) {
                            val input = requireNotNull(contentResolver.openInputStream(child.uri)) { "Не удалось открыть $childName" }
                            val partial = "$target.$jobId.boxcontrol-partial"
                            partialFiles += partial
                            sync.push(input, partial, child.length()) { current, total ->
                                updateProgress(jobId, childName, finishedBytes + current, allBytes, started)
                            }
                            commands.rename(partial, target)
                            partialFiles -= partial
                            finishedBytes += child.length().coerceAtLeast(0)
                        }
                    }
                }
                copyDirectory(source, remoteRoot)
                commands.delete("$remoteRoot/.boxcontrol-incomplete", false)
                completed = true
            }
        } finally {
            if (!completed) {
                if (rootExisted) partialFiles.forEach { cleanupRemote(it, false) }
                else cleanupRemote(remoteRoot, true)
            }
        }
    }

    private suspend fun downloadTree(jobId: Int, deviceId: Long, uri: Uri, remoteRoot: String) {
        ensureConnection(deviceId)
        val destination = requireNotNull(DocumentFile.fromTreeUri(this, uri)) { "Папка назначения недоступна" }
        val rootName = safeFileName(remoteRoot.trimEnd('/').substringAfterLast('/'))
        require(destination.findFile(rootName) == null) {
            "В выбранной папке уже есть «$rootName». Выберите другую папку назначения."
        }
        val localRoot = destination.createDirectory(rootName) ?: error("Не удалось создать папку $rootName")
        var completed = false
        try {
            app.container.sessions.operation("Скачивание папки $rootName") { connection ->
                val sync = AdbSyncClient(connection)
                suspend fun totalSize(remote: String): Long = sync.list(remote).sumOf { child ->
                    if (child.isDirectory) totalSize(child.path) else child.size
                }
                val allBytes = totalSize(remoteRoot)
                var finishedBytes = 0L
                val started = System.nanoTime()
                suspend fun copyDirectory(remote: String, local: DocumentFile) {
                    sync.list(remote).forEach { child ->
                        if (child.isDirectory) {
                            val localChild = local.createDirectory(safeFileName(child.name))
                                ?: error("Не удалось создать ${child.name}")
                            copyDirectory(child.path, localChild)
                        } else {
                            val localFile = local.createFile("application/octet-stream", safeFileName(child.name))
                                ?: error("Не удалось создать ${child.name}")
                            val output = requireNotNull(contentResolver.openOutputStream(localFile.uri, "wt"))
                            sync.pull(child.path, output, child.size) { current, total ->
                                updateProgress(jobId, child.name, finishedBytes + current, allBytes, started)
                            }
                            finishedBytes += child.size
                        }
                    }
                }
                copyDirectory(remoteRoot, localRoot)
                completed = true
            }
        } finally {
            if (!completed) runCatching { localRoot.delete() }
        }
    }

    private suspend fun recordScreen(jobId: Int, deviceId: Long, uri: Uri, duration: Int) {
        ensureConnection(deviceId)
        val remote = "/data/local/tmp/boxcontrol_record_${System.currentTimeMillis()}.mp4"
        var completed = false
        try {
            notifications.notify(jobId, notification(jobId, "Запись экрана", "$duration с", 0, duration, false))
            app.container.sessions.operation("Запись экрана") { connection ->
                AdbCommands(connection).screenRecord(remote, duration)
                val stat = AdbSyncClient(connection).list("/data/local/tmp").firstOrNull { it.path == remote }
                val output = requireNotNull(contentResolver.openOutputStream(uri, "wt")) { "Не удалось создать MP4" }
                val started = System.nanoTime()
                AdbSyncClient(connection).pull(remote, output, stat?.size ?: -1) { current, total ->
                    updateProgress(jobId, "Запись экрана", current, total, started)
                }
                completed = true
            }
        } finally {
            cleanupRemote(remote, false)
            if (!completed) runCatching { contentResolver.delete(uri, null, null) }
        }
    }

    private suspend fun uploadUrl(jobId: Int, deviceId: Long, sourceUrl: String, remotePath: String) {
        ensureConnection(deviceId)
        val parsed = URI(sourceUrl)
        require(parsed.scheme.equals("https", true) || parsed.scheme.equals("http", true)) { "Поддерживаются только HTTP и HTTPS" }
        var connection: HttpURLConnection? = null
        var currentUrl = parsed.toURL()
        for (redirect in 0..5) {
            connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "BoxControl/1.0")
                connect()
            }
            val code = connection!!.responseCode
            if (code in 300..399) {
                val location = connection!!.getHeaderField("Location") ?: error("Сервер вернул перенаправление без адреса")
                connection!!.disconnect()
                if (redirect == 5) error("Слишком много перенаправлений")
                currentUrl = URL(currentUrl, location)
                require(currentUrl.protocol == "https" || currentUrl.protocol == "http") { "Недопустимая схема перенаправления" }
            } else {
                if (code !in 200..299) error("HTTP $code: ${connection!!.responseMessage}")
                break
            }
        }
        val http = requireNotNull(connection)
        val total = http.contentLengthLong
        var completed = false
        try {
            app.container.sessions.operation("Загрузка по URL") { adb ->
                val parent = remotePath.substringBeforeLast('/').ifBlank { "/" }
                val free = AdbCommands(adb).availableBytes(parent)
                if (total > 0 && free >= 0 && total > free) error("На приставке недостаточно места: нужно ${bytes(total)}, доступно ${bytes(free)}")
                val started = System.nanoTime()
                val partial = "$remotePath.$jobId.boxcontrol-partial"
                AdbSyncClient(adb).push(http.inputStream.buffered(), partial, total) { current, length ->
                    updateProgress(jobId, remotePath.substringAfterLast('/'), current, length, started)
                }
                AdbCommands(adb).rename(partial, remotePath)
                completed = true
            }
        } finally {
            http.disconnect()
            if (!completed) cleanupRemote("$remotePath.$jobId.boxcontrol-partial", false)
        }
    }

    private suspend fun cleanupRemote(path: String, recursive: Boolean) = withContext(NonCancellable) {
        runCatching { AdbCommands(app.container.sessions.requireConnection()).delete(path, recursive) }
    }

    private fun updateProgress(jobId: Int, name: String, current: Long, total: Long, startedNanos: Long) {
        val elapsed = (System.nanoTime() - startedNanos).coerceAtLeast(1) / 1_000_000_000.0
        val speed = current / elapsed
        val percent = if (total > 0) (current * 100 / total).toInt().coerceIn(0, 100) else 0
        val eta = if (total > current && speed > 0) ((total - current) / speed).toLong() else 0
        val detail = "${bytes(current)}${if (total > 0) " / ${bytes(total)}" else ""} · ${bytes(speed.toLong())}/с${if (eta > 0) " · ~${eta}с" else ""}"
        notifications.notify(jobId, notification(jobId, name, detail, percent, 100, total <= 0))
    }

    private fun notification(
        jobId: Int,
        title: String,
        text: String,
        progress: Int,
        max: Int,
        indeterminate: Boolean,
        done: Boolean = false,
        failed: Boolean = false,
    ): Notification {
        val cancel = PendingIntent.getService(
            this,
            jobId,
            Intent(this, TransferService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_JOB_ID, jobId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(!done && !failed)
            .setProgress(max, progress, indeterminate)
            .apply { if (!done && !failed) addAction(android.R.drawable.ic_menu_close_clear_cancel, "Отмена", cancel) }
            .build()
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0) ?: "file"
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    private fun safeFileName(value: String): String {
        val name = value.replace(Regex("[\\u0000-\\u001F/\\\\]"), "_").trim().take(240)
        require(name.isNotBlank() && name != "." && name != "..") { "Некорректное имя файла" }
        return name
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val CHANNEL_ID = "box_control_transfers"
        private const val ACTION_UPLOAD = "io.github.antm13.boxcontrol.UPLOAD"
        private const val ACTION_DOWNLOAD = "io.github.antm13.boxcontrol.DOWNLOAD"
        private const val ACTION_CANCEL = "io.github.antm13.boxcontrol.CANCEL_TRANSFER"
        private const val ACTION_UPLOAD_TREE = "io.github.antm13.boxcontrol.UPLOAD_TREE"
        private const val ACTION_DOWNLOAD_TREE = "io.github.antm13.boxcontrol.DOWNLOAD_TREE"
        private const val ACTION_SCREEN_RECORD = "io.github.antm13.boxcontrol.SCREEN_RECORD"
        private const val ACTION_URL_UPLOAD = "io.github.antm13.boxcontrol.URL_UPLOAD"
        private const val EXTRA_JOB_ID = "job_id"
        private const val EXTRA_DEVICE_ID = "device_id"
        private const val EXTRA_URI = "uri"
        private const val EXTRA_REMOTE_PATH = "remote_path"
        private const val EXTRA_SIZE = "size"
        private const val EXTRA_DURATION = "duration"
        private const val EXTRA_URL = "url"

        fun uploadIntent(context: Context, deviceId: Long, uri: Uri, destinationDir: String) =
            Intent(context, TransferService::class.java).setAction(ACTION_UPLOAD)
                .putExtra(EXTRA_DEVICE_ID, deviceId).putExtra(EXTRA_URI, uri.toString())
                .putExtra(EXTRA_REMOTE_PATH, destinationDir)

        fun downloadIntent(context: Context, deviceId: Long, uri: Uri, remotePath: String, size: Long) =
            Intent(context, TransferService::class.java).setAction(ACTION_DOWNLOAD)
                .putExtra(EXTRA_DEVICE_ID, deviceId).putExtra(EXTRA_URI, uri.toString())
                .putExtra(EXTRA_REMOTE_PATH, remotePath).putExtra(EXTRA_SIZE, size)

        fun uploadTreeIntent(context: Context, deviceId: Long, uri: Uri, destinationDir: String) =
            Intent(context, TransferService::class.java).setAction(ACTION_UPLOAD_TREE)
                .putExtra(EXTRA_DEVICE_ID, deviceId).putExtra(EXTRA_URI, uri.toString())
                .putExtra(EXTRA_REMOTE_PATH, destinationDir)

        fun downloadTreeIntent(context: Context, deviceId: Long, uri: Uri, remotePath: String) =
            Intent(context, TransferService::class.java).setAction(ACTION_DOWNLOAD_TREE)
                .putExtra(EXTRA_DEVICE_ID, deviceId).putExtra(EXTRA_URI, uri.toString())
                .putExtra(EXTRA_REMOTE_PATH, remotePath)

        fun screenRecordIntent(context: Context, deviceId: Long, uri: Uri, durationSeconds: Int) =
            Intent(context, TransferService::class.java).setAction(ACTION_SCREEN_RECORD)
                .putExtra(EXTRA_DEVICE_ID, deviceId).putExtra(EXTRA_URI, uri.toString())
                .putExtra(EXTRA_REMOTE_PATH, "/data/local/tmp")
                .putExtra(EXTRA_DURATION, durationSeconds.coerceIn(1, 180))

        fun urlUploadIntent(context: Context, deviceId: Long, url: String, remotePath: String) =
            Intent(context, TransferService::class.java).setAction(ACTION_URL_UPLOAD)
                .putExtra(EXTRA_DEVICE_ID, deviceId).putExtra(EXTRA_URI, Uri.EMPTY.toString())
                .putExtra(EXTRA_REMOTE_PATH, remotePath).putExtra(EXTRA_URL, url)

        private fun bytes(value: Long): String = when {
            value >= 1L shl 30 -> "%.1f ГБ".format(value.toDouble() / (1L shl 30))
            value >= 1L shl 20 -> "%.1f МБ".format(value.toDouble() / (1L shl 20))
            value >= 1L shl 10 -> "%.1f КБ".format(value.toDouble() / (1L shl 10))
            else -> "$value Б"
        }
    }
}

internal fun transferFailureHistoryDetail(error: Throwable): String =
    "Ошибка передачи (${error.javaClass.simpleName})"
