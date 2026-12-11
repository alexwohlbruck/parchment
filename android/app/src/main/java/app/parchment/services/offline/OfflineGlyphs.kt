package app.parchment.services.offline

import app.parchment.lib.offline.LayerOptions
import app.parchment.services.map.WebFile
import app.parchment.services.map.WebFiles
import app.parchment.services.map.toWebFile
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Request

/**
 * The label glyphs areas draw offline: the web's seven ranges for every map style's font stacks, saved once per device
 * and answered beside the bundled Latin ones. The engine's own glyph download asks for every range of every stack,
 * which the web host rate-limits.
 */
class OfflineGlyphs(private val files: OfflineFiles, private val http: OkHttpClient, private val scope: CoroutineScope) : WebFiles {
    private var running: Job? = null

    /** A saved range under `fonts/<stack>/<range>.pbf`. */
    override fun find(path: String): WebFile? {
        val parts = path.split('/')
        if (parts.size != 3 || parts[0] != "fonts") return null
        return File(File(files.glyphs, parts[1]), parts[2]).takeIf { it.isFile }?.toWebFile()
    }

    /** Fetches the ranges no copy has yet; [bundled] tells which the app already carries. A range the host lacks is saved empty. */
    fun ensure(template: String?, fontstacks: List<String>, bundled: (String) -> Boolean) {
        template ?: return
        if (running?.isActive == true) return
        val wanted = fontstacks.flatMap { stack -> LayerOptions.GLYPH_RANGES.map { stack to "$it-${it + 255}" } }
            .filter { (stack, range) -> !bundled("fonts/$stack/$range.pbf") && find("fonts/$stack/$range.pbf") == null }
        if (wanted.isEmpty()) return
        running = scope.launch(Dispatchers.IO) {
            val permits = Semaphore(CONCURRENCY)
            wanted.map { (stack, range) -> launch { permits.withPermit { fetch(template, stack, range) } } }
        }
    }

    private fun fetch(template: String, stack: String, range: String) {
        val url = template.replace("{fontstack}", URLEncoder.encode(stack, "UTF-8").replace("+", "%20")).replace("{range}", range)
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.code != 200 && response.code != 404) return
                val glyphs = response.code == 200 && response.body.contentType()?.subtype != "html"
                val target = File(File(files.glyphs, stack), "$range.pbf")
                files.write(target) { file -> file.writeBytes(if (glyphs) response.body.bytes() else ByteArray(0)) }
            }
        } catch (_: IOException) {
        } catch (_: IllegalArgumentException) {
        }
    }

    /**
     * A glyph range neither saved nor bundled, asked for with no network, answers as an empty range: the engine
     * otherwise holds back every label of a tile that names one character outside the saved scripts.
     */
    val offlineFallback = Interceptor { chain ->
        val request = chain.request()
        val segments = request.url.pathSegments
        if (segments.size != 3 || segments[0] != "fonts" || !segments[2].endsWith(".pbf")) return@Interceptor chain.proceed(request)
        try {
            chain.proceed(request)
        } catch (_: IOException) {
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(ByteArray(0).toResponseBody("application/x-protobuf".toMediaType())).build()
        }
    }

    fun removeAll() {
        running?.cancel()
        running = null
        files.glyphs.deleteRecursively()
    }

    private companion object {
        const val CONCURRENCY = 4
    }
}
