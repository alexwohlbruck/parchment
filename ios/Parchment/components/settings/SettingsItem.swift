import SwiftUI

/// A settings row's label: a plain symbol in the text colour, the title, and an optional description, as the
/// web's `SettingsItem.vue`. Goes inside a `Toggle`, `Picker` or link, which supply the control.
struct SettingsItem: View {
    let title: LocalizedStringKey
    var description: LocalizedStringKey?
    let systemImage: String

    var body: some View {
        Label {
            Text(title)
            if let description {
                Text(description)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        } icon: {
            Image(systemName: systemImage)
                .foregroundStyle(.primary)
        }
    }
}

/// A root row naming a settings page: an `md` tile, the title, and the page's first sections.
struct SettingsPageRow: View {
    static let height: CGFloat = 60

    let title: LocalizedStringKey
    var subtitle: String?
    let systemImage: String
    let color: ThemeColor

    var body: some View {
        HStack(spacing: 12) {
            ItemIcon(systemImage: systemImage, color: color, size: .md)
            VStack(alignment: .leading, spacing: 1) {
                Text(title)
                    .font(.body.weight(.semibold))
                if let subtitle {
                    Text(verbatim: subtitle)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
        }
        .frame(minHeight: Self.height)
    }
}
