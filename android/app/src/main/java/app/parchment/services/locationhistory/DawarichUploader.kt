package app.parchment.services.locationhistory

import app.parchment.lib.integrations.DawarichCredentials
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Posts a batch straight to the user's Dawarich; Parchment's server is never involved. Null status: no answer. */
fun interface RecordingSink {
    suspend fun post(points: List<JsonObject>, credentials: DawarichCredentials): Int?
}

/** `POST <url>/api/v1/overland/batches` with the token as a bearer header, so it never sits in a URL or a log line. */
class DawarichUploader(private val http: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()) : RecordingSink {
    override suspend fun post(points: List<JsonObject>, credentials: DawarichCredentials): Int? = withContext(Dispatchers.IO) {
        val body = JsonObject(mapOf("locations" to JsonArray(points))).toString().toRequestBody(JSON)
        val request = Request.Builder()
            .url(credentials.url.trimEnd('/') + "/api/v1/overland/batches")
            .header("Authorization", "Bearer ${credentials.apiToken}")
            .post(body)
            .build()
        try {
            http.newCall(request).execute().use { it.code }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}
