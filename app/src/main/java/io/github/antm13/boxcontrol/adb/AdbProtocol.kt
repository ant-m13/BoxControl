package io.github.antm13.boxcontrol.adb

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object AdbProtocol {
    const val VERSION = 0x01000001
    const val MAX_PAYLOAD = 256 * 1024

    val A_CNXN = command("CNXN")
    val A_AUTH = command("AUTH")
    val A_OPEN = command("OPEN")
    val A_OKAY = command("OKAY")
    val A_CLSE = command("CLSE")
    val A_WRTE = command("WRTE")

    const val AUTH_TOKEN = 1
    const val AUTH_SIGNATURE = 2
    const val AUTH_RSAPUBLICKEY = 3

    fun command(value: String): Int {
        require(value.length == 4)
        return value[0].code or (value[1].code shl 8) or
            (value[2].code shl 16) or (value[3].code shl 24)
    }

    fun write(output: OutputStream, packet: AdbPacket) {
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(packet.command)
            .putInt(packet.arg0)
            .putInt(packet.arg1)
            .putInt(packet.data.size)
            .putInt(packet.data.sumOf { it.toInt() and 0xff })
            .putInt(packet.command xor -1)
            .array()
        output.write(header)
        if (packet.data.isNotEmpty()) output.write(packet.data)
        output.flush()
    }

    fun read(input: InputStream): AdbPacket {
        val header = input.readExactly(24)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val length = buffer.int
        val checksum = buffer.int
        val magic = buffer.int
        if (magic != command xor -1) throw AdbException.Protocol("повреждён заголовок")
        if (length !in 0..MAX_PAYLOAD) throw AdbException.Protocol("недопустимый размер $length")
        val data = input.readExactly(length)
        // Protocol version 0x01000001 lets a peer omit this checksum and send zero.
        // Legacy peers still provide a checksum, so keep validating non-zero values.
        if (checksum != 0 && data.sumOf { it.toInt() and 0xff } != checksum) {
            throw AdbException.Protocol("неверная контрольная сумма")
        }
        return AdbPacket(command, arg0, arg1, data)
    }

    private fun InputStream.readExactly(length: Int): ByteArray {
        val result = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val count = read(result, offset, length - offset)
            if (count < 0) throw EOFException("ADB socket closed")
            if (count == 0) throw EOFException("ADB socket returned an empty read")
            offset += count
        }
        return result
    }
}

internal data class AdbPacket(
    val command: Int,
    val arg0: Int,
    val arg1: Int,
    val data: ByteArray = ByteArray(0),
)
