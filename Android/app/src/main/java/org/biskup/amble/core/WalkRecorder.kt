@file:UseSerializers(InstantSerializer::class)

package org.biskup.amble.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

/** Where the recorder keeps its open walk. The app uses SharedPreferences; tests use a map. */
interface WalkStateStore {
    fun read(): String?
    fun write(value: String?)
}

class MemoryWalkStateStore : WalkStateStore {
    private var value: String? = null
    override fun read() = value
    override fun write(value: String?) { this.value = value }
}

/**
 * Records one walk from the pad's counters: its start, pauses, steps and the last values seen. It knows nothing
 * about Bluetooth; the app's pad connection tells it what the pad reported. The open walk is kept on disk, so it can be
 * carried on after an app restart or still be saved if the app is killed before the belt stops.
 */
class WalkRecorder(
    private val store: WalkStateStore,
    private val now: () -> Instant = { Instant.now() },
) {
    /** What became of a walk that ended. */
    sealed class Outcome {
        data class Walk(val session: WalkSession) : Outcome()
        data object TooShort : Outcome()
    }

    /** Where the open segment began: the time and the pad's counters at that moment. */
    @Serializable
    private data class SegmentMark(
        var start: Instant,
        var distance: Int? = null,
        var kcal: Int? = null,
        var steps: Double = 0.0,
    )

    @Serializable
    private data class ActiveSession(
        var start: Instant,
        var startDistance: Int? = null,
        var startKcal: Int? = null,
        var startSeconds: Int? = null,
        // Last values seen, so a walk can still be saved if the app is killed before the belt stops.
        var lastSeen: Instant? = null,
        var lastDistance: Int? = null,
        var lastKcal: Int? = null,
        var stepCounter: StepCounter? = null,
        // Pause: set while the belt is paused; closed pauses are kept for the walk.
        var pausedAt: Instant? = null,
        var pauses: List<WalkPause>? = null,
        // Minute by minute: the closed segments and where the open one began. Null while paused.
        var segments: List<WalkSegment>? = null,
        var mark: SegmentMark? = null,
    )

    private var active: ActiveSession? = null
    private var lastActivePersist: Instant = Instant.EPOCH

    /** Pad counters at the first packet of this connection, or at the start of the walk; session values are measured from here. */
    private var baselineDistance: Int? = null
    private var baselineSeconds: Int? = null
    private var baselineKcal: Int? = null

    /** Steps since the session baseline (connection or start of the walk). */
    var stepCounter = StepCounter()
        private set

    /** Demo walks are neither kept on disk nor handed on when they end. */
    var isDemo = false

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    val hasWalk: Boolean get() = active != null

    /** The walk is paused: the belt has stopped but the walk is not over and not yet saved. */
    val isPaused: Boolean get() = active?.pausedAt != null
    val pausedAt: Instant? get() = active?.pausedAt
    val walkStart: Instant? get() = active?.start

    /** A pause nobody ended: the walk should be closed, ending where the pause began. */
    val pauseIsForgotten: Boolean
        get() {
            val p = active?.pausedAt ?: return false
            return p.secondsUntil(now()) > FORGOTTEN_PAUSE_SECONDS
        }

    val steps: Int get() = Math.round(stepCounter.steps).toInt()

    fun distanceMeters(data: TreadmillData): Int {
        val d = data.totalDistanceMeters ?: return 0
        val b = baselineDistance ?: return 0
        return maxOf(0, d - b)
    }

    fun seconds(data: TreadmillData): Int {
        val t = data.elapsedSeconds ?: return 0
        val b = baselineSeconds ?: return 0
        return maxOf(0, t - b)
    }

    fun energyKcal(data: TreadmillData): Int {
        val e = data.energyTotalKcal ?: return 0
        val b = baselineKcal ?: return 0
        return maxOf(0, e - b)
    }

    // region Disk

    private fun loadActive(): ActiveSession? {
        val text = store.read() ?: return null
        return try { json.decodeFromString<ActiveSession>(text) } catch (e: Exception) { null }
    }

    private fun restorableSession(): ActiveSession? {
        val saved = loadActive() ?: return null
        val seen = saved.lastSeen ?: saved.start
        return if (seen.secondsUntil(now()) < SAME_WALK_GAP_SECONDS) saved else null
    }

    private fun persistActive() {
        lastActivePersist = now()
        val a = active
        if (a != null && !isDemo) store.write(json.encodeToString(a)) else store.write(null)
    }

    // endregion

    // region Walk

    /** Starts a new walk, measured from the pad's current counters. */
    fun begin(data: TreadmillData) {
        active = ActiveSession(
            start = now(), startDistance = data.totalDistanceMeters,
            startKcal = data.energyTotalKcal, startSeconds = data.elapsedSeconds,
        )
        baselineDistance = data.totalDistanceMeters
        baselineSeconds = data.elapsedSeconds
        baselineKcal = data.energyTotalKcal
        stepCounter = StepCounter(data.totalDistanceMeters, data.speedKmh)
        active?.stepCounter = stepCounter.copy()
        active?.mark = SegmentMark(now(), data.totalDistanceMeters, data.energyTotalKcal, 0.0)
        persistActive()
    }

    /** Closes the open segment at [end], measured against the pad's counters at that moment. */
    private fun closeSegment(a: ActiveSession, end: Instant, distance: Int?, kcal: Int?, steps: Double) {
        val mark = a.mark ?: return
        a.mark = null
        if (!end.isAfter(mark.start)) return
        fun gained(value: Int?, since: Int?): Double {
            if (value == null || since == null) return 0.0
            return (if (value >= since) value - since else value).toDouble()   // a lower counter was reset: count from zero
        }
        a.segments = (a.segments ?: emptyList()) + WalkSegment(
            start = mark.start, end = end,
            distanceMeters = gained(distance, mark.distance),
            energyKcal = gained(kcal, mark.kcal),
            steps = maxOf(0.0, steps - mark.steps),
        )
    }

    /**
     * Carries on with a walk saved before the app was restarted, including the steps counted so far.
     * Returns false when there is none (or, with [onlyIfPaused], none that was paused).
     */
    fun restore(onlyIfPaused: Boolean = false): Boolean {
        val saved = restorableSession() ?: return false
        if (onlyIfPaused && saved.pausedAt == null) return false
        active = saved
        baselineDistance = saved.startDistance
        baselineSeconds = saved.startSeconds
        baselineKcal = saved.startKcal
        stepCounter = saved.stepCounter?.copy() ?: StepCounter(saved.lastDistance ?: saved.startDistance, null)
        persistActive()
        return true
    }

    /** The belt was paused. Returns whether anything changed. */
    fun pause(): Boolean {
        val a = active?.copy() ?: return false
        if (a.pausedAt != null) return false
        closeSegment(a, now(), a.lastDistance, a.lastKcal, stepCounter.steps)
        a.pausedAt = now()
        active = a
        persistActive()
        return true
    }

    /** The belt runs again after a pause. Returns whether anything changed. */
    fun resume(): Boolean {
        val a = active?.copy() ?: return false
        val paused = a.pausedAt ?: return false
        a.pauses = (a.pauses ?: emptyList()) + WalkPause(paused, now())
        a.pausedAt = null
        // The next segment starts where the pause ends, so no walking time falls between segments.
        a.mark = SegmentMark(now(), a.lastDistance, a.lastKcal, stepCounter.steps)
        active = a
        persistActive()
        return true
    }

    /** Takes in the pad's latest counters (already merged with what was known before). */
    fun ingest(d: TreadmillData, model: StepModel) {
        d.totalDistanceMeters?.let { dist ->
            val b = baselineDistance
            if (b != null && dist < b) baselineDistance = 0   // the counter went backwards: re-base
            else if (b == null) baselineDistance = dist
        }
        d.elapsedSeconds?.let { t ->
            val b = baselineSeconds
            if (b != null && t < b) baselineSeconds = 0
            else if (b == null) baselineSeconds = t
        }
        d.energyTotalKcal?.let { e ->
            val b = baselineKcal
            if (b != null && e < b) baselineKcal = 0
            else if (b == null) baselineKcal = e
        }
        stepCounter.add(d.totalDistanceMeters, d.speedKmh, model)
        // A walk already in progress when we connected has no counter baseline until the first packet.
        val a = active?.copy() ?: return
        if (a.startDistance == null) a.startDistance = d.totalDistanceMeters
        if (a.startKcal == null) a.startKcal = d.energyTotalKcal
        if (a.startSeconds == null) a.startSeconds = d.elapsedSeconds
        a.lastSeen = now()
        a.lastDistance = d.totalDistanceMeters
        a.lastKcal = d.energyTotalKcal
        a.stepCounter = stepCounter.copy()
        if (a.pausedAt == null) {
            // A segment starts with the walk, after a pause, or with the first packet of a restored walk.
            if (a.mark == null) {
                a.mark = SegmentMark(now(), d.totalDistanceMeters, d.energyTotalKcal, stepCounter.steps)
            }
            val mark = a.mark!!
            if (mark.distance == null) mark.distance = d.totalDistanceMeters
            if (mark.kcal == null) mark.kcal = d.energyTotalKcal
            if (mark.start.secondsUntil(now()) >= SEGMENT_SECONDS) {
                closeSegment(a, now(), d.totalDistanceMeters, d.energyTotalKcal, stepCounter.steps)
                a.mark = SegmentMark(now(), d.totalDistanceMeters, d.energyTotalKcal, stepCounter.steps)
            }
        }
        active = a
        if (lastActivePersist.secondsUntil(now()) >= 10) persistActive()
    }

    /** Forgets the counters of a connection that ended. An open walk is kept. */
    fun resetCounters() {
        stepCounter = StepCounter()
        baselineDistance = null
        baselineSeconds = null
        baselineKcal = null
    }

    /** Ends the open walk and returns it. Null when there was none (or it was a demo walk). */
    fun finish(data: TreadmillData, model: StepModel): Outcome? {
        // No walk in memory but one on disk: the app was killed mid-walk; close it with the last values it saw.
        val recovered = active == null
        val a = (active ?: loadActive())?.copy() ?: return null
        active = null
        persistActive()
        if (isDemo) return null   // simulated walks stay out of the history and the awards
        // A walk finished while paused ended when the pause began; the waiting time is not part of it.
        // A recovered walk ends when it was last seen, but never before its last pause ended.
        val end = a.pausedAt ?: if (recovered) {
            val seen = a.lastSeen ?: a.start
            val pauseEnd = a.pauses?.lastOrNull()?.end ?: a.start
            if (pauseEnd.isAfter(seen)) pauseEnd else seen
        } else now()
        val endDistance = if (recovered) (a.lastDistance ?: 0) else (data.totalDistanceMeters ?: a.lastDistance ?: 0)
        val endKcalSeen = if (recovered) a.lastKcal else (data.energyTotalKcal ?: a.lastKcal)
        if (a.pausedAt == null) {
            closeSegment(a, end, endDistance, endKcalSeen, a.stepCounter?.steps ?: stepCounter.steps)
        }
        var startDistance = a.startDistance ?: endDistance
        if (endDistance < startDistance) startDistance = 0   // pad counter reset during the walk
        val endKcal = if (recovered) (a.lastKcal ?: 0) else (data.energyTotalKcal ?: a.lastKcal ?: 0)
        var startKcal = a.startKcal ?: endKcal
        if (endKcal < startKcal) startKcal = 0
        val distance = (endDistance - startDistance).toDouble()
        var walk = WalkSession(
            start = a.start, end = end, distanceMeters = distance,
            energyKcal = (endKcal - startKcal).toDouble(), steps = 0,
            pauses = a.pauses?.takeIf { it.isNotEmpty() },
        )
        // Steps were counted along the way. Without a count (very old saved walk), use the average speed.
        val counted = a.stepCounter?.steps
        walk = if (counted != null) walk.copy(steps = Math.round(counted).toInt())
        else if (walk.activeSeconds > 0) {
            walk.copy(steps = Math.round(model.steps(distance, distance / walk.activeSeconds * 3.6)).toInt())
        } else walk
        val segments = a.segments
        if (!segments.isNullOrEmpty()) walk = walk.copy(segments = matched(segments, walk))
        return if (walk.activeSeconds >= MINIMUM_WALK_SECONDS) Outcome.Walk(walk) else Outcome.TooShort
    }

    // endregion

    companion object {
        const val MINIMUM_WALK_SECONDS = 30.0
        /** A saved walk counts as the one still running only if it was seen recently; an older one is a different walk. */
        private const val SAME_WALK_GAP_SECONDS = 30 * 60.0
        private const val FORGOTTEN_PAUSE_SECONDS = 30 * 60.0
        /** Length of one segment of the walk. */
        const val SEGMENT_SECONDS = 60.0

        /**
         * Makes the segments add up to the walk's totals. The belt still moves a little after a pause or stop
         * begins, outside any segment; that rest goes to the last segment. If the segments counted more than the
         * totals (a counter reset), they are scaled down.
         */
        internal fun matched(segments: List<WalkSegment>, walk: WalkSession): List<WalkSegment> {
            var result = segments
            fun match(get: (WalkSegment) -> Double, set: (WalkSegment, Double) -> WalkSegment, total: Double) {
                val sum = result.sumOf(get)
                if (sum < total) {
                    result = result.dropLast(1) + result.last().let { set(it, get(it) + total - sum) }
                } else if (sum > total) {
                    val scale = if (sum > 0) total / sum else 0.0
                    result = result.map { set(it, get(it) * scale) }
                }
            }
            match({ it.distanceMeters }, { s, v -> s.copy(distanceMeters = v) }, walk.distanceMeters)
            match({ it.energyKcal }, { s, v -> s.copy(energyKcal = v) }, walk.energyKcal)
            match({ it.steps }, { s, v -> s.copy(steps = v) }, walk.steps.toDouble())
            return result
        }
    }
}
