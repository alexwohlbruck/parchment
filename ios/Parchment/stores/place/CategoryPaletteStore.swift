import Foundation
import Observation
import ParchmentKit

/// The colour of each place category, as `category-palette.store.ts`: the stored palette, else the
/// built-in one, refreshed in the background once it is a day old.
@Observable
final class CategoryPaletteStore {
    static let shared = CategoryPaletteStore()

    /// Mirrors `FALLBACK_PALETTE`, which mirrors the server's `categoryPalette`.
    static let fallback: [PlaceCategoryDefinition] = [
        .init(id: "food_and_drink", label: "Food & Drink", colors: .init(light: "#FF9933", dark: "#FBCB6A")),
        .init(id: "education", label: "Education", colors: .init(light: "hsl(30, 50%, 38%)", dark: "hsl(30, 50%, 70%)")),
        .init(id: "medical", label: "Medical", colors: .init(light: "hsl(0, 90%, 60%)", dark: "hsl(0, 70%, 70%)")),
        .init(id: "sport_and_leisure", label: "Sport & Leisure", colors: .init(light: "hsl(190, 75%, 38%)", dark: "hsl(190, 60%, 70%)")),
        .init(id: "store", label: "Store", colors: .init(light: "hsl(210, 75%, 53%)", dark: "hsl(210, 70%, 75%)")),
        .init(id: "arts_and_entertainment", label: "Arts & Entertainment", colors: .init(light: "hsl(320, 85%, 60%)", dark: "hsl(320, 70%, 75%)")),
        .init(id: "commercial_services", label: "Commercial Services", colors: .init(light: "hsl(250, 75%, 60%)", dark: "hsl(260, 70%, 75%)")),
        .init(id: "park", label: "Park & Nature", colors: .init(light: "hsl(110, 70%, 28%)", dark: "hsl(110, 55%, 65%)")),
        .init(id: "default", label: "Other", colors: .init(light: "hsl(210, 20%, 43%)", dark: "hsl(210, 20%, 70%)")),
    ]

    private(set) var palette: [String: PlaceCategoryDefinition]
    @ObservationIgnored private let service: CategoryPaletteService
    @ObservationIgnored private let server: () -> URL
    @ObservationIgnored private var loaded: (server: URL, isStale: Bool)?

    init(service: CategoryPaletteService = CategoryPaletteService(), server: @escaping () -> URL = { ServerStore.shared.selected }) {
        self.service = service
        self.server = server
        palette = Self.index(Self.fallback)
    }

    /// The CSS colour for a category; an unknown one uses `default`.
    func color(_ category: String?, dark: Bool) -> String {
        let entry = category.flatMap { palette[$0] } ?? palette["default"] ?? Self.fallback.last!
        return dark ? entry.colors.dark : entry.colors.light
    }

    /// Paints the selected server's cached palette, then refetches it if it's stale (`loadPalette`).
    func refreshIfStale() async {
        let server = server()
        if loaded?.server != server {
            let cached = await service.cached(server: server)
            palette = Self.index(cached?.value ?? Self.fallback)
            loaded = (server, cached?.isStale ?? true)
        }
        guard loaded?.isStale == true, let fresh = try? await service.fetch(server: server), self.server() == server else { return }
        palette = Self.index(fresh)
        loaded = (server, false)
    }

    private static func index(_ palette: [PlaceCategoryDefinition]) -> [String: PlaceCategoryDefinition] {
        Dictionary(palette.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
    }
}
