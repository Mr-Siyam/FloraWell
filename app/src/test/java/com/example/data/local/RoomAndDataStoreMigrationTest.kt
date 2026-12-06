package com.example.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomAndDataStoreMigrationTest {

    private val testDbName = "florawell_migration_test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        HealthDatabase::class.java
    )

    @Test
    fun migrate_v1_to_v2_to_v3_with_seeded_data_preserves_all_records() {
        helper.createDatabase(testDbName, 1).apply {
            execSQL(
                """
                INSERT INTO health_logs (
                    dateKey, epochDay, lifeStage, flowLevel, symptomsCsv, moodScore, energyScore,
                    bbtCelsius, lhTestResult, pregnancyTestResult, waterMl, medicationTaken,
                    contraceptionTaken, kickCount, contractionsJson, weightKg, systolicBp,
                    diastolicBp, privateNote, updatedAt, deletedAt, syncDirty
                ) VALUES (
                    '2026-04-01', 20544, 'PREGNANCY', 'NONE', 'Fatigue,Nausea', 4, 3,
                    36.8, 'NONE', 'POSITIVE', 1800, 1,
                    0, 12, '[]', 62.5, 118,
                    76, 'Migrated v1 log', 1700000100000, NULL, 1
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO wearable_metrics (
                    dateKey, epochDay, steps, avgHeartRateBpm, sleepMinutes, bbtCelsius, source, syncedAtMs
                ) VALUES (
                    '2026-04-01', 20544, 8450, 68, 460, 36.75, 'HealthConnect', 1700000200000
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO appointments (
                    id, title, dateEpochDay, timeLabel, notes, completed, updatedAt, deletedAt
                ) VALUES (
                    'appt-1', 'Anatomy Scan', 20600, '09:30 AM', 'Bring prenatal labs', 0, 1700000300000, NULL
                )
                """.trimIndent()
            )
            close()
        }

        // Run v1 -> v2 -> v3 migrations and validate against exported 3.json schema
        val migratedDb = helper.runMigrationsAndValidate(
            testDbName,
            3,
            true,
            HealthDatabase.MIGRATION_1_2,
            HealthDatabase.MIGRATION_2_3
        )

        migratedDb.query("SELECT steps, syncDirty, updatedAt FROM wearable_metrics WHERE dateKey = '2026-04-01'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(8450, c.getInt(0))
            assertEquals(1, c.getInt(1))
            assertEquals(0L, c.getLong(2))
        }
        migratedDb.query("SELECT title, syncDirty FROM appointments WHERE id = 'appt-1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Anatomy Scan", c.getString(0))
            assertEquals(1, c.getInt(1))
        }
        migratedDb.query("SELECT privateNote, kickCount FROM health_logs WHERE dateKey = '2026-04-01'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Migrated v1 log", c.getString(0))
            assertEquals(12, c.getInt(1))
        }
        migratedDb.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'user_profile'").use { c ->
            assertTrue("Expected user_profile table after v2->v3 migration", c.moveToFirst())
        }
        migratedDb.close()
    }

    @Test
    fun migrate_v2_to_v3_directly_preserves_wearables_and_creates_user_profile() {
        val v2DbName = "florawell_migration_v2_v3.db"
        helper.createDatabase(v2DbName, 2).apply {
            execSQL(
                """
                INSERT INTO wearable_metrics (
                    dateKey, epochDay, steps, avgHeartRateBpm, sleepMinutes, bbtCelsius,
                    source, syncedAtMs, updatedAt, deletedAt, syncDirty
                ) VALUES (
                    '2026-05-10', 20583, 9120, 64, 480, NULL,
                    'Manual', 1700000400000, 1700000400000, NULL, 0
                )
                """.trimIndent()
            )
            close()
        }

        val dbV3 = helper.runMigrationsAndValidate(
            v2DbName,
            3,
            true,
            HealthDatabase.MIGRATION_2_3
        )
        dbV3.query("SELECT steps, syncDirty FROM wearable_metrics WHERE dateKey = '2026-05-10'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(9120, c.getInt(0))
            assertEquals(0, c.getInt(1))
        }
        dbV3.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'user_profile'").use { c ->
            assertTrue(c.moveToFirst())
        }
        dbV3.close()
    }

    @Test
    fun datastore_to_room_migration_is_idempotent_and_scrubs_only_after_readback_verification() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = UserPreferencesStore(context)
        store.resetAllPreferences()

        store.seedLegacySensitiveKeysForTest(
            onboardingCompleted = true,
            lifeStage = "PREGNANCY",
            pregnancyLmpEpochDay = 20400L,
            pregnancyDueEpochDay = 20680L,
            hidePregnancyContent = true,
            gdprConsentAt = 1710000000000L,
            usHealthConsentAt = 1710000000500L,
            aiConsentGranted = true,
            communityTosAccepted = true
        )

        val db = Room.inMemoryDatabaseBuilder(context, HealthDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val realDao = db.healthDao()

            // 1. Simulate failed Room read-back: DataStore legacy keys MUST NOT be scrubbed
            val unverifiedDao = object : HealthDao by realDao {
                override suspend fun upsertProfile(profile: ProfileEntity) {
                    // Simulate write dropped before commit
                }
                override suspend fun getProfile(): ProfileEntity? = null
            }
            val firstAttempt = store.migrateSensitiveProfileToRoomIfNeeded(unverifiedDao)
            assertFalse("Unverified Room read-back must report false", firstAttempt)
            assertTrue(
                "Legacy DataStore keys must remain intact if Room read-back verification fails",
                store.hasAnyLegacySensitiveKeysForTest()
            )

            // 2. Retry against real Room DAO: write succeeds, read-back verifies, DataStore scrubbed
            val secondAttempt = store.migrateSensitiveProfileToRoomIfNeeded(realDao)
            assertTrue(secondAttempt)
            assertFalse(
                "Legacy DataStore keys must be scrubbed once Room read-back verifies",
                store.hasAnyLegacySensitiveKeysForTest()
            )

            val savedProfile = realDao.getProfile()
            assertNotNull(savedProfile)
            assertEquals(true, savedProfile!!.onboardingCompleted)
            assertEquals("PREGNANCY", savedProfile.lifeStage)
            assertEquals(20400L, savedProfile.pregnancyLmpEpochDay)
            assertEquals(20680L, savedProfile.pregnancyDueEpochDay)
            assertEquals(true, savedProfile.hidePregnancyContent)
            assertEquals(1710000000000L, savedProfile.gdprConsentAcceptedAt)
            assertEquals(1710000000500L, savedProfile.usHealthConsentAcceptedAt)
            assertEquals(true, savedProfile.aiConsentGranted)
            assertEquals(true, savedProfile.communityTosAccepted)

            // 3. Re-running migration again must be idempotent and preserve existing Room values
            val idempotentAttempt = store.migrateSensitiveProfileToRoomIfNeeded(realDao)
            assertTrue(idempotentAttempt)
            val profileAfterRepeat = realDao.getProfile()!!
            assertEquals("PREGNANCY", profileAfterRepeat.lifeStage)
            assertEquals(20680L, profileAfterRepeat.pregnancyDueEpochDay)
        } finally {
            db.close()
        }
    }
}
