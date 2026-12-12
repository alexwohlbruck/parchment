import Foundation
import ParchmentKit

/// `data-presets.ts` and `data-style/style-expressions.ts`: how a data layer draws for its `render` and `style`.
nonisolated enum DataPresets {
    struct Preset: Equatable {
        var suffix: String
        var configuration: [String: JSONValue]
    }

    static let renders = ["points", "lines", "shapes", "heatmap"]

    private static let defaults: [String: (size: Double, opacity: Double)] = [
        "points": (6, 0.9), "lines": (3, 0.9), "shapes": (2, 0.35), "heatmap": (30, 0.8),
    ]
    private static let defaultColor = "#2563eb"
    static let otherColor = "#a1a1aa"

    private static let pointsOnly: JSONValue = ["match", ["geometry-type"], ["Point", "MultiPoint"], true, false]
    private static let linesOnly: JSONValue = ["match", ["geometry-type"], ["LineString", "MultiLineString"], true, false]
    private static let polygonsOnly: JSONValue = ["match", ["geometry-type"], ["Polygon", "MultiPolygon"], true, false]
    private static let unclustered: JSONValue = ["!", ["has", "point_count"]]
    private static let clusters: JSONValue = ["has", "point_count"]
    private static let labelPaint: JSONValue = ["text-color": "#111827", "text-halo-color": "#ffffff", "text-halo-width": 1.2]

    private static func clustered(_ render: String, _ style: [String: JSONValue]?) -> Bool {
        render == "points" && style?["cluster"]?.boolValue == true
    }

    static func source(render: String, style: [String: JSONValue]?) -> [String: JSONValue] {
        guard clustered(render, style) else { return [:] }
        var source: [String: JSONValue] = ["cluster": true, "clusterRadius": 50, "clusterMaxZoom": 14]
        if let filter = filterExpression(style?["filter"]) { source["filter"] = filter }
        return source
    }

    static func layers(render: String, sourceId: String, style: [String: JSONValue]?, color resolve: (String) -> String = { $0 }) -> [Preset] {
        let base = defaults[render] ?? defaults["points"]!
        let color = resolve(style?["color"]?.stringValue ?? defaultColor)
        let size = style?["size"]?.numberValue ?? base.size
        let opacity = style?["opacity"]?.numberValue ?? base.opacity
        let colorBy = style?["colorBy"].flatMap { $0 == .null ? nil : $0 }
        let fill: JSONValue = colorBy.map { colorExpression($0, resolve: resolve) } ?? .string(color)
        let isClustered = clustered(render, style)
        let userFilter = isClustered ? nil : filterExpression(style?["filter"])
        let labelProperty = style?["labelProperty"]?.stringValue
        func layer(_ suffix: String, _ geometry: JSONValue, _ configuration: [String: JSONValue]) -> Preset {
            var configuration = configuration
            configuration["source"] = .string(sourceId)
            configuration["filter"] = userFilter.map { ["all", geometry, $0] } ?? geometry
            if let min = style?["minZoom"]?.numberValue { configuration["minzoom"] = .number(min) }
            if let max = style?["maxZoom"]?.numberValue { configuration["maxzoom"] = .number(max) }
            return Preset(suffix: suffix, configuration: configuration)
        }
        let label: JSONValue? = labelProperty.map { ["coalesce", ["get", .string($0)], ""] }

        switch render {
        case "points":
            let sizeBy = style?["sizeBy"].flatMap { $0 == .null ? nil : $0 }
            let radius = sizeBy.map(radiusExpression) ?? .number(size)
            let dots: JSONValue = isClustered ? ["all", pointsOnly, unclustered] : pointsOnly
            var presets: [Preset] = []
            if isClustered {
                presets.append(layer("-clusters", clusters, ["type": "circle", "paint": [
                    "circle-color": .string(color), "circle-radius": ["step", ["get", "point_count"], 14, 10, 18, 50, 24],
                    "circle-opacity": .number(opacity), "circle-stroke-width": 2, "circle-stroke-color": "#ffffff",
                ]]))
                presets.append(layer("-cluster-count", clusters, ["type": "symbol", "layout": [
                    "text-field": ["get", "point_count_abbreviated"], "text-size": 11, "text-allow-overlap": true,
                ], "paint": ["text-color": "#ffffff"]]))
            }
            presets.append(layer("-points", dots, ["type": "circle", "paint": [
                "circle-color": fill, "circle-radius": radius, "circle-opacity": .number(opacity), "circle-stroke-width": 1.5,
                "circle-stroke-color": "#ffffff", "circle-stroke-opacity": .number(min(1, opacity + 0.1)),
            ]]))
            if let label {
                var layout: [String: JSONValue] = ["text-field": label, "text-size": 12, "text-allow-overlap": false, "text-optional": true]
                if sizeBy != nil {
                    layout["text-variable-anchor"] = ["top"]
                    layout["text-radial-offset"] = ["+", ["/", radius, 12], 0.6]
                } else {
                    layout["text-anchor"] = "top"
                    layout["text-offset"] = [0, .number(size / 12 + 0.6)]
                }
                presets.append(layer("-labels", dots, ["type": "symbol", "layout": .object(layout), "paint": labelPaint]))
            }
            return presets
        case "lines":
            var presets = [layer("-lines", linesOnly, ["type": "line", "layout": ["line-cap": "round", "line-join": "round"],
                                                       "paint": ["line-color": fill, "line-width": .number(size), "line-opacity": .number(opacity)]])]
            if let label {
                presets.append(layer("-labels", linesOnly, ["type": "symbol", "layout": [
                    "symbol-placement": "line", "text-field": label, "text-size": 12, "text-offset": [0, .number(-(size / 24 + 0.6))], "symbol-spacing": 300,
                ], "paint": labelPaint]))
            }
            return presets
        case "shapes":
            let outline: JSONValue = colorBy != nil
                ? ["line-color": "#ffffff", "line-width": .number(size), "line-opacity": 0.8]
                : ["line-color": .string(color), "line-width": .number(size), "line-opacity": 1]
            var presets = [
                layer("-fill", polygonsOnly, ["type": "fill", "paint": ["fill-color": fill, "fill-opacity": .number(opacity)]]),
                layer("-outline", polygonsOnly, ["type": "line", "layout": ["line-join": "round"], "paint": outline]),
            ]
            if let label {
                presets.append(layer("-labels", polygonsOnly, ["type": "symbol", "layout": [
                    "text-field": label, "text-size": 12, "text-max-width": 8, "text-allow-overlap": false,
                ], "paint": labelPaint]))
            }
            return presets
        default:
            return [layer("-heatmap", pointsOnly, ["type": "heatmap", "paint": [
                "heatmap-radius": .number(size), "heatmap-opacity": .number(opacity),
                "heatmap-color": ColorRamps.heatmapExpression(style?["heatmapRamp"]?.stringValue),
            ]])]
        }
    }

    // MARK: Expressions

    private static func hasValue(_ property: String) -> JSONValue {
        ["all", ["has", .string(property)], ["!=", ["to-string", ["get", .string(property)]], ""]]
    }

    private static func asNumber(_ property: String) -> JSONValue { ["to-number", ["get", .string(property)], 0] }
    private static func asString(_ property: String) -> JSONValue { ["to-string", ["get", .string(property)]] }

    static func colorExpression(_ colorBy: JSONValue, resolve: (String) -> String = { $0 }) -> JSONValue {
        let property = colorBy["property"]?.stringValue ?? ""
        if colorBy["kind"]?.stringValue == "category" {
            let other = JSONValue.string(resolve(colorBy["otherColor"]?.stringValue ?? otherColor))
            let categories = colorBy["categories"]?.arrayValue ?? []
            guard !categories.isEmpty else { return other }
            return .array(["match", asString(property)]
                + categories.flatMap { [$0["value"] ?? "", .string(resolve($0["color"]?.stringValue ?? otherColor))] } + [other])
        }
        let colors = colorBy["colors"]?.arrayValue?.compactMap(\.stringValue) ?? []
        let breaks = colorBy["breaks"]?.arrayValue?.compactMap(\.numberValue) ?? []
        guard !colors.isEmpty else { return .string(otherColor) }
        guard colors.count > 1 else { return .string(resolve(colors[0])) }
        var step: [JSONValue] = ["step", asNumber(property), .string(resolve(colors[0]))]
        for index in 1..<colors.count where index < breaks.count {
            step += [.number(breaks[index]), .string(resolve(colors[index]))]
        }
        return ["case", hasValue(property), .array(step), .string(otherColor)]
    }

    static func radiusExpression(_ sizeBy: JSONValue) -> JSONValue {
        let domain = sizeBy["domain"]?.arrayValue?.compactMap(\.numberValue) ?? [0, 0]
        let range = sizeBy["range"]?.arrayValue?.compactMap(\.numberValue) ?? [4, 4]
        let property = sizeBy["property"]?.stringValue ?? ""
        let low = sqrt(max(0, domain.first ?? 0)), high = sqrt(max(0, domain.last ?? 0))
        let minRadius = range.first ?? 4, maxRadius = range.last ?? 4
        guard high > low else { return .number(minRadius) }
        return ["case", hasValue(property),
                ["interpolate", ["linear"], ["sqrt", ["max", 0, asNumber(property)]], .number(low), .number(minRadius), .number(high), .number(maxRadius)],
                .number(minRadius)]
    }

    static func filterExpression(_ filter: JSONValue?) -> JSONValue? {
        guard let filter, let property = filter["property"]?.stringValue, !property.isEmpty else { return nil }
        if filter["kind"]?.stringValue == "range" {
            var bounds: [JSONValue] = []
            if let min = filter["min"]?.numberValue { bounds.append([">=", asNumber(property), .number(min)]) }
            if let max = filter["max"]?.numberValue { bounds.append(["<=", asNumber(property), .number(max)]) }
            guard !bounds.isEmpty else { return nil }
            return .array(["all", hasValue(property)] + bounds)
        }
        let values = filter["values"]?.arrayValue ?? []
        guard !values.isEmpty else { return nil }
        let member: JSONValue = ["in", asString(property), ["literal", .array(values)]]
        return filter["mode"]?.stringValue == "include" ? member : ["!", member]
    }
}

/// `data-style/color-ramps.ts`.
nonisolated enum ColorRamps {
    static let heatmap: [(id: String, stops: [String])] = [
        ("default", ["#3b82f6", "#10b981", "#facc15", "#f97316", "#ef4444"]),
        ("viridis", ["#3e4989", "#26828e", "#35b779", "#b5de2b", "#fde725"]),
        ("magma", ["#3b0f70", "#8c2981", "#de4968", "#fe9f6d", "#fcfdbf"]),
        ("blues", ["#9ecae1", "#6baed6", "#3182bd", "#08519c", "#08306b"]),
    ]

    static func heatmapExpression(_ id: String?) -> JSONValue {
        let stops = (heatmap.first { $0.id == id } ?? heatmap[0]).stops
        var expression: [JSONValue] = ["interpolate", ["linear"], ["heatmap-density"], 0, "rgba(0,0,0,0)"]
        for (index, stop) in stops.enumerated() {
            let density = Double(index + 1) / Double(stops.count)
            expression += [.number(density), .string(withAlpha(stop, ((0.4 + 0.5 * density) * 100).rounded() / 100))]
        }
        return .array(expression)
    }

    static func withAlpha(_ hex: String, _ alpha: Double) -> String {
        let value = Int(hex.dropFirst(), radix: 16) ?? 0
        return "rgba(\((value >> 16) & 255),\((value >> 8) & 255),\(value & 255),\(alpha))"
    }
}
