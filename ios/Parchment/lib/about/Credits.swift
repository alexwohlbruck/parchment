import Foundation

nonisolated struct CreditLink: Decodable, Hashable, Identifiable {
    let name: String
    let url: URL
    var id: URL { url }
}

nonisolated struct SocialLink: Decodable, Hashable, Identifiable {
    /// The brand icon's slug, `brand-<id>` in the asset catalogue.
    let id: String
    let name: String
    let url: URL
}

nonisolated struct AboutLinks: Decodable {
    let poweredBy: [CreditLink]
    let contribute: URL
    let social: [SocialLink]
    let author: CreditLink
}

nonisolated struct Contributor: Decodable, Hashable {
    let name: String
    let creditKey: String
}

nonisolated struct OpenSourceProject: Decodable, Hashable {
    let name: String
    let url: URL
    /// SPDX expression, when known.
    let license: String?
}

nonisolated struct OpenSourceGroup: Decodable, Hashable {
    /// A product name, or nil for open data, whose heading is translated.
    let name: String?
    let platforms: [String]?
    let projects: [OpenSourceProject]
}

/// A data provider credited by one of the map's sources.
nonisolated struct MapAttribution: Hashable {
    let title: String
    let url: URL?

    /// The drawn 3D tiles' data credits first, in the engine's order, then the style's sources alphabetically.
    static func list(meshCredits: [String], sources: [MapAttribution]) -> [MapAttribution] {
        meshCredits.map { MapAttribution(title: $0, url: nil) }
            + sources.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
    }
}

/// The About screen's credits, read from the web's `lib/about/credits/*.json`, which the app bundles under `credits/`.
nonisolated enum Credits {
    static let platform = "ios"

    static let links: AboutLinks = load("links")
    static let contributors: [Contributor] = load("contributors")
    static let openSource: [OpenSourceGroup] = openSource(load("open-source"))

    /// The groups this app lists: its own and the shared ones, its own first.
    static func openSource(_ groups: [OpenSourceGroup]) -> [OpenSourceGroup] {
        groups.filter { $0.platforms?.contains(platform) ?? true }
    }

    /// Distinct projects across the groups; one shared by several counts once.
    static func projectCount(_ groups: [OpenSourceGroup]) -> Int {
        Set(groups.flatMap { $0.projects.map(\.url) }).count
    }

    /// The map's own credits, once each, leaving out providers already under Powered by.
    static func mapData(_ attributions: [MapAttribution], excluding poweredBy: [CreditLink]) -> [MapAttribution] {
        let credited = Set(poweredBy.compactMap { $0.url.host() })
        var seen = Set<String>()
        return attributions.map(closingParentheses).filter { attribution in
            guard !attribution.title.isEmpty, !credited.contains(attribution.url?.host() ?? "") else { return false }
            return seen.insert(attribution.title).inserted
        }
    }

    /// MapLibre trims punctuation from both ends of each credit, taking a closing `)` with it.
    private static func closingParentheses(_ attribution: MapAttribution) -> MapAttribution {
        let missing = attribution.title.count { $0 == "(" } - attribution.title.count { $0 == ")" }
        guard missing > 0 else { return attribution }
        return MapAttribution(title: attribution.title + String(repeating: ")", count: missing), url: attribution.url)
    }

    private static func load<T: Decodable>(_ name: String) -> T {
        guard let url = Bundle.main.url(forResource: name, withExtension: "json", subdirectory: "credits"),
              let data = try? Data(contentsOf: url),
              let value = try? JSONDecoder().decode(T.self, from: data)
        else { fatalError("credits/\(name).json is missing from the bundle") }
        return value
    }
}
