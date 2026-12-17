package org.biskup.amble.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.biskup.amble.core.StepModel

/**
 * The user's step length at normal walking pace, from their height (about 41%) or entered by hand.
 * The height can be read from Health Connect.
 */
class StrideSettings(private val settings: Settings, private val health: HealthConnectWriter) {
    var healthHeightCm by mutableStateOf<Double?>(null)
        private set
    var healthChecked by mutableStateOf(false)
        private set

    var source: StrideSource
        get() = settings.strideSource
        set(value) { settings.strideSource = value }
    var heightCm: Double
        get() = settings.heightCm
        set(value) { settings.heightCm = value }
    var manualStrideCm: Double
        get() = settings.manualStrideCm
        set(value) { settings.manualStrideCm = value }
    val isConfirmed: Boolean get() = settings.strideConfirmed

    /** Typical walking step length is about 41% of body height. */
    val heightBasedStrideMeters: Double get() = StepModel.forHeight(heightCm / 100).referenceStepLength

    /** Step length at a normal walking pace. The step model shortens it for slower belt speeds. */
    val strideMeters: Double
        get() = when (source) {
            StrideSource.Height -> heightBasedStrideMeters
            StrideSource.Manual -> manualStrideCm / 100
        }

    val stepModel: StepModel get() = StepModel(strideMeters)

    /** True once Health Connect has been asked and the user still has to confirm a value. */
    val needsSetup: Boolean get() = healthChecked && !isConfirmed

    fun confirm() { settings.strideConfirmed = true }

    /** Reads the height from Health Connect. On the first run, takes it as the starting value. */
    suspend fun refreshFromHealth() {
        val height = health.readHeightCm()
        healthHeightCm = height
        healthChecked = true
        if (!isConfirmed && height != null) {
            source = StrideSource.Height
            heightCm = Math.round(height).toDouble()
        }
    }

    companion object {
        val HEIGHT_RANGE = 120.0..220.0
        val STRIDE_RANGE = 30.0..100.0
    }
}
