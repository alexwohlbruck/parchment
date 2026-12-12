import ParchmentKit
import SwiftUI

/// The account page (31a): who's signed in, *Guide on* (31k), and Sign out, which ends only this watch's session.
struct AccountView: View {
    @State private var session = WatchSessionStore.shared
    @State private var confirming = false

    var body: some View {
        List {
            Text(t("watch.account.signedInAs", ["handle": session.handle ?? ""]))
            NavigationLink(value: WatchPage.guidanceSettings) {
                Label(t("watch.settings.guideOn.title"), systemImage: "location.north.line")
            }
            Button(t("settings.auth.sessions.signOutAction"), role: .destructive) { confirming = true }
        }
        .confirmationDialog(t("settings.auth.sessions.signOutAction"), isPresented: $confirming) {
            Button(t("settings.auth.sessions.signOutAction"), role: .destructive) {
                Task { await session.signOut() }
            }
        }
    }
}
