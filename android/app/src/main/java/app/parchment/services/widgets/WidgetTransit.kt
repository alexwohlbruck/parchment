package app.parchment.services.widgets

import app.parchment.AppContainer
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.getRouteBulletLabel
import app.parchment.lib.transit.resolveBullet
import app.parchment.lib.widgets.NearbyBoard
import app.parchment.lib.widgets.WidgetBullet
import app.parchment.lib.widgets.nearbyBoards
import app.parchment.types.Coordinates
import app.parchment.types.TransitRoute
import java.net.URLEncoder
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement

/** What the transit widgets share: boards near a point, lettered as the stop page letters them. */
internal object WidgetTransit {
    /** Boards within [radiusM] of [at] from `GET /transit/departures`, with the curated bullets there loaded; empty on failure. */
    suspend fun boards(container: AppContainer, at: Coordinates, nowMs: Long, radiusM: Int, runs: Int = 12): List<NearbyBoard> {
        val query = listOf("lat" to at.lat, "lng" to at.lng, "radius" to radiusM, "n" to runs, "windowMinutes" to 90, "time" to Instant.ofEpochMilli(nowMs))
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v.toString(), Charsets.UTF_8)}" }
        val boards = attempt { nearbyBoards(container.api.get<JsonElement>("/transit/departures?$query")) }.orEmpty()
        boards.map { Coordinates(it.lat, it.lng) }.distinct().forEach { container.portolanStore.ensureBulletsAt(it) }
        return boards
    }

    /** The route's bullet at [point]: curated where the pyramid knows it, else the feed's own. */
    fun bullet(container: AppContainer, route: TransitRoute, point: Coordinates): WidgetBullet {
        val name = route.shortName?.ifEmpty { null } ?: route.longName
        val curated = container.portolanStore.bullet(route.id, point, route.type?.let(RouteTypeValue::Gtfs), name)
        val resolved = resolveBullet(curated, getRouteBulletLabel(route.shortName, route.longName, route.type, container.strings), route.color, route.textColor)
        return WidgetBullet(resolved.label, resolved.color, resolved.textColor, resolved.shape.id)
    }

    suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
