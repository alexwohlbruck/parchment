import ParchmentKit
import SwiftUI

/// *Use email* (31j): the address in the system's input sheet, then the code it was sent.
struct EmailSignInView: View {
    @State private var store = EmailSignInStore()
    @State private var email = ""
    @State private var code = ""

    var body: some View {
        List {
            switch store.step {
            case .email:
                TextField(t("watch.signIn.emailLabel"), text: $email)
                    .textContentType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit { Task { await store.requestCode(email) } }
            case .code(let address):
                Text(t("watch.signIn.emailSent", ["email": address]))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                TextField(t("watch.signIn.codeLabel"), text: $code)
                    .textContentType(.oneTimeCode)
                    .onSubmit { Task { await store.verify(code) } }
            }
            if store.busy {
                ProgressView()
                    .frame(maxWidth: .infinity)
            } else if let problem = store.problem {
                Text(message(problem))
                    .foregroundStyle(.secondary)
            }
        }
        .navigationTitle(t("watch.signIn.useEmail"))
        .onChange(of: store.step) { _, step in
            code = ""
            #if DEBUG
            if case .code = step, let typed = LaunchFixture.typed("code") {
                Task {
                    try? await Task.sleep(for: .seconds(3))
                    await store.verify(typed)
                }
            }
            #endif
        }
        #if DEBUG
        .task {
            guard let typed = LaunchFixture.typed("email") else { return }
            try? await Task.sleep(for: .seconds(3))
            email = typed
            await store.requestCode(typed)
        }
        #endif
    }

    private func message(_ problem: EmailSignInStore.Problem) -> String {
        switch problem {
        case .noAccount: t("watch.signIn.noAccount")
        case .wrongCode: t("watch.signIn.wrongCode")
        case .failed: t("watch.link.failed")
        }
    }
}
