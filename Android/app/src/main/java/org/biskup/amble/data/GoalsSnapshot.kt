package org.biskup.amble.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

/** This week's goal progress, saved so the home screen widget can show it without starting the app. */
@Serializable
data class GoalsSnapshot(
    val weekStart: String,
    val walks: Int,
    val minutes: Int,
    val goalWalks: Int,
    val goalMinutes: Int,
    val streak: Int,
    val companion: String = "sloth",
) {
    val isComplete: Boolean get() = walks >= goalWalks && minutes >= goalMinutes
    val walkProgress: Double get() = if (goalWalks > 0) minOf(1.0, walks.toDouble() / goalWalks) else 1.0
    val minuteProgress: Double get() = if (goalMinutes > 0) minOf(1.0, minutes.toDouble() / goalMinutes) else 1.0

    /**
     * What this data means today. Walks are only saved by the app, so once the saved week has ended
     * the new week is empty until the app saves something.
     */
    fun adjusted(calendar: org.biskup.amble.core.AmbleCalendar = org.biskup.amble.core.AmbleCalendar()): GoalsSnapshot {
        val saved = LocalDate.parse(weekStart)
        val current = calendar.weekStart(LocalDate.now(calendar.zone))
        if (!current.isAfter(saved)) return this
        // The streak carries on only if the week that just ended was complete and directly precedes this one.
        val followsDirectly = saved.plusWeeks(1) == current
        return copy(weekStart = current.toString(), walks = 0, minutes = 0, streak = if (isComplete && followsDirectly) streak else 0)
    }

    companion object {
        private const val KEY = "goalsSnapshot"
        private val json = Json { ignoreUnknownKeys = true }

        fun save(context: Context, snapshot: GoalsSnapshot) {
            context.getSharedPreferences("amble", Context.MODE_PRIVATE).edit().putString(KEY, json.encodeToString(snapshot)).apply()
        }

        fun load(context: Context): GoalsSnapshot? {
            val text = context.getSharedPreferences("amble", Context.MODE_PRIVATE).getString(KEY, null) ?: return null
            return try { json.decodeFromString<GoalsSnapshot>(text) } catch (e: Exception) { null }
        }
    }
}
