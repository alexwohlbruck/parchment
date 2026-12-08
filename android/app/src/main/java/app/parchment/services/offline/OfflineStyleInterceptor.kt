package app.parchment.services.offline

import app.parchment.lib.offline.RegionStyle
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okio.source

/** Answers the engine's requests for an area's region style (`https://offline.parchment.invalid/<area>/<part>.json`) from its file. */
class OfflineStyleInterceptor(private val files: OfflineFiles) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val (area, part) = RegionStyle.parse(request.url.host, request.url.pathSegments) ?: return chain.proceed(request)
        val file = files.style(area, part)
        val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        if (!file.exists()) return builder.code(404).message("Not Found").body(okhttp3.ResponseBody.EMPTY).build()
        return builder.code(200).message("OK")
            .body(file.source().buffer().asResponseBody("application/json".toMediaType(), file.length()))
            .build()
    }
}
