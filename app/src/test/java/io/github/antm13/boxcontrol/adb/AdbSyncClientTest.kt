package io.github.antm13.boxcontrol.adb

import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbSyncClientTest {
    @Test
    fun `push fails instead of emitting an empty Sync block`() {
        val connection = SyncConnection()

        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                AdbSyncClient(connection).push(
                    input = object : InputStream() {
                        override fun read(): Int = 0
                        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
                    },
                    remotePath = "/sdcard/file.bin",
                    totalBytes = -1,
                )
            }
        }

        assertTrue(connection.stream.closed)
    }

    private class SyncConnection : BoxAdbConnection {
        val stream = SyncStream()
        override val isConnected = true

        override suspend fun open(service: String): BoxAdbStream = stream
        override fun close() = Unit
    }

    private class SyncStream : BoxAdbStream {
        var closed = false
            private set

        override suspend fun write(data: ByteArray) = Unit
        override suspend fun read(): ByteArray? = null
        override fun close() {
            closed = true
        }
    }
}
