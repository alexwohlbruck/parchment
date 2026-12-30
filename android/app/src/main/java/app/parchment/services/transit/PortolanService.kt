package app.parchment.services.transit

import app.parchment.lib.api.ApiClient
import app.parchment.lib.transit.PortolanBullet
import app.parchment.lib.transit.PortolanIndexEntry
import app.parchment.lib.transit.RouteIndex
import app.parchment.lib.transit.StopIndex
import app.parchment.lib.transit.portolan.MergedTier
import app.parchment.lib.transit.portolan.parseMergedTier
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** `portolan-client.service.ts`: Portolan's pyramid index and per-feed indexes through the server's tile proxy. */
class PortolanService(private val api: ApiClient) {
    /** Every pyramid; a failure is none. */
    suspend fun regions(): List<PortolanIndexEntry> =
        (fetch("index.json") as? JsonArray).orEmpty().mapNotNull { decode(PortolanIndexEntry.serializer(), it) }

    /** `<feed>/routes.json`; null when the feed publishes none. Entries without a label are skipped. */
    suspend fun routeIndex(feed: String): RouteIndex? =
        (fetch("${encode(feed)}/routes.json") as? JsonObject)?.mapNotNull { (id, entry) -> decode(PortolanBullet.serializer(), entry)?.let { id to it } }?.toMap()

    /** `<feed>/stops.json`; null when the feed publishes none. */
    suspend fun stopIndex(feed: String): StopIndex? =
        (fetch("${encode(feed)}/stops.json") as? JsonObject)?.mapNotNull { (key, osm) -> (osm as? JsonPrimitive)?.takeIf { it.isString }?.let { key to it.content } }?.toMap()

    /** `ensureMerged`'s fetch: a merged tier's manifest and class style, or null when the server has none. */
    suspend fun mergedTier(tier: String): Pair<MergedTier, JsonObject?>? {
        val tiles = fetch("$tier/tiles.json") as? JsonObject ?: return null
        val merged = parseMergedTier(tier, tiles) ?: return null
        return merged to feedStyle(tier)
    }

    /** `<feed>/style.json`: the feed's per-class widths and opacities. */
    suspend fun feedStyle(feed: String): JsonObject? = fetch("${encode(feed)}/style.json") as? JsonObject

    /** Where the network's tiles are served, for the engine to fetch directly. */
    val proxyBase: String get() = api.baseUrl.trimEnd('/') + BASE

    private suspend fun fetch(path: String): JsonElement? = try {
        api.get<JsonElement>("$BASE/$path")
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, element: JsonElement): T? =
        runCatching { json.decodeFromJsonElement(serializer, element) }.getOrNull()

    private fun encode(feed: String) = URLEncoder.encode(feed, Charsets.UTF_8.name()).replace("+", "%20")

    private companion object {
        const val BASE = "/proxy/portolan"
        val json = Json { ignoreUnknownKeys = true }
    }
}
