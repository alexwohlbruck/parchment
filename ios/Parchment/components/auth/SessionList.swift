import ParchmentKit
import SwiftUI

/// Where the account is signed in, each session removable, as the web's `SessionList.vue`.
struct SessionList: View {
    private enum LoadState { case loading, loaded, failed }

    @State private var sessions: [SessionSummary] = []
    @State private var loadState = LoadState.loading
    @State private var pendingSignOut: SessionSummary?
    @State private var confirmingOthers = false
    @State private var othersFailed = false

    private let service = AuthService()

    var body: some View {
        List {
            Section {
                if sessions.isEmpty {
                    placeholder
                } else {
                    ForEach(sessions) { session in
                        row(for: session)
                    }
                }
            }

            if sessions.contains(where: { !$0.current }) {
                Section {
                    Button("settings.auth.sessions.signOutOtherDevices", role: .destructive) {
                        confirmingOthers = true
                    }
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .confirmationDialog(
            signOutTitle, isPresented: isConfirmingOne, titleVisibility: .visible, presenting: pendingSignOut
        ) { session in
            Button("settings.auth.sessions.signOutAction", role: .destructive) { Task { await signOut(session) } }
        } message: { _ in
            signOutMessage
        }
        .confirmationDialog(
            "settings.auth.sessions.signOutOthersTitle", isPresented: $confirmingOthers, titleVisibility: .visible
        ) {
            Button("settings.auth.sessions.signOutAction", role: .destructive) { Task { await signOutOthers() } }
        } message: {
            Text("settings.auth.sessions.signOutOthersDescription")
        }
        .alert("settings.auth.sessions.signOutOthersFailed", isPresented: $othersFailed) {}
    }

    @ViewBuilder
    private var placeholder: some View {
        switch loadState {
        case .loading:
            ProgressView().frame(maxWidth: .infinity)
        case .failed:
            HStack {
                Label("auth.server.status.unreachable", systemImage: "wifi.exclamationmark")
                    .foregroundStyle(.secondary)
                Spacer()
                Button("offline.sync.retryAction") { Task { await load() } }
            }
        case .loaded:
            EmptyView()
        }
    }

    private func row(for session: SessionSummary) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            if let watch = SessionLabel.watchLabel(platform: session.platform, model: session.model) {
                Label(watch, systemImage: "applewatch")
            } else {
                label(of: session)
            }
            details(of: session)
                .font(.subheadline)
                .foregroundStyle(.secondary)
            if session.keyScope == "watch-read" {
                Text("settings.auth.sessions.canReadPrivate")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .swipeActions {
            Button(role: .destructive) {
                pendingSignOut = session
            } label: {
                Label("settings.auth.sessions.signOutThisSession", systemImage: "rectangle.portrait.and.arrow.right")
            }
        }
        .contextMenu {
            Button("settings.auth.sessions.signOutThisSession", systemImage: "rectangle.portrait.and.arrow.right", role: .destructive) {
                pendingSignOut = session
            }
        }
    }

    /// "This device · Signed in Nov 17, 2026", as iOS lists an account's devices.
    private func details(of session: SessionSummary) -> Text {
        let signedIn = session.created.map {
            Text(verbatim: t("settings.auth.sessions.signedIn", ["date": $0.formatted(date: .abbreviated, time: .omitted)]))
        }
        guard session.current else { return signedIn ?? Text(verbatim: "") }
        let thisDevice = Text("settings.auth.sessions.thisDevice")
        return signedIn.map { Text("\(thisDevice) · \($0)") } ?? thisDevice
    }

    private func label(of session: SessionSummary) -> Text {
        SessionLabel.label(session.userAgent).map { Text(verbatim: $0) } ?? Text("settings.auth.sessions.unknownDevice")
    }

    private var isConfirmingOne: Binding<Bool> {
        Binding(get: { pendingSignOut != nil }, set: { if !$0 { pendingSignOut = nil } })
    }

    private var signOutTitle: Text {
        guard let session = pendingSignOut, !session.current else { return Text("settings.auth.sessions.deleteCurrentTitle") }
        let (browser, os) = names(of: session)
        return Text(verbatim: t("settings.auth.sessions.deleteOtherTitle", ["browser": browser, "osName": os]))
    }

    private var signOutMessage: Text {
        guard let session = pendingSignOut, !session.current else { return Text("settings.auth.sessions.deleteCurrentDescription") }
        let (browser, os) = names(of: session)
        return Text(verbatim: t("settings.auth.sessions.deleteOtherDescription", ["browser": browser, "osName": os]))
    }

    private func names(of session: SessionSummary) -> (browser: String, os: String) {
        if let watch = SessionLabel.watchName(platform: session.platform) { return ("Parchment", watch) }
        let parts = SessionLabel.parse(session.userAgent)
        return (parts.client ?? String(localized: "settings.auth.sessions.thisBrowser"),
                parts.os ?? String(localized: "settings.auth.sessions.thisDeviceFallback"))
    }

    private func load() async {
        if sessions.isEmpty { loadState = .loading }
        do {
            sessions = try await service.sessions()
            loadState = .loaded
        } catch {
            loadState = .failed
        }
    }

    private func signOut(_ session: SessionSummary) async {
        do {
            try await service.deleteSession(id: session.id)
            sessions.removeAll { $0.id == session.id }
            if session.current { AuthStore.shared.endLocalSession() }
        } catch {
            await load()
        }
    }

    private func signOutOthers() async {
        do {
            try await service.signOutOtherDevices(deviceId: DeviceId.get())
        } catch {
            othersFailed = true
        }
        await load()
    }
}
