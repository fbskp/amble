package org.biskup.amble.ui

import android.content.Context
import org.biskup.amble.core.AchievementId
import org.biskup.amble.core.AnimalId
import org.biskup.amble.data.tr
import org.biskup.amble.data.trPlural
import java.util.Locale

/** The texts that belong to the model types (the iOS app has them as extensions with localised resources). */
fun AchievementId.title(c: Context): String = c.tr(when (this) {
    AchievementId.FirstSteps -> "First Steps"
    AchievementId.SlowAndSteady -> "Slow and Steady"
    AchievementId.BranchToBranch -> "Branch to Branch"
    AchievementId.ThreeToed -> "Three-Toed"
    AchievementId.LeafEater -> "Leaf Eater"
    AchievementId.HangingOn -> "Hanging On"
    AchievementId.TreetopHabit -> "Treetop Habit"
    AchievementId.AroundTheTree -> "Around the Tree"
    AchievementId.SlothMarathon -> "Sloth Marathon"
    AchievementId.CanopyCrossing -> "Canopy Crossing"
    AchievementId.Unhurried -> "Unhurried"
    AchievementId.NightShift -> "Night Shift"
    AchievementId.EarlySloth -> "Early Sloth"
    AchievementId.FarFromTrunk -> "Far From the Trunk"
    AchievementId.EndlessBranch -> "Endless Branch"
    AchievementId.RegularVisitor -> "Regular Visitor"
    AchievementId.TreeDweller -> "Tree Dweller"
    AchievementId.OldGrowth -> "Old Growth"
    AchievementId.LazySunday -> "Lazy Sunday"
    AchievementId.Evergreen -> "Evergreen"
    AchievementId.DeepRoots -> "Deep Roots"
    AchievementId.LongSiesta -> "Long Siesta"
    AchievementId.RiverCrossing -> "River Crossing"
    AchievementId.JungleTrek -> "Jungle Trek"
    AchievementId.GrandTour -> "Grand Tour"
})

fun AchievementId.detail(c: Context): String = c.tr(when (this) {
    AchievementId.FirstSteps -> "Finish your first walk."
    AchievementId.SlowAndSteady -> "Walk 30 minutes in one go."
    AchievementId.BranchToBranch -> "Walk 60 minutes in one go."
    AchievementId.ThreeToed -> "Walk 3 times in one week."
    AchievementId.LeafEater -> "Reach your weekly goals."
    AchievementId.HangingOn -> "Walk in 4 weeks in a row."
    AchievementId.TreetopHabit -> "Reach your weekly goals 3 weeks in a row."
    AchievementId.AroundTheTree -> "Walk 10 km in total."
    AchievementId.SlothMarathon -> "Walk 42.2 km in total."
    AchievementId.CanopyCrossing -> "Walk 100 km in total."
    AchievementId.Unhurried -> "Spend 10 hours walking in total."
    AchievementId.NightShift -> "Start a walk after 9 pm."
    AchievementId.EarlySloth -> "Start a walk before 9 am."
    AchievementId.FarFromTrunk -> "Walk 5 km in one go."
    AchievementId.EndlessBranch -> "Walk 2 hours in one go."
    AchievementId.RegularVisitor -> "Finish 10 walks."
    AchievementId.TreeDweller -> "Finish 50 walks."
    AchievementId.OldGrowth -> "Finish 100 walks."
    AchievementId.LazySunday -> "Take a walk on a Sunday."
    AchievementId.Evergreen -> "Walk in 12 weeks in a row."
    AchievementId.DeepRoots -> "Reach your weekly goals 8 weeks in a row."
    AchievementId.LongSiesta -> "Spend 50 hours walking in total."
    AchievementId.RiverCrossing -> "Walk 250 km in total."
    AchievementId.JungleTrek -> "Walk 500 km in total."
    AchievementId.GrandTour -> "Walk 1,000 km in total."
})

fun AnimalId.title(c: Context): String = c.tr(when (this) {
    AnimalId.Sloth -> "Sloth"
    AnimalId.Snail -> "Snail"
    AnimalId.Tortoise -> "Tortoise"
    AnimalId.Koala -> "Koala"
    AnimalId.Capybara -> "Capybara"
    AnimalId.Penguin -> "Penguin"
})

fun AnimalId.walkingLabel(c: Context): String = c.tr(when (this) {
    AnimalId.Sloth -> "A sloth walking"
    AnimalId.Snail -> "A snail walking"
    AnimalId.Tortoise -> "A tortoise walking"
    AnimalId.Koala -> "A koala walking"
    AnimalId.Capybara -> "A capybara walking"
    AnimalId.Penguin -> "A penguin walking"
})

fun AnimalId.sleepingLabel(c: Context): String = c.tr(when (this) {
    AnimalId.Sloth -> "A sloth sleeping"
    AnimalId.Snail -> "A snail sleeping"
    AnimalId.Tortoise -> "A tortoise sleeping"
    AnimalId.Koala -> "A koala sleeping"
    AnimalId.Capybara -> "A capybara sleeping"
    AnimalId.Penguin -> "A penguin sleeping"
})

/** The unlock requirement, e.g. "Walk 10 km in total." */
fun AnimalId.detail(c: Context): String = c.tr(when (this) {
    AnimalId.Sloth -> "Your first companion."
    AnimalId.Snail -> "Walk 10 km in total."
    AnimalId.Tortoise -> "Walk 25 km in total."
    AnimalId.Koala -> "Walk 50 km in total."
    AnimalId.Capybara -> "Walk 75 km in total."
    AnimalId.Penguin -> "Walk 100 km in total."
})

/** The short encouragement under the rings, worded separately for each count so every language can use its plurals. */
object GoalMessage {
    fun text(c: Context, walks: Int, minutes: Int, goalWalks: Int, goalMinutes: Int): String {
        if (walks >= goalWalks && minutes >= goalMinutes) return c.tr("Goal reached. Your companion is proud of you.")
        val walksLeft = maxOf(0, goalWalks - walks)
        val minutesLeft = maxOf(0, goalMinutes - minutes)
        return when {
            walksLeft == 0 -> c.tr("%@ to go. No rush.", c.trPlural("%lld more minutes", minutesLeft))
            minutesLeft == 0 -> c.tr("%@ to go. No rush.", c.trPlural("%lld more walks", walksLeft))
            else -> c.tr("%@ and %@ to go. No rush.", c.trPlural("%lld more walks", walksLeft), c.trPlural("%lld more minutes", minutesLeft))
        }
    }
}

object WalkFormat {
    /** "32 min, 10 s" style, for lists. */
    fun duration(c: Context, seconds: Double): String {
        val total = Math.round(seconds)
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        val parts = buildList {
            if (h > 0) add("$h h")
            if (m > 0) add("$m min")
            if (s > 0 || isEmpty()) add("$s s")
        }
        return parts.take(2).joinToString(" ")
    }

    /** Whole minutes as "1:05 h", or "32 min" under an hour, for tight spaces. */
    fun durationMinutes(seconds: Double): String {
        val minutes = Math.round(seconds / 60).toInt()
        if (minutes < 60) return "$minutes min"
        return String.format(Locale.ROOT, "%d:%02d h", minutes / 60, minutes % 60)
    }

    /** "0:32:10" style, for the detail. */
    fun clock(seconds: Double): String {
        val t = Math.round(seconds)
        return String.format(Locale.ROOT, "%d:%02d:%02d", t / 3600, t % 3600 / 60, t % 60)
    }

    fun clockShort(seconds: Int): String = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
