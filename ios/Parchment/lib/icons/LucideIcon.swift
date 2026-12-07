import Foundation

/// Lucide glyphs in the bundled font, looked up by the names the web's `resolveLucideIcon` accepts.
nonisolated enum LucideIcon {
    static let fontName = "lucide"
    static let fallback = "Folder"

    private static let codepoints: [String: UInt32] = {
        guard let url = Bundle.main.url(forResource: "lucide-names", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let table = try? JSONDecoder().decode([String: UInt32].self, from: data)
        else { return [:] }
        return table
    }()

    /// Every glyph the font has, for the icon picker.
    static var allNames: [String] { codepoints.keys.sorted() }

    /// `TrainFront`, `TrainFrontIcon` and `LucideTrainFront` name the same glyph.
    static func normalizedName(_ name: String) -> String {
        var key = Substring(name)
        if key.hasSuffix("Icon") { key = key.dropLast(4) }
        if key.hasPrefix("Lucide") { key = key.dropFirst(6) }
        return String(key)
    }

    static func codepoint(_ name: String?) -> UInt32? {
        name.flatMap { codepoints[normalizedName($0)] }
    }

    /// A kebab-case name (`credit-card`) as the PascalCase key the table uses (`CreditCard`).
    static func pascalCase(_ kebab: String) -> String {
        kebab.split(separator: "-").map { $0.prefix(1).uppercased() + $0.dropFirst() }.joined()
    }

    /// The glyph as text in the Lucide font, `Folder` for a name the font lacks.
    static func glyph(_ name: String?) -> String {
        let scalar = (codepoint(name) ?? codepoints[fallback]).flatMap(Unicode.Scalar.init)
        return scalar.map { String(Character($0)) } ?? ""
    }
}
