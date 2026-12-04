import SwiftUI

@main
struct AmbleApp: App {
    init() {
        // Create the connection right away, also on a background relaunch by Bluetooth, so iOS can hand the pad link back.
        // Not before the safety notice is accepted: creating it triggers the Bluetooth and Health prompts.
        if Onboarding.isAcknowledged { _ = PadConnection.shared }
        // The Live Activity's pause button. It may launch the app in the background, so this is set right away.
        WalkPauseControl.toggle = {
            let manual = ManualWalk.shared
            if manual.isRunning {
                // After a background launch, take over the running Live Activity so the change shows there.
                manual.startActivity()
                if manual.isPaused { manual.resume() } else { manual.pause() }
            } else if Onboarding.isAcknowledged {
                let pad = PadConnection.shared
                if pad.isPaused { pad.resume() } else { pad.pause() }
            }
        }
    }

    var body: some Scene {
        WindowGroup { ContentView() }
    }
}
