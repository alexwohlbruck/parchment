import Foundation
import ParchmentKit

/// The tagging schema's field, as `GET /osm/presets/:id` sends it (`FieldDefinition` in `lib/osm/osm-presets.ts`).
nonisolated struct FieldDefinition: Codable, Hashable, Sendable {
    struct Option: Hashable, Sendable {
        var value: String
        var label: String
    }

    var id: String
    var key: String
    var keys: [String]?
    var type: String
    var label: String
    var placeholder: String?
    var options: [String: JSONValue]?
    var primary: Bool?

    init(id: String, key: String? = nil, keys: [String]? = nil, type: String = "text", label: String? = nil,
         placeholder: String? = nil, options: [String: JSONValue]? = nil, primary: Bool? = true) {
        self.id = id
        self.key = key ?? id
        self.keys = keys
        self.type = type
        self.label = label ?? id
        self.placeholder = placeholder
        self.options = options
        self.primary = primary
    }

    /// The options in the server's order is lost to JSON objects in Swift, so they sort by label.
    var optionList: [Option] {
        (options ?? [:]).compactMap { value, label in
            let text = label.stringValue ?? label["title"]?.stringValue
            return text.map { Option(value: value, label: $0) }
        }
        .sorted { $0.label.localizedCaseInsensitiveCompare($1.label) == .orderedAscending }
    }
}

/// A preset in the picker, with the app's resolved POI icon (`PresetSummary`).
nonisolated struct PresetSummary: Codable, Hashable, Sendable, Identifiable {
    var id: String
    var name: String
    var iconName: String?
    var iconPack: String?
    var iconCategory: String?
    var tags: [String: String]
    var addTags: [String: String]?
}

/// A preset with its editable fields (`EditablePreset`).
nonisolated struct EditablePreset: Codable, Hashable, Sendable, Identifiable {
    var id: String
    var name: String
    var iconName: String?
    var iconPack: String?
    var iconCategory: String?
    var tags: [String: String]
    var addTags: [String: String]?
    var fields: [FieldDefinition]

    var summary: PresetSummary {
        PresetSummary(id: id, name: name, iconName: iconName, iconPack: iconPack, iconCategory: iconCategory, tags: tags, addTags: addTags)
    }
}

/// A chain in the Name Suggestion Index (`NsiBrand`).
nonisolated struct NsiBrand: Codable, Hashable, Sendable {
    var id: String
    var name: String
    var tags: [String: String]
    var wikidata: String?
    var logoUrl: String?
}

nonisolated struct BrandChoice: Codable, Hashable, Sendable {
    var brand: NsiBrand
    var preset: PresetSummary
}

nonisolated struct PresetSearchResults: Codable, Sendable {
    var results: [PresetSummary]
    var brands: [BrandChoice]
}

/// `OsmLiveElement`: the element as OpenStreetMap has it now.
nonisolated struct OsmLiveElement: Codable, Hashable, Sendable {
    var type: String
    var id: Int
    var version: Int
    var lat: Double?
    var lon: Double?
    var tags: [String: String]
}

nonisolated struct OsmElementResponse: Codable, Sendable {
    var element: OsmLiveElement
    var preset: EditablePreset?
}

nonisolated struct DuplicateCandidate: Codable, Hashable, Sendable {
    var osm: String
    var name: String?
    var placeType: String?
    var lat: Double
    var lng: Double
    var distanceM: Double
}

nonisolated struct OsmServerConfig: Codable, Hashable, Sendable {
    var server: String
    var serverUrl: String

    /// The host to name in the sandbox notice; nil on production.
    var sandboxHost: String? {
        server == "production" ? nil : serverUrl.replacingOccurrences(of: #"^https?://"#, with: "", options: .regularExpression)
    }
}

/// `SubmitEditInput`.
nonisolated struct SubmitEditInput: Encodable, Sendable {
    struct Element: Encodable, Sendable {
        var type: String
        var id: Int?
        var version: Int?
        var lat: Double?
        var lon: Double?
        var tags: [String: String]
    }

    var comment: String
    var action: String
    var element: Element
    var webPlaceId: String?
}

nonisolated struct SubmitEditResult: Codable, Sendable {
    var changesetId: Int
    var osmType: String
    var osmId: Int
    var version: Int
}

/// A pending quick edit (`OsmEdit` row); only its tags are read.
nonisolated struct OsmEdit: Codable, Sendable {
    var tags: [String: String]
}

nonisolated struct TagChange: Codable, Hashable, Sendable {
    var key: String
    var from: String?
    var to: String?
}

/// Suggested updates to a feature's tags, and the chain they come from (`TagUpgrade`).
nonisolated struct TagUpgrade: Codable, Hashable, Sendable {
    var changes: [TagChange]
    var brand: NsiBrand?
}
