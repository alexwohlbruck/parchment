import UIKit

/// Maki vectors in `Icons.xcassets/maki`.
enum MakiIcon {
    static let fallback = "marker"

    /// Every icon in the pack, for the icon picker.
    static let allNames: [String] = {
        guard let url = Bundle.main.url(forResource: "maki-names", withExtension: "json"),
              let data = try? Data(contentsOf: url)
        else { return [] }
        return (try? JSONDecoder().decode([String].self, from: data)) ?? []
    }()

    /// The asset to draw for a stored name, `marker` when the pack has no such icon.
    static func assetName(_ name: String?) -> String {
        if let name, !name.isEmpty, UIImage(named: "maki/\(name)") != nil { return "maki/\(name)" }
        return "maki/\(fallback)"
    }
}
