import SwiftUI

/// "Search this area", at the top centre of the visible map once the map has moved far enough from the last search,
/// as `views/Map.vue` shows it to accounts without auto-refresh.
struct SearchThisAreaButton: View {
    @Environment(WindowScope.self) private var scope
    @Environment(MapStore.self) private var map
    @Environment(SearchStore.self) private var search

    var body: some View {
        let visible = search.pendingAreaSearch && !search.isLoading && !search.isCovered && search.route != nil
        VStack {
            if visible {
                Button { scope.searchResults.searchThisArea() } label: {
                    Label("map.searchThisArea", systemImage: "magnifyingglass")
                        .font(.subheadline.weight(.semibold))
                }
                .buttonStyle(.glass)
                .transition(.asymmetric(
                    insertion: .opacity.combined(with: .offset(y: -8)).animation(.easeOut(duration: 0.2)),
                    removal: .opacity.combined(with: .offset(y: -8)).animation(.easeIn(duration: 0.15))
                ))
            }
        }
        .padding(.top, map.visibleArea.minY + 12)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .animation(.easeOut(duration: 0.2), value: visible)
    }
}
