package io.github.antm13.boxcontrol.data

import kotlinx.coroutines.flow.Flow

class BoxRepository(
    private val devices: DeviceDao,
    private val history: HistoryDao,
) {
    fun observeDevices(): Flow<List<DeviceProfile>> = devices.observeAll()
    fun observeHistory(): Flow<List<ActionHistory>> = history.observeRecent()
    suspend fun findDevice(id: Long) = devices.find(id)
    suspend fun saveDevice(profile: DeviceProfile): Long =
        if (profile.id == 0L) devices.insert(profile) else profile.id.also { devices.update(profile) }
    suspend fun deleteDevice(profile: DeviceProfile) = devices.delete(profile)
    suspend fun markConnected(profile: DeviceProfile) =
        devices.update(profile.copy(lastConnectedAt = System.currentTimeMillis()))
    suspend fun log(deviceId: Long?, action: String, details: String, successful: Boolean) =
        history.insert(ActionHistory(deviceId = deviceId, action = action, details = details.take(MAX_HISTORY_DETAILS), successful = successful))
    suspend fun clearHistory() = history.clear()

    private companion object {
        const val MAX_HISTORY_DETAILS = 20_000
    }
}

