import Foundation
import HealthKit
import AmbleCore

enum HealthError: LocalizedError {
    case unavailable, notAuthorized
    var errorDescription: String? {
        switch self {
        case .unavailable: String(localized: "Health data is not available on this device.")
        case .notAuthorized: String(localized: "Amble is not allowed to write workouts. Enable it in Settings > Health > Data Access.")
        }
    }
}

/// Writes an indoor walking workout with distance, active energy and (optionally) estimated steps.
@MainActor
final class HealthWriter {
    private let store = HKHealthStore()
    /// Amble's own workout metadata: whether the steps are an estimate, and whether the walk was timed by hand.
    private static let stepsEstimatedKey = "AmbleStepsEstimated"
    private static let manualKey = "AmbleManual"
    /// Steps of outdoor walks already counted, by workout.
    private var outdoorSteps: [UUID: Int] = [:]
    /// Estimated steps are written by default; Health decides which source wins when the Watch also counts.
    var writeSteps = true

    private var shareTypes: Set<HKSampleType> {
        [HKObjectType.workoutType(),
         HKQuantityType(.stepCount),
         HKQuantityType(.distanceWalkingRunning),
         HKQuantityType(.activeEnergyBurned)]
    }

    /// Read access: the user's step length and height (for the step estimate), and walks with their distance,
    /// energy and steps (for the history). Queries for those are limited to Amble's own data, unless the user
    /// lets outdoor walks count.
    private var readTypes: Set<HKObjectType> {
        [HKQuantityType(.walkingStepLength), HKQuantityType(.height), HKObjectType.workoutType(),
         HKQuantityType(.distanceWalkingRunning), HKQuantityType(.activeEnergyBurned), HKQuantityType(.stepCount)]
    }

    func requestAuthorization() async throws {
        guard HKHealthStore.isHealthDataAvailable() else { throw HealthError.unavailable }
        try await store.requestAuthorization(toShare: shareTypes, read: readTypes)
    }

    /// Walks that Amble itself saved to Health (workouts whose source is this app), newest first.
    /// Returns nil when Health is unavailable. Without read access Health returns an empty list, not an error.
    func readWalks(since: Date) async -> [WalkSession]? {
        guard HKHealthStore.isHealthDataAvailable() else { return nil }
        let predicate = NSCompoundPredicate(andPredicateWithSubpredicates: [
            HKQuery.predicateForObjects(from: HKSource.default()),
            HKQuery.predicateForSamples(withStart: since, end: nil),
        ])
        let query = HKSampleQueryDescriptor(
            predicates: [.workout(predicate)],
            sortDescriptors: [SortDescriptor(\.startDate, order: .reverse)],
            limit: HKObjectQueryNoLimit)
        guard let workouts = try? await query.result(for: store) else { return nil }
        let totals = await sampleTotals(for: workouts, since: since)
        return workouts.map { w in
            // Amble's own samples inside the workout, added up. The workout's statistics leave out the part of a
            // sample that falls in a pause, which shrank manual walks saved as one sample across their pauses.
            let own = totals[w.uuid]
            func sum(_ id: HKQuantityTypeIdentifier, _ unit: HKUnit) -> Double {
                if let own { return own[HKQuantityType(id)] ?? 0 }
                return w.statistics(for: HKQuantityType(id))?.sumQuantity()?.doubleValue(for: unit) ?? 0
            }
            return Self.session(w, WalkSession(
                start: w.startDate, end: w.endDate,
                distanceMeters: sum(.distanceWalkingRunning, .meter()),
                energyKcal: sum(.activeEnergyBurned, .kilocalorie()),
                steps: Int(sum(.stepCount, .count())),
                stepsEstimated: (w.metadata?[Self.stepsEstimatedKey] as? NSNumber)?.boolValue,
                isManual: (w.metadata?[Self.manualKey] as? NSNumber)?.boolValue))
        }
    }

    /// Walking and hiking workouts that others (the Watch, other apps) saved, without those marked as indoors.
    /// Nil when Health cannot be read.
    func readOutdoorWalks(since: Date) async -> [WalkSession]? {
        guard HKHealthStore.isHealthDataAvailable() else { return nil }
        let predicate = NSCompoundPredicate(andPredicateWithSubpredicates: [
            NSCompoundPredicate(notPredicateWithSubpredicate: HKQuery.predicateForObjects(from: HKSource.default())),
            NSCompoundPredicate(orPredicateWithSubpredicates: [HKQuery.predicateForWorkouts(with: .walking),
                                                               HKQuery.predicateForWorkouts(with: .hiking)]),
            HKQuery.predicateForSamples(withStart: since, end: nil, options: [.strictStartDate]),
        ])
        let query = HKSampleQueryDescriptor(
            predicates: [.workout(predicate)],
            sortDescriptors: [SortDescriptor(\.startDate, order: .reverse)],
            limit: HKObjectQueryNoLimit)
        guard let workouts = try? await query.result(for: store) else { return nil }
        var walks: [WalkSession] = []
        for w in workouts where (w.metadata?[HKMetadataKeyIndoorWorkout] as? NSNumber)?.boolValue != true {
            func sum(_ id: HKQuantityTypeIdentifier, _ unit: HKUnit) -> Double {
                w.statistics(for: HKQuantityType(id))?.sumQuantity()?.doubleValue(for: unit) ?? 0
            }
            var steps = Int(sum(.stepCount, .count()))
            if steps == 0 { steps = await stepCount(during: w) }
            walks.append(Self.session(w, WalkSession(
                start: w.startDate, end: w.endDate,
                distanceMeters: sum(.distanceWalkingRunning, .meter()),
                energyKcal: sum(.activeEnergyBurned, .kilocalorie()),
                steps: steps, stepsEstimated: false, isOutdoor: true)))
        }
        return walks
    }

    /// Workouts from the Watch usually carry no steps, so they are taken from what Health counted meanwhile
    /// (a statistics query counts iPhone and Watch only once).
    private func stepCount(during workout: HKWorkout) async -> Int {
        if let known = outdoorSteps[workout.uuid] { return known }
        let query = HKStatisticsQueryDescriptor(
            predicate: .quantitySample(type: HKQuantityType(.stepCount),
                                       predicate: HKQuery.predicateForSamples(withStart: workout.startDate, end: workout.endDate)),
            options: .cumulativeSum)
        let steps = Int((try? await query.result(for: store))?.sumQuantity()?.doubleValue(for: .count()) ?? 0)
        if steps > 0 { outdoorSteps[workout.uuid] = steps }   // none yet may only mean not synced yet
        return steps
    }

    /// Adds the workout's pauses to a walk made from it.
    private static func session(_ w: HKWorkout, _ walk: WalkSession) -> WalkSession {
        // Pauses come back from the workout's pause and resume events.
        var pauses: [WalkPause] = []
        var pausedAt: Date?
        for event in w.workoutEvents ?? [] {
            switch event.type {
            case .pause: pausedAt = event.dateInterval.start
            case .resume:
                if let start = pausedAt { pauses.append(WalkPause(start: start, end: event.dateInterval.start)) }
                pausedAt = nil
            default: break
            }
        }
        var walk = walk
        walk.pauses = pauses.isEmpty ? nil : pauses
        // `duration` excludes paused time. If the events do not explain the difference, shorten `end`
        // instead, so `activeSeconds` stays right for goals.
        if abs(walk.activeSeconds - w.duration) > 1 {
            walk.end = w.startDate.addingTimeInterval(w.duration)
            walk.pauses = nil
        }
        return walk
    }

    /// Distance (m), energy (kcal) and steps of Amble's own samples that start inside each workout, by workout.
    /// A workout without any is missing, so the caller can fall back to the workout's statistics.
    private func sampleTotals(for workouts: [HKWorkout], since: Date) async -> [UUID: [HKQuantityType: Double]] {
        let types: [(HKQuantityType, HKUnit)] = [(HKQuantityType(.distanceWalkingRunning), .meter()),
                                                 (HKQuantityType(.activeEnergyBurned), .kilocalorie()),
                                                 (HKQuantityType(.stepCount), .count())]
        let mine = NSCompoundPredicate(andPredicateWithSubpredicates: [
            HKQuery.predicateForObjects(from: HKSource.default()),
            HKQuery.predicateForSamples(withStart: since, end: nil),
        ])
        let query = HKSampleQueryDescriptor(
            predicates: types.map { HKSamplePredicate.quantitySample(type: $0.0, predicate: mine) },
            sortDescriptors: [SortDescriptor(\.startDate)])
        guard let samples = try? await query.result(for: store), !samples.isEmpty else { return [:] }
        let units = Dictionary(uniqueKeysWithValues: types)

        var totals: [UUID: [HKQuantityType: Double]] = [:]
        for w in workouts {
            // First sample starting at or after the workout's start (samples are sorted by start).
            var low = 0, high = samples.count
            while low < high {
                let mid = (low + high) / 2
                if samples[mid].startDate < w.startDate { low = mid + 1 } else { high = mid }
            }
            var i = low
            while i < samples.count, samples[i].startDate < w.endDate {
                let sample = samples[i]
                if sample.endDate <= w.endDate, let unit = units[sample.quantityType] {
                    totals[w.uuid, default: [:]][sample.quantityType, default: 0] += sample.quantity.doubleValue(for: unit)
                }
                i += 1
            }
        }
        return totals
    }

    /// The walk minute by minute, from the samples Amble saved with it. Walks saved before Amble wrote
    /// minutes come back as one segment. Empty when Health is unavailable or not readable.
    func readSegments(for walk: WalkSession) async -> [WalkSegment] {
        guard HKHealthStore.isHealthDataAvailable() else { return [] }
        let mine = NSCompoundPredicate(andPredicateWithSubpredicates: [
            HKQuery.predicateForObjects(from: HKSource.default()),
            // Only the start must lie inside: `readWalks` may have moved `end` before the last sample's end.
            HKQuery.predicateForSamples(withStart: walk.start, end: walk.end, options: [.strictStartDate]),
        ])
        let distance = HKQuantityType(.distanceWalkingRunning)
        let energy = HKQuantityType(.activeEnergyBurned)
        let steps = HKQuantityType(.stepCount)
        let query = HKSampleQueryDescriptor(
            predicates: [distance, energy, steps].map { HKSamplePredicate.quantitySample(type: $0, predicate: mine) },
            sortDescriptors: [SortDescriptor(\.startDate)])
        guard let samples = try? await query.result(for: store) else { return [] }
        // The three kinds of sample of one minute share its start and end.
        var byStart: [Date: WalkSegment] = [:]
        for sample in samples {
            var segment = byStart[sample.startDate]
                ?? WalkSegment(start: sample.startDate, end: sample.endDate, distanceMeters: 0, energyKcal: 0, steps: 0)
            switch sample.quantityType {
            case distance: segment.distanceMeters += sample.quantity.doubleValue(for: .meter())
            case energy: segment.energyKcal += sample.quantity.doubleValue(for: .kilocalorie())
            case steps: segment.steps += sample.quantity.doubleValue(for: .count())
            default: break
            }
            byStart[sample.startDate] = segment
        }
        return byStart.values.sorted { $0.start < $1.start }
    }

    /// Average walking step length (last 90 days) and the latest height. Nil when Health has no data or access is denied.
    func readBodyData() async -> (stepLengthMeters: Double?, heightCm: Double?) {
        guard HKHealthStore.isHealthDataAvailable() else { return (nil, nil) }

        var stride: Double?
        let since = Calendar.current.date(byAdding: .day, value: -90, to: Date())
        let predicate = HKQuery.predicateForSamples(withStart: since, end: nil)
        let strideQuery = HKStatisticsQueryDescriptor(
            predicate: .quantitySample(type: HKQuantityType(.walkingStepLength), predicate: predicate),
            options: .discreteAverage)
        if let value = try? await strideQuery.result(for: store)?.averageQuantity()?.doubleValue(for: .meter()),
           (0.3...1.2).contains(value) {
            stride = (value * 1000).rounded() / 1000
        }

        var height: Double?
        let heightQuery = HKSampleQueryDescriptor(
            predicates: [.quantitySample(type: HKQuantityType(.height))],
            sortDescriptors: [SortDescriptor(\.endDate, order: .reverse)], limit: 1)
        if let sample = try? await heightQuery.result(for: store).first {
            let cm = sample.quantity.doubleValue(for: .meterUnit(with: .centi))
            if (120...230).contains(cm) { height = cm }
        }
        return (stride, height)
    }

    func save(_ walk: WalkSession) async throws {
        // A walk without minutes (a manual walk) is written per stretch between pauses: Health leaves the paused
        // part of a sample out of the workout's totals, so one sample across a pause would shrink the distance.
        var walk = walk
        if walk.segments?.isEmpty ?? true {
            let stretches = walk.stretchSegments
            walk.segments = stretches.isEmpty ? nil : stretches
        }
        guard HKHealthStore.isHealthDataAvailable() else { throw HealthError.unavailable }
        guard store.authorizationStatus(for: HKObjectType.workoutType()) == .sharingAuthorized else {
            throw HealthError.notAuthorized
        }

        let config = HKWorkoutConfiguration()
        config.activityType = .walking
        config.locationType = .indoor
        let builder = HKWorkoutBuilder(healthStore: store, configuration: config, device: .local())

        // Samples are written as they are added. If a later step fails, remove them again:
        // the walk stays queued and is retried, which would otherwise count them twice.
        do {
            try await builder.beginCollection(at: walk.start)

            var samples: [HKSample] = []
            func add(_ type: HKQuantityType, _ unit: HKUnit, _ value: Double, from start: Date, to end: Date) {
                guard value > 0 else { return }
                samples.append(HKQuantitySample(type: type, quantity: HKQuantity(unit: unit, doubleValue: value),
                                                start: start, end: end))
            }
            if let segments = walk.segments, !segments.isEmpty {
                // Minute by minute (or per stretch for manual walks), so Health and Amble's history can show
                // how the pace changed, and no sample spans a pause.
                for (segment, steps) in zip(segments, walk.segmentStepCounts) {
                    add(HKQuantityType(.distanceWalkingRunning), .meter(), segment.distanceMeters, from: segment.start, to: segment.end)
                    add(HKQuantityType(.activeEnergyBurned), .kilocalorie(), segment.energyKcal, from: segment.start, to: segment.end)
                    if writeSteps { add(HKQuantityType(.stepCount), .count(), Double(steps), from: segment.start, to: segment.end) }
                }
            } else {
                add(HKQuantityType(.distanceWalkingRunning), .meter(), walk.distanceMeters, from: walk.start, to: walk.end)
                add(HKQuantityType(.activeEnergyBurned), .kilocalorie(), walk.energyKcal, from: walk.start, to: walk.end)
                if writeSteps { add(HKQuantityType(.stepCount), .count(), Double(walk.steps), from: walk.start, to: walk.end) }
            }

            if !samples.isEmpty { try await builder.addSamples(samples) }
            // Paused stretches are recorded as events, so Health excludes them from the workout's duration.
            var events: [HKWorkoutEvent] = []
            for pause in walk.pauses ?? [] {
                events.append(HKWorkoutEvent(type: .pause, dateInterval: DateInterval(start: pause.start, duration: 0), metadata: nil))
                events.append(HKWorkoutEvent(type: .resume, dateInterval: DateInterval(start: pause.end, duration: 0), metadata: nil))
            }
            if !events.isEmpty { try await builder.addWorkoutEvents(events) }
            try await builder.addMetadata([HKMetadataKeyIndoorWorkout: true,
                                           Self.stepsEstimatedKey: walk.stepsEstimated ?? true,
                                           Self.manualKey: walk.isManual ?? false])
            try await builder.endCollection(at: walk.end)
            _ = try await builder.finishWorkout()
        } catch {
            builder.discardWorkout()
            throw error
        }
    }
}
