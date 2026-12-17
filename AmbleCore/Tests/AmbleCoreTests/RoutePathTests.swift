import Testing
@testable import AmbleCore

@Suite struct RoutePathTests {
    private let line = [RoutePath.Point(latitude: 0, longitude: 0), .init(latitude: 1, longitude: 0), .init(latitude: 3, longitude: 0)]

    @Test func stopsPartWayAlongAStretch() {
        #expect(RoutePath.walked(line, fraction: 0.5) == [line[0], line[1], .init(latitude: 1.5, longitude: 0)])
    }

    @Test func endsAreClamped() {
        #expect(RoutePath.walked(line, fraction: -1).last == line[0])
        #expect(RoutePath.walked(line, fraction: 2).last == line[2])
        #expect(RoutePath.walked([], fraction: 0.5).isEmpty)
    }
}
