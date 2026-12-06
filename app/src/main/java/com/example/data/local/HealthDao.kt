package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface HealthDao {
    @Query("SELECT * FROM health_logs WHERE deletedAt IS NULL ORDER BY epochDay DESC")
    fun observeActiveLogs(): Flow<List<HealthLogEntity>>

    @Query("SELECT * FROM health_logs WHERE dateKey = :dateKey AND deletedAt IS NULL LIMIT 1")
    fun observeLogByDate(dateKey: String): Flow<HealthLogEntity?>

    @Query("SELECT * FROM health_logs WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getLogByDateIncludingDeleted(dateKey: String): HealthLogEntity?

    @Query("SELECT * FROM health_logs WHERE syncDirty = 1")
    suspend fun getDirtyLogs(): List<HealthLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(log: HealthLogEntity)

    @Query("UPDATE health_logs SET deletedAt = :deletedAtMs, updatedAt = :deletedAtMs, syncDirty = 1 WHERE dateKey = :dateKey")
    suspend fun softDeleteLog(dateKey: String, deletedAtMs: Long)

    @Query("UPDATE health_logs SET syncDirty = 0 WHERE dateKey = :dateKey AND updatedAt <= :syncedUpdatedAt")
    suspend fun markLogSynced(dateKey: String, syncedUpdatedAt: Long)

    // Cycle Starts
    @Query("SELECT * FROM cycle_starts WHERE deletedAt IS NULL ORDER BY startEpochDay ASC")
    fun observeActiveCycleStarts(): Flow<List<CycleStartEntity>>

    @Query("SELECT * FROM cycle_starts WHERE id = :id LIMIT 1")
    suspend fun getCycleStartById(id: String): CycleStartEntity?

    @Query("SELECT * FROM cycle_starts WHERE syncDirty = 1")
    suspend fun getDirtyCycleStarts(): List<CycleStartEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCycleStart(cycleStart: CycleStartEntity)

    @Query("UPDATE cycle_starts SET deletedAt = :deletedAtMs, updatedAt = :deletedAtMs, syncDirty = 1 WHERE id = :id")
    suspend fun softDeleteCycleStart(id: String, deletedAtMs: Long)

    @Query("UPDATE cycle_starts SET syncDirty = 0 WHERE id = :id AND updatedAt <= :syncedUpdatedAt")
    suspend fun markCycleSynced(id: String, syncedUpdatedAt: Long)

    // Wearables
    @Query("SELECT * FROM wearable_metrics WHERE deletedAt IS NULL ORDER BY epochDay DESC LIMIT 90")
    fun observeWearableMetrics(): Flow<List<WearableMetricEntity>>

    @Query("SELECT * FROM wearable_metrics WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getWearableByDateIncludingDeleted(dateKey: String): WearableMetricEntity?

    @Query("SELECT * FROM wearable_metrics WHERE syncDirty = 1")
    suspend fun getDirtyWearables(): List<WearableMetricEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWearableMetrics(metrics: List<WearableMetricEntity>)

    @Query("UPDATE wearable_metrics SET syncDirty = 0 WHERE dateKey = :dateKey AND updatedAt <= :syncedUpdatedAt")
    suspend fun markWearableSynced(dateKey: String, syncedUpdatedAt: Long)

    // Appointments
    @Query("SELECT * FROM appointments WHERE deletedAt IS NULL ORDER BY dateEpochDay ASC")
    fun observeAppointments(): Flow<List<AppointmentEntity>>

    @Query("SELECT * FROM appointments WHERE id = :id LIMIT 1")
    suspend fun getAppointmentById(id: String): AppointmentEntity?

    @Query("SELECT * FROM appointments WHERE syncDirty = 1")
    suspend fun getDirtyAppointments(): List<AppointmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppointment(appointment: AppointmentEntity)

    @Query("UPDATE appointments SET deletedAt = :deletedAtMs, updatedAt = :deletedAtMs, syncDirty = 1 WHERE id = :id")
    suspend fun softDeleteAppointment(id: String, deletedAtMs: Long)

    @Query("UPDATE appointments SET syncDirty = 0 WHERE id = :id AND updatedAt <= :syncedUpdatedAt")
    suspend fun markAppointmentSynced(id: String, syncedUpdatedAt: Long)

    // Encrypted Profile (reproductive stage, pregnancy dates, consent timestamps)
    @Query("SELECT * FROM user_profile WHERE id = 1 LIMIT 1")
    fun observeProfile(): Flow<ProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1 LIMIT 1")
    suspend fun getProfile(): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: ProfileEntity)

    @Query("DELETE FROM user_profile")
    suspend fun deleteProfile()

    // Mark all active/tombstone local rows dirty when user resets cloud backup only
    @Query("UPDATE health_logs SET syncDirty = 1")
    suspend fun markAllLogsDirty()

    @Query("UPDATE cycle_starts SET syncDirty = 1")
    suspend fun markAllCycleStartsDirty()

    @Query("UPDATE wearable_metrics SET syncDirty = 1")
    suspend fun markAllWearablesDirty()

    @Query("UPDATE appointments SET syncDirty = 1")
    suspend fun markAllAppointmentsDirty()

    @Transaction
    suspend fun markAllDirtyForFreshBackup() {
        markAllLogsDirty()
        markAllCycleStartsDirty()
        markAllWearablesDirty()
        markAllAppointmentsDirty()
    }

    // Soft-delete + scrub pregnancy logs so tombstones propagate cleanly across cloud backup
    @Query(
        "UPDATE health_logs SET deletedAt = :deletedAtMs, updatedAt = :deletedAtMs, syncDirty = 1, " +
            "privateNote = '', symptomsCsv = '', contractionsJson = '[]', " +
            "bbtCelsius = NULL, kickCount = NULL, weightKg = NULL, systolicBp = NULL, diastolicBp = NULL " +
            "WHERE lifeStage = 'PREGNANCY'"
    )
    suspend fun erasePregnancyLogs(deletedAtMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM health_logs")
    suspend fun deleteAllLogs()

    @Query("DELETE FROM cycle_starts")
    suspend fun deleteAllCycleStarts()

    @Query("DELETE FROM wearable_metrics")
    suspend fun deleteAllWearables()

    @Query("DELETE FROM appointments")
    suspend fun deleteAllAppointments()

    @Transaction
    suspend fun wipeAllLocalData() {
        deleteAllLogs()
        deleteAllCycleStarts()
        deleteAllWearables()
        deleteAllAppointments()
        deleteProfile()
    }
}
