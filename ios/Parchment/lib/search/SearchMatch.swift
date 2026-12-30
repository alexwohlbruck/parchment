/// Port of `web/src/lib/search/search-match.ts`: where a committed search opens instead of its results list.
enum SearchMatch {
    struct Destination: Equatable {
        var route: AppRoute
        /// The place to paint the place view from while it loads.
        var seed: Place?
        /// The browse intent the route came from, whose filters the results start with.
        var browse: QueryIntent?

        /// Another results list, which stands in for the text search rather than stacking on it.
        var replacesResults: Bool {
            if case .searchResults = route { seed == nil } else { false }
        }
    }

    /// A question opens Ask when it's offered and the user lets search suggest it; otherwise it lists the results.
    static func destination(results: [SearchResult], match: String?, intent: QueryIntent?, query: String? = nil,
                            offerAsk: Bool = false) -> Destination? {
        if intent?.intent == .ask, offerAsk, let query, !query.isEmpty {
            return Destination(route: .ask(AskQuery(question: query)))
        }
        if let intent, intent.intent == .browse, let category = intent.category {
            return Destination(route: SearchResults.route(categoryId: category.id, categoryName: category.name), browse: intent)
        }
        guard let match, let result = results.first(where: { $0.id == match }) else { return nil }
        switch result.type {
        case .category:
            return Destination(route: SearchResults.route(
                categoryId: result.id, categoryName: result.title, categoryIconCategory: result.iconCategory
            ))
        case .brand:
            let brand = result.metadata.brand
            return Destination(route: SearchResults.brandRoute(brandKey: brand?.brandKey ?? result.id, brandName: brand?.name ?? result.title))
        default:
            guard let place = result.place else { return nil }
            return Destination(route: resultRoute(result, place: place), seed: place)
        }
    }

    /// `getResultPlaceRoute` for a result.
    static func resultRoute(_ result: SearchResult, place: Place) -> AppRoute {
        let isTransitStop = place.transitStop != nil || result.type == .transitStop || result.metadata.transitStop != nil
        return PlaceRoute.resultRoute(place, name: result.title, isTransitStop: isTransitStop)
    }
}
