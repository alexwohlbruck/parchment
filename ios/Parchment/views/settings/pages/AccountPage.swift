import SwiftUI

struct AccountPage: View {
    var section: String?

    @State private var confirmingSignOut = false
    @State private var editingName = false

    private let auth = AuthStore.shared

    var body: some View {
        SettingsForm(section: section) {
            SettingsSection(id: "user") {
                ProfileHeader()
            }

            Section {
                NavigationLink(value: AppRoute.sessions) {
                    SettingsItem(title: "settings.account.sessions.title", systemImage: "laptopcomputer.and.iphone")
                }
                .id("sessions")
                NavigationLink(value: AppRoute.passkeys) {
                    SettingsItem(title: "settings.account.passkeys.title", systemImage: "person.badge.key")
                }
                .id("passkeys")
            }

            IdentitySettings()

            Section {
                Button("palette.commands.signOut.name", role: .destructive) {
                    confirmingSignOut = true
                }
            }
        }
        .navigationTitle("settings.account.title")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button("general.edit") { editingName = true }
                    .disabled(auth.me == nil)
            }
        }
        .sheet(isPresented: $editingName) {
            ProfileNameEditor()
        }
        .signOutConfirmation(isPresented: $confirmingSignOut)
    }
}
