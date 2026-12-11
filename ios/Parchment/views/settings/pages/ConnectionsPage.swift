import ParchmentKit
import SwiftUI

/// Settings → Connections, as `ConnectionsPage.vue`: AI assistants, connected apps, API keys and the developer links.
struct ConnectionsPage: View {
    @Environment(Router.self) private var router
    var section: String?

    @State private var tokens: [AccessTokenSummary] = []
    @State private var loadState = LoadState.loading
    @State private var creating = false
    @State private var revoking: AccessTokenSummary?
    @State private var browser: BrowserPage?

    private let auth = AuthStore.shared
    private let service = SettingsBackends.tokens
    private var server: URL { ServerStore.shared.selected }
    private var connectorURL: URL { server.appending(path: "mcp") }
    private var apps: [AccessTokenSummary] { tokens.filter { $0.kind == .oauth } }
    private var personal: [AccessTokenSummary] { tokens.filter { $0.kind == .personal } }

    var body: some View {
        SettingsForm(section: section) {
            SettingsSection("settings.connections.assistants.title", id: "assistants") {
                assistants
            } footer: {
                Text("settings.connections.assistants.description")
            }

            if !apps.isEmpty {
                SettingsSection("settings.auth.apps.title", id: "connected-apps") {
                    ForEach(apps) { row(for: $0, systemImage: "powerplug") }
                }
            }

            SettingsSection("settings.auth.tokens.title", id: "access-tokens") {
                if personal.isEmpty {
                    if loadState == .loaded {
                        Text("settings.auth.tokens.empty").foregroundStyle(.secondary)
                    } else {
                        LoadStateRow(state: loadState, retry: load)
                    }
                }
                ForEach(personal) { row(for: $0, systemImage: "key") }
                Button { creating = true } label: {
                    Label("settings.auth.tokens.create", systemImage: "plus")
                }
            } footer: {
                Text("settings.auth.tokens.description")
            }

            SettingsSection("settings.connections.developers.title", id: "developers") {
                Button { browser = BrowserPage(url: server.appending(path: "docs")) } label: {
                    SettingsItem(title: "settings.connections.developers.docs.title",
                                 description: "settings.connections.developers.docs.description", systemImage: "book")
                }
                .tint(.primary)
                SettingsItem(title: Text("settings.connections.developers.limits.title"),
                             description: Text(verbatim: t("settings.connections.developers.limits.description", ["count": 600])),
                             systemImage: "gauge.with.dots.needle.67percent")
            }
        }
        .navigationTitle("settings.connections.title")
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $creating) {
            AccessTokenCreator(canMakeUnlimited: auth.hasPermission(.only(.accessTokensUnlimited))) { await load() }
        }
        .confirmationDialog(revokeTitle, isPresented: isRevoking, titleVisibility: .visible, presenting: revoking) { token in
            Button(token.kind == .oauth ? "settings.auth.apps.disconnect" : "settings.auth.tokens.revoke", role: .destructive) {
                Task { await revoke(token) }
            }
        } message: { token in
            Text(token.kind == .oauth ? "settings.auth.apps.disconnectDescription" : "settings.auth.tokens.revokeDescription")
        }
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
    }

    @ViewBuilder
    private var assistants: some View {
        LabeledContent {
            Button("settings.auth.tokens.dialog.copy") {
                UIPasteboard.general.url = connectorURL
                BannerStore.shared.show(String(localized: "settings.connections.assistants.url.copied"), systemImage: "doc.on.doc.fill")
            }
            .buttonStyle(.bordered)
        } label: {
            SettingsItem(title: Text("settings.connections.assistants.url.title"),
                         description: Text(verbatim: connectorURL.absoluteString), systemImage: "link")
        }
        if !auth.hasPermission(.only(.premiumAsk)) {
            SettingsItem(title: "settings.connections.assistants.needsPremium.title",
                         description: "settings.connections.assistants.needsPremium.description", systemImage: "questionmark.bubble")
        } else if !AskPreferencesStore.shared.preferences.enabled {
            LabeledContent {
                Button("settings.connections.assistants.askOff.action") { router.push(.askSettings()) }
                    .buttonStyle(.bordered)
            } label: {
                SettingsItem(title: "settings.connections.assistants.askOff.title",
                             description: "settings.connections.assistants.askOff.description", systemImage: "questionmark.bubble")
            }
        }
    }

    private func row(for token: AccessTokenSummary, systemImage: String) -> some View {
        SettingsItem(title: Text(verbatim: token.name), description: Text(verbatim: AccessTokenFormat.usage(token)), systemImage: systemImage)
            .swipeActions {
                Button(role: .destructive) { revoking = token } label: {
                    Label(token.kind == .oauth ? "settings.auth.apps.disconnect" : "settings.auth.tokens.revoke", systemImage: "trash")
                }
            }
            .contextMenu {
                Button(token.kind == .oauth ? "settings.auth.apps.disconnect" : "settings.auth.tokens.revoke", systemImage: "trash",
                       role: .destructive) { revoking = token }
            }
    }

    private var isRevoking: Binding<Bool> {
        Binding(get: { revoking != nil }, set: { if !$0 { revoking = nil } })
    }

    private var revokeTitle: Text {
        guard let revoking else { return Text(verbatim: "") }
        let key = revoking.kind == .oauth ? "settings.auth.apps.disconnectTitle" : "settings.auth.tokens.revokeTitle"
        return Text(verbatim: t(key, ["name": revoking.name]))
    }

    private func load() async {
        if tokens.isEmpty { loadState = .loading }
        do {
            tokens = try await service.list()
            loadState = .loaded
            #if DEBUG
            if LaunchOptions.settingsSheet == "new-key" { await LaunchOptions.settle(); creating = true }
            #endif
        } catch {
            loadState = .failed
        }
    }

    private func revoke(_ token: AccessTokenSummary) async {
        do {
            try await service.revoke(token.id)
            tokens.removeAll { $0.id == token.id }
        } catch {
            BannerStore.shared.error(String(localized: "settings.auth.tokens.revokeFailed"))
        }
    }
}
