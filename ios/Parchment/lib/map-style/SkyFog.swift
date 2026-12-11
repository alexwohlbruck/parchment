import Foundation
import ParchmentKit

/// The style's `sky.fog-color`, the colour the web's terrain hazes into at the horizon.
nonisolated enum SkyFog {
    static func color(style json: String) -> CSSColor? {
        struct Style: Decodable {
            struct Sky: Decodable {
                var fogColor: String?
                enum CodingKeys: String, CodingKey { case fogColor = "fog-color" }
            }
            var sky: Sky?
        }
        guard let style = try? JSONDecoder().decode(Style.self, from: Data(json.utf8)),
              let fog = style.sky?.fogColor
        else { return nil }
        return CSSColor(fog)
    }
}
