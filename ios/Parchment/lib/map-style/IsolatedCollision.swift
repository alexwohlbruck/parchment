import Foundation

/// `controls.json`'s `isolatedCollisionLayers`: symbol layers that declutter only among themselves, as the web's
/// `ISOLATED_COLLISION_LAYERS` map option sets them.
nonisolated enum IsolatedCollision {
    static func layers(controls data: Data) throws -> [String] {
        struct Controls: Decodable { var isolatedCollisionLayers: [String]? }
        return try JSONDecoder().decode(Controls.self, from: data).isolatedCollisionLayers ?? []
    }
}
