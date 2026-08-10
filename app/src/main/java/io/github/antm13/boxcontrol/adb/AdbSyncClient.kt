package io.github.antm13.boxcontrol.adb

import io.github.antm13.boxcontrol.data.RemoteFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AdbSyncClient(private val connection: BoxAdbConnection) {
    suspend fun list(path: String): List<RemoteFile> {
        validateRawPath(path)
        val stream = connection.open("sync:")
        val reader = SyncReader(stream)
        return try {
            stream.write(request("LIST", path.toByteArray()))
            buildList {
                while (true) {
                    when (val id = reader.id()) {
                        "DENT" -> {
                            val mode = reader.int()
                            val size = reader.int().toLong() and 0xffffffffL
                            val time = reader.int().toLong() and 0xffffffffL
                            val name = reader.bytes(reader.int()).toString(Charsets.UTF_8)
                            if (name != "." && name != "..") {
                                val child = if (path == "/") "/$name" else "${path.trimEnd('/')}/$name"
                                add(RemoteFile(name, child, mode, size, time))
                            }
                        }
                        "DONE" -> {
                            reader.bytes(12)
                            break
                        }
                        "FAIL" -> throw AdbException.Protocol(reader.bytes(reader.int()).toString(Charsets.UTF_8))
                        else -> throw AdbException.Protocol("неизвестный Sync-ответ $id")
                    }
                }
            }.sortedWith(compareByDescending<RemoteFile> { it.isDirectory }.thenBy { it.name.lowercase() })
        } finally {
            stream.close()
        }
    }

    suspend fun push(
        input: InputStream,
        remotePath: String,
        totalBytes: Long,
        mode: Int = 0x1A4,
        modifiedAtSeconds: Long = System.currentTimeMillis() / 1000,
        progress: (sent: Long, total: Long) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        validateRawPath(remotePath)
        val stream = connection.open("sync:")
        val reader = SyncReader(stream)
        try {
            stream.write(request("SEND", "$remotePath,$mode".toByteArray()))
            val buffer = ByteArray(64 * 1024)
            var sent = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                check(count > 0) { "Источник данных вернул пустое чтение" }
                stream.write(request("DATA", buffer.copyOf(count)))
                sent += count
                progress(sent, totalBytes)
            }
            stream.write(idAndInt("DONE", modifiedAtSeconds.toInt()))
            when (val id = reader.id()) {
                "OKAY" -> reader.int()
                "FAIL" -> throw AdbException.Protocol(reader.bytes(reader.int()).toString(Charsets.UTF_8))
                else -> throw AdbException.Protocol("ожидался OKAY, получен $id")
            }
        } finally {
            input.close()
            stream.close()
        }
    }

    suspend fun pull(
        remotePath: String,
        output: OutputStream,
        expectedBytes: Long = -1,
        progress: (received: Long, total: Long) -> Unit = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        validateRawPath(remotePath)
        val stream = connection.open("sync:")
        val reader = SyncReader(stream)
        var received = 0L
        try {
            stream.write(request("RECV", remotePath.toByteArray()))
            while (true) {
                when (val id = reader.id()) {
                    "DATA" -> {
                        val bytes = reader.bytes(reader.int())
                        output.write(bytes)
                        received += bytes.size
                        progress(received, expectedBytes)
                    }
                    "DONE" -> {
                        reader.int()
                        break
                    }
                    "FAIL" -> throw AdbException.Protocol(reader.bytes(reader.int()).toString(Charsets.UTF_8))
                    else -> throw AdbException.Protocol("неизвестный Sync-ответ $id")
                }
            }
            output.flush()
        } finally {
            output.close()
            stream.close()
        }
    }

    private fun validateRawPath(path: String) {
        require(path.startsWith('/')) { "Требуется абсолютный путь" }
        require(path.none { it == '\u0000' || it.code < 0x20 }) { "Недопустимый путь" }
        require(path.toByteArray().size <= 1024) { "Слишком длинный путь для ADB Sync" }
    }

    private fun request(id: String, data: ByteArray): ByteArray =
        ByteBuffer.allocate(8 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(id.toByteArray(Charsets.US_ASCII)).putInt(data.size).put(data).array()

    private fun idAndInt(id: String, value: Int): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .put(id.toByteArray(Charsets.US_ASCII)).putInt(value).array()
}

private class SyncReader(private val stream: BoxAdbStream) {
    private var pending = ByteArray(0)

    suspend fun id(): String = bytes(4).toString(Charsets.US_ASCII)

    suspend fun int(): Int = ByteBuffer.wrap(bytes(4)).order(ByteOrder.LITTLE_ENDIAN).int

    suspend fun bytes(count: Int): ByteArray {
        require(count >= 0 && count <= AdbProtocol.MAX_PAYLOAD * 4) { "Некорректный размер Sync-блока" }
        val output = ByteArrayOutputStream(count)
        if (pending.isNotEmpty()) {
            val take = minOf(count, pending.size)
            output.write(pending, 0, take)
            pending = pending.copyOfRange(take, pending.size)
        }
        while (output.size() < count) {
            val chunk = stream.read() ?: throw AdbException.ConnectionLost()
            val take = minOf(count - output.size(), chunk.size)
            output.write(chunk, 0, take)
            if (take < chunk.size) pending += chunk.copyOfRange(take, chunk.size)
        }
        return output.toByteArray()
    }
}
