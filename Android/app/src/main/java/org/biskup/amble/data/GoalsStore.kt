package org.biskup.amble.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.biskup.amble.core.AchievementEngine
import org.biskup.amble.core.AchievementId
import org.biskup.amble.core.AchievementReport
import org.biskup.amble.core.AchievementTotals
import org.biskup.amble.core.AmbleCalendar
import org.biskup.amble.core.AnimalId
import org.biskup.amble.core.InstantSerializer
import org.biskup.amble.core.WalkRecord
import org.biskup.amble.core.WalkSession
import org.biskup.amble.core.WeekSummary
import org.biskup.amble.core.WeeklyGoals
import org.biskup.amble.core.WeeklyProgress
import java.time.Instant
import kotlin.math.abs

/**
 * Weekly goals, progress and achievements, computed from the walks in the [WalkRepository]. Only the dates of
 * earned achievements are stored on top, so they stay earned if a walk is deleted later.
 */
class GoalsStore(private val context: Context, private val settings: Settings, private val repo: WalkRepository) {
    /** Every week back to the first walk; the streak needs more than the weeks shown. */
    private var allWeeks by mutableStateOf<List<WeekSummary>>(emptyList())
    var report by mutableStateOf(AchievementReport(emptyMap(), AchievementTotals()))
        private set
    var hasLoaded by mutableStateOf(false)
        private set

    /** Earned achievements and when (stored dates merged with what the history shows). */
    var unlocked by mutableStateOf<Map<AchievementId, Instant>>(loadUnlocked())
        private set
    var unlockedAnimals by mutableStateOf(loadAnimals())
        private set

    /** Achievements earned since the last refresh, to celebrate. */
    var celebrate by mutableStateOf(loadCelebration(CELEBRATE_KEY).mapNotNull(AchievementId::fromId))
        private set
    var celebrateAnimals by mutableStateOf(loadCelebration(CELEBRATE_ANIMALS_KEY).mapNotNull(AnimalId::fromId))
        private set

    /** The user just finished or entered a walk, so whatever it earns is celebrated even if it is many awards or an old date. */
    private var walkJustSaved = false
    private val json = Json { ignoreUnknownKeys = true }

    val goals: WeeklyGoals get() = WeeklyGoals(settings.goalWalks, settings.goalMinutes)

    /** Every walk, newest first. */
    val walks: List<WalkSession> get() = repo.walks

    val weeks: List<WeekSummary> get() = allWeeks.takeLast(WEEKS_SHOWN)
    val currentWeek: WeekSummary get() = weeks.lastOrNull() ?: WeekSummary(AmbleCalendar().weekStart(Instant.now()))
    val streak: Int get() = WeeklyProgress.streak(allWeeks, goals)
    val isCurrentWeekComplete: Boolean get() = goals.isMet(currentWeek)

    /** Whether a walk was started today; the daily reminder stays quiet then. */
    val walkedToday: Boolean
        get() {
            val cal = AmbleCalendar()
            val today = cal.localDate(Instant.now())
            return repo.walks.any { cal.localDate(it.start) == today }
        }

    val lifetimeDistanceMeters: Double get() = report.totals.distanceMeters

    fun progress(id: AchievementId): Double = if (unlocked[id] != null) 1.0 else report.progress(id)
    fun progress(animal: AnimalId): Double =
        if (animal in unlockedAnimals) 1.0 else animal.progress(lifetimeDistanceMeters)

    fun noteWalkSaved() { walkJustSaved = true }

    fun clearCelebration() {
        celebrate = emptyList()
        celebrateAnimals = emptyList()
        saveCelebration()
    }

    /** The companion walking on the belt; only animals that are earned can be chosen. */
    var companion: AnimalId
        get() = settings.companion.takeIf { it in unlockedAnimals } ?: AnimalId.Sloth
        set(value) { settings.companion = value; publishSnapshot() }

    /** Recomputes everything from the walks. Cheap enough to call after every change. */
    fun refresh() {
        val calendar = AmbleCalendar()
        val now = Instant.now()
        val records = repo.walks.map(WalkRecord::of)
        allWeeks = WeeklyProgress.summariesForAllHistory(records, WEEKS_SHOWN, now, calendar)
        updateAchievements(records, calendar)
        hasLoaded = true
        publishSnapshot()
        Reminder.reschedule(context, settings, walkedToday)
    }

    private fun updateAchievements(records: List<WalkRecord>, calendar: AmbleCalendar) {
        report = AchievementEngine.evaluate(records, goals, calendar)
        updateAnimals()
        val earnedNow = report.unlocked.filter { unlocked[it.key] == null }
        val initialised = settings.achievementsInitialised
        // Mark the first read even when nothing is earned yet, so a new user's first walks are celebrated.
        val savedJustNow = walkJustSaved
        settings.achievementsInitialised = true
        walkJustSaved = false
        if (earnedNow.isEmpty()) return

        // The first read, or a sudden pile of unlocks (for example after importing history), is taken in silently
        // instead of celebrating a dozen at once. A walk that just happened is always celebrated.
        val justWalked = savedJustNow || earnedNow.values.any { abs(it.epochSecond - Instant.now().epochSecond) < 6 * 3600 }
        val celebrateThem = initialised && (earnedNow.size <= 2 || justWalked)
        unlocked = unlocked + earnedNow
        saveUnlocked(unlocked)
        if (celebrateThem) {
            // Added to anything still waiting rather than replacing it.
            celebrate = AchievementId.entries.filter { it in earnedNow || it in celebrate }
            saveCelebration()
        }
    }

    private fun updateAnimals() {
        val earned = AnimalId.unlocked(lifetimeDistanceMeters).toSet()
        val new = earned - unlockedAnimals
        if (new.isEmpty()) return
        unlockedAnimals = unlockedAnimals + new
        settings.sp.edit().putStringSet(ANIMALS_KEY, unlockedAnimals.map { it.id }.toSet()).apply()
        // Same rule as achievements: no celebrating the first read or a sudden pile.
        if (settings.achievementsInitialised && new.size <= 1) {
            celebrateAnimals = AnimalId.entries.filter { it in new || it in celebrateAnimals }
            saveCelebration()
        }
    }

    /**
     * Takes in progress from another phone without celebrating it: earned dates (the earliest wins) and companions.
     * Call before [refresh] so the achievements the imported walks earn are not announced either.
     */
    fun mergeImported(achievements: Map<AchievementId, Instant>, animals: Set<AnimalId>) {
        val merged = unlocked.toMutableMap()
        for ((id, date) in achievements) {
            val existing = merged[id]
            if (existing == null || date.isBefore(existing)) merged[id] = date
        }
        unlocked = merged
        saveUnlocked(merged)
        unlockedAnimals = unlockedAnimals + animals + AnimalId.Sloth
        settings.sp.edit().putStringSet(ANIMALS_KEY, unlockedAnimals.map { it.id }.toSet()).apply()
    }

    /** Marks everything the walks earn as already seen, so an import does not trigger a pile of pop-ups. */
    fun absorbSilently() {
        val calendar = AmbleCalendar()
        val fresh = AchievementEngine.evaluate(repo.walks.map(WalkRecord::of), goals, calendar)
        val merged = unlocked.toMutableMap()
        for ((id, date) in fresh.unlocked) if (merged[id] == null) merged[id] = date
        unlocked = merged
        saveUnlocked(merged)
        val animals = AnimalId.unlocked(fresh.totals.distanceMeters).toSet()
        unlockedAnimals = unlockedAnimals + animals
        settings.sp.edit().putStringSet(ANIMALS_KEY, unlockedAnimals.map { it.id }.toSet()).apply()
    }

    // region Widget

    /** Hands this week's progress to the home screen widget. */
    private fun publishSnapshot() {
        val week = currentWeek
        val snapshot = GoalsSnapshot(
            weekStart = week.start.toString(), walks = week.walks, minutes = week.minutes,
            goalWalks = goals.walks, goalMinutes = goals.minutes, streak = streak, companion = companion.id,
        )
        if (GoalsSnapshot.load(context) == snapshot) return
        GoalsSnapshot.save(context, snapshot)
        org.biskup.amble.widget.GoalsWidgetUpdater.update(context)
    }

    // endregion

    // region Storage

    private fun loadUnlocked(): Map<AchievementId, Instant> {
        val text = settings.sp.getString(UNLOCKED_KEY, null) ?: return emptyMap()
        return try {
            json.decodeFromString<Map<String, String>>(text).mapNotNull { (k, v) ->
                AchievementId.fromId(k)?.let { it to InstantSerializer.parse(v) }
            }.toMap()
        } catch (e: Exception) { emptyMap() }
    }

    private fun saveUnlocked(map: Map<AchievementId, Instant>) {
        val raw = map.map { (k, v) -> k.id to v.toString() }.toMap()
        settings.sp.edit().putString(UNLOCKED_KEY, json.encodeToString(raw)).apply()
    }

    private fun loadAnimals(): Set<AnimalId> {
        val raw = settings.sp.getStringSet(ANIMALS_KEY, emptySet()) ?: emptySet()
        return raw.mapNotNull(AnimalId::fromId).toSet() + AnimalId.Sloth
    }

    private fun loadCelebration(key: String): Set<String> = settings.sp.getStringSet(key, emptySet()) ?: emptySet()

    /** Kept until the popup is dismissed, so a killed app or a busy screen does not lose it. */
    private fun saveCelebration() {
        settings.sp.edit()
            .putStringSet(CELEBRATE_KEY, celebrate.map { it.id }.toSet())
            .putStringSet(CELEBRATE_ANIMALS_KEY, celebrateAnimals.map { it.id }.toSet())
            .apply()
    }

    // endregion

    companion object {
        const val WEEKS_SHOWN = 8
        val WALK_RANGE = 1..14
        val MINUTE_RANGE = 10..600
        private const val UNLOCKED_KEY = "unlockedAchievements"
        private const val ANIMALS_KEY = "unlockedAnimals"
        private const val CELEBRATE_KEY = "pendingCelebrateAchievements"
        private const val CELEBRATE_ANIMALS_KEY = "pendingCelebrateAnimals"
    }
}
