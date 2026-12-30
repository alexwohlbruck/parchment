import Foundation
import Observation
import ParchmentKit

enum TripView: String {
    case timeline, list
}

/// Directions' inputs and results, as the web's `directions.store` and `directions.service`. `plannedKey` and
/// `plannedAt` name the search `trips` answers, so coming back from a trip page shows the list as it was.
@Observable
final class DirectionsStore {
    static var shared: DirectionsStore { WindowRegistry.shared.active.directions }

    private enum Key {
        static let selectedMode = "selectedMode"
        static let modeMix = "modeMix"
        static let tripView = "tripView"
        static let groupTrips = "groupTrips"
    }

    var waypoints: [Waypoint] = [Waypoint(), Waypoint()]
    private(set) var selectedMode: String
    private(set) var modeMix: [String]
    /// This search's own sort; nil follows the rider's default.
    private(set) var sortOverride: String?
    /// "Leave after", ISO 8601; nil is leave now.
    private(set) var departureTime: String?
    private(set) var trips: TripsResponse?
    /// The planner found trips, but none fit the modes picked.
    private(set) var tripsFilteredOut = false
    private(set) var selectedTripId: String?
    /// A trip the trip page opened from a stored copy (`pt`, `st`) rather than from `trips`.
    private(set) var openedTrip: TripOption?
    /// What the trip page asks the map to draw over the trip: colour by per segment, instruction points, place stops.
    var tripPageDrawing: TripPageDrawing?
    private(set) var loading = false
    private(set) var refreshing = false
    private(set) var offline = false
    /// The trips came from saved areas, with no live data (21d).
    var plannedOffline: Bool { trips?.metadata?["providers"]?.arrayValue?.contains(.string(PackagePlaceMapping.sourceId)) == true }
    /// Bumped when fresh trips arrive, so the map frames them once.
    private(set) var framingRequest = 0

    var tripView: TripView { didSet { defaults.set(tripView.rawValue, forKey: Key.tripView) } }
    var groupTrips: Bool { didSet { defaults.set(groupTrips, forKey: Key.groupTrips) } }

    private(set) var planned = TravelTimesCache()
    private(set) var estimated = TravelTimesCache()
    private(set) var pending: Set<String> = []

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let service: DirectionsService
    @ObservationIgnored private let places: PlaceService
    @ObservationIgnored private let location: LocationService
    @ObservationIgnored private let portolan: PortolanStore
    @ObservationIgnored let preferences: NavigationPreferencesStore
    @ObservationIgnored private var legPlanner: LegPlanner!
    @ObservationIgnored private let now: () -> Date
    @ObservationIgnored private let cache: PlanCache
    @ObservationIgnored private var planTask: Task<Void, Never>?
    @ObservationIgnored private var planSeq = 0
    @ObservationIgnored private var lastRequestKey = ""
    @ObservationIgnored private var plannedKey = ""
    @ObservationIgnored private var plannedAt = Date.distantPast
    @ObservationIgnored private var hydrated: Set<String> = []
    /// Tokens by `savedTripKey`, so each trip is stored once however often it's opened or shared (`trip-snapshot.service`).
    @ObservationIgnored private var snapshots: [String: Task<String?, Never>] = [:]

    init(defaults: UserDefaults = .standard, service: DirectionsService = .shared, places: PlaceService,
         location: LocationService = .shared, portolan: PortolanStore = .shared, preferences: NavigationPreferencesStore = .shared,
         now: @escaping () -> Date = { .now }) {
        self.defaults = defaults
        self.service = service
        self.places = places
        self.location = location
        self.portolan = portolan
        self.preferences = preferences
        self.now = now
        cache = PlanCache(now: now)
        let mode = defaults.string(forKey: Key.selectedMode)
        selectedMode = mode.flatMap { SelectedMode.selectable.contains($0) ? $0 : nil } ?? SelectedMode.multi
        modeMix = defaults.stringArray(forKey: Key.modeMix) ?? []
        tripView = TripView(rawValue: defaults.string(forKey: Key.tripView) ?? "") ?? .timeline
        groupTrips = defaults.bool(forKey: Key.groupTrips)
        legPlanner = LegPlanner(
            legKey: { [unowned self] pair in requestKey(pair, timed: false) },
            fetchLeg: { [unowned self] leg, fresh in try await fetchLeg(leg, fresh: fresh) },
            departureTime: { [unowned self] in departureTime },
            onShow: { [unowned self] listing in showLegs(listing) }
        )
    }

    /// Plans a trip with stops in between a leg at a time (14d).
    var legs: LegPlanner { legPlanner }

    var selection: [String] { ModeSelection.selection(selectedMode: selectedMode, modeMix: modeMix) }
    var filledStops: [Waypoint] { waypoints.filter { $0.point != nil } }
    var hasFilledStop: Bool { waypoints.contains { $0.point != nil } }

    /// What the map draws: a trip opened from a stored copy, else the chosen one.
    var drawnTrip: TripOption? { openedTrip ?? chosenTrip }

    /// "Arrive by", ISO 8601: the last stop's time when it is one. Never both with `departureTime`.
    var arriveBy: String? {
        guard let last = waypoints.last?.timeConstraint, last.mode == .arriveBy else { return nil }
        return last.time
    }

    /// The trip as the rider will take it, so far as it has been chosen.
    var journey: TripOption? { legs.isActive ? legs.journey : chosenTrip }

    /// Each stop's time; the origin's is the trip's departure.
    var constraints: [WaypointTimeConstraint?] {
        waypoints.enumerated().map { i, waypoint in
            i > 0 ? waypoint.timeConstraint : departureTime.map { WaypointTimeConstraint(mode: .departAfter, time: $0) }
        }
    }

    /// The trip drawn on the map: the chosen one, else the lead trip.
    var chosenTrip: TripOption? {
        guard let list = trips?.trips else { return nil }
        return list.first { $0.id == selectedTripId } ?? ModeEstimates.leadTrip(list, isRecommended: \.isRecommended)
    }

    var defaultSort: String { preferences.defaultSort }

    var effectiveSort: String { sortOverride ?? defaultSort }

    private var routing: RoutingPreferenceSlices { preferences.routing }

    private var excludedModes: [String] {
        ModeSelection.excluded(for: selection, standing: preferences.excludedModes)
    }

    // MARK: Opening

    /// Restores the inputs a link carries; false when it carries no valid stop. A first stop of `here` is the current location.
    @discardableResult
    func apply(_ query: DirectionsUrlQuery) -> Bool {
        guard let parsed = DirectionsUrl.parse(query) else { return false }
        var stops = Waypoints.sharedLink(parsed.waypoints)
        if query.wp.first?.trimmingCharacters(in: .whitespaces).lowercased() == LinkFormat.hereWaypoint {
            stops.insert(currentLocationStop() ?? Waypoint(), at: 0)
        }
        while stops.count < 2 { stops.append(Waypoint()) }
        waypoints = stops
        if let mode = parsed.mode {
            selectedMode = SelectedMode.selectable.contains(mode) ? mode : SelectedMode.multi
            if selectedMode != SelectedMode.multi { modeMix = [] }
            defaults.set(selectedMode, forKey: Key.selectedMode)
        }
        if let sort = parsed.sort, TripRequest.sorts.contains(sort) { sortOverride = sort }
        if let depart = parsed.depart { departureTime = depart }
        afterStopsChanged()
        return true
    }

    /// The query the current inputs write back to the route.
    var query: DirectionsUrlQuery {
        DirectionsUrl.serialize(DirectionsUrlState(
            waypoints: Waypoints.urlWaypoints(waypoints),
            mode: selectedMode,
            sort: sortOverride,
            depart: departureTime
        ))
    }

    /// A place's Directions: From becomes Current location when it's empty and there's a fix; the place becomes To.
    func directionsTo(_ place: Place, at point: Coordinates) {
        if waypoints[0].point == nil, let here = currentLocationStop() { waypoints[0] = here }
        setStop(1, Waypoint(point: point, place: place))
    }

    /// A place's Plan route: the place becomes From; To stays as it was.
    func directionsFrom(_ place: Place, at point: Coordinates) {
        setStop(0, Waypoint(point: point, place: place))
    }

    /// The map menu's Directions here: as a place's, with the bare point named once geocoding answers.
    func directionsTo(_ point: Coordinates) {
        if waypoints[0].point == nil, let here = currentLocationStop() { waypoints[0] = here }
        placeStop(1, point, nil)
    }

    /// The map menu's Plan route from here.
    func directionsFrom(_ point: Coordinates) {
        placeStop(0, point, nil)
    }

    // MARK: Stops

    func currentLocationStop() -> Waypoint? {
        guard let here = location.coordinates else { return nil }
        return Waypoints.currentLocation(lat: here.lat, lng: here.lng, name: String(localized: "directions.currentLocation"))
    }

    /// A filled stop keeps the time already set on it.
    func setStop(_ index: Int, _ waypoint: Waypoint) {
        guard waypoints.indices.contains(index) else { return }
        var next = waypoint
        if next.point != nil, next.timeConstraint == nil { next.timeConstraint = waypoints[index].timeConstraint }
        waypoints[index] = next
        afterStopsChanged()
    }

    /// A map tap fills the first empty stop, or adds one when every stop is filled; a bare point is named once
    /// reverse geocoding answers.
    func fillFromMap(_ point: Coordinates, place: Place?) {
        if !waypoints.contains(where: { $0.point == nil }) { waypoints.append(Waypoint()) }
        guard let index = waypoints.firstIndex(where: { $0.point == nil }) else { return }
        placeStop(index, point, place)
    }

    /// Dragging a marker moves that stop: its place is cleared and the new point named.
    func moveStop(_ index: Int, to point: Coordinates) {
        placeStop(index, point, nil)
    }

    private func placeStop(_ index: Int, _ point: Coordinates, _ place: Place?) {
        setStop(index, Waypoint(point: point, place: place))
        guard place == nil else { return }
        Task { [service] in
            guard let named = try? await places.reverseGeocode(point) else { return }
            guard waypoints.indices.contains(index), waypoints[index].point == point, waypoints[index].place == nil else { return }
            waypoints[index] = Waypoint(point: point, place: named)
            renamePlannedStops()
        }
    }

    /// Swaps a stop with the one after it.
    func swapStops(_ index: Int = 0) {
        guard index + 1 < waypoints.count else { return }
        waypoints.swapAt(index, index + 1)
        afterStopsChanged()
    }

    func moveStop(from source: Int, to destination: Int) {
        guard waypoints.indices.contains(source), waypoints.indices.contains(destination), source != destination else { return }
        waypoints.insert(waypoints.remove(at: source), at: destination)
        afterStopsChanged()
    }

    /// Appends an empty stop; returns its index.
    @discardableResult
    func addStop() -> Int {
        waypoints.append(Waypoint())
        return waypoints.count - 1
    }

    /// Removes the stop when there are more than two; else empties it.
    func clearStop(_ index: Int) {
        guard waypoints.indices.contains(index) else { return }
        if waypoints.count > 2 {
            waypoints.remove(at: index)
            afterStopsChanged()
        } else {
            waypoints[index] = Waypoint()
            afterStopsChanged()
        }
    }

    /// Sets one stop's time, then moves whatever it made impossible (`updateTimeConstraint`).
    func setConstraint(_ index: Int, _ constraint: WaypointTimeConstraint?) {
        var pending = constraints
        guard pending.indices.contains(index) else { return }
        pending[index] = constraint
        let settled = LegSchedule.cascade(journey, pending, changedIndex: index)
        departureTime = settled[0]?.time
        for i in waypoints.indices.dropFirst() where settled[i] != waypoints[i].timeConstraint {
            waypoints[i].timeConstraint = settled[i]
        }
        plan()
    }

    // MARK: Ask (19c)

    /// Ask's proposed trip, planned as Directions plans it: its stops, time and mode, then the answer's own plan shown
    /// without a request, or planned now. The trips, or nil when none came back.
    func preview(stops: [Waypoint], departureTime: String?, kind: String, plan data: JSONValue?) async -> TripsResponse? {
        clearTrip()
        waypoints = stops
        self.departureTime = departureTime
        if selectedMode != SelectedMode.multi && selectedMode != kind {
            selectedMode = SelectedMode.multi
            modeMix = []
        }
        if let data { return showPlan(data) }
        plan()
        await planTask?.value
        return trips
    }

    /// `showPlan`: a plan made elsewhere for the current stops, listed exactly as if Directions had planned it.
    @discardableResult
    func showPlan(_ data: JSONValue) -> TripsResponse? {
        planTask?.cancel()
        let stops = filledStops
        let key = requestKey(stops)
        lastRequestKey = key
        let response = TripResponse.tripsResponse(data, waypoints: stops, now: now())
        guard !response.trips.isEmpty else { return nil }
        setTrips(response, keepSelection: false)
        plannedKey = key
        plannedAt = now()
        offline = false
        return response
    }

    /// The rider is at the stop starting this leg and sets off now.
    func leaveNow(_ leg: Int) {
        legs.leaveNow(leg)
    }

    /// The leg after the active one while it waits for the rider to say when they leave, and where it goes.
    var onwardLeg: (leg: Int, place: String)? {
        let next = legs.activeLeg + 1
        guard legs.isActive, next < legs.plans.count, legs.plans[next].status == .waiting else { return nil }
        let stops = filledStops
        guard next + 1 < stops.count else { return nil }
        return (next, Waypoints.label(stops[next + 1]))
    }

    /// Drops the stops and trips, and with them the line and markers.
    func clearTrip() {
        planTask?.cancel()
        legs.clear()
        lastRequestKey = ""
        plannedKey = ""
        waypoints = [Waypoint(), Waypoint()]
        trips = nil
        selectedTripId = nil
        openedTrip = nil
        tripPageDrawing = nil
        sortOverride = nil
        departureTime = nil
        loading = false
        refreshing = false
        offline = false
        tripsFilteredOut = false
    }

    private func afterStopsChanged() {
        hydrateStops()
        plan()
    }

    /// Looks up the full record for stops that only know an id, such as a link's stubs; the stop keeps its own point.
    private func hydrateStops() {
        for (index, waypoint) in waypoints.enumerated() {
            guard let id = waypoint.place?.id, DirectionsUrl.shareableWaypointId(id) != nil, !hydrated.contains(id) else { continue }
            hydrated.insert(id)
            Task {
                guard let full = try? await places.details(for: PlaceRoute.route(for: id)),
                      waypoints.indices.contains(index), waypoints[index].place?.id == id
                else { return }
                waypoints[index].place = full
                renamePlannedStops()
            }
        }
    }

    /// Keeps the planned stops showing the places the stops now hold, without re-planning.
    private func renamePlannedStops() {
        guard var response = trips else { return }
        let filled = filledStops
        response.waypoints = response.waypoints.enumerated().map { i, planned in
            guard i < filled.count, let place = filled[i].place, place != planned.place, !Waypoints.isCurrentLocation(filled[i])
            else { return planned }
            var renamed = planned
            renamed.place = place
            renamed.name = SearchResults.name(place)
            return renamed
        }
        trips = response
    }

    // MARK: Modes, sort, time

    func setModeSelection(_ selection: [String]) {
        selectedMode = ModeSelection.plannedMode(selection)
        modeMix = selection.count > 1 ? selection : []
        defaults.set(selectedMode, forKey: Key.selectedMode)
        defaults.set(modeMix, forKey: Key.modeMix)
        plan()
    }

    /// Picking the default clears this search's override.
    func setSort(_ sort: String) {
        sortOverride = sort == defaultSort ? nil : sort
        plan()
    }

    /// Leave after `departureTime`, or arrive by `arriveBy`; both nil is leave now.
    func setTime(departureTime: String?, arriveBy: String?) {
        self.departureTime = departureTime
        let arrival = departureTime == nil ? arriveBy.map { WaypointTimeConstraint(mode: .arriveBy, time: $0) } : nil
        if let last = waypoints.indices.last { waypoints[last].timeConstraint = arrival }
        plan()
    }

    func selectTrip(_ id: String) {
        selectedTripId = id
    }

    // MARK: Planning

    /// Identifies a search; a leg's key leaves its timing out, which the planner keys apart.
    private func requestKey(_ stops: [Waypoint], timed: Bool = true) -> String {
        TripRequest.key(
            points: stops.compactMap(\.point),
            mode: ([selectedMode] + selection).joined(separator: "+"),
            sort: effectiveSort,
            excludedModes: excludedModes,
            departureTime: timed ? departureTime ?? arriveBy.map { "arrive:\($0)" } : nil,
            preferences: routing.forMode(selectedMode)
        )
    }

    private func requestBody(_ stops: [Waypoint], departAt: String?, arriveBy: String?) -> TripRequestBody {
        TripRequest.body(
            Waypoints.tripStops(stops, arriveBy: arriveBy, originMotion: location.startMotion),
            TripRequestInputs(
                selectedMode: selectedMode,
                sort: effectiveSort,
                excludedModes: excludedModes,
                routingPreferences: routing.forMode(selectedMode),
                departureTime: departAt,
                requestId: TripRequest.newId(now: now()),
                availableVehicles: Vehicles.located(VehiclesStore.shared.activeVehicles)
            )
        )
    }

    /// One leg: its stops untimed, the timing applied, and what the rider still holds after the first leg.
    private func fetchLeg(_ leg: LegRequest, fresh: Bool) async throws -> TripsResponse {
        var stops = leg.waypoints
        for i in stops.indices { stops[i].timeConstraint = nil }
        var body = requestBody(stops, departAt: leg.timing.departAt, arriveBy: leg.timing.arriveBy)
        body.heldVehicle = leg.heldVehicle
        let response = try await fetchPlan(body, stops: stops, timed: leg.timing != LegTiming(), fresh: fresh)
        var fitting = response
        fitting.trips = response.trips.filter { ModeSelection.fits(selection: selection, modes: $0.segments.map(\.mode)) }
        return fitting
    }

    private func showLegs(_ listing: LegListing) {
        switch listing {
        case .unchanged(let isLoading):
            loading = isLoading
        case .trips(let response, let isLoading, let selectedId):
            loading = isLoading
            trips = response
            selectedTripId = selectedId ?? response.flatMap { ModeEstimates.leadTrip($0.trips, isRecommended: \.isRecommended)?.id }
            tripsFilteredOut = false
            if response != nil { framingRequest += 1 }
        }
    }

    /// Takes a listed trip. With stops in between, true when that moves on to the next leg instead of opening it.
    func choose(_ trip: TripOption) -> Bool {
        guard legs.isActive else {
            selectTrip(trip.id)
            return false
        }
        return legs.choose(trip.id)
    }

    /// Moves Current location stops to the latest fix.
    private func refreshCurrentLocation() {
        guard let fresh = currentLocationStop() else { return }
        for index in waypoints.indices where Waypoints.isCurrentLocation(waypoints[index]) && waypoints[index].point != fresh.point {
            waypoints[index] = fresh
        }
    }

    /// Re-plans the same search in place: no spinner and no plan cache, and the list survives a failure.
    func refresh() {
        plan(quiet: true)
    }

    /// Plans for the current inputs, unless they were planned already (`getDirections`).
    func plan(quiet: Bool = false) {
        refreshCurrentLocation()
        let stops = filledStops
        if stops.count > 2 {
            planTask?.cancel()
            planTask = nil
            lastRequestKey = ""
            plannedKey = ""
            offline = false
            legs.plan(stops, fresh: quiet)
            return
        }
        if legs.isActive {
            legs.clear()
            trips = nil
        }
        guard stops.count >= 2 else {
            planTask?.cancel()
            planTask = nil
            lastRequestKey = ""
            plannedKey = ""
            trips = nil
            selectedTripId = nil
            loading = false
            refreshing = false
            offline = false
            return
        }
        let key = requestKey(stops)
        if !quiet && key == lastRequestKey { return }
        if !quiet && key == plannedKey && trips != nil {
            lastRequestKey = key
            if departureTime == nil && now().timeIntervalSince(plannedAt) > PlanCache.leaveNowTTL { plan(quiet: true) }
            return
        }
        planTask?.cancel()
        planSeq += 1
        let seq = planSeq
        lastRequestKey = key
        if quiet { refreshing = true } else { loading = true; offline = false }
        let body = requestBody(stops, departAt: departureTime, arriveBy: arriveBy)
        let timed = departureTime != nil || arriveBy != nil
        let selection = selection
        let mode = selectedMode
        if !quiet, let destination = stops.last?.point { PlatformDonations.directions(to: destination, mode: mode) }
        planTask = Task {
            defer {
                if seq == planSeq {
                    loading = false
                    refreshing = false
                }
            }
            do {
                let response = try await fetchPlan(body, stops: stops, timed: timed, fresh: quiet)
                guard seq == planSeq, !Task.isCancelled else { return }
                var fitting = response
                fitting.trips = response.trips.filter { trip in ModeSelection.fits(selection: selection, modes: trip.segments.map(\.mode)) }
                setTrips(fitting, keepSelection: quiet)
                plannedKey = key
                plannedAt = now()
                offline = false
                tripsFilteredOut = !response.trips.isEmpty && fitting.trips.isEmpty
                recordPlannedTime(stops, mode: mode, response: fitting)
                if !quiet { framingRequest += 1 }
                await nameCurrentLocationOrigin(fitting)
            } catch {
                guard seq == planSeq, !Task.isCancelled else { return }
                lastRequestKey = ""
                guard !quiet else { return }
                trips = nil
                selectedTripId = nil
                plannedKey = ""
                if case .network? = error as? ApiError { offline = true } else { offline = false }
            }
        }
    }

    /// From the plan cache when the same request was planned recently, else from the server.
    private func fetchPlan(_ body: TripRequestBody, stops: [Waypoint], timed: Bool, fresh: Bool) async throws -> TripsResponse {
        let key = PlanCache.key(body)
        if !fresh, let cached = cache.read(key, ttl: timed ? PlanCache.timedTTL : PlanCache.leaveNowTTL) { return cached }
        let data: JSONValue
        if ConnectivityService.shared.status.isOffline {
            guard let offline = await service.planFromSavedAreas(body) else { throw ApiError.offline }
            data = offline
        } else {
            do {
                data = try await service.plan(body)
            } catch where error.networkErrorKind.isRetriable {
                guard let offline = await service.planFromSavedAreas(body) else { throw error }
                data = offline
            }
        }
        try Task.checkCancellation()
        var response = TripResponse.tripsResponse(data, waypoints: stops, now: now())
        response.trips = await portolan.curatedColors(response.trips)
        try Task.checkCancellation()
        cache.write(key, response)
        return response
    }

    /// A quiet re-plan keeps the chosen trip when the same way to go is still there.
    private func setTrips(_ response: TripsResponse, keepSelection: Bool) {
        let signature = keepSelection ? chosenTrip?.signature : nil
        let kept = signature.flatMap { sig in response.trips.first { $0.signature == sig } }
        trips = response
        selectedTripId = (kept ?? ModeEstimates.leadTrip(response.trips, isRecommended: \.isRecommended))?.id
    }

    /// Names the point a current-location trip set out from; the field still reads Current location.
    private func nameCurrentLocationOrigin(_ response: TripsResponse) async {
        guard let origin = response.waypoints.first, origin.place?.id == Waypoints.currentLocationId,
              let found = try? await places.reverseGeocode(origin.coordinate)
        else { return }
        let name = SearchResults.name(found)
        guard !name.isEmpty, var current = trips, current == response else { return }
        current.waypoints[0].name = name
        trips = current
    }

    // MARK: Travel times

    private var estimatePreferences: JSONValue { routing.forEstimates(ModeEstimates.estimateModes) }

    private func travelKey(_ points: [Coordinates], departureTime: String?) -> String {
        ModeEstimates.key(points: points, departureTime: departureTime, preferences: JSONText.string(estimatePreferences))
    }

    /// The key for the stops' travel times, or nil with fewer than two filled.
    var stopsTravelKey: String? {
        let points = filledStops.compactMap(\.point)
        return points.count >= 2 ? travelKey(points, departureTime: departureTime) : nil
    }

    private func recordPlannedTime(_ stops: [Waypoint], mode: String, response: TripsResponse) {
        let key = travelKey(stops.compactMap(\.point), departureTime: departureTime)
        let seconds = ModeEstimates.leadTrip(response.trips, isRecommended: \.isRecommended)?.totalDuration
        planned = planned.merging([mode: seconds], at: key)
    }

    /// Each mode button's time: planned beats estimated; loading while an answer is on its way.
    func modeTime(_ mode: String) -> TravelTime {
        guard let key = stopsTravelKey else { return .unknown }
        let isLoading = mode == selectedMode ? loading : pending.contains(key) && ModeEstimates.estimateModes.contains(mode)
        return ModeEstimates.travelTime(for: mode, planned: planned[key], estimated: estimated[key], loading: isLoading)
    }

    /// Asks for the modes the stops have no time for yet, leaving out the one a full plan is answering.
    func estimateStops() async {
        guard let key = stopsTravelKey else { return }
        let modes = ModeEstimates.modesToEstimate(planning: selectedMode, planned: planned[key], estimated: estimated[key])
        await estimate(key, points: filledStops.compactMap(\.point), modes: modes, departureTime: departureTime)
    }

    /// The stored mode's time from the user to `destination`; for all modes, the quickest once every mode is known.
    func placeTravelTime(from: Coordinates, to destination: Coordinates) -> (mode: String, time: TravelTime) {
        let key = travelKey([from, destination], departureTime: nil)
        let isLoading = pending.contains(key)
        return (selectedMode, ModeEstimates.travelTime(for: selectedMode, planned: planned[key], estimated: estimated[key], loading: isLoading))
    }

    func estimatePlace(from: Coordinates, to destination: Coordinates) async {
        let key = travelKey([from, destination], departureTime: nil)
        let known = (estimated[key] ?? [:]).merging(planned[key] ?? [:]) { $1 }
        let wanted = selectedMode == SelectedMode.multi
            ? ModeEstimates.estimateModes
            : [selectedMode].filter(ModeEstimates.estimateModes.contains)
        await estimate(key, points: [from, destination], modes: wanted.filter { known[$0] == nil }, departureTime: nil)
    }

    private func estimate(_ key: String, points: [Coordinates], modes: [String], departureTime: String?) async {
        guard !modes.isEmpty, !pending.contains(key) else { return }
        pending.insert(key)
        defer { pending.remove(key) }
        guard let times = try? await service.estimates(points, modes: modes, preferences: routing.forEstimates(modes),
                                                       departureTime: departureTime)
        else { return }
        estimated = estimated.merging(times, at: key)
    }

    // MARK: Opening a trip

    private func snapshotKey(_ trip: TripOption, query: DirectionsUrlQuery) -> String {
        let request = TripSnapshot.request(query, signature: trip.signature).objectValue ?? [:]
        return SavedTrips.key(request: request, segments: trip.signatureSegments, startTime: ISODate.format(trip.startTime))
    }

    /// Stores the trip once and returns its `pt` token, or nil when that fails; the trip page still finds it by signature.
    func snapshot(_ trip: TripOption, query: DirectionsUrlQuery) async -> String? {
        let key = snapshotKey(trip, query: query)
        let task = snapshots[key] ?? Task { [service] in
            try? await service.snapshot(request: TripSnapshot.request(query, signature: trip.signature), trip: trip.json)
        }
        snapshots[key] = task
        let token = await task.value
        if token == nil { snapshots[key] = nil }
        return token
    }

    /// Records a token already known to hold this trip, such as the one a link opened with.
    func rememberSnapshot(_ trip: TripOption, query: DirectionsUrlQuery, pt: String) {
        snapshots[snapshotKey(trip, query: query)] = Task { pt }
    }

    /// The trip a `pt` token holds, or nil when it's unknown, expired or unreadable.
    func openSnapshot(_ pt: String) async -> TripOption? {
        guard let json = try? await service.fetchSnapshot(pt), let object = json.objectValue else { return nil }
        return TripResponse.stored(object, now: now())
    }

    /// Draws `trip`, opened from a stored copy, in place of the chosen trip; nil goes back to the chosen one.
    func showOpenedTrip(_ trip: TripOption?) {
        openedTrip = trip
    }

    // MARK: Live transit (14c)

    /// Puts a trip moved onto another run in place of the one with its id, in the list and as the opened trip.
    func replaceTrip(_ trip: TripOption) {
        if let index = trips?.trips.firstIndex(where: { $0.id == trip.id }) { trips?.trips[index] = trip }
        if openedTrip?.id == trip.id { openedTrip = trip }
    }

    /// Drops trips the rider can no longer catch from the list.
    func removeTrips(_ ids: Set<String>) {
        guard var list = trips else { return }
        list.trips.removeAll { ids.contains($0.id) }
        trips = list
    }

    var transitPrefs: TripTransitModel.Prefs {
        TripTransitModel.Prefs(bufferMinutes: preferences.transitBufferMinutes, runPace: preferences.runPace, departureTime: departureTime)
    }
}
