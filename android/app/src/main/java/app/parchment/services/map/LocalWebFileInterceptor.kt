package app.parchment.services.map

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import okio.source

/**
 * Answers the map engine's requests to a web origin from [files] when the device has the file,
 * so the bundled style's sprites, glyphs and globe load offline. Byte ranges are honoured,
 * since the globe's PMTiles archive is read in pieces.
 */
class LocalWebFileInterceptor(
    private val origins: Set<String>,
    private val files: WebFiles,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "GET" || request.url.origin !in origins) return chain.proceed(request)
        val file = files.find(request.url.pathSegments.joinToString("/")) ?: return chain.proceed(request)
        val type = contentType(request.url)
        val range = request.header("Range")?.let(::parseRange)
            ?: return respond(request, 200, file.open().source().buffer().asResponseBody(type, file.length))

        val (start, endInclusive) = range
        val bytes = file.open().source().buffer().use { source ->
            source.skip(start)
            if (endInclusive == null) return@use source.readByteArray()
            val count = endInclusive - start + 1
            source.request(count)
            source.readByteArray(minOf(count, source.buffer.size))
        }
        val total = if (file.length >= 0) file.length.toString() else "*"
        return respond(request, 206, bytes.toResponseBody(type)) {
            header("Content-Range", "bytes $start-${start + bytes.size - 1}/$total")
        }
    }

    private fun respond(request: Request, code: Int, body: okhttp3.ResponseBody, extra: Response.Builder.() -> Unit = {}) =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 206) "Partial Content" else "OK")
            .body(body)
            .apply(extra)
            .build()

    private companion object {
        val RANGE = Regex("""bytes=(\d+)-(\d*)""")

        /** A single `bytes=start-[end]` range; anything else is served whole. */
        fun parseRange(header: String): Pair<Long, Long?>? {
            val match = RANGE.matchEntire(header.trim()) ?: return null
            val start = match.groupValues[1].toLong()
            val end = match.groupValues[2].toLongOrNull()
            return if (end != null && end < start) null else start to end
        }

        val HttpUrl.origin: String
            get() = buildString {
                append(scheme).append("://").append(host)
                if (port != HttpUrl.defaultPort(scheme)) append(':').append(port)
            }

        fun contentType(url: HttpUrl): MediaType? = when (url.pathSegments.last().substringAfterLast('.')) {
            "json" -> "application/json"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "pbf" -> "application/x-protobuf"
            "pmtiles" -> "application/vnd.pmtiles"
            else -> null
        }?.toMediaType()
    }
}
