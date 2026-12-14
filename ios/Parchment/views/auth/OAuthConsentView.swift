import ParchmentKit
import SwiftUI

/// `OAuthConsent.vue`: what a third-party app may do with the account, chosen scope by scope.
struct OAuthConsentView: View {
    @Environment(Router.self) private var router
    let query: [String: String]
    let route: AppRoute

    @Environment(\.openURL) private var openURL
    @State private var request: AuthorizationRequest?
    @State private var failed = false
    @State private var scopes: [String] = []
    @State private var approving = false
    @State private var approveFailed = false

    private let auth = AuthStore.shared
    private let service = OAuthService()

    var body: some View {
        NavigationStack {
            content
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    BarItem(placement: .cancellationAction) {
                        Button("oauthConsent.cancel", action: cancel).disabled(approving)
                    }
                }
        }
        .task(id: query) { await load() }
        .alert("oauthConsent.failed", isPresented: $approveFailed) {}
    }

    @ViewBuilder
    private var content: some View {
        if failed {
            ContentUnavailableView {
                Label("oauthConsent.invalidTitle", systemImage: "link.badge.plus")
            } description: {
                Text("oauthConsent.invalidDescription")
            }
        } else if let request {
            GroupedForm {
                Section {
                    header(request)
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets())
                }
                Section {
                    ForEach(request.scopes, id: \.self) { scope in
                        Toggle(isOn: binding(scope, requested: request.scopes)) {
                            Text(verbatim: t("settings.auth.scopes.\(scope).title"))
                            Text(verbatim: t("settings.auth.scopes.\(scope).description"))
                        }
                    }
                } header: {
                    Text("oauthConsent.canDo")
                } footer: {
                    Text(verbatim: t("oauthConsent.returnsTo", ["host": request.client.redirectHost]))
                }
            }
            .safeAreaInset(edge: .bottom) {
                PrimaryButton(title: "oauthConsent.allow", busy: approving, action: allow)
                    .disabled(scopes.isEmpty || approving)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                    .background(.bar)
            }
        } else {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func header(_ request: AuthorizationRequest) -> some View {
        VStack(spacing: 8) {
            ParchmentTile(size: 64).padding(.bottom, 8)
            Text(verbatim: t("oauthConsent.title", ["name": request.client.name]))
                .font(.title2.bold())
                .multilineTextAlignment(.center)
                .accessibilityAddTraits(.isHeader)
            if let host = request.client.verifiedHost {
                Label(t("oauthConsent.verifiedHost", ["host": host]), systemImage: "checkmark.seal.fill")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            if let email = auth.me?.email {
                Text(verbatim: t("oauthConsent.signedInAs", ["email": email]))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8)
    }

    private func binding(_ scope: String, requested: [String]) -> Binding<Bool> {
        Binding {
            scopes.contains(scope)
        } set: { on in
            scopes = OAuthService.toggle(scope, on: on, selected: scopes, requested: requested)
        }
    }

    private func load() async {
        do {
            let request = try await service.describe(query)
            self.request = request
            scopes = request.scopes
        } catch {
            failed = true
        }
    }

    private func allow() {
        approving = true
        Task {
            do {
                let url = try await service.approve(query, scopes: scopes)
                openURL(url)
                router.home()
            } catch {
                approving = false
                approveFailed = true
            }
        }
    }

    private func cancel() {
        if let deny = request.flatMap({ URL(string: $0.denyUrl) }) { openURL(deny) }
        router.home()
    }
}
