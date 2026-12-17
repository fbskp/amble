import SwiftUI
import AmbleCore

/// Takes the belt's place during a walk while a journey is on: the companion on the trail, moving at the pad's pace.
struct JourneyWalkView: View {
    let speedKmh: Double
    let isAwake: Bool
    let companion: Companion
    let journey: Journey
    /// Distance along the trail, including the open walk.
    let meters: Double

    @State private var keeper = JourneyKeeper()
    @State private var arrived: Journey.StationID?
    @State private var showAlbum = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.units) private var units

    private var reached: Journey.StationID? { journey.stations.last { $0.meters <= meters }?.id }

    var body: some View {
        VStack(spacing: 6) {
            TimelineView(.animation(paused: reduceMotion)) { timeline in
                Canvas { ctx, size in
                    let pose = reduceMotion ? SlothPose(phase: 0, walk: 0, awake: isAwake ? 1 : 0, time: 0)
                        : keeper.advance(to: timeline.date, speed: speedKmh, awake: isAwake, meters: meters, companion: companion)
                    let scene = keeper.scene(at: timeline.date, journey: journey, meters: reduceMotion ? meters : keeper.shownMeters, time: pose.time)
                    var c = ctx
                    scene.draw(&c, size: size)
                    scene.drawCompanion(companion, ctx, size: size, pose: pose)
                }
            }
            // Always as wide as the page; where height is short, more of the countryside shows at the sides.
            .frame(maxWidth: .infinity, minHeight: 90, maxHeight: 250)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            // The speed buttons centre on the picture, not on picture and caption together.
            .alignmentGuide(.pictureCenter) { $0[VerticalAlignment.center] }
            .accessibilityElement()
            .accessibilityLabel(Text(isAwake ? companion.walkingLabel : companion.sleepingLabel))
            caption
        }
        .task(id: arrived) {
            guard arrived != nil else { return }
            try? await Task.sleep(for: .seconds(8))
            if !Task.isCancelled { arrived = nil }
        }
        .onChange(of: reached) { old, new in
            // Only forwards: the distance can dip for a moment while a finished walk is being saved.
            if let a = journey.stations.firstIndex(where: { $0.id == old }),
               let b = journey.stations.firstIndex(where: { $0.id == new }), b > a {
                withAnimation { arrived = new }
            }
        }
        .task { if !GoalsStore.shared.hasLoaded { await GoalsStore.shared.refresh() } }
        .sheet(isPresented: $showAlbum) {
            NavigationStack {
                JourneyAlbumView(journey: journey)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { showAlbum = false } } }
            }
        }
    }

    /// What lies ahead, or the news of having arrived. Opens the postcards.
    private var caption: some View {
        Button { showAlbum = true } label: {
            HStack(spacing: 5) {
                if let arrived {
                    Label("Arrived in \(arrived.name)", systemImage: "envelope.fill").foregroundStyle(Theme.accent)
                } else if let next = journey.next(after: meters) {
                    Text("Still \(units.trailDistance(next.meters - meters)) to \(next.id.name)")
                } else {
                    Text("Trail complete")
                }
                Image(systemName: "chevron.right").font(.caption2.weight(.semibold)).foregroundStyle(.secondary)
            }
            .font(.footnote.weight(.semibold))
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .padding(.vertical, 3)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

extension VerticalAlignment {
    private enum PictureCenter: AlignmentID {
        static func defaultValue(in context: ViewDimensions) -> CGFloat { context[VerticalAlignment.center] }
    }

    /// The middle of the walk screen's picture.
    static let pictureCenter = VerticalAlignment(PictureCenter.self)
}

/// Holds the animation state between frames; not observable, so drawing never triggers view updates.
final class JourneyKeeper {
    private let animal = SlothKeeper()
    private var last: Date?
    private var scroll = 0.0
    private var pixelsPerMeter = 90.0
    /// The pad reports whole metres a couple of times a second; this moves smoothly in between.
    private(set) var shownMeters = -1.0

    func advance(to date: Date, speed: Double, awake: Bool, meters: Double, companion: Companion) -> SlothPose {
        let dt = last.map { min(0.1, max(0, date.timeIntervalSince($0))) } ?? 0
        last = date
        let pose = animal.advance(to: date, speed: speed, awake: awake)
        if shownMeters < 0 || abs(meters - shownMeters) > 500 { shownMeters = meters }
        if speed > 0.2 {
            // The ground keeps pace with the feet, so the animal does not slide.
            let pixels = (0.25 + 0.28 * speed) * companion.pixelsPerCycle * 0.68
            scroll += pixels * dt
            pixelsPerMeter = pixels / (speed / 3.6)
            shownMeters += speed / 3.6 * dt
        }
        shownMeters = min(max(shownMeters, meters - 2), meters + 3)
        return pose
    }

    func scene(at date: Date, journey: Journey, meters: Double, time: Double) -> JourneyScene {
        // The station just passed stays for a few metres, so its signpost goes by.
        let station = journey.stations.first { $0.meters > meters - 6 && $0.meters > 0 }
        let parts = Calendar.current.dateComponents([.hour, .month], from: date)
        let remaining = (station?.meters ?? 0) - meters
        return JourneyScene(
            landmark: station?.id.landmark ?? .bridge,
            sign: station?.id.name,
            signX: JourneyScene.companionX + remaining * pixelsPerMeter,
            nearness: station == nil ? 1 : min(1, max(0, 1 - remaining / 1500)),
            scroll: scroll, time: time, hour: parts.hour ?? 12, month: parts.month ?? 6, terrain: journey.id.terrain)
    }
}
