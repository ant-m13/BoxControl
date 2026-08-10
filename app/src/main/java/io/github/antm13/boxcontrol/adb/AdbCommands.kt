@file:Suppress("SdCardPath")

package io.github.antm13.boxcontrol.adb

import io.github.antm13.boxcontrol.data.DeviceSummary
import io.github.antm13.boxcontrol.data.DiagnosticReport
import io.github.antm13.boxcontrol.data.RemoteApp
import io.github.antm13.boxcontrol.data.RuntimePermission
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream

class AdbCommands(private val connection: BoxAdbConnection) {
    suspend fun summary(): DeviceSummary = coroutineScope {
        val propsTask = async { properties() }
        val uptimeTask = async { connection.shell("cat /proc/uptime | cut -d' ' -f1") }
        val storageTask = async { connection.shell("df -h /data | tail -n 1") }
        val memoryTask = async { connection.shell("cat /proc/meminfo | head -n 3") }
        val currentTask = async { connection.shell("dumpsys activity activities | grep -m 1 mResumedActivity") }
        val props = propsTask.await()
        val uptime = uptimeTask.await()
        val storage = storageTask.await()
        val memory = memoryTask.await()
        val current = currentTask.await().substringAfter(" ", "—").trim()
        DeviceSummary(
            manufacturer = props["ro.product.manufacturer"].orEmpty().ifBlank { "—" },
            model = props["ro.product.model"].orEmpty().ifBlank { "—" },
            androidVersion = props["ro.build.version.release"].orEmpty().ifBlank { "—" },
            apiLevel = props["ro.build.version.sdk"].orEmpty().ifBlank { "—" },
            uptime = formatUptime(uptime.toDoubleOrNull()?.toLong()),
            storage = storage.ifBlank { "—" },
            memory = memory.ifBlank { "—" },
            currentApp = current,
        )
    }

    suspend fun packages(): List<RemoteApp> = coroutineScope {
        val userTask = async { parsePackageList(connection.shell("pm list packages -f -3"), false) }
        val systemTask = async { parsePackageList(connection.shell("pm list packages -f -s"), true) }
        val disabledTask = async { connection.shell("pm list packages -d") }
        val runningTask = async { connection.shell("ps -A -o NAME") }
        val versionsTask = async { connection.shell("dumpsys package packages | grep -E '^[[:space:]]*Package \\[|^[[:space:]]*versionName='") }
        val user = userTask.await()
        val system = systemTask.await()
        val disabled = disabledTask.await()
            .lineSequence().map { it.removePrefix("package:").trim() }.toSet()
        val running = runningTask.await()
            .lineSequence().map(String::trim).toSet()
        val versions = parseVersions(versionsTask.await())
        (user + system).distinctBy { it.packageName }.map {
            it.copy(
                version = versions[it.packageName] ?: "—",
                enabled = it.packageName !in disabled,
                running = it.packageName in running,
            )
        }.sortedBy { it.packageName.lowercase() }
    }

    suspend fun launch(packageName: String): String = checked(
        "monkey -p ${ShellSafety.packageName(packageName)} -c android.intent.category.LAUNCHER 1"
    ).also {
        if (it.contains("No activities found", true)) throw AdbException.Unsupported("у пакета нет запускаемой Activity")
    }

    suspend fun forceStop(packageName: String) =
        checked("am force-stop ${ShellSafety.packageName(packageName)}")

    suspend fun uninstall(packageName: String): String =
        checked("pm uninstall --user 0 ${ShellSafety.packageName(packageName)}", 120_000)

    suspend fun setEnabled(packageName: String, enabled: Boolean): String = checked(
        "pm ${if (enabled) "enable" else "disable-user --user 0"} ${ShellSafety.packageName(packageName)}"
    )

    suspend fun clearData(packageName: String): String =
        checked("pm clear ${ShellSafety.packageName(packageName)}")

    suspend fun install(remoteApk: String, replace: Boolean = true): String = checked(
        "pm install ${if (replace) "-r " else ""}${ShellSafety.path(remoteApk)}",
        180_000,
    )

    suspend fun installMultiple(remoteApks: List<String>, replace: Boolean = true): String {
        require(remoteApks.isNotEmpty())
        return checked(
            "pm install-multiple ${if (replace) "-r " else ""}${remoteApks.joinToString(" ") { ShellSafety.path(it) }}",
            300_000,
        )
    }

    suspend fun grantPermission(packageName: String, permission: String, grant: Boolean): String {
        val safePackage = ShellSafety.packageName(packageName)
        val safePermission = ShellSafety.packageName(permission)
        return checked("pm ${if (grant) "grant" else "revoke"} $safePackage $safePermission")
    }

    suspend fun runtimePermissions(packageName: String): List<RuntimePermission> {
        val output = connection.shell(
            "dumpsys package ${ShellSafety.packageName(packageName)} | grep -E '^[[:space:]]*[A-Za-z0-9_.]+: granted=(true|false)'"
        )
        val regex = Regex("^\\s*([A-Za-z0-9_.]+): granted=(true|false)")
        return output.lineSequence().mapNotNull { line ->
            val match = regex.find(line) ?: return@mapNotNull null
            RuntimePermission(match.groupValues[1], match.groupValues[2].toBoolean())
        }.distinctBy { it.name }.sortedBy { it.name }.toList()
    }

    suspend fun clearCache(packageName: String): String = checked(
        "pm clear --cache-only ${ShellSafety.packageName(packageName)}"
    )

    suspend fun mkdir(path: String): String = checked("mkdir -p -- ${ShellSafety.path(path)}")
    suspend fun rename(from: String, to: String): String =
        checked("mv -- ${ShellSafety.path(from)} ${ShellSafety.path(to)}")
    suspend fun copy(from: String, to: String): String =
        checked("cp -r -- ${ShellSafety.path(from)} ${ShellSafety.path(to)}")
    suspend fun delete(path: String, recursive: Boolean): String =
        checked("rm ${if (recursive) "-rf" else "-f"} -- ${ShellSafety.path(path)}")
    suspend fun touch(path: String): String = checked("touch -- ${ShellSafety.path(path)}")

    suspend fun availableBytes(path: String): Long = connection.shell(
        "df -Pk ${ShellSafety.path(path)} | tail -n 1 | awk '{print \\$4}'"
    ).trim().toLongOrNull()?.times(1024) ?: -1L

    suspend fun keyEvent(code: Int, longPress: Boolean = false): String {
        require(code in 0..300) { "Недопустимый keyevent" }
        return checked("input keyevent ${if (longPress) "--longpress " else ""}$code")
    }

    suspend fun inputText(text: String): String =
        checked("input text ${ShellSafety.text(text.replace(" ", "%s"))}")

    suspend fun tap(x: Int, y: Int): String {
        require(x >= 0 && y >= 0)
        return checked("input tap $x $y")
    }

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): String {
        require(listOf(x1, y1, x2, y2, durationMs).all { it >= 0 })
        return checked("input swipe $x1 $y1 $x2 $y2 ${durationMs.coerceIn(50, 5_000)}")
    }

    suspend fun screenshot(): ByteArray {
        // `exec-out` is a command implemented by the desktop adb client, not an
        // ADB service understood by adbd.  Open the underlying `exec` service
        // directly to keep the PNG stream binary-safe on device-to-device links.
        val stream = connection.open("exec:screencap -p")
        return try {
            withTimeout(SCREENSHOT_TIMEOUT_MS) {
                val output = ByteArrayOutputStream()
                while (true) {
                    val chunk = stream.read() ?: break
                    if (output.size().toLong() + chunk.size > MAX_SCREENSHOT_BYTES) {
                        throw AdbException.Protocol("скриншот превышает ${MAX_SCREENSHOT_BYTES / (1024 * 1024)} МБ")
                    }
                    output.write(chunk)
                }
                output.toByteArray()
            }.also { image ->
                val pixels = image.pngPixelsOrNull()
                    ?: throw AdbException.Protocol("приставка вернула некорректное PNG-изображение")
                if (pixels > MAX_SCREENSHOT_PIXELS) {
                    throw AdbException.Protocol("разрешение скриншота превышает безопасный предел")
                }
            }
        } finally {
            stream.close()
        }
    }

    suspend fun screenRecord(remotePath: String, seconds: Int): String {
        require(seconds in 1..180) { "Длительность записи должна быть от 1 до 180 секунд" }
        return checked(
            "screenrecord --time-limit $seconds ${ShellSafety.path(remotePath)}",
            (seconds + 30L) * 1_000,
        )
    }

    suspend fun diagnostics(): DiagnosticReport = DiagnosticReport(
        properties = properties().filterKeys { it in DIAGNOSTIC_PROPERTIES },
        display = connection.shell("wm size; wm density", 30_000),
        storage = connection.shell("df -h /data /sdcard", 30_000),
        memoryCpu = connection.shell("cat /proc/meminfo | head -n 8; echo; top -b -n 1 | head -n 15", 30_000),
        network = connection.shell("ip addr; echo; ip route", 30_000),
        processes = connection.shell("ps -A -o USER,PID,%CPU,%MEM,NAME | head -n 120", 30_000),
        logcat = connection.shell("logcat -d -t 200", 30_000).takeLast(40_000),
    )

    suspend fun reboot() = connection.shell("reboot")

    private suspend fun checked(command: String, timeoutMs: Long = AdbConnection.COMMAND_TIMEOUT): String {
        val marker = "__BOX_CONTROL_EXIT__"
        val output = connection.shell("$command; _bc_exit=\$?; echo $marker\$_bc_exit", timeoutMs)
        val markerIndex = output.lastIndexOf(marker)
        if (markerIndex < 0) throw AdbException.ConnectionLost()
        val body = output.substring(0, markerIndex).trimEnd()
        val exitCode = output.substring(markerIndex + marker.length).trim().lineSequence().firstOrNull()?.toIntOrNull()
            ?: throw AdbException.Protocol("не удалось получить код завершения")
        if (exitCode != 0) {
            if (body.contains("permission denied", true) || body.contains("not allowed", true)) {
                throw AdbException.PermissionDenied(body.ifBlank { "код $exitCode" })
            }
            if (body.contains("not found", true) || body.contains("unknown", true) || body.contains("unsupported", true)) {
                throw AdbException.Unsupported(body.ifBlank { "код $exitCode" })
            }
            throw AdbException.Protocol(body.ifBlank { "команда завершилась с кодом $exitCode" })
        }
        return body
    }

    private suspend fun properties(): Map<String, String> = connection.shell("getprop")
        .lineSequence()
        .mapNotNull { line ->
            val match = PROPERTY_PATTERN.matchEntire(line) ?: return@mapNotNull null
            match.groupValues[1] to match.groupValues[2]
        }.toMap()

    private fun parsePackageList(output: String, system: Boolean) = output.lineSequence().mapNotNull { line ->
        val value = line.removePrefix("package:")
        val separator = value.lastIndexOf('=')
        if (separator <= 0) return@mapNotNull null
        val path = value.substring(0, separator)
        val name = value.substring(separator + 1).trim()
        if (name.isBlank()) null else RemoteApp(packageName = name, apkPath = path, system = system)
    }.toList()

    private fun parseVersions(output: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var current: String? = null
        output.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("Package [")) {
                current = trimmed.substringAfter('[').substringBefore(']').takeIf { it.isNotBlank() }
            } else if (trimmed.startsWith("versionName=")) {
                val name = current
                if (name != null) result[name] = trimmed.substringAfter('=').ifBlank { "—" }
            }
        }
        return result
    }

    private fun formatUptime(seconds: Long?): String {
        if (seconds == null) return "—"
        val days = seconds / 86_400
        val hours = seconds % 86_400 / 3_600
        val minutes = seconds % 3_600 / 60
        return "${days}д ${hours}ч ${minutes}м"
    }

    private companion object {
        const val SCREENSHOT_TIMEOUT_MS = 30_000L
        const val MAX_SCREENSHOT_BYTES = 64L * 1024 * 1024
        const val MAX_SCREENSHOT_PIXELS = 12_000_000L
        val PROPERTY_PATTERN = Regex("^\\[([^]]+)]\\: \\[(.*)]$")
        val DIAGNOSTIC_PROPERTIES = setOf(
            "ro.product.manufacturer", "ro.product.model", "ro.build.version.release",
            "ro.build.version.sdk", "ro.serialno", "ro.build.fingerprint",
        )
    }
}

private fun ByteArray.pngPixelsOrNull(): Long? {
    if (size < 24 || !(
    this[0] == 0x89.toByte() &&
    this[1] == 0x50.toByte() &&
    this[2] == 0x4e.toByte() &&
    this[3] == 0x47.toByte() &&
    this[4] == 0x0d.toByte() &&
    this[5] == 0x0a.toByte() &&
    this[6] == 0x1a.toByte() &&
    this[7] == 0x0a.toByte() &&
    this[8] == 0.toByte() && this[9] == 0.toByte() && this[10] == 0.toByte() && this[11] == 13.toByte() &&
    this[12] == 'I'.code.toByte() && this[13] == 'H'.code.toByte() &&
    this[14] == 'D'.code.toByte() && this[15] == 'R'.code.toByte()
    )) {
        return null
    }
    fun unsignedInt(offset: Int): Long =
        ((this[offset].toLong() and 0xff) shl 24) or
            ((this[offset + 1].toLong() and 0xff) shl 16) or
            ((this[offset + 2].toLong() and 0xff) shl 8) or
            (this[offset + 3].toLong() and 0xff)
    val width = unsignedInt(16)
    val height = unsignedInt(20)
    return (width * height).takeIf { width > 0 && height > 0 }
}
