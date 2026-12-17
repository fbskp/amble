package org.biskup.amble.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale

/** Calendar rules: weeks start on the locale's first weekday, like the iOS app's `Calendar.current`. */
class AmbleCalendar(
    val zone: ZoneId = ZoneId.systemDefault(),
    val locale: Locale = Locale.getDefault(),
) {
    private val weekFields = WeekFields.of(locale)
    val firstDayOfWeek: DayOfWeek get() = weekFields.firstDayOfWeek

    fun localDate(t: Instant): LocalDate = t.atZone(zone).toLocalDate()
    fun hour(t: Instant): Int = t.atZone(zone).hour
    fun isSunday(t: Instant): Boolean = t.atZone(zone).dayOfWeek == DayOfWeek.SUNDAY

    /** First day of the week containing [date]. */
    fun weekStart(date: LocalDate): LocalDate {
        val diff = (date.dayOfWeek.value - firstDayOfWeek.value + 7) % 7
        return date.minusDays(diff.toLong())
    }

    fun weekStart(t: Instant): LocalDate = weekStart(localDate(t))
    fun startOfDay(date: LocalDate): Instant = date.atStartOfDay(zone).toInstant()
    fun weeksBetween(a: LocalDate, b: LocalDate): Long = ChronoUnit.WEEKS.between(a, b)
}

/** Totals for one calendar week. */
data class WeekSummary(
    val start: LocalDate,
    val walks: Int = 0,
    val seconds: Double = 0.0,
    val distanceMeters: Double = 0.0,
    val steps: Int = 0,
) {
    val minutes: Int get() = (seconds / 60).toInt()
}

/** The user's weekly targets. A week is complete when both are reached. */
data class WeeklyGoals(val walks: Int, val minutes: Int) {
    fun isMet(week: WeekSummary) = week.walks >= walks && week.minutes >= minutes

    /** Progress 0...1 for each goal, for rings. */
    fun walkProgress(week: WeekSummary): Double = if (walks > 0) minOf(1.0, week.walks.toDouble() / walks) else 1.0
    fun minuteProgress(week: WeekSummary): Double = if (minutes > 0) minOf(1.0, week.minutes.toDouble() / minutes) else 1.0

    companion object {
        val Default = WeeklyGoals(3, 90)
    }
}

object WeeklyProgress {
    /** Summaries for the last [weeks] calendar weeks, oldest first, the week containing [now] last. */
    fun summaries(walks: List<WalkRecord>, weeks: Int, now: Instant, calendar: AmbleCalendar): List<WeekSummary> {
        if (weeks <= 0) return emptyList()
        val current = calendar.weekStart(now)
        val result = (0 until weeks).reversed().map { back -> WeekSummary(current.minusWeeks(back.toLong())) }.toMutableList()
        for (walk in walks) {
            val start = calendar.weekStart(walk.start)
            val i = result.indexOfFirst { it.start == start }
            if (i < 0) continue
            val w = result[i]
            result[i] = w.copy(
                walks = w.walks + 1, seconds = w.seconds + walk.durationSeconds,
                distanceMeters = w.distanceMeters + walk.distanceMeters, steps = w.steps + walk.steps,
            )
        }
        return result
    }

    /** Summaries back to the first walk, but at least [minimumWeeks]. Oldest first, the week containing [now] last. */
    fun summariesForAllHistory(walks: List<WalkRecord>, minimumWeeks: Int, now: Instant, calendar: AmbleCalendar): List<WeekSummary> {
        var count = minimumWeeks
        val first = walks.minOfOrNull { it.start }
        if (first != null) {
            val span = calendar.weeksBetween(calendar.weekStart(first), calendar.weekStart(now)).toInt()
            count = maxOf(count, span + 1)
        }
        return summaries(walks, count, now, calendar)
    }

    /**
     * Consecutive completed weeks ending now. The current week counts once it is complete, but while it is
     * still open and incomplete it neither adds to nor breaks the streak.
     */
    fun streak(summaries: List<WeekSummary>, goals: WeeklyGoals): Int {
        val current = summaries.lastOrNull() ?: return 0
        var count = if (goals.isMet(current)) 1 else 0
        for (week in summaries.dropLast(1).reversed()) {
            if (!goals.isMet(week)) break
            count++
        }
        return count
    }
}
