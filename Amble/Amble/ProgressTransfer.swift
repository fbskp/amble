import Foundation
import SwiftUI
import UIKit
import AmbleCore

/// Moves progress between phones, also between iPhone and Android, as one JSON file ("amble-export", version 1).
/// The Android app writes and reads the same file. Dates are ISO 8601 in UTC with milliseconds.
struct ExportFile: Codable {
    static let format = "amble-export"
    static let version = 1

    struct App: Codable { var platform: String; var version: String }
    struct Settings: Codable {
        /// Active days per week. The name is from the file format, which Android shares.
        var goalWalks: Int?
        var goalMinutes: Int?
        var strideSource: String?
        var heightCm: Double?
        var manualStrideCm: Double?
        /// The step length in effect, whatever its source (it may come from Apple Health).
        var strideCm: Double?
        var units: String?
        var companion: String?
        var speechBubbles: Bool?
        /// Set while outdoor walks from Health count (iPhone only).
        var outdoorWalksSince: Date?
    }

    var format = Self.format
    var version = Self.version
    var exportedAt: Date
    var app: App
    var settings: Settings
    /// Earned achievements by id, and when.
    var achievements: [String: Date]
    var companions: [String]
    var walks: [WalkSession]
    /// When which journey was on (iPhone only so far).
    var journeys: [Journey.Period]?
}

struct ImportResult {
    var walksInFile: Int
    var walksAdded: Int
}

enum ImportError: LocalizedError {
    case notAnExport, tooNew
    var errorDescription: String? {
        switch self {
        case .notAnExport: String(localized: "This is not an Amble export file.")
        case .tooNew: String(localized: "This file comes from a newer version of Amble. Update the app first.")
        }
    }
}

/// ISO 8601 with milliseconds, as in the export file. Reading also accepts dates without milliseconds.
private enum ISODate {
    static func format(_ date: Date) -> String {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f.string(from: date)
    }

    static func parse(_ text: String) -> Date? {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = f.date(from: text) { return d }
        f.formatOptions = [.withInternetDateTime]
        return f.date(from: text)
    }
}

@MainActor
enum ProgressTransfer {
    private static var encoder: JSONEncoder {
        let e = JSONEncoder()
        e.outputFormatting = [.prettyPrinted, .sortedKeys]
        e.dateEncodingStrategy = .custom { date, encoder in
            var c = encoder.singleValueContainer()
            try c.encode(ISODate.format(date))
        }
        return e
    }

    private static var decoder: JSONDecoder {
        let d = JSONDecoder()
        d.dateDecodingStrategy = .custom { decoder in
            let text = try decoder.singleValueContainer().decode(String.self)
            guard let date = ISODate.parse(text) else {
                throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Not an ISO 8601 date: \(text)"))
            }
            return date
        }
        return d
    }

    /// Two walks are the same walk when they start in the same second.
    private static func key(_ walk: WalkSession) -> Int { Int(walk.start.timeIntervalSince1970.rounded(.down)) }

    // MARK: Export

    /// Every walk with its minutes (read back from Health), the earned achievements and companions, and the settings.
    static func exportData(stride: StrideSettings) async throws -> Data {
        let store = GoalsStore.shared
        await store.refresh()
        let health = HealthWriter()
        var walks: [WalkSession] = []
        for entry in store.walks.reversed() {
            var walk = entry.walk
            walk.saveAttempts = nil
            // Pad walks come with their speed curve; a walk still waiting for Health already carries its own minutes.
            if walk.segments == nil, walk.isManual != true, walk.isOutdoor != true {
                let segments = await health.readSegments(for: walk)
                walk.segments = segments.isEmpty ? nil : segments
            }
            walks.append(walk)
        }
        let defaults = UserDefaults.standard
        let info = Bundle.main.infoDictionary
        let file = ExportFile(
            exportedAt: Date(),
            app: .init(platform: "ios", version: info?["CFBundleShortVersionString"] as? String ?? "?"),
            settings: .init(
                goalWalks: store.goals.days, goalMinutes: store.goals.minutes,
                strideSource: stride.source.rawValue, heightCm: stride.heightCm, manualStrideCm: stride.manualStrideCm,
                strideCm: (stride.strideMeters * 1000).rounded() / 10,
                units: Units.store.string(forKey: Units.choiceKey) ?? UnitChoice.automatic.rawValue,
                companion: store.companion.rawValue,
                speechBubbles: defaults.object(forKey: Nudges.enabledKey) as? Bool ?? true,
                outdoorWalksSince: store.countsOutdoorWalks ? store.outdoorSince : nil),
            achievements: Dictionary(uniqueKeysWithValues: store.unlocked.map { ($0.key.rawValue, $0.value) }),
            companions: store.unlockedAnimals.map(\.rawValue).sorted(),
            walks: walks,
            journeys: JourneyLog.shared.periods)
        return try encoder.encode(file)
    }

    /// One line per walk, for a spreadsheet. It cannot be imported again: it has no minute-by-minute detail.
    static func exportCSV() async -> Data {
        await GoalsStore.shared.refresh()
        var text = "start,end,active_seconds,distance_m,energy_kcal,steps,steps_estimated,entered_by_hand,pauses,paused_seconds,outdoors\n"
        func f(_ v: Double) -> String { String(format: "%.1f", v) }
        for entry in GoalsStore.shared.walks.reversed() {
            let w = entry.walk
            let pauses = w.pauses ?? []
            let paused = pauses.reduce(0) { $0 + $1.end.timeIntervalSince($1.start) }
            let columns: [String] = [
                ISODate.format(w.start), ISODate.format(w.end), String(Int(w.activeSeconds.rounded())),
                f(w.distanceMeters), f(w.energyKcal), String(w.steps), String(w.stepsEstimated != false),
                String(w.isManual == true), String(pauses.count), String(Int(paused.rounded())),
                String(w.isOutdoor == true),
            ]
            text += columns.joined(separator: ",") + "\n"
        }
        return Data(text.utf8)
    }

    static func fileName(_ ext: String, _ prefix: String) -> String {
        let day = Date().formatted(.iso8601.year().month().day())
        return "\(prefix)-\(day).\(ext)"
    }

    /// Writes the data to a temporary file for the share sheet.
    static func temporaryFile(_ data: Data, name: String) throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(name)
        try data.write(to: url, options: .atomic)
        return url
    }

    // MARK: Import

    /// Merges a file written by either app: new walks are added (to Health, through the queue), nothing is removed,
    /// earned dates and companions are merged, and the goals, step length, units and companion are taken over.
    /// Nothing that the file brings is celebrated.
    static func importData(_ data: Data, stride: StrideSettings, queue: HealthQueue) async throws -> ImportResult {
        let file: ExportFile
        do { file = try decoder.decode(ExportFile.self, from: data) } catch { throw ImportError.notAnExport }
        guard file.format == ExportFile.format else { throw ImportError.notAnExport }
        guard file.version <= ExportFile.version else { throw ImportError.tooNew }

        let store = GoalsStore.shared
        await store.refresh()
        let known = Set(store.walks.map { key($0.walk) })
        var seen = known
        // Outdoor walks belong to whoever saved them to Health; writing them again as Amble's would double them.
        let ownWalks = file.walks.filter { $0.isOutdoor != true }
        let fresh = ownWalks
            .filter { $0.end > $0.start && $0.distanceMeters >= 0 && $0.distanceMeters.isFinite && $0.energyKcal >= 0 && $0.energyKcal.isFinite && $0.steps >= 0 }
            .filter { seen.insert(key($0)).inserted }
            .map { walk -> WalkSession in var w = walk; w.saveAttempts = nil; return w }

        let earned = Dictionary(uniqueKeysWithValues: file.achievements.compactMap { id, date in AchievementID(rawValue: id).map { ($0, date) } })
        let animals = Set(file.companions.compactMap(AnimalID.init(rawValue:)))
        store.absorbImport(achievements: earned, animals: animals, newWalks: fresh)
        JourneyLog.shared.adopt(file.journeys ?? [])

        for walk in fresh { queue.enqueue(walk, celebrate: false) }

        let s = file.settings
        if let w = s.goalWalks, let m = s.goalMinutes {
            store.goals = WeeklyGoals(days: min(max(w, GoalsStore.dayRange.lowerBound), GoalsStore.dayRange.upperBound),
                                      minutes: min(max(m, GoalsStore.minuteRange.lowerBound), GoalsStore.minuteRange.upperBound))
            store.persist()
        }
        if let h = s.heightCm { stride.heightCm = min(max(h, StrideSettings.heightRange.lowerBound), StrideSettings.heightRange.upperBound) }
        if let m = s.manualStrideCm { stride.manualStrideCm = min(max(m, StrideSettings.strideRange.lowerBound), StrideSettings.strideRange.upperBound) }
        if let source = s.strideSource.flatMap(StrideSettings.Source.init(rawValue:)) { stride.source = source }
        if s.strideSource != nil { stride.confirm() } else { stride.persist() }
        if let units = s.units, UnitChoice(rawValue: units) != nil { Units.store.set(units, forKey: Units.choiceKey) }
        if let bubbles = s.speechBubbles { UserDefaults.standard.set(bubbles, forKey: Nudges.enabledKey) }
        if let c = s.companion.flatMap(Companion.init(rawValue:)), store.unlockedAnimals.contains(c.animal) { store.companion = c }

        if let since = s.outdoorWalksSince { store.setOutdoorWalks(true, since: since) }
        await store.refresh()
        return ImportResult(walksInFile: ownWalks.count, walksAdded: fresh.count)
    }
}

/// The system share sheet, for handing the export file to another app (Files, Drive, Mail, ...).
struct ShareSheet: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: [url], applicationActivities: nil) }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

struct SharedFile: Identifiable {
    let url: URL
    var id: URL { url }
}
