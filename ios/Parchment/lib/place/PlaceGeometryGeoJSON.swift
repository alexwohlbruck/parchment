import Foundation
import ParchmentKit

/// Port of `web/src/lib/place/place-geometry-geojson.ts`: a place's line or area as one GeoJSON feature.
nonisolated enum PlaceGeometryGeoJSON {
    enum Shape: Equatable {
        case lineString([[Double]])
        case polygon([[[Double]]])
        case multiPolygon([[[[Double]]]])

        var typeName: String {
            switch self {
            case .lineString: "LineString"
            case .polygon: "Polygon"
            case .multiPolygon: "MultiPolygon"
            }
        }

        var isArea: Bool {
            if case .lineString = self { false } else { true }
        }
    }

    struct Feature: Equatable {
        var shape: Shape
        var id: String
        var name: String
        var placeType: String
        var geometryType: String

        /// The feature as a GeoJSON FeatureCollection, for the engine's shape source.
        var data: Data {
            let coordinates: Any = switch shape {
            case .lineString(let line): line
            case .polygon(let rings): rings
            case .multiPolygon(let polygons): polygons
            }
            let collection: [String: Any] = [
                "type": "FeatureCollection",
                "features": [[
                    "type": "Feature",
                    "properties": ["id": id, "name": name, "placeType": placeType, "geometryType": geometryType],
                    "geometry": ["type": shape.typeName, "coordinates": coordinates],
                ]],
            ]
            return (try? JSONSerialization.data(withJSONObject: collection)) ?? Data()
        }
    }

    /// Repeats the first point when the ring is open.
    static func closeRing(_ ring: [[Double]]) -> [[Double]] {
        guard ring.count >= 2, let first = ring.first, first != ring.last else { return ring }
        return ring + [first]
    }

    /// Nil for a point, a missing geometry, or one without coordinates.
    static func feature(_ place: Place) -> Feature? {
        guard let geometry = place.geometry?.value else { return nil }
        let points = { (nodes: [Coordinates]) in nodes.map { [$0.lng, $0.lat] } }
        let shape: Shape? = switch geometry.type {
        case .linestring:
            geometry.nodes.flatMap { $0.isEmpty ? nil : .lineString(points($0)) }
        case .polygon:
            if let rings = geometry.rings, !rings.isEmpty {
                .polygon(rings.map { closeRing(points($0)) })
            } else if let nodes = geometry.nodes, !nodes.isEmpty {
                .polygon([closeRing(points(nodes))])
            } else {
                nil
            }
        case .multipolygon:
            geometry.polygons.flatMap { $0.isEmpty ? nil : .multiPolygon($0.map { $0.map { closeRing(points($0)) } }) }
        case .point:
            nil
        }
        return shape.map {
            Feature(shape: $0, id: place.id, name: place.name?.value ?? "", placeType: place.placeType?.value ?? "",
                    geometryType: geometry.type.rawValue)
        }
    }
}
