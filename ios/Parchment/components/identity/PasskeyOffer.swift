import SwiftUI

/// `PasskeyOfferContent`: after setup, offer a passkey for everyday recovery. An existing passkey without
/// a slot is offered first.
struct PasskeyOffer<Header: View>: View {
    @ViewBuilder var header: Header
    /// Onboarding keeps its back button and its own skip.
    var standalone = true
    let done: () -> Void

    @State private var existing: Passkey?
    @State private var busy = false
    @State private var error: LocalizedStringKey?
    @State private var banner: BannerMessage?

    private let identity = IdentityStore.shared
    private let service = AuthService()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                header
                Label("settings.identity.recoveryKey.passkeyOffer.alertDescription", systemImage: "info.circle")
                    .font(.footnote)
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(.fill.tertiary, in: .rect(cornerRadius: 12))
                if let existing {
                    LabeledContent {
                        Image(systemName: "person.badge.key.fill").foregroundStyle(.tint)
                    } label: {
                        Text("settings.identity.recoveryKey.passkeyOffer.existingLabel")
                        Text(verbatim: existing.name)
                        Text("settings.identity.recoveryKey.passkeyOffer.existingHint")
                    }
                    .padding(12)
                    .background(.fill.tertiary, in: .rect(cornerRadius: 12))
                }
                if let error {
                    Text(error).font(.footnote).foregroundStyle(.red)
                }
            }
            .padding(20)
        }
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 8) {
                if let existing {
                    primary("settings.identity.recoveryKey.passkeyOffer.useExisting") { await useExisting(existing) }
                    Button("settings.identity.recoveryKey.passkeyOffer.addNewInstead") { run { await addNew() } }
                        .buttonStyle(.borderless)
                } else {
                    primary("settings.identity.recoveryKey.passkeyOffer.addPasskey") { await addNew() }
                }
                Button("settings.identity.recoveryKey.passkeyOffer.skipForNow", action: done)
                    .buttonStyle(.borderless)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .background(.bar)
        }
        .navigationBarBackButtonHidden(standalone)
        .transientBanner($banner)
        .task { await loadExisting() }
    }

    private func primary(_ title: LocalizedStringKey, _ action: @escaping () async -> Void) -> some View {
        Button { run(action) } label: {
            ZStack {
                Text(title).opacity(busy ? 0 : 1)
                if busy { ProgressView() }
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .controlSize(.large)
        .disabled(busy)
    }

    private func run(_ action: @escaping () async -> Void) {
        busy = true
        error = nil
        Task {
            await action()
            busy = false
        }
    }

    private func loadExisting() async {
        await identity.refreshSlots()
        let passkeys = (try? await service.passkeys()) ?? []
        existing = passkeys.first { !identity.slotCredentialIds.contains($0.id) }
    }

    private func useExisting(_ passkey: Passkey) async {
        do {
            switch try await identity.turnOnRecovery(credentialId: passkey.id) {
            case .recoveryOn: done()
            case .prfUnavailable: error = "settings.identity.recoveryKey.passkeyOffer.cannotUseError"
            case .uploadFailed: error = "settings.identity.recoveryKey.passkeyOffer.enableFailedError"
            }
        } catch PasskeyError.cancelled {
        } catch {
            self.error = "settings.identity.recoveryKey.passkeyOffer.enableFailedError"
        }
    }

    private func addNew() async {
        do {
            let (_, outcome) = try await identity.addPasskey {
                banner = BannerMessage(text: String(localized: "settings.auth.passkeys.secondTapToast"), systemImage: "hand.tap")
            }
            switch outcome {
            case .recoveryOn: done()
            case .prfUnavailable: error = "settings.identity.recoveryKey.passkeyOffer.cannotUseError"
            case .uploadFailed: error = "settings.identity.recoveryKey.passkeyOffer.enableFailedError"
            }
        } catch PasskeyError.cancelled {
        } catch {
            self.error = "settings.identity.recoveryKey.passkeyOffer.enableFailedError"
        }
    }
}

extension PasskeyOffer where Header == StepTitle {
    init(done: @escaping () -> Void) {
        self.init(header: {
            StepTitle(title: "settings.identity.recoveryKey.passkeyOffer.title", description: "settings.identity.recoveryKey.passkeyOffer.description")
        }, done: done)
    }
}
