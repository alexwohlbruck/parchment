import ParchmentKit

/// The results view's pure rules, from `web/src/stores/search.store.ts` and `web/src/views/search/Search.vue`.
nonisolated enum SearchPaging {
    /// Share of the view that has to be new before a moved map searches again.
    static let refreshThreshold = 0.3

    /// The header title for a category search: the route's name, the store's, else the id's last segment as words.
    static func categoryTitle(categoryId: String?, categoryName: String?, storeName: String?) -> String {
        if let categoryName = categoryName?.nilIfEmpty { return categoryName }
        if let storeName = storeName?.nilIfEmpty { return storeName }
        guard let categoryId = categoryId?.nilIfEmpty else { return "" }
        let last = categoryId.split(separator: "/", omittingEmptySubsequences: false).last.map(String.init)?.nilIfEmpty ?? categoryId
        return last.formattedWord
    }

    /// A page appended to the list, without the ones already listed.
    static func append(_ page: [Place], to results: [Place]) -> [Place] {
        let listed = Set(results.map(\.id))
        return results + page.filter { !listed.contains($0.id) }
    }

    /// The last search returned all it was allowed to, so the area may hold more.
    static func hitMaxResults(count: Int, maxResults: Int?) -> Bool {
        guard let maxResults else { return false }
        return count >= maxResults
    }

    /// `shouldMapRefresh`: only against a baseline, when the last search was capped or enough of the view is new.
    static func shouldRefresh(baseline: MapBounds?, current: MapBounds?, hitMaxResults: Bool) -> Bool {
        guard let baseline, let current else { return false }
        return hitMaxResults || MapBoundsMath.newViewFraction(previous: baseline, current: current) > refreshThreshold
    }
}
