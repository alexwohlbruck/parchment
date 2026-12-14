import ParchmentKit
import SwiftUI

/// Delete account: the code we emailed, then the account and this watch's copy of it are gone.
struct DeleteAccountView: View {
    @State private var store = AccountDeletionStore()
    @State private var code = ""

    var body: some View {
        List {
            Text(t("settings.account.deleteAccount.verifyEmailDescription"))
                .font(.footnote)
                .foregroundStyle(.secondary)
            if store.codeSent {
                TextField(t("settings.account.deleteAccount.codeLabel"), text: $code)
                    .textContentType(.oneTimeCode)
                    .onSubmit { Task { await store.delete(code: code) } }
                Button(t("settings.account.deleteAccount.confirmAction"), role: .destructive) {
                    Task { await store.delete(code: code) }
                }
                .disabled(store.busy || code.filter(\.isNumber).count != 8)
            }
            if store.busy {
                ProgressView().frame(maxWidth: .infinity)
            } else if let problem = store.problem {
                Text(message(problem)).foregroundStyle(.secondary)
            }
        }
        .navigationTitle(t("settings.account.deleteAccount.verifyTitle"))
        .task { await store.sendCode() }
    }

    private func message(_ problem: AccountDeletionStore.Problem) -> String {
        switch problem {
        case .wrongCode: t("settings.account.deleteAccount.verifyFailed")
        case .lastAdmin: t("settings.account.deleteAccount.lastAdmin")
        case .failed: t("settings.account.deleteAccount.failed")
        }
    }
}
