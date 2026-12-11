import ParchmentKit
import SwiftUI

/// `RecoveryWordsDialog`: setting up an identity, restoring it, or viewing its words. Each flow is a
/// navigation stack in a sheet, steps pushed in place.
struct RecoveryWordsSheet: View {
    enum Mode: String, Identifiable {
        case setup, restore, view
        var id: String { rawValue }

        #if DEBUG
        init?(debugRoute: String?) {
            switch debugRoute {
            case "identity-setup": self = .setup
            case "identity-restore": self = .restore
            case "identity-words": self = .view
            default: return nil
            }
        }
        #endif
    }

    let mode: Mode

    @Environment(\.dismiss) private var dismiss
    @State private var path: [Step] = []
    @State private var banner: BannerMessage?
    @State private var finished = false
    @State private var pairing = false
    @State private var wasReset = false

    private enum Step: Hashable { case passkeyOffer, words, resetVerify }

    private let identity = IdentityStore.shared

    var body: some View {
        NavigationStack(path: $path) {
            root
                .navigationDestination(for: Step.self) { step in
                    switch step {
                    case .passkeyOffer: PasskeyOffer(done: { finish() })
                    case .words: RestoreWordsStep(canUsePasskey: identity.hasRecoverySlots) { finish() } usePasskey: { path.removeLast() } reset: {
                        path.append(.resetVerify)
                    }
                    case .resetVerify: ResetVerifyStep {
                        wasReset = true
                        path = []
                    }
                    }
                }
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("general.cancel", systemImage: "xmark") { dismiss() }
                    }
                }
        }
        .sheetDetents([.large])
        .transientBanner($banner)
        .sheet(isPresented: $pairing) { TransferIdentitySheet(start: .receive) }
        .onChange(of: identity.status) { _, status in
            if mode == .restore, !wasReset, status == .ready { finish() }
        }
        .onDisappear {
            if (mode == .setup || wasReset) && !finished { identity.cancelSetup() }
            if mode == .view && !identity.hasSavedRecoveryWords { identity.snoozeReminder() }
        }
    }

    @ViewBuilder
    private var root: some View {
        switch wasReset ? .setup : mode {
        case .setup: SetupWordsStep(banner: $banner) {
            StepTitle(title: "settings.identity.recoveryKey.setup.title", description: "settings.identity.recoveryKey.setup.description")
        } next: { path.append(.passkeyOffer) }
        case .restore: RestoreChooseStep { path.append(.words) } unlocked: { finish() } pair: { pairing = true } reset: { path.append(.resetVerify) }
        case .view: ViewWordsStep(banner: $banner)
        }
    }

    private func finish() {
        finished = true
        dismiss()
    }
}

/// A step's scrolling content with its actions pinned to the bottom.
struct StepLayout<Content: View, Actions: View>: View {
    @ViewBuilder var content: Content
    @ViewBuilder var actions: Actions

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) { content }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(20)
        }
        .safeAreaInset(edge: .bottom) {
            if Actions.self != EmptyView.self {
                VStack(spacing: 8) { actions }
                    .frame(maxWidth: .infinity)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                    .background(.bar)
            }
        }
    }
}

struct StepTitle: View {
    let title: LocalizedStringKey
    let description: LocalizedStringKey

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.title2.bold())
            Text(description).foregroundStyle(.secondary)
        }
    }
}

struct PrimaryButton: View {
    let title: LocalizedStringKey
    var busy = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                Text(title).opacity(busy ? 0 : 1)
                if busy { ProgressView() }
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .controlSize(.large)
    }
}

// MARK: setup

/// The setup words, their optional check and Continue; onboarding gives it its own header.
struct SetupWordsStep<Header: View>: View {
    @Binding var banner: BannerMessage?
    @ViewBuilder var header: Header
    let next: () -> Void

    @State private var checking = false
    @State private var passed = false
    @State private var saving = false
    @State private var error: String?

    private let identity = IdentityStore.shared

    var body: some View {
        StepLayout {
            header
            if let words = identity.pendingWords {
                if checking {
                    RecoveryWordCheck(words: words, passed: $passed)
                    Button("settings.identity.recoveryKey.check.showAgain") { checking = false; passed = false }
                        .buttonStyle(.borderless)
                } else {
                    RecoveryWordGrid(words: words) { copied() }
                    Label("settings.identity.recoveryKey.setup.importantDescription", systemImage: "shield.lefthalf.filled")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    Button("settings.identity.recoveryKey.check.start") { checking = true }
                        .buttonStyle(.borderless)
                }
            } else {
                Text("settings.identity.recoveryKey.setup.generating").foregroundStyle(.secondary)
            }
            if let error {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
        } actions: {
            PrimaryButton(title: "general.continue", busy: saving, action: complete)
                .disabled(identity.pendingWords == nil || (checking && !passed) || saving)
        }
        .onAppear { if identity.pendingWords == nil { identity.startSetup() } }
    }

    private func copied() {
        banner = BannerMessage(text: String(localized: "settings.identity.recoveryKey.setup.keyCopiedToast"))
    }

    private func complete() {
        saving = true
        error = nil
        Task {
            defer { saving = false }
            do {
                try await identity.completeSetup(checked: checking && passed)
                next()
            } catch {
                self.error = (error as? LocalizedError)?.errorDescription ?? String(localized: "settings.identity.recoveryKey.setup.failedFallback")
            }
        }
    }
}

// MARK: restore

private struct RestoreChooseStep: View {
    let useWords: () -> Void
    let unlocked: () -> Void
    let pair: () -> Void
    let reset: () -> Void

    @State private var unlocking = false
    @State private var error: String?

    private let identity = IdentityStore.shared

    var body: some View {
        Group {
            if identity.slotsLoaded && !identity.hasRecoverySlots {
                RestoreWordsStep(canUsePasskey: false, restored: unlocked, usePasskey: {}, reset: reset)
            } else {
                StepLayout {
                    StepTitle(title: "settings.identity.recoveryKey.import.chooseTitle",
                              description: "settings.identity.recoveryKey.import.chooseDescription")
                    if let error {
                        Text(error).font(.footnote).foregroundStyle(.red)
                    }
                } actions: {
                    PrimaryButton(title: "settings.identity.recoveryKey.import.unlockWithPasskey", busy: unlocking, action: unlock)
                        .disabled(unlocking || !identity.slotsLoaded)
                    Button("settings.identity.recoveryKey.import.useRecoveryKeyInstead", action: useWords)
                        .buttonStyle(.borderless)
                    Button("settings.identity.recoveryKey.import.pairWithOtherDevice", action: pair)
                        .buttonStyle(.borderless)
                }
            }
        }
        .task { await identity.refreshSlots() }
    }

    private func unlock() {
        unlocking = true
        error = nil
        Task {
            defer { unlocking = false }
            do {
                try await identity.unlockWithPasskey()
                unlocked()
            } catch PasskeyError.cancelled {
            } catch {
                self.error = (error as? LocalizedError)?.errorDescription ?? String(localized: "settings.identity.recoveryKey.import.unlockFailed")
            }
        }
    }
}

private struct RestoreWordsStep: View {
    let canUsePasskey: Bool
    let restored: () -> Void
    let usePasskey: () -> Void
    let reset: () -> Void

    @State private var text = ""
    @State private var confirmingReset = false
    @State private var confirmation = ""
    @State private var restoring = false
    @State private var error: String?

    private let identity = IdentityStore.shared

    var body: some View {
        StepLayout {
            StepTitle(title: "settings.identity.recoveryKey.import.typeKeyTitle",
                      description: "settings.identity.recoveryKey.import.typeKeyDescription")
            VStack(alignment: .leading, spacing: 8) {
                Text("settings.identity.recoveryKey.import.recoveryKeyLabel")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                TextField("settings.identity.recoveryKey.import.recoveryKeyPlaceholder", text: $text, axis: .vertical)
                    .lineLimit(5...8)
                    .font(.body.monospaced())
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .privacySensitive()
                    .padding(12)
                    .background(.fill.tertiary, in: .rect(cornerRadius: 10))
            }
            if let error {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
        } actions: {
            PrimaryButton(title: "settings.identity.recoveryKey.import.importAction", busy: restoring, action: restore)
                .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || restoring)
            if canUsePasskey {
                Button("settings.identity.recoveryKey.import.usePasskeyInstead", action: usePasskey)
                    .buttonStyle(.borderless)
            }
            Button("settings.identity.recoveryKey.import.lostKeyLink") {
                confirmation = ""
                confirmingReset = true
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.secondary)
        }
        .onChange(of: text) { error = nil }
        .alert("settings.identity.recoveryKey.reset.confirmTitle", isPresented: $confirmingReset) {
            TextField("settings.identity.recoveryKey.reset.typePromptLabel", text: $confirmation)
                .textInputAutocapitalization(.characters)
                .autocorrectionDisabled()
            Button("general.cancel", role: .cancel) {}
            Button("settings.identity.recoveryKey.reset.typePromptTitle", role: .destructive, action: reset)
                .disabled(confirmation != "RESET")
        } message: {
            Text("settings.identity.recoveryKey.reset.confirmDescription")
        }
    }

    private func restore() {
        restoring = true
        Task {
            defer { restoring = false }
            let outcome = await identity.importRecoveryWords(text)
            if outcome == .restored { return restored() }
            error = Self.message(outcome)
        }
    }

    static func message(_ outcome: IdentityStore.ImportOutcome) -> String {
        switch outcome {
        case .restored: ""
        case .problem(.unknownWord(let word)): t("settings.identity.recoveryKey.import.unknownWord", ["word": word])
        case .problem(.wordCount): String(localized: "settings.identity.recoveryKey.import.wordCount")
        case .problem(.checksum): String(localized: "settings.identity.recoveryKey.import.wrongOrder")
        case .problem(.oldKey): String(localized: "settings.identity.recoveryKey.import.oldKey")
        case .mismatch: String(localized: "settings.identity.recoveryKey.import.invalidKey")
        case .failed: String(localized: "settings.identity.recoveryKey.import.failed")
        }
    }
}

// MARK: view

private struct ViewWordsStep: View {
    @Binding var banner: BannerMessage?

    @State private var checking = false
    @State private var passed = false
    @State private var unsaved = !IdentityStore.shared.hasSavedRecoveryWords

    private let identity = IdentityStore.shared

    var body: some View {
        StepLayout {
            StepTitle(title: "settings.identity.recoveryKey.view.title",
                      description: unsaved ? "settings.identity.recoveryKey.view.descriptionUnsaved" : "settings.identity.recoveryKey.view.description")
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    Text("settings.identity.recoveryKey.view.keepSecretTitle").font(.subheadline.weight(.semibold))
                    Text("settings.identity.recoveryKey.view.keepSecretDescription").font(.footnote)
                }
            } icon: {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.orange.opacity(0.12), in: .rect(cornerRadius: 12))
            if let handle = identity.handle {
                VStack(alignment: .leading, spacing: 4) {
                    Text("settings.identity.recoveryKey.view.federationIdLabel").font(.footnote).foregroundStyle(.secondary)
                    Text(verbatim: handle).font(.body.monospaced()).textSelection(.enabled)
                }
            }
            if let words = identity.recoveryWords {
                if checking {
                    RecoveryWordCheck(words: words, passed: $passed)
                    Button("settings.identity.recoveryKey.check.showAgain") { checking = false; passed = false }
                        .buttonStyle(.borderless)
                } else {
                    RecoveryWordGrid(words: words) {
                        banner = BannerMessage(text: String(localized: "settings.identity.recoveryKey.setup.keyCopiedToast"))
                    }
                    Button("settings.identity.recoveryKey.check.start") { checking = true }
                        .buttonStyle(.borderless)
                }
            }
        } actions: {
            EmptyView()
        }
        .privacySensitive()
        .onChange(of: passed) { _, passed in
            guard passed, identity.markRecoveryWordsSaved() else { return }
            banner = BannerMessage(text: String(localized: "settings.identity.recoveryKey.check.savedToast"))
            checking = false
            self.passed = false
        }
    }
}

// MARK: reset

/// `ResetVerifyStep.vue`: a passkey when the server can check one, else an 8-digit emailed code, then the erase.
private struct ResetVerifyStep: View {
    let erased: () -> Void

    @State private var stepUp: IdentityResetService.StepUp?
    @State private var code = ""
    @State private var busy = false
    @State private var error: String?

    private let reset = IdentityResetStore.shared
    private let identity = IdentityStore.shared

    var body: some View {
        StepLayout {
            switch stepUp {
            case .passkey:
                StepTitle(title: "settings.identity.recoveryKey.reset.verifyTitle", description: "settings.identity.recoveryKey.reset.verifyPasskeyDescription")
            case .email:
                StepTitle(title: "settings.identity.recoveryKey.reset.verifyTitle", description: "settings.identity.recoveryKey.reset.verifyEmailDescription")
                TextField(String(repeating: "0", count: 8), text: $code)
                    .font(.title2.monospacedDigit())
                    .keyboardType(.numberPad)
                    .textContentType(.oneTimeCode)
                    .padding(12)
                    .background(.fill.tertiary, in: .rect(cornerRadius: 10))
                    .onChange(of: code) { _, value in code = String(value.filter(\.isNumber).prefix(8)) }
            case nil:
                StepTitle(title: "settings.identity.recoveryKey.reset.verifyTitle", description: "")
                ProgressView()
            }
            if let error {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
        } actions: {
            switch stepUp {
            case .passkey(let options):
                PrimaryButton(title: "settings.identity.recoveryKey.reset.usePasskey", busy: busy) { usePasskey(options) }
                    .tint(.red)
                    .disabled(busy)
                Button("settings.identity.recoveryKey.reset.emailInstead") { Task { await start(email: true) } }
                    .buttonStyle(.borderless)
                    .disabled(busy)
            case .email:
                PrimaryButton(title: "settings.identity.recoveryKey.reset.eraseAction", busy: busy) { erase(code: code) }
                    .tint(.red)
                    .disabled(busy || code.count != 8)
            case nil:
                EmptyView()
            }
        }
        .task { await start() }
    }

    private func start(email: Bool = false) async {
        busy = true
        defer { busy = false }
        do {
            stepUp = try await reset.stepUp(email: email)
            code = ""
        } catch {
            self.error = String(localized: "settings.identity.recoveryKey.reset.failedFallback")
        }
    }

    private func usePasskey(_ options: WebAuthn.RequestOptions) {
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                let assertion = try await identity.assertPasskey(options)
                try await reset.erase(passkey: assertion)
                erased()
            } catch PasskeyError.cancelled {
                await start()
            } catch {
                self.error = (error as? IdentityResetStore.Failure)?.errorDescription ?? String(localized: "settings.identity.recoveryKey.reset.verifyFailed")
                await start()
            }
        }
    }

    private func erase(code: String) {
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                try await reset.erase(code: code)
                erased()
            } catch {
                self.error = (error as? LocalizedError)?.errorDescription ?? String(localized: "settings.identity.recoveryKey.reset.failedFallback")
            }
        }
    }
}
