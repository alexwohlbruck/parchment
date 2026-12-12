import ParchmentKit
import SwiftUI

/// "Find nearby" for the categories around a place, as `NearbyCategories.vue`: a scrolling row of glass capsules,
/// as Maps offers its own nearby searches.
struct NearbyCategories: View {
    @Environment(Router.self) private var router
    let place: Place

    var body: some View {
        if !place.nearbyCategories.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                SectionHeader(title: "place.nearby.findNearby")
                ScrollView(.horizontal) {
                    HStack(spacing: 8) {
                        ForEach(place.nearbyCategories, id: \.presetId) { category in
                            PlaceTypeChip(category: category) {
                                router.push(.searchResults(SearchQuery(
                                    categoryId: category.presetId, categoryName: category.name,
                                    categoryIconCategory: category.iconCategory
                                )))
                            }
                        }
                    }
                    .padding(.vertical, 2)
                }
                .contentMargins(.horizontal, 16, for: .scrollContent)
                .scrollIndicators(.never)
                .padding(.horizontal, -16)
            }
        }
    }
}

/// A category as a capsule button, led by its icon in the category colour, as `PlaceTypeChip.vue`.
struct PlaceTypeChip: View {
    let category: NearbyCategory
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                CategoryGlyph(icon: category.icon, iconPack: category.iconPack, iconCategory: category.iconCategory)
                Text(verbatim: category.name).font(.subheadline.weight(.medium)).lineLimit(1)
            }
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.capsule)
    }
}

/// A category's icon on a circle in the category colour, as category chips lead with.
struct CategoryGlyph: View {
    let icon: String?
    let iconPack: String?
    let iconCategory: String?

    @Environment(\.colorScheme) private var colorScheme
    private let palette = CategoryPaletteStore.shared

    var body: some View {
        ItemIcon(
            icon?.nilIfEmpty ?? "MapPin",
            iconPack: icon?.nilIfEmpty == nil || iconPack == "lucide" ? .lucide : .maki,
            size: .xs,
            variant: .solid,
            customColor: palette.color(iconCategory ?? "default", dark: colorScheme == .dark),
            shape: .circle
        )
    }
}
