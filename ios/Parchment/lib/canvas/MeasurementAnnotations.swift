import Foundation
import ParchmentKit

/// `measurement-annotations.ts`: a map tool's result as canvas marks, for Save to canvas and Export.
nonisolated enum MeasurementAnnotations {
    /// `createAnnotation` with the default style: a new id, the tool and its positions.
    static func create(_ tool: AnnotationTool, _ positions: [Coordinates]) -> CanvasAnnotation {
        CanvasAnnotation([
            "id": .string(CanvasBody.newId("an")), "tool": .string(tool.rawValue),
            "positions": .array(positions.map { [.number($0.lng), .number($0.lat)] }),
            "color": .string(tool == .note ? AnnotationStyle.defaultNoteColor : AnnotationStyle.defaultColor),
        ])
    }

    /// A closed loop becomes a polygon, anything else of two points or more a line.
    static func measure(_ points: [Coordinates], closed: Bool) -> CanvasAnnotation? {
        let repeats = points.count > 1 && points.first == points.last
        let ring = repeats ? Array(points.dropLast()) : points
        if closed, ring.count >= 3 { return create(.polygon, ring) }
        return points.count >= 2 ? create(.line, points) : nil
    }

    static func radius(_ center: Coordinates?, meters: Double) -> CanvasAnnotation? {
        guard let center, meters > 0 else { return nil }
        var circle = create(.circle, [center])
        circle.json["radiusMeters"] = .number(meters)
        return circle
    }

    /// One mark per band part, outermost first, each labelled with its minutes but not showing it.
    static func isochrone(_ origin: Coordinates?, bands: [IsochroneBand], mode: String, label: (Int) -> String) -> [CanvasAnnotation] {
        guard let origin else { return [] }
        return bands.reversed().flatMap { band -> [CanvasAnnotation] in
            let minutes = Int(band.durationMinutes.rounded())
            let parts: [[[[Double]]]] = switch band.geometry {
            case .polygon(let rings): [rings]
            case .multiPolygon(let polygons): polygons
            }
            return parts.map { rings in
                var mark = create(.isochrone, [origin])
                mark.json["fillOpacity"] = .number(band.opacity)
                mark.json["isochrone"] = ["geometry": .array(rings.map { .array($0.map { .array($0.map(JSONValue.number)) }) }),
                                          "mode": .string(mode), "minutes": .number(Double(minutes))]
                mark.json["label"] = .string(label(minutes))
                mark.json["labelVisible"] = false
                return mark
            }
        }
    }
}
