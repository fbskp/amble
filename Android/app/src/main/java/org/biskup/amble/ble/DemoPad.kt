package org.biskup.amble.ble

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.biskup.amble.core.ControlPointResponse
import org.biskup.amble.core.FtmsCommand
import org.biskup.amble.core.MachineStatus
import org.biskup.amble.core.SpeedRange
import org.biskup.amble.core.TrainingStatus
import org.biskup.amble.core.TreadmillData

/**
 * A simulated walking pad for demo mode (people without a pad, reviewers, screenshots).
 * It follows the behaviour observed on the real pad: a short countdown after Start, speed that ramps
 * gradually, a ramp-down after Stop, and Pause that reports idle plus "paused". It never touches Bluetooth.
 */
class DemoPad(private val scope: CoroutineScope) {
    var onData: (TreadmillData) -> Unit = {}
    var onTraining: (TrainingStatus) -> Unit = {}
    var onMachine: (MachineStatus) -> Unit = {}

    private sealed class Phase {
        data object Idle : Phase()
        data class Countdown(val left: Double) : Phase()
        data object Running : Phase()
        data object Stopping : Phase()
        data object Paused : Phase()
    }

    private var phase: Phase = Phase.Idle
    private var speed = 0.0
    private var target = START_SPEED

    // Counters carry on between walks, like the real pad's.
    private var distance = 120.0
    private var seconds = 436.0
    private var kcal = 0.0
    private var job: Job? = null

    fun begin() {
        onTraining(TrainingStatus.Idle)
        emit()
        job = scope.launch {
            while (isActive) {
                delay(500)
                step()
            }
        }
    }

    fun end() {
        job?.cancel()
        job = null
    }

    /** Handles a Control Point command and returns the result code the pad would answer with. */
    fun handle(command: FtmsCommand): ControlPointResponse.Result {
        when (command) {
            FtmsCommand.RequestControl, FtmsCommand.Reset -> return ControlPointResponse.Result.SUCCESS
            FtmsCommand.Start -> {
                when (phase) {
                    Phase.Idle, Phase.Paused -> {
                        phase = Phase.Countdown(COUNTDOWN)
                        onMachine(MachineStatus.Started)
                        onTraining(TrainingStatus.PreWorkout)
                    }
                    Phase.Stopping -> return ControlPointResponse.Result.OPERATION_FAILED
                    else -> {}
                }
                return ControlPointResponse.Result.SUCCESS
            }
            is FtmsCommand.SetTargetSpeed -> {
                return when (phase) {
                    is Phase.Countdown, Phase.Running -> {
                        target = RANGE.normalized(command.kmh)
                        onMachine(MachineStatus.TargetSpeedChanged(target))
                        ControlPointResponse.Result.SUCCESS
                    }
                    else -> ControlPointResponse.Result.OPERATION_FAILED
                }
            }
            FtmsCommand.Pause -> {
                if (phase != Phase.Running) return ControlPointResponse.Result.OPERATION_FAILED
                phase = Phase.Paused
                onMachine(MachineStatus.Paused)
                onTraining(TrainingStatus.Idle)
                return ControlPointResponse.Result.SUCCESS
            }
            FtmsCommand.Stop -> {
                when (phase) {
                    is Phase.Countdown, Phase.Running -> {
                        phase = Phase.Stopping
                        target = START_SPEED
                        onMachine(MachineStatus.Stopped)
                        onTraining(TrainingStatus.PostWorkout)
                    }
                    Phase.Paused -> {
                        phase = Phase.Idle
                        speed = 0.0
                        target = START_SPEED
                        onMachine(MachineStatus.Stopped)
                        onTraining(TrainingStatus.Idle)
                    }
                    else -> {}
                }
                return ControlPointResponse.Result.SUCCESS
            }
        }
        @Suppress("UNREACHABLE_CODE")
        return ControlPointResponse.Result.SUCCESS
    }

    private fun step() {
        val dt = TICK
        when (val p = phase) {
            Phase.Idle -> {}
            is Phase.Countdown -> {
                if (p.left - dt <= 0) {
                    phase = Phase.Running
                    onTraining(TrainingStatus.ManualMode)
                } else phase = Phase.Countdown(p.left - dt)
            }
            Phase.Running -> speed = ramp(speed, target)
            Phase.Stopping -> {
                speed = ramp(speed, 0.0)
                if (speed == 0.0) {
                    phase = Phase.Idle
                    onTraining(TrainingStatus.Idle)
                }
            }
            Phase.Paused -> speed = ramp(speed, 0.0)
        }
        // Distance and energy follow the belt; time only counts while the walk is on.
        distance += speed / 3.6 * dt
        kcal += speed * 0.0097 * dt   // about 0.5 kcal per kg and km, for 70 kg
        if (phase == Phase.Running || phase == Phase.Stopping) seconds += dt
        emit()
    }

    /** Moves 0.1 km/h per tick, like the real pad's slow ramp. */
    private fun ramp(value: Double, goal: Double): Double {
        val next = if (value < goal) minOf(goal, value + 0.1) else maxOf(goal, value - 0.1)
        return Math.round(next * 10) / 10.0
    }

    private fun emit() {
        onData(
            TreadmillData(
                speedKmh = speed, totalDistanceMeters = distance.toInt(),
                energyTotalKcal = kcal.toInt(), elapsedSeconds = seconds.toInt(),
            ),
        )
    }

    companion object {
        private const val START_SPEED = 1.0
        private const val TICK = 0.5
        private const val COUNTDOWN = 3.5
        private val RANGE = SpeedRange.SportstechPad
    }
}
