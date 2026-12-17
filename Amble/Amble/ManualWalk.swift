import Foundation
import Observation
import AmbleCore

/// A walk timed by hand, for pads without Bluetooth. Amble only keeps the time; when the walk ends, the user
/// enters what the pad's display showed. The open walk is kept on disk, so it survives an app restart.
@MainActor @Observable
final class ManualWalk {
    static let shared = ManualWalk()
    /// Whether the Walk tab shows the manual screen instead of the pad screen.
    static let modeKey = "manualMode"
    private static let stateKey = "manualWalkState"
    /// Faster than this is not a walk on a pad, so it is most likely a typing slip.
    static let fastestPlausibleKmh = 15.0

    private struct State: Codable {
        var start: Date
        var pausedAt: Date?
        var pauses: [WalkPause] = []
        /// Set once the user pressed Stop; the walk then waits for its details.
        var end: Date?
    }

    private var state: State? {
        didSet {
            persist()
            // Starting or dropping a walk changes whether today still needs a reminder.
            if (oldValue == nil) != (state == nil) { Task { await Reminder.reschedule() } }
        }
    }
    private let defaults: UserDefaults
    private let activity = WalkActivityController(manual: true)

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        state = defaults.data(forKey: Self.stateKey).flatMap { try? JSONDecoder().decode(State.self, from: $0) }
    }

    var isRunning: Bool { state != nil && state?.end == nil }
    var isPaused: Bool { state?.pausedAt != nil && state?.end == nil }
    /// The walk has been stopped and its distance is still to be entered.
    var isAwaitingDetails: Bool { state?.end != nil }
    var start: Date? { state?.start }

    /// Walked time at `date`: the span so far minus paused time. Stands still while paused or stopped.
    func activeSeconds(at date: Date = Date()) -> TimeInterval {
        guard let s = state else { return 0 }
        let until = s.end ?? s.pausedAt ?? date
        let paused = s.pauses.reduce(0) { $0 + $1.end.timeIntervalSince($1.start) }
        return max(0, until.timeIntervalSince(s.start) - paused)
    }

    func begin() {
        guard state == nil else { return }
        state = State(start: Date())
        startActivity()
    }

    // MARK: Live Activity

    private func activityState() -> WalkActivityAttributes.ContentState {
        // The timer on the lock screen counts up from `timerStart` and freezes at `pausedAt`.
        let reference = state?.pausedAt ?? Date()
        let timerStart = Date(timeIntervalSinceReferenceDate: floor(reference.timeIntervalSinceReferenceDate - activeSeconds(at: reference)))
        return .init(speedKmh: 0, distanceMeters: 0, steps: 0, energyKcal: 0, timerStart: timerStart,
                     pausedAt: state?.pausedAt, isManual: true)
    }

    /// Starts the Live Activity for a running walk, or adopts one that is still there after a restart.
    /// iOS only allows starting one in the foreground, so this is also called when the app becomes active.
    func startActivity() {
        guard isRunning, let start = state?.start else { return }
        activity.start(padName: String(localized: "Manual walk"), startDate: start, state: activityState())
    }

    func pause() {
        guard var s = state, s.pausedAt == nil, s.end == nil else { return }
        s.pausedAt = Date()
        state = s
        activity.update(activityState(), force: true)
    }

    func resume() {
        guard var s = state, let at = s.pausedAt, s.end == nil else { return }
        s.pauses.append(WalkPause(start: at, end: Date()))
        s.pausedAt = nil
        state = s
        activity.update(activityState(), force: true)
    }

    /// Ends the timing. Returns false (and forgets the walk) when it was too short to keep.
    @discardableResult
    func stop() -> Bool {
        guard var s = state, s.end == nil else { return false }
        // Stopped while paused: the walk ended when the pause began.
        s.end = s.pausedAt ?? Date()
        state = s
        activity.end(activityState())
        if activeSeconds() < WalkRecorder.minimumWalkSeconds {
            discard()
            return false
        }
        return true
    }

    func discard() { state = nil }

    /// Longest distance accepted for the walk's length, in metres.
    var plausibleMaxMeters: Double { activeSeconds() / 3600 * Self.fastestPlausibleKmh * 1000 }

    /// Builds the walk from what the user entered and clears the timer. Steps are estimated from the distance
    /// at the walk's average speed when the user gives none.
    func finish(distanceMeters: Double, steps: Int?, energyKcal: Int?, model: StepModel) -> WalkSession? {
        guard let s = state, let end = s.end, distanceMeters > 0 else { return nil }
        var walk = WalkSession(start: s.start, end: end, distanceMeters: distanceMeters,
                               energyKcal: Double(energyKcal ?? Self.estimatedEnergyKcal(distanceMeters: distanceMeters)), steps: 0,
                               pauses: s.pauses.isEmpty ? nil : s.pauses, isManual: true)
        if let steps {
            walk.steps = steps
            walk.stepsEstimated = false
        } else {
            let speed = walk.activeSeconds > 0 ? walk.averageSpeedKmh : StepModel.referenceSpeedKmh
            walk.steps = Int(model.steps(forDistance: distanceMeters, atSpeedKmh: speed).rounded())
        }
        state = nil
        return walk
    }

    /// Active energy when the user gives none: walking costs about 0.5 kcal per kilogram and kilometre on top of
    /// resting. Amble does not know the user's weight, so it assumes an average adult.
    static let assumedWeightKg = 70.0
    static func estimatedEnergyKcal(distanceMeters: Double) -> Int {
        Int((0.5 * assumedWeightKg * distanceMeters / 1000).rounded())
    }

    private func persist() {
        if let state { defaults.set(try? JSONEncoder().encode(state), forKey: Self.stateKey) }
        else { defaults.removeObject(forKey: Self.stateKey) }
    }
}
