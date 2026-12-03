package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        HealthLogEntity::class,
        CycleStartEntity::class,
        WearableMetricEntity::class,
        AppointmentEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HealthDatabase : RoomDatabase() {
    abstract fun healthDao(): HealthDao

    companion object {
        const val DB_NAME = "florawell_vault.db"

        @Volatile
        private var instance: HealthDatabase? = null

        fun getInstance(context: Context, passphraseBytes: ByteArray): HealthDatabase {
            return instance ?: synchronized(this) {
                instance ?: run {
                    System.loadLibrary("sqlcipher")
                    val factory = SupportOpenHelperFactory(passphraseBytes)
                    Room.databaseBuilder(
                        context.applicationContext,
                        HealthDatabase::class.java,
                        DB_NAME
                    )
                        .openHelperFactory(factory)
                        .build()
                        .also { instance = it }
                }
            }
        }

        fun closeAndClearInstance() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }
    }
}
