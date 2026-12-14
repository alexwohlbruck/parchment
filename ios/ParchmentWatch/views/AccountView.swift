import ParchmentKit
import SwiftUI

/// The account page (31a): who's signed in, *Guide on* (31k), Sign out, which ends only this watch's session, and
/// Delete account, which ends the account everywhere.
struct AccountView: View {
    @State private var session = WatchSessionStore.shared
    @State private var confirming = false
    @State private var confirmingDeletion = false
    @State private var deleting = false

    var body: some View {
        List {
            Text(t("watch.account.signedInAs", ["handle": session.handle ?? ""]))
            NavigationLink(value: WatchPage.guidanceSettings) {
                Label(t("watch.settings.guideOn.title"), systemImage: "location.north.line")
            }
            Button(t("settings.auth.sessions.signOutAction"), role: .destructive) { confirming = true }
            Button(t("settings.account.deleteAccount.title"), role: .destructive) { confirmingDeletion = true }
        }
        .confirmationDialog(t("settings.auth.sessions.signOutAction"), isPresented: $confirming) {
            Button(t("settings.auth.sessions.signOutAction"), role: .destructive) {
                Task { await session.signOut() }
            }
        }
        .confirmationDialog(t("settings.account.deleteAccount.confirmTitle"), isPresented: $confirmingDeletion,
                            titleVisibility: .visible) {
            Button(t("settings.account.deleteAccount.confirmAction"), role: .destructive) { deleting = true }
        } message: {
            Text(t("settings.account.deleteAccount.confirmDescription"))
        }
        .navigationDestination(isPresented: $deleting) { DeleteAccountView() }
    }
}
