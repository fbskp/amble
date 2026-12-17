import SwiftUI
import AmbleCore

struct WalkView: View {
    private let pad = PadConnection.shared
    @State private var showPicker = false
    @State private var showSettings = false
    @State private var showPresets = false
    @State private var bubble: LocalizedStringResource?
    @AppStorage(Nudges.enabledKey) private var bubblesOn = true
    @Environment(\.units) private var units
    /// Height this screen has between the bars. The sloth, the gap above it and the speed are sized from it,
    /// so the proportions hold from a small iPhone to an unfolded one.
    @State private var availableHeight: CGFloat = 0
    /// Compact height means landscape, which includes the iPhone Duo's tent mode on its outer screen.
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    private var compact: Bool { verticalSizeClass == .compact }
    /// A small iPhone held upright: the four read-outs share one row, so the picture above them stays large enough.
    private var isShort: Bool { !compact && availableHeight > 0 && availableHeight < 620 }

    /// Proportions taken from a standard iPhone, where the screen has about 680 pt between the bars.
    private func share(_ fraction: CGFloat, fallback: CGFloat) -> CGFloat {
        availableHeight > 0 ? availableHeight * fraction : fallback
    }
    private var slothMaxHeight: CGFloat { share(compact ? 0.45 : 0.36, fallback: 220) }
    private var topGap: CGFloat { share(0.025, fallback: 16) }
    private var speedFontSize: CGFloat { min(max(share(compact ? 0.17 : 0.12, fallback: 80), 60), compact ? 90 : 120) }

    var body: some View {
        VStack(spacing: 14) {
            // No step length in Health: a quiet hint instead of a dialog; the step estimate needs it.
            if pad.stride.needsSetup {
                Button { showSettings = true } label: {
                    Label("Set your step length for better step counts", systemImage: "figure.walk.motion")
                        .font(.footnote)
                        .padding(.horizontal, 12).padding(.vertical, 8)
                        .background(Theme.accent.opacity(0.12), in: Capsule())
                }
                .buttonStyle(.plain)
                .foregroundStyle(Theme.accent)
            }
            // A small gap above; the free room is shared between the picture, the read-outs and the controls.
            Spacer(minLength: 0).frame(maxHeight: topGap)
            if compact {
                // Tent mode and landscape: little height, plenty of width. Two equal columns, each grouped and centred,
                // so the free room sits around the content instead of in gaps inside it.
                HStack(spacing: 32) {
                    hero
                        // The artwork keeps empty headroom for the speech bubble, so the box is centred but the
                        // visible snail sits low. Lift it by about that headroom to centre what you actually see.
                        .offset(y: -slothMaxHeight * 0.1)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                    VStack(spacing: 16) {
                        metricsGrid
                        controls
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            } else {
                // The picture takes the free height first, up to its limit; the gaps get what is left.
                hero.layoutPriority(1)
                Spacer(minLength: 0)
                metricsGrid
                Spacer(minLength: 0)
                controls
            }
        }
        .padding(.horizontal, .pageMargin)
        .padding(.bottom)
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { availableHeight = $0 }
        // No title: the speed is this screen's headline, and the tab already says where you are.
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { toolbar }
        .tint(Theme.accent)
        .task(id: NudgeKey(context: nudgeContext, enabled: bubblesOn)) { await runNudges() }
        .alert(pad.healthQueue.alert?.title ?? "",
               isPresented: Binding(get: { pad.healthQueue.alert != nil }, set: { if !$0 { pad.healthQueue.dismissAlert() } }),
               presenting: pad.healthQueue.alert) { _ in
            Button("OK") {}
        } message: { alert in
            Text(alert.message)
        }
        .sheet(isPresented: $showPicker) { DevicePickerView(pad: pad) }
        .sheet(isPresented: $showSettings) { SettingsView(stride: pad.stride) }
        .onChange(of: pad.keepScreenOn) { _, active in
            // Keep the screen on while the belt runs; the phone may otherwise lock mid-walk.
            UIApplication.shared.isIdleTimerDisabled = active
        }
    }

    private var hero: some View {
    VStack(spacing: 4) {
        // Slower and faster flank the sloth, far from Pause and Stop, so a tap while walking cannot hit those.
        // The buttons sit over the empty margins of the artwork, so the sloth can use the full width.
        ZStack(alignment: Alignment(horizontal: .center, vertical: .pictureCenter)) {
            // The sloth gives way first when the screen is short. While a journey is on, the trail takes the belt's place.
            Group {
                if let journey = JourneyLog.shared.underway {
                    JourneyWalkView(speedKmh: pad.data.speedKmh ?? 0, isAwake: pad.isBeltActive || pad.isStopping || (pad.data.speedKmh ?? 0) > 0.1,
                                    companion: GoalsStore.shared.companion, journey: journey,
                                    meters: JourneyLog.shared.progress(journey).meters + Double(pad.openWalkMeters))
                } else {
                    SlothView(speedKmh: pad.data.speedKmh ?? 0, isAwake: pad.isBeltActive || pad.isStopping || (pad.data.speedKmh ?? 0) > 0.1,
                              companion: GoalsStore.shared.companion)
                        .aspectRatio(SlothArt.designSize.width / SlothArt.designSize.height, contentMode: .fit)
                        // The snail's head reaches further right than the others', so it keeps clear of the + button.
                        .padding(.horizontal, GoalsStore.shared.companion == .snail ? 36 : 0)
                }
            }
            .frame(minHeight: 70, maxHeight: max(70, slothMaxHeight) + (onTrail ? 30 : 0))   // the line under the landscape
            HStack {
                stepButton("minus", delta: -0.1)
                Spacer()
                stepButton("plus", delta: 0.1)
            }
            // Keeps the buttons off the edge of the landscape.
            .padding(.horizontal, onTrail ? 12 : 0)
            .disabled(!pad.canControl || !pad.isBeltActive)
        }
        // The companion's remark floats over the empty space above its back, clear of the speed buttons.
        .overlay(alignment: .topLeading) {
            if let bubble {
                SpeechBubble(text: bubble)
                    .frame(maxWidth: 230, alignment: .leading)
                    .padding(.leading, 4)
                    .transition(.opacity.combined(with: .scale(scale: 0.9, anchor: .bottomTrailing)))
            }
        }
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Text(units.speed(pad.shownSpeedKmh), format: .number.precision(.fractionLength(1)))
                .font(.system(size: speedFontSize, weight: .bold, design: .rounded))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .foregroundStyle(Theme.textGradient)
            Group { if pad.isPaused { Text("paused") } else { Text(verbatim: units.speedSymbol) } }
                .font(.title3)
                .foregroundStyle(pad.isPaused ? AnyShapeStyle(Theme.accent) : AnyShapeStyle(.secondary))
            if canPickSpeed {
                Image(systemName: "chevron.down").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
            }
        }
        // Tapping the speed opens the quick-pick speeds, so they take no room on the screen.
        .contentShape(Rectangle())
        .onTapGesture { if canPickSpeed { showPresets = true } }
        .popover(isPresented: $showPresets) { presets }
        .presentationCompactAdaptation(.popover)
        .accessibilityAddTraits(.isButton)
        .accessibilityHint(canPickSpeed ? "Opens quick speeds" : "")
    }
    }

    private var metricsGrid: some View {
    Grid(horizontalSpacing: isShort ? 8 : 12, verticalSpacing: 10) {
        if isShort {
            GridRow {
                steps
                distance
                time
                energy
            }
        } else {
            GridRow {
                steps
                distance
            }
            GridRow {
                time
                energy
            }
        }
    }
    // Full height always. The read-outs may shrink to fit their width, which also makes them shrinkable in height,
    // and the stack between the picture and the buttons would otherwise squeeze them to 70 % and give the room to the gaps.
    .fixedSize(horizontal: false, vertical: true)
    }

    private var steps: some View { metric(isShort ? "Steps" : "Steps (est.)", "\(pad.sessionSteps)") }
    private var distance: some View { metric("Distance", units.distance(Double(pad.sessionDistanceMeters))) }
    private var time: some View { metric("Time", Self.clock(pad.sessionSeconds)) }
    private var energy: some View { metric("Energy", "\(pad.sessionEnergyKcal) kcal") }

    /// The system navigation bar holds the title, so it keeps clear of rounded display corners on every device.
    @ToolbarContentBuilder
    private var toolbar: some ToolbarContent {
        ToolbarItem(placement: .topBarLeading) {
            Button { showSettings = true } label: { Image(systemName: "gearshape") }
                .accessibilityLabel("Settings")
        }
        ToolbarItem(placement: .topBarTrailing) {
            Button { showPicker = true } label: {
                // Icon and text side by side, not a `Label`: a toolbar shows a Label as its icon only.
                HStack(spacing: 5) {
                    Image(systemName: "circle.fill").font(.system(size: 8)).foregroundStyle(connectionColor)
                    Text(connectionText).font(.footnote).foregroundStyle(connectionColor)
                    Image(systemName: "chevron.down").font(.caption2).foregroundStyle(.secondary)
                }
                .fixedSize()
                .padding(.horizontal, 4)
            }
        }
    }

    private func metric(_ title: LocalizedStringKey, _ value: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font((isShort ? Font.headline : .title2).weight(.semibold)).monospacedDigit()
                .lineLimit(1).minimumScaleFactor(0.7)
            Text(title).font(.caption).foregroundStyle(.secondary)
                .lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8)
        .background(Theme.accent.opacity(0.10), in: RoundedRectangle(cornerRadius: 14))
    }

    /// Large filled button used for Start and Stop.
    private func bigButton(_ title: LocalizedStringKey, fill: some ShapeStyle, enabled: Bool = true, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.headline)
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, minHeight: 54)
                .background(fill, in: RoundedRectangle(cornerRadius: 14))
                .opacity(enabled ? 1 : 0.4)
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }

    /// Kept short on purpose: the toolbar button collapses into an overflow menu when its text is too wide.
    /// Device name and details are shown in the picker sheet.
    private var connectionText: String {
        switch pad.state {
        case .bluetoothUnavailable: String(localized: "No Bluetooth")
        case .idle:
            switch pad.releaseReason {
            case .auto, .user: String(localized: "Disconnected")
            case nil: String(localized: "Select a pad")
            }
        case .connecting: String(localized: "Connecting...")
        case .connected: pad.isDemo ? String(localized: "Demo") : String(localized: "Connected")
        case .disconnected: String(localized: "Not in range")
        }
    }

    private var connectionColor: Color {
        switch pad.state {
        case .connected: pad.isDemo ? Theme.accent : .green
        case .connecting: .orange
        default: .red
        }
    }

    // MARK: Companion remarks

    private struct NudgeKey: Equatable { let context: NudgeContext; let enabled: Bool }

    private var nudgeContext: NudgeContext {
        if pad.isPaused { return .paused }
        if pad.isBeltActive { return NudgeContext(speedKmh: pad.data.speedKmh ?? 0) }
        return .idle(goalsMet: GoalsStore.shared.isCurrentWeekComplete)
    }

    /// Every so often the companion says something for a few seconds. Restarts when what it is doing changes.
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

    /// The landscape of a journey is showing instead of the belt.
    private var onTrail: Bool { JourneyLog.shared.underway != nil }

    private var canPickSpeed: Bool { pad.canControl && pad.isBeltActive }

    private var presets: some View {
        HStack(spacing: 10) {
            ForEach(pad.quickSpeeds(kmPerUnit: units.kmPerSpeedUnit), id: \.self) { value in
                Button(value.formatted(.number.precision(.fractionLength(0...1)))) {
                    pad.setSpeed(value * units.kmPerSpeedUnit)
                    showPresets = false
                }
                .buttonStyle(.bordered)
                .font(.title3.weight(.semibold))
            }
        }
        .padding()
        .presentationCompactAdaptation(.popover)
    }

    /// Both buttons are the same circle, so minus and plus look equally large.
    private func stepButton(_ symbol: String, delta: Double) -> some View {
        RepeatButton(size: 56, glass: onTrail) { pad.changeSpeed(by: delta, kmPerUnit: units.kmPerSpeedUnit) } label: {
            Image(systemName: symbol).font(.title2.weight(.bold))
        }
        .accessibilityLabel(delta > 0 ? "Faster" : "Slower")
    }

    private var controls: some View {
        VStack(spacing: 10) {
            if let error = pad.lastError {
                Text(error).font(.footnote).foregroundStyle(.red).multilineTextAlignment(.center)
            }
            if pad.isPaused {
                HStack(spacing: 12) {
                    bigButton("Resume", fill: Theme.gradient, enabled: pad.canControl) { pad.resume() }
                    bigButton("Finish", fill: Color.red, enabled: pad.canControl) { pad.stop() }
                }
            } else if pad.isBeltActive {
                HStack(spacing: 12) {
                    // A pad that rejected pause only gets Stop, instead of a button that never works.
                    if pad.pauseSupported { bigButton("Pause", fill: Theme.teal) { pad.pause() } }
                    bigButton("Stop", fill: Color.red) { pad.stop() }
                }
            } else {
                bigButton(pad.isStopping ? "Stopping..." : "Start", fill: Theme.gradient,
                          enabled: pad.canControl && !pad.isStopping) { pad.start() }
            }
        }
    }

    private static func clock(_ seconds: Int) -> String {
        String(format: "%d:%02d", seconds / 60, seconds % 60)
    }
}
