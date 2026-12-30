import Foundation
import ParchmentKit

/// `canvas-geo.ts`'s export half: every mark as a feature that keeps its record, then every inline data feature.
nonisolated enum CanvasGeo {
    enum Format: String, CaseIterable, Sendable {
        case geojson, kml, gpx, csv

        var fileExtension: String { rawValue }
    }

    /// The record a mark round-trips with, its engine geometry left out since it's the feature's own.
    private static func stored(_ annotation: CanvasAnnotation) -> JSONValue {
        var record = annotation.json
        record["id"] = nil
        for key in ["routed", "isochrone"] {
            if var nested = record[key]?.objectValue {
                nested["geometry"] = []
                record[key] = .object(nested)
            }
        }
        return .object(record)
    }

    private static func simplestyle(_ annotation: CanvasAnnotation, color resolve: (String) -> String) -> [String: JSONValue] {
        let style = AnnotationStyle.resolve(annotation, color: resolve)
        let color = JSONValue.string(resolve(annotation.color ?? AnnotationStyle.defaultColor))
        if annotation.tool == .pin || annotation.tool.isText { return ["marker-color": color] }
        var properties: [String: JSONValue] = ["stroke": color, "stroke-width": .number(style.strokeWidth), "stroke-opacity": .number(style.strokeOpacity)]
        if annotation.tool.isArea {
            properties["fill"] = .string(style.fillColor)
            properties["fill-opacity"] = .number(style.fillOpacity)
        }
        return properties
    }

    static func exportFeature(_ annotation: CanvasAnnotation, color resolve: (String) -> String = { $0 }) -> JSONValue? {
        guard let geometry = AnnotationFeatures.feature(annotation, color: resolve)?["geometry"] else { return nil }
        var properties = simplestyle(annotation, color: resolve)
        if let label = annotation.label, !label.isEmpty { properties["name"] = .string(label) }
        properties["parchment"] = stored(annotation)
        return ["type": "Feature", "geometry": geometry, "properties": .object(properties)]
    }

    /// `canvasCollection`: what an export writes, unsaved edits included.
    static func collection(_ body: CanvasBody, color resolve: (String) -> String = { $0 }) -> [JSONValue] {
        body.annotations.compactMap { exportFeature($0, color: resolve) } + body.layers.filter { $0.kind == .data }.flatMap(\.features)
    }

    static func write(_ features: [JSONValue], format: Format, name: String) -> String {
        switch format {
        case .geojson: JSONText.string(["type": "FeatureCollection", "features": .array(features)])
        case .kml: GeoWrite.toKml(features.map(GeoFeature.init(json:)), name: name)
        case .gpx: GeoWrite.toGpx(features.map(GeoFeature.init(json:)), name: name)
        case .csv: GeoWrite.toCsv(features.map(GeoFeature.init(json:)))
        }
    }

    /// Writes the file into the caches directory for the share sheet.
    static func file(_ features: [JSONValue], format: Format, name: String) throws -> URL {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("export", isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let url = folder.appendingPathComponent(GeoWrite.filename(name, extension: format.fileExtension))
        try Data(write(features, format: format, name: name).utf8).write(to: url, options: .atomic)
        return url
    }
}
