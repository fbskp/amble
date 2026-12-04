import ActivityKit
import Foundation
import os

/// Starts, updates and ends the walk's Live Activity (lock screen / Dynamic Island).
@MainActor
final class WalkActivityController {
    typealias ContentState = WalkActivityAttributes.ContentState

    private var liveActivity: Activity<WalkActivityAttributes>?
    private var lastUpdate = Date.distantPast
    private var lastPublishedSpeed = -1.0
    private var lastPublishedState: ContentState?
    /// The minutes the compact island shows, which only an update can change.
    private var lastPublishedMinutes = -1
    /// The speed in the latest state the app passed in, and since when it has stayed there.
    private var lastSeenSpeed = -1.0
    private var speedSteadySince = Date.distantPast
    /// How long the speed must hold before it counts as the end of a ramp.
    private static let settleTime = 2.0
    private let log = Logger(subsystem: "org.biskup.amble", category: "activity")
    /// Manual walks and pad walks each have their own controller. Each only adopts and ends activities of its own
    /// kind: the pad connection keeps running in manual mode and ends its walk on every disconnect or idle report,
    /// which would otherwise take a manual walk's activity with it.
    private let isManual: Bool

    init(manual: Bool) { isManual = manual }

    /// The running Walk activities this controller is responsible for.
    private var ownActivities: [Activity<WalkActivityAttributes>] {
        Activity<WalkActivityAttributes>.activities.filter { $0.content.state.isManual == isManual }
    }

    /// Whether two states look the same on screen (the timer runs by itself and is ignored).
    private func sameContent(_ a: ContentState, _ b: ContentState) -> Bool {
        a.speedKmh == b.speedKmh && a.distanceMeters == b.distanceMeters && a.steps == b.steps
            && a.energyKcal == b.energyKcal && a.pausedAt == b.pausedAt && a.canPause == b.canPause
    }

    /// iOS only allows starting a Live Activity while the app is in the foreground; updates and ending work in the background.
    func start(padName: String, startDate: Date, state: ContentState) {
        guard liveActivity == nil, ActivityAuthorizationInfo().areActivitiesEnabled else { return }
        // After an app relaunch a previous activity may still be running: adopt it instead of starting a second one.
        let own = ownActivities
        if let existing = own.first {
            liveActivity = existing
            nonisolated(unsafe) let extras = Array(own.dropFirst())
            Task { @MainActor in
                for extra in extras {
                    nonisolated(unsafe) let handle = extra
                    await handle.end(nil, dismissalPolicy: .immediate)
                }
            }
            return
        }
        let attributes = WalkActivityAttributes(padName: padName, startDate: startDate)
        do {
            liveActivity = try Activity.request(attributes: attributes, content: .init(state: state, staleDate: nil))
            lastUpdate = Date()
            lastPublishedSpeed = state.speedKmh
            lastPublishedState = state
            lastPublishedMinutes = state.elapsedMinutes()
        } catch {
            log.notice("live activity not started: \(error.localizedDescription)")
        }
    }

    func update(_ state: ContentState, force: Bool = false) {
        guard let activity = liveActivity else { return }
        // Every update redraws the island, which shows as a visible jump, and iOS rate limits updates.
        // The pad changes speed in 0.1 km/h steps about twice a second, so a speed change is a ramp of many steps.
        // So: while the speed is still changing, publish nothing but a new minute, and keep showing the last
        // published speed; once it has held for a moment, publish the final speed. Otherwise at most every 30 s
        // (for the numbers on the lock screen), and never with identical content.
        let now = Date()
        if abs(state.speedKmh - lastSeenSpeed) >= 0.05 {
            lastSeenSpeed = state.speedKmh
            speedSteadySince = now
        }
        let ramping = now.timeIntervalSince(speedSteadySince) < Self.settleTime
        var state = state
        if ramping, !force, lastPublishedSpeed >= 0 { state.speedKmh = lastPublishedSpeed }

        let minutes = state.elapsedMinutes()
        let sinceLast = now.timeIntervalSince(lastUpdate)
        let speedChanged = abs(state.speedKmh - lastPublishedSpeed) >= 0.05
        let minuteChanged = minutes != lastPublishedMinutes
        guard force || minuteChanged || speedChanged || (!ramping && sinceLast >= 30) else { return }
        if !force, !minuteChanged, let last = lastPublishedState, sameContent(state, last) { return }
        lastUpdate = Date()
        lastPublishedSpeed = state.speedKmh
        lastPublishedState = state
        lastPublishedMinutes = minutes
        // Activity is only ever used from the main actor here, so handing it to a main-actor task is safe.
        nonisolated(unsafe) let handle = activity
        Task { @MainActor in await handle.update(.init(state: state, staleDate: nil)) }
    }

    /// Ends every Walk activity of this kind, not only the one this process started: after an app relaunch
    /// (update, crash) the old activity would otherwise stay on the lock screen with its timer still counting.
    func end(_ state: ContentState) {
        let all = ownActivities
        liveActivity = nil
        lastPublishedState = nil
        lastPublishedMinutes = -1
        lastSeenSpeed = -1
        guard !all.isEmpty else { return }
        nonisolated(unsafe) let handles = all
        // .immediate: a finished activity must not linger, because its timer keeps running.
        Task { @MainActor in
            for activity in handles {
                nonisolated(unsafe) let handle = activity
                await handle.end(.init(state: state, staleDate: nil), dismissalPolicy: .immediate)
            }
        }
    }
}
