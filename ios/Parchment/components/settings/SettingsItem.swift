import SwiftUI

/// A settings row's label: a plain symbol in the text colour, the title, and an optional description, as the
/// web's `SettingsItem.vue`. Goes inside a `Toggle`, `Picker` or link, which supply the control.
struct SettingsItem: View {
    let title: LocalizedStringKey
    var description: LocalizedStringKey?
    let systemImage: String
    /// The preference path the row edits, when it can follow the account.
    var syncKey: String?

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(title)
                    if let syncKey { SyncScopeToggle(syncKey: syncKey) }
                }
                if let description {
                    Text(description)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
        } icon: {
            Image(systemName: systemImage)
                .foregroundStyle(.primary)
        }
    }
}

/// A root row naming a settings page, as iOS Settings draws its own: a solid icon tile, the title, and the page's
/// first sections.
struct SettingsPageRow: View {
    let title: LocalizedStringKey
    var subtitle: String?
    let systemImage: String
    let color: ThemeColor

    var body: some View {
        Label {
            Text(title)
            if let subtitle {
                Text(verbatim: subtitle)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        } icon: {
            ItemIcon(systemImage: systemImage, color: color, size: .sm, variant: .solid)
        }
    }
}
