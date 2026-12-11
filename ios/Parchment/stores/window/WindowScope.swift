import Observation
import SwiftUI
import UIKit

/// One window's own instance of the app: its navigation, map, sheets, search and directions. Account, library,
/// settings and guidance stay app-wide.
@MainActor
@Observable
final class WindowScope: Identifiable {
    let id = UUID()
    let router: Router
    let map: MapStore
    let sheet: SheetStore
    let sheetZoom: SheetZoom
    let commands: CommandStore
    let search: SearchStore
    let searchResults: SearchResultsService
    let directions: DirectionsStore
    let place: PlaceStore
    let places: PlaceService
    let isochrone: IsochroneStore
    let mapTools: MapToolsStore
    let contextMenu: MapContextMenuStore
    let centrePin: CentrePinStore
    let streetView: StreetViewStore
    let transitRoute: TransitRouteStore
    @ObservationIgnored weak var scene: UIWindowScene?

    init(router: Router = Router()) {
        self.router = router
        map = MapStore()
        sheet = SheetStore()
        sheetZoom = SheetZoom()
        commands = CommandStore()
        search = SearchStore()
        place = PlaceStore()
        places = PlaceService(store: place, map: map, search: search, router: router)
        directions = DirectionsStore(places: places)
        searchResults = SearchResultsService(store: search, map: map, router: router, places: places)
        isochrone = IsochroneStore()
        mapTools = MapToolsStore(isochrone: isochrone, router: router)
        contextMenu = MapContextMenuStore(router: router, directions: directions, places: places, map: map, tools: mapTools)
        centrePin = CentrePinStore(map: map)
        streetView = StreetViewStore(router: router)
        transitRoute = TransitRouteStore()
    }
}

extension View {
    /// Puts a window's own stores in its views' environment.
    func windowScope(_ scope: WindowScope) -> some View {
        environment(scope)
            .environment(scope.router)
            .environment(scope.map)
            .environment(scope.sheet)
            .environment(scope.sheetZoom)
            .environment(scope.commands)
            .environment(scope.search)
            .environment(scope.directions)
            .environment(scope.place)
            .environment(scope.isochrone)
            .environment(scope.mapTools)
            .environment(scope.contextMenu)
            .environment(scope.centrePin)
            .environment(scope.streetView)
            .environment(scope.transitRoute)
    }
}
