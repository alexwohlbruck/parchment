import Foundation
import ParchmentKit

/// A default layer template, as `GET /library/layers/defaults` sends it.
nonisolated struct LayerTemplate: Codable, Hashable, Sendable {
    var templateId: String
    var name: String
    var description: String?
    var type: String?
    var icon: String?
    var showInLayerSelector: Bool?
    var visible: Bool?
    var order: Double?
    var groupId: String?
    var isSubLayer: Bool?
    var integrationId: String?
    var installedByDefault: Bool?
    var configuration: JSONValue?
}

/// A default layer group template.
nonisolated struct LayerGroupTemplate: Codable, Hashable, Sendable {
    var templateId: String
    var name: String
    var description: String?
    var icon: String?
    var showInLayerSelector: Bool?
    var visible: Bool?
    var order: Double?
    var parentGroupId: String?
    var integrationId: String?
    var installedByDefault: Bool?
    /// The basemap's own layers this group switches with itself, named as a key of `layer-groups.json`.
    var basemapGroup: String?
}

nonisolated struct DefaultTemplates: Codable, Hashable, Sendable {
    var layers: [LayerTemplate]
    var groups: [LayerGroupTemplate]
}

/// The user's sidecar row for a default template; nil keeps the template's value.
nonisolated struct DefaultStateRow: Codable, Hashable, Sendable {
    enum Kind: String, Codable, Sendable {
        case layer, group
    }

    var templateId: String
    var type: Kind
    var hidden: Bool?
    var visible: Bool?
    var order: Double?
    var enabled: Bool?
    var showInLayerSelector: Bool?
    var groupId: String?
    var parentGroupId: String?
    var archivedAt: String?
}

/// An integration configured on the server, from the public `GET /integrations/configured`.
nonisolated struct ConfiguredIntegration: Codable, Hashable, Sendable {
    struct Capability: Codable, Hashable, Sendable {
        var id: String
        var active: Bool?
    }

    var integrationId: String
    /// The integration's public fields, such as Mapillary's client `accessToken`.
    var config: [String: JSONValue]?
    var scheme: String?
    var capabilities: [Capability]?
    /// A `user-e2ee` record's config, sealed under the personal key as the blob `integration-config:<id>`.
    var encryptedConfig: String?
    var id: String? = nil
    /// Set on a user's own record; nil at the system scope.
    var userId: String? = nil
    var updatedAt: String? = nil

    func isActive(_ capability: String) -> Bool {
        capabilities?.first { $0.id == capability }?.active ?? false
    }
}

/// The layer type values from the server's `LayerType`.
nonisolated enum LayerKind {
    static let imagery = "imagery"
}

/// A layer with the user's state applied, as the web's `Layer`.
nonisolated struct Layer: Identifiable, Hashable, Sendable {
    var id: String
    var name: String
    var type: String
    var icon: String?
    var showInLayerSelector: Bool
    var visible: Bool
    var order: Double
    var groupId: String?
    var isSubLayer: Bool
    var integrationId: String?
    var archivedAt: String?
    var configuration: JSONValue?
    /// The user's own layer, not a template (`origin: 'custom'`).
    var isCustom = false
    /// The engines it draws on; empty means every engine.
    var engines: [String] = []
}

/// A layer group with the user's state applied, as the web's `LayerGroup`.
nonisolated struct LayerGroup: Identifiable, Hashable, Sendable {
    var id: String
    var name: String
    var icon: String?
    var showInLayerSelector: Bool
    var visible: Bool
    var order: Double
    var parentGroupId: String?
    var integrationId: String?
    var archivedAt: String?
    var basemapGroup: String?
    var isCustom = false
}

/// A layer the user owns (`GET /library/layers`), kept as the raw row so Undo can make it again with every field.
nonisolated struct UserLayer: Identifiable, Hashable, Sendable {
    var row: [String: JSONValue]

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil else { return nil }
        self.row = row
    }

    var id: String { row["id"]?.stringValue ?? "" }
    var json: JSONValue { .object(row) }

    var layer: Layer {
        Layer(id: id, name: row["name"]?.stringValue ?? "", type: row["type"]?.stringValue ?? "custom", icon: row["icon"]?.stringValue,
              showInLayerSelector: row["showInLayerSelector"]?.boolValue ?? true, visible: row["visible"]?.boolValue ?? true,
              order: row["order"]?.numberValue ?? 0, groupId: row["groupId"]?.stringValue, isSubLayer: row["isSubLayer"]?.boolValue ?? false,
              integrationId: row["integrationId"]?.stringValue, archivedAt: row["archivedAt"]?.stringValue,
              configuration: row["configuration"], isCustom: true,
              engines: (row["engine"]?.arrayValue ?? []).compactMap(\.stringValue))
    }

    /// Its own fields without its identity, to make it again (`newLayerOf`).
    var fields: [String: JSONValue] {
        row.filter { !["id", "userId", "createdAt", "updatedAt", "archivedAt"].contains($0.key) }
    }
}

/// A layer group the user owns (`GET /library/layers/groups`).
nonisolated struct UserLayerGroup: Identifiable, Hashable, Sendable {
    var row: [String: JSONValue]

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil else { return nil }
        self.row = row
    }

    var id: String { row["id"]?.stringValue ?? "" }
    var json: JSONValue { .object(row) }

    var group: LayerGroup {
        LayerGroup(id: id, name: row["name"]?.stringValue ?? "", icon: row["icon"]?.stringValue,
                   showInLayerSelector: row["showInLayerSelector"]?.boolValue ?? true, visible: row["visible"]?.boolValue ?? true,
                   order: row["order"]?.numberValue ?? 0, parentGroupId: row["parentGroupId"]?.stringValue,
                   integrationId: row["integrationId"]?.stringValue, archivedAt: row["archivedAt"]?.stringValue, isCustom: true)
    }
}
