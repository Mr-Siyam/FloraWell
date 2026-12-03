package com.example.integrations

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalBodyTemperatureRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.MenstruationFlowRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.example.data.local.WearableMetricEntity
import com.example.domain.EpochDateUtil
import java.time.Instant
import java.time.temporal.ChronoUnit

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

class HealthConnectRepository(private val context: Context) {

    val requiredPermissions: Set<String> = buildSet {
        add(HealthPermission.getReadPermission(StepsRecord::class))
        add(HealthPermission.getReadPermission(HeartRateRecord::class))
        add(HealthPermission.getReadPermission(SleepSessionRecord::class))
        add(HealthPermission.getReadPermission(BasalBodyTemperatureRecord::class))
        add(HealthPermission.getReadPermission(MenstruationFlowRecord::class))
        add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
        add(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
    }

    fun checkAvailability(): HealthConnectAvailability {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return HealthConnectAvailability.UNAVAILABLE
        }
        return when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_REQUIRED
            else -> HealthConnectAvailability.UNAVAILABLE
        }
    }

    suspend fun getGrantedPermissions(): Set<String> {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return emptySet()
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            client.permissionController.getGrantedPermissions()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query Health Connect permissions", e)
            emptySet()
        }
    }

    suspend fun hasCorePermissions(): Boolean {
        val granted = getGrantedPermissions()
        return HealthPermission.getReadPermission(StepsRecord::class) in granted &&
            HealthPermission.getReadPermission(HeartRateRecord::class) in granted
    }

    suspend fun syncLastDays(daysBack: Int = 30): Result<List<WearableMetricEntity>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return Result.failure(IllegalStateException("Health Connect requires Android 8.0 or newer."))
        }
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) {
            return Result.failure(IllegalStateException("Health Connect is not available on this device."))
        }
        return syncLastDaysApi26(daysBack)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private suspend fun syncLastDaysApi26(daysBack: Int): Result<List<WearableMetricEntity>> {
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val canReadHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
            val effectiveDays = if (canReadHistory) daysBack.coerceIn(1, 90) else daysBack.coerceIn(1, 29)

            val now = Instant.now()
            val todayEpochDay = EpochDateUtil.todayEpochDay()
            val startRange = now.minus(effectiveDays.toLong(), ChronoUnit.DAYS)

            val bbtByEpochDay = mutableMapOf<Long, Double>()
            if (HealthPermission.getReadPermission(BasalBodyTemperatureRecord::class) in granted) {
                val bbtResponse = client.readRecords(
                    ReadRecordsRequest(
                        BasalBodyTemperatureRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(startRange, now)
                    )
                )
                bbtResponse.records.forEach { record ->
                    val epochDay = record.time.epochSecond / 86_400L
                    bbtByEpochDay[epochDay] = record.temperature.inCelsius
                }
            }

            val hrByEpochDay = mutableMapOf<Long, MutableList<Long>>()
            if (HealthPermission.getReadPermission(HeartRateRecord::class) in granted) {
                val hrResponse = client.readRecords(
                    ReadRecordsRequest(
                        HeartRateRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(startRange, now)
                    )
                )
                hrResponse.records.forEach { record ->
                    val epochDay = record.startTime.epochSecond / 86_400L
                    val list = hrByEpochDay.getOrPut(epochDay) { mutableListOf() }
                    record.samples.forEach { list.add(it.beatsPerMinute) }
                }
            }

            val sleepMinutesByDay = mutableMapOf<Long, Int>()
            if (HealthPermission.getReadPermission(SleepSessionRecord::class) in granted) {
                val sleepResponse = client.readRecords(
                    ReadRecordsRequest(
                        SleepSessionRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(startRange, now)
                    )
                )
                sleepResponse.records.forEach { record ->
                    val epochDay = record.endTime.epochSecond / 86_400L
                    val mins = ChronoUnit.MINUTES.between(record.startTime, record.endTime).toInt().coerceAtLeast(0)
                    sleepMinutesByDay[epochDay] = (sleepMinutesByDay[epochDay] ?: 0) + mins
                }
            }

            val results = mutableListOf<WearableMetricEntity>()
            val canReadSteps = HealthPermission.getReadPermission(StepsRecord::class) in granted
            for (offset in 0 until effectiveDays) {
                val epochDay = todayEpochDay - offset
                val dayStart = Instant.ofEpochSecond(epochDay * 86_400L)
                val dayEnd = dayStart.plus(1, ChronoUnit.DAYS)
                val steps = if (canReadSteps) {
                    val agg = client.aggregate(
                        AggregateRequest(
                            metrics = setOf(StepsRecord.COUNT_TOTAL),
                            timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd)
                        )
                    )
                    (agg[StepsRecord.COUNT_TOTAL] ?: 0L).toInt()
                } else 0

                val hrSamples = hrByEpochDay[epochDay]
                val avgHr = if (!hrSamples.isNullOrEmpty()) hrSamples.average().toInt() else null
                val sleepMins = sleepMinutesByDay[epochDay]
                val bbt = bbtByEpochDay[epochDay]

                if (steps > 0 || avgHr != null || sleepMins != null || bbt != null) {
                    results.add(
                        WearableMetricEntity(
                            dateKey = EpochDateUtil.toDateKey(epochDay),
                            epochDay = epochDay,
                            steps = steps,
                            avgHeartRateBpm = avgHr,
                            sleepMinutes = sleepMins,
                            bbtCelsius = bbt,
                            source = "Health Connect"
                        )
                    )
                }
            }
            Result.success(results)
        } catch (e: Exception) {
            Log.e(TAG, "Health Connect sync failed", e)
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "HealthConnectRepo"
    }
}
