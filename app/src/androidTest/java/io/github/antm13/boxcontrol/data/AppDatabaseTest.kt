package io.github.antm13.boxcontrol.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseTest {
    private lateinit var database: AppDatabase

    @Before
    fun createDatabase() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun profileAndHistoryRoundTrip() = runBlocking {
        val id = database.deviceDao().insert(DeviceProfile(name = "TV", host = "10.0.0.8"))
        database.historyDao().insert(ActionHistory(deviceId = id, action = "Тест", details = "OK", successful = true))

        assertEquals("10.0.0.8", database.deviceDao().find(id)?.host)
        assertEquals("Тест", database.historyDao().observeRecent().first().single().action)
    }
}

