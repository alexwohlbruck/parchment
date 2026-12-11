import Foundation
import ParchmentKit

/// A canvas (`server/src/schema/canvases.schema.ts`), kept as the raw row. A shareable canvas carries its display fields
/// and body in plain text; a private one only envelopes, which `CanvasEnvelope.hydrate` opens into `opened`.
nonisolated struct SavedCanvas: Identifiable, Equatable, Sendable {
    var row: [String: JSONValue]
    /// A private canvas's opened metadata and body; memory only.
    var opened: (metadata: CanvasMetadata, body: [String: JSONValue])?
    /// The envelopes wouldn't open on this device.
    var undecryptable = false

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil else { return nil }
        self.row = row
    }

    static func == (a: SavedCanvas, b: SavedCanvas) -> Bool {
        a.row == b.row && a.undecryptable == b.undecryptable && a.opened?.metadata == b.opened?.metadata && a.opened?.body == b.opened?.body
    }

    var id: String { row["id"]?.stringValue ?? "" }
    var scheme: CollectionScheme { CollectionScheme(rawValue: row["scheme"]?.stringValue ?? "") ?? .serverKey }
    var isPrivate: Bool { scheme == .userE2ee }
    var metadataEncrypted: String? { row["metadataEncrypted"]?.stringValue }
    var bodyEncrypted: String? { row["bodyEncrypted"]?.stringValue }
    var archivedAt: String? { row["archivedAt"]?.stringValue }
    var updatedAt: String { row["updatedAt"]?.stringValue ?? "" }
    var isArchived: Bool { archivedAt != nil }

    var metadata: CanvasMetadata {
        opened?.metadata ?? CanvasMetadata(name: row["name"]?.stringValue, description: row["description"]?.stringValue,
                                           icon: row["icon"]?.stringValue, iconColor: row["iconColor"]?.stringValue)
    }

    var body: [String: JSONValue] { opened?.body ?? row["body"]?.objectValue ?? CanvasEnvelope.emptyBody }
    var json: JSONValue { .object(row) }
}

/// What a canvas seals or sends as its display fields.
nonisolated struct CanvasMetadata: Equatable, Sendable {
    var name: String?
    var description: String?
    var icon: String?
    var iconColor: String?

    init(name: String?, description: String? = nil, icon: String? = nil, iconColor: String? = nil) {
        self.name = name
        self.description = description
        self.icon = icon
        self.iconColor = iconColor
    }

    init(json: JSONValue) {
        self.init(name: json["name"]?.stringValue, description: json["description"]?.stringValue, icon: json["icon"]?.stringValue,
                  iconColor: json["iconColor"]?.stringValue)
    }

    /// As `JSON.stringify` writes it: absent fields left out, an empty description too.
    var plaintext: String {
        JSONText.object([("name", name.map(JSONValue.string)), ("description", description?.nilIfEmpty.map(JSONValue.string)),
                         ("icon", icon.map(JSONValue.string)), ("iconColor", iconColor.map(JSONValue.string))])
    }
}
