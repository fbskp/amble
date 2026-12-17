import Foundation

/// A trail as a line on the map.
public enum RoutePath {
    public struct Point: Equatable, Sendable {
        public var latitude: Double
        public var longitude: Double
        public init(latitude: Double, longitude: Double) {
            self.latitude = latitude
            self.longitude = longitude
        }
    }

    /// The part of the line up to `fraction` (0...1) of its length; its last point is where the walker stands.
    public static func walked(_ line: [Point], fraction: Double) -> [Point] {
        guard let first = line.first else { return [] }
        // Degrees of longitude shrink towards the poles; over one trail the factor hardly changes.
        let shrink = cos(first.latitude * .pi / 180)
        let steps = zip(line, line.dropFirst()).map { a, b in
            hypot(b.latitude - a.latitude, (b.longitude - a.longitude) * shrink)
        }
        var left = steps.reduce(0, +) * min(1, max(0, fraction))
        var result = [first]
        for (i, step) in steps.enumerated() {
            let a = line[i], b = line[i + 1]
            if step >= left {
                let t = step > 0 ? left / step : 0
                result.append(Point(latitude: a.latitude + (b.latitude - a.latitude) * t,
                                    longitude: a.longitude + (b.longitude - a.longitude) * t))
                return result
            }
            left -= step
            result.append(b)
        }
        return result
    }
}
