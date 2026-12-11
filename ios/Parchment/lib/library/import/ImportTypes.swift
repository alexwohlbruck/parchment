import Foundation
import ParchmentKit

/// The web's lib/library/import/import.types.ts and the server's `library-import.types.ts`.

/// One saved place as another app exported it. A `pin` is a dropped pin: a spot on the map rather than a place.
nonisolated struct ImportEntry: Equatable, Sendable {
    var key: String
    var name: String
    var lat: Double?
    var lng: Double?
    var address: String?
    /// Google's customer id for the place, the decimal `cid` in its Maps links.
    var googleCid: String?
    var note: String?
    var pin = false

    /// The `ImportCandidate` the server resolves.
    var candidate: JSONValue {
        var out: [String: JSONValue] = ["key": .string(key), "name": .string(name)]
        if let lat { out["lat"] = .number(lat) }
        if let lng { out["lng"] = .number(lng) }
        if let address { out["address"] = .string(address) }
        if let googleCid { out["googleCid"] = .string(googleCid) }
        return .object(out)
    }
}

/// A list from another app, which becomes one collection. Starred places have no list name of their own in the export.
nonisolated struct ImportList: Equatable, Sendable {
    enum Kind: String, Sendable { case list, starred, guide }

    var key: String
    var name: String
    var kind: Kind
    var entries: [ImportEntry]
}

/// A place the other app keeps as Home, Work or a custom label, which becomes a frequent.
nonisolated struct LabeledEntry: Equatable, Sendable {
    enum Label: String, Sendable { case home, work, custom }

    var entry: ImportEntry
    var label: Label

    var name: String { entry.name }
}

nonisolated struct ImportSource: Equatable, Sendable {
    var lists: [ImportList] = []
    var labeled: [LabeledEntry] = []

    var isEmpty: Bool { lists.isEmpty && labeled.isEmpty }
}

/// matched: an OSM place at the spot the other app gave. located: that spot, with nothing on OSM there. guessed: an
/// OSM place with the same name near the rest of the list, for an entry that came with no location at all.
nonisolated enum ImportStatus: String, Sendable { case matched, located, guessed, missing }

nonisolated struct ImportedPlace: Equatable, Sendable {
    var externalIds: [String: String]
    var name: String
    var address: String?
    var lat: Double
    var lng: Double
    var icon: String?
    var iconPack: String?
    var category: String?

    init(externalIds: [String: String], name: String, address: String? = nil, lat: Double, lng: Double, icon: String? = nil,
         iconPack: String? = nil, category: String? = nil) {
        self.externalIds = externalIds
        self.name = name
        self.address = address
        self.lat = lat
        self.lng = lng
        self.icon = icon
        self.iconPack = iconPack
        self.category = category
    }

    init?(json: JSONValue) {
        guard let lat = json["lat"]?.numberValue, let lng = json["lng"]?.numberValue else { return nil }
        self.init(externalIds: (json["externalIds"]?.objectValue ?? [:]).compactMapValues(\.stringValue), name: json["name"]?.stringValue ?? "",
                  address: json["address"]?.stringValue, lat: lat, lng: lng, icon: json["icon"]?.stringValue,
                  iconPack: json["iconPack"]?.stringValue, category: json["category"]?.stringValue)
    }
}

nonisolated struct ResolvedCandidate: Equatable, Sendable {
    var key: String
    var status: ImportStatus
    var place: ImportedPlace?

    init(key: String, status: ImportStatus, place: ImportedPlace?) {
        self.key = key
        self.status = status
        self.place = place
    }

    init?(json: JSONValue) {
        guard let key = json["key"]?.stringValue else { return nil }
        self.init(key: key, status: json["status"]?.stringValue.flatMap(ImportStatus.init) ?? .missing,
                  place: json["place"].flatMap(ImportedPlace.init(json:)))
    }
}
