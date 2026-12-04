import ActivityKit
import SwiftUI
import WidgetKit

@main
struct AmbleWidgetsBundle: WidgetBundle {
    var body: some Widget {
        WalkLiveActivity()
        GoalsWidget()
    }
}

/// Counts up on its own and freezes while the walk is paused.
private struct WalkTimer: View {
    let state: WalkActivityAttributes.ContentState

    var body: some View {
        Text(timerInterval: state.timerStart...Date.distantFuture, pauseTime: state.pausedAt, countsDown: false, showsHours: false)
            .monospacedDigit()
    }
}

/// "51m", or "1h05" from an hour on. Frozen at the pause time while paused.
private func compactElapsed(_ state: WalkActivityAttributes.ContentState) -> String {
    let minutes = state.elapsedMinutes()
    return minutes < 60 ? "\(minutes)m" : String(format: "%dh%02d", minutes / 60, minutes % 60)
}

private func distanceText(_ meters: Int) -> String { Units.current.distance(Double(meters)) }

/// Speed with one decimal in the unit chosen in the app, in the user's number format (3,5 in German).
private func speedText(_ kmh: Double) -> String { Units.current.speedValue(kmh) }

/// "paused", or the speed unit.
private func speedLabel(_ state: WalkActivityAttributes.ContentState) -> Text {
    state.isPaused ? Text("paused") : Text(verbatim: Units.current.speedSymbol)
}

struct WalkLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: WalkActivityAttributes.self) { context in
            ActivityFamilyView(context: context)
                .activityBackgroundTint(Theme.teal)
                .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            DynamicIsland {
                // The same layout as the lock screen card: companion and name, the timer, then the four numbers.
                DynamicIslandExpandedRegion(.leading) {
                    HStack(spacing: 8) {
                        SlothFaceView().frame(width: 32, height: 32)
                        Text("Amble").font(.headline)
                    }
                    .padding(.leading, 8)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    WalkTimer(state: context.state)
                        .font(.title3.weight(.semibold).monospacedDigit())
                        .multilineTextAlignment(.trailing)
                        .foregroundStyle(Theme.green)
                        .frame(maxWidth: 90, alignment: .trailing)
                        .padding(.trailing, 8)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 8) {
                        if !context.state.isManual {
                            WalkMetrics(state: context.state, valueFont: .headline)
                        }
                        if context.state.canPause {
                            PauseButton(state: context.state, labelled: true)
                        }
                    }
                    .padding(.horizontal, 8)
                    .padding(.top, 6)
                }
            } compactLeading: {
                SlothFaceView().frame(width: 22, height: 22)
            } compactTrailing: {
                Group {
                    if context.state.isManual {
                        // A manual walk gets no updates, so only the self-running timer stays correct.
                        // A running timer text takes all the width it is offered, which makes the island wide, so the width
                        // is capped. Only capped, not fixed: the strip on an iPhone Duo is narrower than 40 pt, and a fixed
                        // width would clip the text there instead of letting it scale down.
                        WalkTimer(state: context.state)
                            .frame(maxWidth: 40, alignment: .trailing)
                    } else {
                        // Whole minutes are shorter than m:ss and fit the narrow strip on an iPhone Duo. Plain text takes
                        // only the width it needs, so the island centres it there. The app publishes each new minute.
                        Text(verbatim: compactElapsed(context.state))
                    }
                }
                .font(.caption2.weight(.semibold).monospacedDigit())
                .lineLimit(1).minimumScaleFactor(0.5)
                .foregroundStyle(Theme.green)
            } minimal: {
                SlothFaceView().frame(width: 22, height: 22)
            }
            .keylineTint(Theme.green)
        }
        // Also offer a compact card for the Apple Watch Smart Stack.
        .supplementalActivityFamilies([.small])
    }
}

/// iPhone gets the full card; the Apple Watch Smart Stack gets the small one.
private struct ActivityFamilyView: View {
    @Environment(\.activityFamily) private var family
    let context: ActivityViewContext<WalkActivityAttributes>

    var body: some View {
        switch family {
        case .small:
            SmallWatchView(context: context)
        default:
            LockScreenView(context: context)
                .padding()
                .background(Theme.gradient)
        }
    }
}

/// The companion and the walk timer, sized for a Watch card. Like the Dynamic Island it shows no speed,
/// so it needs no updates while walking: the timer runs by itself.
private struct SmallWatchView: View {
    let context: ActivityViewContext<WalkActivityAttributes>

    var body: some View {
        HStack(spacing: 8) {
            SlothFaceView().frame(width: 28, height: 28)
            VStack(alignment: .trailing, spacing: 0) {
                WalkTimer(state: context.state)
                    .font(.title2.weight(.bold).monospacedDigit())
                    .multilineTextAlignment(.trailing)
                    .lineLimit(1).minimumScaleFactor(0.6)
                if context.state.isPaused {
                    Text("paused").font(.caption2).foregroundStyle(.white.opacity(0.75))
                }
            }
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .padding(8)
        .foregroundStyle(.white)
    }
}

private struct LockScreenView: View {
    let context: ActivityViewContext<WalkActivityAttributes>

    var body: some View {
        VStack(spacing: 12) {
            // Centred rather than on the text baseline: the round pause button has no baseline to line up.
            HStack(alignment: .center, spacing: 12) {
                HStack(spacing: 8) {
                    SlothFaceView().frame(width: 32, height: 32)
                    Text("Amble").font(.headline)
                }
                Spacer()
                WalkTimer(state: context.state)
                    .font(.title3.weight(.semibold).monospacedDigit())
                    .multilineTextAlignment(.trailing)
                if context.state.canPause {
                    PauseButton(state: context.state, labelled: false)
                }
            }
            if !context.state.isManual {
                WalkMetrics(state: context.state, valueFont: .title3)
            }
        }
        .foregroundStyle(.white)
    }
}

/// Pauses or resumes the walk through the app, without opening it. Round with only the symbol on the lock
/// screen, a labelled capsule in the expanded Dynamic Island.
private struct PauseButton: View {
    let state: WalkActivityAttributes.ContentState
    let labelled: Bool

    var body: some View {
        Button(intent: ToggleWalkPauseIntent()) {
            let symbol = state.isPaused ? "play.fill" : "pause.fill"
            Group {
                if labelled {
                    Label { state.isPaused ? Text("Resume") : Text("Pause") } icon: { Image(systemName: symbol) }
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 16).padding(.vertical, 7)
                        .background(.white.opacity(0.18), in: Capsule())
                } else {
                    Image(systemName: symbol)
                        .font(.body.weight(.semibold))
                        .frame(width: 36, height: 36)
                        .background(.white.opacity(0.22), in: Circle())
                        .accessibilityLabel(state.isPaused ? Text("Resume") : Text("Pause"))
                }
            }
            .foregroundStyle(.white)
        }
        .buttonStyle(.plain)
    }
}

/// Speed, distance, steps and energy, each a number over a small caption. Shared by the lock screen card and
/// the expanded Dynamic Island so both look alike.
private struct WalkMetrics: View {
    let state: WalkActivityAttributes.ContentState
    let valueFont: Font

    var body: some View {
        HStack {
            metric(speedText(state.speedKmh), speedLabel(state))
            Spacer()
            metric(distanceText(state.distanceMeters), Text("distance"))
            Spacer()
            metric("~\(state.steps)", Text("steps"))
            Spacer()
            metric("\(state.energyKcal)", Text("kcal"))
        }
    }

    private func metric(_ value: String, _ title: Text) -> some View {
        VStack(spacing: 2) {
            Text(value).font(valueFont.weight(.semibold)).monospacedDigit()
            title.font(.caption).foregroundStyle(.white.opacity(0.75))
        }
    }
}
