package org.biskup.amble.core

/** Little-endian cursor over a byte buffer. Every read returns null when the buffer is too short. */
class ByteReader(private val bytes: ByteArray) {
    private var index = 0
    val remaining: Int get() = bytes.size - index

    fun u8(): Int? {
        if (remaining < 1) return null
        return (bytes[index++].toInt() and 0xFF)
    }

    fun u16(): Int? {
        if (remaining < 2) return null
        val v = (bytes[index].toInt() and 0xFF) or ((bytes[index + 1].toInt() and 0xFF) shl 8)
        index += 2
        return v
    }

    fun i16(): Int? = u16()?.toShort()?.toInt()

    fun u24(): Int? {
        if (remaining < 3) return null
        val v = (bytes[index].toInt() and 0xFF) or ((bytes[index + 1].toInt() and 0xFF) shl 8) or
            ((bytes[index + 2].toInt() and 0xFF) shl 16)
        index += 3
        return v
    }

    fun u32(): Long? {
        if (remaining < 4) return null
        var v = 0L
        for (i in 0 until 4) v = v or ((bytes[index + i].toLong() and 0xFF) shl (8 * i))
        index += 4
        return v
    }
}

/** Standard Bluetooth SIG UUIDs used by the pad. */
object FtmsUuid {
    const val SERVICE = "00001826-0000-1000-8000-00805f9b34fb"
    const val TREADMILL_DATA = "00002acd-0000-1000-8000-00805f9b34fb"
    const val FEATURE = "00002acc-0000-1000-8000-00805f9b34fb"
    const val SUPPORTED_SPEED_RANGE = "00002ad4-0000-1000-8000-00805f9b34fb"
    const val TRAINING_STATUS = "00002ad3-0000-1000-8000-00805f9b34fb"
    const val MACHINE_STATUS = "00002ada-0000-1000-8000-00805f9b34fb"
    const val CONTROL_POINT = "00002ad9-0000-1000-8000-00805f9b34fb"
    const val CCCD = "00002902-0000-1000-8000-00805f9b34fb"
}

/** One decoded FTMS Treadmill Data notification (characteristic 0x2ACD). Fields the pad does not send are null. */
data class TreadmillData(
    val speedKmh: Double? = null,
    val averageSpeedKmh: Double? = null,
    val totalDistanceMeters: Int? = null,
    val inclinationPercent: Double? = null,
    val rampAngleDegrees: Double? = null,
    val energyTotalKcal: Int? = null,
    val energyPerHourKcal: Int? = null,
    val energyPerMinuteKcal: Int? = null,
    val heartRateBpm: Int? = null,
    val elapsedSeconds: Int? = null,
    val remainingSeconds: Int? = null,
) {
    /**
     * This packet on top of earlier values. FTMS pads may split their data over several packets
     * ("More Data" flag), so a field missing from one packet keeps its last known value.
     */
    fun mergedOver(previous: TreadmillData) = TreadmillData(
        speedKmh ?: previous.speedKmh,
        averageSpeedKmh ?: previous.averageSpeedKmh,
        totalDistanceMeters ?: previous.totalDistanceMeters,
        inclinationPercent ?: previous.inclinationPercent,
        rampAngleDegrees ?: previous.rampAngleDegrees,
        energyTotalKcal ?: previous.energyTotalKcal,
        energyPerHourKcal ?: previous.energyPerHourKcal,
        energyPerMinuteKcal ?: previous.energyPerMinuteKcal,
        heartRateBpm ?: previous.heartRateBpm,
        elapsedSeconds ?: previous.elapsedSeconds,
        remainingSeconds ?: previous.remainingSeconds,
    )

    companion object {
        /** Parses a Treadmill Data packet. Returns null if the packet is truncated. */
        fun parse(data: ByteArray): TreadmillData? {
            val r = ByteReader(data)
            val flags = r.u16() ?: return null
            fun has(bit: Int) = flags and (1 shl bit) != 0

            var speed: Double? = null
            var avg: Double? = null
            var distance: Int? = null
            var incl: Double? = null
            var ramp: Double? = null
            var eTotal: Int? = null
            var ePerHour: Int? = null
            var ePerMin: Int? = null
            var hr: Int? = null
            var elapsed: Int? = null
            var remaining: Int? = null

            // Bit 0 is "More Data": speed is present when it is CLEAR.
            if (!has(0)) speed = (r.u16() ?: return null) / 100.0
            if (has(1)) avg = (r.u16() ?: return null) / 100.0
            if (has(2)) distance = r.u24() ?: return null
            if (has(3)) {
                val i = r.i16() ?: return null
                val a = r.i16() ?: return null
                incl = i / 10.0
                ramp = a / 10.0
            }
            if (has(4)) { r.u16() ?: return null; r.u16() ?: return null }   // elevation gain: skipped
            if (has(5)) r.u8() ?: return null                                // instantaneous pace: skipped
            if (has(6)) r.u8() ?: return null                                // average pace: skipped
            if (has(7)) {
                val total = r.u16() ?: return null
                val perHour = r.u16() ?: return null
                val perMin = r.u8() ?: return null
                // 0xFFFF / 0xFF mean "data not available".
                eTotal = if (total == 0xFFFF) null else total
                ePerHour = if (perHour == 0xFFFF) null else perHour
                ePerMin = if (perMin == 0xFF) null else perMin
            }
            if (has(8)) { val v = r.u8() ?: return null; hr = if (v == 0) null else v }
            if (has(9)) r.u8() ?: return null                                // metabolic equivalent: skipped
            if (has(10)) elapsed = r.u16() ?: return null
            if (has(11)) remaining = r.u16() ?: return null
            // Bit 12 (force on belt / power) is last, so there is no need to consume it.
            return TreadmillData(speed, avg, distance, incl, ramp, eTotal, ePerHour, ePerMin, hr, elapsed, remaining)
        }
    }
}

/** Commands written to the Fitness Machine Control Point (0x2AD9). */
sealed class FtmsCommand {
    abstract val encoded: ByteArray
    val opcode: Int get() = encoded[0].toInt() and 0xFF

    data object RequestControl : FtmsCommand() { override val encoded = byteArrayOf(0x00) }
    data object Reset : FtmsCommand() { override val encoded = byteArrayOf(0x01) }
    data class SetTargetSpeed(val kmh: Double) : FtmsCommand() {
        override val encoded: ByteArray
            get() {
                // uint16, resolution 0.01 km/h, little-endian.
                val raw = Math.round(kmh * 100).coerceIn(0, 0xFFFF).toInt()
                return byteArrayOf(0x02, (raw and 0xFF).toByte(), (raw shr 8).toByte())
            }
    }
    data object Start : FtmsCommand() { override val encoded = byteArrayOf(0x07) }
    data object Stop : FtmsCommand() { override val encoded = byteArrayOf(0x08, 0x01) }
    data object Pause : FtmsCommand() { override val encoded = byteArrayOf(0x08, 0x02) }
}

/** Indication received on the Control Point after a write: `80 <request opcode> <result>`. */
class ControlPointResponse(val requestOpcode: Int, val rawResult: Int) {
    enum class Result(val code: Int) {
        SUCCESS(1), NOT_SUPPORTED(2), INVALID_PARAMETER(3), OPERATION_FAILED(4), CONTROL_NOT_PERMITTED(5)
    }

    val result: Result? get() = Result.entries.firstOrNull { it.code == rawResult }

    companion object {
        fun parse(data: ByteArray): ControlPointResponse? {
            if (data.size < 3 || (data[0].toInt() and 0xFF) != 0x80) return null
            return ControlPointResponse(data[1].toInt() and 0xFF, data[2].toInt() and 0xFF)
        }
    }
}

/** Supported Speed Range (0x2AD4): min, max, increment in km/h. */
data class SpeedRange(val min: Double, val max: Double, val step: Double) {
    /** One press of a speed button: at least the pad's own step, so a pad with coarser steps still moves. */
    fun stepped(from: Double, by: Double): Double {
        val size = maxOf(kotlin.math.abs(by), step)
        return normalized(from + if (by < 0) -size else size)
    }

    /**
     * Round speeds inside the range for quick-pick buttons, in the unit shown ([kmPerUnit] 1 for km/h,
     * [KM_PER_MILE] for mph). Whole values, or halves when there would be fewer than four whole ones;
     * thinned out evenly when there are more than [limit].
     */
    fun quickSpeeds(limit: Int = 6, kmPerUnit: Double = 1.0): List<Double> {
        val low = min / kmPerUnit
        val high = max / kmPerUnit
        fun values(size: Double): List<Double> {
            val result = mutableListOf<Double>()
            var v = maxOf(1.0, Math.ceil(low / size) * size)
            while (v <= high + 1e-9) { result += v; v += size }
            return result
        }
        var all = values(1.0)
        if (all.size < 4) all = values(0.5)
        if (all.isEmpty()) return listOf(Math.round(normalized(min) / kmPerUnit * 10) / 10.0)
        val every = maxOf(1, Math.ceil(all.size.toDouble() / maxOf(1, limit)).toInt())
        return all.filterIndexed { i, _ -> i % every == 0 }
    }

    /**
     * One press of a speed button in the unit shown. In mph the target is the next round tenth of a mile per
     * hour, as close as the pad's own steps allow; the pad always moves at least one of its steps.
     */
    fun stepped(from: Double, by: Double, kmPerUnit: Double): Double {
        if (kmPerUnit == 1.0 || by == 0.0) return stepped(from, by)
        val grid = kotlin.math.abs(by)
        val shown = Math.round(from / kmPerUnit / grid) * grid
        val target = normalized((shown + by) * kmPerUnit)
        return if (target == normalized(from)) stepped(from, by) else target
    }

    /** Clamps to the range and snaps to the step size. */
    fun normalized(kmh: Double): Double {
        val clamped = maxOf(min, minOf(max, kmh))
        val snapped = min + Math.round((clamped - min) / step) * step
        return Math.round(snapped * 100) / 100.0
    }

    companion object {
        /** Kilometres in one mile, for showing speeds in mph. */
        const val KM_PER_MILE = 1.609344

        /** The range reported by the Sportstech pad (1.0 to 6.0 km/h in 0.1 steps). */
        val SportstechPad = SpeedRange(1.0, 6.0, 0.1)

        fun parse(data: ByteArray): SpeedRange? {
            val r = ByteReader(data)
            val lo = r.u16() ?: return null
            val hi = r.u16() ?: return null
            val inc = r.u16() ?: return null
            if (inc <= 0) return null
            return SpeedRange(lo / 100.0, hi / 100.0, inc / 100.0)
        }
    }
}

/** Fitness Machine Feature (0x2ACC): what the pad says it can report and what it lets a client set. */
data class FtmsFeatures(val machine: Long, val targetSettings: Long) {
    private fun machineHas(bit: Int) = machine and (1L shl bit) != 0L
    private fun targetHas(bit: Int) = targetSettings and (1L shl bit) != 0L

    val reportsAverageSpeed get() = machineHas(0)
    val reportsTotalDistance get() = machineHas(2)
    val reportsStepCount get() = machineHas(6)
    val reportsEnergy get() = machineHas(9)
    val reportsHeartRate get() = machineHas(10)
    val reportsElapsedTime get() = machineHas(12)
    val canSetSpeed get() = targetHas(0)
    val canSetInclination get() = targetHas(1)

    companion object {
        fun parse(data: ByteArray): FtmsFeatures? {
            val r = ByteReader(data)
            val m = r.u32() ?: return null
            val t = r.u32() ?: return null
            return FtmsFeatures(m, t)
        }
    }
}

/** Training Status (0x2AD3): `<flags> <status>`. The status byte is the second byte. */
sealed class TrainingStatus {
    data object Idle : TrainingStatus()          // 0x01
    data object ManualMode : TrainingStatus()    // 0x0D, belt running (Quick Start)
    data object PreWorkout : TrainingStatus()    // 0x0E, countdown after Start
    data object PostWorkout : TrainingStatus()   // 0x0F, belt ramping down
    data class Other(val code: Int) : TrainingStatus()

    companion object {
        fun parse(data: ByteArray): TrainingStatus? {
            if (data.size < 2) return null
            return when (val b = data[1].toInt() and 0xFF) {
                0x01 -> Idle
                0x0D -> ManualMode
                0x0E -> PreWorkout
                0x0F -> PostWorkout
                else -> Other(b)
            }
        }
    }
}

/** Fitness Machine Status (0x2ADA). */
sealed class MachineStatus {
    data object Reset : MachineStatus()
    data object Stopped : MachineStatus()      // by user: `02 01`
    data object Paused : MachineStatus()       // by user: `02 02`
    data object SafetyKeyStop : MachineStatus()
    data object Started : MachineStatus()      // `04`
    data class TargetSpeedChanged(val kmh: Double) : MachineStatus()
    data class Other(val code: Int) : MachineStatus()

    companion object {
        fun parse(data: ByteArray): MachineStatus? {
            if (data.isEmpty()) return null
            return when (val op = data[0].toInt() and 0xFF) {
                0x01 -> Reset
                0x02 -> {
                    if (data.size < 2) return null
                    if ((data[1].toInt() and 0xFF) == 0x02) Paused else Stopped
                }
                0x03 -> SafetyKeyStop
                0x04 -> Started
                0x05 -> {
                    if (data.size < 3) return null
                    TargetSpeedChanged((((data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8))) / 100.0)
                }
                else -> Other(op)
            }
        }
    }
}
