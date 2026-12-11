import Foundation

/// `styles/v1/manifest.json`: which content-hashed file holds each style, sprite and shared file.
nonisolated struct StyleManifest: Codable, Equatable, Sendable {
    static let supportedSchema = 1
    static let fileName = "manifest.json"

    var schema: Int
    var commit: String
    var styles: [String: String]
    var sprites: [String: String]
    var files: [String: String]
    /// Each map style's proper name, by id, in the web's order.
    var styleNames: [String: String]?

    enum ParseError: Error, Equatable {
        case unsupportedSchema(Int)
    }

    /// Throws for anything that isn't a manifest this app can read, including a newer schema.
    static func parse(_ data: Data) throws -> StyleManifest {
        struct Header: Decodable { var schema: Int }
        let schema = try JSONDecoder().decode(Header.self, from: data).schema
        guard schema == supportedSchema else { throw ParseError.unsupportedSchema(schema) }
        return try JSONDecoder().decode(StyleManifest.self, from: data)
    }

    /// `styleNames` in the order the manifest lists them, which a decoded dictionary loses.
    static func orderedStyleNames(_ data: Data) -> [(id: String, name: String)] {
        guard let names = (try? JSONDecoder().decode(StyleManifest.self, from: data))?.styleNames else { return [] }
        let text = String(decoding: data, as: UTF8.self)
        guard let start = text.range(of: "\"styleNames\"")?.upperBound else { return [] }
        func position(_ id: String) -> String.Index {
            text.range(of: "\"\(id)\"", range: start..<text.endIndex)?.lowerBound ?? text.endIndex
        }
        return names.sorted { position($0.key) < position($1.key) }.map { ($0.key, $0.value) }
    }

    var layerGroupsFile: String? { files["layer-groups.json"] }
    var controlsFile: String? { files["controls.json"] }
    var overlaysFile: String? { files["overlays.json"] }
    var settingsIndexFile: String? { files["settings-index.json"] }
    var griddedCitiesFile: String? { files["gridded-cities.json"] }

    /// Every file a variant loads, or nil when the manifest doesn't list it.
    func files(for variant: StyleVariant) -> [String]? {
        guard let style = styles[variant.key], let sprite = sprites[variant.spriteKey] else { return nil }
        return [style] + Self.spriteFiles(sprite) + files.values.sorted()
    }

    /// Every file the manifest names, across all variants.
    var allFiles: Set<String> {
        Set(styles.values).union(files.values).union(sprites.values.flatMap(Self.spriteFiles))
    }

    /// The engine appends `@2x` and the extension to the sprite's base name itself.
    private static func spriteFiles(_ base: String) -> [String] {
        ["", "@2x"].flatMap { ratio in ["json", "png"].map { "\(base)\(ratio).\($0)" } }
    }
}
