package app.parchment.services.guidance

import app.parchment.lib.guidance.serverRouteMode
import app.parchment.lib.api.ApiClient
import app.parchment.lib.geo.boundsAround
import app.parchment.lib.geo.boundsOfPoints
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.polylineStart
import app.parchment.lib.guidance.AlongRouteCategories
import app.parchment.services.search.CategorySearchBody
import app.parchment.services.search.SearchService
import app.parchment.types.Coordinates
import app.parchment.types.MapBounds
import app.parchment.types.Place
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

// The web's services/guidance/route-search.service.ts and parking.service.ts.

/** A place along the route ahead: [alongDistance] metres on, and the seconds stopping there adds, when it could be routed. */
@Serializable
data class AheadResult(val place: Place, val alongDistance: Double, val detourSeconds: Double? = null)

private const val PARKING_MAX_RESULTS = 25
private const val NEAR_STRETCH_METERS = 15_000.0
private const val NEAR_PAD_KM = 1.0

class RouteSearchService(private val api: ApiClient, private val search: SearchService) {
    private val json = Json { ignoreUnknownKeys = true }

    /** `POST /search/along-route`: places on or near [route], the line still ahead. */
    suspend fun ahead(route: List<Coordinates>, mode: String, query: String? = null, categories: List<String>? = null): List<AheadResult> {
        val body = buildJsonObject {
            putJsonArray("route") { route.forEach { point -> addJsonObject { put("lat", point.lat); put("lng", point.lng) } } }
            put("mode", serverRouteMode(mode))
            query?.takeIf { it.isNotBlank() }?.let { put("query", it) }
            categories?.let { ids -> putJsonArray("categories") { ids.forEach(::add) } }
        }
        val results = api.post<JsonObject?>("/search/along-route", body.toString())?.get("results") as? JsonArray
        return results.orEmpty().mapNotNull { runCatching { json.decodeFromJsonElement(AheadResult.serializer(), it) }.getOrNull() }
    }

    @Volatile private var alongRouteCategories: AlongRouteCategories? = null

    /** `GET /search/along-route/categories`, once per launch. */
    suspend fun categories(): AlongRouteCategories =
        alongRouteCategories ?: api.get<AlongRouteCategories>("/search/along-route/categories").also { alongRouteCategories = it }

    /**
     * Places of [presetId] ahead on [route] with their detours; where the server can't search along the route for it,
     * the category search over the next stretch of road, nearest the way first and without a detour.
     */
    suspend fun aheadOrNear(route: List<Coordinates>, mode: String, presetId: String): List<AheadResult> {
        val along = try {
            ahead(route, mode, categories = listOf(presetId))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (along.isNotEmpty()) return along
        val start = route.firstOrNull() ?: return emptyList()
        val stretch = polylineStart(route, NEAR_STRETCH_METERS)
        val box = boundsOfPoints(stretch) ?: return emptyList()
        val pad = boundsAround(start, NEAR_PAD_KM).let { (it.north - it.south) / 2 to (it.east - it.west) / 2 }
        val bounds = MapBounds(box.maxLat + pad.first, box.minLat - pad.first, box.maxLng + pad.second, box.minLng - pad.second)
        val places = search.searchByCategory(CategorySearchBody(presetId, bounds, PARKING_MAX_RESULTS, sort = "distance")).results
        return places.mapNotNull { place -> place.geometry?.value?.center?.let { AheadResult(place, distanceMeters(start, it)) } }
            .sortedBy { it.alongDistance }
    }

    /** Places of [presetId] within [radiusMeters] of [center], nearest first. */
    suspend fun near(presetId: String, center: Coordinates, radiusMeters: Double): List<Place> =
        search.searchByCategory(CategorySearchBody(presetId, boundsAround(center, radiusMeters / 1000), PARKING_MAX_RESULTS, sort = "distance")).results
}
