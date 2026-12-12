package app.parchment.wear.services.offline

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class PackBounds(val west: Double, val south: Double, val east: Double, val north: Double)

@Serializable
data class PackCreate(val bounds: PackBounds, val variant: String, val scale: Int, val format: String = "webp")

@Serializable
data class PackCreated(val packId: String, val tileCount: Int, val estimatedBytes: Long)

@Serializable
data class PackState(val status: String, val progress: Double = 0.0, val bytes: Long? = null, val version: String)

/** What the server said to a pack request. */
sealed interface PackAnswer<out T> {
    data class Ok<T>(val value: T) : PackAnswer<T>
    /** Not now: over a limit, the renderer busy or full. */
    data class Later(val afterMs: Long) : PackAnswer<Nothing>
    /** Never: the area is too big or not a pack. */
    data object Refused : PackAnswer<Nothing>
}

/** 31l's pack endpoints, on the same server and session as the map's tiles. */
class PackClient(private val server: () -> String, private val token: (server: String) -> String?) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun http(socketFactory: SocketFactory?) = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_S, TimeUnit.SECONDS)
        .apply { socketFactory?.let(::socketFactory) }
        .build()

    suspend fun create(body: PackCreate, socketFactory: SocketFactory? = null): PackAnswer<PackCreated> = withContext(Dispatchers.IO) {
        val request = request("/tiles/raster/packs")
            .post(json.encodeToString(PackCreate.serializer(), body).toRequestBody(JSON_TYPE))
            .build()
        http(socketFactory).newCall(request).execute().use { res ->
            when {
                res.isSuccessful -> PackAnswer.Ok(json.decodeFromString(PackCreated.serializer(), res.body.string()))
                res.code == 429 || res.code >= 500 -> PackAnswer.Later(retryAfterMs(res.header("Retry-After")))
                else -> PackAnswer.Refused
            }
        }
    }

    suspend fun status(packId: String, socketFactory: SocketFactory? = null): PackAnswer<PackState> = withContext(Dispatchers.IO) {
        http(socketFactory).newCall(request("/tiles/raster/packs/$packId").build()).execute().use { res ->
            when {
                res.isSuccessful -> PackAnswer.Ok(json.decodeFromString(PackState.serializer(), res.body.string()))
                res.code == 404 -> PackAnswer.Refused
                else -> PackAnswer.Later(retryAfterMs(res.header("Retry-After")))
            }
        }
    }

    /**
     * Downloads the archive into [into], resuming from what's already there with `Range` and `If-Range`, and reports
     * bytes so far of the whole. Returns the finished size.
     */
    suspend fun download(packId: String, into: File, socketFactory: SocketFactory? = null, progress: (Long, Long) -> Unit): PackAnswer<Long> = withContext(Dispatchers.IO) {
        val etagFile = File(into.path + ".etag")
        val have = if (into.exists() && etagFile.exists()) into.length() else 0L
        if (have == 0L) into.delete()
        val request = request("/tiles/raster/packs/$packId/file").apply {
            if (have > 0) {
                header("Range", "bytes=$have-")
                header("If-Range", etagFile.readText())
            }
        }.build()
        http(socketFactory).newCall(request).execute().use { res ->
            when (res.code) {
                200, 206 -> {
                    val append = res.code == 206
                    val start = if (append) have else 0L
                    val total = res.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                        ?: res.header("Content-Length")?.toLongOrNull()?.plus(start)
                        ?: throw IOException("no length")
                    res.header("ETag")?.let { etagFile.writeText(it) }
                    var written = start
                    java.io.FileOutputStream(into, append).use { out ->
                        val buffer = ByteArray(BUFFER)
                        val body = res.body.byteStream()
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = body.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            written += n
                            progress(written, total)
                        }
                    }
                    if (written != total) throw IOException("short download: $written of $total")
                    etagFile.delete()
                    PackAnswer.Ok(written)
                }
                416 -> {
                    into.delete()
                    etagFile.delete()
                    PackAnswer.Later(0)
                }
                404 -> PackAnswer.Refused
                else -> PackAnswer.Later(retryAfterMs(res.header("Retry-After")))
            }
        }
    }

    private fun request(path: String): Request.Builder {
        val base = server()
        return Request.Builder().url(base.trimEnd('/') + path).apply { token(base)?.let { header("Authorization", "Bearer $it") } }
    }

    private fun retryAfterMs(header: String?) = (header?.toLongOrNull() ?: DEFAULT_RETRY_S) * 1000

    private companion object {
        val JSON_TYPE = "application/json".toMediaType()
        const val TIMEOUT_S = 30L
        const val DEFAULT_RETRY_S = 60L
        const val BUFFER = 64 * 1024
    }
}
