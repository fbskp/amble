@file:UseSerializers(InstantSerializer::class)

package org.biskup.amble.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.biskup.amble.BuildConfig
import org.biskup.amble.core.AchievementId
import org.biskup.amble.core.AnimalId
import org.biskup.amble.core.InstantSerializer
import org.biskup.amble.core.WalkSession
import org.biskup.amble.core.secondsUntil
import java.time.Instant
import java.util.Locale

/**
 * Moving progress between phones, and between Android and iOS, as one JSON file.
 *
 * The same format is written and read by the iOS app, so it is the contract between the two:
 * `format` is always "amble-export" and `version` counts format changes (this is version 1).
 * Dates are ISO 8601 in UTC; distances are in metres, energy in kcal, speeds are never stored (they follow from them).
 * Each walk is identified by its start, to the second: importing a file twice, or a file that holds walks the
 * phone already has, adds nothing twice.
 */
@Serializable
data class ExportFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: Instant,
    val app: ExportApp,
    val settings: ExportSettings,
    /** Earned achievements by id (see [AchievementId]) and the date they were earned. */
    val achievements: Map<String, Instant> = emptyMap(),
    /** Companions that have joined, by id (see [AnimalId]). */
    val companions: List<String> = emptyList(),
    val walks: List<WalkSession> = emptyList(),
) {
    companion object {
        const val FORMAT = "amble-export"
        const val VERSION = 1
    }
}

@Serializable
data class ExportApp(val platform: String, val version: String)

@Serializable
data class ExportSettings(
    val goalWalks: Int? = null,
    val goalMinutes: Int? = null,
    /** "height" or "manual"; "health" (iOS: from Apple Health) is read as the effective step length. */
    val strideSource: String? = null,
    val heightCm: Double? = null,
    val manualStrideCm: Double? = null,
    /** The step length in effect, whatever its source, in centimetres. */
    val strideCm: Double? = null,
    /** "automatic", "metric" or "imperial". */
    val units: String? = null,
    val companion: String? = null,
    val speechBubbles: Boolean? = null,
)

class ImportException(message: String) : Exception(message)

data class ImportResult(val walksInFile: Int, val walksAdded: Int, val achievements: Int, val companions: Int)

class Transfer(
    private val settings: Settings,
    private val repo: WalkRepository,
    private val goals: GoalsStore,
    private val stride: StrideSettings,
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; prettyPrint = true; encodeDefaults = true }

    /** The whole progress as JSON text. */
    fun exportJson(): String {
        val file = ExportFile(
            exportedAt = Instant.now(),
            app = ExportApp("android", BuildConfig.VERSION_NAME),
            settings = ExportSettings(
                goalWalks = settings.goalWalks, goalMinutes = settings.goalMinutes,
                strideSource = settings.strideSource.id, heightCm = settings.heightCm, manualStrideCm = settings.manualStrideCm,
                strideCm = Math.round(stride.strideMeters * 1000) / 10.0,
                units = settings.unitChoice.id, companion = goals.companion.id, speechBubbles = settings.bubblesOn,
            ),
            achievements = goals.unlocked.map { (k, v) -> k.id to v }.toMap(),
            companions = goals.unlockedAnimals.map { it.id },
            walks = repo.walks.sortedBy { it.start }.map { it.copy(saveAttempts = null) },
        )
        return json.encodeToString(file)
    }

    /** One line per walk, for a spreadsheet. Not meant to be imported again: it has no minute-by-minute detail. */
    fun exportCsv(): String {
        val sb = StringBuilder("start,end,active_seconds,distance_m,energy_kcal,steps,steps_estimated,entered_by_hand,pauses,paused_seconds\n")
        for (w in repo.walks.sortedBy { it.start }) {
            val paused = (w.pauses ?: emptyList()).sumOf { it.start.secondsUntil(it.end) }
            sb.append(
                listOf(
                    InstantSerializer.format(w.start), InstantSerializer.format(w.end), Math.round(w.activeSeconds),
                    f(w.distanceMeters), f(w.energyKcal), w.steps, w.stepsEstimated != false, w.isManual == true,
                    (w.pauses ?: emptyList()).size, Math.round(paused),
                ).joinToString(","),
            ).append('\n')
        }
        return sb.toString()
    }

    private fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

    /**
     * Reads a file written by either app and merges it: new walks are added, nothing is removed, earned dates and
     * companions are merged, and the goals, step length, units and companion of the file are taken over.
     * Returns the walks that were new, so the caller can hand them to Health Connect.
     */
    fun import(text: String): Pair<ImportResult, List<WalkSession>> {
        val file = try {
            json.decodeFromString<ExportFile>(text)
        } catch (e: Exception) {
            throw ImportException("This is not an Amble export file.")
        }
        if (file.format != ExportFile.FORMAT) throw ImportException("This is not an Amble export file.")
        if (file.version > ExportFile.VERSION) throw ImportException("This file comes from a newer version of Amble. Update the app first.")

        val earned = file.achievements.mapNotNull { (k, v) -> AchievementId.fromId(k)?.let { it to v } }.toMap()
        val animals = file.companions.mapNotNull(AnimalId::fromId).toSet()
        goals.mergeImported(earned, animals)

        val usable = file.walks.filter {
            it.end.isAfter(it.start) && it.distanceMeters >= 0 && it.distanceMeters.isFinite() &&
                it.energyKcal.isFinite() && it.energyKcal >= 0 && it.steps >= 0
        }.map { it.copy(saveAttempts = null) }
        val fresh = usable.filter { !repo.contains(it) }
        val added = repo.addAll(fresh)

        val s = file.settings
        s.goalWalks?.let { settings.goalWalks = it.coerceIn(GoalsStore.WALK_RANGE) }
        s.goalMinutes?.let { settings.goalMinutes = it.coerceIn(GoalsStore.MINUTE_RANGE) }
        s.heightCm?.let { settings.heightCm = it.coerceIn(StrideSettings.HEIGHT_RANGE) }
        when (s.strideSource) {
            "manual" -> { s.manualStrideCm?.let { settings.manualStrideCm = it.coerceIn(StrideSettings.STRIDE_RANGE) }; settings.strideSource = StrideSource.Manual }
            "height" -> settings.strideSource = StrideSource.Height
            // iOS took the step length from Apple Health: keep its value as an entered one.
            "health" -> s.strideCm?.let { settings.manualStrideCm = it.coerceIn(StrideSettings.STRIDE_RANGE); settings.strideSource = StrideSource.Manual }
        }
        if (s.strideSource != null) settings.strideConfirmed = true
        s.units?.let { settings.unitChoice = UnitChoice.fromId(it) }
        s.speechBubbles?.let { settings.bubblesOn = it }

        goals.absorbSilently()
        AnimalId.fromId(s.companion)?.let { if (it in goals.unlockedAnimals) goals.companion = it }
        goals.refresh()
        return ImportResult(file.walks.size, added, earned.size, animals.size) to fresh
    }
}
