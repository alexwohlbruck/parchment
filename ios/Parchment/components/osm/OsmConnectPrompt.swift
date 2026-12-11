import ParchmentKit
import SwiftUI

/// `ConnectPrompt.vue`, connecting in place: OpenStreetMap's sign-in in the system's web authentication session, then
/// back to whatever asked, connected.
struct OsmConnectPrompt: View {
    private let account = OsmAccountService.shared

    var body: some View {
        ContentUnavailableView {
            Label("quickEdit.connectTitle", systemImage: "link")
        } description: {
            Text(account.isConnectOffered ? "quickEdit.connectHereDescription" : "quickEdit.connectDescription")
        } actions: {
            if account.isConnectOffered {
                OsmConnectButton().buttonStyle(.borderedProminent)
            }
        }
    }
}

/// The Connect account button and its browser round trip.
struct OsmConnectButton: View {
    @State private var connecting = false
    @Environment(\.webAuthenticationSession) private var webAuthentication

    private let account = OsmAccountService.shared

    var body: some View {
        Button { Task { await connect() } } label: {
            if connecting { ProgressView() } else { Text("quickEdit.connectAction") }
        }
        .disabled(connecting)
    }

    private func connect() async {
        connecting = true
        defer { connecting = false }
        switch await OsmConnectService().connect(server: ServerStore.shared.selected, session: webAuthentication) {
        case .connected:
            NotesStore.shared.clear()
            BannerStore.shared.show(t("settings.integrations.osm.connected"))
        case .cancelled:
            break
        case .failed(let message):
            BannerStore.shared.error(message ?? t("settings.integrations.osm.authError"))
        }
    }
}
