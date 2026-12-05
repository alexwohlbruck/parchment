import SwiftUI

/// The user's passkeys, with add and delete, as `PasskeyList.vue` on the web.
struct PasskeyList: View {
    private enum LoadState { case loading, loaded, failed }

    @State private var passkeys: [Passkey] = []
    @State private var loadState = LoadState.loading
    @State private var adding = false
    @State private var authorization = PasskeyAuthorization()
    @State private var pendingDelete: Passkey?
    @State private var addFailed = false

    private let service = AuthService()

    private var canAdd: Bool { PasskeyDomain.relyingParty(for: ServerStore.shared.selected) != nil }

    var body: some View {
        List {
            Section {
                if !passkeys.isEmpty {
                    ForEach(passkeys) { passkey in
                        row(for: passkey)
                    }
                } else {
                    placeholder
                }
            }

            if canAdd {
                Section {
                    Button(action: add) {
                        HStack {
                            Label("settings.auth.passkeys.addPasskey", systemImage: "plus")
                            Spacer()
                            if adding { ProgressView() }
                        }
                    }
                    .disabled(adding)
                }
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .alert(
            "settings.auth.passkeys.deleteConfirmTitle",
            isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }),
            presenting: pendingDelete
        ) { passkey in
            Button("general.cancel", role: .cancel) {}
            Button("general.delete") { Task { await delete(passkey) } }
        } message: { _ in
            Text("settings.auth.passkeys.deleteConfirmDescription")
        }
        .alert("settings.auth.passkeys.addErrorFallback", isPresented: $addFailed) {}
    }

    @ViewBuilder
    private var placeholder: some View {
        switch loadState {
        case .loading:
            ProgressView().frame(maxWidth: .infinity)
        case .failed:
            HStack {
                Label("server.status.unreachable", systemImage: "wifi.exclamationmark")
                    .foregroundStyle(.secondary)
                Spacer()
                Button("offline.sync.retryAction") { Task { await load() } }
            }
        case .loaded:
            Label("settings.auth.passkeys.empty", systemImage: "person.badge.key")
                .foregroundStyle(.secondary)
        }
    }

    private func row(for passkey: Passkey) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(verbatim: passkey.name)
            Text(details(for: passkey))
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .swipeActions {
            Button(role: .destructive) {
                pendingDelete = passkey
            } label: {
                Label("general.delete", systemImage: "trash")
            }
            .accessibilityLabel(Text("settings.auth.passkeys.deleteAction"))
        }
    }

    private func details(for passkey: Passkey) -> String {
        var parts = [String(localized: passkey.backedUp ? "settings.auth.passkeys.columns.synced" : "settings.auth.passkeys.notSynced")]
        if let created = passkey.created {
            parts.append(String(localized: "settings.auth.passkeys.added \(created.formatted(date: .abbreviated, time: .omitted))"))
        }
        return parts.joined(separator: " · ")
    }

    private func load() async {
        if passkeys.isEmpty { loadState = .loading }
        do {
            passkeys = try await service.passkeys()
            loadState = .loaded
        } catch {
            loadState = .failed
        }
    }

    private func add() {
        adding = true
        Task {
            defer { adding = false }
            do {
                passkeys.append(try await service.registerPasskey(using: authorization))
            } catch PasskeyError.cancelled {
            } catch {
                addFailed = true
            }
        }
    }

    private func delete(_ passkey: Passkey) async {
        do {
            try await service.deletePasskey(id: passkey.id)
            passkeys.removeAll { $0.id == passkey.id }
        } catch {
            await load()
        }
    }
}
