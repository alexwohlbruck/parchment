import Foundation

/// The short credit line a map snapshot carries in place of the engine's full attribution, in the form Android's
/// snapshotter shortens to: the linked providers only, "© OpenStreetMap / MapTiler / Mapterhorn".
public nonisolated enum WidgetAttribution {
    public static let fallback = "© OpenStreetMap"

    /// From a style JSON's sources, in the file's order (a decoded dictionary would lose it).
    public static func short(styleJSON: String) -> String {
        let pattern = /"attribution"\s*:\s*("(?:[^"\\]|\\.)*")/
        return short(styleJSON.matches(of: pattern).compactMap { try? JSONDecoder().decode(String.self, from: Data($0.1.utf8)) })
    }

    /// From sources' attribution HTML, in source order.
    public static func short(_ htmls: [String]) -> String {
        var names: [String] = []
        for html in htmls {
            for name in linkTexts(html) where !names.contains(name) {
                names.append(name)
            }
        }
        names.removeAll { $0 == "OpenStreetMap" }
        names.insert("OpenStreetMap", at: 0)
        return "© " + names.joined(separator: " / ")
    }

    /// Linked names, with the copyright sign and "contributors" dropped.
    private static func linkTexts(_ html: String) -> [String] {
        let pattern = /<a\b[^>]*>(.*?)<\/a>/.ignoresCase()
        return html.matches(of: pattern).compactMap { match in
            let text = String(match.1)
                .replacing(/<[^>]+>/, with: "")
                .replacingOccurrences(of: "&copy;", with: "©")
                .replacingOccurrences(of: "©", with: "")
                .replacing(/(?i)\bcontributors\b/, with: "")
                .trimmingCharacters(in: .whitespaces)
            return text.isEmpty || text.localizedCaseInsensitiveContains("improve this map") ? nil : text
        }
    }
}
