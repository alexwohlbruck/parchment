import SwiftUI

/// A place's category icon on a round tile, coloured as the map colours its badge.
struct PlaceGlyph: View {
    let place: Place
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        ItemIcon(SearchResults.iconName(place), iconPack: SearchResults.iconPack(place), size: .sm, variant: .solid,
                 customColor: CategoryPaletteStore.shared.color(SearchResults.category(place), dark: colorScheme == .dark), shape: .circle)
    }
}
