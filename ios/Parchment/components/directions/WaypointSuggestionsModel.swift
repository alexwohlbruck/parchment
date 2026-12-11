import Foundation
import Observation
import ParchmentKit

/// Suggestions for the focused stop, as `WaypointInput.vue` asks for them: 12's autocomplete around the map's centre,
/// 150 ms after the last keystroke, the newest request winning.
@Observable
final class WaypointSuggestionsModel {
    private(set) var results: [AutocompleteResult] = []
    private(set) var isLoading = false
    private(set) var query = ""
    private(set) var mode = SelectedMode.multi
    let arrivals = SuggestionArrivalsModel()

    @ObservationIgnored private var task: Task<Void, Never>?

    func update(_ text: String, mode: String) {
        self.mode = mode
        task?.cancel()
        query = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else {
            results = []
            isLoading = false
            return
        }
        let query = query
        isLoading = results.isEmpty
        task = Task { [weak self] in
            try? await Task.sleep(for: SearchSuggestionsModel.debounce)
            guard !Task.isCancelled else { return }
            let center = MapStore.shared.engine?.center ?? Coordinates(lat: 0, lng: 0)
            let response = try? await SearchService.shared.autocomplete(query, near: center)
            guard !Task.isCancelled, let self else { return }
            results = (response?.results ?? []).filter { $0.type != .currentLocation && $0.lat != nil && $0.lng != nil }
            isLoading = false
            arrivals.load(results, mode: mode)
        }
    }

    func cancel() {
        task?.cancel()
        isLoading = false
    }

    /// Current location leads while no stop holds it: always with an empty query, else when the words match.
    func showsCurrentLocation(label: String) -> Bool {
        guard !query.isEmpty else { return true }
        let words = query.lowercased().split(separator: " ")
        return words.allSatisfy { label.lowercased().contains($0) }
    }
}
