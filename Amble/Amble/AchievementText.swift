import Foundation
import AmbleCore

/// The achievements' names and descriptions, as translatable text.
extension AchievementID {
    var title: LocalizedStringResource {
        switch self {
        case .firstSteps: "First Steps"
        case .slowAndSteady: "Slow and Steady"
        case .branchToBranch: "Branch to Branch"
        case .threeToed: "Three-Toed"
        case .leafEater: "Leaf Eater"
        case .hangingOn: "Hanging On"
        case .treetopHabit: "Treetop Habit"
        case .aroundTheTree: "Around the Tree"
        case .slothMarathon: "Sloth Marathon"
        case .canopyCrossing: "Canopy Crossing"
        case .unhurried: "Unhurried"
        case .nightShift: "Night Shift"
        case .earlySloth: "Early Sloth"
        case .farFromTrunk: "Far From the Trunk"
        case .endlessBranch: "Endless Branch"
        case .regularVisitor: "Regular Visitor"
        case .treeDweller: "Tree Dweller"
        case .oldGrowth: "Old Growth"
        case .lazySunday: "Lazy Sunday"
        case .evergreen: "Evergreen"
        case .deepRoots: "Deep Roots"
        case .longSiesta: "Long Siesta"
        case .riverCrossing: "River Crossing"
        case .jungleTrek: "Jungle Trek"
        case .grandTour: "Grand Tour"
        }
    }

    var detail: LocalizedStringResource {
        switch self {
        case .firstSteps: "Finish your first walk."
        case .slowAndSteady: "Walk 30 minutes in one go."
        case .branchToBranch: "Walk 60 minutes in one go."
        case .threeToed: "Walk on 3 days in one week."
        case .leafEater: "Reach your weekly goals."
        case .hangingOn: "Walk in 4 weeks in a row."
        case .treetopHabit: "Reach your weekly goals 3 weeks in a row."
        case .aroundTheTree: "Walk 10 km in total."
        case .slothMarathon: "Walk 42.2 km in total."
        case .canopyCrossing: "Walk 100 km in total."
        case .unhurried: "Spend 10 hours walking in total."
        case .nightShift: "Start a walk after 9 pm."
        case .earlySloth: "Start a walk before 9 am."
        case .farFromTrunk: "Walk 5 km in one go."
        case .endlessBranch: "Walk 2 hours in one go."
        case .regularVisitor: "Walk on 10 days."
        case .treeDweller: "Walk on 50 days."
        case .oldGrowth: "Walk on 100 days."
        case .lazySunday: "Take a walk on a Sunday."
        case .evergreen: "Walk in 12 weeks in a row."
        case .deepRoots: "Reach your weekly goals 8 weeks in a row."
        case .longSiesta: "Spend 50 hours walking in total."
        case .riverCrossing: "Walk 250 km in total."
        case .jungleTrek: "Walk 500 km in total."
        case .grandTour: "Walk 1,000 km in total."
        }
    }
}

extension Companion {
    var animal: AnimalID { AnimalID(rawValue: rawValue) ?? .sloth }

    var name: LocalizedStringResource {
        switch self {
        case .sloth: "Sloth"
        case .snail: "Snail"
        case .tortoise: "Tortoise"
        case .koala: "Koala"
        case .capybara: "Capybara"
        case .penguin: "Penguin"
        }
    }

    var walkingLabel: LocalizedStringResource {
        switch self {
        case .sloth: "A sloth walking"
        case .snail: "A snail walking"
        case .tortoise: "A tortoise walking"
        case .koala: "A koala walking"
        case .capybara: "A capybara walking"
        case .penguin: "A penguin walking"
        }
    }

    var sleepingLabel: LocalizedStringResource {
        switch self {
        case .sloth: "A sloth sleeping"
        case .snail: "A snail sleeping"
        case .tortoise: "A tortoise sleeping"
        case .koala: "A koala sleeping"
        case .capybara: "A capybara sleeping"
        case .penguin: "A penguin sleeping"
        }
    }
}

extension AnimalID {
    var companion: Companion { Companion(rawValue: rawValue) ?? .sloth }

    /// The unlock requirement, e.g. "Walk 10 km in total."
    var detail: LocalizedStringResource {
        switch self {
        case .sloth: "Your first companion."
        case .snail: "Walk 10 km in total."
        case .tortoise: "Walk 25 km in total."
        case .koala: "Walk 50 km in total."
        case .capybara: "Walk 75 km in total."
        case .penguin: "Walk 100 km in total."
        }
    }
}
