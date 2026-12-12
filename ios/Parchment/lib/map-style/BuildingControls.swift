import Foundation
import ParchmentKit

/// `controls.json`'s `buildings3d`: the extrusion paint that raises the buildings, and the paint that flattens them.
nonisolated struct BuildingControls: Decodable, Equatable, Sendable {
    var layer: String
    var on: [String: JSONValue]
    var off: [String: JSONValue]

    static func parse(controls data: Data) throws -> BuildingControls {
        struct Controls: Decodable { var buildings3d: BuildingControls }
        return try JSONDecoder().decode(Controls.self, from: data).buildings3d
    }

    func paint(_ on: Bool) -> [String: JSONValue] { on ? self.on : off }

    /// A style-spec property name as the engine's layer key: `fill-extrusion-height` → `fillExtrusionHeight`.
    static func engineKey(_ property: String) -> String {
        let parts = property.split(separator: "-")
        return parts.enumerated().map { $0.offset == 0 ? String($0.element) : $0.element.capitalized }.joined()
    }
}
