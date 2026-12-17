import Foundation

/// A stretch of a walk during which the belt was paused.
public struct WalkPause: Sendable, Codable, Equatable {
    public var start: Date
    public var end: Date

    public init(start: Date, end: Date) {
        self.start = start
        self.end = end
    }
}

/// About one minute of a walk: what was walked between two marks. Pauses fall between segments, never inside one.
public struct WalkSegment: Sendable, Codable, Equatable {
    public var start: Date
    public var end: Date
    public var distanceMeters: Double
    public var energyKcal: Double
    /// Estimated, so fractional; `WalkSession.segmentStepCounts` turns them into whole steps.
    public var steps: Double

    public init(start: Date, end: Date, distanceMeters: Double, energyKcal: Double, steps: Double) {
        self.start = start
        self.end = end
        self.distanceMeters = distanceMeters
        self.energyKcal = energyKcal
        self.steps = steps
    }

    public var seconds: Double { end.timeIntervalSince(start) }
    public var speedKmh: Double { seconds > 0 ? distanceMeters / seconds * 3.6 : 0 }
}

/// One finished belt session, ready to be written to Apple Health.
public struct WalkSession: Sendable, Codable, Equatable {
    public var start: Date
    public var end: Date
    public var distanceMeters: Double
    public var energyKcal: Double
    public var steps: Int
    /// Optional so walks queued by older versions still decode.
    public var pauses: [WalkPause]?
    /// Failed save attempts while Health was readable. Optional so older queued walks still decode.
    public var saveAttempts: Int?
    /// The walk minute by minute; their sums match the totals above. Nil for walks recorded before segments existed.
    public var segments: [WalkSegment]?
    /// False when the user entered the steps themselves (manual walks). Nil means estimated, as for every pad walk.
    public var stepsEstimated: Bool?
    /// True for a walk timed by hand, whose numbers the user entered. Nil (as for older walks) means a pad walk.
    public var isManual: Bool?
    /// True for a walk outdoors that another app or the Watch saved to Health. Amble only reads it.
    public var isOutdoor: Bool?

    public init(start: Date, end: Date, distanceMeters: Double, energyKcal: Double, steps: Int,
                pauses: [WalkPause]? = nil, saveAttempts: Int? = nil, segments: [WalkSegment]? = nil,
                stepsEstimated: Bool? = nil, isManual: Bool? = nil, isOutdoor: Bool? = nil) {
        self.isOutdoor = isOutdoor
        self.stepsEstimated = stepsEstimated
        self.isManual = isManual
        self.start = start
        self.end = end
        self.distanceMeters = distanceMeters
        self.energyKcal = energyKcal
        self.steps = steps
        self.pauses = pauses
        self.saveAttempts = saveAttempts
        self.segments = segments
    }

    /// Time actually walked: the span minus paused time.
    public var activeSeconds: Double {
        let paused = (pauses ?? []).reduce(0) { $0 + $1.end.timeIntervalSince($1.start) }
        return max(0, end.timeIntervalSince(start) - paused)
    }

    /// The `others` that are not already among `walks` or each other: two walks are the same one when more than half
    /// of the shorter lies within the other, as when the Watch and a second app both save it. The longer one is kept.
    public static func distinct(_ others: [WalkSession], from walks: [WalkSession]) -> [WalkSession] {
        func same(_ a: WalkSession, _ b: WalkSession) -> Bool {
            let overlap = min(a.end, b.end).timeIntervalSince(max(a.start, b.start))
            return overlap > min(a.end.timeIntervalSince(a.start), b.end.timeIntervalSince(b.start)) / 2
        }
        var kept: [WalkSession] = []
        for walk in others.sorted(by: { $0.activeSeconds > $1.activeSeconds })
        where !walks.contains(where: { same($0, walk) }) && !kept.contains(where: { same($0, walk) }) {
            kept.append(walk)
        }
        return kept.sorted { $0.start > $1.start }
    }

    public var averageSpeedKmh: Double { activeSeconds > 0 ? distanceMeters / activeSeconds * 3.6 : 0 }

    /// The stretches walked between pauses, in order. Pauses are clipped to the walk; overlapping ones merge.
    public var activeStretches: [DateInterval] {
        guard end > start else { return [] }
        var stretches: [DateInterval] = []
        var cursor = start
        for pause in (pauses ?? []).sorted(by: { $0.start < $1.start }) {
            let pauseStart = min(max(pause.start, start), end)
            let pauseEnd = min(max(pause.end, start), end)
            if pauseStart > cursor { stretches.append(DateInterval(start: cursor, end: pauseStart)) }
            cursor = max(cursor, pauseEnd)
        }
        if end > cursor { stretches.append(DateInterval(start: cursor, end: end)) }
        return stretches
    }

    /// For walks without minutes (manual walks): one segment per stretch between pauses, sharing the totals
    /// by time. Health counts a sample only for the part outside the workout's pauses, so a single sample
    /// spanning a pause would lose part of the distance.
    public var stretchSegments: [WalkSegment] {
        let stretches = activeStretches
        let total = stretches.reduce(0) { $0 + $1.duration }
        guard total > 0 else { return [] }
        return stretches.map { stretch in
            let share = stretch.duration / total
            return WalkSegment(start: stretch.start, end: stretch.end, distanceMeters: distanceMeters * share,
                               energyKcal: energyKcal * share, steps: Double(steps) * share)
        }
    }

    /// Whole steps per segment that add up to `steps` exactly (rounded along the running total, not one by one).
    public var segmentStepCounts: [Int] {
        guard let segments, !segments.isEmpty else { return [] }
        let counted = segments.reduce(0) { $0 + $1.steps }
        let scale = counted > 0 ? Double(steps) / counted : 0
        var running = 0.0, previous = 0
        return segments.map { segment in
            running += segment.steps * scale
            let whole = Int(running.rounded())
            defer { previous = whole }
            return whole - previous
        }
    }
}
