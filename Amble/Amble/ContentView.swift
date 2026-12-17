import SwiftUI

/// Root: the welcome page on first launch, then the walking screen and the weekly goals.
struct ContentView: View {
    @AppStorage(Onboarding.storageKey) private var onboardingVersion = 0
    @State private var asking = false

    var body: some View {
        if onboardingVersion < Onboarding.currentVersion {
            // Nothing else is created yet, so no Bluetooth or Health prompts appear before the notice is accepted.
            OnboardingView(isBusy: asking) { demo in proceed(demo: demo) }
        } else {
            MainTabs()
        }
    }
}

extension CGFloat {
    /// Left and right edge of everything on the tabs: the line on which the floating tab bar ends.
    static let pageMargin: CGFloat = 21
}

extension ContentView {
    /// Apple Health is asked first and on its own; only then is the pad connection created, which asks for Bluetooth.
    /// This way the two iOS prompts do not appear on top of each other.
    private func proceed(demo: Bool) {
        guard !asking else { return }
        asking = true
        Task { @MainActor in
            try? await HealthWriter().requestAuthorization()
            onboardingVersion = Onboarding.currentVersion
            if demo { PadConnection.shared.startDemo() }
            asking = false
        }
    }
}

private struct MainTabs: View {
    @State private var store = GoalsStore.shared
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage(Units.choiceKey, store: Units.store) private var unitChoice: UnitChoice = .automatic
    private let pad = PadConnection.shared
    @State private var showCelebration = false
    /// Whether the popup is really on screen (as opposed to only asked for while another sheet was up).
    @State private var celebrationVisible = false

    private var celebrationDue: Bool { !store.celebrate.isEmpty || !store.celebrateAnimals.isEmpty }

    var body: some View {
        TabView {
            Tab("Walk", systemImage: "figure.walk") { NavigationStack { WalkTab() } }
            Tab("Journeys", systemImage: "signpost.right.fill") { NavigationStack { JourneysView() } }
            Tab("Goals", systemImage: "target") { GoalsView() }
            Tab("Awards", systemImage: "trophy.fill") { NavigationStack { AchievementsView() } }
        }
        .tint(Theme.accent)
        // Keep the history (goals, achievements) current whichever tab is open.
        .task {
            #if DEBUG
            await ScreenshotSeed.runIfRequested()
            #endif
            await store.refresh()
        }
        .onChange(of: pad.healthQueue.savedWalkCount) { _, _ in Task { await store.refresh() } }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Task { await store.refresh() } }
        }
        .sheet(isPresented: $showCelebration, onDismiss: { store.clearCelebration() }) {
            UnlockSheet(ids: store.celebrate, animals: store.celebrateAnimals) { store.clearCelebration() }
                .onAppear { celebrationVisible = true }
                .onDisappear { celebrationVisible = false }
        }
        // SwiftUI silently drops a sheet requested while another sheet or alert is up (the walk details sheet that is
        // closing, settings, a Health alert). So keep asking until the popup is really on screen.
        .task(id: celebrationDue) {
            while celebrationDue && !Task.isCancelled {
                if !celebrationVisible {
                    showCelebration = false
                    try? await Task.sleep(for: .milliseconds(100))
                    showCelebration = celebrationDue
                }
                try? await Task.sleep(for: .milliseconds(1500))
            }
            showCelebration = false
        }
        // Last, so every screen and sheet inside shows the same units.
        .environment(\.units, Units(choice: unitChoice))
    }
}

/// The pad screen, or the manual timer for pads without Bluetooth.
private struct WalkTab: View {
    @AppStorage(ManualWalk.modeKey) private var manualMode = false

    var body: some View {
        if manualMode { ManualWalkView() } else { WalkView() }
    }
}
