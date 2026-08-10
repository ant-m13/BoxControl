package io.github.antm13.boxcontrol.adb

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbCommandsTest {
    @Test
    fun `screenshot collects PNG chunks without boxing every byte`() = runBlocking {
        val png = pngHeader(width = 1920, height = 1080)
        val connection = ScreenshotConnection(listOf(png.copyOfRange(0, 5), png.copyOfRange(5, png.size)))

        val result = AdbCommands(connection).screenshot()

        assertArrayEquals(png, result)
        assertEquals("exec:screencap -p", connection.openedService)
        assertTrue(connection.stream.closed)
    }

    @Test(expected = AdbException.Protocol::class)
    fun `screenshot rejects a non PNG response`() = runBlocking<Unit> {
        AdbCommands(ScreenshotConnection(listOf("not an image".toByteArray()))).screenshot()
    }

    @Test(expected = AdbException.Protocol::class)
    fun `screenshot rejects images that would exhaust device memory`() = runBlocking<Unit> {
        AdbCommands(ScreenshotConnection(listOf(pngHeader(width = 5_000, height = 5_000)))).screenshot()
    }

    private fun pngHeader(width: Int, height: Int): ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a,
        0, 0, 0, 13, 'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
        (width ushr 24).toByte(), (width ushr 16).toByte(), (width ushr 8).toByte(), width.toByte(),
        (height ushr 24).toByte(), (height ushr 16).toByte(), (height ushr 8).toByte(), height.toByte(),
    )

    private class ScreenshotConnection(chunks: List<ByteArray>) : BoxAdbConnection {
        val stream = ScreenshotStream(chunks)
        var openedService: String? = null
        override val isConnected = true
        override suspend fun open(service: String): BoxAdbStream {
            openedService = service
            return stream
        }
        override fun close() = Unit
    }

    private class ScreenshotStream(private val chunks: List<ByteArray>) : BoxAdbStream {
        private var index = 0
        var closed = false
            private set

        override suspend fun write(data: ByteArray) = Unit
        override suspend fun read(): ByteArray? = chunks.getOrNull(index++)
        override fun close() {
            closed = true
        }
    }
}
