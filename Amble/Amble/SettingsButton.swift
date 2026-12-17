import SwiftUI

/// The gear at the top left that every tab has.
private struct SettingsButton: ViewModifier {
    @State private var showSettings = false

    func body(content: Content) -> some View {
        content
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { showSettings = true } label: { Image(systemName: "gearshape") }
                        .accessibilityLabel("Settings")
                }
            }
            .sheet(isPresented: $showSettings) { SettingsView(stride: PadConnection.shared.stride) }
    }
}

extension View {
    func settingsButton() -> some View { modifier(SettingsButton()) }
}
