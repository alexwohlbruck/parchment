import SwiftUI
import ParchmentKit

/// The map for VoiceOver, Switch Control and Voice Control (24a): the canvas as one adjustable element with pan,
/// north and locate actions, and the app's own features over it as elements at their projected points, rebuilt when
/// the camera rests.
struct MapAccessibilityLayer: View {
    @Environment(TransitRouteStore.self) private var transitRoute
    @Environment(Router.self) private var router
    @Environment(DirectionsStore.self) private var tripStore
    @Environment(PlaceStore.self) private var placeStore
    var results: [Place]
    var stops: [TripStopMarker]

    @Namespace private var rotors
    @Environment(\.locale) private var locale

    @Environment(MapStore.self) private var map
    private let saved = SavedPlacesStore()

    var body: some View {
        let elements = features
        ZStack(alignment: .topLeading) {
            mapElement
            ForEach(elements) { feature($0) }
            TransitVehicleTargets(rotors: rotors)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .accessibilityElement(children: .contain)
        .accessibilityRotor(Text("search.results.title")) { entries(elements, .result) }
        .accessibilityRotor(Text("map.features.saved")) { entries(elements, .saved) }
        .accessibilityRotor(Text("map.features.stops")) { entries(elements, .stop) }
        .accessibilityRotor(Text("map.features.vehicles")) {
            ForEach(TransitVehicleTargets.vehicles(transitRoute), id: \.vehicleId) { vehicle in
                AccessibilityRotorEntry(Text(verbatim: VehicleLabel.spoken(vehicle, now: .now)), id: vehicle.vehicleId, in: rotors)
            }
        }
    }

    private var mapElement: some View {
        Color.clear
            .allowsHitTesting(false)
            .accessibilityElement()
            .accessibilityLabel(Text("map.title"))
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment: map.zoom(by: 1)
                case .decrement: map.zoom(by: -1)
                @unknown default: break
                }
            }
            .accessibilityActions {
                ForEach(MapFeatureElements.Pan.allCases, id: \.self) { pan in
                    Button(LocalizedStringKey(pan.labelKey)) { map.pan(by: pan.offset(in: map.visibleArea.size)) }
                }
                if map.isRotatedOrPitched { Button("map.controls.resetNorth") { map.resetNorth() } }
                Button("map.controls.locate") { map.locate() }
            }
    }

    @AccessibilityRotorContentBuilder
    private func entries(_ elements: [Feature], _ kind: MapFeatureElements.Kind) -> some AccessibilityRotorContent {
        ForEach(elements.filter { $0.candidate.kind == kind }) { element in
            AccessibilityRotorEntry(Text(verbatim: element.label), id: element.id, in: rotors)
        }
    }

    private func feature(_ element: Feature) -> some View {
        let size = MapFeatureElements.size
        return Color.clear
            .frame(width: size, height: size)
            .allowsHitTesting(false)
            .accessibilityElement()
            .accessibilityLabel(Text(verbatim: element.label))
            .accessibilityAddTraits(element.open == nil ? [] : .isButton)
            .accessibilityAction { element.open?() }
            .accessibilityActions {
                if let directions = element.directions { Button("directions.directionsHere", action: directions) }
            }
            .accessibilityRotorEntry(id: element.id, in: rotors)
            .offset(x: element.candidate.point.x - size / 2, y: element.candidate.point.y - size / 2)
    }

    // MARK: features

    struct Feature: Identifiable {
        var candidate: MapFeatureElements.Candidate
        var label: String
        var open: (() -> Void)?
        var directions: (() -> Void)?

        var id: String { "\(candidate.kind.rawValue):\(candidate.key)" }
    }

    /// Read when the camera rests, or when what's drawn changes.
    private var features: [Feature] {
        _ = map.restCount
        guard let engine = map.engine else { return [] }
        var all: [Feature] = []
        func add(_ kind: MapFeatureElements.Kind, _ key: String, _ index: Int, _ at: Coordinates, _ label: String,
                 open: (() -> Void)? = nil, directions: (() -> Void)? = nil) {
            guard let point = engine.screenPoint(of: at) else { return }
            all.append(Feature(candidate: .init(kind: kind, key: key, index: index, point: point), label: label, open: open, directions: directions))
        }
        if let selected = map.selectedPlace, let place = placeStore.currentPlace {
            add(.selected, place.id, 0, selected.center, label(place), directions: { directions(to: place, at: selected.center) })
        }
        for stop in stops {
            let role = stop.index == 0 ? String(localized: "directions.from") : stop.index == stops.count - 1 ? String(localized: "directions.to") : nil
            add(.stop, "stop:\(stop.index)", stop.index, stop.point,
                MapFeatureElements.label([stop.name ?? String(localized: "directions.waypointName.stop"), role]))
        }
        for (index, place) in results.enumerated() {
            guard let center = place.geometry?.value.center else { continue }
            add(.result, place.id, index, center, label(place), open: { map.onSearchResultTap?(place.id) },
                directions: { directions(to: place, at: center) })
        }
        for (index, place) in saved.places.enumerated() {
            guard let bookmark = saved.bookmark(id: place.id) else { continue }
            add(.saved, PlaceRoute.primaryPlaceId(place.externalIds) ?? place.id, index, place.coordinates,
                MapFeatureElements.label([bookmark.name, bookmark.address]), open: { map.onSavedPlaceTap?(place.id) },
                directions: { directions(to: place.coordinates) })
        }
        for (index, entry) in RecentsStore.shared.mapMarkers(selectedId: placeStore.currentPlace?.id).enumerated() {
            guard let at = entry.coordinates else { continue }
            add(.recent, entry.id, index, at, MapFeatureElements.label([entry.title, entry.subtitle]),
                open: { map.onRecentPlaceTap?(entry.id) }, directions: { directions(to: at) })
        }
        let ordered = MapFeatureElements.ordered(all.map(\.candidate), viewport: map.visibleArea)
        let byId = Dictionary(all.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        return ordered.compactMap { byId["\($0.kind.rawValue):\($0.key)"] }
    }

    private func label(_ place: Place) -> String {
        let display = PlaceDisplay(place, locale: locale)
        return MapFeatureElements.label([display.title, display.placeType ?? display.address])
    }

    private func directions(to place: Place, at point: Coordinates) {
        let store = tripStore
        store.directionsTo(place, at: point)
        router.push(.directions(DirectionsQuery(url: store.query)))
    }

    private func directions(to point: Coordinates) {
        let store = tripStore
        store.directionsTo(point)
        router.push(.directions(DirectionsQuery(url: store.query)))
    }
}
