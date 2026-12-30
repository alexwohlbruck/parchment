package app.parchment.stores.directions

import android.location.Location
import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.api.ApiException
import app.parchment.lib.directions.CURRENT_LOCATION_ID
import app.parchment.lib.directions.DEFAULT_TRIP_SORT
import app.parchment.lib.directions.DirectionsUrlState
import app.parchment.lib.directions.DirectionsUrlWaypoint
import app.parchment.lib.directions.ESTIMATE_MODES
import app.parchment.lib.directions.HeadingSources
import app.parchment.lib.directions.TRIP_SORTS
import app.parchment.lib.directions.TravelTime
import app.parchment.lib.directions.TravelTimes
import app.parchment.lib.directions.TripRequestInputs
import app.parchment.lib.directions.currentLocationWaypoint
import app.parchment.lib.directions.excludedFor
import app.parchment.lib.directions.fastestTravelTime
import app.parchment.lib.directions.fitsSelection
import app.parchment.lib.directions.isCurrentLocation
import app.parchment.lib.directions.leadTrip
import app.parchment.lib.directions.modeSelection
import app.parchment.lib.directions.modesToEstimate
import app.parchment.lib.directions.parseDirectionsQuery
import app.parchment.lib.directions.plannedMode
import app.parchment.lib.directions.serializeDirectionsQuery
import app.parchment.lib.directions.shareableWaypointId
import app.parchment.lib.directions.signatureSegments
import app.parchment.lib.directions.snapshotRequest
import app.parchment.lib.directions.toJson
import app.parchment.lib.directions.sharedLinkWaypoints
import app.parchment.lib.links.LinkFormat
import app.parchment.lib.directions.startMotion
import app.parchment.lib.directions.travelTimeFor
import app.parchment.lib.directions.travelTimesKey
import app.parchment.lib.directions.tripRequest
import app.parchment.lib.directions.tripRequestId
import app.parchment.lib.directions.tripRequestKey
import app.parchment.lib.directions.tripSignature
import app.parchment.lib.directions.tripsResponse
import app.parchment.lib.directions.tripOptionFromJson
import app.parchment.lib.directions.savedTripKey
import app.parchment.lib.directions.withTravelTimes
import app.parchment.lib.i18n.Translate
import app.parchment.lib.guidance.CompassReading
import app.parchment.lib.directions.LegBoard
import app.parchment.lib.directions.LegFetch
import app.parchment.lib.directions.LegPass
import app.parchment.lib.directions.LegRequest
import app.parchment.lib.directions.LegStatus
import app.parchment.lib.directions.cascadeConstraints
import app.parchment.lib.directions.chooseLeg
import app.parchment.lib.directions.chosenJourney
import app.parchment.lib.directions.legFetched
import app.parchment.lib.directions.leaveNow
import app.parchment.lib.directions.planLegs
import app.parchment.lib.directions.shownLeg
import app.parchment.lib.directions.stopToFill
import app.parchment.stores.preferences.NavigationPreferencesStore
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import app.parchment.lib.place.getPlaceRoute
import app.parchment.lib.place.placeLookup
import app.parchment.lib.preferences.forEstimates
import app.parchment.lib.preferences.forMode
import app.parchment.lib.search.getSearchResultName
import app.parchment.router.DirectionsQuery
import app.parchment.services.directions.DirectionsService
import app.parchment.services.directions.LEAVE_NOW_CACHE_TTL_MS
import app.parchment.services.directions.PLAN_CACHE_TTL_MS
import app.parchment.services.directions.PlanCache
import app.parchment.services.directions.planCacheKey
import app.parchment.services.place.PlaceService
import app.parchment.stores.PreferenceStorage
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.SelectedMode
import app.parchment.lib.directions.AdvicePrefs
import app.parchment.lib.directions.DEFAULT_BUFFER_MINUTES
import app.parchment.lib.directions.RUN_PACE_FACTOR
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import app.parchment.types.TripOption
import app.parchment.types.TripsResponse
import app.parchment.types.Waypoint
import java.io.IOException
import app.parchment.lib.api.OfflineRequestException
import app.parchment.lib.api.networkErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

enum class TripView(val id: String) { Timeline("timeline"), List("list") }

/**
 * Directions' inputs and results, like the web's `directions.store` and `directions.service`. [plannedKey] and [plannedAt]
 * name the search [trips] answers, so coming back from a trip page shows the list as it was.
 */
data class DirectionsState(
    val waypoints: List<Waypoint> = listOf(Waypoint(), Waypoint()),
    val selectedMode: String = SelectedMode.MULTI,
    val modeMix: List<String> = emptyList(),
    /** This search's own sort; null follows the rider's default. */
    val sortOverride: String? = null,
    /** "Leave after", ISO 8601; null is leave now. */
    val departureTime: String? = null,
    /** "Arrive by", ISO 8601, set on the destination. Never both with [departureTime]. */
    val arriveBy: String? = null,
    val trips: TripsResponse? = null,
    /** The planner found trips, but none fit the modes picked. */
    val tripsFilteredOut: Boolean = false,
    val selectedTripId: String? = null,
    /** A trip the trip page opened from a stored copy rather than from [trips]. */
    val openedTrip: TripOption? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val offline: Boolean = false,
    /** The trips shown were planned on the device from saved areas (`plannedOffline`). */
    val plannedOffline: Boolean = false,
    val plannedKey: String = "",
    val plannedAt: Long = 0,
    /** Legs planned one at a time, with three or more filled stops; null otherwise. */
    val legs: LegBoard? = null,
) {
    val selection: List<String> get() = modeSelection(selectedMode, modeMix)
    val filledStops: List<Waypoint> get() = waypoints.filter { it.point != null }
    val hasFilledStop: Boolean get() = waypoints.any { it.point != null }

    /** The trip drawn on the map: the chosen one, else the lead trip. */
    val chosenTrip: TripOption?
        get() = trips?.trips?.let { list -> list.firstOrNull { it.id == selectedTripId } ?: leadTrip(list) { it.isRecommended } }

    /** The legs chosen so far from the start, as one trip. */
    val journey: TripOption? get() = legs?.let { chosenJourney(it.plans) } ?: chosenTrip

    /** The leg after the active one, while it waits for the rider to say when they leave (`useOnwardLeg`). */
    val onwardLeg: Int? get() = legs?.let { board -> (board.activeLeg + 1).takeIf { board.plans.getOrNull(it)?.status == LegStatus.Waiting } }

    /** What the map draws: a trip opened from a stored copy, else the chosen one. */
    val drawnTrip: TripOption? get() = openedTrip ?: chosenTrip
}

/** Per-mode durations by `travelTimesKey`, from full plans and from the cheaper estimates; [pending] keys are being estimated. */
data class TravelTimesState(
    val planned: Map<String, TravelTimes> = emptyMap(),
    val estimated: Map<String, TravelTimes> = emptyMap(),
    val pending: Set<String> = emptySet(),
)

private val SELECTED_MODE = stringPreferencesKey("selectedMode")
private val MODE_MIX = stringPreferencesKey("modeMix")
private val TRIP_VIEW = stringPreferencesKey("tripView")
private val GROUP_TRIPS = stringPreferencesKey("groupTrips")

/**
 * [userLocation] is the device's latest fix, or null without one or without permission; [t] names Current location.
 */
class DirectionsStore(
    private val scope: CoroutineScope,
    private val service: DirectionsService,
    private val places: PlaceService,
    storage: PreferenceStorage,
    private val navigation: NavigationPreferencesStore,
    private val t: Translate,
    private val userLocation: () -> Location?,
    private val now: () -> Long = System::currentTimeMillis,
    /** The lines in the map's curated colours, before the trips reach the state (`withCuratedTripColors`). */
    private val curateTrips: suspend (List<TripOption>) -> List<TripOption> = { it },
    /** The user's active vehicles with a location (`locatedVehicles`, 20f). */
    private val availableVehicles: () -> List<JsonObject> = { emptyList() },
    private val isOffline: () -> Boolean = { false },
    private val compass: () -> CompassReading = { CompassReading(null, null, null) },
) {
    private val storedMode = storage.persisted(SELECTED_MODE, { it?.takeIf { mode -> mode in SelectedMode.SELECTABLE } ?: SelectedMode.MULTI }, { it })
    private val storedMix = storage.json(MODE_MIX, emptyList<String>())
    private val storedView = storage.persisted(TRIP_VIEW, { if (it == TripView.List.id) TripView.List else TripView.Timeline }, { it.id })
    private val storedGroup = storage.persisted(GROUP_TRIPS, { it == "true" }, { it.toString() })

    private val _state = MutableStateFlow(DirectionsState(selectedMode = storedMode.value, modeMix = storedMix.value))
    val state: StateFlow<DirectionsState> = _state.asStateFlow()

    val tripView: StateFlow<TripView> = storedView.flow
    val groupTrips: StateFlow<Boolean> = storedGroup.flow

    private val _travelTimes = MutableStateFlow(TravelTimesState())
    val travelTimes: StateFlow<TravelTimesState> = _travelTimes.asStateFlow()

    private val cache = PlanCache(now)
    private var planJob: Job? = null
    private var planSeq = 0
    private var lastRequestKey = ""
    private val hydrated = mutableSetOf<String>()

    /** The rider's default sort, and the one this search uses. */
    val defaultSort: String get() = navigation.sortPreference.value ?: DEFAULT_TRIP_SORT
    val effectiveSort: String get() = _state.value.sortOverride ?: defaultSort

    private val routing get() = navigation.routing.value
    private fun routingPreferences(mode: String = _state.value.selectedMode): JsonObject = routing.forMode(mode)

    /** Every estimable mode's preferences, which key the travel-time caches. */
    val estimatePreferences: JsonObject get() = routing.forEstimates(ESTIMATE_MODES)

    private fun excludedModes(state: DirectionsState = _state.value) = excludedFor(state.selection, navigation.excludedModes.value)

    init {
        // Changes in Route preferences or Settings re-plan at once; the request key skips what's already planned.
        scope.launch {
            combine(navigation.routing, navigation.excludedModes, navigation.sortPreference) { _, _, _ -> }.drop(1).collect { plan() }
        }
    }

    // Opening

    /** Restores the inputs a link carries; false when it carries no valid stop. A first stop of `here` is the current location. */
    fun applyQuery(query: DirectionsQuery): Boolean {
        val parsed = parseDirectionsQuery(query) ?: return false
        val stops = sharedLinkWaypoints(parsed.waypoints).toMutableList()
        if (query.wp.firstOrNull()?.trim().equals(LinkFormat.HERE_WAYPOINT, ignoreCase = true)) stops.add(0, currentLocationStop() ?: Waypoint())
        while (stops.size < 2) stops += Waypoint()
        _state.update { s ->
            val mode = parsed.mode?.takeIf { it in SelectedMode.SELECTABLE } ?: if (parsed.mode != null) SelectedMode.MULTI else s.selectedMode
            s.copy(
                waypoints = stops,
                selectedMode = mode,
                modeMix = if (mode == SelectedMode.MULTI) s.modeMix else emptyList(),
                sortOverride = parsed.sort?.takeIf { it in TRIP_SORTS } ?: s.sortOverride,
                departureTime = parsed.depart ?: s.departureTime,
            )
        }
        if (parsed.mode != null) storedMode.value = _state.value.selectedMode
        afterStopsChanged()
        return true
    }

    /** The query the current inputs write back to the route. */
    fun query(): DirectionsQuery {
        val s = _state.value
        return serializeDirectionsQuery(
            DirectionsUrlState(
                waypoints = s.filledStops.map { wp ->
                    val point = wp.point!!
                    DirectionsUrlWaypoint(point.lat, point.lng, wp.place?.let(::getSearchResultName)?.ifEmpty { null }, shareableWaypointId(wp.place?.id))
                },
                mode = s.selectedMode,
                sort = s.sortOverride,
                depart = s.departureTime,
            ),
        )
    }

    /** A place's Directions: From becomes Current location when it's empty and there's a fix; the place becomes To. */
    fun directionsTo(place: Place, at: Coordinates) {
        if (_state.value.waypoints.first().point == null) currentLocationStop()?.let { setStop(0, it) }
        setStop(1, Waypoint(at, place))
    }

    /** A place's Plan route: the place becomes From; To stays as it was. */
    fun directionsFrom(place: Place, at: Coordinates) = setStop(0, Waypoint(at, place))

    /** Directions to a bare point, named once reverse geocoding answers. */
    fun directionsTo(point: Coordinates) {
        if (_state.value.waypoints.first().point == null) currentLocationStop()?.let { setStop(0, it) }
        placeStop(1, point, null)
    }

    fun directionsFrom(point: Coordinates) = placeStop(0, point, null)

    // Stops

    fun currentLocationStop(): Waypoint? =
        userLocation()?.let { currentLocationWaypoint(it.latitude, it.longitude, t("directions.currentLocation", emptyMap())) }

    fun setStop(index: Int, waypoint: Waypoint) {
        _state.update { s -> s.copy(waypoints = s.waypoints.toMutableList().also { it[index] = waypoint }) }
        afterStopsChanged()
    }

    /** A map point fills the first empty stop, or a new last one; a bare point is named once reverse geocoding answers. */
    fun fillFromMap(point: Coordinates, place: Place?) {
        val index = stopToFill(_state.value.waypoints)
        if (index == _state.value.waypoints.size) _state.update { s -> s.copy(waypoints = s.waypoints + Waypoint()) }
        placeStop(index, point, place)
    }

    /** Dragging a marker moves that stop: its place is cleared and the new point named. */
    fun moveStop(index: Int, point: Coordinates) = placeStop(index, point, null)

    private fun placeStop(index: Int, point: Coordinates, place: Place?) {
        setStop(index, Waypoint(point, place))
        if (place != null) return
        scope.launch {
            val named = runCatching { places.reverseGeocode(point) }.getOrNull() ?: return@launch
            if (_state.value.waypoints.getOrNull(index)?.let { it.point == point && it.place == null } == true) setStop(index, Waypoint(point, named))
        }
    }

    fun swapStops() {
        _state.update { s -> s.copy(waypoints = s.waypoints.reversed()) }
        afterStopsChanged()
    }

    /** Clear on a stop: with more than two, its row goes; with two, the field empties. */
    fun clearStop(index: Int) {
        if (_state.value.waypoints.size <= 2) return setStop(index, Waypoint())
        _state.update { s -> s.copy(waypoints = s.waypoints.filterIndexed { i, _ -> i != index }) }
        afterStopsChanged()
    }

    /** Appends an empty stop, which the field list focuses. */
    fun addStop() = _state.update { s -> s.copy(waypoints = s.waypoints + Waypoint()) }

    /** Swaps a stop with the one after it. */
    fun swapWithNext(index: Int) = moveStopOrder(index, index + 1)

    /** Moves the stop at [from] to [to], as dragging its marker does. */
    fun moveStopOrder(from: Int, to: Int) {
        val stops = _state.value.waypoints
        if (from !in stops.indices || to !in stops.indices || from == to) return
        _state.update { s -> s.copy(waypoints = s.waypoints.toMutableList().apply { add(to, removeAt(from)) }) }
        afterStopsChanged()
    }

    /** A time on a stop: the origin's is the trip's departure; a later time pushes impossible stops after it (`cascadeConstraints`). */
    fun setStopTime(index: Int, constraint: WaypointTimeConstraint?) {
        val s = _state.value
        val pending = stopConstraints(s).toMutableList().also { it[index] = constraint }
        val settled = cascadeConstraints(s.journey, pending, index)
        _state.update { state ->
            state.copy(
                departureTime = settled.firstOrNull()?.time,
                waypoints = state.waypoints.mapIndexed { i, wp -> if (i == 0 || settled.getOrNull(i) == wp.timeConstraint) wp else wp.copy(timeConstraint = settled.getOrNull(i)) },
            )
        }
        plan()
    }

    /** Each stop's time: the origin's from the trip's departure, the rest their own. */
    fun stopConstraints(s: DirectionsState = _state.value): List<WaypointTimeConstraint?> = s.waypoints.mapIndexed { i, wp ->
        if (i > 0) wp.timeConstraint else s.departureTime?.let { WaypointTimeConstraint(WaypointTimeMode.DepartAfter, it) }
    }

    /** Makes [leg] the one whose options are listed. */
    fun setActiveLeg(leg: Int) {
        val board = _state.value.legs ?: return
        showLegs(board.copy(activeLeg = leg))
    }

    /** The rider is at the stop starting [leg] and sets off now. */
    fun leaveNow(leg: Int) {
        val board = _state.value.legs ?: return
        _state.update { it.copy(legs = leaveNow(board, leg)) }
        plan()
    }

    /**
     * Takes a listed trip. Planning leg by leg, true when that moves on to choosing the next leg; false means the trip
     * (with legs, the whole journey chosen so far) should open.
     */
    fun chooseTrip(id: String): Boolean {
        val s = _state.value
        val board = s.legs ?: return false.also { selectTrip(id) }
        val choice = chooseLeg(board, id, s.filledStops, s.departureTime, ::legPairKey) ?: return false
        runLegPass(choice.pass)
        if (!choice.advanced) _state.update { it.copy(openedTrip = it.journey) }
        return choice.advanced
    }

    /**
     * Ask's proposed trip (`useAskTripPreview`): its [stops] and [departureTime] set and, when the mode is neither Multi
     * nor [kind], Multi. [plan] (`POST /directions/`'s answer) shows without a request; without one it plans as usual.
     * The trips, or null when none came.
     */
    suspend fun preview(stops: List<Waypoint>, departureTime: String?, kind: String, plan: JsonObject?): TripsResponse? {
        clearTrip()
        _state.update {
            it.copy(
                waypoints = stops,
                departureTime = departureTime,
                arriveBy = null,
                selectedMode = if (it.selectedMode == SelectedMode.MULTI || it.selectedMode == kind) it.selectedMode else SelectedMode.MULTI,
            )
        }
        if (plan != null) {
            val response = runCatching { tripsResponse(plan, stops) }.getOrNull()?.takeIf { it.trips.isNotEmpty() } ?: return null
            val key = requestKey(stops)
            lastRequestKey = key
            setTrips(response, keepSelection = false)
            _state.update { it.copy(plannedKey = key, plannedAt = now()) }
            return response
        }
        plan()
        return state.first { !it.loading }.trips
    }

    /** Drops the stops and trips, and with them the line and markers. */
    fun clearTrip() {
        planJob?.cancel()
        lastRequestKey = ""
        cancelLegs()
        _state.update { DirectionsState(selectedMode = it.selectedMode, modeMix = it.modeMix) }
    }

    private fun afterStopsChanged() {
        hydrateStops()
        plan()
    }

    /** Looks up the full record for stops that only know an id, such as a link's stubs; the stop keeps its own point. */
    private fun hydrateStops() {
        _state.value.waypoints.forEachIndexed { index, wp ->
            val id = wp.place?.id ?: return@forEachIndexed
            if (shareableWaypointId(id) == null || !hydrated.add(id)) return@forEachIndexed
            val params = placeLookup(getPlaceRoute(id))?.params ?: return@forEachIndexed
            scope.launch {
                val full = runCatching { places.fetch(params) }.getOrNull() ?: return@launch
                val current = _state.value.waypoints.getOrNull(index)
                if (current?.place?.id == id) {
                    _state.update { s -> s.copy(waypoints = s.waypoints.toMutableList().also { it[index] = current.copy(place = full) }) }
                    renamePlannedStops()
                }
            }
        }
    }

    /** Keeps the planned stops showing the places the stops now hold, without re-planning. */
    private fun renamePlannedStops() {
        _state.update { s ->
            val trips = s.trips ?: return@update s
            val filled = s.filledStops
            s.copy(trips = trips.copy(waypoints = trips.waypoints.mapIndexed { i, planned ->
                val place = filled.getOrNull(i)?.place
                if (place == null || place == planned.place || place.id == CURRENT_LOCATION_ID) planned
                else planned.copy(place = place, name = getSearchResultName(place))
            }))
        }
    }

    // Modes, sort, time, view

    fun setModeSelection(selection: List<String>) {
        val mode = plannedMode(selection)
        storedMode.value = mode
        storedMix.value = if (selection.size > 1) selection else emptyList()
        _state.update { it.copy(selectedMode = mode, modeMix = storedMix.value) }
        plan()
    }

    /** Picking the default clears this search's override. */
    fun setSort(sort: String) {
        _state.update { it.copy(sortOverride = sort.takeIf { value -> value != defaultSort }) }
        plan()
    }

    /** Leave after [departureTime], or arrive by [arriveBy]; both null is leave now. */
    fun setTime(departureTime: String?, arriveBy: String?) {
        _state.update { it.copy(departureTime = departureTime, arriveBy = if (departureTime != null) null else arriveBy) }
        plan()
    }

    fun setTripView(view: TripView) {
        storedView.value = view
    }

    fun setGroupTrips(group: Boolean) {
        storedGroup.value = group
    }

    fun selectTrip(id: String) = _state.update { it.copy(selectedTripId = id) }

    // Planning

    private fun requestKey(stops: List<Waypoint>, s: DirectionsState = _state.value): String = tripRequestKey(
        stops,
        mode = (listOf(s.selectedMode) + s.selection).joinToString("+"),
        sort = effectiveSort,
        excludedModes = excludedModes(s),
        departureTime = s.departureTime ?: s.arriveBy?.let { "arrive:$it" },
        preferences = routingPreferences(s.selectedMode),
    )

    private fun buildRequest(stops: List<Waypoint>, s: DirectionsState = _state.value, leg: LegRequest? = null): JsonObject {
        val fix = userLocation()
        val reading = compass()
        return tripRequest(
            stops,
            TripRequestInputs(
                selectedMode = s.selectedMode,
                sort = effectiveSort,
                excludedModes = excludedModes(s),
                routingPreferences = routingPreferences(s.selectedMode),
                departureTime = if (leg != null) leg.timing.departAt else s.departureTime,
                arriveBy = if (leg != null) leg.timing.arriveBy else s.arriveBy,
                heldVehicle = leg?.heldVehicle,
                availableVehicles = availableVehicles(),
                originMotion = fix?.let {
                    startMotion(
                        HeadingSources(
                            course = it.bearing.toDouble().takeIf { _ -> it.hasBearing() },
                            speed = it.speed.toDouble().takeIf { _ -> it.hasSpeed() },
                            compass = reading.heading,
                            compassAccuracy = reading.accuracy,
                        ),
                    )
                },
                requestId = tripRequestId(now()),
            ),
        )
    }

    /** Moves Current location stops to the latest fix. */
    private fun refreshCurrentLocation() {
        val fresh = currentLocationStop() ?: return
        _state.update { s ->
            s.copy(waypoints = s.waypoints.map { wp -> if (wp.isCurrentLocation && wp.point != fresh.point) fresh else wp })
        }
    }

    /** Re-plans the same search in place: no spinner and no plan cache, and the list survives a failure. */
    fun refresh() = plan(quiet = true)

    /** Plans for the current inputs, unless they were planned already (`getDirections`). */
    fun plan(quiet: Boolean = false) {
        refreshCurrentLocation()
        val s = _state.value
        val stops = s.filledStops
        if (stops.size < 2) {
            planJob?.cancel()
            planJob = null
            lastRequestKey = ""
            _state.update { it.copy(trips = null, selectedTripId = null, plannedKey = "", loading = false, refreshing = false, offline = false) }
            return
        }
        if (stops.size >= 3) return planLegsNow(quiet)
        if (s.legs != null) {
            cancelLegs()
            _state.update { it.copy(legs = null, trips = null, plannedKey = "") }
        }
        val key = requestKey(stops, s)
        if (!quiet && key == lastRequestKey) return
        if (!quiet && key == s.plannedKey && s.trips != null) {
            lastRequestKey = key
            if (s.departureTime == null && now() - s.plannedAt > LEAVE_NOW_CACHE_TTL_MS) plan(quiet = true)
            return
        }
        planJob?.cancel()
        val seq = ++planSeq
        lastRequestKey = key
        _state.update { if (quiet) it.copy(refreshing = true) else it.copy(loading = true, offline = false) }
        val request = buildRequest(stops, s)
        planJob = scope.launch {
            try {
                val (planned, plannedOffline) = planOnlineOrSaved(request, stops, timed = s.departureTime != null || s.arriveBy != null, fresh = quiet)
                if (seq != planSeq) return@launch
                // Only the trips that use the modes picked for this search.
                val response = planned.copy(trips = planned.trips.filter { trip -> fitsSelection(s.selection, trip.segments.map { it.mode }) })
                setTrips(response, keepSelection = quiet)
                _state.update {
                    it.copy(
                        plannedKey = key, plannedAt = now(), offline = false, plannedOffline = plannedOffline,
                        tripsFilteredOut = planned.trips.isNotEmpty() && response.trips.isEmpty(),
                    )
                }
                recordPlannedTime(stops, s, response)
                nameCurrentLocationOrigin(response)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq != planSeq) return@launch
                lastRequestKey = ""
                val offline = e is IOException && e !is ApiException
                _state.update { if (quiet) it else it.copy(trips = null, selectedTripId = null, plannedKey = "", offline = offline) }
            } finally {
                if (seq == planSeq) _state.update { it.copy(loading = false, refreshing = false) }
            }
        }
    }

    /** The server's plan, or with no connection (or none answering) the saved areas' (`planFromSavedAreas`). */
    private suspend fun planOnlineOrSaved(request: JsonObject, stops: List<Waypoint>, timed: Boolean, fresh: Boolean): Pair<TripsResponse, Boolean> {
        suspend fun saved(error: Exception?): Pair<TripsResponse, Boolean> {
            val answer = service.planFromSavedAreas(request, t) ?: throw error ?: OfflineRequestException()
            return tripsResponse(answer, stops) to true
        }
        if (isOffline()) return saved(null)
        return try {
            fetchPlan(request, stops, timed, fresh) to false
        } catch (e: IOException) {
            if (networkErrorKind(e).isRetriable) saved(e) else throw e
        }
    }

    /** From the plan cache when the same request was planned recently, else from the server. */
    private suspend fun fetchPlan(request: JsonObject, stops: List<Waypoint>, timed: Boolean, fresh: Boolean): TripsResponse {
        val key = planCacheKey(request)
        val cached = if (fresh) null else cache.read(key, if (timed) PLAN_CACHE_TTL_MS else LEAVE_NOW_CACHE_TTL_MS)
        return cached ?: tripsResponse(service.plan(request), stops).let { it.copy(trips = curateTrips(it.trips)) }.also { cache.write(key, it) }
    }

    /** A quiet re-plan keeps the chosen trip when the same way to go is still there. */
    private fun setTrips(response: TripsResponse, keepSelection: Boolean) {
        _state.update { s ->
            val previous = if (keepSelection) s.chosenTrip else null
            val signature = previous?.let { tripSignature(it.signatureSegments()) }
            val kept = signature?.let { sig -> response.trips.firstOrNull { tripSignature(it.signatureSegments()) == sig } }
            s.copy(trips = response, selectedTripId = (kept ?: leadTrip(response.trips) { it.isRecommended })?.id)
        }
    }

    /** Names the point a current-location trip set out from; the field still reads Current location. */
    private suspend fun nameCurrentLocationOrigin(response: TripsResponse) {
        val origin = response.waypoints.firstOrNull()?.takeIf { it.place?.id == CURRENT_LOCATION_ID } ?: return
        val found = runCatching { places.reverseGeocode(origin.coordinate) }.getOrNull() ?: return
        val name = getSearchResultName(found).ifEmpty { return }
        _state.update { s ->
            val trips = s.trips?.takeIf { it === response } ?: return@update s
            s.copy(trips = trips.copy(waypoints = listOf(origin.copy(name = name)) + trips.waypoints.drop(1)))
        }
    }

    // Legs (`leg-planner.ts`)

    private val legJobs = mutableMapOf<Int, Job>()

    /** A leg's inputs other than its timing. */
    private fun legPairKey(pair: List<Waypoint>): String = requestKey(pair.map { it.copy(timeConstraint = null) })

    private fun planLegsNow(fresh: Boolean) {
        planJob?.cancel()
        lastRequestKey = ""
        val s = _state.value
        runLegPass(planLegs(s.legs ?: LegBoard(), s.filledStops, s.departureTime, ::legPairKey, fresh), fresh)
    }

    private fun runLegPass(pass: LegPass, fresh: Boolean = false) {
        pass.cancelled.forEach { legJobs.remove(it)?.cancel() }
        showLegs(pass.board)
        pass.fetches.forEach { fetch -> legJobs[fetch.index] = scope.launch { fetchLeg(fetch, fresh) } }
    }

    private suspend fun fetchLeg(fetch: LegFetch, fresh: Boolean) {
        val s = _state.value
        val stops = fetch.request.waypoints.map { it.copy(timeConstraint = null) }
        val request = buildRequest(stops, s, fetch.request)
        val response = try {
            fetchPlan(request, stops, timed = true, fresh = fresh).let { planned ->
                planned.copy(trips = planned.trips.filter { trip -> fitsSelection(s.selection, trip.segments.map { it.mode }) })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        legJobs.remove(fetch.index)
        val board = _state.value.legs ?: return
        val next = legFetched(board, fetch.index, fetch.key, response)
        if (next === board) return
        _state.update { it.copy(legs = next) }
        // Legs after this one may set off from when it arrives.
        val now = _state.value
        runLegPass(planLegs(next, now.filledStops, now.departureTime, ::legPairKey))
    }

    /** Lists the active leg's options, each carrying on from the legs chosen before it. */
    private fun showLegs(board: LegBoard) {
        val shown = shownLeg(board)
        _state.update { s ->
            val same = shown.signature.isNotEmpty() && shown.signature == s.plannedKey && s.trips != null
            s.copy(
                legs = board,
                loading = shown.loading,
                trips = if (same) s.trips else shown.response,
                selectedTripId = if (same) s.selectedTripId else shown.selectedTripId,
                plannedKey = shown.signature,
                plannedAt = if (same) s.plannedAt else now(),
                tripsFilteredOut = false,
                offline = false,
            )
        }
    }

    private fun cancelLegs() {
        legJobs.values.forEach { it.cancel() }
        legJobs.clear()
    }

    // Travel times

    private fun travelKey(points: List<Coordinates>, departureTime: String?) = travelTimesKey(points, departureTime, estimatePreferences.toString())

    /** The key for the stops' travel times, or null with fewer than two filled. */
    fun stopsTravelKey(s: DirectionsState = _state.value): String? =
        s.filledStops.mapNotNull { it.point }.takeIf { it.size >= 2 }?.let { travelKey(it, s.departureTime) }

    private fun recordPlannedTime(stops: List<Waypoint>, s: DirectionsState, response: TripsResponse) {
        val key = travelKey(stops.mapNotNull { it.point }, s.departureTime)
        val seconds = leadTrip(response.trips) { it.isRecommended }?.totalDuration
        _travelTimes.update { it.copy(planned = withTravelTimes(it.planned, key, mapOf(s.selectedMode to seconds))) }
    }

    /** Each mode button's time: planned beats estimated; loading while an answer is on its way. */
    fun modeTimes(times: TravelTimesState, s: DirectionsState): Map<String, TravelTime> {
        val key = stopsTravelKey(s) ?: return SelectedMode.SELECTABLE.associateWith { TravelTime.Unknown }
        val planned = times.planned[key]
        val estimated = times.estimated[key]
        return SelectedMode.SELECTABLE.associateWith { mode ->
            val loading = if (mode == s.selectedMode) s.loading else key in times.pending && mode in ESTIMATE_MODES
            travelTimeFor(mode, planned, estimated, loading)
        }
    }

    /** Asks for the modes the stops have no time for yet, leaving out the one a full plan is answering. */
    suspend fun estimateStops() {
        val s = _state.value
        val key = stopsTravelKey(s) ?: return
        val times = _travelTimes.value
        val modes = modesToEstimate(s.selectedMode, times.planned[key], times.estimated[key])
        estimate(key, s.filledStops.mapNotNull { it.point }, modes, s.departureTime)
    }

    /** The stored mode's time from the user to [destination]; for all modes, the quickest once every mode is known. */
    fun placeTravelTime(times: TravelTimesState, from: Coordinates, destination: Coordinates): Pair<String, TravelTime> {
        val key = travelKey(listOf(from, destination), null)
        val planned = times.planned[key]
        val estimated = times.estimated[key]
        val mode = _state.value.selectedMode
        val loading = key in times.pending
        val time = if (mode == SelectedMode.MULTI && !(planned != null && mode in planned)) fastestTravelTime(planned, estimated, loading)
        else travelTimeFor(mode, planned, estimated, loading)
        return mode to time
    }

    suspend fun estimatePlace(from: Coordinates, destination: Coordinates) {
        val key = travelKey(listOf(from, destination), null)
        val times = _travelTimes.value
        val known = times.estimated[key].orEmpty() + times.planned[key].orEmpty()
        val mode = _state.value.selectedMode
        val modes = (if (mode == SelectedMode.MULTI) ESTIMATE_MODES else listOf(mode).filter { it in ESTIMATE_MODES }).filter { it !in known }
        estimate(key, listOf(from, destination), modes, null)
    }

    private suspend fun estimate(key: String, points: List<Coordinates>, modes: List<String>, departureTime: String?) {
        if (modes.isEmpty() || key in _travelTimes.value.pending) return
        _travelTimes.update { it.copy(pending = it.pending + key) }
        try {
            val estimates = service.estimates(points, modes, routing.forEstimates(modes), departureTime)
            _travelTimes.update { it.copy(estimated = withTravelTimes(it.estimated, key, estimates)) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A failed estimate leaves the button icon-only.
        } finally {
            _travelTimes.update { it.copy(pending = it.pending - key) }
        }
    }

    // Opening a trip

    /** Tokens by `savedTripKey`, so each trip is stored once however often it's opened or shared (`trip-snapshot.service`). */
    private val snapshots = mutableMapOf<String, CompletableDeferred<String>>()

    private fun snapshotKey(query: DirectionsQuery, sig: String, trip: TripOption) =
        savedTripKey(JsonObject(snapshotRequest(query, sig)), trip.signatureSegments(), trip.startTime.toString())

    /** Stores the trip and returns its `pt` token, or null when that fails; the trip page still finds it by signature. */
    suspend fun snapshot(query: DirectionsQuery, sig: String, trip: TripOption): String? {
        val key = snapshotKey(query, sig, trip)
        val pending = snapshots.getOrPut(key) {
            CompletableDeferred<String>().also { result ->
                scope.launch {
                    runCatching { service.snapshot(snapshotRequest(query, sig), trip.toJson()) }.fold(result::complete, result::completeExceptionally)
                }
            }
        }
        return try {
            pending.await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            snapshots.remove(key)
            null
        }
    }

    /** Records a token already known to hold this trip, such as the one a link opened with. */
    fun rememberSnapshot(query: DirectionsQuery, sig: String, trip: TripOption, pt: String) {
        snapshots[snapshotKey(query, sig, trip)] = CompletableDeferred(pt)
    }

    /** The trip a `pt` token holds, or null when it's unknown, expired or unreadable. */
    suspend fun openSnapshot(pt: String): TripOption? = try {
        tripOptionFromJson(service.fetchSnapshot(pt))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Draws [trip], opened from a stored copy, in place of the chosen trip; null goes back to the chosen one. */
    fun showOpenedTrip(trip: TripOption?) = _state.update { it.copy(openedTrip = trip) }

    /** Puts a trip moved onto another run in place of the one with its id, in the list and as the opened trip. */
    fun replaceTrip(trip: TripOption) = _state.update { s ->
        s.copy(
            trips = s.trips?.let { list -> list.copy(trips = list.trips.map { if (it.id == trip.id) trip else it }) },
            openedTrip = s.openedTrip?.let { if (it.id == trip.id) trip else it },
        )
    }

    /** Drops trips the rider can no longer catch. */
    fun removeTrips(ids: Set<String>) = _state.update { s -> s.copy(trips = s.trips?.let { it.copy(trips = it.trips.filter { trip -> trip.id !in ids }) }) }

    /** The rider's buffer, depart-at time and run pace, as the advice reads them (`useTripAdvice`). */
    val advicePrefs: AdvicePrefs
        get() {
            val transit = routing.forMode(SelectedMode.TRANSIT)
            val walking = routing.forMode(SelectedMode.WALKING)
            val buffer = (transit["transitBufferMinutes"] as? JsonPrimitive)?.doubleOrNull ?: DEFAULT_BUFFER_MINUTES
            val wheelchair = listOf(walking, transit).any { (it["wheelchairAccessible"] as? JsonPrimitive)?.booleanOrNull == true }
            val slow = ((walking["walkingSpeed"] as? JsonPrimitive)?.doubleOrNull ?: DEFAULT_WALKING_SPEED_KPH) < DEFAULT_WALKING_SPEED_KPH
            val runPace = RUN_PACE_FACTOR.takeUnless { wheelchair || slow }
            return AdvicePrefs(buffer, _state.value.departureTime, runPace)
        }
}

/** `DEFAULT_WALKING_SPEED_KPH`: a slower walker isn't asked to run. */
private const val DEFAULT_WALKING_SPEED_KPH = 5.1
