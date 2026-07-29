package io.github.antm13.boxcontrol.adb

import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.concurrent.TimeUnit
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import kotlinx.coroutines.CancellationException

class WirelessAdbManager(private val keys: AdbKeyStore) : AbsAdbConnectionManager() {
    init {
        setApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
        setTimeout(5, TimeUnit.SECONDS)
        setThrowOnUnauthorised(true)
    }

    override fun getPrivateKey(): PrivateKey = keys.privateKey()
    override fun getCertificate(): Certificate = keys.certificate()
    override fun getDeviceName(): String = "Box Control"

    suspend fun pairDevice(host: String, port: Int, code: String): Boolean = withContext(Dispatchers.IO) {
        require(port in 1..65535) { "Некорректный порт сопряжения" }
        require(code.matches(Regex("^[0-9]{6}$"))) { "Код должен содержать 6 цифр" }
        pair(host, port, code)
    }
}

class WirelessAdbConnection private constructor(
    private val manager: WirelessAdbManager,
) : BoxAdbConnection {
    override val isConnected: Boolean get() = manager.isConnected

    override suspend fun open(service: String): BoxAdbStream = withContext(Dispatchers.IO) {
        WirelessAdbStream(manager.openStream(service))
    }

    override fun close() {
        runCatching { manager.disconnect() }
    }

    companion object {
        suspend fun connect(host: String, port: Int, keys: AdbKeyStore, attempt: ConnectionAttempt? = null): WirelessAdbConnection =
            withContext(Dispatchers.IO) {
                val manager = WirelessAdbManager(keys)
                val disconnect = { runCatching { manager.disconnect() }; Unit }
                attempt?.attach(disconnect)
                try {
                    attempt?.ensureActive()
                    if (!manager.connect(host, port)) throw IOException("Не удалось установить TLS ADB-соединение")
                    WirelessAdbConnection(manager)
                } catch (error: AdbPairingRequiredException) {
                    attempt?.ensureActive()
                    throw AdbException.PairingRequired(error)
                } catch (error: AdbAuthenticationFailedException) {
                    attempt?.ensureActive()
                    throw AdbException.PairingRequired(error)
                } catch (error: NoRouteToHostException) {
                    attempt?.ensureActive()
                    throw AdbException.HostUnreachable(error)
                } catch (error: UnknownHostException) {
                    attempt?.ensureActive()
                    throw AdbException.HostUnreachable(error)
                } catch (error: SocketTimeoutException) {
                    attempt?.ensureActive()
                    throw AdbException.HostUnreachable(error)
                } catch (error: ConnectException) {
                    attempt?.ensureActive()
                    throw AdbException.PortClosed(error)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    attempt?.ensureActive()
                    throw error
                }
            }
    }
}

private class WirelessAdbStream(
    private val stream: io.github.muntashirakon.adb.AdbStream,
) : BoxAdbStream {
    private val input = stream.openInputStream()
    private val output = stream.openOutputStream()

    override suspend fun write(data: ByteArray) = withContext(Dispatchers.IO) {
        output.write(data)
        output.flush()
    }

    override suspend fun read(): ByteArray? = withContext(Dispatchers.IO) {
        val buffer = ByteArray(64 * 1024)
        try {
            val count = input.read(buffer)
            if (count < 0) null else buffer.copyOf(count)
        } catch (error: IOException) {
            if (stream.isClosed) null else throw error
        }
    }

    override fun close() {
        runCatching { stream.close() }
    }
}
