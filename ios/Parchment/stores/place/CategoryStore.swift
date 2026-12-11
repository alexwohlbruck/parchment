import Foundation
import Observation

/// Category names and icons for the session, by id (`category.store.ts`). Loaded when a category search or chip
/// needs a name.
@Observable
final class CategoryStore {
    static let shared = CategoryStore()

    private(set) var categories: [String: CategoryResult] = [:]
    /// Place type names by icon, for the collection type filter.
    private(set) var placeTypeLabels: [String: String] = [:]
    @ObservationIgnored private var placeTypesKey: String?
    @ObservationIgnored private let service: CategoriesService
    @ObservationIgnored private var loading: Task<Void, Never>?
    @ObservationIgnored private var loadedLanguage: String?

    init(service: CategoriesService = CategoriesService()) {
        self.service = service
    }

    func category(id: String?) -> CategoryResult? {
        id.flatMap { categories[$0] }
    }

    func loadPlaceTypes(locale: String = Locale.preferredLanguages.first ?? "en-US", server: URL = ServerStore.shared.selected) async {
        let key = "\(server.absoluteString)|\(locale)"
        guard placeTypesKey != key else { return }
        guard let labels = await service.placeTypeLabels(locale: locale, server: server) else { return }
        placeTypeLabels = labels
        placeTypesKey = key
    }

    func load(language: String = Locale.preferredLanguages.first ?? "en-US") async {
        if loadedLanguage == language { return }
        if let loading { return await loading.value }
        let task = Task { @MainActor in
            defer { self.loading = nil }
            var list = service.cached(language: language)
            if list == nil { list = try? await service.fetch(language: language) }
            guard let list else { return }
            categories = Dictionary(list.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
            loadedLanguage = language
        }
        loading = task
        await task.value
    }
}
