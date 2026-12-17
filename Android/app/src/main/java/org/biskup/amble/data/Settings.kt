package org.biskup.amble.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.biskup.amble.core.AnimalId
import kotlin.reflect.KProperty

/** A value kept in SharedPreferences that Compose watches. */
class PrefState<T>(
    private val sp: SharedPreferences,
    private val key: String,
    default: T,
    private val read: (SharedPreferences, String, T) -> T,
    private val write: (SharedPreferences.Editor, String, T) -> Unit,
) {
    private var state by mutableStateOf(read(sp, key, default))

    operator fun getValue(thisRef: Any?, property: KProperty<*>): T = state
    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        state = value
        sp.edit().also { write(it, key, value) }.apply()
    }
}

/** Which units Amble shows. The pad itself always works in km/h; only the display changes. */
enum class UnitChoice(val id: String) {
    Automatic("automatic"), Metric("metric"), Imperial("imperial");

    companion object { fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: Automatic }
}

/** Where the step length comes from. */
enum class StrideSource(val id: String) {
    Height("height"), Manual("manual");

    companion object { fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: Height }
}

/** Everything the user can set, and a few flags the app remembers. Each value is saved as soon as it changes. */
class Settings(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("amble", Context.MODE_PRIVATE)

    private fun bool(key: String, default: Boolean) = PrefState(sp, key, default, { s, k, d -> s.getBoolean(k, d) }, { e, k, v -> e.putBoolean(k, v) })
    private fun int(key: String, default: Int) = PrefState(sp, key, default, { s, k, d -> s.getInt(k, d) }, { e, k, v -> e.putInt(k, v) })
    private fun double(key: String, default: Double) = PrefState(sp, key, default,
        { s, k, d -> if (s.contains(k)) java.lang.Double.longBitsToDouble(s.getLong(k, 0)) else d },
        { e, k, v -> e.putLong(k, java.lang.Double.doubleToRawLongBits(v)) })
    private fun string(key: String, default: String) = PrefState(sp, key, default, { s, k, d -> s.getString(k, d) ?: d }, { e, k, v -> e.putString(k, v) })

    // Weekly goals
    var goalWalks by int("goalWalks", 3)
    var goalMinutes by int("goalMinutes", 90)

    // Step length
    private var strideSourceId by string("strideSource", "height")
    var strideSource: StrideSource
        get() = StrideSource.fromId(strideSourceId)
        set(value) { strideSourceId = value.id }
    var heightCm by double("heightCm", 170.0)
    var manualStrideCm by double("manualStrideCm", 70.0)
    var strideConfirmed by bool("strideConfirmed", false)

    // Display and companion
    private var unitChoiceId by string("units", "automatic")
    var unitChoice: UnitChoice
        get() = UnitChoice.fromId(unitChoiceId)
        set(value) { unitChoiceId = value.id }
    var bubblesOn by bool("showNudgeBubbles", true)
    private var companionId by string("companion", "sloth")
    var companion: AnimalId
        get() = AnimalId.fromId(companionId) ?: AnimalId.Sloth
        set(value) { companionId = value.id }

    // Reminder
    var reminderOn by bool("reminderEnabled", false)
    var reminderMinutes by int("reminderMinutes", 18 * 60)

    // Pad
    var manualMode by bool("manualMode", false)
    var disconnectWhenIdle by bool("disconnectWhenIdle", false)

    // Remembered state
    var onboardingVersion by int("onboardingVersion", 0)
    var achievementsInitialised by bool("achievementsInitialised", false)
    var debugDistanceKm by double("debugDistanceKm", 0.0)

    val isOnboarded: Boolean get() = onboardingVersion >= ONBOARDING_VERSION

    companion object {
        /** Raise this when the safety notice changes materially, so everyone has to read and accept it again. */
        const val ONBOARDING_VERSION = 1
    }
}
