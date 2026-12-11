import Foundation
import Observation
import OSLog
import ParchmentKit

/// `route-builder.store.ts` with `route-builder.service.ts`: the route being drawn, its history, and the path the engine
/// snaps through it. Only intent (waypoints, mode, preferences) is journaled; the path is derived.
@Observable
final class RouteBuilderStore {
    static let shared = RouteBuilderStore()
    static let maxHistory = 100

    typealias Waypoint = RouteBody.Waypoint

    private struct Snapshot: Equatable {
        var waypoints: [Waypoint]
        var mode: String
        var preferences: RoutePreferences
    }

    private(set) var isActive = false
    private(set) var editingRouteId: String?
    private(set) var scheme: CollectionScheme = .serverKey
    private(set) var mode = RouteModes.walking
    private(set) var waypoints: [Waypoint] = []
    private(set) var preferences = RoutePreferences()
    /// How new legs are drawn: a drawing setting, kept out of history.
    var followRoads = true
    /// How a new point goes down: under the crosshair with Add point for touch, where the pointer clicks otherwise.
    var placementMode: PlacementMode = .crosshair
    /// The map point under the crosshair, `[lng, lat]`.
    @ObservationIgnored var crosshair: [Double]?
    /// The name a saved or imported route brings, offered when saving.
    var draftName = ""
    /// The page the session belongs to, so returning to it keeps the drawing.
    private(set) var session: AppRoute?
    /// A route read from a file, waiting for the builder to open it.
    var pendingImport: (name: String, waypoints: [Waypoint])?

    private(set) var path: TripPath?
    private(set) var isRouting = false
    private(set) var routeError: String?

    private var past: [Snapshot] = []
    private var future: [Snapshot] = []

    @ObservationIgnored private var routing: Task<Void, Never>?
    @ObservationIgnored private var lastKey = ""
    @ObservationIgnored private let snapping: RouteSnappingService
    @ObservationIgnored private let places: () -> PlaceService
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "route-builder")

    init(snapping: RouteSnappingService = .shared, places: @escaping () -> PlaceService = { .shared }) {
        self.snapping = snapping
        self.places = places
    }

    var canUndo: Bool { !past.isEmpty }
    var canRedo: Bool { !future.isEmpty }
    var hasWaypoints: Bool { !waypoints.isEmpty }
    var canRoute: Bool { waypoints.count >= 2 }
    var isClosedLoop: Bool { RouteWaypoints.isClosedLoop(waypoints) }
    var turnarounds: [Int] { RouteWaypoints.turnarounds(waypoints) }
    /// The drawn line: the path once one lands, else straight through the points.
    var geometry: [[Double]] { path?.geometry ?? waypoints.map { [$0.lng, $0.lat] } }

    // MARK: Session

    func start(_ session: AppRoute) {
        reset()
        isActive = true
        self.session = session
    }

    /// Opens a saved route, or a new one from a file (`routeId` nil).
    func startEditing(_ session: AppRoute, routeId: String?, mode: String, scheme: CollectionScheme, body: [String: JSONValue], name: String) {
        reset()
        isActive = true
        self.session = session
        editingRouteId = routeId
        self.mode = mode
        self.scheme = scheme
        draftName = name
        let parsed = RouteBody(json: body)
        preferences = RoutePreferences(json: body["preferences"])
        let legacyStraight = body["pathMode"]?.stringValue == RouteWaypoints.straight
        waypoints = parsed.waypoints.enumerated().map { index, waypoint in
            legacyStraight && index > 0 && waypoint.pathMode == nil ? RouteWaypoints.withPathMode(waypoint, RouteWaypoints.straight) : waypoint
        }
        if parsed.geometry.count > 1 {
            path = TripPath(geometry: parsed.geometry, elevation: parsed.elevation, segments: body["segments"]?.arrayValue ?? [],
                            stats: parsed.stats.map { .init(distance: $0.distance, duration: $0.duration, elevationGain: $0.elevationGain,
                                                             elevationLoss: $0.elevationLoss) } ?? .init(distance: 0, duration: 0))
            lastKey = routeKey
        }
        connectDots()
    }

    func reset() {
        routing?.cancel()
        routing = nil
        lastKey = ""
        isActive = false
        session = nil
        editingRouteId = nil
        scheme = .serverKey
        mode = RouteModes.walking
        waypoints = []
        preferences = RoutePreferences()
        followRoads = true
        draftName = ""
        path = nil
        isRouting = false
        routeError = nil
        past = []
        future = []
    }

    // MARK: History

    private var snapshot: Snapshot { Snapshot(waypoints: waypoints, mode: mode, preferences: preferences) }

    private func apply(_ snapshot: Snapshot) {
        waypoints = snapshot.waypoints
        mode = snapshot.mode
        preferences = snapshot.preferences
        connectDots()
    }

    /// Records the state before a change and applies it; a change that changes nothing records nothing.
    private func change(_ edit: (inout Snapshot) -> Void) {
        var next = snapshot
        edit(&next)
        guard next != snapshot else { return }
        past.append(snapshot)
        if past.count > Self.maxHistory { past.removeFirst() }
        future = []
        apply(next)
    }

    func undo() {
        guard let previous = past.popLast() else { return }
        future.append(snapshot)
        apply(previous)
    }

    func redo() {
        guard let next = future.popLast() else { return }
        past.append(snapshot)
        apply(next)
    }

    // MARK: Edits

    /// Add point: a new point under the crosshair.
    func addAtCrosshair() {
        guard let crosshair else { return }
        add(crosshair)
        Haptics.play(.selection)
    }

    func add(_ point: [Double]) {
        let straight = !followRoads && !waypoints.isEmpty
        change { $0.waypoints.append(Waypoint(lat: point[1], lng: point[0], pathMode: straight ? RouteWaypoints.straight : nil)) }
        label(waypoints.count - 1)
    }

    /// A via-point at `index`, splitting the leg that ran through there.
    func insert(_ point: [Double], at index: Int) {
        change { $0.waypoints = RouteWaypoints.insert($0.waypoints, at: index, Waypoint(lat: point[1], lng: point[0])) }
        label(index)
    }

    /// On a closed loop the first and last points are one anchor, so moving either moves both.
    func move(_ index: Int, to point: [Double]) {
        guard waypoints.indices.contains(index) else { return }
        let last = waypoints.count - 1, wasLoop = isClosedLoop
        change { state in
            func moved(_ i: Int) -> Waypoint { Waypoint(lat: point[1], lng: point[0], pathMode: state.waypoints[i].pathMode) }
            state.waypoints[index] = moved(index)
            if wasLoop, index == 0 || index == last {
                let other = index == 0 ? last : 0
                state.waypoints[other] = moved(other)
            }
        }
        label(index)
    }

    func remove(_ index: Int) {
        guard waypoints.indices.contains(index) else { return }
        change { $0.waypoints = RouteWaypoints.remove($0.waypoints, at: index) }
    }

    /// Draws the leg arriving at `index` along roads or straight.
    func setLegStraight(_ index: Int, _ straight: Bool) {
        guard index >= 1, waypoints.indices.contains(index) else { return }
        change { $0.waypoints[index] = RouteWaypoints.withPathMode($0.waypoints[index], straight ? RouteWaypoints.straight : nil) }
    }

    func startLoop(at index: Int) {
        change { $0.waypoints = RouteWaypoints.startLoop($0.waypoints, at: index) }
    }

    func setPreferences(_ edit: (inout RoutePreferences) -> Void) {
        change { edit(&$0.preferences) }
    }

    func setMode(_ mode: String) {
        change { $0.mode = mode }
    }

    func removeLast() {
        change { _ = $0.waypoints.popLast() }
    }

    func clear() {
        change { $0.waypoints = [] }
    }

    func reverse() {
        guard canRoute else { return }
        change { $0.waypoints = RouteWaypoints.reversed($0.waypoints) }
    }

    func outAndBack() {
        guard canRoute else { return }
        change { $0.waypoints = RouteWaypoints.outAndBack($0.waypoints) }
    }

    func closeLoop() {
        guard canRoute, let first = waypoints.first, let last = waypoints.last, first.lat != last.lat || first.lng != last.lng else { return }
        let pathMode = followRoads ? nil : RouteWaypoints.straight
        change { $0.waypoints.append(RouteWaypoints.withPathMode(first, pathMode)) }
    }

    // MARK: Labels

    /// The placeholder label for a point with no name (`point.start`, `.finish`, `.numbered`).
    func label(of index: Int) -> String {
        if waypoints.indices.contains(index), let name = waypoints[index].name?.nilIfEmpty { return name }
        if index == 0 { return String(localized: "library.routeBuilder.point.start") }
        if index == waypoints.count - 1 { return String(localized: "library.routeBuilder.point.finish") }
        return t("library.routeBuilder.point.numbered", ["n": "\(index + 1)"])
    }

    /// Names a placed point from reverse geocoding, unless it moved meanwhile.
    private func label(_ index: Int) {
        guard waypoints.indices.contains(index) else { return }
        let point = waypoints[index]
        Task {
            guard let place = try? await places().reverseGeocode(Coordinates(lat: point.lat, lng: point.lng)) else { return }
            guard waypoints.indices.contains(index), waypoints[index].lat == point.lat, waypoints[index].lng == point.lng else { return }
            waypoints[index].name = SearchResults.name(place)
        }
    }

    // MARK: Routing

    private var routeKey: String {
        let points = waypoints.map { String(format: "%.6f,%.6f", $0.lat, $0.lng) + ($0.pathMode == RouteWaypoints.straight ? "~" : "") }
        return [mode, JSONText.string(preferences.routing(mode)), points.joined(separator: ";")].joined(separator: "|")
    }

    /// Snaps the points into a path; a newer change cancels the request in flight.
    private func connectDots() {
        guard isActive else { return }
        guard canRoute else {
            routing?.cancel()
            routing = nil
            path = nil
            isRouting = false
            lastKey = ""
            return
        }
        let key = routeKey
        guard key != lastKey else { return }
        lastKey = key
        routing?.cancel()
        isRouting = true
        routeError = nil
        let (waypoints, mode, preferences) = (waypoints, mode, preferences)
        routing = Task {
            do {
                let found = try await snapping.path(waypoints, mode: mode, preferences: preferences)
                guard !Task.isCancelled else { return }
                if let found { path = found } else { routeError = String(localized: "library.routeBuilder.errors.noRoute") }
            } catch {
                guard !Task.isCancelled, !(error is CancellationError) else { return }
                log.error("route builder snap failed: \(error.localizedDescription, privacy: .public)")
                routeError = String(localized: "library.routeBuilder.errors.failed")
                lastKey = ""
            }
            isRouting = false
        }
    }

    // MARK: Saving

    /// `buildBody`.
    var body: JSONValue {
        var body: [String: JSONValue] = [
            "waypoints": .array(waypoints.map(\.json)),
            "geometry": .array(geometry.map { .array($0.map(JSONValue.number)) }),
            "segments": .array(path?.segments ?? []),
            "pathMode": .string(waypoints.dropFirst().allSatisfy { $0.pathMode == RouteWaypoints.straight } ? RouteWaypoints.straight : RouteWaypoints.snap),
        ]
        if let elevation = path?.elevation, !elevation.isEmpty { body["elevation"] = .array(elevation.map(JSONValue.number)) }
        if let saved = preferences.saved(mode) { body["preferences"] = saved }
        if let stats = path?.stats { body["stats"] = stats.json }
        return .object(body)
    }

    /// The name the save sheet offers: the draft's, else the first or last point's label.
    var suggestedName: String {
        draftName.nilIfEmpty ?? waypoints.first?.name?.nilIfEmpty ?? waypoints.last?.name?.nilIfEmpty ?? ""
    }

    func save(name: String, description: String?, isPrivate: Bool) async throws -> SavedRoute {
        let metadata = CollectionMetadata(name: name, description: description, icon: "Route", iconColor: "cobalt")
        let routes = RoutesStore.shared
        if let id = editingRouteId, let existing = routes.route(id) {
            return try await routes.update(existing, mode: mode, metadata: metadata, body: body)
        }
        return try await routes.create(mode: mode, scheme: isPrivate ? .userE2ee : scheme, metadata: metadata, body: body)
    }

    /// Directions through every point, in the builder's mode (`toDirections`).
    var directions: AppRoute? {
        guard canRoute else { return nil }
        let state = DirectionsUrlState(waypoints: waypoints.map { DirectionsUrlWaypoint(lat: $0.lat, lng: $0.lng, label: $0.name) },
                                       mode: RouteModes.directionsMode(mode))
        return .directions(DirectionsQuery(url: DirectionsUrl.serialize(state)))
    }
}
