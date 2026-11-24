import Testing
@testable import AmbleCore

@Suite struct AnimalTests {
    @Test func slothIsAlwaysThere() {
        #expect(AnimalID.unlocked(distanceMeters: 0) == [.sloth])
    }

    @Test func animalsUnlockAtTheirDistance() {
        #expect(AnimalID.unlocked(distanceMeters: 9_999) == [.sloth])
        #expect(AnimalID.unlocked(distanceMeters: 10_000) == [.sloth, .snail])
        #expect(AnimalID.unlocked(distanceMeters: 25_000) == [.sloth, .snail, .tortoise])
        #expect(AnimalID.unlocked(distanceMeters: 50_000) == [.sloth, .snail, .tortoise, .koala])
        #expect(AnimalID.unlocked(distanceMeters: 75_000) == [.sloth, .snail, .tortoise, .koala, .capybara])
        #expect(AnimalID.unlocked(distanceMeters: 100_000) == AnimalID.allCases)
    }

    @Test func progressIsClamped() {
        #expect(AnimalID.sloth.progress(distanceMeters: 0) == 1)
        #expect(AnimalID.snail.progress(distanceMeters: 5_000) == 0.5)
        #expect(AnimalID.tortoise.progress(distanceMeters: 99_000) == 1)
        #expect(AnimalID.koala.progress(distanceMeters: 25_000) == 0.5)
        #expect(AnimalID.tortoise.progress(distanceMeters: -5) == 0)
    }

    @Test func unlockOrderMatchesDistanceOrder() {
        let distances = AnimalID.allCases.map(\.unlockDistanceMeters)
        #expect(distances == distances.sorted())
    }
}
