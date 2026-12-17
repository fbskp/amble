import Foundation

/// This week's goal progress. The app saves it into the shared App Group container so the home screen widget
/// can show it without reading Apple Health, which is locked whenever the phone is.
struct GoalsSnapshot: Codable, Equatable {
    var weekStart: Date
    var weekEnd: Date
    var days: Int
    var minutes: Int
    var goalDays: Int
    var goalMinutes: Int
    var streak: Int

    var isComplete: Bool { days >= goalDays && minutes >= goalMinutes }
    var dayProgress: Double { goalDays > 0 ? min(1, Double(days) / Double(goalDays)) : 1 }
    var minuteProgress: Double { goalMinutes > 0 ? min(1, Double(minutes) / Double(goalMinutes)) : 1 }

    /// What this data means at `date`. Walks are only saved by the app, so once the saved week has ended
    /// the new week is empty until the app saves something.
    func adjusted(to date: Date, calendar: Calendar = .current) -> GoalsSnapshot {
        guard date >= weekEnd, let week = calendar.dateInterval(of: .weekOfYear, for: date) else { return self }
        var next = self
        next.weekStart = week.start
        next.weekEnd = week.end
        next.days = 0
        next.minutes = 0
        // The streak carries on only if the week that just ended was complete and directly precedes this one.
        let followsDirectly = abs(week.start.timeIntervalSince(weekEnd)) < 1
        next.streak = (isComplete && followsDirectly) ? streak : 0
        return next
    }

    /// Shown in the widget gallery and as a placeholder.
    static var sample: GoalsSnapshot {
        let week = Calendar.current.dateInterval(of: .weekOfYear, for: Date())
        return GoalsSnapshot(weekStart: week?.start ?? Date(), weekEnd: week?.end ?? Date().addingTimeInterval(7 * 86_400),
                             days: 2, minutes: 55, goalDays: 3, goalMinutes: 90, streak: 2)
    }
}

enum GoalsSnapshotStore {
    static let appGroup = "group.org.biskup.amble"
    static let widgetKind = "GoalsWidget"
    private static let key = "goalsSnapshot"

    private static var defaults: UserDefaults? { UserDefaults(suiteName: appGroup) }

    static func save(_ snapshot: GoalsSnapshot) {
        guard let defaults, let data = try? JSONEncoder().encode(snapshot) else { return }
        defaults.set(data, forKey: key)
    }

    static func load() -> GoalsSnapshot? {
        guard let data = defaults?.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(GoalsSnapshot.self, from: data)
    }
}

/// The short encouragement under the rings, worded separately for each count so every language
/// can apply its own plural rules.
enum GoalMessage {
    static func text(days: Int, minutes: Int, goalDays: Int, goalMinutes: Int) -> String {
        if days >= goalDays && minutes >= goalMinutes { return String(localized: "Goal reached. Your companion is proud of you.") }
        let daysLeft = max(0, goalDays - days)
        let minutesLeft = max(0, goalMinutes - minutes)
        switch (daysLeft, minutesLeft) {
        case (0, let m): return String(localized: "\(String(localized: "\(m) more minutes")) to go. No rush.")
        case (let d, 0): return String(localized: "\(String(localized: "\(d) more active days")) to go. No rush.")
        case (let d, let m): return String(localized: "\(String(localized: "\(d) more active days")) and \(String(localized: "\(m) more minutes")) to go. No rush.")
        }
    }
}
