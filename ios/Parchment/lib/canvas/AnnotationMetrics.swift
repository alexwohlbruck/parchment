import Foundation
import ParchmentKit

/// `annotationMeasurement`: the one number a mark's row shows: length for lines, radius for circles, area for shapes.
nonisolated enum AnnotationMetrics {
    enum Measurement: Equatable {
        case length(Double)
        case area(Double)
        case radius(Double)
    }

    static func measurement(_ annotation: CanvasAnnotation) -> Measurement? {
        let points = annotation.positions.map { Coordinates(lat: $0[1], lng: $0[0]) }
        switch annotation.tool {
        case .line, .doodle:
            return points.count >= 2 ? .length(Measure.pathLength(points)) : nil
        case .route:
            if let distance = annotation.json["routed"]?["distance"]?.numberValue { return .length(distance) }
            let path = (annotation.routedGeometry ?? annotation.positions).map { Coordinates(lat: $0[1], lng: $0[0]) }
            return path.count >= 2 ? .length(Measure.pathLength(path)) : nil
        case .circle:
            if let radius = annotation.radiusMeters { return .radius(radius) }
            return points.count >= 2 ? .radius(Measure.pathLength(Array(points.prefix(2)))) : nil
        case .polygon, .rectangle, .isochrone:
            guard let rings = AnnotationFeatures.feature(annotation)?["geometry"]?["coordinates"]?.arrayValue else { return nil }
            let polygon = rings.map { ($0.arrayValue ?? []).compactMap { $0.arrayValue?.compactMap(\.numberValue) } }
            return .area(GeoArea.polygon(polygon))
        case .pin, .text, .note:
            return nil
        }
    }

    /// `annotationMetrics`: the mark page's read-only rows, as `canvases.annotations.metrics.<key>` and a value.
    static func metrics(_ annotation: CanvasAnnotation) -> [(key: String, measurement: Measurement)] {
        switch annotation.tool {
        case .line, .route, .doodle:
            return measurement(annotation).map { [("length", $0)] } ?? []
        case .circle:
            guard case .radius(let radius)? = measurement(annotation) else { return [] }
            return [("radius", .radius(radius)), ("circumference", .length(Measure.circumference(radius))), ("area", .area(Measure.circleArea(radius)))]
        case .polygon, .rectangle, .isochrone:
            guard case .area(let area)? = measurement(annotation),
                  let rings = AnnotationFeatures.feature(annotation)?["geometry"]?["coordinates"]?.arrayValue,
                  let outer = rings.first?.arrayValue?.compactMap({ $0.arrayValue?.compactMap(\.numberValue) }) else { return [] }
            let perimeter = Measure.pathLength(outer.map { Coordinates(lat: $0[1], lng: $0[0]) })
            return [("perimeter", .length(perimeter)), ("area", .area(area))]
        case .pin, .text, .note:
            return []
        }
    }

    static func format(_ measurement: Measurement, _ system: UnitSystem) -> String {
        switch measurement {
        case .length(let meters), .radius(let meters): Measure.formatDistance(meters, system)
        case .area(let squareMeters): Measure.formatArea(abs(squareMeters), system)
        }
    }
}
