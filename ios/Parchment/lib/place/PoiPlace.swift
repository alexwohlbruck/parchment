import Foundation
import ParchmentKit

/// Port of `web/src/lib/place/poi-place.ts`: what a tap on a basemap POI already says about the place.
nonisolated struct TappedPoi: Equatable, Sendable {
    var type: OsmElementType
    var osmId: String
    var name: String?
}

nonisolated enum PoiPlace {
    static func partial(_ poi: TappedPoi, at point: Coordinates, timestamp: String) -> Place {
        let key = "\(poi.type.rawValue)/\(poi.osmId)"
        var place = Place(id: "osm/\(key)")
        place.externalIds = ["osm": key]
        place.name = poi.name.map { AttributedValue(value: $0, sourceId: "osm", timestamp: timestamp) }
        place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: point), sourceId: "osm", timestamp: timestamp)
        place.placeType = AttributedValue(value: "poi", sourceId: "osm", timestamp: timestamp)
        return place
    }
}

/// Port of `parsePlanetilerOsmId` (`web/src/lib/map/interaction/osm-feature-id.ts`): a feature id is
/// `osm_id × 10 + code`, where 1 is a node, 2 a way and 3 a relation.
nonisolated enum OsmFeatureId {
    static func parse(_ featureId: Any?) -> (type: OsmElementType, osmId: String)? {
        let id: Int64? = switch featureId {
        case let value as NSNumber: value.int64Value
        case let value as String: Int64(value)
        default: nil
        }
        guard let id, id > 0 else { return nil }
        let type: OsmElementType? = switch id % 10 {
        case 1: .node
        case 2: .way
        case 3: .relation
        default: nil
        }
        return type.map { ($0, String(id / 10)) }
    }
}
