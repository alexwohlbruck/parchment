import Foundation
import ParchmentKit

/// A route save as the queue holds it (`CreateRouteParams`): plain fields, sealed only when it replays, since the
/// envelopes name the id the server mints.
nonisolated struct RouteParams: Equatable, Sendable {
    var mode: String
    var scheme: CollectionScheme
    var metadata: CollectionMetadata
    var body: JSONValue

    init(mode: String, scheme: CollectionScheme, metadata: CollectionMetadata, body: JSONValue) {
        self.mode = mode
        self.scheme = scheme
        self.metadata = metadata
        self.body = body
    }

    init?(json: JSONValue) {
        guard let mode = json["mode"]?.stringValue, let body = json["body"], body.objectValue != nil else { return nil }
        self.mode = mode
        scheme = CollectionScheme(rawValue: json["scheme"]?.stringValue ?? "") ?? .serverKey
        metadata = CollectionMetadata(json: json)
        self.body = body
    }

    var json: JSONValue {
        var object: [String: JSONValue] = ["mode": .string(mode), "scheme": .string(scheme.rawValue), "isPublic": .bool(false), "body": body]
        for (key, value) in [("name", metadata.name), ("description", metadata.description), ("icon", metadata.icon),
                             ("iconPack", metadata.iconPack), ("iconColor", metadata.iconColor)] {
            if let value { object[key] = .string(value) }
        }
        return .object(object)
    }

    /// The row shown until the create replays: a shareable route's body and stat columns in the clear, a private
    /// one's body held opened in memory only.
    func local(id: String, now: String) -> SavedRoute {
        var row: [String: JSONValue] = ["id": .string(id), "mode": .string(mode), "scheme": .string(scheme.rawValue), "isPublic": .bool(false),
                                        "createdAt": .string(now), "updatedAt": .string(now)]
        if scheme == .serverKey {
            let stats = body["stats"]
            row["body"] = body
            for key in ["distance", "duration", "elevationGain", "elevationLoss"] { row[key] = stats?[key] ?? .null }
        }
        var route = SavedRoute(json: .object(row))!
        route.metadata = metadata
        if scheme == .userE2ee { route.openedBody = body.objectValue }
        return route
    }
}
