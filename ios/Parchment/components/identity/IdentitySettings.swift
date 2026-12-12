import ParchmentKit
import SwiftUI

/// Settings → Account's Identity and Encryption keys sections (`IdentitySettings.vue`), with the
/// out-of-sync warning above both.
struct IdentitySettings: View {
    @State private var sheet: RecoveryWordsSheet.Mode?
    @State private var syncing = false
    @State private var syncError: String?
    @State private var transfer: TransferIdentitySheet.Start?

    private let identity = IdentityStore.shared
    @Bindable private var rotation = KeyRotationStore.shared

    var body: some View {
        Group {
            if identity.status == .outOfSync { staleSection }
            identitySection.id("identity")
            if identity.status == .ready { keysSection.id("security") }
        }
        .sheet(item: $sheet) { mode in
            RecoveryWordsSheet(mode: mode)
        }
        .sheet(isPresented: $rotation.isPresented) { RotateKeysSheet() }
        .sheet(item: $transfer) { TransferIdentitySheet(start: $0) }
        .task {
            #if DEBUG
            if sheet == nil, let mode = RecoveryWordsSheet.Mode(debugRoute: LaunchOptions.route) { sheet = mode }
            if LaunchOptions.route == "identity-rotate" { rotation.request() }
            if LaunchOptions.route == "identity-transfer" { transfer = .choose }
            #endif
        }
    }

    private var staleSection: some View {
        Section {
            Text("friends.identity.staleDescription")
                .font(.subheadline)
            Button(action: sync) {
                HStack {
                    Label("friends.identity.syncWithPasskey", systemImage: "touchid")
                    if syncing { Spacer(); ProgressView() }
                }
            }
            .disabled(syncing)
            if let syncError {
                Text(syncError).font(.footnote).foregroundStyle(.red)
            }
        } header: {
            Label("friends.identity.staleTitle", systemImage: "exclamationmark.triangle.fill")
                .foregroundStyle(.orange)
        }
    }

    private var identitySection: some View {
        Section {
            switch identity.status {
            case .loading:
                ProgressView().frame(maxWidth: .infinity)
            case .unavailable:
                Text("friends.identity.unavailableDescription").foregroundStyle(.secondary)
            case .needsRestore:
                Text("friends.identity.importDescription").foregroundStyle(.secondary)
                Button("friends.identity.importButton") { sheet = .restore }
            case .needsSetup:
                Text("friends.identity.setupDescription").foregroundStyle(.secondary)
                Button("friends.identity.setupButton") { sheet = .setup }
            case .ready, .outOfSync:
                AliasEditor()
                LabeledContent {
                    Text(verbatim: serverDomain)
                } label: {
                    Text("friends.identity.server")
                    Text("friends.identity.serverDescription")
                }
            }
        } header: {
            HStack {
                Text("friends.identity.title")
                if identity.isLoading && identity.status != .loading { ProgressView().controlSize(.mini) }
            }
        } footer: {
            if identity.status == .ready || identity.status == .outOfSync { Text("friends.identity.configuredDescription") }
        }
    }

    /// Before a username is set there's no handle to read the domain from, so the server's own host stands in.
    private var serverDomain: String {
        identity.identity?.domain?.nilIfEmpty ?? identity.handle.flatMap { $0.split(separator: "@").last.map(String.init) }
            ?? ServerStore.shared.selected.host() ?? ""
    }

    private var keysSection: some View {
        Section {
            LabeledContent {
                Button(identity.hasSavedRecoveryWords ? "friends.security.viewKey" : "friends.security.saveWords") { sheet = .view }
            } label: {
                Text("friends.security.recoveryKey")
                Text(identity.hasSavedRecoveryWords ? "friends.security.recoveryKeyDescription" : "friends.security.recoveryKeyUnsavedDescription")
            }
            LabeledContent {
                Button("friends.security.rotate") { rotation.request() }
            } label: {
                Text("friends.security.rotateKeys")
                Text("friends.security.rotateKeysDescription")
            }
            LabeledContent {
                Button("friends.security.setupAction") { transfer = .choose }
            } label: {
                Text("friends.security.setupAnotherDevice")
                Text("friends.security.setupAnotherDeviceDescription")
            }
        } header: {
            Text("friends.security.title")
        } footer: {
            Text("friends.security.description")
        }
    }

    private func sync() {
        syncing = true
        syncError = nil
        Task {
            defer { syncing = false }
            do {
                try await identity.unlockWithPasskey()
            } catch PasskeyError.cancelled {
            } catch {
                syncError = (error as? LocalizedError)?.errorDescription ?? String(localized: "friends.identity.syncFailed")
            }
        }
    }
}

/// The username row: the handle, and an inline editor that checks availability as you type (`AliasInput`).
struct AliasEditor: View {
    private enum Availability { case checking, available, taken }

    @State private var editing = false
    @State private var text = ""
    @State private var availability: Availability?
    @State private var saving = false
    @State private var error: String?

    private let identity = IdentityStore.shared

    private var isValid: Bool { Handle.isValidAlias(text) }
    private var canSave: Bool { isValid && text != identity.alias && availability == .available && !saving }

    var body: some View {
        if editing { editor } else { display }
    }

    private var display: some View {
        VStack(alignment: .leading, spacing: 6) {
            LabeledContent {
                Button(identity.alias == nil ? "friends.identity.set" : "friends.identity.edit") {
                    text = identity.alias ?? ""
                    availability = nil
                    error = nil
                    editing = true
                }
            } label: {
                Text("friends.identity.username")
                Text("friends.identity.usernameDescription")
            }
            if let handle = identity.handle {
                Text(verbatim: handle)
                    .font(.callout.monospaced())
                    .textSelection(.enabled)
                Text("friends.identity.shareHandleHint")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private var editor: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("friends.identity.username")
            HStack {
                TextField("onboarding.alias.placeholder", text: $text)
                    .font(.body.monospaced())
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.done)
                    .onSubmit(save)
                availabilityMark
            }
            .padding(10)
            .insetCard()
            if !isValid {
                Text("onboarding.alias.hint").font(.footnote).foregroundStyle(.secondary)
            } else if availability == .taken {
                Text("onboarding.alias.aliasTaken").font(.footnote).foregroundStyle(.red)
            }
            if let error {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
            HStack {
                Button("general.cancel") { editing = false }
                    .buttonStyle(.borderless)
                Spacer()
                Button(action: save) {
                    if saving { ProgressView() } else { Text("general.save") }
                }
                .buttonStyle(.borderedProminent)
                .disabled(!canSave)
            }
        }
        .task(id: text) { await check() }
    }

    @ViewBuilder
    private var availabilityMark: some View {
        switch availability {
        case .checking: ProgressView().controlSize(.small)
        case .available: Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
        case .taken: Image(systemName: "xmark.circle.fill").foregroundStyle(.red)
        case nil: EmptyView()
        }
    }

    /// 400 ms after typing stops.
    private func check() async {
        availability = nil
        guard isValid else { return }
        availability = .checking
        try? await Task.sleep(for: .milliseconds(400))
        guard !Task.isCancelled else { return }
        let available = await identity.isAliasAvailable(text)
        guard !Task.isCancelled else { return }
        availability = available.map { $0 ? .available : .taken }
    }

    private func save() {
        guard canSave else { return }
        saving = true
        error = nil
        Task {
            defer { saving = false }
            do {
                try await identity.updateAlias(text)
                editing = false
            } catch {
                self.error = (error as? ApiError)?.message ?? String(localized: "friends.identity.updateFailed")
            }
        }
    }
}
