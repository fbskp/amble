package org.biskup.amble.core

import java.time.Instant
import java.time.LocalDate

/** Companions that walk on the belt. The sloth is always available; the others are unlocked by lifetime distance. */
enum class AnimalId(val id: String, val unlockDistanceMeters: Double) {
    Sloth("sloth", 0.0),
    Snail("snail", 10_000.0),
    Tortoise("tortoise", 25_000.0),
    Koala("koala", 50_000.0),
    Capybara("capybara", 75_000.0),
    Penguin("penguin", 100_000.0);

    /** 0...1 progress towards unlocking (1 when unlocked). */
    fun progress(distanceMeters: Double): Double =
        if (unlockDistanceMeters <= 0) 1.0 else (distanceMeters / unlockDistanceMeters).coerceIn(0.0, 1.0)

    companion object {
        /** Animals earned with [distanceMeters] walked in total, in their usual order. */
        fun unlocked(distanceMeters: Double) = entries.filter { distanceMeters >= it.unlockDistanceMeters }
        fun fromId(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/** Roughly from easy to hard: this is the order in which achievements that are not started yet are listed. */
enum class AchievementId(val id: String) {
    FirstSteps("firstSteps"), LeafEater("leafEater"), EarlySloth("earlySloth"), NightShift("nightShift"), LazySunday("lazySunday"),
    SlowAndSteady("slowAndSteady"), ThreeToed("threeToed"), RegularVisitor("regularVisitor"), AroundTheTree("aroundTheTree"),
    BranchToBranch("branchToBranch"), FarFromTrunk("farFromTrunk"),
    HangingOn("hangingOn"), TreetopHabit("treetopHabit"), SlothMarathon("slothMarathon"), EndlessBranch("endlessBranch"),
    Unhurried("unhurried"), TreeDweller("treeDweller"),
    CanopyCrossing("canopyCrossing"), Evergreen("evergreen"), DeepRoots("deepRoots"), OldGrowth("oldGrowth"),
    RiverCrossing("riverCrossing"), LongSiesta("longSiesta"), JungleTrek("jungleTrek"), GrandTour("grandTour");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/** Running totals across all walks, used for progress bars on locked achievements. */
data class AchievementTotals(
    val walks: Int = 0,
    val distanceMeters: Double = 0.0,
    val seconds: Double = 0.0,
    val energyKcal: Double = 0.0,
    val longestWalkSeconds: Double = 0.0,
    val longestWalkMeters: Double = 0.0,
    val mostWalksInWeek: Int = 0,
    /** Longest run of consecutive weeks with at least one walk. */
    val longestWeekRun: Int = 0,
    /** Longest run of consecutive weeks in which the weekly goals were reached. */
    val longestGoalRun: Int = 0,
) {
    /** Average speed over all walks, in km/h; zero before the first walk. */
    val averageSpeedKmh: Double get() = if (seconds > 0) distanceMeters / 1000 / (seconds / 3600) else 0.0
}

data class AchievementReport(val unlocked: Map<AchievementId, Instant>, val totals: AchievementTotals) {
    /** 0...1 progress towards an achievement (1 when unlocked). */
    fun progress(id: AchievementId): Double {
        if (unlocked[id] != null) return 1.0
        val t = totals
        val (value, target) = when (id) {
            AchievementId.FirstSteps -> t.walks.toDouble() to 1.0
            AchievementId.SlowAndSteady -> t.longestWalkSeconds to 30.0 * 60
            AchievementId.BranchToBranch -> t.longestWalkSeconds to 60.0 * 60
            AchievementId.ThreeToed -> t.mostWalksInWeek.toDouble() to 3.0
            AchievementId.HangingOn -> t.longestWeekRun.toDouble() to 4.0
            AchievementId.TreetopHabit -> t.longestGoalRun.toDouble() to 3.0
            AchievementId.AroundTheTree -> t.distanceMeters to 10_000.0
            AchievementId.SlothMarathon -> t.distanceMeters to 42_195.0
            AchievementId.CanopyCrossing -> t.distanceMeters to 100_000.0
            AchievementId.Unhurried -> t.seconds to 10.0 * 3600
            AchievementId.FarFromTrunk -> t.longestWalkMeters to 5_000.0
            AchievementId.EndlessBranch -> t.longestWalkSeconds to 2.0 * 3600
            AchievementId.RegularVisitor -> t.walks.toDouble() to 10.0
            AchievementId.TreeDweller -> t.walks.toDouble() to 50.0
            AchievementId.OldGrowth -> t.walks.toDouble() to 100.0
            AchievementId.Evergreen -> t.longestWeekRun.toDouble() to 12.0
            AchievementId.DeepRoots -> t.longestGoalRun.toDouble() to 8.0
            AchievementId.LongSiesta -> t.seconds to 50.0 * 3600
            AchievementId.RiverCrossing -> t.distanceMeters to 250_000.0
            AchievementId.JungleTrek -> t.distanceMeters to 500_000.0
            AchievementId.GrandTour -> t.distanceMeters to 1_000_000.0
            AchievementId.LeafEater, AchievementId.NightShift, AchievementId.EarlySloth, AchievementId.LazySunday -> return 0.0
        }
        return (value / target).coerceIn(0.0, 1.0)
    }
}

object AchievementEngine {
    private class Week(var walks: Int = 0, var seconds: Double = 0.0, val firstWalk: Instant, var metDate: Instant? = null)

    /** Works through all walks in order and reports what is unlocked, and when. Streaks use the current weekly goals. */
    fun evaluate(walks: List<WalkRecord>, goals: WeeklyGoals, calendar: AmbleCalendar): AchievementReport {
        val unlocked = mutableMapOf<AchievementId, Instant>()
        var walkCount = 0
        var distance = 0.0
        var seconds = 0.0
        var energy = 0.0
        var longestSeconds = 0.0
        var longestMeters = 0.0
        var mostInWeek = 0
        var longestWeekRun = 0
        var longestGoalRun = 0
        fun unlock(id: AchievementId, date: Instant) { if (id !in unlocked) unlocked[id] = date }

        val weeks = mutableMapOf<LocalDate, Week>()

        for (walk in walks.sortedBy { it.start }) {
            walkCount++
            distance += walk.distanceMeters
            seconds += walk.durationSeconds
            energy += walk.energyKcal
            longestSeconds = maxOf(longestSeconds, walk.durationSeconds)
            longestMeters = maxOf(longestMeters, walk.distanceMeters)
            val d = walk.start

            unlock(AchievementId.FirstSteps, d)
            if (walk.durationSeconds >= 30 * 60) unlock(AchievementId.SlowAndSteady, d)
            if (walk.durationSeconds >= 60 * 60) unlock(AchievementId.BranchToBranch, d)
            if (distance >= 10_000) unlock(AchievementId.AroundTheTree, d)
            if (distance >= 42_195) unlock(AchievementId.SlothMarathon, d)
            if (distance >= 100_000) unlock(AchievementId.CanopyCrossing, d)
            if (seconds >= 10 * 3600) unlock(AchievementId.Unhurried, d)
            if (seconds >= 50 * 3600) unlock(AchievementId.LongSiesta, d)
            if (distance >= 250_000) unlock(AchievementId.RiverCrossing, d)
            if (distance >= 500_000) unlock(AchievementId.JungleTrek, d)
            if (distance >= 1_000_000) unlock(AchievementId.GrandTour, d)
            if (walk.distanceMeters >= 5_000) unlock(AchievementId.FarFromTrunk, d)
            if (walk.durationSeconds >= 2 * 3600) unlock(AchievementId.EndlessBranch, d)
            if (walkCount >= 10) unlock(AchievementId.RegularVisitor, d)
            if (walkCount >= 50) unlock(AchievementId.TreeDweller, d)
            if (walkCount >= 100) unlock(AchievementId.OldGrowth, d)
            if (calendar.isSunday(d)) unlock(AchievementId.LazySunday, d)
            val hour = calendar.hour(d)
            if (hour >= 21) unlock(AchievementId.NightShift, d)
            if (hour < 9) unlock(AchievementId.EarlySloth, d)

            val weekStart = calendar.weekStart(d)
            val week = weeks.getOrPut(weekStart) { Week(firstWalk = d) }
            week.walks++
            week.seconds += walk.durationSeconds
            mostInWeek = maxOf(mostInWeek, week.walks)
            if (week.walks >= 3) unlock(AchievementId.ThreeToed, d)
            if (week.metDate == null && goals.isMet(WeekSummary(weekStart, week.walks, week.seconds))) {
                week.metDate = d
                unlock(AchievementId.LeafEater, d)
            }
        }

        // Runs of consecutive weeks, oldest first, so the earliest qualifying date wins.
        var previous: LocalDate? = null
        var previousMet = false
        var weekRun = 0
        var goalRun = 0
        for (key in weeks.keys.sorted()) {
            val week = weeks[key] ?: continue
            val consecutive = previous?.plusWeeks(1) == key
            weekRun = if (consecutive) weekRun + 1 else 1
            longestWeekRun = maxOf(longestWeekRun, weekRun)
            if (weekRun >= 4) unlock(AchievementId.HangingOn, week.firstWalk)
            if (weekRun >= 12) unlock(AchievementId.Evergreen, week.firstWalk)

            val met = week.metDate
            if (met != null) {
                goalRun = if (consecutive && previousMet) goalRun + 1 else 1
                longestGoalRun = maxOf(longestGoalRun, goalRun)
                if (goalRun >= 3) unlock(AchievementId.TreetopHabit, met)
                if (goalRun >= 8) unlock(AchievementId.DeepRoots, met)
                previousMet = true
            } else {
                goalRun = 0
                previousMet = false
            }
            previous = key
        }

        val totals = AchievementTotals(
            walks = walkCount, distanceMeters = distance, seconds = seconds, energyKcal = energy,
            longestWalkSeconds = longestSeconds, longestWalkMeters = longestMeters, mostWalksInWeek = mostInWeek,
            longestWeekRun = longestWeekRun, longestGoalRun = longestGoalRun,
        )
        return AchievementReport(unlocked, totals)
    }
}
