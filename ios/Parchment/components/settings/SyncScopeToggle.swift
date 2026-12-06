import SwiftUI

/// Whether one setting follows the account or stays on this device, as the web's `SyncScopeToggle.vue`.
struct SyncScopeToggle: View {
    let syncKey: String

    @Bindable private var deviceOnly = DeviceOnlyStore.shared
    private let auth = AuthStore.shared

    var body: some View {
        if auth.me != nil {
            Menu {
                Text("settings.sync.title")
                Section {
                    Picker(selection: scope) {
                        choice("settings.sync.synced", systemImage: "icloud").tag(false)
                        choice("settings.sync.deviceOnly", systemImage: "iphone").tag(true)
                    } label: {
                        EmptyView()
                    }
                    .pickerStyle(.inline)
                }
            } label: {
                Image(systemName: scope.wrappedValue ? "iphone" : "icloud")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    // A 44-point target without growing the row.
                    .padding(14)
                    .contentShape(.rect)
                    .padding(-14)
            }
            .buttonStyle(.borderless)
            .accessibilityLabel(Text(scope.wrappedValue ? "settings.sync.deviceOnly" : "settings.sync.synced"))
            .help(Text(scope.wrappedValue ? "settings.sync.deviceOnly" : "settings.sync.synced"))
        }
    }

    /// Not a `Label`: inside a picker row's label, a `Label` comes out as two menu items.
    private func choice(_ title: LocalizedStringKey, systemImage: String) -> some View {
        Button {} label: {
            Text(title)
            Image(systemName: systemImage)
        }
    }

    private var scope: Binding<Bool> {
        Binding(get: { deviceOnly.isDeviceOnly(syncKey) }, set: { deviceOnly.setDeviceOnly(syncKey, $0) })
    }
}
