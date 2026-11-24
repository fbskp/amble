import SwiftUI
import AmbleCore

extension Companion {
    /// For the share text; the capybara has no emoji of its own.
    var emoji: String {
        switch self {
        case .sloth: "🦥"
        case .snail: "🐌"
        case .tortoise: "🐢"
        case .koala: "🐨"
        case .capybara: "🐾"
        case .penguin: "🐧"
        }
    }
}

/// What a finished walk looks like when it is shared: a picture with the numbers, and a plain text for apps that only take text.
enum WalkShare {
    static func text(for walk: WalkSession, units: Units, companion: Companion) -> String {
        String(localized: "Walked \(units.distance(walk.distanceMeters)) in \(WalkFormat.duration(walk.activeSeconds)) with Amble \(companion.emoji)")
    }

    static func title(for walk: WalkSession, units: Units) -> String {
        String(localized: "Walk of \(units.distance(walk.distanceMeters))")
    }

    /// Renders the card at 1080 x 1350 pixels, a size social apps show without cropping. Call on the main actor.
    @MainActor
    static func image(for walk: WalkSession, units: Units, companion: Companion) -> UIImage? {
        let renderer = ImageRenderer(content: WalkShareCard(walk: walk, units: units, companion: companion))
        renderer.scale = 3
        return renderer.uiImage
    }
}

/// A fixed-size card, drawn the same in light and dark mode so the picture does not depend on the sharer's settings.
struct WalkShareCard: View {
    let walk: WalkSession
    let units: Units
    let companion: Companion

    static let size = CGSize(width: 360, height: 450)

    var body: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 0)
            SlothFaceView(companion: companion)
                .frame(width: 96, height: 96)
                .background(Circle().fill(.white.opacity(0.92)))
                .shadow(color: .black.opacity(0.2), radius: 10, y: 5)
            Text(walk.start, format: .dateTime.weekday(.wide).day().month(.wide))
                .font(.system(size: 16, weight: .medium, design: .rounded))
                .foregroundStyle(.white.opacity(0.85))
                .padding(.top, 22)
            Text(units.distance(walk.distanceMeters))
                .font(.system(size: 68, weight: .bold, design: .rounded))
                .monospacedDigit()
                .lineLimit(1).minimumScaleFactor(0.6)
                .foregroundStyle(.white)
                .padding(.horizontal, 24)
            HStack(spacing: 10) {
                tile("Time", WalkFormat.durationMinutes(walk.activeSeconds))
                tile("Average speed", units.speedText(walk.averageSpeedKmh))
                tile("Energy", "\(Int(walk.energyKcal.rounded())) kcal")
            }
            .padding(.horizontal, 20).padding(.top, 22)
            Spacer(minLength: 0)
            HStack(spacing: 6) {
                Text(verbatim: "Amble").font(.system(size: 20, weight: .bold, design: .rounded))
                Text("Slow and steady.").font(.system(size: 15, weight: .medium, design: .rounded)).opacity(0.8)
            }
            .foregroundStyle(.white)
            .padding(.bottom, 24)
        }
        .frame(width: Self.size.width, height: Self.size.height)
        .background(Theme.gradient)
        .environment(\.colorScheme, .light)
    }

    private func tile(_ title: LocalizedStringKey, _ value: String) -> some View {
        VStack(spacing: 3) {
            Text(value).font(.system(size: 17, weight: .semibold, design: .rounded)).monospacedDigit()
                .lineLimit(1).minimumScaleFactor(0.7)
            Text(title).font(.system(size: 12, weight: .medium)).opacity(0.8)
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .background(.white.opacity(0.16), in: RoundedRectangle(cornerRadius: 14))
    }
}
