package app.parchment.services.map

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Signs the map engine's requests to our server's Photorealistic 3D proxy, which checks the premium permission.
 * Only that path on the selected server gets the session, so no other host ever sees it.
 */
class PhotorealisticAuthInterceptor(
    private val server: () -> String,
    private val sessionToken: (server: String) -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val server = server()
        if (!request.url.toString().startsWith(server.trimEnd('/') + PROXY_PATH)) return chain.proceed(request)
        val token = sessionToken(server) ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("Authorization", "Bearer $token").build())
    }

    companion object {
        const val PROXY_PATH = "/proxy/google/3dtiles/"
    }
}
