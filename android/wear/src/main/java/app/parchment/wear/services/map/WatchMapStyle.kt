package app.parchment.wear.services.map

import android.content.Context
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.mapstyle.resolvePlaceholders
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okio.source
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil

/**
 * The one style the watch draws, `watch-mono` (31i), bundled with the app and written out with its origins filled in.
 * The map loads it as JSON, which works with no connection; offline downloads fetch it from [STYLE_URL], answered
 * from the file, since they only read over HTTP.
 */
class WatchMapStyle(private val context: Context) {
    private val file = File(context.filesDir, "map/style.json")
    private val lock = Mutex()
    private var writtenFor: String? = null
    private var started = false

    /** The style for [server]: tiles through its proxy, glyphs from its web origin. Starts the engine. */
    suspend fun json(server: String): String = lock.withLock {
        write(server)
        withContext(Dispatchers.IO) { file.readText() }
    }

    /** The same style by URL, for the offline downloader, which reads it over HTTP. */
    suspend fun url(server: String): String = lock.withLock {
        write(server)
        STYLE_URL
    }

    private suspend fun write(server: String) {
        if (!started) withContext(Dispatchers.Main) {
            MapLibre.getInstance(context.applicationContext)
            HttpRequestUtil.setOkHttpClient(OkHttpClient.Builder().addInterceptor(::intercept).build())
            started = true
        }
        if (writtenFor != server || !file.exists()) withContext(Dispatchers.IO) {
            val bundled = context.assets.open(ASSET).use { it.reader().readText() }
            file.parentFile?.mkdirs()
            file.writeText(resolvePlaceholders(bundled, server, ServerPreset.webOriginFor(server)))
            writtenFor = server
        }
    }

    private fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host != HOST) return chain.proceed(request)
        val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).header("Cache-Control", "no-store")
        if (!file.exists()) return builder.code(404).message("Not Found").body(okhttp3.ResponseBody.EMPTY).build()
        return builder.code(200).message("OK").body(file.source().buffer().asResponseBody(JSON, file.length())).build()
    }

    private companion object {
        const val ASSET = "map/watch-mono.json"
        const val HOST = "watch-style.parchment.invalid"
        const val STYLE_URL = "https://$HOST/watch-mono.json"
        val JSON = "application/json".toMediaType()
    }
}
