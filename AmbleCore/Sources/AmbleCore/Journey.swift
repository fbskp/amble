import Foundation

/// A long trail walked piece by piece on the pad. A journey only moves while it has been started and not paused.
public struct Journey: Equatable, Sendable, Identifiable {
    public enum ID: String, CaseIterable, Sendable, Codable {
        case hexenstieg, malerweg, altavia
    }

    public enum StationID: String, CaseIterable, Sendable {
        case osterode, buntenbock, altenau, torfhaus, brocken, dreiAnnen, koenigshuette, ruebeland, altenbrak, thale
        case liebethal, wehlen, bastei, hohnstein, altendorf, neumannmuehle, schmilka, koenigstein, weissig, pirna
        case pragserWildsee, sennes, fanes, lagazuoi, nuvolau, staulanza, coldai, vazzoler, duran, pramperet, belluno
    }

    public struct Station: Equatable, Sendable, Identifiable {
        public let id: StationID
        /// Distance from the start of the trail.
        public let meters: Double
        /// Height above sea level, for the profile. Approximate, like the distances.
        public let elevation: Double
    }

    /// A stretch of time during which a journey was on; `to` is nil while it still is.
    public struct Period: Equatable, Sendable, Codable {
        public var journey: ID
        public var from: Date
        public var to: Date?

        public init(journey: ID, from: Date, to: Date? = nil) {
            self.journey = journey
            self.from = from
            self.to = to
        }

        func contains(_ date: Date) -> Bool { date >= from && to.map { date < $0 } != false }
    }

    public struct Arrival: Equatable, Sendable {
        public let date: Date
        /// How many walks it took from the station before.
        public let walks: Int
    }

    public struct Progress: Equatable, Sendable {
        public var meters = 0.0
        public var arrivals: [StationID: Arrival] = [:]
        public init() {}
    }

    public let id: ID
    public let stations: [Station]

    public var length: Double { stations.last?.meters ?? 0 }

    /// The station ahead; nil once the trail is done.
    public func next(after meters: Double) -> Station? { stations.first { $0.meters > meters } }

    /// How far the walks made while this journey was on have come.
    public func progress(walks: [WalkRecord], periods: [Period]) -> Progress {
        let mine = periods.filter { $0.journey == id }
        var result = Progress()
        guard let first = stations.first, let started = mine.map(\.from).min() else { return result }
        result.arrivals[first.id] = Arrival(date: started, walks: 0)
        var walksOnStage = 0
        for walk in walks.sorted(by: { $0.start < $1.start }) where mine.contains(where: { $0.contains(walk.start) }) {
            result.meters += walk.distanceMeters
            walksOnStage += 1
            var reached = false
            for station in stations where station.meters <= result.meters && result.arrivals[station.id] == nil {
                result.arrivals[station.id] = Arrival(date: walk.start, walks: walksOnStage)
                reached = true
            }
            if reached { walksOnStage = 0 }
        }
        return result
    }

    private static func station(_ id: StationID, _ km: Double, _ elevation: Double) -> Station {
        Station(id: id, meters: km * 1000, elevation: elevation)
    }

    /// Shortest first.
    public static let all: [Journey] = [hexenstieg, malerweg, altavia]

    public static func with(_ id: ID) -> Journey {
        switch id {
        case .hexenstieg: hexenstieg
        case .malerweg: malerweg
        case .altavia: altavia
        }
    }

    /// Across the Harz, over the Brocken.
    public static let hexenstieg = Journey(id: .hexenstieg, stations: [
        station(.osterode, 0, 230), station(.buntenbock, 10, 550), station(.altenau, 24, 450), station(.torfhaus, 35, 800), station(.brocken, 42, 1141), station(.dreiAnnen, 53, 540),
        station(.koenigshuette, 59, 420), station(.ruebeland, 67, 390), station(.altenbrak, 84, 300), station(.thale, 97, 175),
    ])

    /// The painters' way through Saxon Switzerland.
    public static let malerweg = Journey(id: .malerweg, stations: [
        station(.liebethal, 0, 200), station(.wehlen, 12, 120), station(.bastei, 15, 305), station(.hohnstein, 22, 330),
        station(.altendorf, 37, 250), station(.neumannmuehle, 55, 160), station(.schmilka, 68, 120), station(.koenigstein, 95, 360),
        station(.weissig, 100, 200), station(.pirna, 115, 120),
    ])

    /// The Dolomites' high route no. 1, from the Pragser Wildsee to Belluno.
    public static let altavia = Journey(id: .altavia, stations: [
        station(.pragserWildsee, 0, 1494), station(.sennes, 9, 2116), station(.fanes, 20, 2060), station(.lagazuoi, 31, 2752),
        station(.nuvolau, 38, 2575), station(.staulanza, 54, 1766), station(.coldai, 61, 2132), station(.vazzoler, 70, 1714),
        station(.duran, 81, 1601), station(.pramperet, 88, 1857), station(.belluno, 118, 390),
    ])
}
