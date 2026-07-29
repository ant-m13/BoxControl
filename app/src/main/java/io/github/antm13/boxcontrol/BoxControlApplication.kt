package io.github.antm13.boxcontrol

import android.app.Application
import androidx.room.Room
import io.github.antm13.boxcontrol.adb.AdbKeyStore
import io.github.antm13.boxcontrol.adb.AdbSessionManager
import io.github.antm13.boxcontrol.data.AppDatabase
import io.github.antm13.boxcontrol.data.BoxRepository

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
