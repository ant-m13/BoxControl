package io.github.antm13.boxcontrol.adb

import io.github.antm13.boxcontrol.data.BoxRepository
import io.github.antm13.boxcontrol.data.ConnectionStatus
import io.github.antm13.boxcontrol.data.ConnectionMode
import io.github.antm13.boxcontrol.data.DeviceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicLong

data class ActiveOperation(
    val id: Long,
    val name: String,
    val startedAt: Long = System.currentTimeMillis(),
)

private data class OperationHandle(val operation: ActiveOperation, val job: Job?)

class ConnectionAttempt {
    private val cancelled = AtomicBoolean(false)
    private val closeAction = AtomicReference<(() -> Unit)?>(null)

    fun attach(action: () -> Unit) {
        if (cancelled.get()) {
            action()
            throw CancellationException("Подключение отменено")
        }
        closeAction.set(action)
        if (cancelled.get() && closeAction.compareAndSet(action, null)) action()
    }

    fun cancel() {
        cancelled.set(true)
        closeAction.getAndSet(null)?.invoke()
    }

    fun ensureActive() {
        if (cancelled.get()) throw CancellationException("Подключение отменено")
    }
}

class AdbSessionManager(
    private val repository: BoxRepository,
    private val keys: AdbKeyStore,
) {
    private val mutex = Mutex()
    private val maintenanceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var connection: BoxAdbConnection? = null
    private val connectionAttempt = AtomicReference<ConnectionAttempt?>(null)
    private var keepAliveJob: Job? = null
    private val operationIds = AtomicLong(0)
    private val operations = linkedMapOf<Long, OperationHandle>()
    private val _status = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    private val _activeProfile = MutableStateFlow<DeviceProfile?>(null)
    private val _activeOperation = MutableStateFlow<ActiveOperation?>(null)

    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()
    val activeProfile: StateFlow<DeviceProfile?> = _activeProfile.asStateFlow()
    val activeOperation: StateFlow<ActiveOperation?> = _activeOperation.asStateFlow()

    suspend fun connect(profile: DeviceProfile) = mutex.withLock {
        val attempt = ConnectionAttempt()
        connectionAttempt.set(attempt)
        disconnectInternal()
        _activeProfile.value = profile
        _status.value = ConnectionStatus.CONNECTING
        try {
            connection = if (profile.connectionMode == ConnectionMode.WIRELESS_TLS.name) {
                connectWirelessWithRetry(profile.host, profile.port, attempt)
            } else {
                AdbConnection.connectWithRetry(profile.host, profile.port, keys, attempt) {
                    _status.value = ConnectionStatus.AUTHORIZATION_REQUIRED
                }
            }
            _status.value = ConnectionStatus.ONLINE
            repository.markConnected(profile)
            repository.log(profile.id, "Подключение", "${profile.host}:${profile.port}", true)
            startKeepAlive(requireNotNull(connection))
        } catch (cancelled: CancellationException) {
            disconnectInternal()
            throw cancelled
        } catch (error: Throwable) {
            val reported = error.asUserFacingAdbError()
            _status.value = when (reported) {
                is AdbException.HostUnreachable -> ConnectionStatus.UNREACHABLE
                is AdbException.PortClosed -> ConnectionStatus.WRONG_PORT
                else -> ConnectionStatus.ADB_ERROR
            }
            repository.log(profile.id, "Подключение", reported.message ?: reported.javaClass.simpleName, false)
            throw reported
        } finally {
            connectionAttempt.compareAndSet(attempt, null)
        }
    }

    fun cancelConnectionAttempt() {
        connectionAttempt.get()?.cancel()
    }

    suspend fun disconnect() = mutex.withLock { disconnectInternal() }

    suspend fun pair(profile: DeviceProfile, pairingPort: Int, code: String) = mutex.withLock {
        _status.value = ConnectionStatus.CONNECTING
        try {
            val success = WirelessAdbManager(keys).pairDevice(profile.host, pairingPort, code)
            if (!success) throw AdbException.Protocol("сопряжение отклонено")
            repository.saveDevice(profile.copy(connectionMode = ConnectionMode.WIRELESS_TLS.name, pairingPort = pairingPort))
            repository.log(profile.id, "Wireless pairing", "${profile.host}:$pairingPort", true)
            _status.value = ConnectionStatus.DISCONNECTED
        } catch (error: Throwable) {
            _status.value = ConnectionStatus.ADB_ERROR
            repository.log(profile.id, "Wireless pairing", error.message ?: "Ошибка", false)
            throw error
        }
    }

    private fun disconnectInternal() {
        keepAliveJob?.cancel()
        keepAliveJob = null
        connection?.close()
        connection = null
        _activeProfile.value = null
        _status.value = ConnectionStatus.DISCONNECTED
    }

    private fun startKeepAlive(connected: BoxAdbConnection) {
        keepAliveJob?.cancel()
        keepAliveJob = maintenanceScope.launch {
            while (isActive) {
                delay(KEEP_ALIVE_INTERVAL_MS)
                if (connection !== connected) return@launch
                if (synchronized(operations) { operations.isNotEmpty() }) continue
                try {
                    if (!connected.isConnected) throw AdbException.ConnectionLost()
                    connected.shell(":", KEEP_ALIVE_TIMEOUT_MS)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    if (connection === connected) {
                        val profile = _activeProfile.value
                        val reported = error.asUserFacingAdbError()
                        repository.log(profile?.id, "Поддержание подключения", reported.message ?: "Ошибка", false)
                        if (connection === connected) disconnectInternal()
                    }
                    return@launch
                }
            }
        }
    }

    private suspend fun connectWirelessWithRetry(host: String, port: Int, attempt: ConnectionAttempt): BoxAdbConnection {
        var last: Throwable? = null
        for (delayMs in listOf(0L, 1_000L, 2_000L, 5_000L)) {
            if (delayMs > 0) delay(delayMs)
            attempt.ensureActive()
            try {
                return WirelessAdbConnection.connect(host, port, keys, attempt)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                last = error
            }
        }
        throw last ?: AdbException.ConnectionLost()
    }

    fun requireConnection(): BoxAdbConnection = connection?.takeIf { it.isConnected }
        ?: throw AdbException.ConnectionLost()

    suspend fun <T> operation(name: String, block: suspend (BoxAdbConnection) -> T): T {
        val profile = _activeProfile.value
        val operation = ActiveOperation(operationIds.incrementAndGet(), name)
        val operationJob = currentCoroutineContext()[Job]
        synchronized(operations) {
            operations[operation.id] = OperationHandle(operation, operationJob)
            _activeOperation.value = operation
        }
        _status.value = ConnectionStatus.BUSY
        return try {
            withContext(Dispatchers.IO) { block(requireConnection()) }.also {
                repository.log(profile?.id, name, "Выполнено", true)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            val reported = error.asUserFacingAdbError()
            if (reported is AdbException.ConnectionLost) disconnectInternal()
            repository.log(profile?.id, name, reported.message ?: reported.javaClass.simpleName, false)
            throw reported
        } finally {
            val next = synchronized(operations) {
                operations.remove(operation.id)
                operations.values.lastOrNull()?.operation.also { _activeOperation.value = it }
            }
            if (_status.value == ConnectionStatus.BUSY) {
                _status.value = when {
                    next != null -> ConnectionStatus.BUSY
                    connection?.isConnected == true -> ConnectionStatus.ONLINE
                    else -> ConnectionStatus.DISCONNECTED
                }
            }
        }
    }

    fun cancelActiveOperation() {
        val handle = synchronized(operations) {
            _activeOperation.value?.id?.let(operations::get)
        } ?: return
        handle.job?.cancel(CancellationException("Операция отменена пользователем"))
    }

    private companion object {
        const val KEEP_ALIVE_INTERVAL_MS = 20_000L
        const val KEEP_ALIVE_TIMEOUT_MS = 10_000L
    }
}
