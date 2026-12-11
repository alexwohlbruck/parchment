import AuthenticationServices
import ParchmentKit
import UIKit

/// The server's `auth` endpoints, and the passkey ceremonies that feed them.
struct AuthService {
    var api: ApiClient = .shared

    func verifyEmail(_ email: String) async throws {
        try await api.post("auth/verify", body: ["email": email])
    }

    func signIn(email: String, code: String) async throws -> SignedIn {
        try await api.post("auth/sessions", body: ["method": "otp", "email": email, "token": code])
    }

    func currentUser() async throws -> User? {
        let current: CurrentSession? = try await api.getIfPresent("auth/sessions/current")
        return current?.user
    }

    func permissions() async throws -> [String] {
        let access: SessionAccess = try await api.get("auth/sessions/current/permissions")
        return access.permissions
    }

    /// Newest first, as the server orders them.
    func sessions() async throws -> [SessionSummary] {
        try await api.get("auth/sessions")
    }

    func deleteSession(id: String) async throws {
        try await api.delete("auth/sessions/\(id)")
    }

    func signOutOtherDevices(deviceId: String) async throws {
        try await api.delete("auth/sessions/others", body: ["deviceId": deviceId])
    }

    func passkeys() async throws -> [Passkey] {
        try await api.get("auth/passkeys")
    }

    func deletePasskey(id: String) async throws {
        try await api.delete("auth/passkeys/\(id)")
    }

    func picture(from url: URL) async throws -> UIImage? {
        let (data, _) = try await URLSession.shared.data(from: url)
        return UIImage(data: data)
    }

    /// The PRF extension rides along when the server asks for it; its output stays on the device and comes
    /// back beside the session, so one tap can also unlock the identity.
    func signInWithPasskey(using authorization: PasskeyAuthorization, autoFill: Bool = false) async throws -> (SignedIn, PrfAssertion) {
        let options: WebAuthn.RequestOptions = try await api.post("auth/passkeys/authenticate/options")
        let (credential, assertion) = try await assert(options, using: authorization, autoFill: autoFill)
        return (try await api.post("auth/passkeys/authenticate/verify", body: credential), assertion)
    }

    /// A PRF-only assertion, never verified by the server: `auth/passkeys/prf-assert/options` for any of the
    /// user's passkeys, or `auth/passkeys/:credentialId/prf-enroll/options` for one.
    func assertForPrf(credentialId: String? = nil, using authorization: PasskeyAuthorization) async throws -> PrfAssertion {
        let path = credentialId.map { "auth/passkeys/\($0)/prf-enroll/options" } ?? "auth/passkeys/prf-assert/options"
        let options: WebAuthn.RequestOptions = try await api.post(path)
        return try await assert(options, using: authorization).1
    }

    /// An assertion for options another endpoint issued, such as a reset's step-up; the caller sends it on.
    func assertion(_ options: WebAuthn.RequestOptions, using authorization: PasskeyAuthorization) async throws -> WebAuthn.AuthenticationCredential {
        try await assert(options, using: authorization).0
    }

    private func assert(_ options: WebAuthn.RequestOptions, using authorization: PasskeyAuthorization,
                        autoFill: Bool = false) async throws -> (WebAuthn.AuthenticationCredential, PrfAssertion) {
        let provider = try provider()
        guard let challenge = Base64URL.decode(options.challenge) else { throw PasskeyError.invalidOptions }

        let request = provider.createCredentialAssertionRequest(challenge: challenge)
        request.allowedCredentials = descriptors(options.allowCredentials)
        if let preference = options.userVerification {
            request.userVerificationPreference = .init(rawValue: preference)
        }
        if let salts = prfSalts(options.extensions) {
            request.prf = .inputValues(.init(saltInput1: salts.first, saltInput2: salts.second))
        }

        let result = try await authorization.perform(request, autoFill: autoFill)
        guard let assertion = result.credential as? ASAuthorizationPlatformPublicKeyCredentialAssertion else {
            throw PasskeyError.unsupportedCredential
        }
        let credential = WebAuthn.AuthenticationCredential(
            credentialID: assertion.credentialID,
            response: .init(
                clientDataJSON: Base64URL.encode(assertion.rawClientDataJSON),
                authenticatorData: Base64URL.encode(assertion.rawAuthenticatorData),
                signature: Base64URL.encode(assertion.signature),
                userHandle: Base64URL.encode(assertion.userID)
            )
        )
        let prfOutput = assertion.prf.map { $0.first.withUnsafeBytes { Data($0) } }
        return (credential, PrfAssertion(credentialId: Base64URL.encode(assertion.credentialID), prfOutput: prfOutput))
    }

    /// The PRF output, when the authenticator returned one at registration, comes back beside the passkey.
    func registerPasskey(using authorization: PasskeyAuthorization) async throws -> (Passkey, prfOutput: Data?) {
        let provider = try provider()
        let options: WebAuthn.CreationOptions = try await api.post("auth/passkeys/register/options")
        guard let challenge = Base64URL.decode(options.challenge),
              let userID = Base64URL.decode(options.user.id)
        else { throw PasskeyError.invalidOptions }

        let request = provider.createCredentialRegistrationRequest(challenge: challenge, name: options.user.name, userID: userID)
        request.displayName = options.user.displayName
        request.excludedCredentials = descriptors(options.excludeCredentials)
        if let preference = options.authenticatorSelection?.userVerification {
            request.userVerificationPreference = .init(rawValue: preference)
        }
        if let salts = prfSalts(options.extensions) {
            request.prf = .inputValues(.init(saltInput1: salts.first, saltInput2: salts.second))
        }

        let result = try await authorization.perform(request)
        guard let registration = result.credential as? ASAuthorizationPlatformPublicKeyCredentialRegistration,
              let attestation = registration.rawAttestationObject
        else { throw PasskeyError.unsupportedCredential }
        let credential = WebAuthn.RegistrationCredential(
            credentialID: registration.credentialID,
            response: .init(
                clientDataJSON: Base64URL.encode(registration.rawClientDataJSON),
                attestationObject: Base64URL.encode(attestation),
                transports: ["internal", "hybrid"]
            ),
            name: UIDevice.current.name
        )
        let passkey: Passkey = try await api.post("auth/passkeys/register/verify", body: credential)
        return (passkey, registration.prf?.first.map { $0.withUnsafeBytes { Data($0) } })
    }

    private func provider() throws -> ASAuthorizationPlatformPublicKeyCredentialProvider {
        guard let relyingParty = PasskeyDomain.relyingParty(for: api.baseURL) else { throw PasskeyError.invalidOptions }
        return ASAuthorizationPlatformPublicKeyCredentialProvider(relyingPartyIdentifier: relyingParty)
    }

    private func descriptors(_ credentials: [WebAuthn.CredentialDescriptor]?) -> [ASAuthorizationPlatformPublicKeyCredentialDescriptor] {
        (credentials ?? []).compactMap { Base64URL.decode($0.id) }.map {
            ASAuthorizationPlatformPublicKeyCredentialDescriptor(credentialID: $0)
        }
    }

    private func prfSalts(_ extensions: WebAuthn.Extensions?) -> (first: Data, second: Data?)? {
        guard let eval = extensions?.prf?.eval, let first = Base64URL.decode(eval.first) else { return nil }
        return (first, eval.second.flatMap(Base64URL.decode))
    }
}
