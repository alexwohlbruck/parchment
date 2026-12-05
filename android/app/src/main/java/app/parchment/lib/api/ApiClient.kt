package app.parchment.lib.api

import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class ApiException(val status: Int) : IOException("HTTP $status")

/** The one HTTP client for our server. `ServerStore` points it at the selected server. */
class ApiClient(@Volatile var baseUrl: String) {
    @PublishedApi internal val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .callTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend inline fun <reified T> get(path: String, timeoutMs: Long? = null): T {
        val request = Request.Builder()
            .url(resolve(path))
            .header("Accept", "application/json")
            .header("Accept-Language", Locale.getDefault().toLanguageTag())
            .get()
            .build()
        return json.decodeFromString(serializer<T>(), execute(request, timeoutMs))
    }

    fun resolve(path: String): String = baseUrl.trimEnd('/') + "/" + path.trimStart('/')

    @PublishedApi
    internal suspend fun execute(request: Request, timeoutMs: Long?): String {
        val client = timeoutMs?.let { http.newBuilder().callTimeout(it, TimeUnit.MILLISECONDS).build() } ?: http
        val call = client.newCall(request)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (it.isSuccessful) continuation.resume(it.body.string()) { _, _, _ -> }
                        else continuation.resumeWithException(ApiException(it.code))
                    }
                }
            })
        }
    }

    private companion object {
        const val REQUEST_TIMEOUT_SECONDS = 15L
    }
}
