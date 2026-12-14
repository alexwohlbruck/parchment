import SwiftUI

struct AccountPage: View {
    var section: String?

    @State private var confirmingSignOut = false
    @State private var confirmingDeletion = false
    @State private var editingName = false
    @State private var subpage: Subpage?

    /// Account's own pages, opened by a link to their section (`#import`, `#export`).
    private enum Subpage: String, Identifiable {
        case `import`, export
        var id: String { rawValue }
    }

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
                NavigationLink { LibraryImportPage() } label: {
                    SettingsItem(title: "libraryImport.title", description: "libraryImport.description", systemImage: "square.and.arrow.down.on.square")
                }
                .id("import")
                NavigationLink { DataExportPage() } label: {
                    SettingsItem(title: "dataExport.title", description: "dataExport.description", systemImage: "square.and.arrow.up.on.square")
                }
                .id("export")
            }

            Section {
                NavigationLink { BlockedPage() } label: {
                    SettingsItem(title: "settings.account.blocked.title", systemImage: "hand.raised")
                }
                .id("blocked")
            }

            Section {
                Button("palette.commands.signOut.name", role: .destructive) {
                    confirmingSignOut = true
                }
                Button("settings.account.deleteAccount.title", role: .destructive) {
                    confirmingDeletion = true
                }
                .id("delete-account")
            }
        }
        .navigationTitle("settings.account.title")
        .toolbar {
            BarItem(placement: .topBarTrailing) {
                Button("general.edit", systemImage: "pencil") { editingName = true }
                    .disabled(auth.me == nil)
            }
        }
        .sheet(isPresented: $editingName) {
            ProfileNameEditor()
        }
        .signOutConfirmation(isPresented: $confirmingSignOut)
        .deleteAccountFlow(isPresented: $confirmingDeletion)
        .navigationDestination(item: $subpage) { page in
            switch page {
            case .import: LibraryImportPage()
            case .export: DataExportPage()
            }
        }
        .task(id: section) { subpage = section.flatMap(Subpage.init) }
    }
}
