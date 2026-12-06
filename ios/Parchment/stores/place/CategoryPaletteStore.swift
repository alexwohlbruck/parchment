import Observation

/// The colour of each place category, as `category-palette.store.ts`: the stored palette, else the
/// built-in one, refreshed in the background once a week.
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
    @ObservationIgnored private var isStale: Bool

    init(service: CategoryPaletteService = CategoryPaletteService()) {
        self.service = service
        let cached = service.cached()
        palette = Self.index(cached?.palette ?? Self.fallback)
        isStale = cached?.isStale ?? true
    }

    /// The CSS colour for a category; an unknown one uses `default`.
    func color(_ category: String?, dark: Bool) -> String {
        let entry = category.flatMap { palette[$0] } ?? palette["default"] ?? Self.fallback.last!
        return dark ? entry.colors.dark : entry.colors.light
    }

    func refreshIfStale() async {
        guard isStale, let fresh = try? await service.fetch() else { return }
        palette = Self.index(fresh)
        isStale = false
    }

    private static func index(_ palette: [PlaceCategoryDefinition]) -> [String: PlaceCategoryDefinition] {
        Dictionary(palette.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
    }
}
