import SwiftUI

/// A settings row's label: the page's icon tile, the title, and an optional description, as the web's
/// `SettingsItem.vue`. Goes inside a `Toggle`, `Picker` or link, which supply the control.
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
            SettingsIcon(systemImage: systemImage)
        }
    }
}

/// A row naming a settings page or search result, as iOS Settings draws its own: an icon tile, the title, and a
/// secondary line.
struct SettingsPageRow: View {
    let title: Text
    var subtitle: String?
    let systemImage: String
    let color: Color

    var body: some View {
        Label {
            title
            if let subtitle {
                Text(verbatim: subtitle)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        } icon: {
            SettingsIcon(systemImage: systemImage, color: color)
        }
    }
}
