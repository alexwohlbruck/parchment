import Foundation
import ParchmentKit

/// `signFederationEnvelope` in `identity.service.ts`: a v2 envelope signed with the user's own key, of which only the
/// signature, nonce and timestamp are sent; the server rebuilds the rest.
nonisolated struct FederationEnvelope: Equatable, Sendable {
    enum MessageType: String, Sendable {
        case invite = "FRIEND_INVITE"
        case accept = "FRIEND_ACCEPT"
        case reject = "FRIEND_REJECT"
        case revoke = "RELATIONSHIP_REVOKE"
    }

    var signature: String
    var nonce: String
    var timestamp: String

    static func signable(_ type: MessageType, from: String, to: String, nonce: String, timestamp: String,
                         payload: [String: JSONValue] = [:]) throws -> String {
        try CanonicalJSON.clientSignableV2(protocolVersion: 2, messageType: type.rawValue, messageVersion: 1, from: from, to: to,
                                           nonce: nonce, timestamp: timestamp, payload: payload)
    }

    static func sign(_ type: MessageType, from: String, to: String, signingPrivateKey: Data, payload: [String: JSONValue] = [:],
                     now: Date = .now, random: RandomSource = SystemRandom()) throws -> FederationEnvelope {
        let nonce = random.bytes(16).base64EncodedString(), timestamp = ISODate.format(now)
        let message = try signable(type, from: from, to: to, nonce: nonce, timestamp: timestamp, payload: payload)
        return FederationEnvelope(signature: try Signing.sign(message, privateKey: signingPrivateKey), nonce: nonce, timestamp: timestamp)
    }

    var body: [String: String] { ["signature": signature, "nonce": nonce, "timestamp": timestamp] }
}
