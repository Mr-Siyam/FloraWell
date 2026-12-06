package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        HealthLogEntity::class,
        CycleStartEntity::class,
        WearableMetricEntity::class,
        AppointmentEntity::class,
        ProfileEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class HealthDatabase : RoomDatabase() {
    abstract fun healthDao(): HealthDao

    companion object {
        const val DB_NAME = "florawell_vault.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE wearable_metrics ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE wearable_metrics ADD COLUMN deletedAt INTEGER")
                db.execSQL("ALTER TABLE wearable_metrics ADD COLUMN syncDirty INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE appointments ADD COLUMN syncDirty INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_profile` (
                        `id` INTEGER NOT NULL PRIMARY KEY,
                        `onboardingCompleted` INTEGER NOT NULL DEFAULT 0,
                        `lifeStage` TEXT NOT NULL DEFAULT 'REGULAR_CYCLE',
                        `pregnancyLmpEpochDay` INTEGER,
                        `pregnancyDueEpochDay` INTEGER,
                        `hidePregnancyContent` INTEGER NOT NULL DEFAULT 0,
                        `gdprConsentAcceptedAt` INTEGER NOT NULL DEFAULT 0,
                        `usHealthConsentAcceptedAt` INTEGER NOT NULL DEFAULT 0,
                        `aiConsentGranted` INTEGER NOT NULL DEFAULT 0,
                        `communityTosAccepted` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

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
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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
