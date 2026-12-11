package app.parchment.services.ask

import app.parchment.lib.api.ApiException
import app.parchment.lib.ask.askHistory
import app.parchment.lib.ask.askWaypoints
import app.parchment.lib.ask.loneWebPlace
import app.parchment.lib.ask.proposedTrip
import app.parchment.lib.i18n.Translate
import app.parchment.stores.ask.AskHistoryStore
import app.parchment.stores.ask.AskStore
import app.parchment.stores.directions.DirectionsStore
import app.parchment.stores.library.CanvasesStore
import app.parchment.stores.library.RoutesStore
import app.parchment.types.AskAccess
import app.parchment.types.AskEvent
import app.parchment.types.AskPoint
import app.parchment.types.AskRequest
import app.parchment.types.AskTrip
import app.parchment.types.AskTripPlan
import app.parchment.types.AskWhere
import app.parchment.types.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * `ask.service.ts`: access, asking with the stream applied to the store as it arrives, and cancelling. Questions run in
 * the app's scope, so rotation, the sheet and views pushed over Ask never cancel one.
 */
class AskService(
    private val scope: CoroutineScope,
    private val store: AskStore,
    private val history: AskHistoryStore,
    private val directions: DirectionsStore,
    private val routes: RoutesStore,
    private val canvases: CanvasesStore,
    private val t: Translate,
    @Volatile var backend: AskBackend,
) {
    private var job: Job? = null
    private var loading: Deferred<AskAccess?>? = null

    private val _openPlace = MutableSharedFlow<Place>(extraBufferCapacity = 1)

    /** A lone place a web lookup found, to open as if its card were tapped. */
    val openPlace: SharedFlow<Place> = _openPlace

    /** Quiet: a failure leaves access as it was and shows nothing. */
    suspend fun loadAccess(fresh: Boolean = false): AskAccess? {
        store.state.value.access?.takeIf { !fresh }?.let { return it }
        loading?.takeIf { !fresh && it.isActive }?.let { return it.await() }
        val request = scope.async {
            try {
                backend.access()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        loading = request
        val access = request.await()
        if (access != null) store.setAccess(access)
        return access
    }

    /** Signed out: Ask isn't offered and nothing is requested. */
    fun signedOut() {
        cancel()
        store.reset()
        store.setAccess(null)
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    fun ask(question: String, where: AskWhere, followUp: Boolean = false, skill: String? = null, placeId: String? = null, point: AskPoint? = null) {
        cancel()
        val turns = if (followUp) askHistory(store.state.value.exchanges) else null
        store.start(question, skill, placeId, point, followUp)
        val request = AskRequest(
            question = question, history = turns?.takeIf { it.isNotEmpty() }, skill = skill, placeId = placeId, point = point,
            lat = where.lat, lng = where.lng, here = where.here, places = where.places.takeIf { it.isNotEmpty() }, units = where.units,
        )
        job = scope.launch {
            try {
                backend.events(request).collect(::apply)
                store.apply(AskEvent.Done)
                val state = store.state.value
                history.record(state.threadId, state.threadCreatedAt, state.exchanges)
                if (store.isOnMap.value) loneWebPlace(state.current)?.let(_openPlace::tryEmit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (isActive) refused(e)
            } catch (_: Exception) {
                if (isActive) store.fail(t("ask.error", emptyMap()))
            }
        }
    }

    /** A reopened conversation's trip is planned again; its saved plan went stale. */
    fun replan(trip: AskTrip) {
        val id = store.state.value.current?.id ?: return
        preview(trip.copy(plan = null), id)
    }

    /** An event and its side effects: a proposed trip planned, the library following an archive (19c). */
    private fun apply(event: AskEvent) {
        store.apply(event)
        when (event) {
            is AskEvent.Trip -> if (store.isOpen) store.state.value.current?.id?.let { preview(event.trip, it) }
            is AskEvent.Archived -> when (event.kind) {
                "route" -> routes.followArchived(event.id, event.archived)
                "canvas" -> canvases.followArchived(event.id, event.archived)
            }
            else -> Unit
        }
    }

    /** `useAskTripPreview`: plans the trip as Directions does and shows only the one Ask proposes. */
    private fun preview(trip: AskTrip, exchangeId: String) {
        val stops = askWaypoints(trip, directions.currentLocationStop(), t("directions.currentLocation", emptyMap()))
        scope.launch {
            val response = directions.preview(stops, trip.time?.takeIf { it.mode == "departAfter" }?.at, trip.kind, trip.plan)
            if (store.state.value.exchanges.firstOrNull { it.id == exchangeId }?.trip != trip) return@launch
            val chosen = response?.let { planned ->
                trip.tripIndex?.let(planned.trips::getOrNull) ?: proposedTrip(planned.trips, trip.kind, trip.lines.orEmpty())
            }
            if (response == null || chosen == null) return@launch store.setPlan(exchangeId, AskTripPlan.Failed)
            store.setPlan(exchangeId, AskTripPlan.Planned(response, chosen.id))
            directions.selectTrip(chosen.id)
        }
    }

    /** A refusal before the stream: the server's message, and access as it now stands. */
    private suspend fun refused(error: ApiException) {
        val body = refusal(error.body)
        fun string(key: String) = (body?.get(key) as? JsonPrimitive)?.contentOrNull
        if (error.status == 429 && string("reason") == "quota-exceeded") {
            store.setAccess(AskAccess.QuotaExceeded((body?.get("limit") as? JsonPrimitive)?.intOrNull ?: 0, string("resetsAt").orEmpty()))
        }
        store.fail(string("message") ?: error.serverMessage ?: t("ask.error", emptyMap()))
        if (error.status == 403 || error.status == 501) loadAccess(fresh = true)
    }
}
