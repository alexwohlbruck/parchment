import Foundation
import Observation

/// The suggestions for what the user is typing, as the palette's Search command fetches them: 150 ms after the last
/// keystroke, the newest request winning, with a spinner only once one has run for 400 ms.
@Observable
final class SearchSuggestionsModel {
    static let debounce: Duration = .milliseconds(150)
    static let spinnerDelay: Duration = .milliseconds(400)

    private var typedGroups: [SearchSuggestions.Group] = []
    /// A filtered browse the query asks for, offered above the rest.
    private(set) var browse: QueryIntent?
    private(set) var isLoading = false
    private(set) var hasTypedQuery = false

    @ObservationIgnored private var task: Task<Void, Never>?
    @ObservationIgnored private let search: SearchService
    @ObservationIgnored private let map: MapStore
    @ObservationIgnored private let bookmarks: BookmarksStore

    init(search: SearchService = .shared, map: MapStore = .shared, bookmarks: BookmarksStore = .shared) {
        self.search = search
        self.map = map
        self.bookmarks = bookmarks
    }

    /// The empty query's groups follow the saved places as they load.
    var groups: [SearchSuggestions.Group] {
        hasTypedQuery ? typedGroups : SearchSuggestions.empty(frequents: bookmarks.frequents)
    }

    var isEmpty: Bool { hasTypedQuery && !isLoading && groups.isEmpty && browse == nil }

    func update(_ query: String) {
        task?.cancel()
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            hasTypedQuery = false
            isLoading = false
            browse = nil
            typedGroups = []
            return
        }
        task = Task { [weak self, search, map] in
            try? await Task.sleep(for: Self.debounce)
            guard !Task.isCancelled else { return }
            let spinner = Task { [weak self] in
                try? await Task.sleep(for: Self.spinnerDelay)
                guard !Task.isCancelled else { return }
                self?.isLoading = true
            }
            defer { spinner.cancel() }
            let center = map.engine?.center ?? Coordinates(lat: 0, lng: 0)
            let response = try? await search.autocomplete(query, near: center)
            guard !Task.isCancelled, let self else { return }
            hasTypedQuery = true
            isLoading = false
            let bookmarks = self.bookmarks
            typedGroups = SearchSuggestions.typed(response?.results ?? []) { id in
                bookmarks.bookmark(id).flatMap { PlaceRoute.primaryPlaceId($0.externalIds) }
            }
            browse = response?.intent.flatMap { $0.intent == .browse && $0.category != nil ? $0 : nil }
        }
    }

    func cancel() {
        task?.cancel()
    }
}
