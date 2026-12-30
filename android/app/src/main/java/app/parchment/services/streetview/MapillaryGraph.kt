package app.parchment.services.streetview

import app.parchment.lib.api.ApiException
import app.parchment.lib.api.queryString
import app.parchment.lib.streetview.Lru
import app.parchment.lib.streetview.StreetNeighbour
import app.parchment.types.Coordinates
import app.parchment.types.GraphIds
import app.parchment.types.GraphNeighbours
import app.parchment.types.StreetImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

private const val GRAPH = "https://graph.mapillary.com"
private const val IMAGE_FIELDS = "id,camera_type,camera_parameters,width,height,compass_angle,computed_compass_angle,computed_rotation," +
    "geometry,computed_geometry,captured_at,creator,sequence,is_pano,thumb_1024_url,thumb_2048_url,thumb_original_url"
private const val NEIGHBOUR_RADIUS_M = 30
private const val NEIGHBOUR_LIMIT = 30

/**
 * The Mapillary Graph API, called directly with the server's public client token as Mapillary JS does. The token
 * rides in the `Authorization` header, never the URL. Images and sequences are kept for the session.
 */
class MapillaryGraph(private val http: OkHttpClient, private val token: () -> String?) {
    /** The native test server's stand-in, set by a debug launch's `--es mapillary-graph`. */
    var graphUrl = GRAPH

    private val json = Json { ignoreUnknownKeys = true }
    private val images = Lru<String, StreetImage>(100)
    private val sequences = Lru<String, List<String>>(20)

    suspend fun image(id: String): StreetImage = images[id] ?: get<StreetImage>("/$id?fields=$IMAGE_FIELDS").also { images[id] = it }

    /** The sequence's image ids in capture order. */
    suspend fun sequence(id: String): List<String> =
        sequences[id] ?: get<GraphIds>("/image_ids?" + queryString("sequence_id" to id)).data.map { it.id }.also { sequences[id] = it }

    /** Images within 30 m of [at], for tap to move. */
    suspend fun neighbours(at: Coordinates): List<StreetNeighbour> =
        get<GraphNeighbours>("/images?lat=${at.lat}&lng=${at.lng}&radius=$NEIGHBOUR_RADIUS_M&limit=$NEIGHBOUR_LIMIT&fields=id,geometry,computed_geometry")
            .data.mapNotNull { n -> (n.computedGeometry?.position ?: n.geometry?.position)?.let { StreetNeighbour(n.id, it) } }

    /** An image's bytes from Mapillary's signed CDN, which needs no token. */
    suspend fun bytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code)
            response.body.bytes()
        }
    }

    private suspend inline fun <reified T> get(path: String): T = withContext(Dispatchers.IO) {
        val token = token() ?: throw ApiException(401, "No Mapillary token")
        val request = Request.Builder().url(graphUrl + path).header("Authorization", "OAuth $token").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code)
            json.decodeFromString<T>(response.body.string())
        }
    }
}
