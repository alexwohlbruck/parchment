package app.parchment.services.layers

import app.parchment.lib.layers.BoundsResolution
import app.parchment.lib.layers.boundsFromBbox
import app.parchment.lib.layers.geoJsonBounds
import app.parchment.lib.layers.resolveSpecBounds
import app.parchment.types.GeometryBounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** `resolveSpecBounds`: the area a source covers, fetching its GeoJSON or TileJSON when it has to. Null keeps the camera still. */
class LayerBoundsService(private val http: OkHttpClient) {
    suspend fun bounds(spec: JsonObject): GeometryBounds? = when (val resolution = resolveSpecBounds(spec)) {
        is BoundsResolution.Known -> resolution.bounds
        is BoundsResolution.GeoJson -> json(resolution.url)?.let(::geoJsonBounds)
        is BoundsResolution.TileJson ->
            boundsFromBbox(((json(resolution.url) as? JsonObject)?.get("bounds") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull })
    }

    private suspend fun json(url: String): JsonElement? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) null else Json.parseToJsonElement(response.body.string())
            }
        }.getOrNull()
    }
}
