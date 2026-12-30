import Foundation

/// `settings-index.json`, the web's `settingsIndex` without its icons.
nonisolated struct SettingsIndexPage: Decodable, Equatable, Sendable {
    let pageId: String
    var permissions: Permissions?
    var admin: Bool?
    let sections: [Section]

    struct Section: Decodable, Equatable, Sendable {
        let id: String
        let titleKey: String
        var descriptionKey: String?
        var keywords: [String]?
        var items: [Item]?
    }

    struct Item: Decodable, Equatable, Sendable {
        let titleKey: String
        var descriptionKey: String?
        var keywords: [String]?
    }

    /// The web's `PermissionRule`: one id, or `{ all }` / `{ any }`.
    struct Permissions: Decodable, Equatable, Sendable {
        var all: [String] = []
        var any: [String] = []

        init(all: [String] = [], any: [String] = []) {
            self.all = all
            self.any = any
        }

        init(from decoder: Decoder) throws {
            if let id = try? decoder.singleValueContainer().decode(String.self) {
                all = [id]
                return
            }
            let container = try decoder.container(keyedBy: CodingKeys.self)
            if let id = try? container.decode(String.self, forKey: .all) { all = [id] }
            else { all = try container.decodeIfPresent([String].self, forKey: .all) ?? [] }
            any = try container.decodeIfPresent([String].self, forKey: .any) ?? []
        }

        func allows(_ granted: Set<String>) -> Bool {
            all.allSatisfy(granted.contains) && (any.isEmpty || any.contains(where: granted.contains))
        }

        private enum CodingKeys: String, CodingKey { case all, any }
    }
}

/// One search target: a section, or an item that opens its section.
nonisolated struct SettingsSearchEntry: Hashable, Sendable {
    let pageId: String
    let sectionId: String
    let title: String
    let subtitle: String
    let haystack: String

    /// `/settings/<page>#<section>`, as the web's `navigateToSection`.
    var path: String { "/settings/\(pageId)#\(sectionId)" }
}

/// The web's `useSettingsIndex` search, limited to what the app draws.
nonisolated enum SettingsSearch {
    static let limit = 12

    /// The sections this app renders, as `page.section`. Each feature that fills a section adds it here.
    static let shippedSections: Set<String> = [
        "account.user", "account.identity", "account.security", "account.sessions", "account.passkeys",
        "behavior.language", "behavior.map-behavior", "behavior.location", "behavior.units", "behavior.battery-saver", "behavior.location-sharing",
        "behavior.home-screen", "behavior.floor-numbering",
        "navigation.modes", "navigation.trip-preference", "navigation.routing", "navigation.routing-walking", "navigation.routing-biking",
        "navigation.routing-transit", "navigation.routing-driving", "navigation.guidance", "navigation.voice", "navigation.location-marker",
        "navigation.vehicles",
        "ask.ask", "ask.ask-data", "ask.ask-history", "ask.ask-key",
        "connections.assistants", "connections.access-tokens", "connections.developers",
        "appearance.app-theme", "appearance.configuration", "appearance.controls", "appearance.style",
        "integrations.integrations", "system-integrations.system-integrations",
        "users.users", "users.roles", "users.permissions", "reports.reports",
    ]

    /// Rows of shipped sections that the app leaves out.
    static let omittedItems: Set<String> = [
        "settings.appearance.appTheme.uiTheme.title",
        "settings.appearance.appTheme.radius.title",
        "settings.appearance.appTheme.uiScale.title",
        "settings.mapSettings.style.imagery.title",
        "settings.mapSettings.controls.scale",
        "settings.mapSettings.controls.streetView",
        "settings.mapSettings.controls.locate",
        "settings.mapSettings.controls.camera",
    ]

    /// One entry per shipped section and per rendered item, in index order. `translate` is nil for a missing key.
    static func entries(_ pages: [SettingsIndexPage], granted: Set<String>,
                        translate: (String) -> String?) -> [SettingsSearchEntry] {
        pages.filter { $0.permissions?.allows(granted) ?? true }.flatMap { page in
            let pageTitle = translate("settings.\(page.pageId).title") ?? page.pageId
            return page.sections.filter { shippedSections.contains("\(page.pageId).\($0.id)") }.flatMap { section in
                let sectionTitle = translate(section.titleKey) ?? section.id
                let sectionDescription = section.descriptionKey.flatMap(translate)
                let sectionEntry = SettingsSearchEntry(
                    pageId: page.pageId, sectionId: section.id, title: sectionTitle, subtitle: pageTitle,
                    haystack: haystack(sectionTitle, sectionDescription, pageTitle, section.keywords)
                )
                let items = (section.items ?? []).filter { !omittedItems.contains($0.titleKey) }.map { item in
                    let title = translate(item.titleKey) ?? item.titleKey
                    return SettingsSearchEntry(
                        pageId: page.pageId, sectionId: section.id, title: title,
                        subtitle: pageTitle == sectionTitle ? pageTitle : "\(pageTitle) · \(sectionTitle)",
                        haystack: haystack(title, item.descriptionKey.flatMap(translate), "\(pageTitle) \(sectionTitle)", item.keywords)
                    )
                }
                return [sectionEntry] + items
            }
        }
    }

    /// The best matches first, ties in index order.
    static func search(_ query: String, in entries: [SettingsSearchEntry]) -> [SettingsSearchEntry] {
        let needle = fold(query.trimmingCharacters(in: .whitespacesAndNewlines))
        guard !needle.isEmpty else { return [] }
        let ranked = entries.enumerated().compactMap { index, entry in
            rank(needle, entry).map { (rank: $0, index: index, entry: entry) }
        }
        return ranked.sorted { ($0.rank, $0.index) < ($1.rank, $1.index) }.prefix(limit).map(\.entry)
    }

    private static func rank(_ needle: String, _ entry: SettingsSearchEntry) -> Int? {
        let title = fold(entry.title)
        let haystack = fold(entry.haystack)
        if title.hasPrefix(needle) { return 1 }
        if words(title).contains(where: { $0.hasPrefix(needle) }) { return 2 }
        if title.contains(needle) { return 3 }
        if needle.split(separator: " ").allSatisfy({ haystack.contains($0) }) { return 4 }
        let letters = needle.filter { $0 != " " }
        if words(title).contains(where: { isSubsequence(letters, of: $0) }) { return 5 }
        return nil
    }

    private static func words(_ text: String) -> [Substring] {
        text.split { !$0.isLetter && !$0.isNumber }
    }

    private static func isSubsequence(_ needle: String, of haystack: Substring) -> Bool {
        var rest = needle[...]
        for character in haystack where character == rest.first {
            rest = rest.dropFirst()
            if rest.isEmpty { return true }
        }
        return rest.isEmpty
    }

    static func fold(_ text: String) -> String {
        text.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil).lowercased()
    }

    private static func haystack(_ title: String, _ description: String?, _ context: String, _ keywords: [String]?) -> String {
        ([title, description ?? "", context] + (keywords ?? [])).filter { !$0.isEmpty }.joined(separator: " ").lowercased()
    }
}
