import UIKit

/// Maki vectors in `Icons.xcassets/maki`.
enum MakiIcon {
    static let fallback = "marker"

    /// The asset to draw for a stored name, `marker` when the pack has no such icon.
    static func assetName(_ name: String?) -> String {
        if let name, !name.isEmpty, UIImage(named: "maki/\(name)") != nil { return "maki/\(name)" }
        return "maki/\(fallback)"
    }
}
