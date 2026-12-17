import Foundation
import Testing
@testable import AmbleCore

@Suite struct JourneyTests {
    private let start = Date(timeIntervalSince1970: 1_000_000)
    private let trail = Journey.hexenstieg

    private func day(_ n: Int) -> Date { start.addingTimeInterval(Double(n) * 86_400) }
    private func walk(_ n: Int, _ km: Double) -> WalkRecord {
        WalkRecord(start: day(n), durationSeconds: 600, distanceMeters: km * 1000)
    }

    @Test func nothingCountsBeforeTheJourneyIsStarted() {
        let p = trail.progress(walks: [walk(1, 5)], periods: [])
        #expect(p == Journey.Progress())
    }

    @Test func pausesAndOtherJourneysDoNotCount() {
        let periods = [
            Journey.Period(journey: .hexenstieg, from: day(0), to: day(2)),
            Journey.Period(journey: .malerweg, from: day(2), to: day(4)),
            Journey.Period(journey: .hexenstieg, from: day(4)),
        ]
        let p = trail.progress(walks: [walk(-1, 50), walk(1, 5), walk(3, 30), walk(5, 2)], periods: periods)
        #expect(p.meters == 7_000)
        #expect(Array(p.arrivals.keys) == [.osterode])
        #expect(Journey.malerweg.progress(walks: [walk(3, 30)], periods: periods).meters == 30_000)
    }

    @Test func arrivalRemembersDayAndWalks() {
        let p = trail.progress(walks: [walk(2, 20), walk(1, 20), walk(3, 1)], periods: [.init(journey: .hexenstieg, from: day(0))])
        #expect(p.arrivals[.torfhaus] == .init(date: day(2), walks: 1))
        #expect(p.arrivals[.brocken] == nil)
    }

    @Test func nextStation() {
        #expect(trail.next(after: 0)?.id == .buntenbock)
        #expect(trail.next(after: 35_000)?.id == .brocken)
        #expect(trail.next(after: trail.length) == nil)
    }

    @Test func everyStationBelongsToOneJourneyInOrder() {
        #expect(Journey.all.flatMap { $0.stations.map(\.id) }.count == Journey.StationID.allCases.count)
        for journey in Journey.all {
            #expect(journey.stations.first?.meters == 0)
            #expect(journey.stations.map(\.meters) == journey.stations.map(\.meters).sorted())
            #expect(Journey.with(journey.id) == journey)
        }
    }
}
