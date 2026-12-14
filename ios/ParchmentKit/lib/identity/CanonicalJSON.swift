import Foundation

/// Port of the server's `canonical-json.ts` (RFC 8785 as the web implements it). Swift strings can't hold
/// lone surrogates, so that rejection can't arise here.
public nonisolated enum CanonicalJSON {
    public enum Error: Swift.Error, Equatable {
        case integerLikeKey(String)
        case nonFiniteNumber
        case typeKey
    }

    public static func string(_ value: JSONValue) throws -> String {
        try check(value)
        return JSONText.string(value)
    }

    /// The v2 federation signable: every envelope field except the signature.
    public static func clientSignableV2(protocolVersion: Int, messageType: String, messageVersion: Int, from: String, to: String,
                                 nonce: String, timestamp: String, payload: [String: JSONValue]) throws -> String {
        try string(.object([
            "protocol_version": .number(Double(protocolVersion)),
            "message_type": .string(messageType),
            "message_version": .number(Double(messageVersion)),
            "from": .string(from),
            "to": .string(to),
            "nonce": .string(nonce),
            "timestamp": .string(timestamp),
            "payload": .object(payload),
        ]))
    }

    private static func check(_ value: JSONValue) throws {
        switch value {
        case .number(let number) where !number.isFinite: throw Error.nonFiniteNumber
        case .array(let items): try items.forEach(check)
        case .object(let fields):
            for (key, field) in fields {
                if key.wholeMatch(of: /0|[1-9][0-9]*/) != nil { throw Error.integerLikeKey(key) }
                try check(field)
            }
        default: break
        }
    }
}
