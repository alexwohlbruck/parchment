import Foundation
import ParchmentKit

/// The web's `style-spec-catalogue.ts`, read from the JSON `scripts/export-native-style-catalogue.ts` writes: the style
/// properties worth a control, grouped into sections per layer type.
nonisolated struct StyleCatalogue: Sendable {
    struct Property: Identifiable, Equatable, Sendable {
        var key: String
        /// `paint` or `layout`.
        var bag: String
        var section: String
        /// `color`, `number`, `range`, `select`, `boolean`, `text`, `point`, `numbers` or `strings`.
        var control: String
        var label: String
        var hint: String?
        var defaultValue: JSONValue?
        var min: Double?
        var max: Double?
        var step: Double?
        var unit: String?
        var options: [String]
        var id: String { key }

        init?(json: JSONValue) {
            guard let key = json["key"]?.stringValue, let bag = json["bag"]?.stringValue, let section = json["section"]?.stringValue,
                  let control = json["control"]?.stringValue else { return nil }
            self.key = key
            self.bag = bag
            self.section = section
            self.control = control
            label = json["label"]?.stringValue ?? key
            hint = json["hint"]?.stringValue
            defaultValue = json["default"]
            min = json["min"]?.numberValue
            max = json["max"]?.numberValue
            step = json["step"]?.numberValue
            unit = json["unit"]?.stringValue
            options = (json["options"]?.arrayValue ?? []).compactMap(\.stringValue)
        }
    }

    let sourceKinds: [String]
    private let kindsBySource: [String: [String]]
    private let sectionsByKind: [String: [String]]
    private let propertiesByKind: [String: [Property]]

    static let shared: StyleCatalogue = {
        guard let url = Bundle.main.url(forResource: "style-spec-catalogue", withExtension: "json"),
              let data = try? Data(contentsOf: url), let json = try? JSONValue(data: data) else { return StyleCatalogue(json: .object([:])) }
        return StyleCatalogue(json: json)
    }()

    init(json: JSONValue) {
        func strings(_ value: JSONValue?) -> [String] { (value?.arrayValue ?? []).compactMap(\.stringValue) }
        sourceKinds = strings(json["sourceKinds"])
        kindsBySource = (json["layerKindsBySource"]?.objectValue ?? [:]).mapValues(strings)
        sectionsByKind = (json["sections"]?.objectValue ?? [:]).mapValues(strings)
        propertiesByKind = (json["properties"]?.objectValue ?? [:]).mapValues { ($0.arrayValue ?? []).compactMap(Property.init(json:)) }
    }

    /// Which layer types make sense on a source type.
    func layerKinds(for source: String) -> [String] { kindsBySource[source] ?? [] }

    func sections(_ kind: String) -> [String] { sectionsByKind[kind] ?? [] }

    func properties(_ kind: String, section: String) -> [Property] { (propertiesByKind[kind] ?? []).filter { $0.section == section } }

    /// A value a control can't show: an expression (an array led by an operator) or a stops function.
    static func isExpression(_ value: JSONValue?) -> Bool {
        switch value {
        case .array(let items)?: items.first?.stringValue != nil
        case .object(let object)?: object["stops"] != nil
        default: false
        }
    }

    /// The layer type that will draw a GeoJSON document: polygons fill, lines line, points circle, by majority.
    static func inferLayerKind(_ document: JSONValue) -> String? {
        var counts: [String: Int] = [:]
        var order: [String] = []
        func tally(_ geometry: JSONValue?) {
            guard let type = geometry?["type"]?.stringValue else { return }
            if type == "GeometryCollection" {
                (geometry?["geometries"]?.arrayValue ?? []).forEach(tally)
                return
            }
            let kind = type.contains("Polygon") ? "fill" : type.contains("LineString") ? "line" : type.contains("Point") ? "circle" : nil
            guard let kind else { return }
            if counts[kind] == nil { order.append(kind) }
            counts[kind, default: 0] += 1
        }
        func visit(_ node: JSONValue) {
            guard case .object = node else { return }
            if let features = node["features"]?.arrayValue {
                features.forEach(visit)
            } else if let geometry = node["geometry"], geometry != .null {
                tally(geometry)
            } else {
                tally(node)
            }
        }
        visit(document)
        return order.max { counts[$0]! < counts[$1]! || (counts[$0]! == counts[$1]! && order.firstIndex(of: $0)! > order.firstIndex(of: $1)!) }
    }
}
