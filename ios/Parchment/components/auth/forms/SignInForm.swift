import ParchmentKit
import SwiftUI

/// The email step: server, email, and passkey sign-in.
struct SignInForm: View {
    var onCodeSent: (String) -> Void

    @State private var email = ""
    @State private var emailEdited = false
    @State private var sending = false
    @State private var awaitingPasskey = false
    @State private var error: String?
    @State private var choosingServer = false
    @State private var passkeys = PasskeyAuthorization()
    @FocusState private var emailFocused: Bool

    private let auth = AuthStore.shared
    private let servers = ServerStore.shared

    private var emailValid: Bool { EmailAddress.isValid(email) }
    private var passkeysAvailable: Bool { PasskeyDomain.relyingParty(for: servers.selected) != nil }

    var body: some View {
        VStack(spacing: 16) {
            fields

            if emailEdited, !email.isEmpty, !emailValid {
                message(Text("auth.signIn.invalidEmail"))
            }

            Button(action: sendCode) {
                ZStack {
                    Text("auth.signIn.sendCode").opacity(sending ? 0 : 1)
                    if sending { ProgressView() }
                }
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .disabled(!emailValid || sending)

            if passkeysAvailable {
                divider

                Button(action: signInWithPasskey) {
                    ZStack {
                        Label("auth.signIn.signInWithPasskey", systemImage: "person.badge.key")
                            .opacity(awaitingPasskey ? 0 : 1)
                        if awaitingPasskey { ProgressView() }
                    }
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .disabled(awaitingPasskey)
            }

            if let error {
                message(Text(error))
            }
        }
        .controlSize(.large)
        .sheet(isPresented: $choosingServer) {
            ServerPicker()
        }
        .task(id: servers.selected) {
            servers.checkStatus(of: servers.selected)
            await offerPasskeyAutoFill()
        }
        .onDisappear { passkeys.cancel() }
        .onAppear {
            #if DEBUG
            choosingServer = LaunchOptions.route == "signin-servers"
            #endif
        }
    }

    private var fields: some View {
        VStack(spacing: 0) {
            Button { choosingServer = true } label: {
                HStack(spacing: 8) {
                    Text("auth.signIn.server")
                    Spacer(minLength: 12)
                    ServerStatusDot(status: servers.statuses[servers.selected])
                    Text(ServerURL.display(servers.selected))
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                        .truncationMode(.middle)
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.tertiary)
                }
                .padding(.horizontal, 16)
                .frame(minHeight: 50)
                .contentShape(.rect)
            }
            .buttonStyle(.plain)

            Divider().padding(.leading, 16)

            TextField(text: $email, prompt: Text(verbatim: t("auth.signIn.emailPlaceholder"))) {
                Text("auth.signIn.email")
            }
                .textContentType(.username)
                .keyboardType(.emailAddress)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.send)
                .focused($emailFocused)
                .onSubmit { if emailValid { sendCode() } else { emailEdited = true } }
                .onChange(of: emailFocused) { _, focused in if !focused { emailEdited = true } }
                .onChange(of: email) { error = nil }
                .padding(.horizontal, 16)
                .frame(minHeight: 50)
        }
        .background(.fill.quaternary, in: .rect(cornerRadius: 16, style: .continuous))
    }

    private var divider: some View {
        HStack(spacing: 12) {
            VStack { Divider() }
            Text("auth.signIn.or")
                .font(.footnote)
                .foregroundStyle(.secondary)
            VStack { Divider() }
        }
    }

    private func message(_ text: Text) -> some View {
        text
            .font(.footnote)
            .foregroundStyle(.red)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
    }

    private func sendCode() {
        let address = email.trimmingCharacters(in: .whitespacesAndNewlines)
        sending = true
        error = nil
        Task {
            defer { sending = false }
            do {
                try await auth.requestCode(for: address)
                onCodeSent(address)
            } catch {
                self.error = ErrorMessage.describe(error)
            }
        }
    }

    private func signInWithPasskey() {
        awaitingPasskey = true
        error = nil
        Task {
            defer { awaitingPasskey = false }
            do {
                try await auth.signInWithPasskey(using: passkeys)
            } catch PasskeyError.cancelled {
                await offerPasskeyAutoFill()
            } catch {
                self.error = String(localized: "auth.passkey.signInFailed")
                await offerPasskeyAutoFill()
            }
        }
    }

    /// Offers saved passkeys in the email field's suggestions. Failures stay quiet, as on the web.
    private func offerPasskeyAutoFill() async {
        guard passkeysAvailable else { return passkeys.cancel() }
        try? await auth.signInWithPasskey(using: passkeys, autoFill: true)
    }
}
