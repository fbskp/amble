import Foundation
import Testing
@testable import AmbleCore

@Suite struct OutdoorWalkTests {
    private func walk(_ from: Double, _ to: Double) -> WalkSession {
        WalkSession(start: Date(timeIntervalSince1970: from), end: Date(timeIntervalSince1970: to),
                    distanceMeters: 0, energyKcal: 0, steps: 0)
    }

    @Test func sameWalkFromTwoSourcesCountsOnce() {
        let long = walk(0, 1800), short = walk(30, 1700)
        #expect(WalkSession.distinct([short, long], from: []) == [long])
    }

    @Test func walkAlreadyRecordedByAmbleIsDropped() {
        #expect(WalkSession.distinct([walk(10, 600)], from: [walk(0, 620)]).isEmpty)
    }

    @Test func separateAndBarelyOverlappingWalksStay() {
        let a = walk(0, 600), b = walk(590, 1200), c = walk(5000, 5600)
        #expect(WalkSession.distinct([a, c, b], from: []) == [c, b, a])
    }
}
