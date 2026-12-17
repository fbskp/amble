package org.biskup.amble.core

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

private fun bytes(hex: String) = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

/** Ports of the Swift tests of AmbleCore: the Android core must behave exactly like the iOS one. */
class FtmsTests {
    @Test fun decodesRunningPacket() {
        val d = TreadmillData.parse(bytes("84 05 2c 01 93 00 00 06 00 31 00 00 00 e3 01"))!!
        assertEquals(3.0, d.speedKmh!!, 0.0)
        assertEquals(147, d.totalDistanceMeters)
        assertEquals(6, d.energyTotalKcal)
        assertEquals(49, d.energyPerHourKcal)
        assertEquals(0, d.energyPerMinuteKcal)
        assertNull(d.heartRateBpm)
        assertEquals(483, d.elapsedSeconds)
        assertNull(d.inclinationPercent)
    }

    @Test fun decodesIdleAndSlow() {
        val idle = TreadmillData.parse(bytes("84 05 00 00 79 00 00 05 00 2c 00 00 00 b4 01"))!!
        assertEquals(0.0, idle.speedKmh!!, 0.0); assertEquals(121, idle.totalDistanceMeters); assertEquals(436, idle.elapsedSeconds)
        val slow = TreadmillData.parse(bytes("84 05 64 00 1f 00 00 01 00 2a 00 00 00 6e 00"))!!
        assertEquals(1.0, slow.speedKmh!!, 0.0); assertEquals(31, slow.totalDistanceMeters); assertEquals(110, slow.elapsedSeconds)
    }

    @Test fun rejectsTruncated() {
        assertNull(TreadmillData.parse(bytes("84 05 2c 01 93 00")))
        assertNull(TreadmillData.parse(bytes("84")))
        assertNull(TreadmillData.parse(ByteArray(0)))
    }

    @Test fun moreDataFlag() {
        val d = TreadmillData.parse(bytes("0b 00 c8 00 0a 00 00 00"))!!
        assertNull(d.speedKmh); assertEquals(2.0, d.averageSpeedKmh!!, 0.0); assertEquals(1.0, d.inclinationPercent!!, 0.0)
    }

    @Test fun encodesCommands() {
        assertArrayEquals(bytes("00"), FtmsCommand.RequestControl.encoded)
        assertArrayEquals(bytes("07"), FtmsCommand.Start.encoded)
        assertArrayEquals(bytes("08 01"), FtmsCommand.Stop.encoded)
        assertArrayEquals(bytes("08 02"), FtmsCommand.Pause.encoded)
        assertArrayEquals(bytes("01"), FtmsCommand.Reset.encoded)
        assertArrayEquals(bytes("02 c8 00"), FtmsCommand.SetTargetSpeed(2.0).encoded)
        assertArrayEquals(bytes("02 64 00"), FtmsCommand.SetTargetSpeed(1.0).encoded)
        assertArrayEquals(bytes("02 ff 00"), FtmsCommand.SetTargetSpeed(2.55).encoded)
    }

    @Test fun decodesResponsesAndRange() {
        val ok = ControlPointResponse.parse(bytes("80 07 01"))!!
        assertEquals(7, ok.requestOpcode); assertEquals(ControlPointResponse.Result.entries.first { it.code == 1 }, ok.result)
        assertNull(ControlPointResponse.parse(bytes("80 07")))
        assertNull(ControlPointResponse.parse(bytes("07 07 01")))
        assertEquals(SpeedRange.SportstechPad, SpeedRange.parse(bytes("64 00 58 02 0a 00")))
    }

    @Test fun normalizesAndSteps() {
        val r = SpeedRange.SportstechPad
        assertEquals(1.0, r.normalized(0.2), 0.0); assertEquals(6.0, r.normalized(9.0), 0.0)
        assertEquals(2.3, r.normalized(2.34), 0.0); assertEquals(2.4, r.normalized(2.36), 0.0)
        val coarse = SpeedRange(1.0, 6.0, 0.5)
        assertEquals(2.5, coarse.stepped(2.0, 0.1), 0.0); assertEquals(1.5, coarse.stepped(2.0, -0.1), 0.0)
        assertEquals(2.1, r.stepped(2.0, 0.1), 1e-9); assertEquals(6.0, r.stepped(6.0, 0.1), 0.0)
        assertEquals(1.0, r.stepped(1.0, -0.1), 0.0); assertEquals(1.0, r.stepped(0.0, 0.1), 0.0)
    }

    @Test fun statuses() {
        assertEquals(TrainingStatus.Idle, TrainingStatus.parse(bytes("01 01")))
        assertEquals(TrainingStatus.PreWorkout, TrainingStatus.parse(bytes("01 0e")))
        assertEquals(TrainingStatus.ManualMode, TrainingStatus.parse(bytes("01 0d")))
        assertEquals(TrainingStatus.PostWorkout, TrainingStatus.parse(bytes("01 0f")))
        assertNull(TrainingStatus.parse(bytes("01")))
        assertEquals(MachineStatus.Started, MachineStatus.parse(bytes("04")))
        assertEquals(MachineStatus.Stopped, MachineStatus.parse(bytes("02 01")))
        assertEquals(MachineStatus.Paused, MachineStatus.parse(bytes("02 02")))
        assertEquals(MachineStatus.TargetSpeedChanged(2.0), MachineStatus.parse(bytes("05 c8 00")))
        assertNull(MachineStatus.parse(ByteArray(0)))
    }

    @Test fun features() {
        val f = FtmsFeatures.parse(bytes("04 12 00 00 01 00 00 00"))!!
        assertTrue(f.reportsTotalDistance); assertTrue(f.reportsEnergy); assertTrue(f.reportsElapsedTime)
        assertFalse(f.reportsStepCount); assertFalse(f.reportsHeartRate)
        assertTrue(f.canSetSpeed); assertFalse(f.canSetInclination)
        assertNull(FtmsFeatures.parse(bytes("04 12 00")))
    }

    @Test fun mergeKeepsLastValues() {
        val first = TreadmillData(speedKmh = 3.0)
        val merged = TreadmillData(totalDistanceMeters = 120).mergedOver(first)
        assertEquals(3.0, merged.speedKmh!!, 0.0); assertEquals(120, merged.totalDistanceMeters)
        val third = TreadmillData(speedKmh = 4.0).mergedOver(merged)
        assertEquals(4.0, third.speedKmh!!, 0.0); assertEquals(120, third.totalDistanceMeters)
    }
}

class StepModelTests {
    private val model = StepModel.forHeight(1.73)

    @Test fun heightRule() = assertEquals(0.714, model.referenceStepLength, 1e-9)

    @Test fun referencePace() = assertEquals(0.714, model.stepLength(StepModel.REFERENCE_SPEED_KMH), 1e-9)

    @Test fun slowerMeansShorterAndMoreFrequent() {
        val speeds = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0)
        val lengths = speeds.map { model.stepLength(it) }
        val cadences = speeds.map { model.cadence(it) }
        assertEquals(lengths.sorted(), lengths); assertEquals(cadences.sorted(), cadences)
        assertTrue(model.cadence(2.0) in 70.0..78.0)
        assertTrue(model.cadence(4.0) in 97.0..103.0)
        assertTrue(model.stepLength(2.0) in 0.42..0.49)
    }

    @Test fun stepsPerDistance() {
        assertTrue(model.steps(1000.0, 2.0) > 2000); assertTrue(model.steps(1000.0, 5.0) < 1450)
        assertEquals(0.0, model.steps(-5.0, 3.0), 0.0)
    }

    @Test fun extremes() {
        assertEquals(0.4, StepModel(0.1).referenceStepLength, 0.0)
        assertEquals(1.0, StepModel(3.0).referenceStepLength, 0.0)
        assertTrue(model.stepLength(0.0) > 0); assertTrue(model.cadence(0.0) >= StepModel.LOWEST_CADENCE)
    }

    @Test fun counterFollowsSpeedChanges() {
        val c = StepCounter(0, 2.0)
        for (m in 1..50) c.add(m, 2.0, model)
        for (m in 51..100) c.add(m, 4.0, model)
        assertEquals(model.steps(50.0, 2.0) + model.steps(50.0, 4.0), c.steps, 1.0)
    }

    @Test fun counterIgnoresResetsAndMissingData() {
        val c = StepCounter(100, 3.0)
        c.add(110, 3.0, model)
        val before = c.steps
        c.add(5, 3.0, model); c.add(null, 3.0, model)
        assertEquals(before, c.steps, 0.0)
        c.add(15, 3.0, model)
        assertTrue(c.steps > before)
        val fresh = StepCounter(); fresh.add(500, 3.0, model); assertEquals(0.0, fresh.steps, 0.0)
    }
}

class WalkAndProgressTests {
    private val t0 = Instant.parse("2026-01-05T10:00:00Z")
    private fun at(minutes: Long) = t0.plusSeconds(minutes * 60)
    private val utc = AmbleCalendar(ZoneId.of("UTC"), Locale.GERMANY) // Monday first

    @Test fun pausesSplitTotals() {
        val walk = WalkSession(at(0), at(47), 1800.0, 63.0, 2501,
            pauses = listOf(WalkPause(at(10), at(15)), WalkPause(at(35), at(37))))
        val segs = walk.stretchSegments
        assertEquals(listOf(at(0), at(15), at(37)), segs.map { it.start })
        assertEquals(listOf(at(10), at(35), at(47)), segs.map { it.end })
        assertEquals(1800.0, segs.sumOf { it.distanceMeters }, 1e-9)
        assertEquals(63.0, segs.sumOf { it.energyKcal }, 1e-9)
        assertEquals(900.0, segs[1].distanceMeters, 1e-9)
        for (s in segs) assertTrue(abs(s.speedKmh - walk.averageSpeedKmh) < 1e-9)
        assertEquals(2501, walk.copy(segments = segs).segmentStepCounts.sum())
    }

    @Test fun pausesAreClipped() {
        val walk = WalkSession(at(0), at(30), 1000.0, 30.0, 1400, pauses = listOf(
            WalkPause(at(-5), at(2)), WalkPause(at(10), at(14)), WalkPause(at(12), at(16)), WalkPause(at(28), at(40))))
        assertEquals(listOf(at(2) to at(10), at(16) to at(28)), walk.activeStretches)
    }

    @Test fun allPauseHasNoSegments() {
        val walk = WalkSession(at(0), at(10), 100.0, 3.0, 140, pauses = listOf(WalkPause(at(0), at(10))))
        assertTrue(walk.stretchSegments.isEmpty())
    }

    @Test fun groupsIntoWeeks() {
        fun walk(iso: String, minutes: Double) = WalkRecord(Instant.parse(iso), minutes * 60, minutes * 50, (minutes * 100).toInt())
        val now = Instant.parse("2026-11-04T12:00:00Z") // Wednesday
        val weeks = WeeklyProgress.summaries(listOf(
            walk("2026-11-02T08:00:00Z", 30.0), walk("2026-11-04T07:00:00Z", 20.0),
            walk("2026-10-30T18:00:00Z", 45.0), walk("2026-10-25T23:30:00Z", 10.0)), 3, now, utc)
        assertEquals(3, weeks.size)
        assertEquals(2, weeks[2].walks); assertEquals(50, weeks[2].minutes)
        assertEquals(1, weeks[1].walks); assertEquals(45, weeks[1].minutes)
        assertEquals(1, weeks[0].walks)
    }

    @Test fun goalsNeedBoth() {
        val g = WeeklyGoals(3, 90)
        assertTrue(g.isMet(WeekSummary(java.time.LocalDate.now(), 3, 90 * 60.0)))
        assertFalse(g.isMet(WeekSummary(java.time.LocalDate.now(), 2, 120 * 60.0)))
        assertFalse(g.isMet(WeekSummary(java.time.LocalDate.now(), 5, 80 * 60.0)))
    }

    @Test fun streak() {
        val g = WeeklyGoals(2, 60)
        fun week(n: Long, ok: Boolean) = WeekSummary(java.time.LocalDate.ofEpochDay(n * 7), if (ok) 2 else 1, if (ok) 3600.0 else 600.0)
        assertEquals(2, WeeklyProgress.streak(listOf(week(1, false), week(2, true), week(3, true), week(4, false)), g))
        assertEquals(3, WeeklyProgress.streak(listOf(week(1, false), week(2, true), week(3, true), week(4, true)), g))
        assertEquals(1, WeeklyProgress.streak(listOf(week(1, true), week(2, false), week(3, true), week(4, false)), g))
        assertEquals(0, WeeklyProgress.streak(emptyList(), g))
    }

    @Test fun animals() {
        assertEquals(listOf(AnimalId.Sloth), AnimalId.unlocked(0.0))
        assertEquals(listOf(AnimalId.Sloth), AnimalId.unlocked(9_999.0))
        assertEquals(listOf(AnimalId.Sloth, AnimalId.Snail), AnimalId.unlocked(10_000.0))
        assertEquals(AnimalId.entries.toList(), AnimalId.unlocked(100_000.0))
        assertEquals(0.5, AnimalId.Snail.progress(5_000.0), 0.0)
        assertEquals(0.0, AnimalId.Tortoise.progress(-5.0), 0.0)
    }

    @Test fun achievementsFromWalks() {
        val walks = listOf(WalkRecord(Instant.parse("2026-01-05T06:30:00Z"), 1800.0, 2000.0, 2800))
        val report = AchievementEngine.evaluate(walks, WeeklyGoals(3, 90), utc)
        assertTrue(AchievementId.entries.first { it.id == "firstSteps" } in report.unlocked)
        assertEquals(1, report.totals.walks)
    }
}
