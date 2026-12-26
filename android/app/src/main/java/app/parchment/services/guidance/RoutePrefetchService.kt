package app.parchment.services.guidance

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import app.parchment.lib.api.Reachability
import app.parchment.lib.guidance.MeasuredLine
import app.parchment.lib.guidance.RouteTileBursts
import app.parchment.types.OfflineSource
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import app.parchment.services.map.MapLibreStart
import org.maplibre.android.offline.OfflineManager

private const val CONCURRENT = 6
private const val TAG = "RoutePrefetch"

/**
 * Fetches the tiles along the road ahead in one burst while guidance follows a route online, so the radio wakes once
 * for a long stretch and a dead zone ahead still has a map (`route-prefetch.service.ts`). Each tile goes into the
 * engine's ambient cache under the exact URL the map asks for.
 */
class RoutePrefetchService(
    context: Context,
    private val scope: CoroutineScope,
    private val http: OkHttpClient,
    private val connectivity: Reachability,
    private val loadSources: suspend () -> List<OfflineSource>,
) {
    private val network = context.getSystemService(ConnectivityManager::class.java)
    private val cache by lazy {
        MapLibreStart.ensure(context)
        OfflineManager.getInstance(context)
    }
    private val bursts = RouteTileBursts()
    private val permits = Semaphore(CONCURRENT)
    private var fetches = SupervisorJob()
    private var sources: List<OfflineSource>? = null
    private var lastZoom: Double? = null
    private var planning = false

    /** The map's zoom, read on the main thread; null while no map is up. */
    var zoom: () -> Double? = { null }

    private val dataSaver: Boolean
        get() = network?.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED

    /** Called on each progress update on the main thread; does nothing until the traveller is halfway through what's been fetched. */
    fun update(route: MeasuredLine, s: Double, mode: String) {
        val zoom = zoom()?.also { lastZoom = it } ?: lastZoom ?: return
        if (planning || !bursts.isDue(route, s, mode) || connectivity.isOffline || dataSaver) return
        planning = true
        scope.launch(fetches) {
            val sources = try {
                sources ?: loadSources().also { sources = it }
            } finally {
                planning = false
            }
            val cache = cache
            for (url in bursts.next(route, s, mode, zoom, sources)) {
                launch {
                    val stored = permits.withPermit { withContext(Dispatchers.IO) { store(cache, url) } }
                    if (!stored) bursts.failed(url)
                }
            }
        }
    }

    /** Guidance ended or the route changed. */
    fun stop() {
        fetches.cancel()
        planning = false
        fetches = SupervisorJob()
        bursts.reset()
        sources = null
    }

    private fun store(cache: OfflineManager, url: String): Boolean = try {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code != 200 && response.code != 204) return false
            val headers = CacheHeaders(response)
            cache.putResourceWithUrl(url, response.body.bytes(), headers.modified, headers.expires, headers.eTag, headers.mustRevalidate)
            true
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        false
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Couldn't fetch $url", e)
        false
    }
}

/** The caching headers the engine keeps with a preloaded resource, in seconds since 1970 (0 when absent). */
private class CacheHeaders(response: Response) {
    val modified = response.headers.getDate("Last-Modified")?.time?.div(1000) ?: 0
    val eTag: String? = response.header("ETag")
    val mustRevalidate = response.cacheControl.mustRevalidate || response.cacheControl.noCache
    val expires = response.cacheControl.maxAgeSeconds.takeIf { it >= 0 }?.let { System.currentTimeMillis() / 1000 + it }
        ?: response.headers.getDate("Expires")?.time?.div(1000) ?: 0
}
