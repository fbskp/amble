import SwiftUI
import AmbleCore

/// The Walk tab for pads without Bluetooth: a timer, and a form for the numbers when the walk ends.
struct ManualWalkView: View {
    private let pad = PadConnection.shared
    @State private var walk = ManualWalk.shared
    @State private var showSettings = false
    @AppStorage(ManualWalk.modeKey) private var manualMode = false
    @AppStorage(Nudges.enabledKey) private var bubblesOn = true
    @Environment(\.scenePhase) private var scenePhase
    @State private var bubble: LocalizedStringResource?
    @State private var shownJourney: Journey.ID?

    var body: some View {
        VStack(spacing: 18) {
            Spacer(minLength: 0)
            // While a journey is on, its landscape takes the belt's place.
            Group {
                if let journey = trail {
                    // The pad reports nothing, so the scenery passes at a leisurely pace and the distance stands
                    // still until the numbers are entered.
                    JourneyWalkView(speedKmh: isMoving ? 1.2 : 0, isAwake: isMoving, companion: GoalsStore.shared.companion,
                                    journey: journey, meters: JourneyLog.shared.progress(journey).meters)
                } else {
                    SlothView(speedKmh: 1.2, isAwake: isMoving, companion: GoalsStore.shared.companion)
                        .aspectRatio(SlothArt.designSize.width / SlothArt.designSize.height, contentMode: .fit)
                }
            }
                // The landscape is as wide as the page and limits its own height; the belt keeps its size.
                .frame(maxHeight: trail == nil ? 220 : 280)
                .overlay(alignment: .topLeading) {
                    if let bubble {
                        SpeechBubble(text: bubble)
                            .frame(maxWidth: 230, alignment: .leading)
                            .transition(.opacity.combined(with: .scale(scale: 0.9, anchor: .bottomTrailing)))
                    }
                }
            TimelineView(.periodic(from: .now, by: 1)) { context in
                VStack(spacing: 2) {
                    Text(Self.clock(walk.activeSeconds(at: context.date)))
                        .font(.system(size: 72, weight: .bold, design: .rounded))
                        .monospacedDigit()
                        .minimumScaleFactor(0.6)
                        .lineLimit(1)
                        .foregroundStyle(Theme.textGradient)
                    if walk.isPaused { Text("paused").font(.title3).foregroundStyle(Theme.accent) }
                }
            }
            Text(walk.isRunning
                 ? "Walking on your pad. Press Stop when you are done, then enter what its display shows."
                 : "Start the timer when you start your pad. Afterwards you enter the distance from its display.")
                .font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center)
            Spacer(minLength: 0)
            controls
        }
        .padding(.horizontal, .pageMargin).padding(.bottom)
        .navigationBarTitleDisplayMode(.inline)
        .onChange(of: JourneyLog.shared.underway?.id, initial: true) { _, id in if let id { shownJourney = id } }
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button { showSettings = true } label: { Image(systemName: "gearshape") }
                    .accessibilityLabel("Settings")
            }
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button("Use a Bluetooth pad") { manualMode = false }
                        .disabled(walk.isRunning || walk.isAwaitingDetails)
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "hand.tap").font(.footnote)
                        Text("Manual").font(.footnote)
                        Image(systemName: "chevron.down").font(.caption2).foregroundStyle(.secondary)
                    }
                    .foregroundStyle(Theme.accent)
                }
            }
        }
        .tint(Theme.accent)
        .task(id: NudgeKey(context: nudgeContext, enabled: bubblesOn)) { await runNudges() }
        .onAppear { walk.startActivity() }
        .onChange(of: scenePhase) { _, phase in if phase == .active { walk.startActivity() } }
        .sheet(isPresented: $showSettings) { SettingsView(stride: pad.stride) }
        .sheet(isPresented: Binding(get: { walk.isAwaitingDetails }, set: { _ in })) {
            ManualWalkDetailsSheet(walk: walk)
                .interactiveDismissDisabled()
        }
        .alert(pad.healthQueue.alert?.title ?? "",
               isPresented: Binding(get: { pad.healthQueue.alert != nil }, set: { if !$0 { pad.healthQueue.dismissAlert() } }),
               presenting: pad.healthQueue.alert) { _ in
            Button("OK") {}
        } message: { alert in
            Text(alert.message)
        }
        // The phone may lock while the pad runs; the timer works from dates, so nothing is lost.
        .onChange(of: walk.isRunning) { _, running in UIApplication.shared.isIdleTimerDisabled = running }
    }

    private var isMoving: Bool { walk.isRunning && !walk.isPaused }

    /// The journey to show. It stays after the walk that finishes it, so the last arrival is announced.
    private var trail: Journey? {
        let log = JourneyLog.shared
        return log.underway ?? log.active.flatMap { $0.id == shownJourney ? $0 : nil }
    }

    // MARK: Companion remarks

    private struct NudgeKey: Equatable { let context: NudgeContext; let enabled: Bool }

    /// The speed is unknown, so a walk counts as a medium pace.
    private var nudgeContext: NudgeContext {
        if walk.isPaused { return .paused }
        if walk.isRunning { return .walking(.medium) }
        return .idle(goalsMet: GoalsStore.shared.isCurrentWeekComplete)
    }

    private func runNudges() async {
        bubble = nil
        guard bubblesOn else { return }
        var last: String?
        var wait = 2.5
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(wait))
            guard !Task.isCancelled else { return }
            let line = Nudges.line(for: nudgeContext, companion: GoalsStore.shared.companion, avoiding: last)
            last = line.key
            withAnimation(.easeOut(duration: 0.3)) { bubble = line }
            try? await Task.sleep(for: .seconds(7))
            guard !Task.isCancelled else { return }
            withAnimation(.easeIn(duration: 0.3)) { bubble = nil }
            wait = 40
        }
    }

    private var controls: some View {
        HStack(spacing: 12) {
            if walk.isRunning {
                if walk.isPaused {
                    bigButton("Resume", fill: Theme.gradient) { walk.resume() }
                } else {
                    bigButton("Pause", fill: Theme.teal) { walk.pause() }
                }
                bigButton("Stop", fill: Color.red) { stop() }
            } else {
                bigButton("Start", fill: Theme.gradient) { walk.begin() }
            }
        }
    }

    private func stop() {
        if !walk.stop() {
            pad.healthQueue.show(HealthAlert(title: String(localized: "Walk too short"),
                                             message: String(localized: "That walk lasted less than \(Int(WalkRecorder.minimumWalkSeconds)) seconds, so it was not saved to Health.")))
        }
    }

    private func bigButton(_ title: LocalizedStringKey, fill: some ShapeStyle, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.headline)
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, minHeight: 54)
                .background(fill, in: RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain)
    }

    private static func clock(_ seconds: TimeInterval) -> String {
        let s = Int(seconds)
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
                         : String(format: "%d:%02d", s / 60, s % 60)
    }
}

/// Asks for what the pad's display showed. Only the distance is required.
private struct ManualWalkDetailsSheet: View {
    let walk: ManualWalk
    @Environment(\.units) private var units
    @State private var distance: Double?
    @State private var steps: Int?
    @State private var energy: Int?

    private let pad = PadConnection.shared
    private var distanceUnit: String { units.isMetric ? "km" : "mi" }
    private var meters: Double { (distance ?? 0) * 1000 * units.kmPerSpeedUnit }
    private var tooFar: Bool { meters > walk.plausibleMaxMeters }
    private var canSave: Bool { meters > 0 && !tooFar }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    LabeledContent("Time") { Text(Duration.seconds(walk.activeSeconds()), format: .time(pattern: .hourMinuteSecond)) }
                    field("Distance", unit: distanceUnit, value: $distance)
                } footer: {
                    if tooFar {
                        Text("That is further than anyone walks in this time. Please check the distance.").foregroundStyle(.red)
                    } else {
                        Text("Required. Use the distance shown on your pad.")
                    }
                }
                Section {
                    LabeledContent("Steps") {
                        TextField("Optional", value: $steps, format: .number)
                            .keyboardType(.numberPad).multilineTextAlignment(.trailing)
                    }
                    LabeledContent("Energy") {
                        HStack(spacing: 6) {
                            TextField("Optional", value: $energy, format: .number)
                                .keyboardType(.numberPad).multilineTextAlignment(.trailing)
                            Text("kcal").foregroundStyle(.secondary)
                        }
                    }
                } footer: {
                    Text("Optional. Without steps or energy, Amble estimates them from the distance and your average speed.")
                }
            }
            .navigationTitle("Save walk")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Discard", role: .destructive) { walk.discard() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") { save() }.disabled(!canSave)
                }
            }
        }
        .tint(Theme.accent)
    }

    private func field(_ title: LocalizedStringKey, unit: String, value: Binding<Double?>) -> some View {
        LabeledContent(title) {
            HStack(spacing: 6) {
                TextField("Required", value: value, format: .number)
                    .keyboardType(.decimalPad).multilineTextAlignment(.trailing)
                Text(unit).foregroundStyle(.secondary)
            }
        }
    }

    private func save() {
        let count = steps.flatMap { $0 > 0 ? $0 : nil }
        guard let session = walk.finish(distanceMeters: meters, steps: count, energyKcal: energy.flatMap { $0 > 0 ? $0 : nil }, model: pad.stepModel) else { return }
        pad.healthQueue.enqueue(session)
    }
}
