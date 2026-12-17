import Foundation
import Observation
import AmbleCore

/// Which journey is on, and how far each one has come. Nothing moves until a journey is started on the Journeys tab.
@MainActor @Observable
final class JourneyLog {
    static let shared = JourneyLog()

    private static let periodsKey = "journeyPeriods"
    private static let debugKey = "debugJourneyMeters"

    private(set) var periods: [Journey.Period] {
        didSet { UserDefaults.standard.set(try? JSONEncoder().encode(periods), forKey: Self.periodsKey) }
    }

    /// Debug builds only: distance added by hand, to look at places far along a trail.
    private var debugMeters: [String: Double] {
        didSet { UserDefaults.standard.set(debugMeters, forKey: Self.debugKey) }
    }

    private init() {
        periods = UserDefaults.standard.data(forKey: Self.periodsKey)
            .flatMap { try? JSONDecoder().decode([Journey.Period].self, from: $0) } ?? []
        #if DEBUG
        debugMeters = UserDefaults.standard.dictionary(forKey: Self.debugKey) as? [String: Double] ?? [:]
        #else
        debugMeters = [:]
        #endif
    }

    /// The journey that is on, finished or not.
    var active: Journey? {
        periods.first { $0.to == nil }.map { Journey.with($0.journey) }.flatMap { journey in
            Journey.offered.contains { $0.id == journey.id } ? journey : nil
        }
    }

    /// The journey the next steps count towards: the one that is on and not yet finished.
    var underway: Journey? {
        guard let active, progress(active).meters < active.length else { return nil }
        return active
    }

    func isStarted(_ journey: Journey) -> Bool { periods.contains { $0.journey == journey.id } }

    /// Starts or continues a journey; the one that was on is paused.
    func start(_ journey: Journey) {
        guard active?.id != journey.id else { return }
        pause()
        periods.append(Journey.Period(journey: journey.id, from: Date()))
    }

    func pause() {
        guard let i = periods.firstIndex(where: { $0.to == nil }) else { return }
        periods[i].to = Date()
    }

    /// Takes over the journeys from an export file, unless this phone has its own.
    func adopt(_ imported: [Journey.Period]) {
        if periods.isEmpty { periods = imported }
    }

    /// From the saved walks; a walk that is still open is not in here.
    func progress(_ journey: Journey) -> Journey.Progress {
        let records = GoalsStore.shared.walks.map(\.walk).map {
            WalkRecord(start: $0.start, durationSeconds: $0.activeSeconds, distanceMeters: $0.distanceMeters, steps: $0.steps, energyKcal: $0.energyKcal)
        }
        var result = journey.progress(walks: records, periods: periods)
        if isStarted(journey) { result.meters += debugMeters[journey.id.rawValue] ?? 0 }
        return result
    }

    #if DEBUG
    /// Puts the journey that is on 100 m before its next station.
    func debugJump() {
        guard let journey = active else { return }
        let meters = progress(journey).meters
        guard let next = journey.next(after: meters + 100) else { return }
        debugMeters[journey.id.rawValue, default: 0] += next.meters - 100 - meters
    }

    func debugReset() {
        debugMeters = [:]
        periods = []
    }
    #endif
}

extension Journey.ID {
    var name: String {
        switch self {
        case .hexenstieg: "Harzer Hexen-Stieg"
        case .malerweg: "Malerweg"
        case .altavia: "Alta Via 1"
        }
    }

    var summary: LocalizedStringResource {
        switch self {
        case .hexenstieg: "Through the Harz, over the Brocken and down the Bode valley."
        case .malerweg: "Through Saxon Switzerland, past sandstone rocks high above the Elbe."
        case .altavia: "The high route through the Dolomites, from a green lake down to Belluno."
        }
    }

    var terrain: Terrain {
        switch self {
        case .hexenstieg: .forest
        case .malerweg: .sandstone
        case .altavia: .alpine
        }
    }

    /// The place on the card before the journey has started.
    var cover: Journey.StationID {
        switch self {
        case .hexenstieg: .brocken
        case .malerweg: .bastei
        case .altavia: .pragserWildsee
        }
    }
}

extension Journey.StationID {
    /// Place names are the same in every language.
    var name: String {
        switch self {
        case .osterode: "Osterode"
        case .buntenbock: "Buntenbock"
        case .altenau: "Altenau"
        case .torfhaus: "Torfhaus"
        case .brocken: "Brocken"
        case .dreiAnnen: "Drei Annen Hohne"
        case .koenigshuette: "Königshütte"
        case .ruebeland: "Rübeland"
        case .altenbrak: "Altenbrak"
        case .thale: "Thale"
        case .liebethal: "Liebethal"
        case .wehlen: "Stadt Wehlen"
        case .bastei: "Bastei"
        case .hohnstein: "Hohnstein"
        case .altendorf: "Altendorf"
        case .neumannmuehle: "Neumannmühle"
        case .schmilka: "Schmilka"
        case .koenigstein: "Königstein"
        case .weissig: "Weißig"
        case .pirna: "Pirna"
        case .pragserWildsee: "Pragser Wildsee"
        case .sennes: "Sennes"
        case .fanes: "Fanes"
        case .lagazuoi: "Lagazuoi"
        case .nuvolau: "Nuvolau"
        case .staulanza: "Staulanza"
        case .coldai: "Coldai"
        case .vazzoler: "Vazzoler"
        case .duran: "Passo Duran"
        case .pramperet: "Pramperet"
        case .belluno: "Belluno"
        }
    }

    var landmark: Landmark {
        switch self {
        case .osterode: .osterode
        case .buntenbock: .buntenbock
        case .altenau: .altenau
        case .torfhaus: .torfhaus
        case .brocken: .brocken
        case .dreiAnnen: .dreiAnnen
        case .koenigshuette: .koenigshuette
        case .ruebeland: .ruebeland
        case .altenbrak: .altenbrak
        case .thale: .thale
        // The other trails show simple stand-ins until they get their own pictures.
        case .liebethal, .altendorf, .schmilka: .village
        case .neumannmuehle: .meadow
        case .wehlen: .bridge
        case .weissig: .rocks
        case .bastei: .bastei
        case .hohnstein: .castle
        case .koenigstein: .fortress
        case .pirna, .belluno: .cathedral
        case .pragserWildsee, .coldai: .lake
        case .sennes, .fanes, .nuvolau, .vazzoler, .pramperet: .hut
        case .lagazuoi, .staulanza, .duran: .peak
        }
    }

    /// The line on the back of the postcard.
    var fact: LocalizedStringResource {
        switch self {
        case .osterode: "A half-timbered town at the western edge of the Harz, where the witches' trail sets off."
        case .buntenbock: "A small village among meadows and the old ponds of the Upper Harz mines."
        case .altenau: "An old mining town at the head of the Oker valley."
        case .torfhaus: "High moorland with a clear view across to the Brocken."
        case .brocken: "At 1,141 metres the highest mountain in northern Germany, and often wrapped in fog."
        case .dreiAnnen: "Here the narrow-gauge steam trains stop on their way up the Brocken."
        case .koenigshuette: "A village on the river Bode, next to a reservoir and a small waterfall."
        case .ruebeland: "Known for its show caves full of stalactites."
        case .altenbrak: "A quiet village deep in the Bode valley."
        case .thale: "The end, where the Bode leaves its gorge below the Hexentanzplatz."
        case .liebethal: "The start near Pirna, where the path enters a narrow sandstone valley."
        case .wehlen: "A small town on the Elbe, with a castle ruin above the market square."
        case .bastei: "A stone bridge among rock needles, high above the Elbe."
        case .hohnstein: "A castle town above the Polenz valley, known for its puppet plays."
        case .altendorf: "A ridge village with half-timbered houses and a view of the table mountains."
        case .neumannmuehle: "An old sawmill in the Kirnitzsch valley."
        case .schmilka: "The last village on the Elbe before the Czech border. Here the path turns back."
        case .koenigstein: "A huge fortress on a table mountain, never taken by force."
        case .weissig: "Below the Rauenstein, a narrow ridge of rock with wide views."
        case .pirna: "The end, in the old town of Pirna with its large church."
        case .pragserWildsee: "A green mountain lake below the Seekofel, where the high route begins."
        case .sennes: "A wide high plateau with mountain huts and grazing cattle."
        case .fanes: "A high valley of pale rock, rich in Ladin legends."
        case .lagazuoi: "One of the highest points of the way, with tunnels from the First World War."
        case .nuvolau: "The hut on the summit is one of the oldest in the Dolomites."
        case .staulanza: "A pass below the mighty walls of the Pelmo."
        case .coldai: "A small lake at the foot of the great wall of the Civetta."
        case .vazzoler: "A hut among larches, beneath the towers of the Civetta."
        case .duran: "A quiet pass, and the gateway to the wilder southern part."
        case .pramperet: "A lonely hut in the national park of the Belluno Dolomites."
        case .belluno: "The end, in the old town above the river Piave."
        }
    }
}

extension Journey {
    /// The journeys the app shows. The others have their route and stations but no artwork yet.
    static var offered: [Journey] { all.filter { $0.id == .hexenstieg } }
}
