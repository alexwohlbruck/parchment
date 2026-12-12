package app.parchment.wear.services.map

import app.parchment.lib.map.RasterManifest
import app.parchment.lib.map.TileId
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** One tile's answer: its bytes, or a wait the server asked for. */
sealed interface TileResponse {
    class Fresh(val bytes: ByteArray) : TileResponse
    data class Busy(val retryAfterMs: Long) : TileResponse
    data object Failed : TileResponse
}

/**
 * The server's raster tiles (31i *Endpoints*): the manifest and one tile at a time over one pooled connection,
 * with the watch's session, sent only to the server it belongs to. [server] is the API unless a debug launch points
 * it at a test tile server.
 */
class TileSource(private val server: () -> String, private val token: (server: String) -> String?) {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = CONCURRENT; maxRequests = CONCURRENT })
        .callTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun manifest(): RasterManifest = withContext(Dispatchers.IO) { manifestNow() }

    private suspend fun manifestNow(): RasterManifest = execute(request(MANIFEST_PATH).build()).use { response ->
        if (!response.isSuccessful) throw IOException("manifest ${response.code}")
        json.decodeFromString(RasterManifest.serializer(), response.body.string())
    }

    suspend fun tile(manifest: RasterManifest, variant: String, scale: Int, tile: TileId): TileResponse = withContext(Dispatchers.IO) { tileNow(manifest, variant, scale, tile) }

    private suspend fun tileNow(manifest: RasterManifest, variant: String, scale: Int, tile: TileId): TileResponse = runCatching {
        val request = request(manifest.path(variant, scale, tile))
            .header("Accept", "image/webp,image/png")
            .build()
        execute(request).use { response ->
            when (response.code) {
                200 -> TileResponse.Fresh(response.body.bytes())
                429, 503 -> TileResponse.Busy((response.header("Retry-After")?.toLongOrNull() ?: DEFAULT_RETRY_S) * 1000)
                else -> TileResponse.Failed
            }
        }
    }.getOrElse {
        if (it is kotlinx.coroutines.CancellationException) throw it
        android.util.Log.i("TileSource", "Tile ${tile.key} failed: $it")
        TileResponse.Failed
    }

    private fun request(path: String): Request.Builder {
        val base = server()
        return Request.Builder().url(base.trimEnd('/') + path).apply { token(base)?.let { header("Authorization", "Bearer $it") } }
    }

    private suspend fun execute(request: Request): Response = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) = continuation.resume(response) { _, _, _ -> response.close() }
        })
    }

    companion object {
        const val CONCURRENT = 4
        private const val MANIFEST_PATH = "/tiles/raster/manifest"
        private const val TIMEOUT_S = 20L
        private const val DEFAULT_RETRY_S = 2L
    }
}
