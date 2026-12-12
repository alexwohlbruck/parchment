import Foundation
import ParchmentKit

/// A saved route (`server/src/schema/routes.schema.ts`), kept as the raw row so fields the app doesn't read survive.
/// The display fields come from `metadataEncrypted` and a private route's body from `bodyEncrypted`; both live in
/// memory only (`RouteEnvelope.persistable`).
nonisolated struct SavedRoute: Identifiable, Equatable, Sendable {
    var row: [String: JSONValue]
    var metadata = CollectionMetadata()
    /// A private route's opened body.
    var openedBody: [String: JSONValue]?

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil else { return nil }
        self.row = row
    }

    var id: String { row["id"]?.stringValue ?? "" }
    var mode: String { row["mode"]?.stringValue ?? RouteModes.walking }
    var scheme: CollectionScheme { CollectionScheme(rawValue: row["scheme"]?.stringValue ?? "") ?? .serverKey }
    var isPrivate: Bool { scheme == .userE2ee }
    var metadataEncrypted: String? { row["metadataEncrypted"]?.stringValue }
    var bodyEncrypted: String? { row["bodyEncrypted"]?.stringValue }
    /// The plain body of a shareable route, or a private one's once opened.
    var body: [String: JSONValue]? { openedBody ?? row["body"]?.objectValue }
    var distance: Double? { row["distance"]?.numberValue }
    var duration: Double? { row["duration"]?.numberValue }
    var elevationGain: Double? { row["elevationGain"]?.numberValue }
    var elevationLoss: Double? { row["elevationLoss"]?.numberValue }
    var archivedAt: String? { row["archivedAt"]?.stringValue }
    var createdAt: String { row["createdAt"]?.stringValue ?? "" }
    var updatedAt: String { row["updatedAt"]?.stringValue ?? "" }
    var isArchived: Bool { archivedAt != nil }
    var name: String? { metadata.name }
    var description: String? { metadata.description }

    /// A private route whose body won't open on this device.
    var isUnreadable: Bool { isPrivate && openedBody == nil }

    var json: JSONValue { .object(row) }
}

/// What this phase reads of `RouteBody`; the row keeps the rest.
nonisolated struct RouteBody: Equatable, Sendable {
    struct Waypoint: Equatable, Sendable {
        var lat: Double
        var lng: Double
        var name: String?
        /// `straight` when the leg arriving here is drawn as a straight line; nil follows roads.
        var pathMode: String?

        var json: JSONValue {
            var object: [String: JSONValue] = ["lat": .number(lat), "lng": .number(lng)]
            if let name { object["name"] = .string(name) }
            if let pathMode { object["pathMode"] = .string(pathMode) }
            return .object(object)
        }
    }

    /// Metres and seconds.
    struct Stats: Equatable, Sendable {
        var distance: Double
        var duration: Double
        var elevationGain: Double?
        var elevationLoss: Double?
    }

    var waypoints: [Waypoint]
    /// `[lng, lat]` pairs.
    var geometry: [[Double]]
    var elevation: [Double]?
    var name: String?
    var stats: Stats?
    /// The engine's legs, each with its `geometry`, `distance`, `edges` and `cues`.
    var segments: [JSONValue] = []

    init(waypoints: [Waypoint] = [], geometry: [[Double]] = [], elevation: [Double]? = nil, name: String? = nil, stats: Stats? = nil) {
        self.waypoints = waypoints
        self.geometry = geometry
        self.elevation = elevation
        self.name = name
        self.stats = stats
    }

    init(json: [String: JSONValue]) {
        waypoints = (json["waypoints"]?.arrayValue ?? []).compactMap { point in
            guard let lat = point["lat"]?.numberValue, let lng = point["lng"]?.numberValue else { return nil }
            return Waypoint(lat: lat, lng: lng, name: point["name"]?.stringValue, pathMode: point["pathMode"]?.stringValue)
        }
        geometry = (json["geometry"]?.arrayValue ?? []).compactMap { pair in
            let numbers = pair.arrayValue?.compactMap(\.numberValue) ?? []
            return numbers.count >= 2 ? numbers : nil
        }
        elevation = json["elevation"]?.arrayValue?.compactMap(\.numberValue)
        name = json["name"]?.stringValue
        segments = json["segments"]?.arrayValue ?? []
        stats = json["stats"]?.objectValue.map {
            Stats(distance: $0["distance"]?.numberValue ?? 0, duration: $0["duration"]?.numberValue ?? 0,
                  elevationGain: $0["elevationGain"]?.numberValue, elevationLoss: $0["elevationLoss"]?.numberValue)
        }
    }
}
