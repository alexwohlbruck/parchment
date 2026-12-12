package app.parchment.services.widgets

import android.content.Context
import app.parchment.AppContainer
import app.parchment.lib.directions.ESTIMATE_MODES
import app.parchment.lib.directions.TripRequestInputs
import app.parchment.lib.directions.parseDirectionsQuery
import app.parchment.lib.directions.requestDirectionsQuery
import app.parchment.lib.directions.savedTripRoute
import app.parchment.lib.directions.tripRequest
import app.parchment.lib.directions.tripRequestId
import app.parchment.lib.directions.tripsResponse
import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.lib.preferences.forMode
import app.parchment.lib.router.RoutePath
import app.parchment.lib.timeline.TimelineRange
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.boardingPoint
import app.parchment.lib.transit.resolveBullet
import app.parchment.lib.transit.localRouteId
import app.parchment.lib.widgets.LeaveByCache
import app.parchment.lib.widgets.LeaveByDestination
import app.parchment.lib.widgets.LeaveByKind
import app.parchment.lib.widgets.LeavePlan
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.lib.widgets.leaveByReloadAtMs
import app.parchment.lib.widgets.leavePlans
import app.parchment.lib.widgets.rankDestinations
import app.parchment.lib.widgets.upcomingPlans
import app.parchment.lib.widgets.visitPatterns
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import app.parchment.types.LocationHistoryEntry
import app.parchment.types.SelectedMode
import app.parchment.types.TimelineSegment
import app.parchment.types.Waypoint
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Leave by's side of the refresh job (23i): where the user likely heads next, and plans there from the last fix. */
object LeaveByRefresh {
    const val KIND = "leave-by"
    private const val PATTERNS_MAX_AGE_MS = 24 * 3_600_000L
    private const val PATTERNS_DAYS = 28L

    fun destinations(snapshot: PlatformSnapshot): Pair<List<LeaveByDestination>, List<LeaveByDestination>> =
        snapshot.frequents.map { it.destination(kindOf(it.frequentType)) } to snapshot.places.filter { it.frequentType == null }.map { it.destination(LeaveByKind.Place) }

    /** Plans for the destination shown; returns when to plan again. */
    suspend fun refresh(context: Context, container: AppContainer, nowMs: Long): Long {
        val snapshot = container.platformSnapshot.snapshot.value
        refreshPatterns(container, snapshot, nowMs)
        val here = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }
        val (frequents, places) = destinations(snapshot)
        val ranked = rankDestinations(nowMs, here, frequents, places, container.widgetStore.cache().patterns, upcomingTrips(container, nowMs))
        val shown = container.widgetStore.pick(KIND, ranked)
        val remembered = shown?.let { container.widgetStore.cache().tripMemory.modeTo(Coordinates(it.lat, it.lng)) }
        val mode = (remembered ?: container.directionsStore.state.value.selectedMode).takeIf { it in ESTIMATE_MODES } ?: SelectedMode.DRIVING
        val plans = if (here != null && shown != null) plan(container, here, shown, mode) else emptyList()
        container.widgetStore.update { it.copy(leaveBy = LeaveByCache(nowMs, ranked, shown?.id, mode, plans, located = here != null)) }
        return leaveByReloadAtMs(nowMs, upcomingPlans(plans, shown?.arriveByMs, nowMs).firstOrNull()?.leaveMs)
    }

    private fun kindOf(type: String?) = when (type) {
        "home" -> LeaveByKind.Home
        "work" -> LeaveByKind.Work
        "school" -> LeaveByKind.School
        else -> LeaveByKind.Custom
    }

    private fun SnapshotPlace.destination(kind: LeaveByKind) = LeaveByDestination(id, kind, label, lat, lng, path)

    private fun upcomingTrips(container: AppContainer, nowMs: Long): List<LeaveByDestination> =
        container.savedTripsStore.trips.value.mapNotNull { trip ->
            val body = trip.body ?: return@mapNotNull null
            if (trip.archivedAt != null) return@mapNotNull null
            val start = runCatching { Instant.parse(body.startTime).toEpochMilli() }.getOrNull()?.takeIf { it > nowMs } ?: return@mapNotNull null
            val end = parseDirectionsQuery(requestDirectionsQuery(body.request))?.waypoints?.lastOrNull() ?: return@mapNotNull null
            LeaveByDestination(trip.id, LeaveByKind.Trip, trip.name ?: end.label.orEmpty(), end.lat, end.lng,
                RoutePath.format(savedTripRoute(body, trip.id)), departAtMs = start)
        }

    private suspend fun refreshPatterns(container: AppContainer, snapshot: PlatformSnapshot, nowMs: Long) {
        val cache = container.widgetStore.cache()
        if (cache.patternsAtMs?.let { nowMs - it < PATTERNS_MAX_AGE_MS } == true) return
        val credentials = container.integrationsStore.dawarichCredentials() ?: return
        val range = TimelineRange(Instant.ofEpochMilli(nowMs).minusSeconds(PATTERNS_DAYS * 86_400), Instant.ofEpochMilli(nowMs))
        val zone = ZoneId.systemDefault()
        val history = attempt { container.timelineService.history(range, range, zone.id, credentials) } ?: return
        val arrivals = history.entries.mapNotNull { entry ->
            val stop = (entry as? LocationHistoryEntry.Stop)?.stop ?: return@mapNotNull null
            runCatching { stop.coordinate to Instant.parse(stop.startTime).toEpochMilli() }.getOrNull()
        }
        val patterns = visitPatterns(arrivals, snapshot.places.map { it.id to Coordinates(it.lat, it.lng) }, zone)
        container.widgetStore.update { it.copy(patterns = patterns, patternsAtMs = nowMs) }
    }

    private suspend fun plan(container: AppContainer, here: Coordinates, to: LeaveByDestination, mode: String): List<LeavePlan> {
        val waypoints = listOf(Waypoint(here), Waypoint(to.coordinates))
        val request = tripRequest(
            waypoints,
            TripRequestInputs(
                selectedMode = mode,
                sort = "recommended",
                excludedModes = emptyList(),
                routingPreferences = container.navigationPreferencesStore.routing.value.forMode(mode),
                departureTime = null,
                requestId = tripRequestId(),
            ),
        )
        val trips = attempt { tripsResponse(container.directionsService.plan(request), waypoints).trips } ?: return emptyList()
        val boarding = trips.flatMap { it.segments }.mapNotNull(::boardingPoint).distinct()
        boarding.forEach { container.portolanStore.ensureBulletsAt(it) }
        return leavePlans(trips, mode) { segment -> bullet(container, segment) }
    }

    /** The ride's line as the stop page letters it: the curated bullet where the pyramid knows it, else the feed's name. */
    private fun bullet(container: AppContainer, segment: TimelineSegment): WidgetBullet {
        val routeId = ((segment.transitDetails?.get("route") as? JsonObject)?.get("id") as? JsonPrimitive)?.content
        val curated = routeId?.let {
            container.portolanStore.bullet(localRouteId(it), boardingPoint(segment), segment.routeType?.let(RouteTypeValue::Planner), listOf(segment.lineName))
        }
        val resolved = resolveBullet(curated, segment.lineName.orEmpty(), segment.lineColor, segment.lineTextColor)
        return WidgetBullet(resolved.label, resolved.color, resolved.textColor, resolved.shape.id)
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
