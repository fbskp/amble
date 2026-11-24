import SwiftUI

/// What the companion is up to, which decides what it may say.
enum NudgeContext: Equatable {
    enum Pace { case slow, medium, fast }
    case idle(goalsMet: Bool)
    case walking(Pace)
    case paused

    init(speedKmh: Double) {
        self = .walking(speedKmh < 2 ? .slow : speedKmh < 4 ? .medium : .fast)
    }
}

/// Short, gentle one-liners from the companion. They never talk about health or push: this is a calm app.
enum Nudges {
    static let enabledKey = "showNudgeBubbles"

    static func line(for context: NudgeContext, companion: Companion, avoiding last: String?) -> LocalizedStringResource {
        var pool = lines(for: context)
        if case .idle(goalsMet: false) = context { pool += companion.idleQuips }
        let fresh = pool.filter { $0.key != last }
        return (fresh.isEmpty ? pool : fresh).randomElement() ?? "Zzz..."
    }

    private static func lines(for context: NudgeContext) -> [LocalizedStringResource] {
        switch context {
        case .idle(goalsMet: false): [
            "Zzz... oh, hi! Shall we go for a stroll?",
            "I could go for a walk. Or a nap. The belt does look inviting, though.",
            "No pressure. Well, maybe a little. The gentle kind.",
            "Every great journey begins with one very slow step.",
            "I'm not lazy. I'm energy-efficient.",
            "Even five minutes would make me so proud.",
        ]
        case .idle(goalsMet: true): [
            "Weekly goals done! I'm so proud I need a nap.",
            "Goals reached. Everything from here on is a bonus.",
            "You did it! Time for a celebratory snooze.",
            "Look at you, overachieving at a leisurely pace.",
        ]
        case .walking(.slow): [
            "Ah, the perfect speed. Fast enough to count, slow enough to enjoy.",
            "Slow and steady wins... something. I forget what.",
            "Look at us go! Mostly forwards.",
            "No rush. We'll get there when we get there.",
        ]
        case .walking(.medium): [
            "Nice rhythm! I'm getting a little excited. Don't tell anyone.",
            "Left, right, left... wait, where was I? Left?",
            "Feel that breeze? That's us!",
            "Look at those steps. Very professional.",
        ]
        case .walking(.fast): [
            "Whoa, speedy! Are we being chased?",
            "This is the fastest I've moved all year.",
            "I didn't know I could go this fast. It's a bit scary.",
            "Careful, at this speed I might actually break a sweat.",
        ]
        case .paused: [
            "Quick break? I'm all for it.",
            "Paused. My favourite button.",
            "Take your time. I always do.",
            "Breathe. Sip some water. Admire the belt.",
        ]
        }
    }
}

extension Companion {
    /// One line each that only this animal would say, added to the idle pool.
    fileprivate var idleQuips: [LocalizedStringResource] {
        switch self {
        case .sloth: ["Fun fact: I only climb down from my tree once a week."]
        case .snail: ["I carry my whole house around. You only need a water bottle."]
        case .tortoise: ["I've seen a lot of years go by. Trust me, there's no hurry."]
        case .koala: ["I sleep twenty hours a day, so a walk is a big deal for me."]
        case .capybara: ["Everyone is welcome on this belt. Even oranges."]
        case .penguin: ["I can't fly, but I can walk for miles. Waddling counts."]
        }
    }
}

/// A speech bubble whose tail points down and to the right, towards the animal's head.
struct SpeechBubble: View {
    let text: LocalizedStringResource

    var body: some View {
        Text(text)
            .font(.footnote.weight(.medium))
            .foregroundStyle(.primary)
            .multilineTextAlignment(.leading)
            .padding(.horizontal, 12).padding(.vertical, 8)
            .background {
                RoundedRectangle(cornerRadius: 14)
                    .fill(Color(.secondarySystemBackground))
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(Theme.accent.opacity(0.35), lineWidth: 1))
            }
            .overlay(alignment: .bottomTrailing) {
                Image(systemName: "arrowtriangle.down.fill")
                    .font(.system(size: 12))
                    .foregroundStyle(Color(.secondarySystemBackground))
                    .offset(x: -18, y: 9)
            }
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityHidden(true)   // decorative and short-lived: not read aloud
    }
}
