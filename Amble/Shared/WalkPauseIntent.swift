import AppIntents
import Foundation

/// The pause button on the Live Activity. Compiled into the widget (which draws the button) and the app. iOS runs
/// a Live Activity intent in the app's process, launching it in the background if needed, so only the app sets
/// `WalkPauseControl.toggle`; the widget never runs `perform`.
struct ToggleWalkPauseIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Pause or resume walk"
    static let isDiscoverable = false

    init() {}

    func perform() async throws -> some IntentResult {
        await WalkPauseControl.run()
        return .result()
    }
}

/// What the pause button does, set by the app when it launches.
@MainActor
enum WalkPauseControl {
    static var toggle: (@MainActor () -> Void)?

    static func run() { toggle?() }
}
