import AuthenticationServices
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
        let callback = account.callbackURL
        do {
            guard let host = callback.host() else { return }
            let url = try await account.authorizationURL()
            let returned = try await webAuthentication.authenticate(using: url, callback: .https(host: host, path: OsmAccountService.callbackPath),
                                                                    preferredBrowserSession: .shared, additionalHeaderFields: [:])
            try await account.complete(callback: returned)
            BannerStore.shared.show(t("settings.integrations.osm.connected"))
        } catch ASWebAuthenticationSessionError.canceledLogin {
            return
        } catch OsmAccountService.Failure.server(let message) {
            BannerStore.shared.error(message ?? t("settings.integrations.osm.authError"))
        } catch {
            BannerStore.shared.error(t("settings.integrations.osm.authError"))
        }
    }
}
