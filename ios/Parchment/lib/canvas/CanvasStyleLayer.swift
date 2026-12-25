import Foundation
import ParchmentKit

/// A layer designed in the layer editor for one canvas (`saveToCanvas`): the canvas holds the layer itself, not a
/// reference to a library row, so it stays self-contained.
nonisolated enum CanvasStyleLayer {
    static func make(id: String, fields: [String: JSONValue]) -> CanvasLayer {
        var json: [String: JSONValue] = ["id": .string(id), "kind": .string(CanvasLayer.Kind.style.rawValue)]
        for key in ["name", "icon", "visible", "configuration", "engine"] { json[key] = fields[key] }
        return CanvasLayer(json)
    }

    /// The body with the layer appended, or put in place of the one with its id.
    static func upsert(_ layer: CanvasLayer, into body: [String: JSONValue]) -> [String: JSONValue] {
        var layers = body["layers"]?.arrayValue ?? []
        if let index = layers.firstIndex(where: { $0["id"]?.stringValue == layer.id }) {
            layers[index] = .object(layer.json)
        } else {
            layers.append(.object(layer.json))
        }
        var next = body
        next["layers"] = .array(layers)
        return next
    }

    /// A style layer of the canvas, as the editor reads a library row.
    static func find(_ id: String, in body: [String: JSONValue]) -> [String: JSONValue]? {
        body["layers"]?.arrayValue?.compactMap(\.objectValue).first { $0["id"]?.stringValue == id && $0["kind"]?.stringValue == CanvasLayer.Kind.style.rawValue }
    }
}
