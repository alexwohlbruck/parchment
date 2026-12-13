import AuthenticationServices
import SwiftUI

/// `ConnectOpenRouter.vue`: OpenRouter's sign-in in the system's web authentication session, which hands the
/// callback straight back, then the key saved and back to the question. Cancelling returns as it was.
struct ConnectOpenRouterView: View {
    @Environment(Router.self) private var router
    let route: AppRoute

    @State private var failed = false
    @Environment(\.webAuthenticationSession) private var webAuthentication

    var body: some View {
        Group {
            if failed {
                ContentUnavailableView {
                    Label("ask.connect.failed", systemImage: "exclamationmark.triangle")
                } actions: {
                    Button("ask.locked.addKey") { router.replace(with: .integrations(focus: "openrouter")) }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                }
            } else {
                ProgressView { Text("ask.connect.connecting") }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .pageBar(title: Text("ask.connect.action"))
        .navigationBarTitleDisplayMode(.inline)
        .task { await connect() }
    }

    private func connect() async {
        let server = ServerStore.shared.selected
        let callback = OpenRouterConnectService.callbackURL(server: server)
        guard OpenRouterConnectService.isOffered(server: server), let host = callback.host() else { return failed = true }
        let verifier = OpenRouterPkce.randomToken(), state = OpenRouterPkce.randomToken(byteCount: 16)
        let url = OpenRouterPkce.authorizeURL(callback: callback, challenge: OpenRouterPkce.codeChallenge(verifier), state: state)
        do {
            let returned = try await webAuthentication.authenticate(using: url, callback: .https(host: host, path: OpenRouterPkce.callbackPath),
                                                                    preferredBrowserSession: .shared, additionalHeaderFields: [:])
            try await OpenRouterConnectService.shared.complete(callback: returned, state: state, verifier: verifier)
            router.back()
        } catch ASWebAuthenticationSessionError.canceledLogin {
            router.back()
        } catch {
            failed = true
        }
    }
}
