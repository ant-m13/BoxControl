package io.github.antm13.boxcontrol.adb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream

class AdbProtocolTest {
    @Test
    fun `packet survives wire round trip`() {
        val original = AdbPacket(AdbProtocol.A_WRTE, 17, 42, byteArrayOf(0, 1, 2, 127, -1))
        val wire = ByteArrayOutputStream().also { AdbProtocol.write(it, original) }.toByteArray()

        val decoded = AdbProtocol.read(ByteArrayInputStream(wire))

        assertEquals(original.command, decoded.command)
        assertEquals(17, decoded.arg0)
        assertEquals(42, decoded.arg1)
        assertArrayEquals(original.data, decoded.data)
    }

    @Test
    fun `command uses ADB little endian representation`() {
        assertEquals(0x4e584e43, AdbProtocol.command("CNXN"))
        assertEquals(0x45545257, AdbProtocol.command("WRTE"))
    }

    @Test
    fun `corrupted checksum is rejected`() {
        val wire = ByteArrayOutputStream().also {
            AdbProtocol.write(it, AdbPacket(AdbProtocol.A_WRTE, 1, 1, byteArrayOf(10, 20)))
        }.toByteArray()
        wire[wire.lastIndex] = 99

        assertThrows(AdbException.Protocol::class.java) {
            AdbProtocol.read(ByteArrayInputStream(wire))
        }
    }

    @Test
    fun `zero checksum from modern ADB peer is accepted`() {
        val original = AdbPacket(
            AdbProtocol.A_AUTH,
            AdbProtocol.AUTH_TOKEN,
            0,
            byteArrayOf(10, 20),
        )
        val wire = ByteArrayOutputStream().also { AdbProtocol.write(it, original) }.toByteArray()
        repeat(Int.SIZE_BYTES) { wire[16 + it] = 0 }

        val decoded = AdbProtocol.read(ByteArrayInputStream(wire))

        assertEquals(original.command, decoded.command)
        assertArrayEquals(original.data, decoded.data)
    }

    @Test
    fun `empty InputStream reads cannot spin forever`() {
        val input = object : InputStream() {
            override fun read(): Int = -1
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
        }

        assertThrows(EOFException::class.java) {
            AdbProtocol.read(input)
        }
    }

    @Test
    fun `outgoing payload respects the peer limit`() {
        assertEquals(4_096, negotiatedPayload(4_096))
        assertEquals(AdbProtocol.MAX_PAYLOAD, negotiatedPayload(AdbProtocol.MAX_PAYLOAD * 2))
        assertThrows(AdbException.Protocol::class.java) { negotiatedPayload(0) }
    }
}
