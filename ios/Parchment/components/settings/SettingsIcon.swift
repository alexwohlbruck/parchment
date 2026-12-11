import SwiftUI

/// The symbol beside a settings row, in the accent colour and in a fixed-width column so titles line up.
struct SettingsIcon: View {
    let systemImage: String

    @ScaledMetric(relativeTo: .body) private var column = 28

    var body: some View {
        Image(systemName: systemImage)
            .font(.body)
            .imageScale(.large)
            .foregroundStyle(Theme.primary)
            .frame(width: column)
            .accessibilityHidden(true)
    }
}
