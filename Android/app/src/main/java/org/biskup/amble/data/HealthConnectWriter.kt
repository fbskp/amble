package org.biskup.amble.data

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSegment
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import org.biskup.amble.core.WalkSegment
import org.biskup.amble.core.WalkSession
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Writes a walk to Health Connect as a walking exercise with distance, active energy and (estimated) steps,
 * minute by minute, and the pauses as paused segments. The records carry a client id built from the walk's start,
 * so writing the same walk twice replaces it instead of counting it twice.
 */
class HealthConnectWriter(private val context: Context) {
    val permissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(HeightRecord::class),
    )

    private val writePermissions: Set<String> get() = permissions.filter { it.contains("WRITE") }.toSet()

    /** Whether Health Connect is installed and ready on this phone. */
    val isAvailable: Boolean get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    /** True when Health Connect exists but must be installed or updated first (Android 13 and older). */
    val needsInstall: Boolean get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED

    private val client: HealthConnectClient get() = HealthConnectClient.getOrCreate(context)

    suspend fun canWrite(): Boolean = isAvailable && try {
        client.permissionController.getGrantedPermissions().containsAll(writePermissions)
    } catch (e: Exception) { false }

    suspend fun canReadHeight(): Boolean = isAvailable && try {
        client.permissionController.getGrantedPermissions().contains(HealthPermission.getReadPermission(HeightRecord::class))
    } catch (e: Exception) { false }

    /** The latest height in Health Connect, in centimetres, if the app may read it and it looks plausible. */
    suspend fun readHeightCm(): Double? {
        if (!canReadHeight()) return null
        return try {
            val response = client.readRecords(
                ReadRecordsRequest(HeightRecord::class, TimeRangeFilter.before(Instant.now().plusSeconds(60)), ascendingOrder = false, pageSize = 1),
            )
            val cm = response.records.firstOrNull()?.height?.inMeters?.times(100)
            cm?.takeIf { it in 120.0..230.0 }
        } catch (e: Exception) {
            Log.w(TAG, "height not readable: ${e.message}")
            null
        }
    }

    /** Saves the walk. Returns true when it is in Health Connect afterwards. Throws nothing. */
    suspend fun save(walk: WalkSession): Boolean {
        if (!canWrite()) return false
        return try {
            client.insertRecords(records(walk))
            true
        } catch (e: Exception) {
            Log.w(TAG, "health connect save failed: ${e.message}")
            false
        }
    }

    private fun offset(t: Instant): ZoneOffset = ZoneId.systemDefault().rules.getOffset(t)

    private fun records(walk: WalkSession): List<Record> {
        val id = "amble-${walk.start.toEpochMilli()}"
        val metadata = { suffix: String ->
            if (walk.isManual == true) Metadata.manualEntry(clientRecordId = id + suffix)
            else Metadata.activelyRecorded(Device(type = Device.TYPE_PHONE), clientRecordId = id + suffix)
        }
        val list = mutableListOf<Record>()
        val pauses = (walk.pauses ?: emptyList()).filter { it.end.isAfter(it.start) && !it.start.isBefore(walk.start) && !it.end.isAfter(walk.end) }
        list += ExerciseSessionRecord(
            startTime = walk.start, startZoneOffset = offset(walk.start),
            endTime = walk.end, endZoneOffset = offset(walk.end),
            metadata = metadata(""),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_WALKING,
            title = "Amble",
            segments = pauses.map { ExerciseSegment(it.start, it.end, ExerciseSegment.EXERCISE_SEGMENT_TYPE_PAUSE) },
        )
        // Minute by minute (or per stretch for manual walks), so no sample spans a pause.
        val segments: List<WalkSegment> = walk.segments?.takeIf { it.isNotEmpty() } ?: walk.stretchSegments
        val stepCounts = if (walk.segments.isNullOrEmpty()) {
            // Whole steps for the stretches, adding up to the total.
            var running = 0.0
            var previous = 0
            val counted = segments.sumOf { it.steps }
            val scale = if (counted > 0) walk.steps / counted else 0.0
            segments.map { s -> running += s.steps * scale; val w = Math.round(running).toInt(); (w - previous).also { previous = w } }
        } else walk.segmentStepCounts
        segments.forEachIndexed { i, s ->
            if (!s.end.isAfter(s.start)) return@forEachIndexed
            val so = offset(s.start)
            val eo = offset(s.end)
            if (s.distanceMeters > 0) list += DistanceRecord(s.start, so, s.end, eo, Length.meters(s.distanceMeters), metadata("-d$i"))
            if (s.energyKcal > 0) list += ActiveCaloriesBurnedRecord(s.start, so, s.end, eo, Energy.kilocalories(s.energyKcal), metadata("-e$i"))
            val steps = stepCounts.getOrElse(i) { 0 }
            if (steps > 0) list += StepsRecord(s.start, so, s.end, eo, steps.toLong(), metadata("-s$i"))
        }
        return list
    }

    companion object { private const val TAG = "Amble.HC" }
}
