package app.parchment.services.about

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** The latest stable release on GitHub, for the account menu's What's new (`github-releases.service.ts`). */
class GitHubReleasesService(private val http: OkHttpClient) {
    data class Summary(val title: String, val url: String)

    /** Null on any failure. */
    suspend fun fetchLatest(): Summary? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(LATEST_URL).header("Accept", "application/vnd.github.v3+json").build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else summary(response.body.string())
            }
        }.getOrNull()
    }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tagName: String,
        val name: String? = null,
        @SerialName("html_url") val htmlUrl: String,
    )

    companion object {
        const val RELEASES_URL = "https://github.com/alexwohlbruck/parchment/releases"
        private const val LATEST_URL = "https://api.github.com/repos/alexwohlbruck/parchment/releases/latest"
        private val json = Json { ignoreUnknownKeys = true }

        /** The release's name, else its tag. */
        fun summary(body: String): Summary? = runCatching { json.decodeFromString<Release>(body) }.getOrNull()
            ?.let { Summary(it.name?.takeIf(String::isNotEmpty) ?: it.tagName, it.htmlUrl) }
    }
}
