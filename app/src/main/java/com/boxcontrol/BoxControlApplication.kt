package com.boxcontrol

import android.app.Application
import androidx.room.Room
import com.boxcontrol.adb.AdbKeyStore
import com.boxcontrol.adb.AdbSessionManager
import com.boxcontrol.data.AppDatabase
import com.boxcontrol.data.BoxRepository

class BoxControlApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val database = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "box-control.db"
        ).addMigrations(AppDatabase.MIGRATION_1_2).fallbackToDestructiveMigration(false).build()
        val repository = BoxRepository(database.deviceDao(), database.historyDao())
        val keyStore = AdbKeyStore()
        container = AppContainer(repository, keyStore, AdbSessionManager(repository, keyStore))
    }
}

data class AppContainer(
    val repository: BoxRepository,
    val keyStore: AdbKeyStore,
    val sessions: AdbSessionManager,
)
