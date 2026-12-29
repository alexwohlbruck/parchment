package app.parchment.components.guidance.panels

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.ParkingDestination
import app.parchment.lib.guidance.ParkingOption
import app.parchment.lib.guidance.offersParking
import app.parchment.lib.guidance.parkingDestination
import app.parchment.lib.guidance.parkingOptions
import app.parchment.lib.guidance.parkingAisles
import app.parchment.lib.guidance.ParkedVehicle
import app.parchment.lib.guidance.segmentAt
import app.parchment.services.guidance.RouteSearchService
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStatus
import app.parchment.stores.guidance.GuidanceStops
import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.coroutines.CancellationException

/** Where a spot should lead from the ride under way, if it's one the traveller parks at the end of. */
fun rideParkingDestination(state: GuidanceState): ParkingDestination? {
    val route = state.route ?: return null
    val puck = state.progress?.puck ?: return null
    val index = segmentAt(route, puck.s)?.index ?: return null
    return parkingDestination(state.segments, index)
}

/** Near enough the end of the ride under way to look for parking, as the offer is. */
fun nearRideEnd(state: GuidanceState): Boolean {
    val route = state.route ?: return false
    val puck = state.progress?.puck ?: return false
    val span = segmentAt(route, puck.s) ?: return false
    return offersParking(state.segments, span.index, span.endDistance - puck.s)
}

/**
 * The web's `useParkingOffer` and `useParkingSearch`: whether to suggest parking unasked, the spots near the end of the
 * ride, and parking at one. Dismissing holds until the ride heads somewhere else.
 */
@Stable
class ParkingSearch(private val search: RouteSearchService, private val stops: GuidanceStops) {
    var options by mutableStateOf<List<ParkingOption>>(emptyList())
        private set
    var places by mutableStateOf<List<Place>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    /** The spot being parked at; the rest wait until it settles. */
    var parking by mutableStateOf<String?>(null)
        private set
    private var dismissedFor by mutableStateOf<Coordinates?>(null)

    private var checked by mutableStateOf<ParkingDestination?>(null)

    fun available(destination: ParkingDestination?) =
        destination != null && destination == checked && !loading && options.isNotEmpty()

    fun offered(state: GuidanceState): Boolean {
        val route = state.route ?: return false
        val puck = state.progress?.puck ?: return false
        val span = segmentAt(route, puck.s) ?: return false
        val destination = parkingDestination(state.segments, span.index) ?: return false
        if (state.status != GuidanceStatus.Navigating || destination.location == dismissedFor) return false
        return available(destination) && offersParking(state.segments, span.index, span.endDistance - puck.s)
    }

    fun dismiss(destination: ParkingDestination?) {
        dismissedFor = destination?.location
    }

    suspend fun find(destination: ParkingDestination) {
        if (available(destination)) return
        checked = null
        options = emptyList()
        places = emptyList()
        val vehicle = destination.vehicle
        loading = true
        failed = false
        try {
            var found = search.near(vehicle.presetId, destination.location, vehicle.searchMeters)
            options = parkingOptions(found, destination.location, vehicle)
            if (options.isEmpty() && vehicle == ParkedVehicle.Car) {
                found = parkingAisles(search.near("highway/service/parking_aisle", destination.location, 200.0), destination.location)
                options = parkingOptions(found, destination.location, vehicle)
            }
            checked = destination
            places = options.mapNotNull { option -> found.firstOrNull { it.id == option.id } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            options = emptyList()
            places = emptyList()
        } finally {
            loading = false
        }
    }

    suspend fun park(option: ParkingOption, label: String, destination: ParkingDestination?): Boolean {
        parking = option.id
        try {
            val parked = stops.parkAt(AddedStop(label, option.location))
            if (parked) dismiss(destination)
            return parked
        } finally {
            parking = null
        }
    }
}
