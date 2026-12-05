import SwiftUI

struct SettingsView: View {
    @Bindable private var router = Router.shared
    @Environment(\.dismiss) private var dismiss
    @State private var confirmingSignOut = false

    private let theme = ThemeStore.shared
    private let auth = AuthStore.shared

    var body: some View {
        NavigationStack(path: $router.settingsPath) {
            Form {
                Section("settings.account.title") {
                    profile

                    NavigationLink(value: AppRoute.passkeys) {
                        SettingsItem(title: "settings.account.passkeys.title", systemImage: "person.badge.key", color: .cobalt) {
                            EmptyView()
                        }
                    }

                    Button("palette.commands.signOut.name", role: .destructive) {
                        confirmingSignOut = true
                    }
                }

                Section {
                    NavigationLink(value: AppRoute.appearance) {
                        SettingsItem(title: "settings.appearance.title", systemImage: "paintbrush", color: .magenta) {
                            Text(theme.colorScheme.label)
                        }
                    }
                } footer: {
                    Text(verbatim: "\(AppInfo.name) \(AppInfo.version)")
                }
            }
            .navigationTitle("settings.title")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(role: .close) { dismiss() }
                }
            }
            .navigationDestination(for: AppRoute.self) { route in
                switch route {
                case .appearance: AppearancePage()
                case .passkeys: PasskeysPage()
                default: EmptyView()
                }
            }
        }
        .signOutConfirmation(isPresented: $confirmingSignOut)
    }

    /// Read-only for now. Shows a placeholder until the profile loads.
    private var profile: some View {
        let me = auth.me
        return HStack(spacing: 14) {
            Avatar(image: auth.picture, initials: me?.initials ?? "", size: 48)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: me?.name ?? "Ferdinand Magellan")
                    .font(.headline)
                Text(verbatim: me?.email ?? "magellan@parchment.app")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .redacted(reason: me == nil ? .placeholder : [])
        }
        .padding(.vertical, 4)
    }
}
