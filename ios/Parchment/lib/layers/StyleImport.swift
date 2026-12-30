import Foundation
import ParchmentKit

/// The web's `lib/layers/editor/import.ts`: a pasted Mapbox Studio or Maputnik style, as layers the user can pick, each
/// stitched back together with its source inlined.
nonisolated enum StyleImport {
    static let supportedKinds: Set<String> = ["fill", "line", "symbol", "circle", "heatmap", "fill-extrusion", "raster", "hillshade", "background"]

    struct Candidate: Identifiable, Equatable, Sendable {
        var id: String
        var name: String
        var kind: String
        var importable: Bool
        /// Keys under `layers.editor.import.warnings`.
        var warnings: [String]
        var configuration: [String: JSONValue]
    }

    struct Parsed: Equatable, Sendable {
        var name: String?
        var candidates: [Candidate]
        var singleLayer: Bool
    }

    /// The key under `layers.editor.import.errors`.
    struct ParseError: Error, Equatable {
        let key: String
    }

    private static func usesMapboxProtocol(_ source: [String: JSONValue]) -> Bool {
        (source["url"]?.stringValue ?? "").hasPrefix("mapbox://")
            || (source["tiles"]?.arrayValue ?? []).contains { $0.stringValue?.hasPrefix("mapbox://") == true }
    }

    private static func warnings(_ layer: [String: JSONValue], _ source: [String: JSONValue]?) -> [String] {
        var warnings: [String] = []
        if let source {
            if usesMapboxProtocol(source) { warnings.append("mapboxProtocol") }
        } else {
            warnings.append("missingSource")
        }
        let layout = layer["layout"]?.objectValue ?? [:], paint = layer["paint"]?.objectValue ?? [:]
        if layout["icon-image"] != nil || paint.keys.contains(where: { $0.hasSuffix("-pattern") }) { warnings.append("spriteImage") }
        if layout["text-font"] != nil { warnings.append("customFont") }
        if !supportedKinds.contains(layer["type"]?.stringValue ?? "") { warnings.append("unsupportedType") }
        return warnings
    }

    private static func candidate(_ layer: [String: JSONValue], _ sources: [String: JSONValue]) -> Candidate {
        let sourceId = layer["source"]?.stringValue ?? ""
        let source = sourceId.isEmpty ? nil : sources[sourceId]?.objectValue
        let warnings = warnings(layer, source)
        var configuration = layer
        if var source {
            source["id"] = .string(sourceId)
            configuration["source"] = .object(source)
        } else {
            configuration["source"] = nil
        }
        let id = layer["id"]?.stringValue ?? (sourceId.isEmpty ? "layer" : sourceId)
        return Candidate(id: id, name: layer["id"]?.stringValue ?? "Imported layer", kind: layer["type"]?.stringValue ?? "unknown",
                         importable: source != nil && !warnings.contains("unsupportedType"), warnings: warnings, configuration: configuration)
    }

    static func parse(_ text: String) throws -> Parsed {
        guard let parsed = try? JSONValue(data: Data(text.utf8)), let object = parsed.objectValue else { throw ParseError(key: "invalidJson") }
        if let layers = object["layers"]?.arrayValue {
            let sources = object["sources"]?.objectValue ?? [:]
            let candidates = layers.compactMap(\.objectValue).filter { $0["type"]?.stringValue != "background" }.map { candidate($0, sources) }
            guard !candidates.isEmpty else { throw ParseError(key: "noLayers") }
            return Parsed(name: object["name"]?.stringValue, candidates: candidates, singleLayer: false)
        }
        if object["type"]?.stringValue != nil { return Parsed(candidates: [candidate(object, [:])], singleLayer: true) }
        throw ParseError(key: "notAStyle")
    }

    /// A chosen layer as a draft, keeping the style's own layer id, which its filters are written against.
    static func draft(_ candidate: Candidate) -> LayerDraft {
        var draft = LayerDraft(layer: ["name": .string(candidate.name), "configuration": .object(candidate.configuration)])
        draft.layerId = candidate.id
        return draft
    }
}
