import SwiftUI

struct SettingsView: View {
    @Bindable private var router = Router.shared
    @Environment(\.dismiss) private var dismiss

    private let theme = ThemeStore.shared
    private let server = ServerStore.shared

    var body: some View {
        NavigationStack(path: $router.settingsPath) {
            Form {
                Section {
                    NavigationLink(value: AppRoute.appearance) {
                        SettingsItem(title: "Appearance", systemImage: "paintbrush", color: .magenta) {
                            Text(theme.colorScheme.label)
                        }
                    }
                }

                Section {
                    NavigationLink(value: AppRoute.server) {
                        SettingsItem(title: "Server", systemImage: "server.rack", color: .amber) {
                            ServerStatusLabel(status: server.status)
                        }
                    }
                } footer: {
                    Text("\(AppInfo.name) \(AppInfo.version)")
                }
            }
            .navigationTitle("Settings")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(role: .close) { dismiss() }
                }
            }
            .navigationDestination(for: AppRoute.self) { route in
                switch route {
                case .appearance: AppearancePage()
                case .server: ServerPage()
                default: EmptyView()
                }
            }
        }
        .task { server.checkStatus() }
    }
}
