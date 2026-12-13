import CryptoKit
import Foundation
import ParchmentKit

/// Port of `web/src/lib/ask/openrouter-pkce.ts`: OpenRouter's OAuth PKCE pieces.
nonisolated enum OpenRouterPkce {
    static let authURL = URL(string: "https://openrouter.ai/auth")!
    static let exchangeURL = URL(string: "https://openrouter.ai/api/v1/auth/keys")!
    static let callbackPath = "/connect/openrouter"

    static func base64url(_ data: Data) -> String {
        data.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    static func randomToken(byteCount: Int = 32) -> String {
        var generator = SystemRandomNumberGenerator()
        return base64url(Data((0..<byteCount).map { _ in UInt8.random(in: .min ... .max, using: &generator) }))
    }

    static func codeChallenge(_ verifier: String) -> String {
        base64url(Data(SHA256.hash(data: Data(verifier.utf8))))
    }

    static func authorizeURL(callback: URL, challenge: String, state: String, keyLabel: String = "Parchment") -> URL {
        var components = URLComponents(url: authURL, resolvingAgainstBaseURL: false)!
        components.queryItems = [
            URLQueryItem(name: "callback_url", value: callback.absoluteString), URLQueryItem(name: "code_challenge", value: challenge),
            URLQueryItem(name: "code_challenge_method", value: "S256"), URLQueryItem(name: "state", value: state),
            URLQueryItem(name: "key_label", value: keyLabel),
        ]
        return components.url!
    }

    /// The code a callback carries, when its state is ours.
    static func code(from callback: URL, state: String) -> String? {
        let items = URLComponents(url: callback, resolvingAgainstBaseURL: false)?.queryItems ?? []
        guard items.first(where: { $0.name == "state" })?.value == state else { return nil }
        return items.first { $0.name == "code" }?.value.flatMap { $0.isEmpty ? nil : $0 }
    }
}
