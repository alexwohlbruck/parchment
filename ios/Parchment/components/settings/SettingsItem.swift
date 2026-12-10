import SwiftUI

/// A settings row's label: the page's icon tile, the title, and an optional description, as the web's
/// `SettingsItem.vue`. Goes inside a `Toggle`, `Picker` or link, which supply the control.
struct SettingsItem: View {
    let title: Text
    var description: Text?
    let systemImage: String
    /// The preference path the row edits, when it can follow the account.
    var syncKey: String?

    init(title: Text, description: Text? = nil, systemImage: String, syncKey: String? = nil) {
        self.title = title
        self.description = description
        self.systemImage = systemImage
        self.syncKey = syncKey
    }

    init(title: LocalizedStringKey, description: LocalizedStringKey? = nil, systemImage: String, syncKey: String? = nil) {
        self.init(title: Text(title), description: description.map { Text($0) }, systemImage: systemImage, syncKey: syncKey)
    }

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    title
                    if let syncKey { SyncScopeToggle(syncKey: syncKey) }
                }
                if let description {
                    description
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
        } icon: {
            SettingsIcon(systemImage: systemImage)
        }
    }
}

/// A row naming a settings page or search result: its symbol, the title, and a secondary line.
struct SettingsPageRow: View {
    let title: Text
    var subtitle: String?
    let systemImage: String

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        Label {
            title
            if let subtitle {
                Text(verbatim: subtitle)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(dynamicTypeSize.isAccessibilitySize ? nil : 1)
            }
        } icon: {
            SettingsIcon(systemImage: systemImage)
        }
    }
}
