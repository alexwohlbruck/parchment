package app.parchment.wear.views.home

import app.parchment.lib.api.NetworkException
import app.parchment.lib.api.OfflineRequestException
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchPlace
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.services.location.Here
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A place's travel time: [seconds] null when the mode has no route there. */
data class TravelTime(val seconds: Double?, val mode: TravelMode)

/** The mode a place's time and route open in: the one last used to go there, else driving. */
fun modeFor(context: WatchContext?, place: WatchPlace): TravelMode = TravelMode.of(context?.lastModes?.get(place.id)) ?: TravelMode.Driving

/** The places that get a time: every frequent and the first six favourites (31b *Requests*). */
fun timedPlaces(context: WatchContext): List<WatchPlace> = context.frequents + context.favourites.take(TIMED_FAVOURITES)

private const val TIMED_FAVOURITES = 6

/** Home and Saved places' travel times, fetched by the watch from its own fix. */
class HomeViewModel(
    private val scope: CoroutineScope,
    private val here: suspend () -> Here?,
    private val estimate: suspend (Here, Here, TravelMode) -> Double?,
) {
    private val _times = MutableStateFlow<Map<String, TravelTime>>(emptyMap())
    val times: StateFlow<Map<String, TravelTime>> = _times.asStateFlow()

    private val _offline = MutableStateFlow(false)
    /** *Times need a connection*: the last refresh couldn't reach the server. */
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    private var job: Job? = null

    fun refresh(context: WatchContext?) {
        val places = context?.let(::timedPlaces).orEmpty()
        if (places.isEmpty()) return
        job?.cancel()
        job = scope.launch {
            val from = here() ?: return@launch
            var unreachable = false
            val found = places.map { place ->
                async {
                    val mode = modeFor(context, place)
                    try {
                        place.id to TravelTime(estimate(from, Here(place.lat, place.lng), mode), mode)
                    } catch (e: IOException) {
                        if (e is NetworkException || e is OfflineRequestException) unreachable = true
                        null
                    }
                }
            }.awaitAll().filterNotNull().toMap()
            _offline.value = unreachable && found.isEmpty()
            _times.value = found
        }
    }
}
