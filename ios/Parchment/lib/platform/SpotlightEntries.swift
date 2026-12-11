import Foundation
import ParchmentKit

/// Saved routes, canvases and recent searches as system search items: a title, what kind of thing it is, and the path a
/// tap opens. Archived and unreadable items stay out, and so do Ask questions.
enum SpotlightEntries {
    nonisolated enum Kind: String, Sendable, CaseIterable {
        case route, canvas, recent

        var labelKey: String { "platform.search.\(self)" }
    }

    struct Entry: Equatable, Sendable {
        var path: String
        var title: String
        var kind: Kind
    }

    static let recentLimit = 20

    static func make(routes: [SavedRoute], canvases: [SavedCanvas], searches: [RecentSearchEntry]) -> [Entry] {
        self.routes(routes) + self.canvases(canvases) + recents(searches)
    }

    static func routes(_ routes: [SavedRoute]) -> [Entry] {
        routes.compactMap { route in
            guard !route.isArchived, !route.isUnreadable, let name = route.name?.trimmed.nilIfEmpty else { return nil }
            return Entry(path: RouteParser.path(for: .routeDetail(id: route.id)), title: name, kind: .route)
        }
    }

    static func canvases(_ canvases: [SavedCanvas]) -> [Entry] {
        canvases.compactMap { canvas in
            guard !canvas.isArchived, !canvas.undecryptable, let name = canvas.metadata.name?.trimmed.nilIfEmpty else { return nil }
            return Entry(path: RouteParser.path(for: .canvasEditor(id: canvas.id)), title: name, kind: .canvas)
        }
    }

    /// Newest first, one item per search.
    static func recents(_ searches: [RecentSearchEntry]) -> [Entry] {
        var seen = Set<String>()
        return searches.compactMap { entry -> Entry? in
            guard let route = route(entry), let title = entry.query.trimmed.nilIfEmpty, seen.insert(entry.identity).inserted else { return nil }
            return Entry(path: RouteParser.path(for: route), title: title, kind: .recent)
        }
        .prefix(recentLimit).map { $0 }
    }

    /// The results page a recent search opens again.
    static func route(_ entry: RecentSearchEntry) -> AppRoute? {
        switch entry.kind {
        case .ask: nil
        case .category: entry.categoryId.map { SearchResults.route(categoryId: $0, categoryName: entry.query, categoryIconCategory: entry.iconCategory) }
        case .brand: entry.brandKey.map { SearchResults.brandRoute(brandKey: $0, brandName: entry.brandName ?? entry.query) }
        case .text, nil: entry.query.trimmed.nilIfEmpty.map { SearchResults.route(query: $0) }
        }
    }
}

private extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
}
