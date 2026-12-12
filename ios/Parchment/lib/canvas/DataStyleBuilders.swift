import Foundation
import ParchmentKit

/// `data-style/color-ramps.ts`: the value ramps and the category palette.
nonisolated enum ValueRamps {
    struct Ramp: Hashable, Sendable {
        var id: String
        var sequential: Bool
        var stops: [String]
    }

    static let all: [Ramp] = [
        Ramp(id: "blues", sequential: true, stops: ["#f7fbff", "#deebf7", "#c6dbef", "#9ecae1", "#6baed6", "#4292c6", "#2171b5", "#08519c", "#08306b"]),
        Ramp(id: "orange-red", sequential: true, stops: ["#fff7ec", "#fee8c8", "#fdd49e", "#fdbb84", "#fc8d59", "#ef6548", "#d7301f", "#b30000", "#7f0000"]),
        Ramp(id: "greens", sequential: true, stops: ["#f7fcf5", "#e5f5e0", "#c7e9c0", "#a1d99b", "#74c476", "#41ab5d", "#238b45", "#006d2c", "#00441b"]),
        Ramp(id: "purples", sequential: true, stops: ["#fcfbfd", "#efedf5", "#dadaeb", "#bcbddc", "#9e9ac8", "#807dba", "#6a51a3", "#54278f", "#3f007d"]),
        Ramp(id: "yellow-blue", sequential: true, stops: ["#ffffd9", "#edf8b1", "#c7e9b4", "#7fcdbb", "#41b6c4", "#1d91c0", "#225ea8", "#253494", "#081d58"]),
        Ramp(id: "viridis", sequential: true, stops: ["#fde725", "#b5de2b", "#6ece58", "#35b779", "#1f9e89", "#26828e", "#31688e", "#3e4989", "#482878", "#440154"]),
        Ramp(id: "blue-red", sequential: false, stops: ["#2166ac", "#4393c3", "#92c5de", "#d1e5f0", "#f7f7f7", "#fddbc7", "#f4a582", "#d6604d", "#b2182b"]),
        Ramp(id: "purple-orange", sequential: false, stops: ["#542788", "#8073ac", "#b2abd2", "#d8daeb", "#f7f7f7", "#fee0b6", "#fdb863", "#e08214", "#b35806"]),
        Ramp(id: "teal-brown", sequential: false, stops: ["#01665e", "#35978f", "#80cdc1", "#c7eae5", "#f5f5f5", "#f6e8c3", "#dfc27d", "#bf812d", "#8c510a"]),
    ]
    static let defaultRamp = "blues"
    static let categoryPalette = ["#2a78d6", "#eb6834", "#1baf7a", "#eda100", "#e87ba4", "#008300", "#6250d6", "#e34948"]

    static func find(_ id: String?) -> Ramp { all.first { $0.id == id } ?? all[0] }

    private static func rgb(_ hex: String) -> [Double] {
        let value = Int(hex.dropFirst(), radix: 16) ?? 0
        return [Double((value >> 16) & 255), Double((value >> 8) & 255), Double(value & 255)]
    }

    static func color(_ stops: [String], at t: Double) -> String {
        let position = min(1, max(0, t)) * Double(stops.count - 1)
        let index = min(stops.count - 2, Int(position.rounded(.down)))
        let local = position - Double(index)
        let from = rgb(stops[index]), to = rgb(stops[index + 1])
        return "#" + (0..<3).map { String(format: "%02x", Int((from[$0] + (to[$0] - from[$0]) * local).rounded())) }.joined()
    }

    /// `sampleRamp`: a sequential ramp skips its palest 15 %.
    static func sample(_ ramp: Ramp, _ count: Int) -> [String] {
        guard count > 1 else { return [color(ramp.stops, at: 1)] }
        let start = ramp.sequential ? 0.15 : 0
        return (0..<count).map { color(ramp.stops, at: start + (1 - start) * Double($0) / Double(count - 1)) }
    }
}

/// `data-style/classify.ts`: class breaks by quantile, equal interval or Jenks natural breaks.
nonisolated enum Classify {
    private static let jenksSample = 1000

    static func breaks(_ values: [Double], method: String, classes: Int) -> [Double] {
        let sorted = values.filter(\.isFinite).sorted()
        guard let first = sorted.first, let last = sorted.last else { return [] }
        if first == last { return [first, first] }
        let count = max(1, min(classes, sorted.count))
        let edges = switch method {
        case "equal": equal(sorted, count)
        case "jenks": jenks(sorted, count)
        default: quantile(sorted, count)
        }
        return tidy(edges)
    }

    private static func tidy(_ edges: [Double]) -> [Double] {
        var thresholds: [Double] = []
        for (i, edge) in edges.dropLast().enumerated() where i == 0 || edge > edges[i - 1] { thresholds.append(edge) }
        return thresholds + [edges[edges.count - 1]]
    }

    private static func equal(_ sorted: [Double], _ classes: Int) -> [Double] {
        let min = sorted[0], max = sorted[sorted.count - 1], step = (max - min) / Double(classes)
        return [min] + (1..<classes).map { min + step * Double($0) } + [max]
    }

    private static func quantile(_ sorted: [Double], _ classes: Int) -> [Double] {
        [sorted[0]] + (1..<max(1, classes)).map { sorted[($0 * sorted.count) / classes] } + [sorted[sorted.count - 1]]
    }

    private static func sample(_ sorted: [Double], _ size: Int) -> [Double] {
        guard sorted.count > size else { return sorted }
        return (0..<size).map { sorted[Int((Double($0 * (sorted.count - 1)) / Double(size - 1)).rounded())] }
    }

    private static func jenks(_ sorted: [Double], _ classes: Int) -> [Double] {
        let data = sample(sorted, jenksSample), n = data.count
        var lower = [[Int]](repeating: [Int](repeating: 0, count: classes + 1), count: n + 1)
        var variance = [[Double]](repeating: [Double](repeating: .infinity, count: classes + 1), count: n + 1)
        for j in 1...classes {
            lower[1][j] = 1
            variance[1][j] = 0
        }
        if n >= 2 {
            for l in 2...n {
                var sum = 0.0, squares = 0.0, weight = 0.0, v = 0.0
                for m in 1...l {
                    let lowerIndex = l - m + 1, value = data[lowerIndex - 1]
                    weight += 1
                    sum += value
                    squares += value * value
                    v = squares - sum * sum / weight
                    let previous = lowerIndex - 1
                    if previous != 0, classes >= 2 {
                        for j in 2...classes where variance[l][j] >= v + variance[previous][j - 1] {
                            lower[l][j] = lowerIndex
                            variance[l][j] = v + variance[previous][j - 1]
                        }
                    }
                }
                lower[l][1] = 1
                variance[l][1] = v
            }
        }
        var edges = [Double](repeating: 0, count: classes + 1)
        edges[classes] = data[n - 1]
        edges[0] = data[0]
        var k = n
        if classes >= 2 {
            for j in stride(from: classes, through: 2, by: -1) {
                let index = lower[k][j] - 1
                edges[j - 1] = data[max(0, index)]
                k = index
            }
        }
        return edges
    }
}

/// `data-style/property-profile.ts`: what each property of a data layer holds.
nonisolated struct PropertyProfile: Equatable, Sendable {
    var name: String
    var numeric: Bool
    var filled: Int
    var distinct: Int
    var values: [(value: String, count: Int)]
    var min: Double
    var max: Double

    static func == (a: PropertyProfile, b: PropertyProfile) -> Bool { a.name == b.name && a.filled == b.filled && a.distinct == b.distinct }

    private static let sampleSize = 5000
    private static let identifier = try! NSRegularExpression(pattern: "(^|_|\\b)(id|fid|gid|objectid|uuid|code|fips|iso|geoid|zip)$|^(id|fid)_", options: .caseInsensitive)
    private static let coordinate = try! NSRegularExpression(pattern: "^(lat|lon|lng|latitude|longitude|x|y|easting|northing)$", options: .caseInsensitive)
    private static let measure = try! NSRegularExpression(pattern: "pop|density|rate|percent|pct|share|income|gdp|value|count|total|amount|price|score|area|age|median|mean|sum", options: .caseInsensitive)

    private static func matches(_ regex: NSRegularExpression, _ text: String) -> Bool {
        regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
    }

    static func number(_ value: JSONValue?) -> Double? {
        switch value {
        case .number(let n): n.isFinite ? n : nil
        case .string(let s): s.trimmingCharacters(in: .whitespaces).isEmpty ? nil : Double(s).flatMap { $0.isFinite ? $0 : nil }
        default: nil
        }
    }

    private static func text(_ value: JSONValue) -> String? {
        switch value {
        case .string(let s): s.isEmpty ? nil : s
        case .number(let n): n == n.rounded() && abs(n) < 1e15 ? String(Int(n)) : String(n)
        case .bool(let b): String(b)
        default: nil
        }
    }

    /// `profileProperties`, sampled to 5,000 features; nested values are skipped.
    static func profiles(_ features: [JSONValue]) -> [PropertyProfile] {
        let step = Swift.max(1, features.count / sampleSize)
        var order: [String] = []
        var columns: [String: [JSONValue]] = [:]
        for index in stride(from: 0, to: features.count, by: step) {
            for (key, value) in features[index]["properties"]?.objectValue ?? [:] {
                if case .object = value { continue }
                if case .array = value { continue }
                if columns[key] == nil { columns[key] = []; order.append(key) }
                if text(value) != nil { columns[key]!.append(value) }
            }
        }
        return order.map { name in
            let column = columns[name] ?? []
            var counts: [String: Int] = [:], firstSeen: [String] = []
            var numbers = 0, low = Double.infinity, high = -Double.infinity
            for value in column {
                let key = text(value) ?? ""
                if counts[key] == nil { firstSeen.append(key) }
                counts[key, default: 0] += 1
                guard let n = number(value) else { continue }
                numbers += 1
                low = Swift.min(low, n)
                high = Swift.max(high, n)
            }
            let values = firstSeen.map { ($0, counts[$0]!) }.enumerated().sorted { a, b in
                a.element.1 != b.element.1 ? a.element.1 > b.element.1 : a.offset < b.offset
            }.map(\.element)
            return PropertyProfile(name: name, numeric: !column.isEmpty && Double(numbers) / Double(column.count) >= 0.9, filled: column.count,
                                   distinct: counts.count, values: values, min: low, max: high)
        }
    }

    static func numericValues(_ features: [JSONValue], _ property: String) -> [Double] {
        features.compactMap { number($0["properties"]?[property]) }
    }

    func isGraduatable(_ featureCount: Int) -> Bool {
        guard numeric, max > min, !Self.matches(Self.identifier, name), !Self.matches(Self.coordinate, name) else { return false }
        guard Double(filled) >= Double(featureCount) * 0.5 else { return false }
        return distinct >= Swift.min(5, featureCount)
    }

    func isCategorical(_ featureCount: Int) -> Bool {
        if numeric, distinct > 12 { return false }
        guard !Self.matches(Self.identifier, name), !Self.matches(Self.coordinate, name), Double(filled) >= Double(featureCount) * 0.5 else { return false }
        return distinct >= 2 && distinct <= 12 && distinct < filled
    }

    var isMeasure: Bool { Self.matches(Self.measure, name) }
}

/// `data-style-builders.ts` and the render helpers of `data-presets.ts`.
nonisolated enum DataStyleBuilders {
    static let defaultClasses = 5
    static let classRange = 3...7
    static let defaultSizeRange: [Double] = [4, 24]
    static let otherColor = "#a1a1aa"

    static func defaultStyle(_ render: String) -> [String: JSONValue] {
        let defaults: [String: (Double, Double)] = ["points": (6, 0.9), "lines": (3, 0.9), "shapes": (2, 0.35), "heatmap": (30, 0.8)]
        let (size, opacity) = defaults[render] ?? defaults["points"]!
        return ["color": "#2563eb", "size": .number(size), "opacity": .number(opacity)]
    }

    static func countGeometries(_ features: [JSONValue]) -> [String: Int] {
        var counts: [String: Int] = [:]
        for feature in features { if let type = feature["geometry"]?["type"]?.stringValue { counts[type, default: 0] += 1 } }
        return counts
    }

    static func inferRender(_ counts: [String: Int]) -> String {
        let points = (counts["Point"] ?? 0) + (counts["MultiPoint"] ?? 0)
        let lines = (counts["LineString"] ?? 0) + (counts["MultiLineString"] ?? 0)
        let polygons = (counts["Polygon"] ?? 0) + (counts["MultiPolygon"] ?? 0)
        if polygons >= points, polygons >= lines, polygons > 0 { return "shapes" }
        if lines >= points, lines > 0 { return "lines" }
        return "points"
    }

    /// The renders a layer's geometry allows (`countGeometries` for Draw as).
    static func allowedRenders(_ counts: [String: Int]) -> [String] {
        let points = (counts["Point"] ?? 0) + (counts["MultiPoint"] ?? 0) > 0
        let lines = (counts["LineString"] ?? 0) + (counts["MultiLineString"] ?? 0) > 0
        let polygons = (counts["Polygon"] ?? 0) + (counts["MultiPolygon"] ?? 0) > 0
        var renders: [String] = []
        if points { renders.append("points") }
        if lines { renders.append("lines") }
        if polygons { renders.append("shapes") }
        if points { renders.append("heatmap") }
        return renders.isEmpty ? DataPresets.renders : renders
    }

    static func categoryColorBy(_ features: [JSONValue], _ property: String, previous: JSONValue? = nil) -> JSONValue {
        let profile = PropertyProfile.profiles(features).first { $0.name == property }
        var kept: [String: String] = [:]
        if previous?["kind"]?.stringValue == "category", previous?["property"]?.stringValue == property {
            for category in previous?["categories"]?.arrayValue ?? [] {
                if let value = category["value"]?.stringValue, let color = category["color"]?.stringValue { kept[value] = color }
            }
        }
        let top = (profile?.values ?? []).prefix(ValueRamps.categoryPalette.count)
        let categories: [JSONValue] = top.enumerated().map { index, item in
            ["value": .string(item.value), "color": .string(kept[item.value] ?? ValueRamps.categoryPalette[index])]
        }
        let other = previous?["kind"]?.stringValue == "category" ? previous?["otherColor"] ?? .string(otherColor) : .string(otherColor)
        return ["kind": "category", "property": .string(property), "palette": "default", "categories": .array(categories),
                "otherColor": other, "hasOther": .bool((profile?.distinct ?? 0) > top.count)]
    }

    static func valueColorBy(_ features: [JSONValue], _ property: String, ramp: String = ValueRamps.defaultRamp, method: String = "quantile",
                             classes: Int = defaultClasses) -> JSONValue {
        let breaks = Classify.breaks(PropertyProfile.numericValues(features, property), method: method, classes: classes)
        let colors = ValueRamps.sample(ValueRamps.find(ramp), max(1, breaks.count - 1))
        return ["kind": "value", "property": .string(property), "ramp": .string(ramp), "method": .string(method),
                "breaks": .array(breaks.map(JSONValue.number)), "colors": .array(colors.map(JSONValue.string))]
    }

    static func sizeBy(_ features: [JSONValue], _ property: String) -> JSONValue {
        let values = PropertyProfile.numericValues(features, property)
        return ["property": .string(property), "domain": [.number(values.min() ?? 0), .number(values.max() ?? 0)],
                "range": .array(defaultSizeRange.map(JSONValue.number))]
    }

    static func pickMeasure(_ profiles: [PropertyProfile], _ count: Int) -> PropertyProfile? {
        let ranked = profiles.enumerated().sorted { a, b in
            a.element.isMeasure != b.element.isMeasure ? a.element.isMeasure : a.offset < b.offset
        }.map(\.element)
        return ranked.first { $0.isGraduatable(count) }
    }

    static func pickCategory(_ profiles: [PropertyProfile], _ count: Int) -> PropertyProfile? {
        profiles.first { $0.isCategorical(count) }
    }

    /// `autoDataStyle`: a measure sizes points and colours lines and shapes; a category colours.
    static func autoStyle(_ features: [JSONValue], render: String, base: [String: JSONValue]) -> [String: JSONValue] {
        guard render != "heatmap", features.count >= 2 else { return base }
        let profiles = PropertyProfile.profiles(features)
        let measure = pickMeasure(profiles, features.count), category = pickCategory(profiles, features.count)
        var style = base
        if render == "points" {
            if let measure { style["sizeBy"] = sizeBy(features, measure.name) }
            if let category { style["colorBy"] = categoryColorBy(features, category.name) }
            return style
        }
        let colorBy = measure.map { valueColorBy(features, $0.name) } ?? category.map { categoryColorBy(features, $0.name) }
        guard let colorBy else { return base }
        style["colorBy"] = colorBy
        if render == "shapes" {
            style["opacity"] = 0.75
            style["size"] = 1
        }
        return style
    }
}
