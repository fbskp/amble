#if DEBUG
import AmbleCore
import Foundation

/// Debug builds only: launched with `-AmbleSeedWalks`, Amble saves seven weeks of made-up walks to Apple Health once,
/// so a fresh simulator shows filled goals, history and awards for the App Store screenshots.
enum ScreenshotSeed {
    static var isRequested: Bool { ProcessInfo.processInfo.arguments.contains("-AmbleSeedWalks") }
    private static let doneKey = "debugScreenshotSeedDone"

    @MainActor
    static func runIfRequested() async {
        guard isRequested, !UserDefaults.standard.bool(forKey: doneKey) else { return }
        let health = HealthWriter()
        var saved = 0
        for walk in walks() where (try? await health.save(walk)) != nil { saved += 1 }
        // Only once a walk made it in, so a launch before Health access was granted tries again next time.
        if saved > 0 { UserDefaults.standard.set(true, forKey: doneKey) }
    }

    /// Three or four walks a week, half an hour or so at a calm pace, the last one yesterday.
    private static func walks() -> [WalkSession] {
        let calendar = Calendar.current
        let today = calendar.startOfDay(for: Date())
        // Days back, start hour, minutes, km/h.
        let plan: [(Int, Int, Int, Double)] = [
            (1, 12, 34, 3.2), (3, 8, 28, 3.0), (5, 17, 41, 3.4),
            (7, 12, 30, 3.1), (9, 9, 36, 3.3), (11, 18, 25, 2.9), (13, 12, 32, 3.2),
            (15, 8, 45, 3.5), (17, 13, 27, 3.0), (19, 17, 33, 3.2),
            (22, 12, 29, 3.1), (24, 9, 38, 3.3), (26, 18, 31, 3.0), (27, 12, 26, 2.8),
            (29, 8, 35, 3.2), (32, 12, 40, 3.4), (34, 17, 22, 2.9),
            (36, 12, 30, 3.0), (38, 9, 33, 3.1), (40, 18, 27, 2.8), (41, 12, 36, 3.2),
            (43, 8, 30, 3.0), (46, 12, 25, 2.7), (48, 17, 28, 2.9),
        ]
        return plan.compactMap { daysBack, hour, minutes, kmh in
            guard let day = calendar.date(byAdding: .day, value: -daysBack, to: today),
                  let start = calendar.date(bySettingHour: hour, minute: 7, second: 0, of: day) else { return nil }
            // One minute by minute, with the pace drifting a little, like a real walk.
            var segments: [WalkSegment] = []
            var t = start
            for i in 0..<minutes {
                let pace = kmh + 0.15 * sin(Double(i) / 4)
                let m = pace / 3.6 * 60
                segments.append(WalkSegment(start: t, end: t.addingTimeInterval(60), distanceMeters: m,
                                            energyKcal: m / 1000 * 52, steps: m / 0.62))
                t = t.addingTimeInterval(60)
            }
            let distance = segments.reduce(0) { $0 + $1.distanceMeters }
            return WalkSession(start: start, end: t, distanceMeters: distance,
                               energyKcal: segments.reduce(0) { $0 + $1.energyKcal },
                               steps: Int(segments.reduce(0) { $0 + $1.steps }),
                               segments: segments, stepsEstimated: true)
        }
    }
}
#endif
