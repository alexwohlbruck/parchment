import SwiftUI

/// A place's category icon in its category colour, as `PlaceCategoryIcon.vue`.
struct PlaceCategoryIcon: View {
    let place: Place

    @Environment(\.colorScheme) private var colorScheme
    private let palette = CategoryPaletteStore.shared

    var body: some View {
        ItemIcon(
            place.icon?.icon ?? "MapPin",
            iconPack: place.icon?.iconPack == "maki" ? .maki : .lucide,
            size: .xs,
            variant: .solid,
            customColor: palette.color(place.icon?.category, dark: colorScheme == .dark),
            shape: .circle
        )
    }
}
