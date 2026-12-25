import SwiftUI

/// A settings row's label, as the web's `SettingsItem.vue`: the shared row label, with the sync scope beside the title
/// when the preference can follow the account. Goes inside a `Toggle`, `Picker` or link, which supply the control.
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
        if AppPlatform.isMac {
            // System Settings' rows: the title alone beside its control, the explanation on hover.
            titleRow.help(description ?? Text(verbatim: ""))
        } else {
            RowLabel(icon: RowIcon(systemImage: systemImage), subtitle: description) { titleRow }
        }
    }

    private var titleRow: some View {
        HStack(spacing: 6) {
            title
            if let syncKey { SyncScopeToggle(syncKey: syncKey) }
        }
    }
}

/// A row naming a settings page or search result: its symbol, the title, and a secondary line.
struct SettingsPageRow: View {
    let title: Text
    var subtitle: String?
    let systemImage: String

    var body: some View {
        RowLabel(title, subtitle: subtitle.map { Text(verbatim: $0) }, icon: RowIcon(systemImage: systemImage))
    }
}
