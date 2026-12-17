import MapKit
import SwiftUI
import AmbleCore

/// The trail on a small map: the whole way, the part walked, and where one stands.
/// The lines come from OpenStreetMap (ODbL), simplified, in Routes.json.
struct RouteMapView: View {
    let journey: Journey.ID
    /// How far along the trail, 0...1.
    let fraction: Double

    private static let lines: [String: [[Double]]] = Bundle.main.url(forResource: "Routes", withExtension: "json")
        .flatMap { try? Data(contentsOf: $0) }
        .flatMap { try? JSONDecoder().decode([String: [[Double]]].self, from: $0) } ?? [:]

    private var line: [RoutePath.Point] {
        (Self.lines[journey.rawValue] ?? []).map { RoutePath.Point(latitude: $0[0], longitude: $0[1]) }
    }

    private func coordinate(_ p: RoutePath.Point) -> CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: p.latitude, longitude: p.longitude)
    }

    var body: some View {
        let line = line
        let walked = RoutePath.walked(line, fraction: fraction)
        VStack(alignment: .trailing, spacing: 4) {
            // A picture, not a map to move around in, so the page scrolls over it.
            Map(interactionModes: []) {
                MapPolyline(coordinates: line.map(coordinate))
                    .stroke(.gray, style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
                MapPolyline(coordinates: walked.map(coordinate))
                    .stroke(Theme.accent, style: StrokeStyle(lineWidth: 5, lineCap: .round, lineJoin: .round))
                if let end = line.last { dot(coordinate(end), color: .gray, size: 10) }
                if let here = walked.last { dot(coordinate(here), color: Theme.accent, size: 16) }
            }
            .mapStyle(.standard(elevation: .flat, pointsOfInterest: .excludingAll))
            .frame(height: 240)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .accessibilityLabel("Map of the route")
            Link("Route: © OpenStreetMap contributors", destination: URL(string: "https://www.openstreetmap.org/copyright")!)
                .font(.caption2).foregroundStyle(.secondary)
        }
    }

    private func dot(_ at: CLLocationCoordinate2D, color: Color, size: Double) -> some MapContent {
        Annotation("", coordinate: at, anchor: .center) {
            Circle().fill(color).stroke(.white, lineWidth: 2.5).frame(width: size, height: size)
        }
    }
}
