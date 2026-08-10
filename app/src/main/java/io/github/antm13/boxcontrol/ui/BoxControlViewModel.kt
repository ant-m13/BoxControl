@file:Suppress("SdCardPath")

package io.github.antm13.boxcontrol.ui

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.antm13.boxcontrol.BoxControlApplication
import io.github.antm13.boxcontrol.adb.AdbCommands
import io.github.antm13.boxcontrol.adb.AdbSyncClient
import io.github.antm13.boxcontrol.data.ConnectionStatus
import io.github.antm13.boxcontrol.data.DeviceProfile
import io.github.antm13.boxcontrol.data.DeviceSummary
import io.github.antm13.boxcontrol.data.DiagnosticReport
import io.github.antm13.boxcontrol.data.RemoteApp
import io.github.antm13.boxcontrol.data.RemoteFile
import io.github.antm13.boxcontrol.data.RuntimePermission
import io.github.antm13.boxcontrol.network.DiscoveredNetworkDevice
import io.github.antm13.boxcontrol.network.NetworkDeviceScanner
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetAddress

data class UiEvent(val message: String, val technicalDetails: String? = null)
data class NetworkScanState(
    val isScanning: Boolean = false,
    val devices: List<DiscoveredNetworkDevice> = emptyList(),
    val message: String? = null,
)

class BoxControlViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BoxControlApplication
    private val repository = app.container.repository
    private val preferences = application.getSharedPreferences("box_control_settings", 0)
    private val networkScanner = NetworkDeviceScanner(application)
    val sessions = app.container.sessions

    val devices = repository.observeDevices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val history = repository.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val status = sessions.status
    val activeProfile = sessions.activeProfile
    private val _connectionInProgress = MutableStateFlow(false)
    val connectionInProgress = _connectionInProgress.asStateFlow()
    private var connectionJob: Job? = null
    val activeOperation = sessions.activeOperation
    private val _networkScan = MutableStateFlow(NetworkScanState())
    val networkScan = _networkScan.asStateFlow()
    private var networkScanJob: Job? = null

    private val _summary = MutableStateFlow(DeviceSummary())
    val summary = _summary.asStateFlow()
    private var summaryRefreshJob: Job? = null
    private val _apps = MutableStateFlow<List<RemoteApp>>(emptyList())
    val apps = _apps.asStateFlow()
    private val _permissions = MutableStateFlow<List<RuntimePermission>>(emptyList())
    val permissions = _permissions.asStateFlow()
    private val _files = MutableStateFlow<List<RemoteFile>>(emptyList())
    val files = _files.asStateFlow()
    private val _path = MutableStateFlow("/sdcard")
    val path = _path.asStateFlow()
    private val _diagnostics = MutableStateFlow<DiagnosticReport?>(null)
    val diagnostics = _diagnostics.asStateFlow()
    private val _screenshot = MutableStateFlow<ByteArray?>(null)
    val screenshot = _screenshot.asStateFlow()
    private val _screenAutoRefresh = MutableStateFlow(false)
    val screenAutoRefresh = _screenAutoRefresh.asStateFlow()
    private var screenshotJob: Job? = null
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()
    private val _largeFileThresholdMb = MutableStateFlow(preferences.getInt("large_file_threshold_mb", 512))
    val largeFileThresholdMb = _largeFileThresholdMb.asStateFlow()
    private val _developerMode = MutableStateFlow(preferences.getBoolean("developer_mode", false))
    val developerMode = _developerMode.asStateFlow()
    private val _consoleOutput = MutableStateFlow<List<String>>(emptyList())
    val consoleOutput = _consoleOutput.asStateFlow()
    private val _keyFingerprint = MutableStateFlow("—")
    val keyFingerprint = _keyFingerprint.asStateFlow()

    fun saveDevice(
        id: Long,
        name: String,
        host: String,
        port: Int,
        mode: String = "CLASSIC_TCP",
        pairingPort: Int? = null,
        onSaved: () -> Unit = {},
    ) = viewModelScope.launch {
        runCatching {
            require(host.isNotBlank() && host.none(Char::isWhitespace)) { "Проверьте IP-адрес" }
            require(port in 1..65535) { "Порт должен быть от 1 до 65535" }
            val normalizedHost = host.trim()
            val resolvedName = name.trim().ifBlank { automaticDeviceName(normalizedHost) }
            val existing = if (id == 0L) null else repository.findDevice(id)
            repository.saveDevice(
                (existing ?: DeviceProfile(name = resolvedName, host = normalizedHost, port = port))
                    .copy(name = resolvedName, host = normalizedHost, port = port, connectionMode = mode, pairingPort = pairingPort)
            )
        }.onSuccess { onSaved() }.onFailure(::error)
    }

    private suspend fun automaticDeviceName(host: String): String = withContext(Dispatchers.IO) {
        val networkName = runCatching { InetAddress.getByName(host).canonicalHostName.trimEnd('.') }.getOrNull()
            ?.takeIf { it.isNotBlank() && !it.equals(host, ignoreCase = true) }
        networkName ?: "Устройство $host"
    }

    fun pairDevice(profile: DeviceProfile, pairingPort: Int, code: String) = viewModelScope.launch {
        runCatching { sessions.pair(profile, pairingPort, code) }
            .onSuccess { _events.emit(UiEvent("Сопряжение выполнено. Укажите рабочий TLS-порт и подключитесь.")) }
            .onFailure(::error)
    }

    fun deleteDevice(profile: DeviceProfile) = viewModelScope.launch {
        if (activeProfile.value?.id == profile.id) sessions.disconnect()
        repository.deleteDevice(profile)
    }

    fun connect(profile: DeviceProfile, onConnected: () -> Unit) {
        if (connectionJob?.isActive == true) return
        connectionJob = viewModelScope.launch {
            _connectionInProgress.value = true
            try {
                sessions.connect(profile)
                refreshSummary()
                onConnected()
            } catch (_: CancellationException) {
                // User-initiated cancellation is not an error.
            } catch (error: Throwable) {
                error(error)
            } finally {
                _connectionInProgress.value = false
                if (connectionJob === currentCoroutineContext()[Job]) connectionJob = null
            }
        }
    }

    fun cancelConnectionAttempt() {
        sessions.cancelConnectionAttempt()
        connectionJob?.cancel()
    }

    fun scanNetwork(port: Int) {
        if (networkScanJob?.isActive == true) return
        networkScanJob = viewModelScope.launch {
            _networkScan.value = NetworkScanState(isScanning = true)
            try {
                val devices = networkScanner.scan(port)
                _networkScan.value = NetworkScanState(
                    devices = devices,
                    message = if (devices.isEmpty()) "Устройства с открытым портом $port не найдены" else "Найдено: ${devices.size}",
                )
            } catch (cancelled: CancellationException) {
                _networkScan.value = NetworkScanState(message = "Сканирование отменено")
                throw cancelled
            } catch (error: Throwable) {
                _networkScan.value = NetworkScanState(message = error.message ?: "Не удалось просканировать сеть")
            } finally {
                if (networkScanJob === currentCoroutineContext()[Job]) networkScanJob = null
            }
        }
    }

    fun cancelNetworkScan() {
        networkScanJob?.cancel()
    }

    fun clearNetworkScan() {
        networkScanJob?.cancel()
        _networkScan.value = NetworkScanState()
    }

    fun cancelActiveOperation() = sessions.cancelActiveOperation()

    fun disconnect() = viewModelScope.launch { sessions.disconnect() }

    fun refreshSummary() {
        if (summaryRefreshJob?.isActive == true) return
        summaryRefreshJob = viewModelScope.launch {
            try {
                operation("Обновление сведений") { AdbCommands(it).summary() }
                    ?.let { _summary.value = it }
            } finally {
                if (summaryRefreshJob === currentCoroutineContext()[Job]) summaryRefreshJob = null
            }
        }
    }

    fun loadApps() = viewModelScope.launch {
        operation("Список приложений") { _apps.value = AdbCommands(it).packages() }
    }

    fun launchApp(packageName: String) = appAction("Запуск $packageName") { launch(packageName) }
    fun stopApp(packageName: String) = appAction("Остановка $packageName") { forceStop(packageName) }
    fun uninstallApp(packageName: String) = appAction("Удаление $packageName", reload = true) { uninstall(packageName) }
    fun setAppEnabled(packageName: String, enabled: Boolean) =
        appAction("${if (enabled) "Включение" else "Отключение"} $packageName", reload = true) {
            setEnabled(packageName, enabled)
        }
    fun clearAppData(packageName: String) = appAction("Очистка данных $packageName") { clearData(packageName) }
    fun clearAppCache(packageName: String) = appAction("Очистка кэша $packageName") { clearCache(packageName) }
    fun setPermission(packageName: String, permission: String, grant: Boolean) = viewModelScope.launch {
        val result = operation("${if (grant) "Выдача" else "Отзыв"} разрешения") {
            AdbCommands(it).grantPermission(packageName, permission, grant)
        }
        if (result != null) {
            _events.emit(UiEvent("Разрешение ${if (grant) "выдано" else "отозвано"}"))
            loadPermissions(packageName)
        }
    }

    fun loadPermissions(packageName: String) = viewModelScope.launch {
        operation("Список разрешений") { _permissions.value = AdbCommands(it).runtimePermissions(packageName) }
    }

    private fun appAction(name: String, reload: Boolean = false, block: suspend AdbCommands.() -> Any?) =
        viewModelScope.launch {
            val result = operation(name) { block(AdbCommands(it)) }
            if (result != null) {
                _events.emit(UiEvent("Готово"))
                if (reload) loadApps()
            }
        }

    fun installApk(uri: Uri, resolver: ContentResolver) = viewModelScope.launch {
        val result = operation("Установка APK") { connection ->
            val name = "boxcontrol_${System.currentTimeMillis()}.apk"
            val remote = "/data/local/tmp/$name"
            val size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            try {
                val input = requireNotNull(resolver.openInputStream(uri)) { "Не удалось открыть APK" }
                AdbSyncClient(connection).push(input, remote, size)
                val result = AdbCommands(connection).install(remote)
                if (!result.contains("Success", true)) error(result)
            } finally {
                runCatching { AdbCommands(connection).delete(remote, false) }
            }
        }
        if (result != null) {
            _events.emit(UiEvent("APK установлен"))
            loadApps()
        }
    }

    fun installSplitApks(uris: List<Uri>, resolver: ContentResolver) = viewModelScope.launch {
        if (uris.isEmpty()) return@launch
        val result = operation("Установка split APK") { connection ->
            val remoteFiles = mutableListOf<String>()
            try {
                uris.forEachIndexed { index, uri ->
                    val remote = "/data/local/tmp/boxcontrol_split_${System.currentTimeMillis()}_$index.apk"
                    val size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                    val input = requireNotNull(resolver.openInputStream(uri)) { "Не удалось открыть APK #${index + 1}" }
                    AdbSyncClient(connection).push(input, remote, size)
                    remoteFiles += remote
                }
                val output = AdbCommands(connection).installMultiple(remoteFiles)
                if (!output.contains("Success", true)) error(output)
            } finally {
                remoteFiles.forEach { runCatching { AdbCommands(connection).delete(it, false) } }
            }
        }
        if (result != null) {
            _events.emit(UiEvent("Split APK установлен"))
            loadApps()
        }
    }

    fun openPath(newPath: String) = viewModelScope.launch {
        _path.value = newPath
        loadFiles()
    }

    fun loadFiles() = viewModelScope.launch {
        operation("Список файлов") { _files.value = AdbSyncClient(it).list(_path.value) }
    }

    fun createFolder(name: String) = viewModelScope.launch {
        val invalid = runCatching {
            require(name.isNotBlank() && '/' !in name && '\u0000' !in name) { "Некорректное имя папки" }
        }.exceptionOrNull()
        if (invalid != null) {
            error(invalid)
            return@launch
        }
        if (operation("Создание папки") {
                AdbCommands(it).mkdir("${_path.value.trimEnd('/')}/$name")
            } != null
        ) loadFiles()
    }

    fun rename(item: RemoteFile, name: String) = viewModelScope.launch {
        val invalid = runCatching {
            require(name.isNotBlank() && '/' !in name && '\u0000' !in name) { "Некорректное имя" }
        }.exceptionOrNull()
        if (invalid != null) {
            error(invalid)
            return@launch
        }
        if (operation("Переименование") {
                AdbCommands(it).rename(item.path, "${_path.value.trimEnd('/')}/$name")
            } != null
        ) loadFiles()
    }

    fun copyRemote(item: RemoteFile, destination: String) = viewModelScope.launch {
        if (!destination.startsWith('/')) {
            error(IllegalArgumentException("Укажите абсолютный путь назначения"))
            return@launch
        }
        if (operation("Копирование ${item.name}") { AdbCommands(it).copy(item.path, destination) } != null) loadFiles()
    }

    fun moveRemote(item: RemoteFile, destination: String) = viewModelScope.launch {
        if (!destination.startsWith('/')) {
            error(IllegalArgumentException("Укажите абсолютный путь назначения"))
            return@launch
        }
        if (operation("Перемещение ${item.name}") { AdbCommands(it).rename(item.path, destination) } != null) loadFiles()
    }

    fun deleteRemote(item: RemoteFile) = viewModelScope.launch {
        if (operation("Удаление ${item.name}") { AdbCommands(it).delete(item.path, item.isDirectory) } != null) loadFiles()
    }

    fun pullFile(item: RemoteFile, uri: Uri, resolver: ContentResolver) = viewModelScope.launch {
        val result = operation("Скачивание ${item.name}") {
            val output = requireNotNull(resolver.openOutputStream(uri, "w")) { "Не удалось создать файл" }
            AdbSyncClient(it).pull(item.path, output, item.size)
        }
        if (result != null) _events.emit(UiEvent("Файл скачан"))
    }

    fun keyEvent(code: Int, longPress: Boolean = false) = viewModelScope.launch {
        operation("Кнопка пульта") { AdbCommands(it).keyEvent(code, longPress) }
    }

    fun inputText(text: String) = viewModelScope.launch {
        operation("Ввод текста") { AdbCommands(it).inputText(text) }
    }

    fun touchSwipe(x1: Int, y1: Int, x2: Int, y2: Int, duration: Int) = viewModelScope.launch {
        operation("Жест пульта") { AdbCommands(it).swipe(x1, y1, x2, y2, duration) }
    }

    fun touchTap(x: Int, y: Int) = viewModelScope.launch {
        operation("Касание пульта") { AdbCommands(it).tap(x, y) }
    }

    fun loadDiagnostics() = viewModelScope.launch {
        operation("Диагностика") { _diagnostics.value = AdbCommands(it).diagnostics() }
    }

    fun reboot() = viewModelScope.launch {
        if (operation("Перезагрузка") { AdbCommands(it).reboot() } != null) sessions.disconnect()
    }

    fun takeScreenshot() = viewModelScope.launch {
        operation("Снимок экрана") { AdbCommands(it).screenshot() }
            ?.let { _screenshot.value = it }
    }

    fun toggleScreenshotRefresh() {
        if (screenshotJob?.isActive == true) {
            screenshotJob?.cancel()
            screenshotJob = null
            _screenAutoRefresh.value = false
            return
        }
        _screenAutoRefresh.value = true
        screenshotJob = viewModelScope.launch {
            try {
                while (isActive) {
                    val image = operation("Обновление экрана") { AdbCommands(it).screenshot() } ?: break
                    _screenshot.value = image
                    delay(2_000)
                }
            } finally {
                _screenAutoRefresh.value = false
            }
        }
    }

    fun clearScreenshot() { _screenshot.value = null }
    fun clearHistory() = viewModelScope.launch { repository.clearHistory() }

    fun deleteKey() = viewModelScope.launch {
        runCatching {
            sessions.disconnect()
            withContext(Dispatchers.IO) {
                app.container.keyStore.delete()
                app.container.keyStore.fingerprint()
            }
        }.onSuccess { fingerprint ->
            _keyFingerprint.value = fingerprint
            _events.emit(UiEvent("ADB-ключ удалён, новый ключ создан"))
        }.onFailure(::error)
    }

    private fun readKeyFingerprint(): String =
        runCatching { app.container.keyStore.fingerprint() }.getOrDefault("—")

    fun loadKeyFingerprint() = viewModelScope.launch {
        _keyFingerprint.value = withContext(Dispatchers.IO) { readKeyFingerprint() }
    }

    fun setLargeFileThresholdMb(value: Int) {
        val safe = value.coerceIn(1, 100_000)
        preferences.edit { putInt("large_file_threshold_mb", safe) }
        _largeFileThresholdMb.value = safe
    }

    fun setDeveloperMode(enabled: Boolean) {
        preferences.edit { putBoolean("developer_mode", enabled) }
        _developerMode.value = enabled
        if (enabled) disconnect()
        if (!enabled) _consoleOutput.value = emptyList()
    }

    fun runDeveloperCommand(command: String) = viewModelScope.launch {
        if (!_developerMode.value || command.isBlank()) return@launch
        _consoleOutput.value += "$ ${command.take(500)}"
        val result = operation("Команда: ${command.take(60)}") { it.shell(command, 30_000) }
        if (result != null) _consoleOutput.value += result.take(40_000)
    }

    fun clearConsole() { _consoleOutput.value = emptyList() }

    private suspend fun <T> operation(name: String, block: suspend (io.github.antm13.boxcontrol.adb.BoxAdbConnection) -> T): T? =
        try {
            sessions.operation(name, block)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            error(error)
            null
        }

    private fun error(error: Throwable) {
        _events.tryEmit(UiEvent(error.message ?: "Неизвестная ошибка", error.stackTraceToString().take(20_000)))
    }
}
