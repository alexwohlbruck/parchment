package app.parchment.stores

import android.content.res.AssetManager
import app.parchment.lib.about.Credits
import app.parchment.lib.about.MapAttribution
import app.parchment.services.about.GitHubReleasesService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether About is showing, and the credits it lists. The map's attribution button and the account menu open it. Also
 * the latest release, for the account menu's What's new.
 */
class AboutStore(private val assets: AssetManager, private val releases: GitHubReleasesService) {
    val open = MutableStateFlow(false)

    private val _latestRelease = MutableStateFlow<GitHubReleasesService.Summary?>(null)
    val latestRelease: StateFlow<GitHubReleasesService.Summary?> = _latestRelease.asStateFlow()

    suspend fun loadLatestRelease() {
        if (_latestRelease.value == null) _latestRelease.value = releases.fetchLatest()
    }

    /** Reads the credits of the map on screen; the attribution control supplies it while the map is shown. */
    val mapAttributions = MutableStateFlow<() -> List<MapAttribution>> { emptyList() }

    val credits: Credits by lazy {
        Credits.parse(read("links.json"), read("contributors.json"), read("open-source.json"))
    }

    companion object {
        const val DOCS_URL = "https://docs.parchment.app"
        const val API_DOCS_URL = "https://docs.parchment.app/api"
    }

    private fun read(name: String) = assets.open(name).bufferedReader().use { it.readText() }
}
