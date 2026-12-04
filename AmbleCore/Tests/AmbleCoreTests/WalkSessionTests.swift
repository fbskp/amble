import Foundation
import Testing
@testable import AmbleCore

@Suite struct WalkSessionTests {
    private let t0 = Date(timeIntervalSinceReferenceDate: 800_000_000)
    private func at(_ minutes: Double) -> Date { t0.addingTimeInterval(minutes * 60) }

    @Test func aWalkWithoutPausesIsOneStretch() {
        let walk = WalkSession(start: at(0), end: at(30), distanceMeters: 1150, energyKcal: 40, steps: 1600)
        let segments = walk.stretchSegments
        #expect(segments.count == 1)
        #expect(segments[0].start == at(0) && segments[0].end == at(30))
        #expect(segments[0].distanceMeters == 1150)
    }

    @Test func pausesSplitTheTotalsByTimeAndKeepThemWhole() throws {
        // 10 min, 5 min pause, 20 min, 2 min pause, 10 min: 40 minutes walked.
        let walk = WalkSession(start: at(0), end: at(47), distanceMeters: 1800, energyKcal: 63, steps: 2501,
                               pauses: [WalkPause(start: at(10), end: at(15)), WalkPause(start: at(35), end: at(37))])
        let segments = walk.stretchSegments
        #expect(segments.map(\.start) == [at(0), at(15), at(37)])
        #expect(segments.map(\.end) == [at(10), at(35), at(47)])
        #expect(abs(segments.reduce(0) { $0 + $1.distanceMeters } - 1800) < 1e-9)
        #expect(abs(segments.reduce(0) { $0 + $1.energyKcal } - 63) < 1e-9)
        #expect(abs(segments[1].distanceMeters - 900) < 1e-9)
        // Every segment walks at the walk's average speed.
        for segment in segments { #expect(abs(segment.speedKmh - walk.averageSpeedKmh) < 1e-9) }

        var written = walk
        written.segments = segments
        #expect(written.segmentStepCounts.reduce(0, +) == 2501)
    }

    @Test func pausesOutsideTheWalkOrOverlappingAreClipped() {
        let walk = WalkSession(start: at(0), end: at(30), distanceMeters: 1000, energyKcal: 30, steps: 1400,
                               pauses: [WalkPause(start: at(-5), end: at(2)), WalkPause(start: at(10), end: at(14)),
                                        WalkPause(start: at(12), end: at(16)), WalkPause(start: at(28), end: at(40))])
        #expect(walk.activeStretches == [DateInterval(start: at(2), end: at(10)),
                                         DateInterval(start: at(16), end: at(28))])
    }

    @Test func aWalkThatIsAllPauseHasNoSegments() {
        let walk = WalkSession(start: at(0), end: at(10), distanceMeters: 100, energyKcal: 3, steps: 140,
                               pauses: [WalkPause(start: at(0), end: at(10))])
        #expect(walk.stretchSegments.isEmpty)
    }

    @Test func theManualMarkerSurvivesTheQueueAndOlderWalksDecodeWithoutIt() throws {
        let walk = WalkSession(start: at(0), end: at(30), distanceMeters: 1150, energyKcal: 40, steps: 1600, isManual: true)
        let decoded = try JSONDecoder().decode(WalkSession.self, from: JSONEncoder().encode(walk))
        #expect(decoded.isManual == true)

        var old = try JSONSerialization.jsonObject(with: JSONEncoder().encode(walk)) as! [String: Any]
        old["isManual"] = nil
        let older = try JSONDecoder().decode(WalkSession.self, from: JSONSerialization.data(withJSONObject: old))
        #expect(older.isManual == nil)
    }
}
