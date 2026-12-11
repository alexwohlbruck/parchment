package app.parchment.services.offline

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Bytes of one real tile per source, for the size estimate (`tile-sample.service.ts`): one GET per URL, remembered. */
class TileSampleService(private val http: OkHttpClient) {
    private val samples = HashMap<String, Double>()

    suspend fun bytes(url: String): Double? {
        synchronized(samples) { samples[url] }?.let { return it }
        val measured = withContext(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body.bytes().size.toDouble() else 0.0 }
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        } ?: return null
        synchronized(samples) {
            if (samples.size >= MAX_SAMPLES) samples.clear()
            samples[url] = measured
        }
        return measured
    }

    private companion object {
        const val MAX_SAMPLES = 500
    }
}
