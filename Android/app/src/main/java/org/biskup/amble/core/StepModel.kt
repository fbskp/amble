package org.biskup.amble.core

import kotlinx.serialization.Serializable

/**
 * Estimates steps from distance and belt speed. The pad reports no steps.
 *
 * Walking is not one fixed stride: the slower you walk, the shorter and the more frequent your steps are.
 * The model uses the usual linear relation between walking speed and cadence (steps per minute) and
 * anchors it to the user's own step length at a normal walking pace, so it follows body size.
 */
class StepModel(referenceStepLength: Double = 0.70) {
    /** Step length in metres at a normal walking pace. */
    val referenceStepLength: Double = referenceStepLength.coerceIn(STEP_LENGTH_MIN, STEP_LENGTH_MAX)

    /** Steps per minute at the given belt speed. */
    fun cadence(speedKmh: Double): Double {
        val reference = REFERENCE_SPEED_KMH / 3.6
        val referenceCadence = reference / referenceStepLength * 60
        val intercept = referenceCadence - CADENCE_SLOPE * reference
        val metresPerSecond = maxOf(speedKmh, SLOWEST_MODELLED_SPEED_KMH) / 3.6
        return maxOf(LOWEST_CADENCE, intercept + CADENCE_SLOPE * metresPerSecond)
    }

    /** Step length in metres at the given belt speed. */
    fun stepLength(speedKmh: Double): Double {
        val metresPerSecond = maxOf(speedKmh, SLOWEST_MODELLED_SPEED_KMH) / 3.6
        return metresPerSecond * 60 / cadence(speedKmh)
    }

    fun steps(distanceMeters: Double, speedKmh: Double): Double {
        if (distanceMeters <= 0) return 0.0
        return distanceMeters / stepLength(speedKmh)
    }

    companion object {
        /** Pace at which the reference step length applies. */
        const val REFERENCE_SPEED_KMH = 4.7
        /** Steps per minute gained for each extra m/s of walking speed (about 13 per km/h). */
        const val CADENCE_SLOPE = 48.0
        const val SLOWEST_MODELLED_SPEED_KMH = 0.5
        const val LOWEST_CADENCE = 30.0
        const val STEP_LENGTH_MIN = 0.4
        const val STEP_LENGTH_MAX = 1.0

        /** Common rule of thumb: step length at a normal pace is about 0.413 x body height. */
        fun forHeight(heightMeters: Double) = StepModel(Math.round(0.413 * heightMeters * 1000 * 1.0) / 1000.0)
    }
}

/** Adds up steps while the distance grows, using the speed at the time, so speed changes during a walk are handled. */
@Serializable
data class StepCounter(
    var steps: Double = 0.0,
    private var lastDistance: Int? = null,
    private var lastSpeed: Double? = null,
) {
    /** Starts counting from the pad's current counters. */
    constructor(startingAtDistance: Int?, speedKmh: Double?) : this(0.0, startingAtDistance, speedKmh)

    fun add(distanceMeters: Int?, speedKmh: Double?, model: StepModel) {
        val previousSpeed = lastSpeed
        val previousDistance = lastDistance
        if (distanceMeters != null) lastDistance = distanceMeters
        if (speedKmh != null) lastSpeed = speedKmh
        if (distanceMeters == null || previousDistance == null) return
        val gained = distanceMeters - previousDistance
        if (gained <= 0) return   // no progress, or the pad's counter was reset
        val speed = when {
            previousSpeed != null && speedKmh != null -> (previousSpeed + speedKmh) / 2
            previousSpeed != null -> previousSpeed
            speedKmh != null -> speedKmh
            else -> StepModel.REFERENCE_SPEED_KMH
        }
        steps += model.steps(gained.toDouble(), speed)
    }
}
