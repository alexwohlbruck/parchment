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
                .scrollIndicators(.hidden)
                .padding(.horizontal, -16)
            }
        }
    }
}

/// A category as a capsule button, led by its icon in the category colour, as `PlaceTypeChip.vue`.
struct PlaceTypeChip: View {
    let category: NearbyCategory
    let action: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    private let palette = CategoryPaletteStore.shared

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                icon
                Text(verbatim: category.name).font(.subheadline.weight(.medium)).lineLimit(1)
            }
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.capsule)
    }

    private var icon: some View {
            ItemIcon(
                category.icon?.nilIfEmpty ?? "MapPin",
                iconPack: category.icon?.nilIfEmpty == nil || category.iconPack == "lucide" ? .lucide : .maki,
                size: .xs,
                variant: .solid,
                customColor: palette.color(category.iconCategory ?? "default", dark: colorScheme == .dark),
                shape: .circle
            )
    }
}
