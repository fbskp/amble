package org.biskup.amble.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import org.biskup.amble.core.AnimalId
import org.biskup.amble.data.tr

/** What the companion is up to, which decides what it may say. */
sealed class NudgeContext {
    enum class Pace { Slow, Medium, Fast }
    data class Idle(val goalsMet: Boolean) : NudgeContext()
    data class Walking(val pace: Pace) : NudgeContext()
    data object Paused : NudgeContext()

    companion object {
        fun walking(speedKmh: Double) = Walking(if (speedKmh < 2) Pace.Slow else if (speedKmh < 4) Pace.Medium else Pace.Fast)
    }
}

/** Short, gentle one-liners from the companion. They never talk about health or push: this is a calm app. */
object Nudges {
    /** English keys of the lines; [line] returns the translated text. */
    fun keyFor(context: NudgeContext, companion: AnimalId, avoiding: String?): String {
        var pool = lines(context)
        if (context == NudgeContext.Idle(goalsMet = false)) pool = pool + quips(companion)
        val fresh = pool.filter { it != avoiding }
        return (fresh.ifEmpty { pool }).random()
    }

    private fun lines(context: NudgeContext): List<String> = when (context) {
        is NudgeContext.Idle -> if (!context.goalsMet) listOf(
            "Zzz... oh, hi! Shall we go for a stroll?",
            "I could go for a walk. Or a nap. The belt does look inviting, though.",
            "No pressure. Well, maybe a little. The gentle kind.",
            "Every great journey begins with one very slow step.",
            "I'm not lazy. I'm energy-efficient.",
            "Even five minutes would make me so proud.",
        ) else listOf(
            "Weekly goals done! I'm so proud I need a nap.",
            "Goals reached. Everything from here on is a bonus.",
            "You did it! Time for a celebratory snooze.",
            "Look at you, overachieving at a leisurely pace.",
        )
        is NudgeContext.Walking -> when (context.pace) {
            NudgeContext.Pace.Slow -> listOf(
                "Ah, the perfect speed. Fast enough to count, slow enough to enjoy.",
                "Slow and steady wins... something. I forget what.",
                "Look at us go! Mostly forwards.",
                "No rush. We'll get there when we get there.",
            )
            NudgeContext.Pace.Medium -> listOf(
                "Nice rhythm! I'm getting a little excited. Don't tell anyone.",
                "Left, right, left... wait, where was I? Left?",
                "Feel that breeze? That's us!",
                "Look at those steps. Very professional.",
            )
            NudgeContext.Pace.Fast -> listOf(
                "Whoa, speedy! Are we being chased?",
                "This is the fastest I've moved all year.",
                "I didn't know I could go this fast. It's a bit scary.",
                "Careful, at this speed I might actually break a sweat.",
            )
        }
        NudgeContext.Paused -> listOf(
            "Quick break? I'm all for it.",
            "Paused. My favourite button.",
            "Take your time. I always do.",
            "Breathe. Sip some water. Admire the belt.",
        )
    }

    /** One line each that only this animal would say, added to the idle pool. */
    private fun quips(animal: AnimalId): List<String> = when (animal) {
        AnimalId.Sloth -> listOf("Fun fact: I only climb down from my tree once a week.")
        AnimalId.Snail -> listOf("I carry my whole house around. You only need a water bottle.")
        AnimalId.Tortoise -> listOf("I've seen a lot of years go by. Trust me, there's no hurry.")
        AnimalId.Koala -> listOf("I sleep twenty hours a day, so a walk is a big deal for me.")
        AnimalId.Capybara -> listOf("Everyone is welcome on this belt. Even oranges.")
        AnimalId.Penguin -> listOf("I can't fly, but I can walk for miles. Waddling counts.")
    }

    fun line(c: Context, key: String): String = c.tr(key)
}

/**
 * Every so often the companion says something for a few seconds. Restarts when what it is doing changes.
 * Returns the line to show, or null.
 */
@Composable
fun rememberNudge(context: NudgeContext, companion: () -> AnimalId, enabled: Boolean): String? {
    val c = LocalContext.current
    var bubble by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(context, enabled) {
        bubble = null
        if (!enabled) return@LaunchedEffect
        var last: String? = null
        var wait = 2.5
        while (true) {
            delay((wait * 1000).toLong())
            val key = Nudges.keyFor(context, companion(), last)
            last = key
            bubble = Nudges.line(c, key)
            delay(7000)
            bubble = null
            wait = 40.0
        }
    }
    return bubble
}
