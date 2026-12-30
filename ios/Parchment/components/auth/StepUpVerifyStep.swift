import ParchmentKit
import SwiftUI

/// `StepUpVerify.vue`: a passkey when the server can check one, else an 8-digit emailed code, then the action.
struct StepUpVerifyStep: View {
    struct Copy {
        var title: LocalizedStringKey
        var passkeyDescription: LocalizedStringKey
        var emailDescription: LocalizedStringKey
        var usePasskey: LocalizedStringKey
        var emailInstead: LocalizedStringKey
        var action: LocalizedStringKey
        var failed: String
        var verifyFailed: String
        var statusMessage: (Int) -> String? = { _ in nil }

        func message(for error: Error) -> String {
            let api = error as? ApiError
            if let status = api?.statusCode, let message = statusMessage(status) { return message }
            if api?.statusCode == 403 { return verifyFailed }
            return api?.message ?? failed
        }
    }

    let copy: Copy
    let begin: (_ email: Bool) async throws -> StepUpService.Challenge
    let submit: (_ code: String?, _ passkey: WebAuthn.AuthenticationCredential?) async throws -> Void
    let done: () -> Void

    @State private var challenge: StepUpService.Challenge?
    @State private var code = ""
    @State private var busy = false
    @State private var error: String?

    private let identity = IdentityStore.shared

    var body: some View {
        StepLayout {
            switch challenge {
            case .passkey:
                StepTitle(title: copy.title, description: copy.passkeyDescription)
            case .email:
                StepTitle(title: copy.title, description: copy.emailDescription)
                TextField(String(repeating: "0", count: 8), text: $code)
                    .font(.title2.monospacedDigit())
                    .keyboardType(.numberPad)
                    .textContentType(.oneTimeCode)
                    .padding(12)
                    .insetCard()
                    .onChange(of: code) { _, value in code = String(value.filter(\.isNumber).prefix(8)) }
            case nil:
                StepTitle(title: copy.title, description: "")
                ProgressView()
            }
            if let error {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
        } actions: {
            switch challenge {
            case .passkey(let options):
                PrimaryButton(title: copy.usePasskey, busy: busy) { usePasskey(options) }
                    .tint(.red)
                    .disabled(busy)
                Button(copy.emailInstead) { Task { await start(email: true) } }
                    .buttonStyle(.borderless)
                    .disabled(busy)
            case .email:
                PrimaryButton(title: copy.action, busy: busy) { run(code: code, passkey: nil) }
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
            challenge = try await begin(email)
            code = ""
        } catch {
            self.error = copy.failed
        }
    }

    private func usePasskey(_ options: WebAuthn.RequestOptions) {
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                let assertion = try await identity.assertPasskey(options)
                try await submit(nil, assertion)
                done()
            } catch PasskeyError.cancelled {
                await start()
            } catch {
                self.error = copy.message(for: error)
                await start()
            }
        }
    }

    private func run(code: String, passkey: WebAuthn.AuthenticationCredential?) {
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                try await submit(code, passkey)
                done()
            } catch {
                self.error = copy.message(for: error)
            }
        }
    }
}
