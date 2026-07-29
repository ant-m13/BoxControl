package io.github.antm13.boxcontrol.adb

import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.io.ByteArrayOutputStream

interface BoxAdbConnection : Closeable {
    val isConnected: Boolean
    suspend fun open(service: String): BoxAdbStream

    suspend fun shell(command: String, timeoutMs: Long = AdbConnection.COMMAND_TIMEOUT): String {
        val stream = open("shell:$command")
        return try {
            withTimeout(timeoutMs) {
                val output = ByteArrayOutputStream()
                while (true) {
                    val chunk = stream.read() ?: break
                    output.write(chunk)
                }
                output.toByteArray().toString(Charsets.UTF_8).trimEnd()
            }
        } finally {
            stream.close()
        }
    }
}

interface BoxAdbStream : Closeable {
    suspend fun write(data: ByteArray)
    suspend fun read(): ByteArray?
}
