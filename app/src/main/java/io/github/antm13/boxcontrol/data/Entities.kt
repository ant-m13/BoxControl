package io.github.antm13.boxcontrol.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "devices")
data class DeviceProfile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val host: String,
    val port: Int = 5555,
    val connectionMode: String = "CLASSIC_TCP",
    val pairingPort: Int? = null,
    val lastConnectedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

enum class ConnectionMode { CLASSIC_TCP, WIRELESS_TLS }

@Entity(tableName = "action_history")
data class ActionHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: Long?,
    val action: String,
    val details: String,
    val successful: Boolean,
    val createdAt: Long = System.currentTimeMillis(),
)

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    AUTHORIZATION_REQUIRED,
    ONLINE,
    UNREACHABLE,
    WRONG_PORT,
    ADB_ERROR,
    BUSY,
}

data class DeviceSummary(
    val manufacturer: String = "—",
    val model: String = "—",
    val androidVersion: String = "—",
    val apiLevel: String = "—",
    val uptime: String = "—",
    val storage: String = "—",
    val memory: String = "—",
    val currentApp: String = "—",
)

data class RemoteApp(
    val packageName: String,
    val label: String = packageName,
    val version: String = "—",
    val apkPath: String = "",
    val system: Boolean = false,
    val enabled: Boolean = true,
    val running: Boolean = false,
)

data class RuntimePermission(val name: String, val granted: Boolean)

data class RemoteFile(
    val name: String,
    val path: String,
    val mode: Int,
    val size: Long,
    val modifiedAt: Long,
) {
    val isDirectory: Boolean get() = mode and 0x4000 != 0
}

data class DiagnosticReport(
    val properties: Map<String, String>,
    val display: String,
    val storage: String,
    val memoryCpu: String,
    val network: String,
    val processes: String,
    val logcat: String,
)
