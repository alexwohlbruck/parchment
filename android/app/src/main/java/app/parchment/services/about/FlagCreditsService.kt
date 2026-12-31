package app.parchment.services.about

import app.parchment.lib.about.FlagCredit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** The credits for the map's flag pictures (`flag-credits.service.ts`). */
class FlagCreditsService(private val http: OkHttpClient) {
    /** Empty offline and on a server without them. */
    suspend fun fetch(server: String): List<FlagCredit> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(server.trimEnd('/') + PATH).build()
            http.newCall(request).execute().use { if (it.isSuccessful) FlagCredit.parse(it.body.string()) else emptyList() }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val PATH = "/proxy/barrelman/objects/flags/credits"
    }
}
