import SwiftUI
import AmbleCore

/// The Journeys tab: one large card per trail. A journey begins only when it is started here.
struct JourneysView: View {
    private let store = GoalsStore.shared
    private let log = JourneyLog.shared
    @Environment(\.units) private var units
    @State private var toSwitchTo: Journey.ID?

    /// A walk in progress would be half in one journey and half in another, so switching waits for its end.
    private var isWalking: Bool {
        ManualWalk.shared.isRunning || ManualWalk.shared.isAwaitingDetails || PadConnection.shared.hasOpenWalk
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                if isWalking {
                    Text("Finish your walk to start or pause a journey.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
                ForEach(Journey.offered) { card($0) }
                Label("More journeys coming soon", systemImage: "map")
                    .font(.subheadline.weight(.semibold)).foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity).padding(.vertical, 24)
                    .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            }
            .padding(.horizontal, .pageMargin).padding(.vertical)
        }
        .navigationTitle("Journeys")
        .settingsButton()
        .task { await store.refresh() }
        .alert("Switch journeys?", isPresented: Binding(get: { toSwitchTo != nil }, set: { if !$0 { toSwitchTo = nil } }), presenting: toSwitchTo) { id in
            Button("Switch") { log.start(Journey.with(id)) }
            Button("Cancel", role: .cancel) {}
        } message: { _ in
            Text("Your current journey is paused. You can continue it later from where you are.")
        }
    }

    private func card(_ journey: Journey) -> some View {
        let progress = log.progress(journey)
        let started = log.isStarted(journey)
        let done = started && progress.meters >= journey.length
        let isOn = log.active?.id == journey.id && !done
        return VStack(alignment: .leading, spacing: 0) {
            NavigationLink { JourneyAlbumView(journey: journey) } label: {
                VStack(alignment: .leading, spacing: 0) {
                    picture(journey, meters: progress.meters, started: started)
                    VStack(alignment: .leading, spacing: 6) {
                        HStack(alignment: .firstTextBaseline) {
                            Text(verbatim: journey.id.name).font(.title2.weight(.bold))
                            Spacer()
                            if done { badge("Completed") } else if isOn { badge("Under way") } else if started { badge("Paused") }
                        }
                        Label {
                            Text(verbatim: "\(journey.stations.first!.id.name) → \(journey.stations.last!.id.name)")
                        } icon: {
                            Image(systemName: "mappin.and.ellipse")
                        }
                        .font(.subheadline.weight(.semibold))
                        Text(journey.id.summary).font(.subheadline).foregroundStyle(.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                        if started {
                            ProgressView(value: min(progress.meters, journey.length), total: journey.length).tint(Theme.accent)
                            Text("\(units.trailDistance(min(progress.meters, journey.length))) of \(units.trailDistance(journey.length))")
                        } else {
                            Text("\(units.trailDistance(journey.length)), \(journey.stations.count) stations")
                        }
                    }
                    .font(.footnote)
                    .padding([.horizontal, .top], 16)
                }
                .multilineTextAlignment(.leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if !done {
                button(journey, isOn: isOn, started: started)
                    .padding(16)
            } else {
                Color.clear.frame(height: 16)
            }
        }
        .background(Color(.secondarySystemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    }

    /// The companion where it stands on the trail: at the next station ahead, or at the trail's best-known place.
    private func picture(_ journey: Journey, meters: Double, started: Bool) -> some View {
        let station = started ? journey.next(after: meters)?.id ?? journey.stations.last!.id : journey.id.cover
        let month = Calendar.current.component(.month, from: Date())
        let companion = store.companion
        return Canvas { ctx, size in
            let scene = JourneyScene(landmark: station.landmark, sign: station.name, signX: 250, nearness: 0.85,
                                     scroll: meters / 100, hour: 12, month: month, terrain: journey.id.terrain)
            var c = ctx
            scene.draw(&c, size: size)
            scene.drawCompanion(companion, ctx, size: size, pose: SlothPose(phase: 0.2, walk: 1, awake: 1, time: 1))
        }
        .aspectRatio(SlothArt.designSize.width / SlothArt.designSize.height, contentMode: .fit)
        .accessibilityHidden(true)
    }

    private func badge(_ title: LocalizedStringKey) -> some View {
        Text(title).font(.caption.weight(.semibold))
            .padding(.horizontal, 10).padding(.vertical, 4)
            .background(Theme.accent.opacity(0.15), in: Capsule())
            .foregroundStyle(Theme.accent)
    }

    private func button(_ journey: Journey, isOn: Bool, started: Bool) -> some View {
        Button {
            if isOn { log.pause() } else if log.underway != nil { toSwitchTo = journey.id } else { log.start(journey) }
        } label: {
            Text(isOn ? "Pause journey" : started ? "Continue journey" : "Start journey")
                .font(.headline)
                .foregroundStyle(isOn ? AnyShapeStyle(Theme.accent) : AnyShapeStyle(.white))
                .frame(maxWidth: .infinity, minHeight: 50)
                .background(isOn ? AnyShapeStyle(Theme.accent.opacity(0.12)) : AnyShapeStyle(Theme.gradient), in: RoundedRectangle(cornerRadius: 14))
                .opacity(isWalking ? 0.4 : 1)
        }
        .buttonStyle(.plain)
        .disabled(isWalking)
    }
}
