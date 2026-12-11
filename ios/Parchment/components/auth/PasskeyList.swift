import ParchmentKit
import SwiftUI

/// The user's passkeys, with add and delete, as `PasskeyList.vue` on the web.
struct PasskeyList: View {
    @Environment(Router.self) private var router
    private enum LoadState { case loading, loaded, failed }

    @State private var passkeys: [Passkey] = []
    @State private var loadState = LoadState.loading
    @State private var adding = false
    @State private var authorization = PasskeyAuthorization()
    @State private var pendingDelete: Passkey?
    @State private var addFailed = false
    @State private var enabling: String?
    @State private var banner: BannerMessage?

    private let service = AuthService()
    private let identity = IdentityStore.shared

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
        .transientBanner($banner)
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
                Label("auth.server.status.unreachable", systemImage: "wifi.exclamationmark")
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
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: passkey.name)
                Text(details(for: passkey))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            recovery(for: passkey)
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

    /// The Recovery column: on, a Turn on action, or nothing to do until the identity is ready.
    @ViewBuilder
    private func recovery(for passkey: Passkey) -> some View {
        if identity.status != .ready {
            Text("settings.auth.passkeys.setupIdentityFirst")
                .font(.footnote)
                .foregroundStyle(.secondary)
        } else if identity.slotCredentialIds.contains(passkey.id) {
            Label("settings.auth.passkeys.recoveryOn", systemImage: "checkmark.shield.fill")
                .font(.footnote)
                .foregroundStyle(.green)
        } else if enabling == passkey.id {
            ProgressView()
        } else if identity.slotsLoaded {
            Button("settings.auth.passkeys.turnOn") { turnOnRecovery(passkey) }
                .font(.footnote)
                .buttonStyle(.bordered)
                .controlSize(.small)
                .disabled(enabling != nil)
                .accessibilityLabel(Text("settings.auth.passkeys.turnOnRecovery"))
        }
    }

    private func details(for passkey: Passkey) -> String {
        var parts = [String(localized: passkey.backedUp ? "settings.auth.passkeys.columns.synced" : "settings.auth.passkeys.notSynced")]
        if let created = passkey.created {
            parts.append(t("settings.auth.passkeys.added", ["date": created.formatted(date: .abbreviated, time: .omitted)]))
        }
        return parts.joined(separator: " · ")
    }

    private func load() async {
        if passkeys.isEmpty { loadState = .loading }
        Task { await identity.refreshSlots() }
        do {
            passkeys = try await service.passkeys()
            loadState = .loaded
        } catch {
            loadState = .failed
        }
    }

    /// Also builds a recovery slot when the identity is ready (`enrollPasskeySlot`).
    private func add() {
        adding = true
        Task {
            defer { adding = false }
            do {
                guard identity.status == .ready else {
                    passkeys.append(try await service.registerPasskey(using: authorization).0)
                    return
                }
                let (passkey, outcome) = try await identity.addPasskey {
                    banner = BannerMessage(text: String(localized: "settings.auth.passkeys.secondTapToast"), systemImage: "hand.tap")
                }
                passkeys.append(passkey)
                if outcome != .recoveryOn {
                    banner = BannerMessage(text: String(localized: "settings.auth.passkeys.addNoRecoveryFallback"),
                                           systemImage: "info.circle", duration: .seconds(5))
                }
            } catch PasskeyError.cancelled {
            } catch {
                addFailed = true
            }
        }
    }

    private func turnOnRecovery(_ passkey: Passkey) {
        enabling = passkey.id
        Task {
            defer { enabling = nil }
            do {
                let message: LocalizedStringResource = switch try await identity.turnOnRecovery(credentialId: passkey.id) {
                case .recoveryOn: "settings.auth.passkeys.recoveryOnSuccess"
                case .prfUnavailable: "settings.auth.passkeys.cannotUseForRecovery"
                case .uploadFailed: "settings.auth.passkeys.recoveryFailedFallback"
                }
                banner = BannerMessage(text: String(localized: message))
            } catch PasskeyError.cancelled {
            } catch {
                banner = BannerMessage(text: String(localized: "settings.auth.passkeys.recoveryFailedFallback"), systemImage: "exclamationmark.triangle")
            }
        }
    }

    /// A passkey that could unlock the keys may be on a lost device, so offer to rotate them (`requestRotateKeys`).
    private func delete(_ passkey: Passkey) async {
        let hadSlot = identity.slotCredentialIds.contains(passkey.id)
        do {
            try await service.deletePasskey(id: passkey.id)
            passkeys.removeAll { $0.id == passkey.id }
            if hadSlot {
                await identity.refreshSlots()
                BannerStore.shared.show(String(localized: "settings.auth.passkeys.refreshKeysTitle"), systemImage: "key.fill", actions: [
                    .init(title: String(localized: "settings.auth.passkeys.refreshKeysAction")) {
                        router.push(.account())
                        KeyRotationStore.shared.request()
                    },
                ])
            }
        } catch {
            await load()
        }
    }
}
