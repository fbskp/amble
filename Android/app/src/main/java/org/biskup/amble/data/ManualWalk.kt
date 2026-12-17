@file:UseSerializers(InstantSerializer::class)

package org.biskup.amble.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.biskup.amble.core.InstantSerializer
import org.biskup.amble.core.StepModel
import org.biskup.amble.core.WalkPause
import org.biskup.amble.core.WalkRecorder
import org.biskup.amble.core.WalkSession
import org.biskup.amble.core.secondsUntil
import org.biskup.amble.service.WalkNotifier
import java.time.Instant

/**
 * A walk timed by hand, for pads without Bluetooth. Amble only keeps the time; when the walk ends, the user
 * enters what the pad's display showed. The open walk is kept on disk, so it survives an app restart.
 */
class ManualWalk(private val settings: Settings, private val notifier: () -> WalkNotifier) {
    @Serializable
    private data class State(
        val start: Instant,
        val pausedAt: Instant? = null,
        val pauses: List<WalkPause> = emptyList(),
        /** Set once the user pressed Stop; the walk then waits for its details. */
        val end: Instant? = null,
    )

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private var state by mutableStateOf(load())

    private fun load(): State? =
        settings.sp.getString(STATE_KEY, null)?.let { try { json.decodeFromString<State>(it) } catch (e: Exception) { null } }

    private fun set(new: State?) {
        state = new
        settings.sp.edit().apply { if (new != null) putString(STATE_KEY, json.encodeToString(new)) else remove(STATE_KEY) }.apply()
        notifier().refresh()
    }

    val isRunning: Boolean get() = state != null && state?.end == null
    val isPaused: Boolean get() = state?.pausedAt != null && state?.end == null

    /** The walk has been stopped and its distance is still to be entered. */
    val isAwaitingDetails: Boolean get() = state?.end != null
    val start: Instant? get() = state?.start
    val pausedAt: Instant? get() = state?.pausedAt

    /** Walked time at [at]: the span so far minus paused time. Stands still while paused or stopped. */
    fun activeSeconds(at: Instant = Instant.now()): Double {
        val s = state ?: return 0.0
        val until = s.end ?: s.pausedAt ?: at
        val paused = s.pauses.sumOf { it.start.secondsUntil(it.end) }
        return maxOf(0.0, s.start.secondsUntil(until) - paused)
    }

    fun begin() {
        if (state != null) return
        set(State(start = Instant.now()))
    }

    fun pause() {
        val s = state ?: return
        if (s.pausedAt != null || s.end != null) return
        set(s.copy(pausedAt = Instant.now()))
    }

    fun resume() {
        val s = state ?: return
        val at = s.pausedAt ?: return
        if (s.end != null) return
        set(s.copy(pauses = s.pauses + WalkPause(at, Instant.now()), pausedAt = null))
    }

    /** Ends the timing. Returns false (and forgets the walk) when it was too short to keep. */
    fun stop(): Boolean {
        val s = state ?: return false
        if (s.end != null) return false
        // Stopped while paused: the walk ended when the pause began.
        set(s.copy(end = s.pausedAt ?: Instant.now()))
        if (activeSeconds() < WalkRecorder.MINIMUM_WALK_SECONDS) {
            discard()
            return false
        }
        return true
    }

    fun discard() = set(null)

    /** Longest distance accepted for the walk's length, in metres. */
    val plausibleMaxMeters: Double get() = activeSeconds() / 3600 * FASTEST_PLAUSIBLE_KMH * 1000

    /**
     * Builds the walk from what the user entered and clears the timer. Steps are estimated from the distance
     * at the walk's average speed when the user gives none.
     */
    fun finish(distanceMeters: Double, steps: Int?, energyKcal: Int?, model: StepModel): WalkSession? {
        val s = state ?: return null
        val end = s.end ?: return null
        if (distanceMeters <= 0) return null
        var walk = WalkSession(
            start = s.start, end = end, distanceMeters = distanceMeters,
            energyKcal = (energyKcal ?: estimatedEnergyKcal(distanceMeters)).toDouble(), steps = 0,
            pauses = s.pauses.takeIf { it.isNotEmpty() }, isManual = true,
        )
        walk = if (steps != null) {
            walk.copy(steps = steps, stepsEstimated = false)
        } else {
            val speed = if (walk.activeSeconds > 0) walk.averageSpeedKmh else StepModel.REFERENCE_SPEED_KMH
            walk.copy(steps = Math.round(model.steps(distanceMeters, speed)).toInt())
        }
        set(null)
        return walk
    }

    companion object {
        private const val STATE_KEY = "manualWalkState"
        /** Faster than this is not a walk on a pad, so it is most likely a typing slip. */
        const val FASTEST_PLAUSIBLE_KMH = 15.0
        const val ASSUMED_WEIGHT_KG = 70.0

        /**
         * Active energy when the user gives none: walking costs about 0.5 kcal per kilogram and kilometre on top of
         * resting. Amble does not know the user's weight, so it assumes an average adult.
         */
        fun estimatedEnergyKcal(distanceMeters: Double): Int = Math.round(0.5 * ASSUMED_WEIGHT_KG * distanceMeters / 1000).toInt()
    }
}
