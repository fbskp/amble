import SwiftUI
import AmbleCore

/// One journey so far: its profile, and a postcard from every station reached. Tap a card to read its back.
struct JourneyAlbumView: View {
    let journey: Journey
    private let store = GoalsStore.shared
    @Environment(\.units) private var units
    @State private var turned: Set<Journey.StationID> = []

    var body: some View {
        let progress = JourneyLog.shared.progress(journey)
        let reached = journey.stations.filter { progress.arrivals[$0.id] != nil }
        let ahead = journey.stations.filter { progress.arrivals[$0.id] == nil }
        ScrollView {
            VStack(spacing: 16) {
                heading("Route")
                VStack(spacing: 6) {
                    Text("\(units.trailDistance(min(progress.meters, journey.length))) of \(units.trailDistance(journey.length))")
                        .font(.headline)
                    profile(meters: progress.meters).frame(height: 90)
                }
                RouteMapView(journey: journey.id, fraction: progress.meters / journey.length)
                if !reached.isEmpty {
                    heading("Postcards")
                    ForEach(reached) { station in
                        card(station, arrival: progress.arrivals[station.id])
                    }
                }
                if !ahead.isEmpty {
                    heading("Ahead")
                    ForEach(ahead) { station in
                        card(station, arrival: nil)
                    }
                }
                Text("Walks count while this journey is on. Distances are approximate.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            .padding(.horizontal, .pageMargin).padding(.vertical)
        }
        .navigationTitle(Text(verbatim: journey.id.name))
        .navigationBarTitleDisplayMode(.inline)
        .task { await store.refresh() }
    }

    private func heading(_ title: LocalizedStringKey) -> some View {
        Text(title).font(.title3.weight(.bold))
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, 8)
            .accessibilityAddTraits(.isHeader)
    }

    /// Height over distance, filled as far as walked, with a dot for each station.
    private func profile(meters: Double) -> some View {
        Canvas { ctx, size in
            let stations = journey.stations
            let top = (stations.map(\.elevation).max() ?? 1) + 60
            func point(_ s: Journey.Station) -> CGPoint {
                CGPoint(x: 3.5 + s.meters / journey.length * (size.width - 7), y: size.height - 8 - (s.elevation - 100) / (top - 100) * (size.height - 16))
            }
            var area = Path()
            area.move(to: CGPoint(x: 3.5, y: size.height))
            stations.forEach { area.addLine(to: point($0)) }
            area.addLine(to: CGPoint(x: size.width - 3.5, y: size.height))
            area.closeSubpath()
            ctx.fill(area, with: .color(.gray.opacity(0.2)))
            var done = ctx
            done.clip(to: Path(CGRect(x: 0, y: 0, width: 3.5 + min(1, meters / journey.length) * (size.width - 7), height: size.height)))
            done.fill(area, with: .color(Theme.accent.opacity(0.6)))
            for s in stations {
                let p = point(s)
                ctx.fill(Path(ellipseIn: CGRect(x: p.x - 3.5, y: p.y - 3.5, width: 7, height: 7)), with: .color(s.meters <= meters ? Theme.accent : .gray))
            }
        }
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private func card(_ station: Journey.Station, arrival: Journey.Arrival?) -> some View {
        if let arrival {
            let isTurned = turned.contains(station.id)
            Button {
                withAnimation(.easeInOut(duration: 0.45)) {
                    if isTurned { turned.remove(station.id) } else { turned.insert(station.id) }
                }
            } label: {
                ZStack {
                    front(station, arrival: arrival).opacity(isTurned ? 0 : 1)
                    back(station, arrival: arrival)
                        .rotation3DEffect(.degrees(180), axis: (x: 0, y: 1, z: 0))
                        .opacity(isTurned ? 1 : 0)
                }
                .rotation3DEffect(.degrees(isTurned ? 180 : 0), axis: (x: 0, y: 1, z: 0))
            }
            .buttonStyle(.plain)
            .accessibilityHint("Turns the card over")
        } else {
            VStack(spacing: 4) {
                Image(systemName: "signpost.right").font(.title2)
                Text(verbatim: "\(station.id.name) · \(units.trailDistance(station.meters))").font(.subheadline.weight(.semibold))
                if station.meters == 0 { Text("Where it starts").font(.footnote) }
            }
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity, minHeight: 90)
            .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 16))
        }
    }

    private func front(_ station: Journey.Station, arrival: Journey.Arrival) -> some View {
        let month = Calendar.current.component(.month, from: arrival.date)
        let companion = store.companion
        return Canvas { ctx, size in
            let scene = JourneyScene(landmark: station.id.landmark, sign: station.id.name, signX: 250, nearness: 0.85,
                                     scroll: station.meters / 100, hour: 12, month: month, terrain: journey.id.terrain)
            var c = ctx
            scene.draw(&c, size: size)
            scene.drawCompanion(companion, ctx, size: size, pose: SlothPose(phase: 0.2, walk: 1, awake: 1, time: 1))
        }
        .aspectRatio(SlothArt.designSize.width / SlothArt.designSize.height, contentMode: .fit)
        .padding(6)
        .background(Color.white, in: RoundedRectangle(cornerRadius: 16))
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(Color(.separator)))
        .overlay(alignment: .topTrailing) {
            Postmark(place: station.id.name, date: arrival.date)
                .padding(14)
        }
        .overlay(alignment: .bottomTrailing) {
            Label("Turn over", systemImage: "arrow.trianglehead.2.clockwise.rotate.90")
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 10).padding(.vertical, 6)
                .background(.regularMaterial, in: Capsule())
                .padding(12)
                .accessibilityHidden(true)
        }
        .accessibilityElement()
        .accessibilityLabel(Text(verbatim: station.id.name))
    }

    private func back(_ station: Journey.Station, arrival: Journey.Arrival) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(verbatim: station.id.name).font(.headline)
            Text(station.id.fact).font(.subheadline).fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
            Group {
                if station.meters == 0 {
                    Text("The journey started on \(arrival.date.formatted(date: .abbreviated, time: .omitted)).")
                } else {
                    Text("Reached on \(arrival.date.formatted(date: .abbreviated, time: .omitted)). Walks on this stage: \(arrival.walks)")
                }
            }
            .font(.footnote).foregroundStyle(.secondary)
        }
        .padding(16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 16))
        .overlay(alignment: .topTrailing) {
            Image(systemName: "arrow.trianglehead.2.clockwise.rotate.90")
                .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                .padding(16)
                .accessibilityHidden(true)
        }
    }
}
