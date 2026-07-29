package io.github.antm13.boxcontrol.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<DeviceProfile>>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun find(id: Long): DeviceProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: DeviceProfile): Long

    @Update
    suspend fun update(profile: DeviceProfile)

    @Delete
    suspend fun delete(profile: DeviceProfile)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM action_history ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<ActionHistory>>

    @Insert
    suspend fun insert(item: ActionHistory)

    @Query("DELETE FROM action_history")
    suspend fun clear()
}

