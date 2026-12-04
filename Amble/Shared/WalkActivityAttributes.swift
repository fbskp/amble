import ActivityKit
import Foundation

/// Shared by the app (which starts and updates the Live Activity) and the widget extension (which draws it).
struct WalkActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var speedKmh: Double
        var distanceMeters: Int
        var steps: Int
        var energyKcal: Int
        /// The timer counts up from here, so it needs no updates to keep running.
        var timerStart: Date
        /// Set while the walk is paused: the timer freezes at this moment.
        var pausedAt: Date?
        /// A walk timed by hand: there is no speed, distance, steps or energy to show, only the timer.
        var isManual = false
        /// Whether the Live Activity offers a pause button: always for a manual walk, for a pad only while
        /// Amble can control it.
        var canPause = true

        var isPaused: Bool { pausedAt != nil }

        /// Whole minutes walked at `now`, frozen while paused. The compact Dynamic Island shows these.
        func elapsedMinutes(at now: Date = Date()) -> Int {
            max(0, Int((pausedAt ?? now).timeIntervalSince(timerStart))) / 60
        }
    }

    var padName: String
    /// The timer on screen counts from here, so it ticks without any updates from the app.
    var startDate: Date
}
