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

    var layerGroupsFile: String? { files["layer-groups.json"] }
    var controlsFile: String? { files["controls.json"] }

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
