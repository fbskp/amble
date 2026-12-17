@file:UseSerializers(InstantSerializer::class)

package org.biskup.amble.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant

/** Seconds from [this] to [other]; negative when [other] is earlier. */
fun Instant.secondsUntil(other: Instant): Double = (other.toEpochMilli() - toEpochMilli()) / 1000.0

/** A stretch of a walk during which the belt was paused. */
@Serializable
data class WalkPause(val start: Instant, val end: Instant)

/** About one minute of a walk: what was walked between two marks. Pauses fall between segments, never inside one. */
@Serializable
data class WalkSegment(
    val start: Instant,
    val end: Instant,
    val distanceMeters: Double,
    val energyKcal: Double,
    /** Estimated, so fractional; [WalkSession.segmentStepCounts] turns them into whole steps. */
    val steps: Double,
) {
    val seconds: Double get() = start.secondsUntil(end)
    val speedKmh: Double get() = if (seconds > 0) distanceMeters / seconds * 3.6 else 0.0
}

/** One finished belt session (or manual walk), ready to be saved. */
@Serializable
data class WalkSession(
    val start: Instant,
    val end: Instant,
    val distanceMeters: Double,
    val energyKcal: Double,
    val steps: Int,
    val pauses: List<WalkPause>? = null,
    /** Failed save attempts to Health Connect. */
    val saveAttempts: Int? = null,
    /** The walk minute by minute; their sums match the totals above. Null for walks without minutes. */
    val segments: List<WalkSegment>? = null,
    /** False when the user entered the steps themselves (manual walks). Null means estimated. */
    val stepsEstimated: Boolean? = null,
    /** True for a walk timed by hand, whose numbers the user entered. Null means a pad walk. */
    val isManual: Boolean? = null,
) {
    /** Time actually walked: the span minus paused time. */
    val activeSeconds: Double
        get() {
            val paused = (pauses ?: emptyList()).sumOf { it.start.secondsUntil(it.end) }
            return maxOf(0.0, start.secondsUntil(end) - paused)
        }

    val averageSpeedKmh: Double get() = if (activeSeconds > 0) distanceMeters / activeSeconds * 3.6 else 0.0

    /** The stretches walked between pauses, in order. Pauses are clipped to the walk; overlapping ones merge. */
    val activeStretches: List<Pair<Instant, Instant>>
        get() {
            if (!end.isAfter(start)) return emptyList()
            val stretches = mutableListOf<Pair<Instant, Instant>>()
            var cursor = start
            for (pause in (pauses ?: emptyList()).sortedBy { it.start }) {
                val pauseStart = clamp(pause.start)
                val pauseEnd = clamp(pause.end)
                if (pauseStart.isAfter(cursor)) stretches += cursor to pauseStart
                if (pauseEnd.isAfter(cursor)) cursor = pauseEnd
            }
            if (end.isAfter(cursor)) stretches += cursor to end
            return stretches
        }

    private fun clamp(t: Instant): Instant = if (t.isBefore(start)) start else if (t.isAfter(end)) end else t

    /**
     * For walks without minutes (manual walks): one segment per stretch between pauses, sharing the totals
     * by time, so no sample spans a pause.
     */
    val stretchSegments: List<WalkSegment>
        get() {
            val stretches = activeStretches
            val total = stretches.sumOf { it.first.secondsUntil(it.second) }
            if (total <= 0) return emptyList()
            return stretches.map { (s, e) ->
                val share = s.secondsUntil(e) / total
                WalkSegment(s, e, distanceMeters * share, energyKcal * share, steps * share)
            }
        }

    /** Whole steps per segment that add up to [steps] exactly (rounded along the running total, not one by one). */
    val segmentStepCounts: List<Int>
        get() {
            val segs = segments
            if (segs.isNullOrEmpty()) return emptyList()
            val counted = segs.sumOf { it.steps }
            val scale = if (counted > 0) steps.toDouble() / counted else 0.0
            var running = 0.0
            var previous = 0
            return segs.map { segment ->
                running += segment.steps * scale
                val whole = Math.round(running).toInt()
                val result = whole - previous
                previous = whole
                result
            }
        }
}

/** One finished walk, reduced to what goals need. */
data class WalkRecord(
    val start: Instant,
    val durationSeconds: Double,
    val distanceMeters: Double = 0.0,
    val steps: Int = 0,
    val energyKcal: Double = 0.0,
) {
    companion object {
        fun of(w: WalkSession) = WalkRecord(w.start, w.activeSeconds, w.distanceMeters, w.steps, w.energyKcal)
    }
}
