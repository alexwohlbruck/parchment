import Foundation
import ParchmentKit

/// A collection as the server sends it (`CollectionForUser`, plus `role` when shared), kept as the raw row so
/// fields the app doesn't read survive a round trip. `locked` is the client's: a private collection whose
/// metadata won't open on this device.
nonisolated struct Collection: Identifiable, Equatable, Sendable {
    var row: [String: JSONValue]
    var locked = false

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil else { return nil }
        self.row = row
    }

    var id: String { row["id"]?.stringValue ?? "" }
    var userId: String? { row["userId"]?.stringValue }
    var scheme: CollectionScheme { CollectionScheme(rawValue: row["scheme"]?.stringValue ?? "") ?? .serverKey }
    var isPrivate: Bool { scheme == .userE2ee }
    var name: String? { row["name"]?.stringValue }
    var description: String? { row["description"]?.stringValue }
    var icon: String? { row["icon"]?.stringValue }
    var iconPack: IconPack { row["iconPack"]?.stringValue.flatMap(IconPack.init) ?? .lucide }
    var iconColor: String? { row["iconColor"]?.stringValue }
    var metadataEncrypted: String? { row["metadataEncrypted"]?.stringValue }
    var metadataKeyVersion: Int { row["metadataKeyVersion"]?.numberValue.map(Int.init) ?? 1 }
    var role: String? { row["role"]?.stringValue }
    var archivedAt: String? { row["archivedAt"]?.stringValue }
    var createdAt: String { row["createdAt"]?.stringValue ?? "" }
    var updatedAt: String { row["updatedAt"]?.stringValue ?? "" }
    var isArchived: Bool { archivedAt != nil }
    var isMine: Bool { role == nil || role == "owner" }

    /// Owners and editors can change what is in a collection; viewers only read (`canWriteCollection`).
    var canWrite: Bool { role == nil || role == "owner" || role == "editor" }

    subscript(key: String) -> JSONValue? {
        get { row[key] }
        set { row[key] = newValue }
    }

    var json: JSONValue { .object(row) }
}

nonisolated enum CollectionScheme: String, Sendable {
    case serverKey = "server-key"
    case userE2ee = "user-e2ee"
}

/// The display fields a private collection seals (`DisplayMetadata`).
nonisolated struct CollectionMetadata: Equatable, Sendable {
    var name: String?
    var description: String?
    var icon: String?
    var iconPack: String?
    var iconColor: String?

    init(name: String? = nil, description: String? = nil, icon: String? = nil, iconPack: String? = nil, iconColor: String? = nil) {
        self.name = name
        self.description = description
        self.icon = icon
        self.iconPack = iconPack
        self.iconColor = iconColor
    }

    init(json: JSONValue) {
        name = json["name"]?.stringValue
        description = json["description"]?.stringValue
        icon = json["icon"]?.stringValue
        iconPack = json["iconPack"]?.stringValue
        iconColor = json["iconColor"]?.stringValue
    }

    /// As the web's `JSON.stringify` writes it, fields absent rather than null.
    var plaintext: String {
        JSONText.object([
            ("name", name.map(JSONValue.string)), ("description", description.map(JSONValue.string)),
            ("icon", icon.map(JSONValue.string)), ("iconPack", iconPack.map(JSONValue.string)),
            ("iconColor", iconColor.map(JSONValue.string)),
        ])
    }

    var fields: [String: JSONValue] {
        var out: [String: JSONValue] = [:]
        if let name { out["name"] = .string(name) }
        if let description { out["description"] = .string(description) }
        if let icon { out["icon"] = .string(icon) }
        if let iconPack { out["iconPack"] = .string(iconPack) }
        if let iconColor { out["iconColor"] = .string(iconColor) }
        return out
    }
}

nonisolated enum FrequentType: String, CaseIterable, Sendable {
    case home, work, school, custom
}

/// A saved place (`BookmarkWithCollections`), kept as the raw row. A private collection's point takes the same
/// shape (`pointAsBookmark`), so one row and one map layer serve both.
nonisolated struct Bookmark: Identifiable, Equatable, Sendable {
    var row: [String: JSONValue]

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil else { return nil }
        self.row = row
    }

    var id: String { row["id"]?.stringValue ?? "" }
    var externalIds: [String: String] { (row["externalIds"]?.objectValue ?? [:]).compactMapValues(\.stringValue) }
    var name: String { row["name"]?.stringValue ?? "" }
    var address: String? { row["address"]?.stringValue }
    var lat: Double? { row["lat"]?.numberValue }
    var lng: Double? { row["lng"]?.numberValue }
    var icon: String { row["icon"]?.stringValue ?? "map-pin" }
    var iconPack: IconPack { row["iconPack"]?.stringValue.flatMap(IconPack.init) ?? .lucide }
    var iconColor: String { row["iconColor"]?.stringValue ?? "#F43F5E" }
    var frequentType: FrequentType? { row["frequentType"]?.stringValue.flatMap(FrequentType.init) }
    /// Most recently added first; the map styles a place after the first visible one.
    var collectionIds: [String] { row["collectionIds"]?.stringArrayValue ?? [] }
    var createdAt: String { row["createdAt"]?.stringValue ?? "" }
    var updatedAt: String { row["updatedAt"]?.stringValue ?? "" }

    var coordinates: Coordinates? {
        guard let lat, let lng, lat.isFinite, lng.isFinite else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }

    subscript(key: String) -> JSONValue? {
        get { row[key] }
        set { row[key] = newValue }
    }

    var json: JSONValue { .object(row) }
}

/// A private collection's place, opened (`DecryptedPoint`). Memory only.
nonisolated struct DecryptedPoint: Identifiable, Equatable, Sendable {
    var id: String
    var collectionId: String
    var point: CollectionPoint
    var createdAt: String
    var updatedAt: String

    /// Shaped like a bookmark row for the shared list and map (`pointAsBookmark`).
    func asBookmark(ownerUserId: String) -> Bookmark {
        var row: [String: JSONValue] = [
            "id": .string(id), "externalIds": .object(point.externalIds), "name": .string(point.name),
            "lat": .number(point.lat), "lng": .number(point.lng), "icon": .string(point.icon),
            "iconPack": .string(point.iconPack), "iconColor": .string(point.iconColor), "userId": .string(ownerUserId),
            "createdAt": .string(createdAt), "updatedAt": .string(updatedAt.isEmpty ? createdAt : updatedAt),
            "collectionIds": .array([.string(collectionId)]),
        ]
        if let address = point.address { row["address"] = .string(address) }
        if let frequent = point.frequentType { row["frequentType"] = .string(frequent) }
        return Bookmark(json: .object(row))!
    }
}
