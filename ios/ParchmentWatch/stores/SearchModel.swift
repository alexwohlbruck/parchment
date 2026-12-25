import Foundation
import Observation
import ParchmentKit

/// What the watch searches for (31e): typed or dictated text, or one of the quick categories.
enum WatchSearchQuery: Hashable {
    case text(String)
    case category(WatchCategory)

    var title: String {
        switch self {
        case .text(let text): text
        case .category(let category): t(category.labelKey)
        }
    }
}

/// One search's results, near the watch's fix (else the phone's).
@Observable
final class SearchModel {
    enum State: Equatable {
        case loading
        case results([WatchSearchResult])
        case offline
    }

    let query: WatchSearchQuery
    private(set) var state: State = .loading
    private(set) var here: Coordinates?

    init(query: WatchSearchQuery) {
        self.query = query
    }

    func run(context: WatchContext?, api: ApiClient) async {
        state = .loading
        #if DEBUG
        if LaunchFixture.name != nil {
            here = WatchFixture.here
            return state = .results(WatchFixture.search(query.title))
        }
        #endif
        here = await WatchLocation.shared.here(fallback: context?.phoneLocation)
        guard let here else { return state = .offline }
        do {
            let results = switch query {
            case .text(let text): try await WatchSearchService.search(text, near: here, api: api)
            case .category(let category): try await WatchSearchService.category(category, near: here, units: WatchContextStore.shared.context?.settings.units ?? .device(), api: api)
            }
            state = .results(results)
        } catch {
            state = .offline
        }
        if case .text(let text) = query {
            WatchContextStore.shared.addRecent(.init(kind: .search, title: text, query: text))
        }
    }
}
