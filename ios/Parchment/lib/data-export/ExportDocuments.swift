import Foundation
import ParchmentKit

/// The web's lib/data-export/export-documents.ts: the records the app holds turned into the export's shapes, decrypted
/// fields kept, ciphertext, share tokens and credentials left out.
nonisolated enum ExportDocuments {
    /// Something this device couldn't decrypt: `locked` was left out, `nameLocked` was exported without its name, icon
    /// and description.
    struct Issue: Equatable, Sendable {
        enum Kind: String, Sendable { case collection, canvas, route }
        enum Reason: String, Sendable { case locked, nameLocked }

        var kind: Kind
        var id: String
        var reason: Reason

        var json: JSONValue { ["kind": .string(kind.rawValue), "id": .string(id), "reason": .string(reason.rawValue)] }
    }

    private static func optional(_ value: String?) -> JSONValue { value.map(JSONValue.string) ?? .null }

    private static func display(name: String?, description: String?, icon: String?, iconPack: String?, iconColor: String?) -> [String: JSONValue] {
        ["name": optional(name), "description": optional(description), "icon": optional(icon), "iconPack": optional(iconPack),
         "iconColor": optional(iconColor)]
    }

    private static func timestamps(_ row: [String: JSONValue]) -> [String: JSONValue] {
        ["createdAt": row["createdAt"] ?? .null, "updatedAt": row["updatedAt"] ?? .null, "archivedAt": row["archivedAt"] ?? .null]
    }

    /// A private collection's places live with it rather than as bookmarks.
    static func collection(_ collection: Collection, points: [DecryptedPoint]? = nil) -> JSONValue {
        let row = collection.row
        var out: [String: JSONValue] = [
            "id": .string(collection.id), "scheme": .string(collection.scheme.rawValue),
            "isPublic": row["isPublic"] ?? .bool(false), "resharingPolicy": row["resharingPolicy"] ?? .null,
        ]
        out.merge(display(name: collection.name, description: collection.description, icon: collection.icon,
                          iconPack: row["iconPack"]?.stringValue, iconColor: collection.iconColor)) { $1 }
        out.merge(timestamps(row)) { $1 }
        if collection.isPrivate { out["points"] = .array((points ?? []).map(point)) }
        return .object(out)
    }

    /// The web's `DecryptedPoint`, flat.
    static func point(_ point: DecryptedPoint) -> JSONValue {
        let p = point.point
        return [
            "id": .string(point.id), "externalIds": .object(p.externalIds), "name": .string(p.name), "address": optional(p.address),
            "lat": .number(p.lat), "lng": .number(p.lng), "icon": .string(p.icon), "iconPack": .string(p.iconPack),
            "iconColor": .string(p.iconColor), "frequentType": optional(p.frequentType), "createdAt": .string(point.createdAt),
            "updatedAt": .string(point.updatedAt.isEmpty ? point.createdAt : point.updatedAt),
        ]
    }

    /// A saved place; `collectionIds` is most recently filed first, kept to those in `collectionIds` when given.
    static func bookmark(_ bookmark: Bookmark, keeping collectionIds: Set<String>? = nil) -> JSONValue {
        var row = bookmark.row
        row["userId"] = nil
        let ids = bookmark.collectionIds.filter { collectionIds?.contains($0) ?? true }
        row["collectionIds"] = .array(ids.map(JSONValue.string))
        return .object(row)
    }

    static func canvas(_ canvas: SavedCanvas, body: [String: JSONValue]?) -> JSONValue {
        let row = canvas.row, metadata = canvas.metadata
        var out: [String: JSONValue] = [
            "id": .string(canvas.id), "scheme": .string(canvas.scheme.rawValue), "isPublic": row["isPublic"] ?? .bool(false),
            "body": body.map(JSONValue.object) ?? .null,
        ]
        out.merge(display(name: metadata.name, description: metadata.description, icon: metadata.icon,
                          iconPack: row["iconPack"]?.stringValue, iconColor: metadata.iconColor)) { $1 }
        out.merge(timestamps(row)) { $1 }
        return .object(out)
    }

    static func route(_ route: SavedRoute, body: [String: JSONValue]) -> JSONValue {
        let row = route.row, metadata = route.metadata
        var out: [String: JSONValue] = [
            "id": .string(route.id), "scheme": .string(route.scheme.rawValue), "mode": .string(route.mode),
            "isPublic": row["isPublic"] ?? .bool(false), "body": .object(body),
        ]
        out.merge(display(name: metadata.name ?? row["name"]?.stringValue, description: metadata.description ?? row["description"]?.stringValue,
                          icon: metadata.icon ?? row["icon"]?.stringValue, iconPack: metadata.iconPack ?? row["iconPack"]?.stringValue,
                          iconColor: metadata.iconColor ?? row["iconColor"]?.stringValue)) { $1 }
        out.merge(timestamps(row)) { $1 }
        return .object(out)
    }

    /// Needs the user's own key to read: an end-to-end encrypted record, or one with a sealed name.
    static func isPrivate(scheme: String?, metadataEncrypted: String?) -> Bool {
        scheme == CollectionScheme.userE2ee.rawValue || metadataEncrypted != nil
    }

    static func isNameLocked(metadataEncrypted: String?, name: String?) -> Bool {
        metadataEncrypted != nil && name == nil
    }

    private static let credentialKey = try! NSRegularExpression(
        pattern: "secret|token|password|passphrase|api.?key|credential|private.?key|auth", options: .caseInsensitive)

    static func isCredential(_ key: String) -> Bool {
        credentialKey.firstMatch(in: key, range: NSRange(key.startIndex..., in: key)) != nil
    }

    /// A config with every credential-like field removed, however deep.
    static func withoutCredentials(_ value: JSONValue) -> JSONValue {
        switch value {
        case .array(let items): .array(items.map(withoutCredentials))
        case .object(let fields): .object(fields.filter { !isCredential($0.key) }.mapValues(withoutCredentials))
        default: value
        }
    }

    /// A configured integration, its config opened when it is sealed (`config` from the caller).
    static func integration(_ record: ConfiguredIntegration, config: [String: JSONValue]?) -> JSONValue {
        [
            "id": optional(record.id), "integrationId": .string(record.integrationId), "scheme": optional(record.scheme),
            "config": withoutCredentials(.object(config ?? record.config ?? [:])),
            "capabilities": .array((record.capabilities ?? []).map { ["id": .string($0.id), "active": .bool($0.active ?? false)] }),
        ]
    }

    static func account(_ user: User) -> JSONValue {
        [
            "id": .string(user.id), "email": .string(user.email), "firstName": optional(user.firstName),
            "lastName": optional(user.lastName), "alias": optional(user.alias), "picture": optional(user.picture),
        ]
    }
}
