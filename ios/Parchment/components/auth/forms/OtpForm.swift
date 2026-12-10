import ParchmentKit
import SwiftUI

/// The code step: the 8-digit code emailed to `email`.
struct OtpForm: View {
    let email: String
    var onCancel: () -> Void

    private enum ResendStatus { case sent, failed }

    @State private var code = ""
    @State private var autoSubmit = true
    @State private var submitting = false
    @State private var error: String?
    @State private var resending = false
    @State private var resendStatus: ResendStatus?
    @State private var resendCooldown: Task<Void, Never>?

    private static let codeLength = 8
    private let auth = AuthStore.shared

    private var codeComplete: Bool { code.count == Self.codeLength }

    var body: some View {
        VStack(spacing: 16) {
            Text("auth.otp.title")
                .font(.headline)

            OneTimeCodeField(code: $code, length: Self.codeLength)
                .onChange(of: code) { _, code in
                    error = nil
                    if autoSubmit, code.count == Self.codeLength {
                        autoSubmit = false
                        submit()
                    }
                }

            VStack(spacing: 4) {
                Text(verbatim: t("auth.otp.description", ["email": email]))
                Button(resending ? "auth.otp.resending" : "auth.otp.resend", action: resend)
                    .fontWeight(.medium)
                    .disabled(resending || resendCooldown != nil)
                if let resendStatus {
                    Text(resendStatus == .sent ? "auth.otp.resent" : "auth.otp.resendFailed")
                }
                if let error {
                    Text(error).foregroundStyle(.red)
                }
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
            .multilineTextAlignment(.center)

            HStack(spacing: 12) {
                Button(action: onCancel) {
                    Text("auth.otp.cancel").frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .tint(.secondary)

                Button(action: submit) {
                    ZStack {
                        Text("auth.otp.submit").opacity(submitting ? 0 : 1)
                        if submitting { ProgressView() }
                    }
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .disabled(!codeComplete || submitting)
            }
            .controlSize(.large)
        }
        .onDisappear { resendCooldown?.cancel() }
    }

    private func submit() {
        guard codeComplete, !submitting else { return }
        submitting = true
        Task {
            defer { submitting = false }
            do {
                try await auth.signIn(email: email, code: code)
            } catch {
                self.error = ErrorMessage.describe(error)
            }
        }
    }

    private func resend() {
        resending = true
        resendStatus = nil
        Task {
            defer { resending = false }
            do {
                try await auth.requestCode(for: email)
                code = ""
                error = nil
                autoSubmit = true
                resendStatus = .sent
                startCooldown()
            } catch {
                resendStatus = .failed
            }
        }
    }

    private func startCooldown() {
        resendCooldown = Task {
            try? await Task.sleep(for: .seconds(30))
            guard !Task.isCancelled else { return }
            resendStatus = nil
            resendCooldown = nil
        }
    }
}
