package app.parchment.lib.api

import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** A response with an error status. [message] is the server's own, already localised; [body] is kept where the caller reads more of it. */
class ApiException(val status: Int, val serverMessage: String? = null, val body: String? = null) : IOException("HTTP $status")

/** A successful response; [body] is empty for no content. */
data class ApiResponse(val status: Int, val body: String)

data class DownloadStatus(val code: Int, val retryAfterSeconds: Long?)

/** A response read as bytes, such as synthesised speech. */
class BinaryResponse(val contentType: String?, val bytes: ByteArray)

/** The connectivity signal the client reads and feeds; see `ConnectivityService`. */
interface Reachability {
    val isOffline: Boolean
    val pathAvailable: Boolean
    fun reportReachable()
    fun reportUnreachable()
}

/**
 * The one HTTP client for our server. `ServerStore` points it at the selected server.
 * [sessionToken] is looked up per request by the server it goes to, so one server's
 * token is never sent to another.
 */
class ApiClient(
    @Volatile var baseUrl: String,
    private val userAgent: String? = null,
    private val sessionToken: (server: String) -> String? = { null },
) {
    val json = Json { ignoreUnknownKeys = true }

    /** Called with the server whose session was refused. Only requests that carried a session trigger it. */
    @Volatile var onUnauthorized: ((server: String) -> Unit)? = null

    /** Reports from requests to the selected server, and the offline state that suppresses reads. */
    @Volatile var reachability: Reachability? = null

    private val http = OkHttpClient.Builder()
        .callTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .cookieJar(ChallengeCookieJar())
        .build()

    suspend inline fun <reified T> get(path: String, server: String = baseUrl, timeoutMs: Long? = null, allowOffline: Boolean = false): T =
        decode(send("GET", path, server = server, timeoutMs = timeoutMs, allowOffline = allowOffline))

    suspend inline fun <reified T> post(path: String, body: String? = null, server: String = baseUrl): T =
        decode(send("POST", path, body, server))

    suspend inline fun <reified T> put(path: String, body: String? = null, server: String = baseUrl): T =
        decode(send("PUT", path, body, server))

    suspend inline fun <reified T> patch(path: String, body: String? = null, server: String = baseUrl): T =
        decode(send("PATCH", path, body, server))

    /** A public endpoint: never sends a session, so a link to another server can't leak one and a 401 ends nothing. */
    suspend inline fun <reified T> getPublic(path: String, server: String): T =
        decode(sendBody("GET", path, null, server, anonymous = true).body)

    inline fun <reified T> decode(body: String): T =
        json.decodeFromString(serializer<T>(), body.ifBlank { "null" })

    /** Sends a request and returns the raw response body, empty for no content. */
    suspend fun send(
        method: String,
        path: String,
        body: String? = null,
        server: String = baseUrl,
        timeoutMs: Long? = null,
        allowOffline: Boolean = false,
    ): String = request(method, path, body, server, timeoutMs, allowOffline).body

    /** Posts one file as `multipart/form-data` under [field]. */
    suspend fun upload(path: String, field: String, fileName: String, bytes: ByteArray, mediaType: String): String =
        upload(path, emptyList(), listOf(MultipartFile(field, fileName, bytes, mediaType)))

    /** Text fields and files as one `multipart/form-data` body. */
    suspend fun upload(path: String, fields: List<Pair<String, String>>, files: List<MultipartFile>): String {
        val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
        fields.forEach { (name, value) -> builder.addFormDataPart(name, value) }
        files.forEach { builder.addFormDataPart(it.field, it.fileName, it.bytes.toRequestBody(it.mediaType.toMediaType())) }
        return sendBody("POST", path, builder.build()).body
    }

    /**
     * Sends a request and returns its status and body. While offline a GET fails at once with
     * [OfflineRequestException] unless [allowOffline]; writes go out anyway. A request that gets no
     * answer throws [NetworkException] with its kind.
     */
    suspend fun request(
        method: String,
        path: String,
        body: String? = null,
        server: String = baseUrl,
        timeoutMs: Long? = null,
        allowOffline: Boolean = false,
        headers: Map<String, String> = emptyMap(),
    ): ApiResponse {
        if (method == "GET" && !allowOffline && reachability?.isOffline == true) throw OfflineRequestException()
        return sendBody(method, path, body?.toRequestBody(JSON), server, timeoutMs, headers = headers)
    }

    /** Posts JSON and returns the raw response bytes and their media type. */
    suspend fun postForBytes(path: String, body: String, timeoutMs: Long? = null): BinaryResponse {
        val request = authorized(Request.Builder().url(resolve(baseUrl, path)).post(body.toRequestBody(JSON)), baseUrl).build()
        return try {
            executeBytes(request, timeoutMs)
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            throw NetworkException(networkErrorKind(e, reachability?.pathAvailable ?: true), e)
        }
    }

    /** Closes idle pooled connections, which stay bound to a network the platform has moved off. */
    fun dropConnections() = http.connectionPool.evictAll()

    private fun authorized(builder: Request.Builder, server: String): Request.Builder {
        val token = sessionToken(server)
        return builder
            .header("Accept-Language", Locale.getDefault().toLanguageTag())
            .apply { if (userAgent != null) header("User-Agent", userAgent) }
            .apply { if (token != null) header("Authorization", "Bearer $token") }
    }

    private suspend fun executeBytes(request: Request, timeoutMs: Long?): BinaryResponse {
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
                        if (it.isSuccessful) continuation.resume(BinaryResponse(it.header("Content-Type"), it.body.bytes())) { _, _, _ -> }
                        else continuation.resumeWithException(ApiException(it.code, messageOf(it.body.string())))
                    }
                }
            })
        }
    }

    @PublishedApi
    internal suspend fun sendBody(
        method: String,
        path: String,
        body: RequestBody?,
        server: String = baseUrl,
        timeoutMs: Long? = null,
        anonymous: Boolean = false,
        headers: Map<String, String> = emptyMap(),
    ): ApiResponse {
        val reachability = reachability
        val token = if (anonymous) null else sessionToken(server)
        val request = Request.Builder()
            .url(resolve(server, path))
            .header("Accept", "application/json")
            .header("Accept-Language", Locale.getDefault().toLanguageTag())
            .apply { if (userAgent != null) header("User-Agent", userAgent) }
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .method(method, body ?: if (method == "GET") null else EMPTY_BODY)
            .build()
        val selected = isSelected(server)
        try {
            return execute(request, timeoutMs).also { if (selected) reachability?.reportReachable() }
        } catch (e: ApiException) {
            if (selected) reachability?.reportReachable()
            if (e.status == 401 && token != null) onUnauthorized?.invoke(server)
            throw e
        } catch (e: IOException) {
            val kind = networkErrorKind(e, reachability?.pathAvailable ?: true)
            if (selected && kind != NetworkErrorKind.Cancelled) reachability?.reportUnreachable()
            throw NetworkException(kind, e)
        }
    }

    /**
     * Streams a GET's body into a file [write] moves into place, for responses too large to hold, such as offline
     * packages. Returns the status and any `Retry-After` seconds; a 401 on a request that carried a session ends it, as any other call does.
     */
    suspend fun download(path: String, server: String, timeoutMs: Long, write: (java.io.InputStream) -> Unit): DownloadStatus {
        val token = sessionToken(server)
        val request = Request.Builder()
            .url(resolve(server, path))
            .header("Accept", "application/json")
            .header("Accept-Language", Locale.getDefault().toLanguageTag())
            .apply { if (userAgent != null) header("User-Agent", userAgent) }
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        val client = http.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).readTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        val call = client.newCall(request)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(NetworkException(networkErrorKind(e, reachability?.pathAvailable ?: true), e))

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            if (it.isSuccessful) it.body.byteStream().use(write)
                            if (it.code == 401 && token != null) onUnauthorized?.invoke(server)
                            continuation.resume(DownloadStatus(it.code, it.header("Retry-After")?.toLongOrNull()))
                        }
                    } catch (e: IOException) {
                        continuation.resumeWithException(NetworkException(networkErrorKind(e, reachability?.pathAvailable ?: true), e))
                    }
                }
            })
        }
    }

    /**
     * Posts JSON and hands the response's body to [read] as it arrives, on the IO dispatcher: no call timeout, only
     * [idleTimeoutMs] between reads. A refusal throws [ApiException] with the whole body; cancelling closes the connection.
     */
    suspend fun <T> stream(path: String, body: String, accept: String, idleTimeoutMs: Long, read: suspend (java.io.InputStream) -> T): T {
        val server = baseUrl
        val token = sessionToken(server)
        val request = authorized(Request.Builder().url(resolve(server, path)).header("Accept", accept).post(body.toRequestBody(JSON)), server).build()
        val client = http.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).readTimeout(idleTimeoutMs, TimeUnit.MILLISECONDS).build()
        val call = client.newCall(request)
        val response = try {
            suspendCancellableCoroutine<Response> { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                    override fun onResponse(call: Call, response: Response) = continuation.resume(response) { _, value: Response, _ -> value.close() }
                })
            }
        } catch (e: IOException) {
            throw NetworkException(networkErrorKind(e, reachability?.pathAvailable ?: true), e)
        }
        return response.use {
            if (!it.isSuccessful) {
                val text = withContext(Dispatchers.IO) { it.body.string() }
                if (it.code == 401 && token != null) onUnauthorized?.invoke(server)
                throw ApiException(it.code, messageOf(text), text)
            }
            // A blocking read ignores cancellation, so cancelling closes the connection under it.
            coroutineScope {
                val closer = launch {
                    try {
                        awaitCancellation()
                    } finally {
                        call.cancel()
                    }
                }
                try {
                    withContext(Dispatchers.IO) { read(it.body.byteStream()) }
                } finally {
                    closer.cancel()
                }
            }
        }
    }

    /** For the realtime socket: no cookies and no call timeout, with a ping every 30 s that also detects a dead socket. */
    fun webSocketClient(pingIntervalMs: Long = WEB_SOCKET_PING_MS): OkHttpClient = http.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(pingIntervalMs, TimeUnit.MILLISECONDS)
        .build()

    private fun isSelected(server: String) = server.trimEnd('/').equals(baseUrl.trimEnd('/'), ignoreCase = true)

    private suspend fun execute(request: Request, timeoutMs: Long?): ApiResponse {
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
                        val body = it.body.string()
                        if (it.isSuccessful) continuation.resume(ApiResponse(it.code, body)) { _, _, _ -> }
                        else continuation.resumeWithException(ApiException(it.code, messageOf(body)))
                    }
                }
            })
        }
    }

    private fun messageOf(body: String): String? = try {
        json.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val REQUEST_TIMEOUT_SECONDS = 15L
        const val WEB_SOCKET_PING_MS = 30_000L
        val JSON = "application/json".toMediaType()
        val EMPTY_BODY = ByteArray(0).toRequestBody(null)

        fun resolve(server: String, path: String) = server.trimEnd('/') + "/" + path.trimStart('/')
    }
}

/**
 * Keeps the passkey ceremony's `challenge` cookie between its options and verify calls.
 * The session itself travels as a bearer token: a session cookie would make the server
 * treat requests as browser requests and refuse them without an `Origin`.
 */
private class ChallengeCookieJar : CookieJar {
    private val cookies = mutableMapOf<String, List<Cookie>>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val kept = cookies.filter { it.name != SESSION_COOKIE }
        if (kept.isEmpty()) return
        val names = kept.map { it.name }.toSet()
        this.cookies[url.host] = this.cookies[url.host].orEmpty().filter { it.name !in names } + kept
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return cookies[url.host].orEmpty().filter { it.expiresAt > now && it.matches(url) }
    }

    private companion object {
        const val SESSION_COOKIE = "auth_session"
    }
}

class MultipartFile(val field: String, val fileName: String, val bytes: ByteArray, val mediaType: String)
