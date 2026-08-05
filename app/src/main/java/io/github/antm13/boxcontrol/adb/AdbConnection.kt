package io.github.antm13.boxcontrol.adb

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class AdbConnection private constructor(
    private val socket: Socket,
    private val scope: CoroutineScope,
    internal val maxPayload: Int,
) : BoxAdbConnection {
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()
    private val writeMutex = Mutex()
    private val streams = ConcurrentHashMap<Int, AdbStream>()
    private val nextLocalId = AtomicInteger(1)
    private var readerJob: Job? = null

    override val isConnected: Boolean get() = socket.isConnected && !socket.isClosed

    private fun startReader() {
        readerJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && !socket.isClosed) {
                    val packet = AdbProtocol.read(input)
                    streams[packet.arg1]?.incoming?.send(packet)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                streams.values.forEach { it.incoming.close(error) }
                runCatching { socket.close() }
            }
        }
    }

    internal suspend fun send(packet: AdbPacket) = writeMutex.withLock {
        withContext(Dispatchers.IO) { AdbProtocol.write(output, packet) }
    }

    internal fun forget(localId: Int) {
        streams.remove(localId)
    }

    internal fun closeStream(localId: Int, remoteId: Int) {
        streams.remove(localId)
        if (!socket.isClosed && remoteId != 0) {
            scope.launch { runCatching { send(AdbPacket(AdbProtocol.A_CLSE, localId, remoteId)) } }
        }
    }

    override suspend fun open(service: String): AdbStream {
        check(isConnected) { "ADB connection is closed" }
        val localId = nextLocalId.getAndIncrement()
        val stream = AdbStream(this, localId)
        streams[localId] = stream
        val destination = (service + "\u0000").toByteArray(StandardCharsets.UTF_8)
        send(AdbPacket(AdbProtocol.A_OPEN, localId, 0, destination))
        return try {
            val response = withTimeout(COMMAND_TIMEOUT) { stream.incoming.receive() }
            when (response.command) {
                AdbProtocol.A_OKAY -> {
                    if (response.arg0 == 0) throw AdbException.Protocol("поток $service вернул пустой remote id")
                    stream.apply { remoteId = response.arg0 }
                }
                AdbProtocol.A_CLSE -> throw AdbException.Unsupported(service)
                else -> throw AdbException.Protocol("ожидался OKAY для $service")
            }
        } catch (error: Throwable) {
            streams.remove(localId)
            throw error
        }
    }

    override suspend fun shell(command: String, timeoutMs: Long): String {
        val stream = open("shell:$command")
        return try {
            withTimeout(timeoutMs) {
                val output = ArrayList<Byte>()
                while (true) {
                    val chunk = stream.read() ?: break
                    chunk.forEach(output::add)
                }
                output.toByteArray().toString(Charsets.UTF_8).trimEnd()
            }
        } finally {
            stream.close()
        }
    }

    override fun close() {
        readerJob?.cancel()
        streams.values.forEach { it.incoming.close() }
        streams.clear()
        runCatching { socket.close() }
        scope.coroutineContext[Job]?.cancel()
    }

    companion object {
        private const val CONNECT_TIMEOUT = 5_000
        private const val AUTH_TIMEOUT = 60_000L
        const val COMMAND_TIMEOUT = 30_000L

        suspend fun connect(
            host: String,
            port: Int,
            keys: AdbKeyStore,
            attempt: ConnectionAttempt? = null,
            onAuthorizationRequired: () -> Unit = {},
        ): AdbConnection = withContext(Dispatchers.IO) {
            val socket = Socket()
            val closeSocket = { runCatching { socket.close() }; Unit }
            attempt?.attach(closeSocket)
            try {
                attempt?.ensureActive()
                socket.tcpNoDelay = true
                socket.keepAlive = true
                socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT)
            } catch (cancelled: CancellationException) {
                socket.close()
                throw cancelled
            } catch (error: NoRouteToHostException) {
                socket.close()
                attempt?.ensureActive()
                throw AdbException.HostUnreachable(error)
            } catch (error: UnknownHostException) {
                socket.close()
                attempt?.ensureActive()
                throw AdbException.HostUnreachable(error)
            } catch (error: SocketTimeoutException) {
                socket.close()
                attempt?.ensureActive()
                throw AdbException.HostUnreachable(error)
            } catch (error: ConnectException) {
                socket.close()
                attempt?.ensureActive()
                throw AdbException.PortClosed(error)
            } catch (error: Throwable) {
                socket.close()
                attempt?.ensureActive()
                throw error
            }

            try {
                val identity = "host::features=shell_v2,cmd,stat_v2,ls_v2\u0000".toByteArray()
                AdbProtocol.write(
                    socket.getOutputStream(),
                    AdbPacket(AdbProtocol.A_CNXN, AdbProtocol.VERSION, AdbProtocol.MAX_PAYLOAD, identity)
                )

                var response = AdbProtocol.read(socket.getInputStream())
                if (response.command == AdbProtocol.A_AUTH && response.arg0 == AdbProtocol.AUTH_TOKEN) {
                    AdbProtocol.write(
                        socket.getOutputStream(),
                        AdbPacket(AdbProtocol.A_AUTH, AdbProtocol.AUTH_SIGNATURE, 0, keys.signAdbToken(response.data))
                    )
                    response = AdbProtocol.read(socket.getInputStream())
                    if (response.command == AdbProtocol.A_AUTH) {
                        onAuthorizationRequired()
                        AdbProtocol.write(
                            socket.getOutputStream(),
                            AdbPacket(AdbProtocol.A_AUTH, AdbProtocol.AUTH_RSAPUBLICKEY, 0, keys.adbPublicKey())
                        )
                        socket.soTimeout = AUTH_TIMEOUT.toInt()
                        response = try {
                            AdbProtocol.read(socket.getInputStream())
                        } catch (_: SocketTimeoutException) {
                            throw AdbException.AuthorizationTimeout()
                        } finally {
                            socket.soTimeout = 0
                        }
                    }
                }
                if (response.command != AdbProtocol.A_CNXN) {
                    throw AdbException.Protocol("приставка не завершила рукопожатие")
                }

                val maxPayload = negotiatedPayload(response.arg1)
                AdbConnection(socket, CoroutineScope(SupervisorJob() + Dispatchers.IO), maxPayload).also { it.startReader() }
            } catch (error: Throwable) {
                socket.close()
                attempt?.ensureActive()
                throw error
            }
        }

        suspend fun connectWithRetry(
            host: String,
            port: Int,
            keys: AdbKeyStore,
            attempt: ConnectionAttempt? = null,
            onAuthorizationRequired: () -> Unit,
        ): AdbConnection {
            var last: Throwable? = null
            for (delayMs in listOf(0L, 1_000L, 2_000L, 5_000L)) {
                if (delayMs > 0) delay(delayMs)
                attempt?.ensureActive()
                try {
                    return connect(host, port, keys, attempt, onAuthorizationRequired)
                } catch (error: AdbException.AuthorizationTimeout) {
                    throw error
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    last = error
                }
            }
            throw last ?: AdbException.ConnectionLost()
        }
    }
}

class AdbStream internal constructor(
    private val connection: AdbConnection,
    val localId: Int,
) : BoxAdbStream {
    internal val incoming = Channel<AdbPacket>(capacity = 64)
    internal var remoteId: Int = 0
    @Volatile
    private var closed = false

    override suspend fun write(data: ByteArray) {
        check(!closed)
        var offset = 0
        while (offset < data.size) {
            val length = minOf(connection.maxPayload, data.size - offset)
            val part = if (offset == 0 && length == data.size) data else data.copyOfRange(offset, offset + length)
            connection.send(AdbPacket(AdbProtocol.A_WRTE, localId, remoteId, part))
            val reply = incoming.receive()
            if (reply.command != AdbProtocol.A_OKAY) throw AdbException.ConnectionLost()
            offset += length
        }
    }

    override suspend fun read(): ByteArray? {
        if (closed) return null
        while (true) {
            val received = incoming.receiveCatching()
            val packet = received.getOrNull()
            if (packet == null) {
                received.exceptionOrNull()?.let { throw it }
                return null
            }
            when (packet.command) {
                AdbProtocol.A_WRTE -> {
                    connection.send(AdbPacket(AdbProtocol.A_OKAY, localId, remoteId))
                    return packet.data
                }
                AdbProtocol.A_CLSE -> {
                    closed = true
                    connection.send(AdbPacket(AdbProtocol.A_CLSE, localId, remoteId))
                    connection.forget(localId)
                    return null
                }
            }
        }
    }

    override fun close() {
        if (!closed) {
            closed = true
            connection.closeStream(localId, remoteId)
            incoming.close()
        }
    }
}

internal fun negotiatedPayload(peerMaximum: Int): Int {
    if (peerMaximum <= 0) throw AdbException.Protocol("приставка объявила недопустимый размер ADB-кадра")
    return minOf(AdbProtocol.MAX_PAYLOAD, peerMaximum)
}
