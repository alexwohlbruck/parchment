import Foundation

/// The WebAuthn JSON shapes the server's `@simplewebauthn` endpoints send and expect.
enum WebAuthn {
    nonisolated struct CredentialDescriptor: Decodable, Sendable {
        let id: String
    }

    nonisolated struct PrfInput: Decodable, Sendable {
        struct Eval: Decodable, Sendable {
            let first: String
            let second: String?
        }
        let eval: Eval?
    }

    nonisolated struct Extensions: Decodable, Sendable {
        let prf: PrfInput?
    }

    nonisolated struct RequestOptions: Decodable, Sendable {
        let challenge: String
        let allowCredentials: [CredentialDescriptor]?
        let userVerification: String?
        let extensions: Extensions?
    }

    nonisolated struct CreationOptions: Decodable, Sendable {
        struct User: Decodable, Sendable {
            let id: String
            let name: String
            let displayName: String?
        }
        struct AuthenticatorSelection: Decodable, Sendable {
            let userVerification: String?
        }
        let challenge: String
        let user: User
        let excludeCredentials: [CredentialDescriptor]?
        let authenticatorSelection: AuthenticatorSelection?
        let extensions: Extensions?
    }

    /// Always empty: PRF outputs stay on the device and never reach the server.
    nonisolated struct ClientExtensionResults: Encodable, Sendable {}

    nonisolated struct AssertionResponse: Encodable, Sendable {
        let clientDataJSON: String
        let authenticatorData: String
        let signature: String
        let userHandle: String
    }

    nonisolated struct AttestationResponse: Encodable, Sendable {
        let clientDataJSON: String
        let attestationObject: String
        let transports: [String]
    }

    nonisolated struct Credential<Response: Encodable & Sendable>: Encodable, Sendable {
        let id: String
        let rawId: String
        let response: Response
        let type = "public-key"
        let clientExtensionResults = ClientExtensionResults()
        let authenticatorAttachment = "platform"
        /// Registration only. Empty lets the server name the passkey after its provider.
        var name: String?

        init(credentialID: Data, response: Response, name: String? = nil) {
            id = Base64URL.encode(credentialID)
            rawId = id
            self.response = response
            self.name = name
        }
    }

    typealias AuthenticationCredential = Credential<AssertionResponse>
    typealias RegistrationCredential = Credential<AttestationResponse>
}

/// What a passkey assertion gave the identity: which credential, and its PRF output if the authenticator
/// returned one. The output never reaches the server.
nonisolated struct PrfAssertion: Equatable, Sendable {
    var credentialId: String
    var prfOutput: Data?
}

enum Base64URL {
    nonisolated static func encode(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    nonisolated static func decode(_ text: String) -> Data? {
        var base64 = text
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        base64 += String(repeating: "=", count: (4 - base64.count % 4) % 4)
        return Data(base64Encoded: base64)
    }
}
