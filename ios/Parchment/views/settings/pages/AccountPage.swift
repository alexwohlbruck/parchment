import SwiftUI

struct AccountPage: View {
    @State private var confirmingSignOut = false

    var body: some View {
        Form {
            Section {
                NavigationLink(value: AppRoute.passkeys) {
                    SettingsItem(title: "settings.account.passkeys.title", systemImage: "person.badge.key", color: .cobalt) {
                        EmptyView()
                    }
                }
            }

            IdentitySettings()

            Section {
                Button("palette.commands.signOut.name", role: .destructive) {
                    confirmingSignOut = true
                }
            }
        }
        .navigationTitle("settings.account.title")
        .signOutConfirmation(isPresented: $confirmingSignOut)
    }
}
