import Foundation

/// The style's `parchment:deck-palette` metadata: deck and tunnel colours by material name.
nonisolated enum DeckPalette {
    static func colors(style json: String) -> [String: CSSColor] {
        struct Style: Decodable {
            struct Metadata: Decodable {
                var palette: [String: [Double]]?
                enum CodingKeys: String, CodingKey { case palette = "parchment:deck-palette" }
            }
            var metadata: Metadata?
        }
        guard let style = try? JSONDecoder().decode(Style.self, from: Data(json.utf8)),
              let palette = style.metadata?.palette
        else { return [:] }
        return palette.compactMapValues { rgb in
            rgb.count == 3 ? CSSColor(red: rgb[0], green: rgb[1], blue: rgb[2]) : nil
        }
    }
}
