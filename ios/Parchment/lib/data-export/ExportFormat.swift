import Foundation
import ParchmentKit

/// The web's lib/data-export/export-format.ts: one self-describing JSON document per module, versioned so an
/// importer can tell exactly what it is reading.
nonisolated enum ExportFormat {
    static let format = "parchment-export"
    static let version = 1

    /// In the order the settings list shows them.
    enum Module: String, CaseIterable, Sendable {
        case library, routes, vehicles, preferences, history, friends, integrations, osmEdits, account

        /// `osmEdits` → `osm-edits`, for file names.
        var slug: String {
            rawValue.reduce(into: "") { out, c in out += c.isUppercase ? "-" + c.lowercased() : String(c) }
        }
    }

    struct Meta: Equatable, Sendable {
        var exportedAt: String
        var appVersion: String
    }

    static func document(_ module: Module, data: JSONValue, meta: Meta) -> JSONValue {
        [
            "format": .string(format), "version": .number(Double(version)), "module": .string(module.rawValue),
            "exportedAt": .string(meta.exportedAt), "appVersion": .string(meta.appVersion), "data": data,
        ]
    }

    static func serialize(_ document: JSONValue) -> String {
        PrettyJSON.string(document) + "\n"
    }

    enum ReadError: Error, Equatable {
        case notJSON, notExport, unsupportedVersion, unknownModule, missingData
    }

    /// A module document, refusing anything this version can't read.
    static func read(_ text: String) throws(ReadError) -> (module: Module, document: JSONValue) {
        guard let document = try? JSONDecoder().decode(JSONValue.self, from: Data(text.utf8)) else { throw .notJSON }
        guard document["format"]?.stringValue == format else { throw .notExport }
        guard let version = document["version"]?.numberValue, version <= Double(Self.version) else { throw .unsupportedVersion }
        guard let module = document["module"]?.stringValue.flatMap(Module.init) else { throw .unknownModule }
        guard let data = document["data"], data != .null else { throw .missingData }
        return (module, document)
    }
}

/// `JSON.stringify(value, null, 2)`, with the export's envelope fields first and the rest sorted, so output is stable.
nonisolated enum PrettyJSON {
    private static let leading = ["format", "version", "module", "exportedAt", "appVersion", "modules", "files", "issues",
                                  "failedModules", "path", "kind", "id", "type"]

    static func string(_ value: JSONValue) -> String {
        var out = ""
        write(value, depth: 0, into: &out)
        return out
    }

    static func ordered(_ keys: Dictionary<String, JSONValue>.Keys) -> [String] {
        keys.sorted { a, b in
            let ra = leading.firstIndex(of: a) ?? leading.count, rb = leading.firstIndex(of: b) ?? leading.count
            if ra != rb { return ra < rb }
            if a == "data" || b == "data" { return b == "data" }
            return JSONText.utf16Order(a, b)
        }
    }

    private static func write(_ value: JSONValue, depth: Int, into out: inout String) {
        let pad = String(repeating: "  ", count: depth + 1), close = String(repeating: "  ", count: depth)
        switch value {
        case .array(let items) where !items.isEmpty:
            out += "[\n"
            for (index, item) in items.enumerated() {
                out += pad
                write(item, depth: depth + 1, into: &out)
                out += index < items.count - 1 ? ",\n" : "\n"
            }
            out += close + "]"
        case .object(let fields) where !fields.isEmpty:
            out += "{\n"
            let keys = ordered(fields.keys)
            for (index, key) in keys.enumerated() {
                out += pad + JSONText.quote(key) + ": "
                write(fields[key]!, depth: depth + 1, into: &out)
                out += index < keys.count - 1 ? ",\n" : "\n"
            }
            out += close + "}"
        default:
            out += JSONText.string(value)
        }
    }
}
