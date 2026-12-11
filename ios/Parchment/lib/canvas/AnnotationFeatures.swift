import Foundation
import ParchmentKit

/// What a mark is drawn as when it hasn't been told otherwise (`ANNOTATION_STYLE_DEFAULTS`, `annotation-style.ts`).
nonisolated enum AnnotationStyle {
    static let defaultColor = "compass"
    static let defaultNoteColor = "citrine"
    static let defaultLabelPosition = "bottom"
    static let defaultDoodleWidth = 4.0
    static let markerPlateSize = 19.0

    struct Resolved: Equatable {
        var strokeWidth: Double
        var strokeOpacity: Double
        var strokeStyle: String
        var strokeCap: String
        var fillColor: String
        var fillOpacity: Double
        var markerSize: Double
        var markerShape: String
        var labelSize: Double
        var textBackground: String
    }

    static func resolve(_ annotation: CanvasAnnotation, color resolveColor: (String) -> String = { $0 }) -> Resolved {
        let color = annotation.color ?? defaultColor
        let textSize: Double? = switch annotation.tool {
        case .text: 16
        case .note: 13
        default: nil
        }
        return Resolved(
            strokeWidth: annotation.strokeWidth ?? (annotation.tool == .doodle ? defaultDoodleWidth : 3),
            strokeOpacity: annotation.strokeOpacity ?? 1,
            strokeStyle: annotation.strokeStyle ?? "solid",
            strokeCap: annotation.strokeCap ?? "round",
            fillColor: resolveColor(annotation.fillColor ?? color),
            fillOpacity: annotation.fillOpacity ?? 0.18,
            markerSize: annotation.markerSize ?? markerPlateSize / 2,
            markerShape: annotation.markerShape ?? "disc",
            labelSize: annotation.labelSize ?? textSize ?? 12,
            textBackground: annotation.textBackground ?? "halo")
    }

    /// The glyph a pin wears.
    static func glyph(_ annotation: CanvasAnnotation) -> String { annotation.icon ?? "MapPin" }
}

/// `annotation-text.ts`: how text and notes read against the map.
nonisolated enum AnnotationText {
    struct Plate: Hashable, Sendable {
        var fill: String
        var border: String?

        var imageId: String { "canvas-plate-\(fill)-\(border ?? "none")".replacingOccurrences(of: "#", with: "") }
    }

    struct Paint: Equatable {
        var textColor: String
        var haloColor: String
        var haloWidth: Double
        var plate: Plate?
    }

    private static let ink = (day: "#1f2937", night: "#f9fafb")
    private static let halo = (day: "#ffffff", night: "#0b1220")

    static func paint(_ annotation: CanvasAnnotation, color resolveColor: (String) -> String, dark: Bool) -> Paint {
        let fallback = annotation.tool == .note ? AnnotationStyle.defaultNoteColor : AnnotationStyle.defaultColor
        let color = resolveColor(annotation.color ?? fallback)
        if annotation.tool == .note {
            let tint = customColorTint(color, variant: .solid, isDark: false)
            return Paint(textColor: tint?.foreground ?? ink.day, haloColor: halo.day, haloWidth: 0,
                         plate: Plate(fill: tint?.background ?? "#fef9c3", border: tint?.ring))
        }
        let background = annotation.textBackground ?? "halo"
        if background == "plate" {
            let tint = customColorTint(color, variant: .solid, isDark: dark)
            return Paint(textColor: tint?.foreground ?? (dark ? ink.night : ink.day), haloColor: dark ? halo.night : halo.day, haloWidth: 0,
                         plate: Plate(fill: tint?.background ?? (dark ? halo.night : halo.day), border: nil))
        }
        let ghost = customColorTint(color, variant: .ghost, isDark: dark)
        return Paint(textColor: ghost?.foreground ?? color, haloColor: dark ? halo.night : halo.day,
                     haloWidth: background == "halo" ? 1.6 : 0, plate: nil)
    }

    static func plates(_ annotations: [CanvasAnnotation], color resolveColor: (String) -> String, dark: Bool) -> [Plate] {
        var seen = Set<Plate>()
        return annotations.filter(\.tool.isText).compactMap { paint($0, color: resolveColor, dark: dark).plate }.filter { seen.insert($0).inserted }
    }
}

/// `annotation-features.ts`: the GeoJSON each mark draws as.
nonisolated enum AnnotationFeatures {
    static let circleSteps = 64

    /// The composed marker image a square or glyph pin needs; nil for a disc, whose plate is a circle layer.
    static func markerImageId(_ annotation: CanvasAnnotation, color resolveColor: (String) -> String, dark: Bool) -> String? {
        let shape = annotation.markerShape ?? "disc"
        guard annotation.tool == .pin, shape != "disc" else { return nil }
        return "canvas-marker|\(shape)|\(AnnotationStyle.glyph(annotation))|\(resolveColor(annotation.color ?? AnnotationStyle.defaultColor))|\(dark ? "dark" : "light")"
    }

    /// The mark's GeoJSON feature, or nil while it hasn't enough positions.
    static func feature(_ annotation: CanvasAnnotation, color resolveColor: (String) -> String = { $0 }, dark: Bool = false) -> JSONValue? {
        let tool = annotation.tool
        let positions = annotation.positions
        let needed = switch tool {
        case .isochrone: 1
        case .circle where annotation.radiusMeters != nil: 1
        case .rectangle: 2
        default: tool.minimum
        }
        guard positions.count >= needed else { return nil }

        let style = AnnotationStyle.resolve(annotation, color: resolveColor)
        let color = resolveColor(annotation.color ?? AnnotationStyle.defaultColor)
        var properties: [String: JSONValue] = [
            "id": .string(annotation.id), "tool": .string(tool.rawValue), "color": .string(color),
            "labelPosition": .string(annotation.labelPosition ?? AnnotationStyle.defaultLabelPosition),
            "label": .string(annotation.labelVisible == false ? "" : annotation.label ?? ""),
            "icon": .string(AnnotationStyle.glyph(annotation)), "iconPack": .string("lucide"), "iconColor": .string(color),
            "markerImage": .string(markerImageId(annotation, color: resolveColor, dark: dark) ?? ""),
            "strokeWidth": .number(style.strokeWidth), "strokeOpacity": .number(style.strokeOpacity),
            "strokeStyle": .string(style.strokeStyle), "strokeCap": .string(style.strokeCap),
            "fillColor": .string(style.fillColor), "fillOpacity": .number(style.fillOpacity),
            "markerSize": .number(style.markerSize), "markerShape": .string(style.markerShape),
            "labelSize": .number(style.labelSize), "textBackground": .string(style.textBackground),
        ]

        let geometry: JSONValue
        switch tool {
        case .text, .note:
            let paint = AnnotationText.paint(annotation, color: resolveColor, dark: dark)
            properties["label"] = .string(annotation.label ?? "")
            properties["textColor"] = .string(paint.textColor)
            properties["haloColor"] = .string(paint.haloColor)
            properties["haloWidth"] = .number(paint.haloWidth)
            properties["plateImage"] = .string(paint.plate?.imageId ?? "")
            geometry = point(positions[0])
        case .pin:
            geometry = point(positions[0])
        case .line, .doodle:
            geometry = line(positions)
        case .route:
            geometry = line(annotation.routedGeometry ?? positions)
            properties["routed"] = .bool(annotation.routedGeometry != nil)
        case .polygon:
            geometry = polygon([positions + [positions[0]]])
        case .rectangle:
            geometry = polygon([rectangleRing(positions)])
        case .isochrone:
            guard let rings = annotation.isochroneRings, !rings.isEmpty else { return nil }
            properties["minutes"] = annotation.isochroneMinutes.map(JSONValue.number) ?? .null
            properties["mode"] = annotation.isochroneMode.map(JSONValue.string) ?? .null
            geometry = polygon(rings)
        case .circle:
            let center = Coordinates(lat: positions[0][1], lng: positions[0][0])
            let radius = annotation.radiusMeters ?? Measure.pathLength([center, Coordinates(lat: positions[1][1], lng: positions[1][0])])
            guard radius > 0 else { return nil }
            geometry = polygon([Measure.circle(center, radius: radius, steps: circleSteps).map { [$0.lng, $0.lat] }])
        }
        if let rings = lines(geometry) { properties["groundProfile"] = .string(GroundProfile.of(rings)) }
        return .object(["type": .string("Feature"), "geometry": geometry, "properties": .object(properties)])
    }

    /// A line's or polygon's rings, for the profile that lifts its stroke above the buildings.
    private static func lines(_ geometry: JSONValue) -> [[[Double]]]? {
        let coordinates = geometry["coordinates"]?.arrayValue ?? []
        func line(_ value: JSONValue) -> [[Double]] { (value.arrayValue ?? []).compactMap { $0.arrayValue?.compactMap(\.numberValue) } }
        switch geometry["type"]?.stringValue {
        case "LineString": return [line(.array(coordinates))]
        case "Polygon": return coordinates.map(line)
        default: return nil
        }
    }

    /// Every visible mark as one collection, the selected one flagged on its feature.
    static func collection(_ annotations: [CanvasAnnotation], selected: String? = nil, color resolveColor: (String) -> String = { $0 },
                           dark: Bool = false) -> JSONValue {
        let features = annotations.filter { $0.visible != false }.compactMap { annotation -> JSONValue? in
            guard var feature = feature(annotation, color: resolveColor, dark: dark)?.objectValue else { return nil }
            if annotation.id == selected, var properties = feature["properties"]?.objectValue {
                properties["selected"] = .bool(true)
                feature["properties"] = .object(properties)
            }
            return .object(feature)
        }
        return .object(["type": .string("FeatureCollection"), "features": .array(features)])
    }

    /// `[minLng, minLat, maxLng, maxLat]` of a mark.
    static func bounds(_ annotation: CanvasAnnotation) -> [Double]? {
        feature(annotation).flatMap { GeoJSONBounds.of([$0]) }
    }

    /// `rectangleRing`: 2 opposite corners, or a baseline and a depth, in Web Mercator.
    static func rectangleRing(_ positions: [[Double]]) -> [[Double]] {
        let a = positions[0], b = positions[1]
        guard positions.count >= 3 else {
            return [[a[0], a[1]], [b[0], a[1]], [b[0], b[1]], [a[0], b[1]], [a[0], a[1]]]
        }
        let (ax, ay) = mercator(a), (bx, by) = mercator(b), (cx, cy) = mercator(positions[2])
        let length = hypot(bx - ax, by - ay) == 0 ? 1 : hypot(bx - ax, by - ay)
        let ux = (bx - ax) / length, uy = (by - ay) / length
        let nx = -uy, ny = ux
        let depth = (cx - bx) * nx + (cy - by) * ny
        return [(ax, ay), (bx, by), (bx + nx * depth, by + ny * depth), (ax + nx * depth, ay + ny * depth), (ax, ay)].map(wgs84)
    }

    private static let earthRadius = 6_378_137.0

    private static func mercator(_ p: [Double]) -> (Double, Double) {
        let lat = max(-89.99999, min(89.99999, p[1]))
        return (earthRadius * p[0] * .pi / 180, earthRadius * log(tan(.pi / 4 + lat * .pi / 360)))
    }

    private static func wgs84(_ p: (Double, Double)) -> [Double] {
        [p.0 / earthRadius * 180 / .pi, (2 * atan(exp(p.1 / earthRadius)) - .pi / 2) * 180 / .pi]
    }

    private static func coordinates(_ p: [Double]) -> JSONValue { .array(p.prefix(2).map(JSONValue.number)) }
    private static func point(_ p: [Double]) -> JSONValue { .object(["type": .string("Point"), "coordinates": coordinates(p)]) }
    private static func line(_ ps: [[Double]]) -> JSONValue { .object(["type": .string("LineString"), "coordinates": .array(ps.map(coordinates))]) }
    private static func polygon(_ rings: [[[Double]]]) -> JSONValue {
        .object(["type": .string("Polygon"), "coordinates": .array(rings.map { .array($0.map(coordinates)) })])
    }
}

/// turf's `bbox` over GeoJSON features, as `[minLng, minLat, maxLng, maxLat]`.
nonisolated enum GeoJSONBounds {
    static func of(_ features: [JSONValue]) -> [Double]? {
        var box = [Double.infinity, .infinity, -Double.infinity, -Double.infinity]
        func visit(_ value: JSONValue) {
            if let numbers = value.arrayValue?.compactMap(\.numberValue), numbers.count >= 2, numbers.count == value.arrayValue?.count {
                box = [min(box[0], numbers[0]), min(box[1], numbers[1]), max(box[2], numbers[0]), max(box[3], numbers[1])]
                return
            }
            value.arrayValue?.forEach(visit)
        }
        for feature in features {
            let geometry = feature["geometry"] ?? feature
            if let geometries = geometry["geometries"]?.arrayValue {
                geometries.forEach { $0["coordinates"].map(visit) }
            } else if let coordinates = geometry["coordinates"] {
                visit(coordinates)
            }
        }
        return box.allSatisfy(\.isFinite) ? box : nil
    }
}
