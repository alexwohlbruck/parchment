package app.parchment.services.car

import app.parchment.lib.car.LimitWay
import app.parchment.lib.car.decodeCarRoadTile
import app.parchment.lib.car.limitAt
import app.parchment.lib.car.limitTile
import app.parchment.lib.car.reliableLimitFix
import app.parchment.lib.location.RoadSnap
import app.parchment.lib.location.TrackedPosition
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** One z15 street tile covers roughly a kilometre. Fetch by tile, never by GPS point or route. */
internal class RoamLimitSource(
    private val scope: CoroutineScope,
    private val load: suspend (String) -> List<LimitWay>,
    private val now: () -> Long = System::currentTimeMillis,
    private val display: (Double?) -> Unit,
) {
    private class Entry(val ways: List<LimitWay>, val expires: Long)
    private val cache = LinkedHashMap<String, Entry>()
    private var request: Job? = null
    private var expiry: Job? = null
    private var latest: RoadSnap? = null
    private var target: String? = null

    fun clear() {
        latest = null
        target = null
        request?.cancel()
        request = null
        expiry?.cancel()
        expiry = null
        display(null)
    }

    /** Called on the car surface's main scope. A late tile is matched to the latest fix only. */
    fun update(server: String, track: TrackedPosition, snap: RoadSnap?, atMs: Long) {
        val time = now()
        if (snap == null || !reliableLimitFix(track, snap, time - atMs)) {
            latest = null
            display(null)
            return
        }
        latest = snap
        expiry?.cancel()
        expiry = scope.launch {
            delay(4_001L - (time - atMs))
            latest = null
            display(null)
        }
        val url = server.trimEnd('/') + "/proxy/barrelman/" + limitTile(snap.position)
        target = url
        val hit = cache[url]?.takeIf { time < it.expires }
        display(hit?.ways?.limitAt(snap))
        if (hit != null || request?.isActive == true) return
        request = scope.launch {
            val ways = load(url)
            if (cache.size >= 3) cache.remove(cache.keys.first())
            cache[url] = Entry(ways, now() + if (ways.isEmpty()) 60_000L else 900_000L)
            if (target == url) display(latest?.let(ways::limitAt))
        }
    }
}

internal suspend fun loadLimitWays(client: OkHttpClient, url: String): List<LimitWay> = withContext(Dispatchers.IO) {
    try {
        val call = client.newCall(Request.Builder().url(url).build())
        call.timeout().timeout(6, TimeUnit.SECONDS)
        call.execute().use { response ->
            val source = response.body.source()
            if (response.code != 200 || source.request(4_194_305L)) emptyList()
            else decodeCarRoadTile(source.readByteArray())
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}
