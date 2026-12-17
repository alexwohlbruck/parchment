import ParchmentKit
import SwiftUI

/// `DeleteAccountSection.vue`'s step-up dialog: prove it's you, then the account is deleted and this device signed out.
struct DeleteAccountSheet: View {
    @Environment(\.dismiss) private var dismiss
    private let auth = AuthStore.shared

    var body: some View {
        NavigationStack {
            StepUpVerifyStep(
                copy: .init(title: "settings.account.deleteAccount.verifyTitle",
                            passkeyDescription: "settings.account.deleteAccount.verifyPasskeyDescription",
                            emailDescription: "settings.account.deleteAccount.verifyEmailDescription",
                            usePasskey: "settings.account.deleteAccount.usePasskey",
                            emailInstead: "settings.account.deleteAccount.emailInstead",
                            action: "settings.account.deleteAccount.confirmAction",
                            failed: String(localized: "settings.account.deleteAccount.failed"),
                            verifyFailed: String(localized: "settings.account.deleteAccount.verifyFailed"),
                            statusMessage: { $0 == 409 ? String(localized: "settings.account.deleteAccount.lastAdmin") : nil }),
                begin: { try await auth.deletionStepUp(email: $0) },
                submit: { try await auth.deleteAccount(code: $0, passkey: $1) },
                done: { dismiss() })
            .toolbar {
                CancelItem { dismiss() }
            }
        }
    }
}

extension View {
    /// The one confirmation before deleting the account: what goes, then the step-up sheet.
    func deleteAccountFlow(isPresented: Binding<Bool>) -> some View {
        modifier(DeleteAccountFlow(confirming: isPresented))
    }
}

private struct DeleteAccountFlow: ViewModifier {
    @Binding var confirming: Bool
    @State private var verifying = false

    func body(content: Content) -> some View {
        content
            .alert("settings.account.deleteAccount.confirmTitle", isPresented: $confirming) {
                Button("general.cancel", role: .cancel) {}
                Button("settings.account.deleteAccount.confirmAction", role: .destructive) { verifying = true }
            } message: {
                Text("settings.account.deleteAccount.confirmDescription")
            }
            .sheet(isPresented: $verifying) { DeleteAccountSheet() }
    }
}
