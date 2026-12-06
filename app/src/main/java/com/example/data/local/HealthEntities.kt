package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "health_logs")
data class HealthLogEntity(
    @PrimaryKey val dateKey: String, // yyyy-MM-dd
    val epochDay: Long,
    val lifeStage: String,
    val flowLevel: String = "NONE",
    val symptomsCsv: String = "",
    val moodScore: Int = 3, // 1..5
    val energyScore: Int = 3, // 1..5
    val bbtCelsius: Double? = null,
    val lhTestResult: String = "NONE",
    val pregnancyTestResult: String = "NONE",
    val waterMl: Int = 0,
    val medicationTaken: Boolean = false,
    val contraceptionTaken: Boolean = false,
    val kickCount: Int? = null,
    val contractionsJson: String = "[]",
    val weightKg: Double? = null,
    val systolicBp: Int? = null,
    val diastolicBp: Int? = null,
    val privateNote: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val syncDirty: Boolean = true
)

@Serializable
@Entity(tableName = "cycle_starts")
data class CycleStartEntity(
    @PrimaryKey val id: String,
    val startEpochDay: Long,
    val periodDays: Int = 5,
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val syncDirty: Boolean = true
)

@Serializable
@Entity(tableName = "wearable_metrics")
data class WearableMetricEntity(
    @PrimaryKey val dateKey: String,
    val epochDay: Long,
    val steps: Int = 0,
    val avgHeartRateBpm: Int? = null,
    val sleepMinutes: Int? = null,
    val bbtCelsius: Double? = null,
    val source: String = "Manual",
    val syncedAtMs: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val syncDirty: Boolean = true
)

@Serializable
@Entity(tableName = "appointments")
data class AppointmentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val dateEpochDay: Long,
    val timeLabel: String,
    val notes: String = "",
    val completed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val syncDirty: Boolean = true
)

@Serializable
@Entity(tableName = "user_profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = 1,
    val onboardingCompleted: Boolean = false,
    val lifeStage: String = "REGULAR_CYCLE",
    val pregnancyLmpEpochDay: Long? = null,
    val pregnancyDueEpochDay: Long? = null,
    val hidePregnancyContent: Boolean = false,
    val gdprConsentAcceptedAt: Long = 0L,
    val usHealthConsentAcceptedAt: Long = 0L,
    val aiConsentGranted: Boolean = false,
    val communityTosAccepted: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)
