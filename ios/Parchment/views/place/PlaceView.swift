import SwiftUI

/// Opens a place from any place route, as `views/place/Place.vue`.
struct PlaceView: View {
    @Environment(WindowScope.self) private var scope
    let route: AppRoute

    @State private var attempt = 0

    @Environment(PlaceStore.self) private var store
    private var service: PlaceService { scope.places }
    private let palette = CategoryPaletteStore.shared

    var body: some View {
        let state = store.state(for: route)
        PlacePanel(place: state.place, loading: state.loading, failure: state.failure, shownOffline: state.shownOffline, route: route) { attempt += 1 }
            .task(id: attempt) { await service.load(route) }
            .task { await palette.refreshIfStale() }
            .onDisappear { service.close(route) }
    }
}
