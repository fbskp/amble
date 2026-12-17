import SwiftUI
import AmbleCore

/// Settings > App icon: the standard icon, and one for every companion earned so far.
struct AppIconView: View {
    private let store = GoalsStore.shared
    /// Name of the alternate icon in use; nil is the standard one.
    @State private var selected = UIApplication.shared.alternateIconName

    static func assetName(_ companion: Companion) -> String { "AppIcon-" + companion.rawValue.capitalized }

    var body: some View {
        Form {
            Section {
                row(Text("Standard"), iconName: nil, earned: true) { Image("IconPreviewStandard").resizable() }
                ForEach(AnimalID.allCases, id: \.self) { animal in
                    let companion = animal.companion
                    let earned = store.unlockedAnimals.contains(animal)
                    row(Text(companion.name), iconName: Self.assetName(companion), earned: earned,
                        requirement: earned ? nil : Text(animal.detail)) {
                        AppIconArt(companion: companion)
                    }
                }
            } footer: {
                Text("Every companion you have earned comes with its own icon.")
            }
        }
        .navigationTitle("App icon")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func row(_ name: Text, iconName: String?, earned: Bool, requirement: Text? = nil,
                     @ViewBuilder icon: () -> some View) -> some View {
        let image = icon()
        return Button {
            guard selected != iconName else { return }
            UIApplication.shared.setAlternateIconName(iconName) { error in
                Task { @MainActor in
                    if error == nil { selected = iconName }
                }
            }
        } label: {
            HStack(spacing: 14) {
                image
                    .frame(width: 56, height: 56)
                    .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                    .grayscale(earned ? 0 : 1)
                    .opacity(earned ? 1 : 0.4)
                VStack(alignment: .leading, spacing: 2) {
                    name.foregroundStyle(earned ? .primary : .secondary)
                    if let requirement { requirement.font(.footnote).foregroundStyle(.secondary) }
                }
                Spacer()
                if selected == iconName { Image(systemName: "checkmark").foregroundStyle(Theme.accent) }
            }
        }
        .disabled(!earned)
        .accessibilityAddTraits(selected == iconName ? .isSelected : [])
    }
}
