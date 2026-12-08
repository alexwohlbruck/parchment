import Foundation

/// `data-style/legend.ts`: what a styled data layer's legend shows.
nonisolated enum DataLegend: Equatable {
    struct Item: Equatable, Hashable {
        var color: String
        var label: String
    }

    case simple(color: String)
    case category(property: String, items: [Item], other: String?)
    case value(property: String, items: [Item])
    case heatmap(stops: [String])

    /// Whether the layer is coloured or sized by a property, or a heatmap: the ones a legend explains.
    static func explains(_ layer: CanvasLayer) -> Bool {
        let style = layer.style ?? [:]
        return layer.render == "heatmap" || (style["colorBy"] ?? .null) != .null || (style["sizeBy"] ?? .null) != .null
    }

    static func of(_ layer: CanvasLayer, color resolve: (String) -> String = { $0 }, locale: Locale = .current) -> DataLegend {
        let style = layer.style ?? [:]
        if layer.render == "heatmap" {
            return .heatmap(stops: (ColorRamps.heatmap.first { $0.id == style["heatmapRamp"]?.stringValue } ?? ColorRamps.heatmap[0]).stops)
        }
        let colorBy = style["colorBy"]
        let property = colorBy?["property"]?.stringValue ?? ""
        switch colorBy?["kind"]?.stringValue {
        case "category":
            let items = (colorBy?["categories"]?.arrayValue ?? []).map {
                Item(color: resolve($0["color"]?.stringValue ?? DataPresets.otherColor), label: $0["value"]?.stringValue ?? "")
            }
            let other = colorBy?["hasOther"]?.boolValue == true ? resolve(colorBy?["otherColor"]?.stringValue ?? DataPresets.otherColor) : nil
            return .category(property: property, items: items, other: other)
        case "value":
            let labels = classLabels(colorBy?["breaks"]?.arrayValue?.compactMap(\.numberValue) ?? [], locale: locale)
            let colors = colorBy?["colors"]?.arrayValue?.compactMap(\.stringValue) ?? []
            return .value(property: property, items: colors.enumerated().map { Item(color: resolve($1), label: $0 < labels.count ? labels[$0] : "") })
        default:
            return .simple(color: resolve(style["color"]?.stringValue ?? "#2563eb"))
        }
    }

    static func formatClass(_ value: Double, locale: Locale = .current) -> String {
        let magnitude = abs(value)
        if magnitude >= 10_000 { return value.formatted(.number.notation(.compactName).precision(.significantDigits(1...3)).locale(locale)) }
        if magnitude < 1 { return value.formatted(.number.precision(.significantDigits(1...3)).locale(locale)) }
        return value.formatted(.number.precision(.fractionLength(0...1)).locale(locale))
    }

    static func classLabels(_ breaks: [Double], locale: Locale = .current) -> [String] {
        guard breaks.count > 1 else { return [] }
        return (0..<(breaks.count - 1)).map { index in
            let low = breaks[index], high = breaks[index + 1]
            let from = formatClass(low, locale: locale)
            return low == high ? from : "\(from) – \(formatClass(high, locale: locale))"
        }
    }

    /// Data layers that show, topmost first.
    static func visibleDataLayers(_ body: CanvasBody) -> [CanvasLayer] {
        CanvasStack.drawOrder(CanvasStack.entries(body)).compactMap { entry -> CanvasLayer? in
            guard entry.visible, case .layer(let layer) = entry.item, layer.kind == .data else { return nil }
            return layer
        }.reversed()
    }
}
