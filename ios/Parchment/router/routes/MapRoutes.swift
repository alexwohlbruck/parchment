import SwiftUI

/// The view each map route renders, as `map-routes.ts` names its components.
struct MapRouteView: View {
    let route: AppRoute

    var body: some View {
        switch route {
        case .offline: ViewUnavailableView(route: route)
        case .dashboard: DashboardView(route: route)
        case .directions: DirectionsView(route: route)
        case .trip: TripDetailView(route: route)
        case .searchResults: SearchView(route: route)
        case .ask: AskView(route: route)
        case .connectOpenrouter: ConnectOpenRouterView(route: route)
        case .guidance: GuidanceView(route: route)
        case .routePreview: RoutePreviewView(route: route)
        case .place, .placeProvider, .placeLocation, .placeCoords: PlaceView(route: route)
        case .placeRelated(let place, let tab): RelatedPlacesView(place: place, tab: tab)
        case .placeVisits(let place): PlaceVisitsView(place: place)
        case .myLocation: MyLocationView(route: route)
        case .transitRoute: TransitRouteDetailView(route: route)
        case .noteCreate(let query): CreateNoteView(query: query)
        case .quickEditNew(let query): QuickEditNewView(query: query)
        case .quickEditElement(let type, let id, let place): QuickEditElementView(type: type, id: id, place: place)
        case .note(let id): NoteDetailView(id: id)
        case .library(let tab): LibraryView(tab: tab, route: route)
        case .libraryArchive(let kind): ArchiveView(kind: kind, route: route)
        case .collection(let id): CollectionView(id: id)
        case .layerEditorNew, .layerEditor: LayerEditorView(route: route)
        case .canvasEditor: CanvasEditorView(route: route)
        case .canvasPublic: PublicCanvasView(route: route)
        case .routePublic: PublicRouteView(route: route)
        case .collectionPublic: PublicCollectionView(route: route)
        case .routeBuilder, .routeBuilderEdit: RouteBuilderView(route: route)
        case .routeDetail: RouteDetailView(route: route)
        case .lookout: LookoutView(route: route)
        case .friendDetail: FriendDetailView(route: route)
        case .deviceDetail: DeviceDetailView(route: route)
        case .trackerDetail: VehicleDetailView(route: route)
        case .timeline: TimelineView(route: route)
        case .offlineMaps: OfflineMapsView(route: route)
        case .offlineMapsNew, .offlineMapsEdit: NewOfflineMapView(route: route)
        case .oauthConsent(let query): OAuthConsentView(query: query, route: route)
        case .linkWatch(let code): LinkWatchView(code: code)
        case .privacy: LegalPage(path: "privacy")
        case .terms: LegalPage(path: "terms")
        case .deleteAccount: LegalPage(path: "delete-account")
        case .notFound: NotFoundView()
        default: EmptyView()
        }
    }
}
