import Observation
import ParchmentKit
import UIKit

/// The map's long-press and right-click menu (`ContextMenu.vue`): the dropped spot, what geocoding and what3words find
/// for it, and its actions.
@Observable
final class MapContextMenuStore {
    static let shared = MapContextMenuStore()

    enum Presentation: Equatable { case card, pointer }

    private(set) var spot: ContextMenuSpot?
    private(set) var presentation: Presentation = .card
    /// The geocoded place, for its icon.
    private(set) var place: Place?
    /// Where it was pressed, in map-view points.
    @ObservationIgnored private(set) var screenPoint: CGPoint = .zero
    @ObservationIgnored private var placeRoute: AppRoute?
    @ObservationIgnored private var lookup: Task<Void, Never>?
    /// Told when what the pointer menu shows changes.
    @ObservationIgnored var onChange: (() -> Void)?

    private let router: Router
    private let directions: DirectionsStore
    private let places: PlaceService
    private let map: MapStore
    private let tools: MapToolsStore

    init(router: Router = .shared, directions: DirectionsStore = .shared, places: PlaceService = .shared, map: MapStore = .shared,
         tools: MapToolsStore = .shared) {
        self.router = router
        self.directions = directions
        self.places = places
        self.map = map
        self.tools = tools
    }

    var isCardShown: Bool { spot != nil && presentation == .card }

    var sections: [[ContextMenuItem]] {
        guard let spot else { return [] }
        let filled = directions.filledStops.count
        return ContextMenuItems.sections(spot, multistop: ContextMenuItems.isMultistop(stops: directions.waypoints.count, filled: filled),
                                         measuring: tools.activeTool == .measure)
    }

    /// Drops the spot and starts finding what's there; nothing happens on guidance or route preview.
    func open(at point: Coordinates, screenPoint: CGPoint, presentation: Presentation) {
        guard router.route.container != .immersive else { return }
        lookup?.cancel()
        self.screenPoint = screenPoint
        self.presentation = presentation
        placeRoute = nil
        place = nil
        spot = ContextMenuSpot(point: point, isGeocoding: true)
        lookup = Task { [weak self, places] in
            async let words = WhatFreeWordsService.shared.address(at: point)
            let place = try? await places.reverseGeocode(point)
            guard let self, !Task.isCancelled, self.spot?.point == point else { return }
            let name = place?.name?.value.nilIfEmpty
            let address = PlaceDetails.formatAddress(place?.address?.value).nilIfEmpty
            self.placeRoute = place.flatMap { PlaceRoute.route(externalIds: $0.externalIds) }
            self.place = name == nil && address == nil ? nil : place
            self.spot?.name = name
            self.spot?.address = address
            self.spot?.isGeocoding = false
            self.onChange?()
            let resolved = await words
            guard !Task.isCancelled, self.spot?.point == point else { return }
            self.spot?.what3words = resolved
            self.onChange?()
        }
    }

    func close() {
        lookup?.cancel()
        lookup = nil
        spot = nil
        place = nil
        placeRoute = nil
    }

    // MARK: Actions

    /// The geocoded place, else a named location, else the coordinates (`openPlaceAtLocation`).
    func openPlace() {
        guard let spot else { return }
        let p = spot.point
        let route = placeRoute ?? spot.name.map { AppRoute.placeLocation(name: $0, lat: p.lat, lng: p.lng) }
            ?? .placeCoords(lat: p.lat, lng: p.lng)
        close()
        router.push(route)
    }

    func openCoordinates() {
        guard let p = spot?.point else { return }
        close()
        router.push(.placeCoords(lat: p.lat, lng: p.lng))
    }

    func directionsHere() { act { $0.directionsTo($1) } }
    func planRouteFrom() { act { $0.directionsFrom($1) } }
    func addStop() { act { $0.fillFromMap($1, place: nil) } }

    func addNote() {
        guard let p = spot?.point else { return }
        close()
        router.push(.noteCreate(NoteCreateQuery(lat: p.lat, lng: p.lng)))
    }

    func addPlace() {
        guard let p = spot?.point else { return }
        close()
        router.push(.quickEditNew(QuickEditQuery(lat: p.lat, lng: p.lng)))
    }

    private func act(_ change: (DirectionsStore, Coordinates) -> Void) {
        guard let p = spot?.point else { return }
        close()
        change(directions, p)
        if case .directions = router.route {} else { router.push(.directions()) }
    }

    /// A long press or Drop a pin aims with the crosshair; a secondary click places where it clicks.
    private var input: PlacementMode.Input { presentation == .pointer ? .pointer : .touch }

    func measureDistance() {
        guard let p = spot?.point else { return }
        let click = Measure.Click(coordinate: p, point: screenPoint), input = input
        close()
        tools.measureFromMenu(click, input: input, project: tools.project)
    }

    func measureCircle() {
        guard let p = spot?.point else { return }
        let input = input
        close()
        tools.circleFromMenu(p, input: input)
    }

    func travelTime() {
        guard let p = spot?.point else { return }
        let input = input
        close()
        tools.travelTimeFromMenu(p, input: input)
    }

    func copy(_ item: ContextMenuCopy) {
        UIPasteboard.general.string = item.value
        let message = String(localized: item.confirmation)
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        BannerStore.shared.show(message)
        UIAccessibility.post(notification: .announcement, argument: message)
    }

    func url(_ service: ExternalMapService) -> URL? {
        spot.flatMap { ExternalMapLinks.url(service, at: $0.point, zoom: map.engine?.cameraState?.zoom ?? 16) }
    }

    func url(_ editor: MapEditor) -> URL? {
        spot.flatMap { ExternalMapLinks.editorURL(editor, at: $0.point) }
    }
}
