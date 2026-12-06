import SwiftUI

/// The icon tile iOS Settings draws beside its rows: a white symbol on a solid system colour.
struct SettingsIcon: View {
    let systemImage: String
    var color: Color?

    @Environment(\.settingsIconColor) private var pageColor
    @ScaledMetric(relativeTo: .body) private var side = 29
    @ScaledMetric(relativeTo: .body) private var glyph = 17

    var body: some View {
        RoundedRectangle(cornerRadius: side * 7 / 29, style: .continuous)
            .fill((color ?? pageColor).gradient)
            .frame(width: side, height: side)
            .overlay {
                Image(systemName: systemImage)
                    .font(.system(size: glyph, weight: .medium))
                    .symbolVariant(.fill)
                    .foregroundStyle(.white)
            }
            .accessibilityHidden(true)
    }
}

extension EnvironmentValues {
    /// The tile colour of the settings page being shown, for its rows' icons.
    @Entry var settingsIconColor: Color = .gray
}
