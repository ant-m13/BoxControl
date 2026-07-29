package io.github.antm13.boxcontrol.network

import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkDeviceScannerTest {
    @Test
    fun scansLocal24WithoutNetworkBroadcastOrSelf() {
        val candidates = ipv4ScanCandidates(ipv4("192.168.50.42"), 24)

        assertEquals(253, candidates.size)
        assertFalse("192.168.50.0" in candidates)
        assertFalse("192.168.50.42" in candidates)
        assertFalse("192.168.50.255" in candidates)
        assertTrue("192.168.50.1" in candidates)
    }

    @Test
    fun capsLargeNetworksToPhones24() {
        val candidates = ipv4ScanCandidates(ipv4("10.20.30.40"), 16)

        assertTrue(candidates.all { it.startsWith("10.20.30.") })
        assertEquals(253, candidates.size)
    }

    @Test
    fun scansPeerIn30Network() {
        assertEquals(listOf("192.168.1.2"), ipv4ScanCandidates(ipv4("192.168.1.1"), 30))
    }

    private fun ipv4(value: String): Inet4Address = InetAddress.getByName(value) as Inet4Address
}
