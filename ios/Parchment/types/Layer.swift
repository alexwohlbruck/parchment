import Foundation

/// A default layer template, as `GET /library/layers/defaults` sends it.
nonisolated struct LayerTemplate: Codable, Hashable, Sendable {
    var templateId: String
    var name: String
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
    var integrationId: String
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
}
