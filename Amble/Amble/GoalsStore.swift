import Foundation
import Observation
import AmbleCore
import WidgetKit

/// Weekly goals, progress and achievements. History is read back from Apple Health (walks saved by Amble and, if
/// the user wants, outdoor walks saved by others), plus
/// walks that are still queued because Health was locked, so there is no separate database. Only the dates of
/// earned achievements are stored on the phone, so they stay earned if a workout is deleted later.
@MainActor @Observable
final class GoalsStore {
    static let shared = GoalsStore()

    static let weeksShown = 8
    static let dayRange = 1...7
    static let minuteRange = 10...600

    var goals: WeeklyGoals
    /// Every week back to the first walk; the streak needs more than the weeks shown.
    private var allWeeks: [WeekSummary] = []
    /// The weeks shown in the chart.
    var weeks: [WeekSummary] { Array(allWeeks.suffix(Self.weeksShown)) }
    /// Every walk, newest first: those in Health and those still waiting to be saved there.
    private(set) var walks: [HistoryEntry] = []
    private(set) var hasLoaded = false
    private(set) var healthAvailable = true

    /// Earned achievements and when (stored dates merged with what the history shows).
    private(set) var unlocked: [AchievementID: Date] = [:]
    private(set) var report = AchievementReport(unlocked: [:], totals: AchievementTotals())
    /// Achievements earned since the last refresh, to celebrate.
    private(set) var celebrate: [AchievementID] = []
    /// Animals that joined since the last refresh, to celebrate.
    private(set) var celebrateAnimals: [AnimalID] = []
    /// Animals earned through lifetime distance. Stored, so they stay earned if a workout is deleted later.
    private(set) var unlockedAnimals: Set<AnimalID> = [.sloth]
    /// The animal walking on the belt; shared with the widgets.
    var companion: Companion = Companion.current {
        didSet {
            guard companion != oldValue else { return }
            Companion.current = companion
            WidgetCenter.shared.reloadAllTimelines()
        }
    }

    /// Whether outdoor walks from Health count too, and from which day on. The day is kept while this is off.
    private(set) var countsOutdoorWalks = UserDefaults.standard.bool(forKey: "countsOutdoorWalks")
    private(set) var outdoorSince = UserDefaults.standard.object(forKey: "outdoorWalksSince") as? Date
        ?? Calendar.current.startOfDay(for: Date())
    /// The next read brings walks from the past, so what it earns is not celebrated.
    private var takeInSilently = false

    func setOutdoorWalks(_ on: Bool, since: Date) {
        let day = Calendar.current.startOfDay(for: since)
        guard on != countsOutdoorWalks || day != outdoorSince else { return }
        countsOutdoorWalks = on
        outdoorSince = day
        defaults.set(on, forKey: "countsOutdoorWalks")
        defaults.set(day, forKey: "outdoorWalksSince")
        takeInSilently = true
        Task {
            if on { try? await health.requestAuthorization() }
            await refresh()
        }
    }

    private let health = HealthWriter()
    private let defaults = UserDefaults.standard
    private var isRefreshing = false
    /// A refresh was asked for while another was running; that one may have missed the newest walk, so run again.
    private var refreshAgain = false
    /// The user just finished or entered a walk, so whatever it earns is celebrated even if it is many awards or an old date.
    private var walkJustSaved = false
    private static let celebrateKey = "pendingCelebrateAchievements"
    private static let celebrateAnimalsKey = "pendingCelebrateAnimals"
    private static let unlockedKey = "unlockedAchievements"
    private static let initialisedKey = "achievementsInitialised"
    private static let animalsKey = "unlockedAnimals"

    init() {
        // The key still says "walks" from when the goal counted them; a number above seven days is cut down.
        let days = defaults.object(forKey: "goalWalks") as? Int ?? WeeklyGoals.default.days
        let minutes = defaults.object(forKey: "goalMinutes") as? Int ?? WeeklyGoals.default.minutes
        goals = WeeklyGoals(days: min(days, Self.dayRange.upperBound), minutes: minutes)
        unlocked = Self.loadUnlocked()
        #if !DEBUG
        discardDebugLeftovers()
        #endif
        unlockedAnimals = Self.loadAnimals()
        // Celebrations that never got shown (app closed first) are still due.
        celebrate = AchievementID.allCases.filter { (defaults.stringArray(forKey: Self.celebrateKey) ?? []).contains($0.rawValue) }
        celebrateAnimals = AnimalID.allCases.filter { (defaults.stringArray(forKey: Self.celebrateAnimalsKey) ?? []).contains($0.rawValue) }
        if !unlockedAnimals.contains(Companion.current.animal) { companion = .sloth }
    }

    var currentWeek: WeekSummary { weeks.last ?? WeekSummary(start: Date()) }
    var streak: Int { WeeklyProgress.streak(summaries: allWeeks, goals: goals) }
    var isCurrentWeekComplete: Bool { goals.isMet(by: currentWeek) }
    /// Whether a walk was started today; the daily reminder stays quiet then.
    var walkedToday: Bool { walks.contains { Calendar.current.isDateInToday($0.walk.start) } }

    func progress(_ id: AchievementID) -> Double { unlocked[id] != nil ? 1 : report.progress(id) }
    func clearCelebration() {
        celebrate = []; celebrateAnimals = []
        saveCelebration()
    }

    /// Kept until the popup is dismissed, so a killed app or a busy screen does not lose it.
    private func saveCelebration() {
        defaults.set(celebrate.map(\.rawValue), forKey: Self.celebrateKey)
        defaults.set(celebrateAnimals.map(\.rawValue), forKey: Self.celebrateAnimalsKey)
    }

    /// 0...1 progress towards an animal, from lifetime distance.
    func progress(_ animal: AnimalID) -> Double {
        unlockedAnimals.contains(animal) ? 1 : animal.progress(distanceMeters: lifetimeDistanceMeters)
    }
    /// Debug mode (tap the counter on the Awards tab five times): pretend this much lifetime distance, in km.
    private(set) var debugDistanceKm: Double? = {
        let v = UserDefaults.standard.double(forKey: "debugDistanceKm")
        return v > 0 ? v : nil
    }()
    /// What the animals are judged by: the real lifetime distance, unless debug mode overrides it.
    var lifetimeDistanceMeters: Double { debugDistanceKm.map { $0 * 1000 } ?? report.totals.distanceMeters }

    func setDebugDistance(km: Double?) {
        debugDistanceKm = km
        defaults.set(km ?? 0, forKey: "debugDistanceKm")
        updateAnimals(historyRead: true)
    }

    /// Release builds have no debug panel, so anything it left behind (from a TestFlight build that still had it)
    /// can never be undone by hand. Drop it once; the animals are then earned again from the real distance.
    private func discardDebugLeftovers() {
        guard debugDistanceKm != nil || defaults.bool(forKey: "debugMode") else { return }
        debugDistanceKm = nil
        defaults.removeObject(forKey: "debugDistanceKm")
        defaults.removeObject(forKey: "debugMode")
        defaults.removeObject(forKey: Self.animalsKey)
        Companion.current = .sloth
        companion = .sloth   // observers don't fire inside init, so the stored copy is set by hand
    }

    /// Back to just the sloth, with the real distance.
    func debugResetAnimals() {
        debugDistanceKm = nil
        defaults.removeObject(forKey: "debugDistanceKm")
        unlockedAnimals = [.sloth]
        defaults.removeObject(forKey: Self.animalsKey)
        companion = .sloth
        updateAnimals(historyRead: true)
    }

    func persist() {
        defaults.set(goals.days, forKey: "goalWalks")
        defaults.set(goals.minutes, forKey: "goalMinutes")
        if hasLoaded { publishSnapshot() }   // the widget shows the goals too
    }

    func noteWalkSaved() { walkJustSaved = true }

    /// Takes in progress from another phone without celebrating it: earned dates (the earliest wins), companions,
    /// and whatever the imported walks earn together with the walks already here.
    func absorbImport(achievements: [AchievementID: Date], animals: Set<AnimalID>, newWalks: [WalkSession]) {
        for (id, date) in achievements where unlocked[id].map({ date < $0 }) ?? true { unlocked[id] = date }
        let records = (walks.map(\.walk) + newWalks).map {
            WalkRecord(start: $0.start, durationSeconds: $0.activeSeconds, distanceMeters: $0.distanceMeters, steps: $0.steps, energyKcal: $0.energyKcal)
        }
        let result = AchievementEngine.evaluate(walks: records, goals: goals, calendar: Calendar.current)
        for (id, date) in result.unlocked where unlocked[id] == nil { unlocked[id] = date }
        Self.saveUnlocked(unlocked)
        unlockedAnimals.formUnion(animals)
        unlockedAnimals.formUnion(AnimalID.unlocked(distanceMeters: result.totals.distanceMeters))
        defaults.set(unlockedAnimals.map(\.rawValue), forKey: Self.animalsKey)
        defaults.set(true, forKey: Self.initialisedKey)
    }

    func refresh() async {
        guard !isRefreshing else { refreshAgain = true; return }
        isRefreshing = true
        defer { isRefreshing = false }
        repeat {
            refreshAgain = false
            await readHistory()
        } while refreshAgain
    }

    private func readHistory() async {

        let calendar = Calendar.current
        let now = Date()
        let silent = takeInSilently
        takeInSilently = false
        // All-time history: achievements need more than the weeks shown.
        let fromHealth = await health.readWalks(since: .distantPast)
        healthAvailable = fromHealth != nil

        func record(_ w: WalkSession) -> WalkRecord {
            WalkRecord(start: w.start, durationSeconds: w.activeSeconds, distanceMeters: w.distanceMeters, steps: w.steps, energyKcal: w.energyKcal)
        }
        let pending = HealthQueue.loadPending()
        let own = (fromHealth ?? []) + pending
        var outdoor: [WalkSession] = []
        if countsOutdoorWalks, let found = await health.readOutdoorWalks(since: outdoorSince) {
            outdoor = WalkSession.distinct(found, from: own)
        }
        let saved = (fromHealth ?? []) + outdoor
        let records = saved.map(record) + pending.map(record)
        walks = (saved.map { HistoryEntry(walk: $0, isPending: false) }
                 + pending.map { HistoryEntry(walk: $0, isPending: true) })
            .sorted { $0.walk.start > $1.walk.start }

        allWeeks = WeeklyProgress.summariesForAllHistory(of: records, minimumWeeks: Self.weeksShown, endingAt: now, calendar: calendar)
        updateAchievements(records: records, calendar: calendar, historyRead: fromHealth != nil, silent: silent)
        hasLoaded = true
        // Only after a successful read: an unreadable Health must not blank the widget.
        if fromHealth != nil { publishSnapshot() }
        await Reminder.reschedule()
    }

    /// Hands this week's progress to the home screen widget through the shared App Group container.
    private func publishSnapshot() {
        let calendar = Calendar.current
        let week = currentWeek
        let interval = calendar.dateInterval(of: .weekOfYear, for: Date())
        let snapshot = GoalsSnapshot(weekStart: interval?.start ?? week.start,
                                     weekEnd: interval?.end ?? week.start.addingTimeInterval(7 * 86_400),
                                     days: week.activeDays, minutes: week.minutes,
                                     goalDays: goals.days, goalMinutes: goals.minutes, streak: streak)
        guard GoalsSnapshotStore.load() != snapshot else { return }
        GoalsSnapshotStore.save(snapshot)
        WidgetCenter.shared.reloadTimelines(ofKind: GoalsSnapshotStore.widgetKind)
    }

    private func updateAchievements(records: [WalkRecord], calendar: Calendar, historyRead: Bool, silent: Bool) {
        report = AchievementEngine.evaluate(walks: records, goals: goals, calendar: calendar)
        updateAnimals(historyRead: historyRead, silent: silent)
        let earnedNow = report.unlocked.filter { unlocked[$0.key] == nil }
        let initialised = defaults.bool(forKey: Self.initialisedKey)
        // Mark the first successful read even when nothing is earned yet, so a new user's first walks are celebrated.
        let savedJustNow = walkJustSaved
        if historyRead { defaults.set(true, forKey: Self.initialisedKey); walkJustSaved = false }
        guard !earnedNow.isEmpty else { return }

        // The first successful read, or a sudden pile of unlocks (history that only became readable, for example
        // after Health access was granted), is taken in silently instead of celebrating a dozen at once.
        // A walk that just happened is always celebrated, however many awards it earned at once.
        let justWalked = savedJustNow || earnedNow.values.contains { abs($0.timeIntervalSinceNow) < 6 * 3600 }
        let celebrateThem = initialised && !silent && (earnedNow.count <= 2 || justWalked)
        for (id, date) in earnedNow { unlocked[id] = date }
        Self.saveUnlocked(unlocked)
        if celebrateThem {
            // Added to anything still waiting rather than replacing it.
            celebrate = AchievementID.allCases.filter { earnedNow[$0] != nil || celebrate.contains($0) }
            saveCelebration()
        }
    }

    private func updateAnimals(historyRead: Bool, silent: Bool = false) {
        let earned = Set(AnimalID.unlocked(distanceMeters: lifetimeDistanceMeters))
        let new = earned.subtracting(unlockedAnimals)
        guard !new.isEmpty else { return }
        unlockedAnimals.formUnion(new)
        defaults.set(unlockedAnimals.map(\.rawValue), forKey: Self.animalsKey)
        // Same rule as achievements: no celebrating the first read or a sudden pile.
        if debugDistanceKm != nil || (!silent && defaults.bool(forKey: Self.initialisedKey) && new.count <= 1) {
            celebrateAnimals = AnimalID.allCases.filter { new.contains($0) || celebrateAnimals.contains($0) }
            saveCelebration()
        }
    }

    private static func loadAnimals() -> Set<AnimalID> {
        let raw = UserDefaults.standard.stringArray(forKey: animalsKey) ?? []
        return Set(raw.compactMap(AnimalID.init(rawValue:))).union([.sloth])
    }

    private static func loadUnlocked() -> [AchievementID: Date] {
        guard let data = UserDefaults.standard.data(forKey: unlockedKey),
              let raw = try? JSONDecoder().decode([String: Date].self, from: data) else { return [:] }
        return Dictionary(uniqueKeysWithValues: raw.compactMap { key, date in AchievementID(rawValue: key).map { ($0, date) } })
    }

    private static func saveUnlocked(_ unlocked: [AchievementID: Date]) {
        let raw = Dictionary(uniqueKeysWithValues: unlocked.map { ($0.key.rawValue, $0.value) })
        UserDefaults.standard.set(try? JSONEncoder().encode(raw), forKey: unlockedKey)
    }
}
