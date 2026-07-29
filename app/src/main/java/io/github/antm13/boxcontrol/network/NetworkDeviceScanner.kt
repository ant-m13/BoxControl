package io.github.antm13.boxcontrol.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class DiscoveredNetworkDevice(val host: String, val port: Int)

class NetworkDeviceScanner(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    suspend fun scan(port: Int): List<DiscoveredNetworkDevice> = coroutineScope {
        require(port in 1..65535) { "Порт должен быть от 1 до 65535" }
        val local = localAddress()
            ?: error("Подключитесь к локальной сети Wi-Fi или Ethernet")
        val candidates = ipv4ScanCandidates(local.address, local.prefixLength)
        val semaphore = Semaphore(32)
        candidates.map { host ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    if (hasOpenPort(host, port)) DiscoveredNetworkDevice(host, port) else null
                }
            }
        }.awaitAll().filterNotNull().sortedBy { addressToInt(it.host) }
    }

    private fun localAddress(): LocalAddress? {
        val active = connectivity.activeNetwork
        val networks = connectivity.allNetworks.sortedBy { network ->
            val capabilities = connectivity.getNetworkCapabilities(network)
            when {
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> 0
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> 1
                network == active -> 2
                else -> 3
            }
        }
        return networks.asSequence()
            .mapNotNull(connectivity::getLinkProperties)
            .flatMap { it.linkAddresses.asSequence() }
            .mapNotNull { link ->
                (link.address as? Inet4Address)
                    ?.takeIf { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?.let { LocalAddress(it, link.prefixLength) }
            }
            .firstOrNull()
    }

    private fun hasOpenPort(host: String, port: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), 450)
        }
    }.isSuccess

    private data class LocalAddress(val address: Inet4Address, val prefixLength: Int)
}

internal fun ipv4ScanCandidates(address: Inet4Address, prefixLength: Int): List<String> {
    require(prefixLength in 0..32)
    val scanPrefix = prefixLength.coerceAtLeast(24)
    val local = addressToInt(address.hostAddress ?: return emptyList())
    val mask = if (scanPrefix == 0) 0L else (0xffffffffL shl (32 - scanPrefix)) and 0xffffffffL
    val network = local and mask
    val broadcast = network or (mask xor 0xffffffffL)
    if (broadcast - network <= 1) return emptyList()
    return ((network + 1) until broadcast)
        .filter { it != local }
        .map(::intToAddress)
}

private fun addressToInt(address: String): Long {
    val parts = address.split('.')
    if (parts.size != 4) return Long.MAX_VALUE
    return parts.fold(0L) { value, part -> (value shl 8) or (part.toLongOrNull() ?: 0L) }
}

private fun intToAddress(value: Long): String = listOf(24, 16, 8, 0)
    .joinToString(".") { shift -> ((value shr shift) and 0xff).toString() }
